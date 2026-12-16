package com.mathyusolutions.calarmi.model

import com.mathyusolutions.calarmi.domain.nextFireAfter
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * «No suenan los horarios extra» (2026-12-15): se agrega un horario a una alarma
 * recién creada, se le pone una hora de hoy y no suena hasta mañana.
 */
class AddedScheduleTest {
    private val zone = ZoneId.systemDefault()
    private val now = at(10, 0)
    private fun at(hour: Int, minute: Int, day: Int = 15) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    /** Lo que hace el diálogo de la hora del editor: cambia la hora y conserva el día. */
    private fun AlarmSchedule.withTime(hour: Int, minute: Int) = copy(
        date = ZonedDateTime.of(Instant.ofEpochMilli(date).atZone(zone).toLocalDate(), LocalTime.of(hour, minute), zone)
            .toInstant().toEpochMilli(),
    )

    private fun reminderWithExtra(main: Long, rule: RecurrenceRule, extraHour: Int): Reminder {
        val extra = AlarmSchedule.addedAfter(main, rule).withTime(extraHour, 0)
        return Reminder(id = "r", title = "r", date = main, recurrence = rule, additionalSchedules = listOf(extra))
    }

    @Test fun dailyExtraRingsTheSameDay() {
        // Diaria a las 11 (en una diaria la fecha no se ve, solo la hora) y otro horario a las 20.
        val r = reminderWithExtra(at(11, 0), RecurrenceRule.Daily(1), extraHour = 20)
        assertEquals(at(11, 0), r.nextFireAfter(now))
        assertEquals(at(20, 0), r.nextFireAfter(at(11, 0)))
    }

    @Test fun onceExtraRingsTheSameDay() {
        val r = reminderWithExtra(at(11, 0), RecurrenceRule.Once, extraHour = 20)
        assertEquals(at(20, 0), r.nextFireAfter(at(11, 0)))
    }

    @Test fun weeklyExtraRingsThisWeek() {
        // Martes 15: semanal martes y jueves a las 11, otro horario a las 20.
        val rule = RecurrenceRule.Weekly(1, setOf(Weekday.TUESDAY, Weekday.THURSDAY))
        val r = reminderWithExtra(at(11, 0), rule, extraHour = 20)
        assertEquals(at(20, 0), r.nextFireAfter(at(11, 0)))
    }

    @Test fun keepsTheMainRuleAndStartsAnHourLater() {
        val rule = RecurrenceRule.Daily(1)
        val added = AlarmSchedule.addedAfter(at(11, 0), rule)
        assertEquals(rule, added.recurrence)
        assertEquals(at(12, 0), added.date)
    }
}
