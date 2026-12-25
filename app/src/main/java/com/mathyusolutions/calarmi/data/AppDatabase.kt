package com.mathyusolutions.calarmi.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mathyusolutions.calarmi.model.AlarmLeadTime
import com.mathyusolutions.calarmi.model.AlarmSchedule
import com.mathyusolutions.calarmi.model.AlarmTone
import com.mathyusolutions.calarmi.model.CountdownEvent
import com.mathyusolutions.calarmi.model.CustomCategory
import com.mathyusolutions.calarmi.model.RecurrenceRule
import com.mathyusolutions.calarmi.model.Reminder
import com.mathyusolutions.calarmi.model.WakeChallenge
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
}

class Converters {
    @TypeConverter fun recurrenceToJson(value: RecurrenceRule): String = AppJson.encodeToString(RecurrenceRule.serializer(), value)
    @TypeConverter fun recurrenceFromJson(value: String): RecurrenceRule =
        runCatching { AppJson.decodeFromString(RecurrenceRule.serializer(), value) }.getOrDefault(RecurrenceRule.Once)

    @TypeConverter fun leadTimesToString(value: List<AlarmLeadTime>): String = value.joinToString(",") { it.seconds.toString() }
    @TypeConverter fun leadTimesFromString(value: String): List<AlarmLeadTime> =
        value.split(",").mapNotNull { it.trim().toIntOrNull()?.let(AlarmLeadTime::fromSeconds) }
            .ifEmpty { listOf(AlarmLeadTime.AT_START) }

    @TypeConverter fun schedulesToJson(value: List<AlarmSchedule>): String =
        AppJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(AlarmSchedule.serializer()), value)
    @TypeConverter fun schedulesFromJson(value: String): List<AlarmSchedule> = runCatching {
        AppJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(AlarmSchedule.serializer()), value)
    }.getOrDefault(emptyList())

    @TypeConverter fun toneToString(value: AlarmTone?): String = value?.raw ?: ""
    @TypeConverter fun toneFromString(value: String): AlarmTone? = AlarmTone.fromRaw(value)

    @TypeConverter fun challengeToJson(value: WakeChallenge?): String =
        value?.let { AppJson.encodeToString(WakeChallenge.serializer(), it) } ?: ""
    @TypeConverter fun challengeFromJson(value: String): WakeChallenge? =
        if (value.isEmpty()) null else runCatching { AppJson.decodeFromString(WakeChallenge.serializer(), value) }.getOrNull()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY date")
    fun observeAll(): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders ORDER BY date")
    suspend fun all(): List<Reminder>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun byId(id: String): Reminder?

    @Query("SELECT * FROM reminders WHERE id = :id")
    fun observe(id: String): Flow<Reminder?>

    @Upsert suspend fun upsert(reminder: Reminder)
    @Delete suspend fun delete(reminder: Reminder)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE reminders SET customCategoryId = NULL WHERE customCategoryId = :categoryId")
    suspend fun clearCustomCategory(categoryId: String)

    /** Las que compartió otra persona. */
    @Query("SELECT * FROM reminders WHERE isReceivedShare = 1")
    suspend fun received(): List<Reminder>

    /** Las propias que están compartidas. */
    @Query("SELECT * FROM reminders WHERE shareId IS NOT NULL AND isReceivedShare = 0")
    suspend fun sharedByMe(): List<Reminder>

    /** Las propias (las que se ofrecen a las personas de confianza). */
    @Query("SELECT * FROM reminders WHERE isReceivedShare = 0")
    suspend fun own(): List<Reminder>

    @Query("UPDATE reminders SET shareId = :shareId, sharePhotoRevision = :photoRevision WHERE id = :id")
    suspend fun setShare(id: String, shareId: String?, photoRevision: Long)

    /** Las alarmas de una cuenta regresiva. */
    @Query("SELECT * FROM reminders WHERE countdownId = :countdownId ORDER BY date")
    fun observeForCountdown(countdownId: String): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders WHERE countdownId = :countdownId ORDER BY date")
    suspend fun ofCountdown(countdownId: String): List<Reminder>

    /** Las propias «para todos» de una cuenta: las que viajan dentro de su share. */
    @Query("SELECT * FROM reminders WHERE countdownId = :countdownId AND countdownForAll = 1 AND isReceivedShare = 0 ORDER BY createdAt, id")
    suspend fun forAll(countdownId: String): List<Reminder>

    /** Las que vinieron dentro de una cuenta recibida (ver `Reminder.cameWithCountdown`). */
    @Query("SELECT * FROM reminders WHERE isReceivedShare = 1 AND shareId = :countdownId AND id != :countdownId")
    suspend fun cameWith(countdownId: String): List<Reminder>

    @Query("UPDATE reminders SET countdownId = :countdownId, countdownForAll = :forAll WHERE id = :id")
    suspend fun setCountdown(id: String, countdownId: String?, forAll: Boolean)

    /** Se borró la cuenta: sus alarmas siguen, ya sueltas. */
    @Query("UPDATE reminders SET countdownId = NULL, countdownForAll = 0 WHERE countdownId = :countdownId")
    suspend fun clearCountdown(countdownId: String)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM custom_categories ORDER BY sortOrder, createdAt")
    fun observeAll(): Flow<List<CustomCategory>>

    @Query("SELECT * FROM custom_categories ORDER BY sortOrder, createdAt")
    suspend fun all(): List<CustomCategory>

    @Upsert suspend fun upsert(category: CustomCategory)
    @Delete suspend fun delete(category: CustomCategory)
}

