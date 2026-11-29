package com.mathyusolutions.calarmi.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.remember
import com.mathyusolutions.calarmi.R
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import com.mathyusolutions.calarmi.ui.theme.DS
import com.mathyusolutions.calarmi.ui.theme.LocalAccent
import com.mathyusolutions.calarmi.ui.theme.LocalIos
import kotlin.math.max
import androidx.compose.foundation.layout.widthIn

/*
 * Los controles de iOS 26 que Material no trae: el interruptor, la barra de
 * pestañas flotante, las barras con botones de cristal, el control segmentado y
 * las piezas de las listas agrupadas. Así la app se ve como la de iPhone.
 */

// region Interruptor

/** El `Toggle` de iOS 26: pista en cápsula con el pulgar alargado. */
@Composable
fun CupertinoSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalAccent.current,
) {
    val ios = LocalIos.current
    val haptics = LocalHapticFeedback.current
    val trackWidth = 62.dp
    val trackHeight = 28.dp
    val thumbWidth = 38.dp
    val inset = 2.dp
    val thumbX by animateDpAsState(
        targetValue = if (checked) trackWidth - thumbWidth - inset else inset,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "thumb",
    )
    val track by animateColorAsState(if (checked) tint else ios.switchOff, label = "track")
    val toggle = if (onCheckedChange != null) {
        Modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            interactionSource = null,
            indication = null,
            onValueChange = { value ->
                haptics.performHapticFeedback(if (value) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onCheckedChange(value)
            },
        )
    } else Modifier
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .then(toggle)
            .alpha(if (enabled) 1f else 0.5f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(trackWidth, trackHeight)
                .clip(CircleShape)
                .background(track),
        ) {
            Box(
                Modifier
                    .offset(x = thumbX, y = inset)
                    .size(thumbWidth, trackHeight - inset * 2)
                    .shadow(2.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.25f))
                    .background(Color.White, CircleShape),
            )
        }
    }
}

// endregion

// region Cristal y botones de barra

/**
 * Una cápsula de cristal con botones en fila (los grupos de la barra de iOS 26).
 * Si no hay nada que mostrar no ocupa sitio ni pinta la cápsula.
 */
@Composable
fun GlassGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val ios = LocalIos.current
    val minHeight = with(LocalDensity.current) { 44.dp.roundToPx() }
    val pad = with(LocalDensity.current) { 2.dp.roundToPx() }
    Layout(
        content = content,
        modifier = modifier
            .shadow(if (ios.isDark) 0.dp else 6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.14f))
            .background(ios.glass, CircleShape)
            .border(0.5.dp, ios.glassBorder, CircleShape)
            .clip(CircleShape),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        if (placeables.all { it.width == 0 }) return@Layout layout(0, 0) {}
        val height = max(minHeight, placeables.maxOf { it.height })
        val width = placeables.sumOf { it.width } + pad * 2
        layout(width, height) {
            var x = pad
            placeables.forEach {
                it.place(x, (height - it.height) / 2)
                x += it.width
            }
        }
    }
}

/** Un botón de ícono de la barra (va dentro de un [GlassGroup]). */
@Composable
fun BarIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalAccent.current,
) {
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = if (enabled) tint else LocalIos.current.tertiaryLabel, modifier = Modifier.size(22.dp))
    }
}

/** Un botón de texto de la barra: «Listo», «Hoy», «Cancelar»… */
@Composable
fun BarTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    bold: Boolean = false,
    color: Color = LocalAccent.current,
) {
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = if (enabled) color else LocalIos.current.tertiaryLabel,
            maxLines = 1,
        )
    }
}

/** El «atrás» de iOS 26: un círculo de cristal con el chevrón. */
@Composable
fun BarBackButton(onClick: () -> Unit) {
    val label = stringResource(R.string.action_back)
    GlassGroup {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Chevron(
                back = true,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(width = 10.dp, height = 18.dp).offset(x = (-1).dp),
                strokeWidth = 2.6.dp,
            )
        }
    }
}

