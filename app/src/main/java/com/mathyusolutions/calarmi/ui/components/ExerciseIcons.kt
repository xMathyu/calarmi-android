package com.mathyusolutions.calarmi.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Ni Material ni SF Symbols tienen figuras de flexión ni de sentadilla: se dibujan
 * aquí, en 24 × 24 con trazos redondeados, con las mismas coordenadas que
 * `ExerciseGlyph` en iOS. El color lo pone `Icon` (tiñe todo el vector).
 */
object ExerciseIcons {
    /** Arriba, con los brazos estirados, sobre el suelo. */
    val Pushup: ImageVector by lazy {
        figure(
            name = "Pushup",
            lines = listOf(
                listOf(2.6f to 18f, 16.6f to 10f), // pies → hombros
                listOf(16.6f to 10f, 17f to 18.2f), // brazo
            ),
            head = 19.6f to 7.9f,
            floorY = 21.2f,
        )
    }

    /** Abajo, con los muslos horizontales y los brazos al frente. */
    val Squat: ImageVector by lazy {
        figure(
            name = "Squat",
            lines = listOf(
                // Hombros → cadera → rodilla → tobillo → punta del pie.
                listOf(10.2f to 8.4f, 7.4f to 14.2f, 14.2f to 14.2f, 13.6f to 20.4f, 16.4f to 20.4f),
                listOf(10.6f to 9.4f, 18.8f to 9.4f), // brazos
            ),
            head = 11.2f to 4.5f,
        )
    }

    private const val STROKE = 2.4f
    private const val FLOOR_STROKE = 1.5f
    private const val HEAD_RADIUS = 2.3f

    private fun figure(
        name: String,
        lines: List<List<Pair<Float, Float>>>,
        head: Pair<Float, Float>,
        floorY: Float? = null,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        val ink = SolidColor(Color.Black)
        for (line in lines) {
            path(stroke = ink, strokeLineWidth = STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                val (x0, y0) = line.first()
                moveTo(x0, y0)
                for ((x, y) in line.drop(1)) lineTo(x, y)
            }
        }
        if (floorY != null) {
            path(stroke = ink, strokeLineWidth = FLOOR_STROKE, strokeLineCap = StrokeCap.Round) {
                moveTo(1.5f, floorY)
                lineTo(22.5f, floorY)
            }
        }
        val (cx, cy) = head
        path(fill = ink) {
            moveTo(cx - HEAD_RADIUS, cy)
            arcToRelative(HEAD_RADIUS, HEAD_RADIUS, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 2 * HEAD_RADIUS, dy1 = 0f)
            arcToRelative(HEAD_RADIUS, HEAD_RADIUS, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = -2 * HEAD_RADIUS, dy1 = 0f)
            close()
        }
    }.build()
}