@Dao
interface CountdownDao {
    @Query("SELECT * FROM countdowns ORDER BY date")
    fun observeAll(): Flow<List<CountdownEvent>>

    @Query("SELECT * FROM countdowns ORDER BY date")
    suspend fun all(): List<CountdownEvent>

    @Query("SELECT * FROM countdowns WHERE id = :id")
    suspend fun byId(id: String): CountdownEvent?

    @Query("SELECT * FROM countdowns WHERE id = :id")
    fun observe(id: String): Flow<CountdownEvent?>

    @Upsert suspend fun upsert(event: CountdownEvent)

    @Query("DELETE FROM countdowns WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM countdowns WHERE isReceivedShare = 1")
    suspend fun received(): List<CountdownEvent>

    @Query("SELECT * FROM countdowns WHERE shareId IS NOT NULL AND isReceivedShare = 0")
    suspend fun sharedByMe(): List<CountdownEvent>

    @Query("UPDATE countdowns SET shareId = :shareId, sharePhotoRevision = :photoRevision WHERE id = :id")
    suspend fun setShare(id: String, shareId: String?, photoRevision: Long)

    @Query("UPDATE countdowns SET dismissedAlarms = :ids WHERE id = :id")
    suspend fun setDismissedAlarms(id: String, ids: String?)

    /** Que la próxima lectura vuelva a aplicar una recibida, aunque su revisión sea la misma. */
    @Query("UPDATE countdowns SET shareRevision = 0 WHERE id = :id AND isReceivedShare = 1")
    suspend fun reapply(id: String)
}

@Database(
    entities = [Reminder::class, CustomCategory::class, CountdownEvent::class],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun reminders(): ReminderDao
    abstract fun categories(): CategoryDao
    abstract fun countdowns(): CountdownDao

    companion object {
        /**
         * La base vive en el almacenamiento protegido por dispositivo: así una
         * alarma suena aunque el teléfono se haya reiniciado de noche y nadie lo
         * haya desbloqueado todavía (como el Reloj del sistema).
         */
        fun create(storage: Context): AppDatabase =
            Room.databaseBuilder(storage, AppDatabase::class.java, "calarmi.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()

        /**
         * v2: lo compartido por Firebase. Columnas nuevas en alarmas y cuentas
         * regresivas para saber cuáles están compartidas o se recibieron (y de
         * quién), qué revisión del dueño ya se aplicó y, en las alarmas
         * recibidas, los avisos propios. Nada se borra: las filas existentes
         * quedan como propias y sin compartir.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (table in listOf("reminders", "countdowns")) {
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `shareId` TEXT")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `isReceivedShare` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `sharedByName` TEXT")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `shareRevision` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `sharePhotoRevision` INTEGER NOT NULL DEFAULT 0")
                }
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `ownerLeadTimes` TEXT")
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `personalLeadTimes` TEXT")
            }
        }

        /** v3: a qué cuenta regresiva pertenece cada alarma. Las de antes quedan sueltas. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `countdownId` TEXT")
            }
        }

        /**
         * v4: las alarmas «para todos» de una cuenta regresiva. Las que ya había
         * quedan como estaban (solo de esta persona). Las cuentas recibidas se vuelven
         * a aplicar en la próxima lectura: pueden traer alarmas que la versión
         * anterior no veía.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `countdownForAll` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `mutedByMe` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `countdowns` ADD COLUMN `dismissedAlarms` TEXT")
                db.execSQL("UPDATE `countdowns` SET `shareRevision` = 0 WHERE `isReceivedShare` = 1")
            }
        }
    }
}
