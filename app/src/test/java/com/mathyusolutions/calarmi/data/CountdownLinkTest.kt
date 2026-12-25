package com.mathyusolutions.calarmi.data

import com.mathyusolutions.calarmi.model.CountdownPrefill
import com.mathyusolutions.calarmi.model.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** La unión de una alarma con su cuenta regresiva no se pierde al guardar. */
class CountdownLinkTest {
    @Test fun newAlarmKeepsTheCountdownItWasCreatedFrom() {
        val created = Reminder(id = "a", title = "Concierto", countdownId = "c1")
        assertEquals("c1", created.keepingSyncFields(null).countdownId)
    }

    @Test fun editingKeepsTheStoredLink() {
        // El editor (o un cambio de una persona de confianza) no trae la unión: manda la guardada.
        val stored = Reminder(id = "a", title = "Concierto", countdownId = "c1")
        val edited = Reminder(id = "a", title = "Concierto (pista)")
        assertEquals("c1", edited.keepingSyncFields(stored).countdownId)
        assertEquals("Concierto (pista)", edited.keepingSyncFields(stored).title)
    }

    @Test fun unlinkedStaysUnlinked() {
        val stored = Reminder(id = "a", title = "Despertar")
        assertNull(Reminder(id = "a", title = "Despertar", countdownId = "c1").keepingSyncFields(stored).countdownId)
    }

    @Test fun editingKeepsWhoItRingsFor() {
        val stored = Reminder(id = "a", title = "Concierto", countdownId = "c1", countdownForAll = true)
        assertEquals(true, Reminder(id = "a", title = "Concierto (pista)").keepingSyncFields(stored).countdownForAll)
    }

    @Test fun prefillWithoutAlarmStillDecodes() {
        // Un estado de navegación guardado antes de existir `reminderId`.
        val prefill = AppJson.decodeFromString(CountdownPrefill.serializer(), """{"title":"Viaje","date":1}""")
        assertNull(prefill.reminderId)
        val roundTrip = AppJson.decodeFromString(
            CountdownPrefill.serializer(),
            AppJson.encodeToString(CountdownPrefill.serializer(), prefill.copy(reminderId = "a")),
        )
        assertEquals("a", roundTrip.reminderId)
    }
}
