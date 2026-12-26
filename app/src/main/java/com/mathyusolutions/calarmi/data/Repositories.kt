package com.mathyusolutions.calarmi.data

import com.mathyusolutions.calarmi.domain.CountdownAlarms
import com.mathyusolutions.calarmi.model.AlarmLeadTime
import com.mathyusolutions.calarmi.model.CountdownEvent
import com.mathyusolutions.calarmi.model.CustomCategory
import com.mathyusolutions.calarmi.model.Reminder
import kotlinx.coroutines.flow.Flow

/**
 * Lo que tiene que pasar fuera del teléfono cuando cambia algo propio: hoy,
 * avisar a lo compartido en Firebase (`sharing/`). Los repositorios lo llaman
 * después de guardar; nunca bloquea (el que lo implementa lanza su trabajo).
 *
 * Lo que llega DE Firebase no pasa por aquí: la capa de lo compartido escribe
 * directo en la base, así un cambio recibido no rebota de vuelta.
 */
interface SyncHooks {
    /**
     * `withCountdown = false`: quien llama guarda enseguida la cuenta regresiva de esta
     * alarma, y con ella viaja la lista ya cambiada (así a los invitados les llega un
     * solo cambio).
     */
    fun reminderSaved(saved: Reminder, previous: Reminder?, withCountdown: Boolean) {}
    fun reminderDeleted(deleted: Reminder, withCountdown: Boolean) {}
    fun countdownSaved(saved: CountdownEvent, previous: CountdownEvent?) {}
    fun countdownDeleted(deleted: CountdownEvent) {}

    companion object {
        val NONE = object : SyncHooks {}
    }
}

/** Avisos como texto («0,600»), igual que la columna `leadTimes`. */
fun leadTimesCsv(leadTimes: List<AlarmLeadTime>): String =
    leadTimes.distinct().sortedBy { it.seconds }.joinToString(",") { it.seconds.toString() }

fun parseLeadTimes(csv: String?): List<AlarmLeadTime>? =
    csv?.split(",")?.mapNotNull { it.trim().toIntOrNull()?.let(AlarmLeadTime::fromSeconds) }
        ?.distinct()?.sortedBy { it.seconds }?.ifEmpty { null }

/**
 * Lo que el editor no conoce y no debe perder al guardar: a qué share está unida
 * y a qué cuenta regresiva (esa unión la ponen y la quitan `linkCountdown` y el
 * borrado de la cuenta; el editor solo la da al crear la alarma). Para quién suena
 * se cambia con el `forAll` de `ReminderRepository.save`.
 */
fun Reminder.keepingSyncFields(from: Reminder?): Reminder = if (from == null) this else copy(
    shareId = from.shareId,
    isReceivedShare = from.isReceivedShare,
    sharedByName = from.sharedByName,
    shareRevision = from.shareRevision,
    sharePhotoRevision = from.sharePhotoRevision,
    ownerLeadTimes = from.ownerLeadTimes,
    personalLeadTimes = from.personalLeadTimes,
    countdownId = from.countdownId,
    countdownForAll = from.countdownForAll,
    mutedByMe = from.mutedByMe,
)

fun CountdownEvent.keepingSyncFields(from: CountdownEvent?): CountdownEvent = if (from == null) this else copy(
    shareId = from.shareId,
    isReceivedShare = from.isReceivedShare,
    sharedByName = from.sharedByName,
    shareRevision = from.shareRevision,
    sharePhotoRevision = from.sharePhotoRevision,
    dismissedAlarms = from.dismissedAlarms,
)

/**
 * Todo cambio de alarma pasa por aquí: guarda, reprograma el sistema y refresca
 * los widgets, venga del editor, la lista, el asistente o un atajo.
 */
