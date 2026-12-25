package com.mathyusolutions.calarmi.sharing

import com.mathyusolutions.calarmi.data.CountdownDao
import com.mathyusolutions.calarmi.data.ReminderDao
import com.mathyusolutions.calarmi.data.leadTimesCsv
import com.mathyusolutions.calarmi.data.parseLeadTimes
import com.mathyusolutions.calarmi.domain.CountdownAlarms
import com.mathyusolutions.calarmi.model.CustomCategory
import com.mathyusolutions.calarmi.model.Reminder

/**
 * Las alarmas «para todos» de una cuenta regresiva en el teléfono de un invitado (las
 * reglas, en `CountdownAlarms`). No son shares aparte: vienen dentro del de la cuenta
 * (`shares/{id}.countdown.alarms`), así que quien acepta la cuenta acepta también sus
 * alarmas, y las que se agreguen después llegan con el mismo push de «cambió».
 *
 * Aquí cada una es una alarma recibida más (`Reminder.cameWithCountdown`): la persona
 * puede cambiar sus avisos, apagarla o quitarla sin tocar la de los demás.
 *
 * Solo la base local, sin Firebase: quien llama reprograma y avisa.
 */
class CountdownAlarmSync(
    private val reminders: ReminderDao,
    private val countdowns: CountdownDao,
    private val deletePhoto: (String) -> Unit,
    private val ensureCategory: suspend (CustomCategory) -> Unit,
) {
    /** Lo que cambió, para avisar. */
    data class Changes(
        val added: List<Reminder> = emptyList(),
        /** A las que el dueño les cambió el horario. */
        val rescheduled: List<Reminder> = emptyList(),
        val removed: List<Reminder> = emptyList(),
    )

    /** Crea, pone al día o quita aquí las alarmas que trae la cuenta recibida (que ya está guardada). */
    suspend fun apply(countdownId: String, countdown: Any?, ownerName: String?, now: Long = System.currentTimeMillis()): Changes {
        val maps = ShareMapping.countdownAlarms(countdown)
        val current = reminders.cameWith(countdownId).associateBy { it.id }
        val before = countdowns.byId(countdownId)?.dismissedAlarmIds.orEmpty()
        // Las que además le compartieron aparte: mandan esas (aquí solo se unen a la cuenta).
        val onTheirOwn = maps.orEmpty().mapNotNull { reminders.byId(it.first) }.filter { it.isReceivedShare && !it.cameWithCountdown }
        onTheirOwn.filter { it.countdownId == null }.forEach { reminders.setCountdown(it.id, countdownId, forAll = false) }
        val plan = CountdownAlarms.guestPlan(
            document = maps?.map { it.first },
            current = current.keys,
            sharedOnTheirOwn = onTheirOwn.map { it.id }.toSet(),
            dismissed = before,
        )
        if (plan.dismissed != before) {
            countdowns.setDismissedAlarms(countdownId, plan.dismissed.joinToString(",").ifEmpty { null })
        }

        val added = mutableListOf<Reminder>()
        val rescheduled = mutableListOf<Reminder>()
        for (id in plan.apply) {
            val local = reminders.byId(id)
            // Una propia con el mismo id: nunca se pisa.
            if (local != null && !local.isReceivedShare) continue
            // Ilegible: se queda la copia que hubiera.
            val remote = ShareMapping.alarm(id, maps.orEmpty().first { it.first == id }.second) ?: continue
            remote.customCategory?.let { ensureCategory(it) }
            val muted = local?.mutedByMe ?: false
            val updated = remote.reminder.copy(
                leadTimes = parseLeadTimes(local?.personalLeadTimes) ?: remote.leadTimes,
                // Apagada por esta persona: sigue apagada aunque el dueño la cambie.
                isEnabled = remote.reminder.isEnabled && !muted,
                createdAt = local?.createdAt ?: now,
                updatedAt = now,
                shareId = countdownId,
                isReceivedShare = true,
                sharedByName = ownerName,
                ownerLeadTimes = leadTimesCsv(remote.leadTimes),
                personalLeadTimes = local?.personalLeadTimes,
                countdownId = countdownId,
                mutedByMe = muted,
            )
            reminders.upsert(updated)
            when {
                local == null -> added += updated
                !ShareNotifications.sameSchedules(local, updated) -> rescheduled += updated
            }
        }
        val removed = plan.remove.mapNotNull(current::get)
        removed.forEach { remove(it) }
        return Changes(added, rescheduled, removed)
    }

    /** La cuenta ya no está en este teléfono (el dueño la borró o sacó a esta persona): sus alarmas se van con ella. */
    suspend fun removeAll(countdownId: String): List<Reminder> = reminders.cameWith(countdownId).onEach { remove(it) }

    private suspend fun remove(alarm: Reminder) {
        reminders.deleteById(alarm.id)
        alarm.photoPath?.let(deletePhoto)
    }
}
