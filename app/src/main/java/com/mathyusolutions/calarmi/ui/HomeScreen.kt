package com.mathyusolutions.calarmi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mathyusolutions.calarmi.CalarmiApp
import com.mathyusolutions.calarmi.R
import com.mathyusolutions.calarmi.assistant.AssistantScreen
import com.mathyusolutions.calarmi.calendar.CalendarScreen
import com.mathyusolutions.calarmi.countdown.CountdownListScreen
import com.mathyusolutions.calarmi.ui.alarms.AlarmsScreen
import com.mathyusolutions.calarmi.ui.components.FloatingTabBar
import com.mathyusolutions.calarmi.ui.components.TabSpec
import com.mathyusolutions.calarmi.ui.components.floatingTabBarClearance
import com.mathyusolutions.calarmi.ui.navigation.HomeTab
import com.mathyusolutions.calarmi.ui.onboarding.OnboardingScreen
import com.mathyusolutions.calarmi.ui.settings.SettingsScreen
import com.mathyusolutions.calarmi.ui.theme.DS
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

@Composable
fun HomeScreen(tab: HomeTab, onTab: (HomeTab) -> Unit) {
    val container = CalarmiApp.container(LocalContext.current)
    val settings by container.settings.state.collectAsStateWithLifecycle()
    if (!settings.onboardingCompleted) {
        OnboardingScreen()
        return
    }
    val tabs = listOf(
        TabSpec(Icons.Filled.Notifications, stringResource(R.string.tab_alarms)),
        TabSpec(Icons.Filled.CalendarMonth, stringResource(R.string.tab_calendar)),
        TabSpec(Icons.Filled.HourglassBottom, stringResource(R.string.tab_countdowns)),
        TabSpec(Icons.Filled.AutoAwesome, stringResource(R.string.tab_assistant)),
        TabSpec(Icons.Filled.Settings, stringResource(R.string.tab_settings)),
    )
    val clearance = floatingTabBarClearance()
    val tabHaze = rememberHazeState()
    // Como en iOS 26, las listas pasan por debajo de la barra flotante (cada una deja
    // `floatingTabBarClearance()` al final). El asistente no: su campo de texto va encima.
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.fillMaxSize().hazeSource(tabHaze).then(if (tab == HomeTab.ASSISTANT) Modifier.padding(bottom = clearance - DS.md) else Modifier)) {
            when (tab) {
                HomeTab.ALARMS -> AlarmsScreen()
                HomeTab.CALENDAR -> CalendarScreen()
                HomeTab.COUNTDOWNS -> CountdownListScreen()
                HomeTab.ASSISTANT -> AssistantScreen()
                HomeTab.SETTINGS -> SettingsScreen()
            }
        }
        FloatingTabBar(
            tabs = tabs,
            selected = tab.ordinal,
            onSelect = { onTab(HomeTab.entries[it]) },
            modifier = Modifier.align(Alignment.BottomCenter),
            hazeState = tabHaze,
        )
    }
}
