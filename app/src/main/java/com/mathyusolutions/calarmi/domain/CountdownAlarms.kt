package com.mathyusolutions.calarmi.domain

import com.mathyusolutions.calarmi.model.CountdownEvent
import com.mathyusolutions.calarmi.model.RecurrenceRule
import com.mathyusolutions.calarmi.model.Reminder
import com.mathyusolutions.calarmi.model.ReminderCategory
import com.mathyusolutions.calarmi.model.ReminderIconKind
import com.mathyusolutions.calarmi.model.isEmojiIcon
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Las reglas de las alarmas de una cuenta regresiva (las mismas de iOS,
 * `CountdownAlarms.swift`), sin base ni red para poder probarlas en la JVM:
 *
 * - La alarma «a la hora del evento»: la que se crea sola cuando la cuenta tiene
 *   hora, y que se mueve con ella.
 * - Las alarmas «para todos» (`Reminder.countdownForAll`): viajan dentro del share
 *   de la cuenta (`shares/{id}.countdown.alarms`) y suenan en el teléfono de cada
 *   invitado. Las demás son solo de quien las pone y no salen de su teléfono.
 *
 * Solo el dueño del share escribe su contenido (`firestore.rules`), así que solo
 * él pone alarmas para todos.
 */
object CountdownAlarms {
    /** Tope de alarmas para todos por cuenta: el documento tiene un tamaño máximo y cada invitado las programa todas. */
    const val MAX_SHARED = 20

    // ------------------------------------------------- La alarma a la hora del evento

    /** El id de la que se crea sola: sale del de la cuenta, así se sabe cuál es (y se borra con ella). */
    fun timeAlarmId(countdownId: String): String =
        UUID.nameUUIDFromBytes("countdown-time-alarm:$countdownId".toByteArray()).toString()

    /** Si a la hora de la cuenta todavía puede sonar una alarma (una anual siempre vuelve). */
    fun canRing(date: Long, repeatsYearly: Boolean, now: Long): Boolean = repeatsYearly || date > now

    private fun recurrence(event: CountdownEvent): RecurrenceRule =
        if (event.repeatsYearly) RecurrenceRule.Yearly(1) else RecurrenceRule.Once

    /**
     * Si una alarma suena justo a la hora del evento: es la que enciende y apaga
     * «Alarma a esa hora», y la que se mueve cuando el evento cambia. Una con más
     * horarios, o que se repite de otra forma, es otra cosa y no se toca.
     */
    fun ringsAtEvent(alarm: Reminder, event: CountdownEvent, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (!event.includesTime || alarm.additionalSchedules.isNotEmpty()) return false
        fun at(millis: Long): ZonedDateTime = Instant.ofEpochMilli(millis).atZone(zone).truncatedTo(ChronoUnit.MINUTES)
        fun target(from: Long) = at(CountdownMath.target(event.date, true, event.repeatsYearly, from, zone))
        val date = at(alarm.date)
        return when (val rule = alarm.recurrence) {
            // También la de «Poner una alarma para ese día» en un cumpleaños: suena la próxima vez y ya.
            RecurrenceRule.Once -> date == at(event.date) || date == target(now)
            is RecurrenceRule.Yearly -> {
                if (!event.repeatsYearly || rule.interval > 1) return false
                val own = at(event.date)
                // El aniversario del año de la alarma (un 29 de febrero cae el 28).
                date == target(date.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()) ||
                    (date.month == own.month && date.dayOfMonth == own.dayOfMonth && date.toLocalTime() == own.toLocalTime())
            }
            else -> false
        }
    }

    /** La alarma propia de la cuenta que suena a su hora: la que se creó sola u otra puesta a mano a esa hora. */
    fun timeAlarm(alarms: List<Reminder>, event: CountdownEvent, now: Long, zone: ZoneId = ZoneId.systemDefault()): Reminder? {
        val automatic = timeAlarmId(event.id)
        return alarms
            .filter { !it.isReceivedShare && ringsAtEvent(it, event, now, zone) }
            // Si hay varias, la que se creó sola.
            .minWithOrNull(compareBy<Reminder>({ it.id != automatic }, { it.createdAt }))
    }

    /** El emoji o símbolo de la cuenta. Su foto no pasa a la alarma: ahí es un círculo pequeño, y en la cuenta es el fondo. */
    private fun icon(event: CountdownEvent): Pair<ReminderIconKind, String> = when {
        event.iconKind == ReminderIconKind.EMOJI && isEmojiIcon(event.iconValue) -> ReminderIconKind.EMOJI to event.iconValue
        event.iconKind == ReminderIconKind.SYMBOL && !isEmojiIcon(event.iconValue) -> ReminderIconKind.SYMBOL to event.iconValue
        else -> ReminderIconKind.SYMBOL to ReminderCategory.EVENT.defaultSymbol
    }

