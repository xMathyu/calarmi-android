package com.mathyusolutions.calarmi.model

import java.util.UUID
import kotlinx.serialization.Serializable

/**
 * Un horario (fecha y hora + repetición) dentro de una alarma. Una alarma tiene
 * el principal (`Reminder.date` / `recurrence`) y puede sumar otros, para que
 * una sola suene p. ej. lunes y viernes a las 17 y el sábado a las 11.
 */
@Serializable
data class AlarmSchedule(
    val id: String = UUID.randomUUID().toString(),
    /** Instante en milisegundos desde 1970. */
    val date: Long,
    val recurrence: RecurrenceRule = RecurrenceRule.Once,
) {
    companion object {
        /**
         * El horario que suma «Agregar horario» a uno que suena en `date` con
         * `recurrence`: misma repetición, el mismo día y una hora después, para
         * cambiarle solo lo que haga falta.
         *
         * Antes era el día siguiente. En una diaria o semanal la fecha no se ve
         * (solo la hora), así que el horario nuevo no sonaba hasta mañana aunque
         * se le pusiera una hora de hoy: «no suenan los horarios extra».
         */
        fun addedAfter(date: Long, recurrence: RecurrenceRule): AlarmSchedule =
            AlarmSchedule(date = date + 3600 * 1000L, recurrence = recurrence)
    }
}
