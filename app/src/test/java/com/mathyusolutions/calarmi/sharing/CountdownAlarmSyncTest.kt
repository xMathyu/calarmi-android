package com.mathyusolutions.calarmi.sharing

import com.mathyusolutions.calarmi.data.CountdownRepository
import com.mathyusolutions.calarmi.data.CountdownSaver
import com.mathyusolutions.calarmi.data.FakeCountdownDao
import com.mathyusolutions.calarmi.data.FakeReminderDao
import com.mathyusolutions.calarmi.data.ReminderRepository
import com.mathyusolutions.calarmi.data.SyncHooks
import com.mathyusolutions.calarmi.domain.CountdownAlarms
import com.mathyusolutions.calarmi.model.AlarmLeadTime
import com.mathyusolutions.calarmi.model.CountdownEvent
import com.mathyusolutions.calarmi.model.CustomCategory
import com.mathyusolutions.calarmi.model.Reminder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Una cuenta regresiva entre dos teléfonos: el de quien la crea y el de quien la
 * acepta, con los repositorios y la traducción de verdad y el share en memoria.
 */
class CountdownAlarmSyncTest {
    /** `shares/{id}`: lo que hay en la nube (`countdown`) y su revisión. */
    private class Share {
        var countdown: Map<String, Any>? = null
        var revision = 0L
    }

    private class Phone(share: Share? = null) {
        val reminders = FakeReminderDao()
        val countdowns = FakeCountdownDao()

        /** Lo mismo que `SharingService.hooks`: volver a subir la cuenta con su lista de alarmas. */
        val hooks = object : SyncHooks {
            private fun push(countdownId: String?) = runBlocking {
                val event = countdownId?.let { countdowns.byId(it) } ?: return@runBlocking
                if (share == null || !event.isSharedByMe) return@runBlocking
                share.countdown = ShareMapping.countdownMap(event, reminders.forAll(event.id).map { ShareMapping.countdownAlarmMap(it, null) })
                share.revision += 1
            }
            override fun reminderSaved(saved: Reminder, previous: Reminder?, withCountdown: Boolean) {
                if (withCountdown && (saved.countdownForAll || previous?.countdownForAll == true)) push(saved.countdownId)
            }
            override fun reminderDeleted(deleted: Reminder, withCountdown: Boolean) {
                if (withCountdown && deleted.countdownForAll) push(deleted.countdownId)
            }
            override fun countdownSaved(saved: CountdownEvent, previous: CountdownEvent?) = push(saved.id)
        }
        val alarms = ReminderRepository(reminders, countdowns, {}, { hooks }) {}
        val events = CountdownRepository(countdowns, reminders, {}, { hooks }) {}
        val saver = CountdownSaver(events, alarms, reminders)
        val categories = mutableListOf<CustomCategory>()
        val sync = CountdownAlarmSync(reminders, countdowns, {}, { categories += it })

        /** Lo que hace `SharingService.applyReceivedCountdown`. */
        suspend fun receive(share: Share): CountdownAlarmSync.Changes {
            val local = countdowns.byId("c1")
            if (local != null && local.shareRevision == share.revision) return CountdownAlarmSync.Changes()
            val remote = ShareMapping.countdown("c1", share.countdown)!!
            countdowns.upsert(remote.copy(shareId = "c1", isReceivedShare = true, sharedByName = "Ana", shareRevision = share.revision, dismissedAlarms = local?.dismissedAlarms))
            return sync.apply("c1", share.countdown, "Ana")
        }
    }

    private val hour = 3_600_000L
    private val start = System.currentTimeMillis() / 60_000 * 60_000 + 240 * hour
    private val event = CountdownEvent(id = "c1", title = "Concierto", date = start, includesTime = true, iconValue = "🎤")
    private val timeId = CountdownAlarms.timeAlarmId("c1")
    private val share = Share()
    private val ana = Phone(share)
    private val beto = Phone()

    /** Ana la crea con hora e invita; Beto acepta. */
    private suspend fun invited() {
        ana.saver.save(event, alarmWasOn = false, alarmIsOn = true)
        ana.countdowns.setShare("c1", "c1", 0)
        ana.hooks.countdownSaved(ana.countdowns.byId("c1")!!, null)
        beto.receive(share)
    }

