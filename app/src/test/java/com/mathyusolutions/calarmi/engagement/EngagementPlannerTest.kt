package com.mathyusolutions.calarmi.engagement

import com.mathyusolutions.calarmi.engagement.EngagementPlanner.Event
import com.mathyusolutions.calarmi.engagement.EngagementPlanner.Kind
import com.mathyusolutions.calarmi.engagement.EngagementPlanner.Route
import com.mathyusolutions.calarmi.engagement.EngagementPlanner.Tip
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Los avisos de «Eventos próximos y consejos» solo pueden llegar a quien lleva
 * tiempo sin abrir la app, como mucho uno por día, y la víspera de lo que anuncian.
 * Las mismas pruebas que `EngagementPlannerTests` de iOS.
 */
class EngagementPlannerTest {
    private val zone = ZoneId.of("America/Lima")

    /** Diciembre de 2026: el 21 es lunes. */
    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun plusDays(ms: Long, days: Long): Long =
        Instant.ofEpochMilli(ms).atZone(zone).plusDays(days).toInstant().toEpochMilli()

    private fun event(id: String, start: Long) = Event(id, start, "Mañana: $id", "", Route.CALENDAR)
    private fun tip(id: String) = Tip(id, id, "", Route.ALARMS)

    private fun plan(now: Long, lastActive: Long = now, events: List<Event> = emptyList(), tips: List<Tip> = emptyList()) =
        EngagementPlanner.plan(now, lastActive, events, tips, zone)

    @Test
    fun eventNudgeGoesOutTheEveningBefore() {
        val nudges = plan(at(21, 9), events = listOf(event("dentista", at(23, 10))))
        assertEquals(listOf("event.dentista"), nudges.map { it.id })
        assertEquals(at(22, 20), nudges.first().fireAt)
    }

    /** Abrió la app esta mañana: la víspera de esta noche llega demasiado pronto. */
    @Test
    fun noNudgeRightAfterUsingTheApp() {
        assertTrue(plan(at(21, 9), events = listOf(event("mañana", at(22, 10)))).isEmpty())
    }

    @Test
    fun atMostOneNudgePerDay() {
        val nudges = plan(
            at(21, 9),
            events = listOf(event("a", at(23, 9)), event("b", at(23, 17))),
            tips = listOf(tip("assistant")),
        )
        assertEquals(1, nudges.count { it.fireAt in at(22, 0) until at(23, 0) })
        assertEquals("event.a", nudges.first().id)
    }

    @Test
    fun tipsFollowDaysWithoutOpeningTheApp() {
        val nudges = plan(at(21, 9), tips = listOf(tip("uno"), tip("dos"), tip("tres"), tip("cuatro")))
        assertEquals(listOf("tip.uno", "tip.dos", "tip.tres"), nudges.map { it.id })
        assertEquals(listOf(at(24, 19), at(28, 19), plusDays(at(21, 19), 14)), nudges.map { it.fireAt })
    }

    /** Un evento ocupa el día: la idea de ese día no sale. */
    @Test
    fun eventWinsOverTipOnTheSameDay() {
        val nudges = plan(at(21, 9), events = listOf(event("cine", at(25, 21))), tips = listOf(tip("assistant")))
        assertEquals(listOf("event.cine", "tip.assistant"), nudges.map { it.id })
        assertEquals(at(28, 19), nudges.last().fireAt)
    }

    @Test
    fun capsTotalAndEventNudges() {
        val events = (22..31).map { event("e$it", at(it, 12)) }
        val nudges = plan(at(20, 9), events = events, tips = listOf(tip("a"), tip("b"), tip("c")))
        assertEquals(EngagementPlanner.MAX_EVENT_NUDGES, nudges.count { it.kind == Kind.EVENT })
        assertTrue(nudges.size <= EngagementPlanner.MAX_NUDGES)
    }

    @Test
    fun pastAndFarEventsAreIgnored() {
        val nudges = plan(
            at(21, 9),
            events = listOf(event("ayer", at(20, 10)), event("lejos", plusDays(at(21, 9), 40))),
        )
        assertTrue(nudges.isEmpty())
    }

    /** Reprogramar en segundo plano no cuenta como uso: vale la última vez que se abrió la app. */
    @Test
    fun quietPeriodCountsFromLastActive() {
        val nudges = plan(at(22, 5), lastActive = at(21, 9), events = listOf(event("x", at(23, 10))))
        assertEquals(listOf(at(22, 20)), nudges.map { it.fireAt })
    }

    @Test
    fun shownTipsAreSkippedUntilAllWereShown() {
        val tips = listOf(tip("a"), tip("b"))
        assertEquals(listOf("b"), EngagementPlanner.pendingTips(tips, setOf("a")).map { it.id })
        assertEquals(listOf("a", "b"), EngagementPlanner.pendingTips(tips, setOf("a", "b")).map { it.id })
    }
}
