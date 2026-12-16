package com.mathyusolutions.calarmi.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Lo que hizo Calarmi con las alarmas (cuándo programó la próxima, cuándo
 * disparó y qué sonó, qué falló) y con lo compartido, guardado en el teléfono
 * para verlo y enviarlo desde Ajustes › Diagnóstico. Es el `ShareDiagnostics`
 * de iOS: logcat no lo ve quien usa la app, y sin esto un «no sonó» de otra
 * persona no se podía investigar (2026-12-15, horarios extra).
 *
 * Vive en el almacenamiento protegido por dispositivo, como el resto del motor:
 * una alarma puede dispararse antes del primer desbloqueo.
 */
object Diagnostics {
    private const val MAX_LINES = 200
    private const val KEY = "lines"
    private val stamp = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")
    private val short = DateTimeFormatter.ofPattern("dd/MM HH:mm")
    private val lock = Any()
    @Volatile private var prefs: SharedPreferences? = null

    fun init(storage: Context) {
        prefs = storage.getSharedPreferences("diagnostics", Context.MODE_PRIVATE)
    }

    /** Anota `message` con la hora (y lo manda a logcat). Con `error`, también su tipo y mensaje. */
    fun log(tag: String, message: String, error: Throwable? = null) {
        if (error == null) Log.i(tag, message) else Log.w(tag, message, error)
        val store = prefs ?: return
        val detail = error?.let { " — ${it.javaClass.simpleName}: ${it.message}" }.orEmpty()
        val line = LocalDateTime.now().format(stamp) + "  " + (message + detail).replace('\n', ' ')
        synchronized(lock) {
            val lines = (entries() + line).takeLast(MAX_LINES)
            store.edit().putString(KEY, lines.joinToString("\n")).apply()
        }
    }

    /** De la más antigua a la más reciente. */
    fun entries(): List<String> =
        prefs?.getString(KEY, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()

    fun clear() = synchronized(lock) {
        prefs?.edit()?.remove(KEY)?.apply()
        Unit
    }

    /** Un instante para una línea del registro: «15/12 20:00». */
    fun at(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(short)
}
