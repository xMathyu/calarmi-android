package com.mathyusolutions.calarmi.countdown

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mathyusolutions.calarmi.CalarmiApp
import com.mathyusolutions.calarmi.R
import com.mathyusolutions.calarmi.model.CountdownEvent
import com.mathyusolutions.calarmi.sharing.ShareMapping
import com.mathyusolutions.calarmi.sharing.ui.LeaveConfirmDialog
import com.mathyusolutions.calarmi.sharing.ui.RowProgress
import com.mathyusolutions.calarmi.sharing.ui.ShareErrorDialog
import com.mathyusolutions.calarmi.sharing.ui.SharePeopleSection
import com.mathyusolutions.calarmi.sharing.ui.ShareTexts
import com.mathyusolutions.calarmi.sharing.ui.SharedBySection
import com.mathyusolutions.calarmi.sharing.ui.StopSharingRow
import com.mathyusolutions.calarmi.ui.components.SectionCard
import com.mathyusolutions.calarmi.ui.components.SettingRow
import com.mathyusolutions.calarmi.ui.navigation.LocalAppNavigator
import com.mathyusolutions.calarmi.ui.theme.DS
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.mathyusolutions.calarmi.ui.components.CupertinoAlertDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.mathyusolutions.calarmi.ui.components.Chevron
import com.mathyusolutions.calarmi.ui.components.BarTextButton
import androidx.compose.material.icons.filled.AddCircle
import com.mathyusolutions.calarmi.domain.nextOccurrence
import com.mathyusolutions.calarmi.domain.CountdownAlarms
import com.mathyusolutions.calarmi.ui.alarms.PermissionBanner
import com.mathyusolutions.calarmi.ui.alarms.ReminderRow
import com.mathyusolutions.calarmi.ui.components.CategoryStyle
import com.mathyusolutions.calarmi.ui.components.GroupedDivider

/** Lo que llega de la base: `event` nulo = ya no existe (se borró). */
private class Loaded(val event: CountdownEvent?)

/**
 * Una cuenta regresiva a pantalla grande: la foto (o el color) de fondo, los
 * días en grande y, si tiene hora, la cuenta segundo a segundo.
 */