// endregion

// region Cristal esmerilado

/** Cuánto del fondo tiñe una barra superior sobre lo desenfocado (el resto se ve a través). */
private const val BarTintAlpha = 0.72f

/**
 * El cristal de iOS: desenfoca lo que pasa por detrás (lo que dibuja la
 * `hazeSource` de [hazeState]) y lo tiñe con [tint]. Sin estado, o en Android 11
 * y anteriores (sin `RenderEffect`), queda el relleno translúcido [fallback].
 */
@Composable
fun Modifier.glass(hazeState: HazeState?, tint: Color, fallback: Color): Modifier {
    if (hazeState == null) return background(fallback)
    val background = MaterialTheme.colorScheme.background
    // Los estilos con bloque se comparan por identidad: se recuerdan.
    val style = remember(tint, fallback, background) {
        HazeBlurStyle {
            blurRadius(24.dp)
            noiseFactor(0.06f)
            backgroundColor(background)
            colorEffects(listOf(HazeColorEffect.tint(tint)))
            fallbackColorEffect(HazeColorEffect.tint(fallback))
        }
    }
    return hazeBlur(HazeInput.Sources(hazeState), style)
}

// endregion

// region Barras superiores

/**
 * La barra de las pantallas raíz: título grande a la izquierda que, al
 * desplazar, se recoge en un título chico centrado. Los botones van en cápsulas
 * de cristal arriba (como `.toolbar` en iOS 26). Usa el `scrollBehavior` de
 * Material (`exitUntilCollapsedScrollBehavior`) para el recogido.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LargeTitleTopBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior,
    leading: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
    /** El de la lista: lo que pasa por debajo de la barra se ve esmerilado. */
    hazeState: HazeState? = null,
) {
    val largeHeight = 52.dp
    val limit = with(LocalDensity.current) { -largeHeight.toPx() }
    SideEffect {
        if (scrollBehavior.state.heightOffsetLimit != limit) scrollBehavior.state.heightOffsetLimit = limit
    }
    val fraction = scrollBehavior.state.collapsedFraction
    val offset = with(LocalDensity.current) { scrollBehavior.state.heightOffset.toDp() }
    val background = MaterialTheme.colorScheme.background
    Column(
        Modifier
            .fillMaxWidth()
            .glass(hazeState, tint = background.copy(alpha = BarTintAlpha), fallback = background)
            .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top)),
    ) {
        BarRow(
            leading = { GlassGroup { leading() } },
            title = {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(((fraction - 0.75f) / 0.25f).coerceIn(0f, 1f)),
                )
            },
            trailing = { GlassGroup { actions() } },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height((largeHeight + offset).coerceAtLeast(0.dp))
                .clipToBounds(),
            contentAlignment = Alignment.BottomStart,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.headlineLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = DS.lg, end = DS.lg, bottom = DS.xs)
                    .alpha((1f - fraction * 1.6f).coerceIn(0f, 1f)),
            )
        }
    }
}

/** La barra de las pantallas que se abren encima: «atrás», título centrado y botones. */
@Composable
fun InlineTopBar(
    title: String,
    onBack: (() -> Unit)?,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    /** El del contenido: lo que pasa por debajo de la barra se ve esmerilado. */
    hazeState: HazeState? = null,
) {
    val background = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .fillMaxWidth()
            .glass(hazeState, tint = background.copy(alpha = BarTintAlpha), fallback = background)
            .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top)),
    ) {
        BarRow(
            leading = {
                when {
                    leading != null -> GlassGroup { leading() }
                    onBack != null -> BarBackButton(onBack)
                }
            },
            title = {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailing = { GlassGroup { actions() } },
        )
    }
}

/**
 * Fila de barra de 56 dp: lo de los lados a su ancho y el título centrado en lo
 * que quede (con el mismo margen a cada lado para que quede al medio de la pantalla).
 */
