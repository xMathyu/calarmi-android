package com.mathyusolutions.calarmi.data

import com.mathyusolutions.calarmi.model.CountdownEvent
import com.mathyusolutions.calarmi.model.Reminder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Las tablas en memoria, con las mismas condiciones que las consultas de `AppDatabase.kt`. */
class FakeReminderDao : ReminderDao {
    private val rows = MutableStateFlow<Map<String, Reminder>>(emptyMap())
    private fun list() = rows.value.values.sortedBy { it.date }
    private fun update(where: (Reminder) -> Boolean, change: (Reminder) -> Reminder) {
        rows.value = rows.value.mapValues { (_, r) -> if (where(r)) change(r) else r }
    }

    override fun observeAll(): Flow<List<Reminder>> = rows.map { it.values.sortedBy { r -> r.date } }
    override suspend fun all() = list()
    override suspend fun byId(id: String) = rows.value[id]
    override fun observe(id: String): Flow<Reminder?> = rows.map { it[id] }
    override suspend fun upsert(reminder: Reminder) { rows.value += reminder.id to reminder }
    override suspend fun delete(reminder: Reminder) = deleteById(reminder.id)
    override suspend fun deleteById(id: String) { rows.value -= id }
    override suspend fun clearCustomCategory(categoryId: String) = update({ it.customCategoryId == categoryId }) { it.copy(customCategoryId = null) }
    override suspend fun received() = list().filter { it.isReceivedShare }
    override suspend fun sharedByMe() = list().filter { it.shareId != null && !it.isReceivedShare }
    override suspend fun own() = list().filter { !it.isReceivedShare }
    override suspend fun setShare(id: String, shareId: String?, photoRevision: Long) =
        update({ it.id == id }) { it.copy(shareId = shareId, sharePhotoRevision = photoRevision) }
    override fun observeForCountdown(countdownId: String): Flow<List<Reminder>> =
        rows.map { all -> all.values.filter { it.countdownId == countdownId }.sortedBy { it.date } }
    override suspend fun ofCountdown(countdownId: String) = list().filter { it.countdownId == countdownId }
    override suspend fun forAll(countdownId: String) =
        list().filter { it.countdownId == countdownId && it.countdownForAll && !it.isReceivedShare }.sortedWith(compareBy({ it.createdAt }, { it.id }))
    override suspend fun cameWith(countdownId: String) =
        list().filter { it.isReceivedShare && it.shareId == countdownId && it.id != countdownId }
    override suspend fun setCountdown(id: String, countdownId: String?, forAll: Boolean) =
        update({ it.id == id }) { it.copy(countdownId = countdownId, countdownForAll = forAll) }
    override suspend fun clearCountdown(countdownId: String) =
        update({ it.countdownId == countdownId }) { it.copy(countdownId = null, countdownForAll = false) }
}

class FakeCountdownDao : CountdownDao {
    private val rows = MutableStateFlow<Map<String, CountdownEvent>>(emptyMap())
    private fun list() = rows.value.values.sortedBy { it.date }
    private fun update(id: String, change: (CountdownEvent) -> CountdownEvent) {
        rows.value[id]?.let { rows.value += id to change(it) }
    }

    override fun observeAll(): Flow<List<CountdownEvent>> = rows.map { it.values.sortedBy { c -> c.date } }
    override suspend fun all() = list()
    override suspend fun byId(id: String) = rows.value[id]
    override fun observe(id: String): Flow<CountdownEvent?> = rows.map { it[id] }
    override suspend fun upsert(event: CountdownEvent) { rows.value += event.id to event }
    override suspend fun deleteById(id: String) { rows.value -= id }
    override suspend fun received() = list().filter { it.isReceivedShare }
    override suspend fun sharedByMe() = list().filter { it.shareId != null && !it.isReceivedShare }
    override suspend fun setShare(id: String, shareId: String?, photoRevision: Long) =
        update(id) { it.copy(shareId = shareId, sharePhotoRevision = photoRevision) }
    override suspend fun setDismissedAlarms(id: String, ids: String?) = update(id) { it.copy(dismissedAlarms = ids) }
    override suspend fun reapply(id: String) = update(id) { if (it.isReceivedShare) it.copy(shareRevision = 0) else it }
}
