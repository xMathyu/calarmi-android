package com.mathyusolutions.calarmi.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/** Una pantalla secundaria que se abre encima (los `sheet`/`NavigationLink` de iOS). */
@Composable
fun FullScreenSheet(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit = {},
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // La ventana del diálogo no hereda la de la actividad: sin esto, los íconos de
        // la barra de estado salen blancos sobre el fondo claro.
        val view = androidx.compose.ui.platform.LocalView.current
        val lightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
        androidx.compose.runtime.SideEffect {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { window ->
                androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
        }
        ScreenScaffold(title = title, onBack = onDismiss, actions = actions, scrollable = scrollable, content = content)
    }
}

/**
 * Andamio común: la barra de iOS (atrás en un círculo de cristal, título
 * centrado y botones en cápsula) y el contenido sobre el fondo agrupado.
 * `leading` reemplaza al «atrás» (p. ej. «Cancelar» en un editor).
 */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit = {},
    scrollable: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val barHaze = rememberHazeState()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            InlineTopBar(title = title, onBack = onBack, leading = leading, actions = actions, hazeState = if (scrollable) barHaze else null)
        },
    ) { padding ->
        if (scrollable) {
            Column(
                Modifier.fillMaxSize().hazeSource(barHaze).verticalScroll(rememberScrollState()).padding(padding),
                content = content,
            )
        } else {
            Column(Modifier.padding(padding).fillMaxSize(), content = content)
        }
    }
}