@Composable
fun CountdownDetailScreen(id: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = CalarmiApp.container(context)
    val navigator = LocalAppNavigator.current
    val loaded by remember(id) { container.countdowns.observe(id).map(::Loaded) }
        .collectAsStateWithLifecycle(initialValue = null)
    // Se sale una sola vez: borrar desde aquí ya volvió atrás, y un segundo
    // «atrás» al vaciarse la cuenta sacaría también la lista.
    var left by remember { mutableStateOf(false) }
    fun leave() {
        if (left) return
        left = true
        onBack()
    }

    val state = loaded ?: return
    val event = state.event
    if (event == null) {
        // Borrada (desde el editor, o el widget apuntaba a una que ya no está).
        LaunchedEffect(Unit) { leave() }
        return
    }

    var confirmDelete by remember { mutableStateOf(false) }
    // Compartir: la propia se invita; la recibida dice de quién es y solo se puede dejar.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var inviting by remember { mutableStateOf(false) }
    var shareError by remember { mutableStateOf<String?>(null) }
    val shareState by remember(event.id, event.isSharedByMe) {
        if (event.isSharedByMe) container.sharing.observeShare(event.id) else flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    fun invite() {
        inviting = true
        scope.launch {
            try {
                val invite = container.sharing.inviteCountdown(event.id)
                val fresh = container.countdowns.byId(event.id) ?: event
                ShareTexts.send(context, ShareTexts.countdown(context, fresh, invite.url))
            } catch (e: Exception) {
                shareError = ShareTexts.failure(context, e)
            } finally {
                inviting = false
            }
        }
    }
    val alarms by remember(event.id) { container.reminders.forCountdown(event.id) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val customs by container.categories.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val content = event.cardContent()
    val photo by rememberCountdownPhoto(content.backgroundPhoto)

    // Con hora, segundo a segundo; sin ella, los días cambian a medianoche.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(event.includesTime) {
        while (true) {
            now = System.currentTimeMillis()
            delay(if (event.includesTime) 1_000L - now % 1_000L else 30_000L)
        }
    }

    // El texto de la barra de estado va sobre la foto o el color: en blanco.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose { if (previous != null) controller?.isAppearanceLightStatusBars = previous }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Hero(content, photo, now)
            Column(Modifier.padding(top = DS.lg).navigationBarsPadding()) {
                if (event.isReceivedShare) SharedBySection(event.sharedByName, isCountdown = true)
                val notes = event.notes
                if (!notes.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(DS.radiusMd),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = DS.lg, vertical = DS.sm),
                    ) {
                        Text(notes, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(DS.lg))
                    }
                }
                // Sus alarmas (las creadas desde aquí, o la alarma de la que salió) y,
                // mientras el evento no haya pasado, poner otra: ese día, a su hora o a las 9:00.
                val canAddAlarm = !event.status(now).isPast
                // Sin los permisos no suena ninguna: a quien aceptó una cuenta con alarmas se le dice aquí mismo.
                if (alarms.any { it.isEnabled }) PermissionBanner()
                if (alarms.isNotEmpty() || canAddAlarm) {
                    SectionCard(
                        title = if (alarms.isNotEmpty()) stringResource(R.string.tab_alarms) else null,
                        // Compartida: qué alarmas viajan con ella y cuáles no.
                        footer = when {
                            alarms.isEmpty() -> null
                            event.isReceivedShare -> stringResource(R.string.countdowns_alarms_received_footer)
                            event.isSharedByMe -> stringResource(R.string.countdowns_alarms_shared_footer)
                            else -> null
                        },
                    ) {
                        alarms.forEachIndexed { index, reminder ->
                            ReminderRow(
                                reminder = reminder,
                                next = reminder.nextOccurrence(now),
                                now = now,
                                style = CategoryStyle.of(context, reminder, customs),
                                onClick = { navigator.openReminder(reminder.id) },
                                onToggle = { enabled -> scope.launch { container.reminders.setEnabled(reminder.id, enabled) } },
                                forEveryone = reminder.countdownForAll || reminder.cameWithCountdown,
                            )
                            if (index < alarms.lastIndex || canAddAlarm) GroupedDivider(start = DS.lg + DS.avatarMd + DS.md)
                        }
                        if (canAddAlarm) {
                            SettingRow(
                                title = stringResource(if (alarms.isEmpty()) R.string.countdowns_set_alarm else R.string.countdowns_add_alarm),
                                icon = if (alarms.isEmpty()) Icons.Filled.Alarm else Icons.Filled.AddCircle,
                                divider = false,
                                onClick = {
                                    navigator.newReminder(initialDate = alarmDate(event, now), initialTitle = event.title, countdownId = event.id)
                                },
                            )
                        }
                    }
                }
                if (!event.isReceivedShare) {
                    SectionCard(title = stringResource(R.string.sharing_section), footer = stringResource(R.string.sharing_invite_footer)) {
                        SettingRow(
                            title = stringResource(R.string.sharing_invite),
                            icon = Icons.Filled.PersonAdd,
                            divider = event.isSharedByMe,
                            enabled = !inviting,
                            onClick = ::invite,
                            trailing = { if (inviting) RowProgress() },
                        )
                        if (event.isSharedByMe) {
                            StopSharingRow(isCountdown = true) {
                                container.scope.launch { container.sharing.unshare(ShareMapping.KIND_COUNTDOWN, event.id) }
                            }
                        }
                    }
                    shareState?.let { state ->
                        SharePeopleSection(state.people) { person ->
                            container.scope.launch {
                                runCatching { container.sharing.removeMember(event.id, person.uid) }
                                    .onFailure { shareError = ShareTexts.failure(context, it) }
                            }
                        }
                    }
                }
                SectionCard {
                    SettingRow(
                        title = stringResource(if (event.isReceivedShare) R.string.sharing_leave else R.string.action_delete),
                        icon = if (event.isReceivedShare) Icons.AutoMirrored.Filled.ExitToApp else Icons.Filled.Delete,
                        iconTint = MaterialTheme.colorScheme.error,
                        divider = false,
                        onClick = { confirmDelete = true },
                    )
                }
                Spacer(Modifier.height(DS.xxxl))
            }
        }

        // La barra va encima del fondo, en blanco, como en iOS.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = DS.lg, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Botones de cristal oscuro sobre el color de la tarjeta, como los de iOS 26.
            val back = stringResource(R.string.action_back)
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(onClickLabel = back, onClick = ::leave)
                    .semantics { contentDescription = back },
                contentAlignment = Alignment.Center,
            ) {
                Chevron(Modifier.size(width = 10.dp, height = 18.dp).offset(x = (-1).dp), color = Color.White, back = true, strokeWidth = 2.6.dp)
            }
            Spacer(Modifier.weight(1f))
            // Una recibida es de quien la compartió: aquí solo se mira.
            if (!event.isReceivedShare) {
                BarTextButton(
                    stringResource(R.string.countdowns_edit),
                    onClick = { navigator.editCountdown(event.id) },
                    bold = true,
                    color = Color.White,
                    modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.22f)),
                )
            }
        }
    }

    if (confirmDelete && event.isReceivedShare) {
        LeaveConfirmDialog(isCountdown = true, onDismiss = { confirmDelete = false }) {
            confirmDelete = false
            leave()
            // Quitarla de aquí es salir del share (el repositorio avisa a Firestore).
            container.scope.launch {
                delay(350)
                container.countdowns.delete(event.id)
            }
        }
    } else if (confirmDelete) {
        CupertinoAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.countdowns_delete_confirm)) },
            text = {
                val hasTimeAlarm = alarms.any { it.id == CountdownAlarms.timeAlarmId(event.id) }
                Text(if (hasTimeAlarm) event.title + "\n" + stringResource(R.string.countdowns_delete_time_alarm) else event.title)
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    // Primero se va la pantalla y después se borra: si no, se ve
                    // un instante vacía mientras sale.
                    leave()
                    container.scope.launch {
                        delay(350)
                        container.countdowns.delete(event.id)
                    }
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    ShareErrorDialog(shareError) { shareError = null }
}

