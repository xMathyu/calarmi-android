package com.mathyusolutions.calarmi.engagement

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Decide qué avisos de «Eventos próximos y consejos» programar y cuándo (el
 * `EngagementPlanner` de iOS, con las mismas reglas). Sin Android de por medio,
 * para poder probarlo: recibe los eventos y las ideas ya escritos.
 *
 * Los avisos se vuelven a planear cada vez que la app se abre o se cierra, contando
 * desde ese momento: por eso solo llegan a quien lleva un tiempo sin abrirla.
 */
object EngagementPlanner {
    enum class Route { ALARMS, NEW_ALARM, CALENDAR, COUNTDOWNS, ASSISTANT, SETTINGS }

    enum class Kind { EVENT, TIP }

    /** Algo que pasa en una fecha: un evento del calendario, un cumpleaños, una cuenta regresiva. */
    data class Event(
        val id: String,
        val start: Long,
        /** Ya escrito para salir la víspera («Mañana: …»). */
        val title: String,
        val body: String,
        val route: Route,
        val reminderId: String? = null,
        val countdownId: String? = null,
    )

    /** Una idea para usar la app. */
    data class Tip(val id: String, val title: String, val body: String, val route: Route)

    /** Un aviso ya decidido. */
    data class Nudge(
        val id: String,
        val kind: Kind,
        val fireAt: Long,
        val title: String,
        val body: String,
        val route: Route,
        val reminderId: String? = null,
        val countdownId: String? = null,
    )

    /** Los avisos de un evento salen la víspera a esta hora… */
    const val EVENT_HOUR = 20
    /** …y las ideas, a esta otra. */
    const val TIP_HOUR = 19
    /** Lo mínimo sin abrir la app antes del primer aviso. */
    const val QUIET_MS = 20L * 60 * 60 * 1000
    /** Días sin abrir la app tras los que llega una idea. */
    val TIP_DAYS = listOf(3L, 7L, 14L)
    /** Hasta dónde se mira hacia delante. */
    const val HORIZON_MS = 15L * 24 * 60 * 60 * 1000
    const val MAX_EVENT_NUDGES = 3
    const val MAX_NUDGES = 5

    /** Como mucho un aviso por día y [MAX_NUDGES] en total. Un evento gana a una idea el mismo día. */
    fun plan(
        now: Long,
        lastActive: Long,
        events: List<Event>,
        tips: List<Tip>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Nudge> {
        val earliest = maxOf(now, lastActive + QUIET_MS)
        val latest = now + HORIZON_MS
        val takenDays = mutableSetOf<LocalDate>()
        val nudges = mutableListOf<Nudge>()

        fun at(day: LocalDate, hour: Int): Long = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

        for (event in events.sortedBy { it.start }) {
            if (nudges.size >= MAX_EVENT_NUDGES) break
            val fire = at(dayOf(event.start).minusDays(1), EVENT_HOUR)
            if (fire < earliest || fire > latest || fire >= event.start) continue
            if (!takenDays.add(dayOf(fire))) continue
            nudges += Nudge("event.${event.id}", Kind.EVENT, fire, event.title, event.body, event.route, event.reminderId, event.countdownId)
        }

        var remaining = tips
        val lastActiveDay = dayOf(lastActive)
        for (days in TIP_DAYS) {
            val tip = remaining.firstOrNull() ?: break
            val day = lastActiveDay.plusDays(days)
            val fire = at(day, TIP_HOUR)
            if (fire < earliest || fire > latest) continue
            if (!takenDays.add(day)) continue
            remaining = remaining.drop(1)
            nudges += Nudge("tip.${tip.id}", Kind.TIP, fire, tip.title, tip.body, tip.route)
        }

        return nudges.sortedBy { it.fireAt }.take(MAX_NUDGES)
    }

    /** Las ideas sin las que ya salieron, mientras queden otras. */
    fun pendingTips(tips: List<Tip>, shown: Set<String>): List<Tip> =
        tips.filter { it.id !in shown }.ifEmpty { tips }
}