    /** Lo que hay que hacer con la alarma de la hora al guardar una cuenta. */
    sealed interface TimeAlarmChange {
        data object None : TimeAlarmChange
        /** Una nueva, o la de antes con otra hora, nombre o ícono. */
        data class Save(val alarm: Reminder) : TimeAlarmChange
        data class Delete(val id: String) : TimeAlarmChange
    }

    /**
     * Deja la alarma como pide el editor de la cuenta. Nace «para todos»: si se
     * invita a alguien, también le suena.
     *
     * @param before la cuenta antes de editarla; `null` si es nueva.
     * @param alarms las alarmas de la cuenta.
     * @param wasOn cómo estaba «Alarma a esa hora» al abrir el editor.
     * @param isOn cómo quedó.
     */
    fun timeAlarmChange(
        event: CountdownEvent,
        before: CountdownEvent?,
        alarms: List<Reminder>,
        wasOn: Boolean,
        isOn: Boolean,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): TimeAlarmChange {
        val automatic = timeAlarmId(event.id)
        val current = before?.let { timeAlarm(alarms, it, now, zone) }

        // La apagó, o el evento ya no tiene hora: entonces solo se va la que se creó
        // sola (otra que la persona puso a mano sigue siendo suya).
        val goes = if (event.includesTime) wasOn && !isOn else current?.id == automatic
        if (current != null && goes) return TimeAlarmChange.Delete(current.id)
        if (!event.includesTime) return TimeAlarmChange.None

        val date = CountdownMath.target(event.date, true, event.repeatsYearly, now, zone)
        val (iconKind, symbol) = icon(event)
        if (current != null && before != null) {
            var updated: Reminder = current
            if (before.date != event.date || before.repeatsYearly != event.repeatsYearly) {
                updated = updated.copy(date = date, recurrence = recurrence(event))
            }
            // El nombre y el ícono, solo si seguían siendo los de la cuenta.
            if (current.title == before.title) updated = updated.copy(title = event.title)
            if (current.iconKind to current.symbolName == icon(before)) updated = updated.copy(iconKindRaw = iconKind.raw, symbolName = symbol)
            if (isOn && !wasOn) updated = updated.copy(isEnabled = true)
            return if (updated == current) TimeAlarmChange.None else TimeAlarmChange.Save(updated)
        }

        // Si a esa hora ya le puso una a mano, esa misma vale.
        if (!isOn || !canRing(event.date, event.repeatsYearly, now) || timeAlarm(alarms, event, now, zone) != null) return TimeAlarmChange.None
        return TimeAlarmChange.Save(
            Reminder(
                // Con ese id puede haber otra: la que se creó sola y la persona movió a
                // otra hora. Esa se queda, y esta es nueva.
                id = if (alarms.any { it.id == automatic }) UUID.randomUUID().toString() else automatic,
                title = event.title,
                date = date,
                categoryRaw = ReminderCategory.EVENT.raw,
                iconKindRaw = iconKind.raw,
                symbolName = symbol,
                recurrence = recurrence(event),
                createdAt = now,
                updatedAt = now,
                countdownId = event.id,
                countdownForAll = true,
            ),
        )
    }

    // -------------------------------------------------------------------- Invitado

    /** Qué hace un invitado con las alarmas para todos que trae la cuenta. */
    data class GuestPlan(
        /** Se crean o se ponen al día, en el orden del share. */
        val apply: List<String>,
        /** El dueño ya no las comparte: se van. */
        val remove: Set<String>,
        /** Las que esta persona quitó y siguen en el share (su marca dura mientras estén ahí). */
        val dismissed: Set<String>,
    )

    /**
     * @param document los ids del share; `null` = no trae la lista (el dueño la editó
     *   con una versión anterior): se queda todo como estaba.
     * @param current las copias que ya vinieron con esta cuenta.
     * @param sharedOnTheirOwn las que además le compartieron aparte; mandan esas.
     * @param dismissed las que esta persona quitó de su lista.
     */
    fun guestPlan(document: List<String>?, current: Set<String>, sharedOnTheirOwn: Set<String>, dismissed: Set<String>): GuestPlan {
        if (document == null) return GuestPlan(emptyList(), emptySet(), dismissed)
        val ids = document.distinct().take(MAX_SHARED)
        return GuestPlan(
            apply = ids.filter { it !in sharedOnTheirOwn && it !in dismissed },
            remove = current - ids.toSet() - sharedOnTheirOwn,
            dismissed = dismissed.intersect(ids.toSet()),
        )
    }
}
