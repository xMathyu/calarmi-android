package com.mathyusolutions.calarmi.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.mathyusolutions.calarmi.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.mathyusolutions.calarmi.data.Settings
import com.mathyusolutions.calarmi.model.AppearanceMode

/** Medidas compartidas (los `DS.Spacing` / `DS.Radius` de iOS). */
object DS {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp

    val radiusSm = 8.dp
    val radiusMd = 12.dp
    val radiusLg = 16.dp
    val radiusXl = 20.dp
    /** Las secciones de las listas agrupadas de iOS 26 (una fila sola queda en cápsula). */
    val radiusGroup = 26.dp

    val avatarXs = 28.dp
    val avatarSm = 32.dp
    val avatarMd = 44.dp
    val avatarLg = 56.dp
    val avatarXl = 72.dp
    val avatarHero = 120.dp
}

/** El acento elegido, para pintar rellenos y degradados fuera de los controles. */
val LocalAccent = staticCompositionLocalOf { Color(0xFFFF6633) }

/**
 * Los colores de sistema de iOS que Material no tiene (separadores, rellenos,
 * etiquetas terciarias, el cristal de las barras), claros u oscuros.
 */
@Immutable
data class IosColors(
    val isDark: Boolean,
    /** `secondarySystemGroupedBackground`: las tarjetas de las listas agrupadas. */
    val card: Color,
    /** `separator`: la línea fina entre filas. */
    val separator: Color,
    /** `tertiarySystemFill`: fondos de píldoras y del control segmentado. */
    val fill: Color,
    /** El interruptor apagado. */
    val switchOff: Color,
    /** `tertiaryLabel`: chevrones y textos de relleno. */
    val tertiaryLabel: Color,
    /** El segmento elegido del control segmentado. */
    val segmentThumb: Color,
    /** El cristal de las barras y de los botones flotantes. */
    val glass: Color,
    /** El tinte del cristal esmerilado (encima de lo desenfocado; `glass` queda sin desenfoque). */
    val glassTint: Color,
    val glassBorder: Color,
    /** La píldora de la pestaña elegida. */
    val tabPill: Color,
    /** Lo que oscurece (o aclara) una fila mientras se toca. */
    val pressed: Color,
)

private val LightIos = IosColors(
    isDark = false,
    card = Color.White,
    separator = Color(0xFFC6C6C8),
    fill = Color(0x1F767680),
    switchOff = Color(0x29787880),
    tertiaryLabel = Color(0x4D3C3C43),
    segmentThumb = Color.White,
    glass = Color(0xF2FFFFFF),
    glassTint = Color(0xB8FFFFFF),
    glassBorder = Color(0x14000000),
    tabPill = Color(0x10000000),
    pressed = Color(0x14000000),
)

private val DarkIos = IosColors(
    isDark = true,
    card = Color(0xFF1C1C1E),
    separator = Color(0xFF38383A),
    fill = Color(0x3D767680),
    switchOff = Color(0x5C787880),
    tertiaryLabel = Color(0x4DEBEBF5),
    segmentThumb = Color(0xFF636366),
    glass = Color(0xF0252527),
    glassTint = Color(0xA8252527),
    glassBorder = Color(0x1FFFFFFF),
    tabPill = Color(0x24FFFFFF),
    pressed = Color(0x1FFFFFFF),
)

val LocalIos = staticCompositionLocalOf { LightIos }

/**
 * Inter (licencia OFL, `assets/licenses/Inter-OFL.txt`): la fuente libre más
 * parecida a SF Pro, que Apple no permite usar fuera de sus plataformas. Es una
 * sola fuente variable; cada familia fija su tamaño óptico (`opsz`, de 14 a 32),
 * que hace con Inter lo que SF Pro Text/Display: letras más abiertas en el texto
 * chico y más ceñidas en los títulos grandes.
 */
private val interWeights = listOf(
    FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.Black,
)
private val interFamilies = HashMap<Int, FontFamily>()

@OptIn(ExperimentalTextApi::class)
private fun interFamily(size: Int): FontFamily {
    val opticalSize = size.coerceIn(14, 32)
    return interFamilies.getOrPut(opticalSize) {
        FontFamily(
            interWeights.map { weight ->
                Font(
                    R.font.inter,
                    weight = weight,
                    variationSettings = FontVariation.Settings(
                        FontVariation.weight(weight.weight),
                        FontVariation.Setting("opsz", opticalSize.toFloat()),
                    ),
                )
            },
        )
    }
}

/** El espaciado que recomienda Inter para cada tamaño («dynamic metrics»): más ceñido cuanto más grande. */
private fun interTracking(size: Int) =
    ((-0.0223 + 0.185 * kotlin.math.exp(-0.1745 * size)) * size).toFloat().sp

/**
 * Los tamaños de texto de iOS (Dynamic Type por defecto) sobre los nombres de
 * Material: `bodyLarge` es el `.body` de 17, `titleMedium` el `.headline`, etc.
 * Sin el espaciado extra de Material, que en Roboto separa mucho las letras.
 */
