package com.mathyusolutions.calarmi.challenge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.util.Log
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Un fotograma de la cámara ya analizado. Los puntos están en la imagen derecha
 * (según cómo esté el teléfono, no la pantalla) y espejada como la vista previa
 * de la cámara frontal: de 0 a 1, `y` hacia abajo.
 */
internal class PoseFrame(
    /** Hombros y muñecas para `CameraPushupCounter`; null si no se vio a nadie. */
    val joints: PushupJoints?,
    /** Hombro izquierdo y derecho, codos y muñecas (en ese orden) para el dibujo; null = no se ve. */
    val points: Array<Offset?>,
    /** Ancho entre alto de la imagen analizada. */
    val aspect: Float,
    /** Si la imagen está girada como la pantalla; si no, el dibujo no casaría con la vista previa. */
    val alignedWithScreen: Boolean,
    /** Segundos, del reloj de la cámara. */
    val time: Double,
)

/**
 * La cámara frontal con su vista previa, y cada fotograma pasado por el modelo
 * de postura de MediaPipe (`assets/pose_landmarker_lite.task`), todo en el
 * teléfono: no se graba ni se envía nada. La cámara se apaga sola al pausarse
 * la pantalla y al salir de la composición.
 *
 * `onFrame` llega en el hilo principal, unas 20 veces por segundo. `onFailure`,
 * si la cámara no se puede abrir o el modelo no carga: el juego pasa a contar
 * sin cámara. Hace falta el permiso de cámara antes de componerla.
 */
@Composable
internal fun PoseCamera(onFrame: (PoseFrame) -> Unit, onFailure: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnFrame by rememberUpdatedState(onFrame)
    val latestOnFailure by rememberUpdatedState(onFailure)
    val previewView = remember {
        PreviewView(context).apply {
            // TextureView: se deja recortar con las esquinas redondeadas de Compose.
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, previewView) {
        val main = ContextCompat.getMainExecutor(context)
        val worker = Executors.newSingleThreadExecutor()
        // Lo que ya iba camino del hilo principal al cerrar la cámara no se entrega.
        var disposed = false
        val analyzer = PoseAnalyzer(
            context.applicationContext,
            onFrame = { frame -> main.execute { if (!disposed) latestOnFrame(frame) } },
            onFailure = { main.execute { if (!disposed) latestOnFailure() } },
        )
        // Vista previa y análisis en 4:3, para que recorten igual y los puntos
        // caigan donde se ve a la persona. 640×480 sobra: el modelo mira 256×256.
        val resolution = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
            .build()
        val displayRotation = ContextCompat.getDisplayOrDefault(context).rotation
        val preview = Preview.Builder().setResolutionSelector(resolution).build()
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolution)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setTargetRotation(displayRotation)
            .build()
        preview.setSurfaceProvider(previewView.surfaceProvider)
        analysis.setAnalyzer(worker, analyzer)

        // La pantalla del reto no gira (ChallengeScreen la fija), pero el teléfono
        // puede quedar apoyado de lado: la imagen que se analiza se endereza según
        // la gravedad, que es lo que importa para ver quién sube y quién baja.
        val orientation = object : OrientationEventListener(context) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                val rotation = when (degrees) {
                    in 45 until 135 -> Surface.ROTATION_270
                    in 135 until 225 -> Surface.ROTATION_180
                    in 225 until 315 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                if (analysis.targetRotation != rotation) {
                    analysis.targetRotation = rotation
                    analyzer.alignedWithScreen = rotation == displayRotation
                }
            }
        }
        if (orientation.canDetectOrientation()) orientation.enable()

        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (disposed) return@addListener
            try {
                val cameras = future.get()
                if (!cameras.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    latestOnFailure()
                    return@addListener
                }
                cameras.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
                provider = cameras
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo abrir la cámara frontal", e)
                latestOnFailure()
            }
        }, main)

        onDispose {
            disposed = true
            orientation.disable()
            provider?.unbind(preview, analysis)
            analysis.clearAnalyzer()
            analyzer.active = false
            worker.execute { analyzer.close() }
            worker.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

/**
 * Hombros, codos y muñecas encima de la vista previa: así se ve que la cámara
 * encontró a la persona. Lee el fotograma en el dibujo, sin recomponer.
 */
@Composable
internal fun PoseOverlay(frame: State<PoseFrame?>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val f = frame.value ?: return@Canvas
        if (!f.alignedWithScreen) return@Canvas
        // Como la vista previa (FILL_CENTER): la imagen cubre la vista y se recorta lo que sobra.
        val scale = max(size.width / f.aspect, size.height)
        val left = (size.width - f.aspect * scale) / 2
        val top = (size.height - scale) / 2
        fun at(i: Int): Offset? = f.points[i]?.let { Offset(left + it.x * f.aspect * scale, top + it.y * scale) }

        val line = 5.dp.toPx()
        for ((a, b) in BONES) {
            val p = at(a) ?: continue
            val q = at(b) ?: continue
            drawLine(Color.Black.copy(alpha = 0.35f), p, q, strokeWidth = line + 3.dp.toPx(), cap = StrokeCap.Round)
            drawLine(color, p, q, strokeWidth = line, cap = StrokeCap.Round)
        }
        for (i in f.points.indices) {
            val p = at(i) ?: continue
            drawCircle(color, radius = 8.dp.toPx(), center = p)
            drawCircle(Color.White, radius = 4.5.dp.toPx(), center = p)
        }
    }
}

