package com.mathyusolutions.calarmi.alarm

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import com.mathyusolutions.calarmi.data.Diagnostics
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.mathyusolutions.calarmi.CalarmiApp
import com.mathyusolutions.calarmi.data.AppJson
import com.mathyusolutions.calarmi.model.AlarmTone
import com.mathyusolutions.calarmi.model.WakeChallenge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

/**
 * El servicio que hace sonar las alarmas: tono en bucle, vibración y la
 * notificación de pantalla completa. Sigue sonando hasta que se detiene, se
 * pospone, se resuelve el reto o llega el tope (10 min, o 30 con reto).
 */
class RingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var player: TonePlayer
    private lateinit var vibrator: AlarmVibrator
    private var wakeLock: PowerManager.WakeLock? = null
    private var playingKey: String? = null
    private var muted = false
    private val timeout = Runnable { onTimeout() }
    private val unmute = Runnable { setMuted(false) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        val container = CalarmiApp.container(this)
        player = TonePlayer(this, container.importedTones)
        vibrator = AlarmVibrator(this)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Calarmi:ring")
            .apply { acquire(WakeChallenge.MAX_RING_MILLIS + 60_000) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val key = intent?.getStringExtra(EXTRA_KEY)
        when (intent?.action) {
            ACTION_RING -> {
                val json = intent.getStringExtra(EXTRA_ITEMS)
                val items = json?.let { runCatching { AppJson.decodeFromString(ListSerializer(RingItem.serializer()), it) }.getOrNull() }.orEmpty()
                // Una alarma que vuelve a sonar reemplaza a su versión anterior.
                val sources = items.map { it.sourceId }.toSet()
                RingingState.set(RingingState.queue.value.filter { it.sourceId !in sources } + items)
            }
            ACTION_STOP, ACTION_SOLVED -> key?.let(::stopItem)
            ACTION_SNOOZE -> key?.let(::snoozeItem)
            ACTION_MUTE -> setMuted(true)
            ACTION_UNMUTE -> setMuted(false)
        }
        // La notificación solo se vuelve a publicar cuando llega algo nuevo que sonar
        // (lo exige `startForegroundService`) o cambia lo que suena; si no, aparecería
        // de nuevo encima del reto cada vez que la pantalla silencia el tono.
        refresh(repost = intent?.action == ACTION_RING)
        return START_NOT_STICKY
    }

    /** Pone en marcha (o actualiza) lo que suena según la cola. */
    private fun refresh(repost: Boolean = false) {
        val current = RingingState.current
        if (current == null) {
            stopEverything()
            return
        }
        val settings = CalarmiApp.container(this).settings.current
        if (repost || playingKey != current.key) {
            val notification = AlarmNotifications.ringing(this, current, settings.snooze.seconds / 60)
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED else 0
            try {
                ServiceCompat.startForeground(this, AlarmNotifications.ID_RINGING, notification, type)
            } catch (e: Exception) {
                Diagnostics.log(TAG, "No se pudo pasar a primer plano", e)
            }
        }
        if (playingKey != current.key) {
            // Con la app abierta, Android enseña un aviso flotante en vez de la
            // pantalla completa: se abre la pantalla de la alarma directamente.
            if (androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                runCatching { startActivity(RingingActivity.intent(this)) }
            }
            playingKey = current.key
            muted = false
            handler.removeCallbacks(unmute)
            player.play(AlarmTone.fromRaw(current.toneRaw) ?: AlarmTone.DEFAULT)
            if (settings.vibrate) vibrator.start()
            handler.removeCallbacks(timeout)
            val limit = if (current.challenge != null) WakeChallenge.MAX_RING_MILLIS else PLAIN_RING_MILLIS
            handler.postDelayed(timeout, limit)
        }
    }

    private fun stopItem(key: String) {
        val item = RingingState.queue.value.firstOrNull { it.key == key } ?: return
        val container = CalarmiApp.container(this)
        Diagnostics.log(TAG, "«${item.title}» detenida")
        // «Detener» calla todo lo de la misma alarma: lo que suena y lo pospuesto.
        container.alarmState.clearSnoozes(item.sourceId)
        RingingState.set(RingingState.queue.value.filter { it.sourceId != item.sourceId })
        if (playingKey == key) playingKey = null
        scope.launch(Dispatchers.Default) { container.planner.reschedule() }
    }

    private fun snoozeItem(key: String) {
        val item = RingingState.queue.value.firstOrNull { it.key == key } ?: return
        val container = CalarmiApp.container(this)
        val at = System.currentTimeMillis() + container.settings.current.snooze.millis
        container.alarmState.addSnooze(item, at)
        Diagnostics.log(TAG, "«${item.title}» pospuesta hasta las ${Diagnostics.at(at)}")
        RingingState.set(RingingState.queue.value.filter { it.sourceId != item.sourceId })
        if (playingKey == key) playingKey = null
        scope.launch(Dispatchers.Default) { container.planner.reschedule() }
    }

    /** Mientras se resuelve el reto, el tono calla; si pasan 3 minutos sin resolverlo, vuelve. */
    private fun setMuted(value: Boolean) {
        if (muted == value) return
        muted = value
        handler.removeCallbacks(unmute)
        if (value) {
            player.pause()
            vibrator.stop()
            handler.postDelayed(unmute, CHALLENGE_QUIET_MILLIS)
        } else if (RingingState.current != null) {
            player.resume()
            if (CalarmiApp.container(this).settings.current.vibrate) vibrator.start()
        }
    }

    private fun onTimeout() {
        val current = RingingState.current ?: return
        Diagnostics.log(TAG, "«${current.title}» se calló sola: nadie la detuvo")
        AlarmNotifications.showMissed(this, current)
        RingingState.set(RingingState.queue.value.filter { it.sourceId != current.sourceId })
        playingKey = null
        refresh()
    }

    private fun stopEverything() {
        handler.removeCallbacksAndMessages(null)
        player.stop()
        vibrator.stop()
        playingKey = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        player.stop()
        vibrator.stop()
        wakeLock?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RingService"
        const val ACTION_RING = "com.mathyusolutions.calarmi.ring.RING"
        const val ACTION_STOP = "com.mathyusolutions.calarmi.ring.STOP"
        const val ACTION_SNOOZE = "com.mathyusolutions.calarmi.ring.SNOOZE"
        const val ACTION_SOLVED = "com.mathyusolutions.calarmi.ring.SOLVED"
        const val ACTION_MUTE = "com.mathyusolutions.calarmi.ring.MUTE"
        const val ACTION_UNMUTE = "com.mathyusolutions.calarmi.ring.UNMUTE"
        const val EXTRA_ITEMS = "items"
        const val EXTRA_KEY = "key"
        private const val PLAIN_RING_MILLIS = 10L * 60 * 1000
        private const val CHALLENGE_QUIET_MILLIS = 3L * 60 * 1000

        /** Si el servicio está vivo (los mensajes a uno detenido no deben recrearlo). */
        @Volatile
        var isRunning = false
            private set

        /**
         * Hace sonar `items`. Si Android no deja arrancar el servicio (raro: el
         * disparo de una alarma exacta lo permite), al menos sale una
         * notificación de alarma con sonido para que no se pierda en silencio.
         */
        fun ring(context: Context, items: List<RingItem>) {
            val intent = Intent(context, RingService::class.java)
                .setAction(ACTION_RING)
                .putExtra(EXTRA_ITEMS, AppJson.encodeToString(ListSerializer(RingItem.serializer()), items))
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Diagnostics.log(TAG, "No se pudo arrancar el servicio de alarma: sale solo la notificación", e)
                items.forEach { AlarmNotifications.showFallback(context, it) }
            }
        }

        fun send(context: Context, action: String, key: String? = null) {
            if (!isRunning) return
            runCatching { context.startService(Intent(context, RingService::class.java).setAction(action).putExtra(EXTRA_KEY, key)) }
        }

        fun actionIntent(context: Context, action: String, key: String): PendingIntent = PendingIntent.getService(
            context, (action + key).hashCode(),
            Intent(context, RingService::class.java).setAction(action).putExtra(EXTRA_KEY, key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
