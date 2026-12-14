package com.mathyusolutions.calarmi.challenge

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mathyusolutions.calarmi.R
import com.mathyusolutions.calarmi.model.WakeChallenge
import com.mathyusolutions.calarmi.ui.theme.DS
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * Flexiones. Lo normal es con la cámara: el teléfono de pie en el suelo, delante
 * de la persona, y el modelo de postura cuenta cada flexión (ver
 * `CameraPushupCounter`). Sin cámara (no hay, no hay permiso, no abre o la
 * persona prefiere no usarla) se cuenta con la pantalla: el teléfono en el suelo,
 * boca arriba, y la cara bajando hasta él (ver `PushupsSensorGame`). Las
 * flexiones de un modo valen en el otro.
 *
 * El permiso se pide al elegir el reto y al probarlo, no con la alarma sonando:
 * entonces se cuenta con la pantalla y un botón deja pedirlo.
 *
 * La cámara cuenta desde Android 9 (lo que pide MediaPipe); antes, la pantalla.
 */
@Composable
fun PushupsChallengeGame(
    difficulty: WakeChallenge.Difficulty,
    isPractice: Boolean,
    onSolved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = rememberChallengeHaptics()
    val required = PushupRules.required(difficulty)
    var reps by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    fun counted() {
        if (done) return
        reps += 1
        if (reps >= required) {
            done = true
            onSolved()
        } else {
            haptics.soft()
        }
    }

    val hasCamera = remember { canCountWithCamera(context) }
    var granted by remember { mutableStateOf(hasCameraPermission(context)) }
    var denied by remember { mutableStateOf(false) }
    var cameraFailed by remember { mutableStateOf(false) }
    var withoutCamera by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        denied = !ok
        if (ok) withoutCamera = false
    }
    LaunchedEffect(Unit) {
        if (isPractice && hasCamera && !granted) permission.launch(Manifest.permission.CAMERA)
    }
    // Por si se dio el permiso en los ajustes del sistema y se vuelve.
    LifecycleResumeEffect(Unit) {
        if (hasCameraPermission(context)) {
            granted = true
            denied = false
        }
        onPauseOrDispose { }
    }

    if (hasCamera && granted && !cameraFailed && !withoutCamera) {
        PushupsCameraGame(
            reps = reps,
            required = required,
            onCounted = ::counted,
            onFailure = { cameraFailed = true },
            onWithoutCamera = { withoutCamera = true },
            modifier = modifier,
        )
        return
    }
    val accelerometer = rememberSensor(Sensor.TYPE_ACCELEROMETER)
    if (accelerometer == null) {
        // Sin acelerómetro no se sabe si el teléfono está en el suelo: «Sacudir»,
        // que a su vez ofrece «Continuar» si tampoco puede.
        ShakeChallengeGame(difficulty, onSolved, modifier)
        return
    }
    PushupsSensorGame(
        accelerometer = accelerometer,
        reps = reps,
        required = required,
        onCounted = ::counted,
        cameraNote = when {
            !hasCamera -> null
            cameraFailed -> stringResource(R.string.challenges_pushups_camera_failed)
            denied -> stringResource(R.string.challenges_pushups_camera_denied)
            else -> null
        },
        onWithCamera = if (hasCamera && !cameraFailed && !denied) {
            { if (granted) withoutCamera = false else permission.launch(Manifest.permission.CAMERA) }
        } else {
            null
        },
        modifier = modifier,
    )
}

/** Si el teléfono puede contar flexiones con la cámara: Android 9 o más y cámara frontal. */
internal fun canCountWithCamera(context: Context) =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)

private fun hasCameraPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

// MARK: - Con la cámara

/**
 * La vista previa con hombros, codos y muñecas encima, y en grande lo que toca
 * («Baja», «Sube») y la cuenta: el teléfono está a un metro, en el suelo.
 */
@Composable
private fun PushupsCameraGame(
    reps: Int,
    required: Int,
    onCounted: () -> Unit,
    onFailure: () -> Unit,
    onWithoutCamera: () -> Unit,
    modifier: Modifier,
) {
    val counter = remember { CameraPushupCounter() }
    val frame = remember { mutableStateOf<PoseFrame?>(null) }
    var phase by remember { mutableStateOf(CameraPushupCounter.Phase.SEARCHING) }
    var started by remember { mutableStateOf(false) }
    var lost by remember { mutableStateOf(false) }
    val latestOnFailure by rememberUpdatedState(onFailure)

    KeepScreenOn()
    // Si la cámara no da ni un fotograma en unos segundos (otra app la tiene, el
    // sistema la bloquea…), se cuenta con la pantalla.
    LaunchedEffect(Unit) {
        delay(CAMERA_TIMEOUT_MILLIS)
        if (!started) latestOnFailure()
    }
    // Mucho rato sin ver a nadie: casi siempre es que está oscuro.
    LaunchedEffect(phase) {
        lost = false
        if (phase == CameraPushupCounter.Phase.SEARCHING) {
            delay(LOST_HINT_MILLIS)
            lost = true
        }
    }

    val caption = when (phase) {
        CameraPushupCounter.Phase.SEARCHING -> R.string.challenges_pushups_camera_place
        CameraPushupCounter.Phase.GET_READY -> R.string.challenges_pushups_camera_ready
        CameraPushupCounter.Phase.UP -> R.string.challenges_pushups_camera_lower
        CameraPushupCounter.Phase.DOWN -> R.string.challenges_pushups_up
    }
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(DS.md)) {
        GameCaption(
            stringResource(caption),
            color = if (phase == CameraPushupCounter.Phase.UP || phase == CameraPushupCounter.Phase.DOWN) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                accent
            },
            modifier = Modifier.heightIn(min = 40.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(Color.Black),
        ) {
            PoseCamera(
                onFrame = { f ->
                    started = true
                    frame.value = f
                    if (counter.process(f.joints, f.time)) onCounted()
                    phase = counter.phase
                },
                onFailure = onFailure,
                modifier = Modifier.fillMaxSize(),
            )
            PoseOverlay(frame, accent, Modifier.fillMaxSize())
            val cue = when (phase) {
                CameraPushupCounter.Phase.UP -> R.string.challenges_pushups_go_down
                CameraPushupCounter.Phase.DOWN -> R.string.challenges_pushups_go_up
                else -> null
            }
            if (cue != null) {
                BigLabel(
                    stringResource(cue),
                    color = if (phase == CameraPushupCounter.Phase.DOWN) accent else Color.White,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = DS.lg),
                )
            }
            BigCount(reps, required, Modifier.align(Alignment.BottomCenter).padding(bottom = DS.lg))
        }
        Text(
            stringResource(if (lost) R.string.challenges_pushups_camera_dark else R.string.challenges_pushups_camera_private),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onWithoutCamera, modifier = Modifier.heightIn(min = 44.dp)) {
            Text(stringResource(R.string.challenges_pushups_without_camera))
        }
    }
}