class ReminderRepository(
    private val dao: ReminderDao,
    private val countdowns: CountdownDao,
    private val deletePhoto: (String) -> Unit,
    private val hooks: () -> SyncHooks = { SyncHooks.NONE },
    private val onChanged: suspend () -> Unit,
) {
    val reminders: Flow<List<Reminder>> = dao.observeAll()

    fun observe(id: String): Flow<Reminder?> = dao.observe(id)
    suspend fun all(): List<Reminder> = dao.all()
    suspend fun byId(id: String): Reminder? = dao.byId(id)

    /** Las alarmas que pertenecen a una cuenta regresiva. */
    fun forCountdown(countdownId: String): Flow<List<Reminder>> = dao.observeForCountdown(countdownId)

    /** Une la alarma a una cuenta regresiva (o la suelta con `null`). No cambia cuándo suena. */
    suspend fun linkCountdown(id: String, countdownId: String?, forAll: Boolean = false) =
        dao.setCountdown(id, countdownId, forAll)

    /**
     * `syncRemote = false` guarda sin avisar a lo compartido (quien llama ya va a
     * subir el contenido él mismo, p. ej. «Invitar» justo después de guardar).
     * `forAll`: a quién le suena una alarma de una cuenta regresiva propia; `null` lo
     * deja como estaba. `withCountdown`: ver `SyncHooks.reminderSaved`.
     */
    suspend fun save(reminder: Reminder, syncRemote: Boolean = true, forAll: Boolean? = null, withCountdown: Boolean = true) {
        val previous = dao.byId(reminder.id)
        val saved = if (previous?.isReceivedShare == true) {
            // Una recibida es de quien la compartió: aquí solo cambian los avisos,
            // que son de esta persona. Si vuelven a ser los del dueño, se le sigue.
            val chosen = reminder.sortedLeadTimes
            val owner = parseLeadTimes(previous.ownerLeadTimes)
            previous.copy(
                leadTimes = chosen,
                personalLeadTimes = if (owner == chosen) null else leadTimesCsv(chosen),
                updatedAt = System.currentTimeMillis(),
            ).let {
                // La que vino con una cuenta regresiva también se apaga aquí, sin tocar la de los demás.
                if (it.cameWithCountdown && it.isEnabled != reminder.isEnabled) it.copy(isEnabled = reminder.isEnabled, mutedByMe = !reminder.isEnabled) else it
            }
        } else {
            val kept = reminder.keepingSyncFields(previous)
            kept.copy(countdownForAll = (forAll ?: kept.countdownForAll) && kept.countdownId != null, updatedAt = System.currentTimeMillis())
        }
        dao.upsert(saved)
        onChanged()
        if (syncRemote) hooks().reminderSaved(saved, previous, withCountdown)
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        val current = dao.byId(id) ?: return
        // La de otra persona la enciende o la apaga su dueño (menos la que vino con una cuenta regresiva).
        if (current.isEnabled == enabled || (current.isReceivedShare && !current.cameWithCountdown)) return
        save(current.copy(isEnabled = enabled))
    }

    /**
     * Borrar una recibida es salir del share; una propia compartida deja de estarlo.
     * La que vino con una cuenta regresiva se quita solo de aquí: se anota en la cuenta
     * para que el próximo cambio del dueño no la traiga de vuelta.
     */
    suspend fun delete(id: String, withCountdown: Boolean = true) {
        val current = dao.byId(id) ?: return
        val event = current.shareId?.takeIf { current.cameWithCountdown }?.let { countdowns.byId(it) }
        if (event != null) countdowns.setDismissedAlarms(event.id, (event.dismissedAlarmIds + id).joinToString(","))
        dao.deleteById(id)
        current.photoPath?.let(deletePhoto)
        onChanged()
        hooks().reminderDeleted(current, withCountdown)
    }
}

class CategoryRepository(private val dao: CategoryDao, private val reminders: ReminderDao) {
    val categories: Flow<List<CustomCategory>> = dao.observeAll()
    suspend fun all(): List<CustomCategory> = dao.all()
    suspend fun save(category: CustomCategory) = dao.upsert(category)