@Composable
private fun BarRow(leading: @Composable () -> Unit, title: @Composable () -> Unit, trailing: @Composable () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Layout(
        contents = listOf(leading, title, trailing),
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = DS.lg),
    ) { (leadM, titleM, trailM), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val lead = leadM.map { it.measure(loose) }
        val trail = trailM.map { it.measure(loose) }
        val leadW = lead.maxOfOrNull { it.width } ?: 0
        val trailW = trail.maxOfOrNull { it.width } ?: 0
        val gap = 8.dp.roundToPx()
        val side = max(leadW, trailW) + if (max(leadW, trailW) > 0) gap else 0
        val titleMax = (constraints.maxWidth - side * 2).coerceAtLeast(0)
        val titles = titleM.map { it.measure(loose.copy(maxWidth = titleMax)) }
        val height = constraints.maxHeight
        layout(constraints.maxWidth, height) {
            fun x(left: Int, w: Int) = if (rtl) constraints.maxWidth - left - w else left
            lead.forEach { it.place(x(0, it.width), (height - it.height) / 2) }
            trail.forEach { it.place(x(constraints.maxWidth - it.width, it.width), (height - it.height) / 2) }
            titles.forEach { it.place((constraints.maxWidth - it.width) / 2, (height - it.height) / 2) }
        }
    }
}

// endregion

// region Barra de pestañas

class TabSpec(val icon: ImageVector, val label: String)

/** Alto que ocupa la barra flotante, para que las listas dejen ver la última fila. */
@Composable
fun floatingTabBarClearance(): Dp {
    val nav = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    return nav + FloatingTabBarHeight + FloatingTabBarGap + DS.lg
}

private val FloatingTabBarHeight = 62.dp
private val FloatingTabBarGap = 6.dp

/**
 * La barra de pestañas de iOS 26: cápsula de cristal flotante con la elegida en
 * una píldora. Con `hazeState` (el de lo que pasa por debajo) el cristal es
 * esmerilado de verdad.
 */
@Composable
fun FloatingTabBar(
    tabs: List<TabSpec>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    val ios = LocalIos.current
    val accent = LocalAccent.current
    val background = MaterialTheme.colorScheme.background
    val glass = Modifier.glass(hazeState, tint = ios.glassTint, fallback = ios.glass)
    Box(
        modifier
            .fillMaxWidth()
            // El borde difuminado de iOS 26: lo que pasa por debajo se desvanece en vez de
            // asomarse entero alrededor de la cápsula.
            .background(
                Brush.verticalGradient(
                    0f to background.copy(alpha = 0f),
                    0.45f to background.copy(alpha = 0.82f),
                    1f to background,
                ),
            )
            .padding(top = DS.xl)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
            .padding(start = DS.lg + DS.xs, end = DS.lg + DS.xs, bottom = FloatingTabBarGap),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(FloatingTabBarHeight)
                .shadow(if (ios.isDark) 0.dp else 10.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.16f))
                .clip(CircleShape)
                .then(glass)
                .border(0.5.dp, ios.glassBorder, CircleShape)
                .padding(4.dp),
        ) {
            val itemWidth = maxWidth / tabs.size
            val pillX by animateDpAsState(itemWidth * selected, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "pill")
            Box(
                Modifier
                    .offset(x = pillX)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .background(ios.tabPill, CircleShape),
            )
            Row(Modifier.fillMaxSize()) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = index == selected
                    val color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                interactionSource = null,
                                indication = null,
                                onClick = { onSelect(index) },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(tab.icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
                        // «Cuenta regresiva» no cabe entera en cinco pestañas: se achica en vez de cortarse.
                        BasicText(
                            tab.label,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall.copy(color = color, fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 10.sp),
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
                        )
                    }
                }
            }
        }
    }
}

// endregion

// region Botones grandes

/**
 * Los botones de iOS en tamaño `.large`: `prominent` es `.borderedProminent`
 * (cápsula del acento con texto blanco) y si no, `.bordered` (acento tenue con
 * texto del acento).
 */