/** «Baja» / «Sube», sobre la imagen: legible a un metro. */
@Composable
private fun BigLabel(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = DS.xl, vertical = DS.xs),
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Bold,
        color = color,
    )
}

/** La cuenta en grande, con un saltito en cada flexión. */
@Composable
private fun BigCount(reps: Int, required: Int, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.challenges_count_of, reps, required)
    val unit = stringResource(R.string.challenges_pushups_unit)
    val kick = remember { Animatable(0f) }
    LaunchedEffect(reps) {
        if (reps == 0) return@LaunchedEffect
        kick.snapTo(0f)
        kick.animateTo(1f, tween(360))
    }
    Row(
        modifier
            .graphicsLayer {
                val s = 1f + 0.18f * sin(kick.value * PI).toFloat()
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = DS.xl, vertical = DS.xs)
            .clearAndSetSemantics { contentDescription = "$label $unit" },
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(DS.sm),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        Text(
            unit,
            modifier = Modifier.padding(bottom = DS.sm),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.8f),
        )
    }
}

/** La pantalla no se apaga mientras se hacen flexiones lejos de ella. */
@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

private const val CAMERA_TIMEOUT_MILLIS = 8_000L
private const val LOST_HINT_MILLIS = 10_000L

// MARK: - Sin cámara

/**
 * Flexiones con el teléfono en el suelo, boca arriba, bajo la cara. Cada bajada
 * se nota con el sensor de proximidad (la cara lo tapa) o con un toque de la
 * nariz o la barbilla en la pantalla, y la flexión cuenta al subir (ver
 * `PushupCounter`). Solo cuentan con el teléfono plano: en la mano no vale.
 * Sin sensor de proximidad quedan los toques.
 */
@Composable
private fun PushupsSensorGame(
    accelerometer: Sensor,
    reps: Int,
    required: Int,
    onCounted: () -> Unit,
    cameraNote: String?,
    onWithCamera: (() -> Unit)?,
    modifier: Modifier,
) {
    val proximity = rememberSensor(Sensor.TYPE_PROXIMITY)
    val counter = remember { PushupCounter() }
    val faceUp = remember { FaceUpTracker() }
    var flat by remember { mutableStateOf(false) }
    var isDown by remember { mutableStateOf(false) }

    // Proximidad y toques llegan por caminos distintos: el mismo reloj para los dos.
    fun now() = SystemClock.elapsedRealtime() / 1000.0

    fun handle(counted: Boolean) {
        isDown = counter.isDown
        if (counted) onCounted()
    }

    SensorListenerEffect(accelerometer) { event ->
        // Android mide la reacción a la gravedad (boca arriba, z = +9,8); iOS, la
        // gravedad misma (z = −1). Se cambia el signo y se pasa a g.
        val g = SensorManager.GRAVITY_EARTH.toDouble()
        flat = faceUp.process(-event.values[0] / g, -event.values[1] / g, -event.values[2] / g, event.timestamp / 1e9)
    }
    // Al volver a registrarse (tras una pausa) el sensor entrega su estado actual.
    SensorListenerEffect(proximity, SensorManager.SENSOR_DELAY_NORMAL) { event ->
        handle(counter.setNear(PushupRules.isNear(event.values[0], event.sensor.maximumRange), flat, now()))
    }
    val onTouch by rememberUpdatedState { touching: Boolean ->
        handle(counter.setTouching(touching, flat, now()))
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    // Toda esta zona vale para tocar con la nariz o la barbilla (el
                    // botón de abajo, no: un toque ahí no es una flexión).
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        onTouch(true)
                        waitForUpOrCancellation()
                        onTouch(false)
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(DS.lg),
        ) {
            GameCaption(
                stringResource(
                    when {
                        !flat -> R.string.challenges_pushups_place
                        isDown -> R.string.challenges_pushups_up
                        else -> R.string.challenges_pushups_lower
                    },
                ),
                color = if (flat) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                modifier = Modifier.heightIn(min = 40.dp),
            )
            CounterRing(
                icon = Icons.Filled.FitnessCenter,
                count = reps,
                required = required,
                unit = stringResource(R.string.challenges_pushups_unit),
                wiggle = false,
            )
            Text(
                stringResource(if (proximity != null) R.string.challenges_pushups_touch_fallback else R.string.challenges_pushups_touch_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (cameraNote != null) {
                Text(
                    cameraNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (onWithCamera != null) {
            TextButton(onClick = onWithCamera, modifier = Modifier.heightIn(min = 44.dp)) {
                Text(stringResource(R.string.challenges_pushups_with_camera))
            }
        }
    }
}