    /** Las alarmas de la categoría borrada vuelven a su categoría de fábrica. */
    suspend fun delete(category: CustomCategory) {
        reminders.clearCustomCategory(category.id)
        dao.delete(category)
    }
}

class CountdownRepository(
    private val dao: CountdownDao,
    private val reminders: ReminderDao,
    private val deletePhoto: (String) -> Unit,
    private val hooks: () -> SyncHooks = { SyncHooks.NONE },
    private val onChanged: suspend () -> Unit,
) {
    val countdowns: Flow<List<CountdownEvent>> = dao.observeAll()

    fun observe(id: String): Flow<CountdownEvent?> = dao.observe(id)
    suspend fun all(): List<CountdownEvent> = dao.all()
    suspend fun byId(id: String): CountdownEvent? = dao.byId(id)

    suspend fun save(event: CountdownEvent, syncRemote: Boolean = true) {
        val previous = dao.byId(event.id)
        // Una recibida no se edita: es de quien la compartió.
        if (previous?.isReceivedShare == true) return
        val saved = event.keepingSyncFields(previous).copy(updatedAt = System.currentTimeMillis())
        dao.upsert(saved)
        onChanged()
        if (syncRemote) hooks().countdownSaved(saved, previous)
    }

    /**
     * Las alarmas que puso esta persona no se borran: siguen sonando, ya sin cuenta. Se
     * van con ella la que se creó sola a la hora del evento y, en una recibida, las que
     * vinieron con ella.
     */
    suspend fun delete(id: String) {
        val current = dao.byId(id) ?: return
        val goes = if (current.isReceivedShare) reminders.cameWith(id)
        else reminders.ofCountdown(id).filter { it.id == CountdownAlarms.timeAlarmId(id) && !it.isReceivedShare }
        dao.deleteById(id)
        for (alarm in goes) {
            reminders.deleteById(alarm.id)
            alarm.photoPath?.let(deletePhoto)
        }
        reminders.clearCountdown(id)
        current.photoPath?.let(deletePhoto)
        onChanged()
        goes.forEach { hooks().reminderDeleted(it, withCountdown = false) }
        hooks().countdownDeleted(current)
    }
}

/**
 * «Guardar» en el editor de una cuenta regresiva: su alarma a la hora del evento
 * queda como dice «Alarma a esa hora», y la cuenta se guarda al final, así a los
 * invitados les llega todo junto en un solo cambio.
 */
class CountdownSaver(
    private val countdowns: CountdownRepository,
    private val reminders: ReminderRepository,
    private val reminderDao: ReminderDao,
) {
    /**
     * @param alarmWasOn cómo estaba el interruptor al abrir el editor; `alarmIsOn`, cómo quedó.
     * @param fromReminder la alarma de la que sale una cuenta nueva: quedan unidas y, si
     *   suena a la hora del evento, esa misma es la «para todos».
     */
    suspend fun save(event: CountdownEvent, alarmWasOn: Boolean, alarmIsOn: Boolean, fromReminder: String? = null) {
        if (fromReminder != null) {
            val rings = reminders.byId(fromReminder)?.let { !it.isReceivedShare && CountdownAlarms.ringsAtEvent(it, event, System.currentTimeMillis()) } == true
            reminders.linkCountdown(fromReminder, event.id, forAll = rings)
        } else {
            val change = CountdownAlarms.timeAlarmChange(event, countdowns.byId(event.id), reminderDao.ofCountdown(event.id), alarmWasOn, alarmIsOn)
            when (change) {
                CountdownAlarms.TimeAlarmChange.None -> Unit
                is CountdownAlarms.TimeAlarmChange.Save -> reminders.save(change.alarm, withCountdown = false)
                is CountdownAlarms.TimeAlarmChange.Delete -> reminders.delete(change.id, withCountdown = false)
            }
        }
        countdowns.save(event)
    }
}