private const val TAG = "PoseCamera"

/** Hombro–hombro y, a cada lado, hombro–codo y codo–muñeca (índices de `PoseFrame.points`). */
private val BONES = listOf(0 to 1, 0 to 2, 2 to 4, 1 to 3, 3 to 5)

/**
 * Pasa cada fotograma por el modelo de postura en modo vídeo (sigue a la persona
 * entre fotogramas, más rápido y estable que buscarla cada vez). Todo en el hilo
 * del análisis; el modelo se carga con el primer fotograma.
 */
internal class PoseAnalyzer(
    private val context: Context,
    private val onFrame: (PoseFrame) -> Unit,
    private val onFailure: () -> Unit,
) : ImageAnalysis.Analyzer {
    @Volatile var alignedWithScreen = true

    @Volatile var active = true

    private var landmarker: PoseLandmarker? = null
    private var failed = false
    private var lastTimestamp = Long.MIN_VALUE
    private var source: Bitmap? = null
    private var upright: Bitmap? = null
    private val matrix = Matrix()

    override fun analyze(image: ImageProxy) {
        image.use {
            if (failed || !active) return
            // Unos 20 por segundo bastan, y el modo vídeo exige tiempos que crezcan.
            val timestamp = image.imageInfo.timestamp / 1_000_000
            if (lastTimestamp != Long.MIN_VALUE && timestamp - lastTimestamp < MIN_FRAME_MILLIS) return
            val aligned = alignedWithScreen
            val frame = detect(upright(image), timestamp, aligned) ?: return
            if (active) onFrame(frame)
        }
    }

    /**
     * El modelo sobre un fotograma ya derecho (y espejado, si viene de la cámara
     * frontal). `timestamp` en milisegundos, siempre creciente. Null si el modelo
     * falló (y ya se avisó con `onFailure`).
     */
    fun detect(bitmap: Bitmap, timestamp: Long, aligned: Boolean): PoseFrame? {
        val model = landmarker ?: load() ?: return null
        val result = try {
            model.detectForVideo(BitmapImageBuilder(bitmap).build(), timestamp)
        } catch (e: Exception) {
            Log.w(TAG, "El modelo de postura falló", e)
            fail()
            return null
        }
        lastTimestamp = timestamp
        return frame(result, bitmap.width.toFloat() / bitmap.height, aligned, timestamp / 1000.0)
    }

    fun close() {
        landmarker?.close()
        landmarker = null
    }

    private fun load(): PoseLandmarker? = try {
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).setDelegate(Delegate.CPU).build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build()
        PoseLandmarker.createFromOptions(context, options).also { landmarker = it }
    } catch (e: Exception) {
        Log.w(TAG, "No se pudo cargar el modelo de postura", e)
        fail()
        null
    } catch (e: LinkageError) {
        // La biblioteca nativa no cargó (arquitectura rara, instalación a medias).
        Log.w(TAG, "No se pudo cargar MediaPipe", e)
        fail()
        null
    }

    private fun fail() {
        if (failed) return
        failed = true
        onFailure()
    }

    /**
     * El fotograma derecho y espejado, en un mapa de bits que se reutiliza (a 20
     * por segundo, crear uno nuevo cada vez llenaría la memoria de basura).
     */
    private fun upright(image: ImageProxy): Bitmap {
        val src = sourceBitmap(image)
        val rotation = image.imageInfo.rotationDegrees
        val w = src.width
        val h = src.height
        val (dw, dh) = if (rotation % 180 == 0) w to h else h to w
        val out = upright?.takeIf { it.width == dw && it.height == dh }
            ?: Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888).also { upright = it }
        uprightMatrix(matrix, w, h, rotation)
        Canvas(out).drawBitmap(src, matrix, null)
        return out
    }

    private fun sourceBitmap(image: ImageProxy): Bitmap {
        val plane = image.planes[0]
        val w = image.width
        val h = image.height
        // Lo normal: filas sin relleno, se copian de una vez al mapa de bits de siempre.
        if (plane.pixelStride == 4 && plane.rowStride == w * 4) {
            val bitmap = source?.takeIf { it.width == w && it.height == h }
                ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { source = it }
            plane.buffer.rewind()
            bitmap.copyPixelsFromBuffer(plane.buffer)
            return bitmap
        }
        return image.toBitmap()
    }

    private fun frame(result: PoseLandmarkerResult, aspect: Float, aligned: Boolean, time: Double): PoseFrame {
        val pose = result.landmarks().firstOrNull()
        val points = arrayOfNulls<Offset>(JOINTS.size)
        if (pose != null) {
            for ((i, index) in JOINTS.withIndex()) {
                val landmark = pose.getOrNull(index) ?: continue
                if (landmark.visibility().orElse(0f) >= MIN_VISIBILITY) points[i] = Offset(landmark.x(), landmark.y())
            }
        }
        val joints = pose?.let {
            PushupJoints(
                leftShoulderY = points[0]?.y?.toDouble(),
                rightShoulderY = points[1]?.y?.toDouble(),
                leftWristY = points[4]?.y?.toDouble(),
                rightWristY = points[5]?.y?.toDouble(),
            )
        }
        return PoseFrame(joints, points, aspect, aligned, time)
    }

    companion object {
        const val MODEL = "pose_landmarker_lite.task"
        const val MIN_FRAME_MILLIS = 50L
        const val MIN_VISIBILITY = 0.5f

        /** Hombros, codos y muñecas (izquierda y derecha) en los 33 puntos de MediaPipe. */
        val JOINTS = intArrayOf(11, 12, 13, 14, 15, 16)
    }
}

/**
 * Gira la imagen de la cámara `rotation` grados en el sentido de las agujas del
 * reloj (lo que dice CameraX que le falta para quedar derecha) y la espeja, como
 * la vista previa de la cámara frontal (para que el dibujo case con ella).
 */
internal fun uprightMatrix(matrix: Matrix, width: Int, height: Int, rotation: Int) {
    val (dw, dh) = if (rotation % 180 == 0) width to height else height to width
    matrix.reset()
    matrix.postTranslate(-width / 2f, -height / 2f)
    matrix.postRotate(rotation.toFloat())
    matrix.postScale(-1f, 1f)
    matrix.postTranslate(dw / 2f, dh / 2f)
}