    private suspend fun addAlarm(id: String, title: String, forAll: Boolean) =
        ana.alarms.save(Reminder(id = id, title = title, date = start - 2 * hour, countdownId = "c1"), forAll = forAll)

    @Test fun invitingCreatesTheAlarmOnTheOtherPhone() = runBlocking {
        invited()
        val alarm = beto.reminders.byId(timeId)!!
        assertEquals(start, alarm.date)
        assertEquals("Concierto", alarm.title)
        assertEquals("🎤", alarm.symbolName)
        assertEquals("Ana", alarm.sharedByName)
        assertEquals("c1", alarm.countdownId)
        assertTrue(alarm.isEnabled)
        assertTrue(alarm.cameWithCountdown)
        // Es de Ana: en el teléfono de Beto no cuenta como propia.
        assertTrue(beto.reminders.own().isEmpty())
    }

    @Test fun alarmsForEveryoneTravelAndPersonalOnesStay() = runBlocking {
        invited()
        addAlarm("mine", "Comprar hielo", forAll = false)
        assertTrue(beto.receive(share).added.isEmpty())
        assertNull(beto.reminders.byId("mine"))
        addAlarm("all", "Salir de casa", forAll = true)
        val changes = beto.receive(share)
        assertEquals(listOf("all"), changes.added.map { it.id })
        assertNotNull(beto.reminders.byId("all"))
        assertNull(beto.reminders.byId("mine"))
    }

    @Test fun changingWhoItIsForAddsAndRemovesIt() = runBlocking {
        invited()
        addAlarm("x", "Salir de casa", forAll = false)
        val alarm = ana.reminders.byId("x")!!
        ana.alarms.save(alarm, forAll = true)
        assertEquals(listOf("x"), beto.receive(share).added.map { it.id })
        ana.alarms.save(alarm, forAll = false)
        assertEquals(listOf("x"), beto.receive(share).removed.map { it.id })
        assertNull(beto.reminders.byId("x"))
        // En el teléfono de Ana sigue, ya solo suya.
        assertFalse(ana.reminders.byId("x")!!.countdownForAll)
    }

    @Test fun movingTheEventMovesEverybodysAlarmInOneChange() = runBlocking {
        invited()
        val before = share.revision
        ana.saver.save(event.copy(date = start + 24 * hour), alarmWasOn = true, alarmIsOn = true)
        assertEquals(before + 1, share.revision)
        val changes = beto.receive(share)
        assertEquals(listOf(timeId), changes.rescheduled.map { it.id })
        assertEquals(start + 24 * hour, beto.reminders.byId(timeId)!!.date)
        assertEquals(1, ana.reminders.all().size)
    }

    @Test fun aGuestTurnsItOffOnlyHereAndItStaysOff() = runBlocking {
        invited()
        beto.alarms.setEnabled(timeId, false)
        assertFalse(beto.reminders.byId(timeId)!!.isEnabled)
        assertTrue(ana.reminders.byId(timeId)!!.isEnabled)
        ana.saver.save(event.copy(date = start + hour), alarmWasOn = true, alarmIsOn = true)
        beto.receive(share)
        assertFalse(beto.reminders.byId(timeId)!!.isEnabled)
        assertEquals(start + hour, beto.reminders.byId(timeId)!!.date)
        // Y la vuelve a encender cuando quiera.
        beto.alarms.save(beto.reminders.byId(timeId)!!.copy(isEnabled = true))
        ana.saver.save(event.copy(date = start), alarmWasOn = true, alarmIsOn = true)
        beto.receive(share)
        assertTrue(beto.reminders.byId(timeId)!!.isEnabled)
    }

    @Test fun aGuestKeepsTheirOwnAlerts() = runBlocking {
        invited()
        beto.alarms.save(beto.reminders.byId(timeId)!!.copy(leadTimes = listOf(AlarmLeadTime.AT_START, AlarmLeadTime.entries.last())))
        ana.saver.save(event.copy(title = "Concierto (pista)"), alarmWasOn = true, alarmIsOn = true)
        beto.receive(share)
        val alarm = beto.reminders.byId(timeId)!!
        assertEquals("Concierto (pista)", alarm.title)
        assertEquals(2, alarm.leadTimes.size)
    }

