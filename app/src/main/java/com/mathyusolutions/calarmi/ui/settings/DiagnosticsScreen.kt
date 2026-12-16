package com.mathyusolutions.calarmi.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.mathyusolutions.calarmi.BuildConfig
import com.mathyusolutions.calarmi.CalarmiApp
import com.mathyusolutions.calarmi.R
import com.mathyusolutions.calarmi.alarm.AlarmPermissions
import com.mathyusolutions.calarmi.data.Diagnostics
import com.mathyusolutions.calarmi.ui.components.ScreenScaffold
import com.mathyusolutions.calarmi.ui.components.SectionCard
import com.mathyusolutions.calarmi.ui.components.SettingRow
import com.mathyusolutions.calarmi.ui.theme.DS
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * Ajustes › Diagnóstico: el estado del teléfono que decide si una alarma suena
 * (permisos, batería, la próxima programada) y el registro de `Diagnostics`,
 * para compartirlo cuando alguien dice que una alarma no sonó.
 */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf(Diagnostics.entries()) }
    val summary by produceState<String?>(null) { value = diagnosticsSummary(context) }
    val copied = stringResource(R.string.diagnostics_copied)

    ScreenScaffold(title = stringResource(R.string.settings_diagnostics), onBack = onBack) {
        SectionCard {
            SettingRow(
                title = stringResource(R.string.diagnostics_share),
                icon = Icons.Filled.Share,
                onClick = {
                    scope.launch {
                        val text = diagnosticsSummary(context) + "\n\n" + lines.joinToString("\n")
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_SUBJECT, "Calarmi · " + context.getString(R.string.settings_diagnostics))
                            .putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(send, null))
                    }
                },
            )
            SettingRow(
                title = stringResource(R.string.diagnostics_copy),
                icon = Icons.Filled.ContentCopy,
                onClick = {
                    scope.launch {
                        val text = diagnosticsSummary(context) + "\n\n" + lines.joinToString("\n")
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Calarmi", text))
                        // Desde Android 13 el sistema ya confirma lo copiado.
                        if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                    }
                },
            )
            SettingRow(
                title = stringResource(R.string.diagnostics_clear),
                icon = Icons.Filled.Delete,
                iconTint = MaterialTheme.colorScheme.error,
                divider = false,
                enabled = lines.isNotEmpty(),
                onClick = {
                    Diagnostics.clear()
                    lines = emptyList()
                },
            )
        }

        summary?.let { text ->
            SectionCard {
                SelectionContainer {
                    Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(horizontal = DS.lg, vertical = DS.md))
                }
            }
        }

        SectionCard(footer = if (lines.isEmpty()) null else stringResource(R.string.diagnostics_footer)) {
            if (lines.isEmpty()) {
                Text(
                    stringResource(R.string.diagnostics_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = DS.lg, vertical = DS.md),
                )
            } else {
                SelectionContainer {
                    Column(Modifier.padding(horizontal = DS.lg, vertical = DS.md)) {
                        lines.forEach { line ->
                            Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Lo que hace falta saber del teléfono para entender el registro. En español y
 * sin traducir, como las líneas del registro: es para quien lo investiga.
 */
private suspend fun diagnosticsSummary(context: Context): String {
    val container = CalarmiApp.container(context)
    val reminders = container.reminders.all()
    val missing = AlarmPermissions.missing(context).map {
        when (it) {
            AlarmPermissions.Missing.NOTIFICATIONS -> "notificaciones"
            AlarmPermissions.Missing.EXACT_ALARMS -> "alarmas exactas"
            AlarmPermissions.Missing.FULL_SCREEN -> "pantalla completa"
        }
    }
    val unrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    val next = container.alarmState.scheduledFor
    return listOf(
        "Calarmi ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        "${Build.MANUFACTURER} ${Build.MODEL} · ${ZoneId.systemDefault()}",
        "Alarmas: " + (if (container.settings.current.alarmsEnabled) "activadas" else "APAGADAS en Ajustes") +
            " · ${reminders.count { it.isEnabled }} de ${reminders.size} encendidas" +
            " · ${reminders.count { it.additionalSchedules.isNotEmpty() }} con horarios extra",
        "Permisos que faltan: " + missing.ifEmpty { listOf("ninguno") }.joinToString(", "),
        "Batería: " + if (unrestricted) "sin restricciones" else "optimizada (el sistema puede retrasar las alarmas)",
        "Próxima programada: " + if (next > 0) Diagnostics.at(next) else "ninguna",
    ).joinToString("\n")
}
