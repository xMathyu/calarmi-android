package com.mathyusolutions.calarmi.domain

import com.mathyusolutions.calarmi.domain.CountdownAlarms.TimeAlarmChange
import com.mathyusolutions.calarmi.model.CountdownEvent
import com.mathyusolutions.calarmi.model.RecurrenceRule
import com.mathyusolutions.calarmi.model.Reminder
import com.mathyusolutions.calarmi.model.ReminderIconKind
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CountdownAlarmsTest {
    private val zone = ZoneId.of("America/Lima")
    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0) =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private val now = at(2026, 12, 25, 18)
    private val concert = CountdownEvent(id = "c1", title = "Concierto", date = at(2027, 3, 6, 21), includesTime = true, iconValue = "🎤")
    private val birthday = concert.copy(id = "c2", title = "Cumpleaños", date = at(1998, 5, 10, 8), repeatsYearly = true)

    private fun change(event: CountdownEvent, before: CountdownEvent? = null, alarms: List<Reminder> = emptyList(), wasOn: Boolean = false, isOn: Boolean = true) =
        CountdownAlarms.timeAlarmChange(event, before, alarms, wasOn, isOn, now, zone)

    private fun saved(change: TimeAlarmChange) = (change as TimeAlarmChange.Save).alarm

    @Test fun aCountdownWithATimeGetsItsAlarmForEveryone() {
        val alarm = saved(change(concert))
        assertEquals(concert.date, alarm.date)
        assertEquals("Concierto", alarm.title)
        assertEquals("🎤", alarm.symbolName)
        assertEquals(RecurrenceRule.Once, alarm.recurrence)
        assertEquals("c1", alarm.countdownId)
        assertTrue(alarm.countdownForAll)
        assertTrue(alarm.isEnabled)
        assertEquals(CountdownAlarms.timeAlarmId("c1"), alarm.id)
        assertNotEquals(CountdownAlarms.timeAlarmId("c1"), CountdownAlarms.timeAlarmId("c2"))
    }

    @Test fun noTimeOrSwitchedOffOrPastMeansNoAlarm() {
        assertEquals(TimeAlarmChange.None, change(concert.copy(includesTime = false)))
        assertEquals(TimeAlarmChange.None, change(concert, isOn = false))
        assertEquals(TimeAlarmChange.None, change(concert.copy(date = at(2026, 12, 25, 17))))
    }

    @Test fun aYearlyEventRingsEveryYearFromTheNextOne() {
        val alarm = saved(change(birthday))
        assertEquals(at(2027, 5, 10, 8), alarm.date)
        assertEquals(RecurrenceRule.Yearly(1), alarm.recurrence)
        assertTrue(CountdownAlarms.ringsAtEvent(alarm, birthday, at(2029, 1, 1), zone))
    }

    @Test fun movingTheEventMovesItsAlarm() {
        val alarm = saved(change(concert))
        val moved = concert.copy(title = "Concierto (pista)", date = at(2027, 3, 7, 20), iconValue = "🎸")
        val after = saved(change(moved, before = concert, alarms = listOf(alarm), wasOn = true))
        assertEquals(alarm.id, after.id)
        assertEquals(moved.date, after.date)
        assertEquals("Concierto (pista)", after.title)
        assertEquals("🎸", after.symbolName)
    }

    @Test fun whatThePersonRenamedStaysRenamed() {
        val alarm = saved(change(concert)).copy(title = "Salir de casa", iconKindRaw = ReminderIconKind.SYMBOL.raw, symbolName = "car.fill")
        val moved = concert.copy(title = "Otro nombre", date = at(2027, 3, 7, 20))
        val after = saved(change(moved, before = concert, alarms = listOf(alarm), wasOn = true))
        assertEquals("Salir de casa", after.title)
        assertEquals("car.fill", after.symbolName)
        assertEquals(moved.date, after.date)
    }

    @Test fun savingWithoutChangesTouchesNothing() {
        val alarm = saved(change(concert))
        assertEquals(TimeAlarmChange.None, change(concert.copy(notes = "Puerta 3"), before = concert, alarms = listOf(alarm), wasOn = true))
    }

    @Test fun switchingItOffOrRemovingTheTimeDeletesIt() {
        val alarm = saved(change(concert))
        assertEquals(TimeAlarmChange.Delete(alarm.id), change(concert, before = concert, alarms = listOf(alarm), wasOn = true, isOn = false))
        assertEquals(TimeAlarmChange.Delete(alarm.id), change(concert.copy(includesTime = false), before = concert, alarms = listOf(alarm), wasOn = true))
    }

    @Test fun anAlarmPutByHandAtThatTimeIsNotDuplicatedNorLostWithTheTime() {
        val byHand = Reminder(id = "mine", title = "Concierto", date = concert.date, countdownId = "c1")
        assertEquals(TimeAlarmChange.None, change(concert, before = concert.copy(includesTime = false), alarms = listOf(byHand)))
        assertEquals(TimeAlarmChange.None, change(concert.copy(includesTime = false), before = concert, alarms = listOf(byHand), wasOn = true))
    }

    @Test fun theOneMovedToAnotherHourStaysAndANewOneIsCreated() {
        val movedByHand = saved(change(concert)).copy(date = concert.date - 3_600_000)
        val new = saved(change(concert, before = concert, alarms = listOf(movedByHand)))
        assertNotEquals(movedByHand.id, new.id)
        assertEquals(concert.date, new.date)
    }

    @Test fun existingCountdownsAreNotTouchedUntilAsked() {
        // Una de antes, con hora y sin alarma: abrirla y guardarla no crea nada.
        assertEquals(TimeAlarmChange.None, change(concert.copy(title = "Otro"), before = concert, wasOn = false, isOn = false))
    }

    @Test fun otherSchedulesAreNotTheEventAlarm() {
        fun alarm(rule: RecurrenceRule, date: Long = concert.date) = Reminder(id = "x", title = "x", date = date, recurrence = rule)
        assertTrue(CountdownAlarms.ringsAtEvent(alarm(RecurrenceRule.Once), concert, now, zone))
        assertFalse(CountdownAlarms.ringsAtEvent(alarm(RecurrenceRule.Daily(1)), concert, now, zone))
        assertFalse(CountdownAlarms.ringsAtEvent(alarm(RecurrenceRule.Yearly(1)), concert, now, zone))
        assertFalse(CountdownAlarms.ringsAtEvent(alarm(RecurrenceRule.Once, concert.date + 60_000), concert, now, zone))
        assertFalse(CountdownAlarms.ringsAtEvent(alarm(RecurrenceRule.Once), concert.copy(includesTime = false), now, zone))
    }

    @Test fun leapDayAnniversariesStillMatch() {
        val leap = birthday.copy(date = at(2024, 2, 29, 8))
        val alarm = saved(change(leap))
        assertEquals(at(2027, 2, 28, 8), alarm.date)
        assertTrue(CountdownAlarms.ringsAtEvent(alarm, leap, at(2028, 2, 1), zone))
    }

    @Test fun guestsApplyNewAlarmsAndDropTheRemovedOnes() {
        val plan = CountdownAlarms.guestPlan(listOf("a", "b", "a"), current = setOf("a", "old"), sharedOnTheirOwn = emptySet(), dismissed = emptySet())
        assertEquals(listOf("a", "b"), plan.apply)
        assertEquals(setOf("old"), plan.remove)
    }

    @Test fun aListWrittenByAnOldVersionChangesNothing() {
        val plan = CountdownAlarms.guestPlan(null, current = setOf("a"), sharedOnTheirOwn = emptySet(), dismissed = setOf("b"))
        assertTrue(plan.apply.isEmpty())
        assertTrue(plan.remove.isEmpty())
        assertEquals(setOf("b"), plan.dismissed)
    }

    @Test fun theDismissedOnesDoNotComeBackWhileTheyAreInTheShare() {
        val plan = CountdownAlarms.guestPlan(listOf("a", "b"), current = emptySet(), sharedOnTheirOwn = setOf("b"), dismissed = setOf("a", "gone"))
        assertTrue(plan.apply.isEmpty())
        assertEquals(setOf("a"), plan.dismissed)
    }

    @Test fun noMoreThanTheLimit() {
        val ids = List(30) { "a$it" }
        assertEquals(CountdownAlarms.MAX_SHARED, CountdownAlarms.guestPlan(ids, emptySet(), emptySet(), emptySet()).apply.size)
        assertNull(CountdownAlarms.timeAlarm(emptyList(), concert, now, zone))
    }
}