@Composable
fun CapsuleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    prominent: Boolean = true,
    enabled: Boolean = true,
    tint: Color = LocalAccent.current,
    /** `.controlSize(.small)`: más bajo y con texto chico. */
    small: Boolean = false,
) {
    val container = if (prominent) tint else tint.copy(alpha = if (LocalIos.current.isDark) 0.22f else 0.14f)
    val content = if (prominent) Color.White else tint
    Row(
        modifier
            .heightIn(min = if (small) 34.dp else 50.dp)
            .clip(CircleShape)
            .background(container)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = if (small) DS.md + 2.dp else DS.xl, vertical = if (small) DS.xs else DS.sm),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = content, modifier = Modifier.size(if (small) 16.dp else 20.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.width(if (small) DS.xs else DS.sm))
        }
        Text(
            text,
            style = if (small) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = content,
            maxLines = 1,
        )
    }
}

// endregion

// region Alerta

/**
 * El `.alert` de iOS 26: tarjeta muy redondeada, título y mensaje centrados y
 * los botones en cápsulas grises del mismo ancho. Misma firma que el
 * `AlertDialog` de Material para cambiarlo sin tocar lo de adentro.
 */
@Composable
fun CupertinoAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val ios = LocalIos.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismissRequest) {
        androidx.compose.material3.Surface(
            modifier = modifier.widthIn(max = 340.dp).fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = if (ios.isDark) Color(0xFF2C2C2E) else Color.White,
        ) {
            Column(
                Modifier.padding(start = DS.xl, end = DS.xl, top = DS.xxl, bottom = DS.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (icon != null) {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides LocalAccent.current) { icon() }
                    androidx.compose.foundation.layout.Spacer(Modifier.height(DS.md))
                }
                if (title != null) {
                    androidx.compose.material3.ProvideTextStyle(
                        MaterialTheme.typography.titleMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                    ) { title() }
                }
                if (text != null) {
                    androidx.compose.foundation.layout.Spacer(Modifier.height(DS.sm))
                    androidx.compose.material3.ProvideTextStyle(
                        MaterialTheme.typography.bodyMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                    ) { text() }
                }
                androidx.compose.foundation.layout.Spacer(Modifier.height(DS.xl))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DS.sm)) {
                    if (dismissButton != null) AlertButtonSlot(Modifier.weight(1f), dismissButton)
                    AlertButtonSlot(Modifier.weight(1f), confirmButton)
                }
            }
        }
    }
}

/** Cápsula gris que estira el botón de adentro a todo su ancho (se toca en cualquier parte). */
@Composable
private fun AlertButtonSlot(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(
        content = content,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(LocalIos.current.fill),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val minHeight = 48.dp.roundToPx()
        val placeables = measurables.map {
            it.measure(androidx.compose.ui.unit.Constraints(minWidth = width, maxWidth = width, minHeight = minHeight, maxHeight = constraints.maxHeight))
        }
        val height = max(minHeight, placeables.maxOfOrNull { it.height } ?: 0)
        layout(width, height) { placeables.forEach { it.place(0, (height - it.height) / 2) } }
    }
}

// endregion

// region Stepper

/** El `Stepper` de iOS: cápsula gris con «−» y «+» separados por una línea. */
@Composable
fun CupertinoStepper(
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    canDecrement: Boolean = true,
    canIncrement: Boolean = true,
) {
    val ios = LocalIos.current
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(ios.fill),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable
        fun Half(symbol: String, enabled: Boolean, onClick: () -> Unit) {
            Box(
                Modifier
                    .width(47.dp)
                    .fillMaxHeight()
                    .clickable(enabled = enabled, role = Role.Button) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onClick()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    symbol,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Normal,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else ios.tertiaryLabel,
                )
            }
        }
        Half("−", canDecrement, onDecrement)
        Box(Modifier.width(1.dp).height(18.dp).background(ios.separator))
        Half("+", canIncrement, onIncrement)
    }
}

// endregion

// region Control segmentado