    @Test fun aGuestRemovesItAndItDoesNotComeBack() = runBlocking {
        invited()
        beto.alarms.delete(timeId)
        ana.saver.save(event.copy(title = "Otro nombre"), alarmWasOn = true, alarmIsOn = true)
        beto.receive(share)
        assertNull(beto.reminders.byId(timeId))
        assertNotNull(beto.countdowns.byId("c1"))
        assertNotNull(ana.reminders.byId(timeId))
        // Volver a aceptar el enlace la trae de vuelta (`SharingService.acceptNow`).
        beto.countdowns.setDismissedAlarms("c1", null)
        beto.countdowns.reapply("c1")
        beto.receive(share)
        assertNotNull(beto.reminders.byId(timeId))
    }

    @Test fun leavingTheCountdownTakesItsAlarmsButNotTheirs() = runBlocking {
        invited()
        beto.alarms.save(Reminder(id = "own", title = "Llevar las entradas", date = start - hour, countdownId = "c1"))
        beto.events.delete("c1")
        assertEquals(listOf("own"), beto.reminders.all().map { it.id })
        assertNull(beto.reminders.byId("own")!!.countdownId)
    }

    @Test fun theOwnerDeletesTheCountdown() = runBlocking {
        invited()
        addAlarm("hand", "Salir de casa", forAll = true)
        beto.receive(share)
        ana.events.delete("c1")
        // Se va la que se creó sola; la que puso ella sigue sonando.
        assertEquals(listOf("hand"), ana.reminders.all().map { it.id })
        assertFalse(ana.reminders.byId("hand")!!.countdownForAll)
        assertEquals(2, beto.sync.removeAll("c1").size)
        assertTrue(beto.reminders.all().isEmpty())
    }

    @Test fun switchingOffTheTimeRemovesItEverywhere() = runBlocking {
        invited()
        ana.saver.save(event.copy(includesTime = false), alarmWasOn = true, alarmIsOn = true)
        assertTrue(ana.reminders.all().isEmpty())
        assertEquals(listOf(timeId), beto.receive(share).removed.map { it.id })
    }

    @Test fun aShareWrittenByAnOldVersionLeavesThemAsTheyWere() = runBlocking {
        invited()
        share.countdown = share.countdown!! - "alarms"
        share.revision += 1
        beto.receive(share)
        assertNotNull(beto.reminders.byId(timeId))
    }

    @Test fun oneAlsoSharedOnItsOwnIsLeftToItsOwnShare() = runBlocking {
        beto.reminders.upsert(Reminder(id = timeId, title = "Aparte", date = start, shareId = timeId, isReceivedShare = true))
        invited()
        val alarm = beto.reminders.byId(timeId)!!
        assertEquals("Aparte", alarm.title)
        assertFalse(alarm.cameWithCountdown)
        assertEquals("c1", alarm.countdownId)
        assertEquals(timeId, alarm.shareId)
    }

    @Test fun aCountdownMadeFromAnAlarmSharesThatAlarm() = runBlocking {
        ana.alarms.save(Reminder(id = "seed", title = "Vuelo", date = start))
        ana.saver.save(event, alarmWasOn = false, alarmIsOn = true, fromReminder = "seed")
        assertEquals(listOf("seed"), ana.reminders.all().map { it.id })
        val seed = ana.reminders.byId("seed")!!
        assertEquals("c1", seed.countdownId)
        assertTrue(seed.countdownForAll)
    }

    @Test fun aGuestsAlarmInAReceivedCountdownIsOnlyTheirs() = runBlocking {
        invited()
        val before = share.revision
        beto.alarms.save(Reminder(id = "own", title = "Mío", date = start - hour, countdownId = "c1"))
        assertEquals(before, share.revision)
        assertEquals(setOf(timeId, "own"), beto.reminders.ofCountdown("c1").map { it.id }.toSet())
    }

    @Test fun savingAnAlarmElsewhereKeepsWhoItIsFor() = runBlocking {
        // El asistente o una persona de confianza guardan sin saber para quién era.
        invited()
        addAlarm("all", "Salir de casa", forAll = true)
        ana.alarms.save(Reminder(id = "all", title = "Salir ya", date = start - hour))
        assertTrue(ana.reminders.byId("all")!!.countdownForAll)
        assertEquals("Salir ya", (ShareMapping.countdownAlarms(share.countdown)!!.first { it.first == "all" }.second)["title"])
    }
}
