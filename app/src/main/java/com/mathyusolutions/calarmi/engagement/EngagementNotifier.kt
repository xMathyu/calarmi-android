package com.mathyusolutions.calarmi.engagement

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mathyusolutions.calarmi.CalarmiApp
import com.mathyusolutions.calarmi.MainActivity
import com.mathyusolutions.calarmi.R
import com.mathyusolutions.calarmi.domain.nextOccurrence
import com.mathyusolutions.calarmi.engagement.EngagementPlanner.Route
import com.mathyusolutions.calarmi.model.ReminderCategory
import com.mathyusolutions.calarmi.ui.navigation.HomeTab
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Avisos para volver a la app (el `EngagementNotifications` de iOS): la víspera
 * de un evento con alarma y, de vez en cuando, una idea para usarla mejor.
 *
 * Se reprograman cada vez que la app pasa a primer o segundo plano, contando
 * desde ese momento: quien la usa a diario no recibe ninguno. Cada aviso es un
 * trabajo de WorkManager que, al llegar su hora, vuelve a mirar si todavía toca.
 */
object EngagementNotifier {
    const val CHANNEL = "engagement"
    private const val TAG = "engagement"
    private const val PREFS = "engagement"
    private const val KEY_LAST_ACTIVE = "lastActiveAt"
    private const val KEY_SHOWN_TIPS = "shownTips"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.engagement_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = context.getString(R.string.engagement_channel_desc)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun prefs(context: Context) =
        CalarmiApp.container(context).storage.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** La persona está usando la app: los avisos cuentan desde ahora. */
    fun markActive(context: Context, now: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(KEY_LAST_ACTIVE, now).apply()
    }

    fun lastActive(context: Context): Long? =
        prefs(context).getLong(KEY_LAST_ACTIVE, 0L).takeIf { it > 0 }

