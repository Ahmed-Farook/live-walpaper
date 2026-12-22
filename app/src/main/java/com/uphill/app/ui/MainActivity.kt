package com.uphill.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uphill.app.data.TaskStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            UphillTheme {
                // Status bar icons follow the theme: dark icons on white, light icons on black.
                val dark = isSystemInDarkTheme()
                val bg = P.bg.toArgb()
                DisposableEffect(dark) {
                    val style = if (dark) SystemBarStyle.dark(bg) else SystemBarStyle.light(bg, bg)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    onDispose { }
                }
                App()
            }
        }
    }
}

private data class Tab(val label: String, val icon: ImageVector)

private val TABS = listOf(Tab("Home", Icons.Home), Tab("Focus", Icons.Timer), Tab("Settings", Icons.Tune))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun App() {
    val state by TaskStore.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        TaskStore.settle()
        onPauseOrDispose { }
    }
    Scaffold(
        containerColor = P.bg,
        contentWindowInsets = WindowInsets(0),
        // The bar steps aside while the keyboard is up, so the field being typed in stays in view.
        bottomBar = { if (!WindowInsets.isImeVisible) TabBar(tab) { tab = it } },
        modifier = Modifier.imePadding(),
    ) { inner ->
        Box(Modifier.fillMaxSize().background(P.bg).statusBarsPadding()) {
            val padding = PaddingValues(bottom = inner.calculateBottomPadding())
            when (tab) {
                0 -> HomeScreen(state, padding, onFocus = { tab = 1 })
                1 -> PomodoroScreen(state, padding)
                else -> SettingsScreen(state, padding)
            }
        }
    }
}

/** A flat bottom bar with icons and labels; the current tab is full strength, the others grey. */
@Composable
private fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(P.bg).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(P.divider))
        Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.SpaceAround) {
            TABS.forEachIndexed { i, t ->
                val on = i == selected
                val color = if (on) P.text else P.textTertiary
                Column(
                    Modifier
                        .weight(1f)
                        .height(64.dp)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(t.icon, null, tint = color, modifier = Modifier.size(24.dp))
                    Text(
                        t.label,
                        style = Type.small.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
                        color = color,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}