@Composable
private fun Hero(content: CountdownCardContent, photo: CountdownPhotoState, now: Long) {
    val shadow = TextStyle(
        shadow = Shadow(Color.Black.copy(alpha = if (photo.hasPhoto) 0.35f else 0.12f), Offset(0f, 2f), blurRadius = 8f),
    )
    val status = content.status(now)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = DS.radiusXl * 1.5f, bottomEnd = DS.radiusXl * 1.5f)),
    ) {
        CountdownBackground(content, photo, modifier = Modifier.matchParentSize())
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 460.dp)
                .statusBarsPadding()
                .padding(start = DS.xl, end = DS.xl, top = 72.dp, bottom = DS.xxxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(DS.lg, Alignment.Bottom),
        ) {
            if (!photo.hasPhoto) CountdownIconTile(content.iconKind, content.iconValue, size = 96.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(DS.xs)) {
                Text(
                    content.title,
                    style = MaterialTheme.typography.headlineLarge.merge(shadow),
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                CountdownDateLabel(
                    content, now,
                    style = MaterialTheme.typography.titleMedium.merge(shadow),
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
            CountdownCounter(status, numberSize = 96.sp, style = shadow)
            // Solo con hora: sin ella el desglose contaría hasta la medianoche y
            // desdiría al número grande.
            val parts = if (content.includesTime) CountdownBreakdown.between(now, content.target(now)) else null
            if (parts != null) Breakdown(parts)
        }
    }
}

@Composable
private fun Breakdown(parts: CountdownBreakdown) {
    Row(horizontalArrangement = Arrangement.spacedBy(DS.sm)) {
        UnitBox(parts.days.toString(), stringResource(R.string.countdowns_unit_days))
        UnitBox(parts.hours.toString(), stringResource(R.string.countdowns_unit_hours))
        UnitBox(parts.minutes.toString(), stringResource(R.string.countdowns_unit_minutes))
        UnitBox(parts.seconds.toString(), stringResource(R.string.countdowns_unit_seconds))
    }
}

@Composable
private fun UnitBox(value: String, label: String) {
    val locale = LocalContext.current.currentLocale()
    Column(
        Modifier
            .widthIn(min = 64.dp)
            .clip(RoundedCornerShape(DS.radiusMd))
            .background(Color.White.copy(alpha = 0.18f))
            .padding(vertical = DS.sm, horizontal = DS.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleLarge.merge(TextStyle(fontFeatureSettings = "tnum")),
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        Text(
            label.uppercase(locale),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.85f),
        )
    }
}

/** La alarma suena a la hora del evento o, si no tiene, a las 9:00 de ese día. */
private fun alarmDate(event: CountdownEvent, now: Long): Long {
    val target = event.target(now)
    if (event.includesTime) return target
    val zone = java.time.ZoneId.systemDefault()
    return java.time.Instant.ofEpochMilli(target).atZone(zone).toLocalDate().atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
}