    /** Quita los avisos que estén esperando (al apagar el ajuste). */
    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
    }

    /** Borra lo programado y vuelve a programar desde la última vez que se usó la app. */
    suspend fun reschedule(context: Context, now: Long = System.currentTimeMillis()) {
        cancelAll(context)
        val container = CalarmiApp.container(context)
        val settings = container.settings.current
        if (!settings.engagementNotificationsEnabled || !settings.onboardingCompleted) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val reminders = container.database.reminders().all()
        val countdowns = container.database.countdowns().all()
        val horizonEnd = now + EngagementPlanner.HORIZON_MS
        val events = mutableListOf<EngagementPlanner.Event>()
        fun time(ms: Long): String = DateFormat.getTimeFormat(context).format(Date(ms))

        // Del calendario, solo los eventos que tienen alarma.
        if (settings.alarmsEnabled) {
            runCatching { container.calendar.alarmEvents(now, horizonEnd) }.getOrDefault(emptyList())
                .filter { it.begin > now && it.leadTimes.isNotEmpty() }
                .forEach { event ->
                    val title = event.title.ifBlank { context.getString(R.string.engagement_untitled_event) }
                    events += EngagementPlanner.Event(
                        id = "calendar.${event.eventId}.${event.begin}",
                        start = event.begin,
                        title = context.getString(R.string.engagement_tomorrow, title),
                        body = context.getString(R.string.engagement_event_body, time(event.begin)),
                        route = Route.CALENDAR,
                    )
                }
        }

        // Cumpleaños, aniversarios y eventos propios, salvo los que ya avisan con
        // medio día o más de anticipación.
        val dated = setOf(ReminderCategory.BIRTHDAY, ReminderCategory.ANNIVERSARY, ReminderCategory.EVENT)
        for (reminder in reminders) {
            if (!settings.alarmsEnabled || !reminder.isEnabled || reminder.category !in dated) continue
            if (reminder.leadTimes.any { it.seconds >= 12 * 60 * 60 }) continue
            val next = reminder.nextOccurrence(now) ?: continue
            if (next >= horizonEnd) continue
            val title = reminder.title.ifBlank { context.getString(reminder.category.titleRes) }
            val ring = next - reminder.sortedLeadTimes.last().millis
            events += EngagementPlanner.Event(
                id = "reminder.${reminder.id}",
                start = next,
                title = context.getString(R.string.engagement_tomorrow, title),
                body = context.getString(R.string.engagement_reminder_body, time(ring)),
                route = Route.ALARMS,
                reminderId = reminder.id,
            )
        }

        for (countdown in countdowns) {
            val target = countdown.target(now)
            if (target <= now || target >= horizonEnd) continue
            val title = countdown.title.ifBlank { context.getString(R.string.sharing_kind_countdown) }
            events += EngagementPlanner.Event(
                id = "countdown.${countdown.id}",
                start = target,
                title = context.getString(R.string.engagement_tomorrow, title),
                body = context.getString(R.string.engagement_countdown_body),
                route = Route.COUNTDOWNS,
                countdownId = countdown.id,
            )
        }

        val tips = EngagementPlanner.pendingTips(
            tipCatalog(
                context,
                hasReminders = reminders.isNotEmpty(),
                calendarOn = settings.calendarAlarmsEnabled,
                hasChallenge = reminders.any { it.challenge != null },
                hasBirthday = reminders.any { it.category == ReminderCategory.BIRTHDAY },
                hasCountdowns = countdowns.isNotEmpty(),
            ),
            shownTips(context),
        )
        val plan = EngagementPlanner.plan(now, lastActive(context) ?: now, events, tips)

        val wm = WorkManager.getInstance(context)
        for (nudge in plan) {
            val request = OneTimeWorkRequestBuilder<EngagementWorker>()
                .setInitialDelay((nudge.fireAt - now).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                .setInputData(
                    workDataOf(
                        IN_ID to nudge.id,
                        IN_KIND to nudge.kind.name,
                        IN_TITLE to nudge.title,
                        IN_BODY to nudge.body,
                        IN_ROUTE to nudge.route.name,
                        IN_REMINDER to nudge.reminderId,
                        IN_COUNTDOWN to nudge.countdownId,
                    ),
                )
                .addTag(TAG)
                .build()
            wm.enqueueUniqueWork("engagement:${nudge.id}", ExistingWorkPolicy.REPLACE, request)
        }
    }

    /** Primero las ideas que encajan con lo que la persona todavía no ha probado. */
    private fun tipCatalog(
        context: Context,
        hasReminders: Boolean,
        calendarOn: Boolean,
        hasChallenge: Boolean,
        hasBirthday: Boolean,
        hasCountdowns: Boolean,
    ): List<EngagementPlanner.Tip> {
        fun tip(id: String, title: Int, body: Int, route: Route) =
            EngagementPlanner.Tip(id, context.getString(title), context.getString(body), route)
        return buildList {
            if (!hasReminders) add(tip("first-alarm", R.string.engagement_tip_first_alarm_title, R.string.engagement_tip_first_alarm_body, Route.ASSISTANT))
            if (!calendarOn) add(tip("calendar", R.string.engagement_tip_calendar_title, R.string.engagement_tip_calendar_body, Route.SETTINGS))
            if (!hasChallenge) add(tip("challenge", R.string.engagement_tip_challenge_title, R.string.engagement_tip_challenge_body, Route.NEW_ALARM))
            if (!hasBirthday) add(tip("birthday", R.string.engagement_tip_birthday_title, R.string.engagement_tip_birthday_body, Route.NEW_ALARM))
            if (!hasCountdowns) add(tip("countdown", R.string.engagement_tip_countdown_title, R.string.engagement_tip_countdown_body, Route.COUNTDOWNS))
            add(tip("assistant", R.string.engagement_tip_assistant_title, R.string.engagement_tip_assistant_body, Route.ASSISTANT))
            add(tip("share", R.string.engagement_tip_share_title, R.string.engagement_tip_share_body, Route.ALARMS))
            add(tip("widget", R.string.engagement_tip_widget_title, R.string.engagement_tip_widget_body, Route.ALARMS))
        }
    }

    private fun shownTips(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_SHOWN_TIPS, emptySet())!!.toSet()

    private fun rememberTip(context: Context, nudgeId: String) {
        val id = nudgeId.removePrefix("tip.")
        prefs(context).edit().putStringSet(KEY_SHOWN_TIPS, shownTips(context) + id).apply()
    }

    /** A dónde lleva tocar el aviso: la alarma o cuenta regresiva, o la pestaña que toca. */
    private fun openIntent(context: Context, route: Route, reminderId: String?, countdownId: String?): Intent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return when {
            reminderId != null -> intent.setAction(MainActivity.ACTION_OPEN_REMINDER).putExtra(MainActivity.EXTRA_ID, reminderId)
            countdownId != null -> intent.setAction(MainActivity.ACTION_OPEN_COUNTDOWN).putExtra(MainActivity.EXTRA_ID, countdownId)
            route == Route.NEW_ALARM -> intent.setAction(MainActivity.ACTION_NEW_ALARM)
            else -> {
                val tab = when (route) {
                    Route.CALENDAR -> HomeTab.CALENDAR
                    Route.COUNTDOWNS -> HomeTab.COUNTDOWNS
                    Route.ASSISTANT -> HomeTab.ASSISTANT
                    Route.SETTINGS -> HomeTab.SETTINGS
                    Route.ALARMS, Route.NEW_ALARM -> HomeTab.ALARMS
                }
                intent.setAction(MainActivity.ACTION_OPEN_TAB).putExtra(MainActivity.EXTRA_TAB, tab.name)
            }
        }
    }

    /** Muestra el aviso si todavía toca: el ajuste sigue encendido y la app no se abrió hace poco. */
    internal fun deliver(context: Context, data: androidx.work.Data, now: Long = System.currentTimeMillis()) {
        val settings = CalarmiApp.container(context).settings.current
        if (!settings.engagementNotificationsEnabled) return
        val last = lastActive(context)
        if (last != null && now - last < EngagementPlanner.QUIET_MS) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val id = data.getString(IN_ID) ?: return
        val title = data.getString(IN_TITLE) ?: return
        val body = data.getString(IN_BODY) ?: return
        val route = runCatching { Route.valueOf(data.getString(IN_ROUTE)!!) }.getOrDefault(Route.ALARMS)
        val isEvent = data.getString(IN_KIND) == EngagementPlanner.Kind.EVENT.name
        val open = PendingIntent.getActivity(
            context,
            id.hashCode(),
            openIntent(context, route, data.getString(IN_REMINDER), data.getString(IN_COUNTDOWN)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(if (isEvent) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setGroup("engagement")
            .setContentIntent(open)
            .build()
        val posted = runCatching { NotificationManagerCompat.from(context).notify("engagement", 0, notification) }.isSuccess
        if (posted && !isEvent) rememberTip(context, id)
    }

    internal const val IN_ID = "id"
    internal const val IN_KIND = "kind"
    internal const val IN_TITLE = "title"
    internal const val IN_BODY = "body"
    internal const val IN_ROUTE = "route"
    internal const val IN_REMINDER = "reminder_id"
    internal const val IN_COUNTDOWN = "countdown_id"
}

/** Llega la hora de un aviso: lo muestra si todavía toca. */
class EngagementWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        EngagementNotifier.deliver(applicationContext, inputData)
        return Result.success()
    }
}