private val IosTypography = Typography().let { base ->
    fun TextStyle.ios(size: Int, line: Int, weight: FontWeight) = copy(
        fontFamily = interFamily(size),
        fontSize = size.sp,
        lineHeight = line.sp,
        fontWeight = weight,
        letterSpacing = interTracking(size),
    )
    base.copy(
        headlineLarge = base.headlineLarge.ios(34, 41, FontWeight.Bold),
        headlineMedium = base.headlineMedium.ios(28, 34, FontWeight.Bold),
        headlineSmall = base.headlineSmall.ios(22, 28, FontWeight.Bold),
        titleLarge = base.titleLarge.ios(20, 25, FontWeight.SemiBold),
        titleMedium = base.titleMedium.ios(17, 22, FontWeight.SemiBold),
        titleSmall = base.titleSmall.ios(15, 20, FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.ios(17, 22, FontWeight.Normal),
        bodyMedium = base.bodyMedium.ios(15, 20, FontWeight.Normal),
        bodySmall = base.bodySmall.ios(13, 18, FontWeight.Normal),
        labelLarge = base.labelLarge.ios(16, 21, FontWeight.Medium),
        labelMedium = base.labelMedium.ios(13, 18, FontWeight.Medium),
        labelSmall = base.labelSmall.ios(11, 13, FontWeight.Medium),
    )
}

/**
 * Al tocar, iOS oscurece la fila (y la suelta con un desvanecido) en vez de la
 * onda de Material. Es la indicación por defecto de cualquier `clickable`; los
 * botones de Material siguen con la suya.
 */
private class PressHighlight(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, color)
    override fun equals(other: Any?) = other is PressHighlight && other.color == color
    override fun hashCode() = color.hashCode()

    private class Node(private val source: InteractionSource, private val color: Color) : Modifier.Node(), DrawModifierNode {
        private val alpha = Animatable(0f)

        override fun onAttach() {
            coroutineScope.launch {
                var pressed = 0
                source.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> pressed++
                        is PressInteraction.Release, is PressInteraction.Cancel -> pressed = (pressed - 1).coerceAtLeast(0)
                        else -> return@collect
                    }
                    launch {
                        if (pressed > 0) alpha.snapTo(1f)
                        else alpha.animateTo(0f, tween(durationMillis = 280))
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (alpha.value > 0f) drawRect(color.copy(alpha = color.alpha * alpha.value))
        }
    }
}

fun parseHex(hex: String?): Color? {
    var s = hex?.trim() ?: return null
    if (s.startsWith("#")) s = s.drop(1)
    if (s.length != 6) return null
    val value = s.toLongOrNull(16) ?: return null
    return Color(0xFF000000 or value)
}

@Composable
fun CalarmiTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = when (settings.appearance) {
        AppearanceMode.SYSTEM -> isSystemInDarkTheme()
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
    }
    val accent = parseHex(settings.accentColorHex) ?: parseHex(Settings.DEFAULT_ACCENT)!!
    val scheme = if (dark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = accent.copy(alpha = 0.28f).compositeOver(Color(0xFF1C1C1E)),
            onPrimaryContainer = Color.White,
            secondary = accent,
            onSecondary = Color.White,
            secondaryContainer = accent.copy(alpha = 0.22f).compositeOver(Color(0xFF1C1C1E)),
            onSecondaryContainer = Color.White,
            tertiary = Color(0xFF64D2FF),
            background = Color(0xFF000000),
            onBackground = Color.White,
            surface = Color(0xFF000000),
            onSurface = Color.White,
            surfaceVariant = Color(0xFF2C2C2E),
            onSurfaceVariant = Color(0xFF8D8D93),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF1C1C1E),
            surfaceContainer = Color(0xFF1C1C1E),
            surfaceContainerHigh = Color(0xFF2C2C2E),
            surfaceContainerHighest = Color(0xFF3A3A3C),
            outline = Color(0xFF48484A),
            outlineVariant = Color(0xFF38383A),
            error = Color(0xFFFF453A),
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = accent.copy(alpha = 0.16f).compositeOver(Color.White),
            onPrimaryContainer = Color(0xFF1C1C1E),
            secondary = accent,
            onSecondary = Color.White,
            secondaryContainer = accent.copy(alpha = 0.14f).compositeOver(Color.White),
            onSecondaryContainer = Color(0xFF1C1C1E),
            tertiary = Color(0xFF007AFF),
            background = Color(0xFFF2F2F7),
            onBackground = Color(0xFF000000),
            surface = Color(0xFFF2F2F7),
            onSurface = Color(0xFF000000),
            surfaceVariant = Color(0xFFE5E5EA),
            onSurfaceVariant = Color(0xFF8A8A8E),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color.White,
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color(0xFFF2F2F7),
            surfaceContainerHighest = Color(0xFFE5E5EA),
            outline = Color(0xFFC6C6C8),
            outlineVariant = Color(0xFFE5E5EA),
            error = Color(0xFFFF3B30),
        )
    }
    val ios = if (dark) DarkIos else LightIos
    CompositionLocalProvider(LocalAccent provides accent, LocalIos provides ios) {
        MaterialTheme(
            colorScheme = scheme,
            typography = IosTypography,
            shapes = Shapes(
                extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                small = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                medium = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                large = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            ),
        ) {
            CompositionLocalProvider(LocalIndication provides PressHighlight(ios.pressed), content = content)
        }
    }
}