/** El `Picker` `.segmented` de iOS: cápsula gris con el elegido resaltado. */
@Composable
fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val ios = LocalIos.current
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(CircleShape)
            .background(ios.fill)
            .padding(2.dp)
            .alpha(if (enabled) 1f else 0.5f),
    ) {
        val itemWidth = maxWidth / options.size.coerceAtLeast(1)
        val thumbX by animateDpAsState(itemWidth * selectedIndex.coerceAtLeast(0), spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "segment")
        if (selectedIndex >= 0) {
            Box(
                Modifier
                    .offset(x = thumbX)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .shadow(if (ios.isDark) 0.dp else 2.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.12f))
                    .background(ios.segmentThumb, CircleShape),
            )
        }
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { index, label ->
                val isSelected = index == selectedIndex
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.Tab,
                            interactionSource = null,
                            indication = null,
                            onClick = { onSelect(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = DS.xs),
                    )
                }
            }
        }
    }
}

// endregion

// region Listas agrupadas

/**
 * El chevrón fino de iOS: gris hacia adelante en las filas que llevan a otra
 * pantalla, o hacia atrás en el botón de volver. Se voltea en idiomas RTL.
 */
@Composable
fun Chevron(
    modifier: Modifier = Modifier.size(width = 8.dp, height = 14.dp),
    color: Color = LocalIos.current.tertiaryLabel,
    back: Boolean = false,
    strokeWidth: Dp = 2.2.dp,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pointsLeft = back != rtl
    Canvas(modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width - stroke
        val h = size.height - stroke
        val left = stroke / 2
        val top = stroke / 2
        val path = Path().apply {
            if (pointsLeft) {
                moveTo(left + w, top); lineTo(left, top + h / 2); lineTo(left + w, top + h)
            } else {
                moveTo(left, top); lineTo(left + w, top + h / 2); lineTo(left, top + h)
            }
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Forma de una fila dentro de una sección agrupada armada con ítems de `LazyColumn`. */
fun groupedShape(index: Int, count: Int, radius: Dp = DS.radiusGroup): Shape = when {
    count <= 1 -> RoundedCornerShape(radius)
    index == 0 -> RoundedCornerShape(topStart = radius, topEnd = radius)
    index == count - 1 -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
    else -> RectangleShape
}

/**
 * Un ítem de `LazyColumn` que forma parte de una sección agrupada: la tarjeta se
 * arma con las esquinas de la primera y la última fila, y un separador entre filas.
 */
@Composable
fun GroupedItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    dividerStart: Dp = DS.lg,
    content: @Composable () -> Unit,
) {
    Column(
        modifier
            .padding(horizontal = DS.lg)
            .clip(groupedShape(index, count))
            .background(LocalIos.current.card),
    ) {
        content()
        if (index < count - 1) GroupedDivider(start = dividerStart)
    }
}

/** El separador fino de iOS 26: entra desde el texto y deja margen al final. */
@Composable
fun GroupedDivider(modifier: Modifier = Modifier, start: Dp = DS.lg, end: Dp = DS.lg) {
    val hairline = with(LocalDensity.current) { 1f.toDp() }
    HorizontalDivider(
        modifier = modifier.padding(start = start, end = end),
        color = LocalIos.current.separator,
        thickness = hairline.coerceAtLeast(0.5.dp),
    )
}

/**
 * El encabezado de sección de iOS 26: en minúsculas normales, gris y del tamaño
 * del texto, con un contador en píldora si hace falta.
 */
@Composable
fun GroupedHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    icon: ImageVector? = null,
) {
    Row(
        modifier.padding(start = DS.xxxl, end = DS.lg, top = DS.lg, bottom = DS.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DS.xs + 2.dp),
    ) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = color)
        if (count != null) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = color,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(LocalIos.current.fill)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}

/** Pie gris de una sección agrupada. */
@Composable
fun GroupedFooter(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = modifier.padding(start = DS.xxxl, end = DS.xxxl, top = DS.sm),
    )
}

// endregion
