package com.uphill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.rememberFeedback
import kotlinx.coroutines.delay

private data class Tab(val label: String, val icon: ImageVector)

private val TABS = listOf(Tab("Home", Icons.Home), Tab("Focus", Icons.Timer), Tab("Settings", Icons.Tune))

/**
 * The whole app. A phone, or a narrow window, gets one column with tabs at the bottom. With
 * [allowTwoPane] a wide window keeps the scene in view on the left and the current tab on the right.
 */
@Composable
fun App(
    state: AppState,
    version: String,
    allowTwoPane: Boolean = false,
    showTabs: Boolean = true,
    settingsExtras: @Composable () -> Unit = {},
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var today by remember { mutableStateOf(TaskStore.today()) }
    var justFinished by remember { mutableStateOf<String?>(null) }
    val feedback = rememberFeedback()

    // Watches the clock: ends a focus session on time and starts a fresh list after midnight.
    LaunchedEffect(state.focus) {
        while (true) {
            today = TaskStore.today()
            val focus = state.focus
            val left = if (focus == null) Long.MAX_VALUE else focus.endsAt - System.currentTimeMillis()
            if (focus != null && left <= 0) {
                justFinished = state.tasks.firstOrNull { it.id == focus.taskId }?.title
                feedback.sessionEnded()
                TaskStore.settle()
                break
            }
            delay(left.coerceIn(50, 30_000))
        }
    }

    @Composable
    fun Screen(showScene: Boolean) {
        val padding = PaddingValues(0.dp)
        when (tab) {
            0 -> HomeScreen(state, today, padding, showScene, onFocus = { tab = 1 })
            1 -> PomodoroScreen(state, today, padding, showScene, justFinished, onStart = { justFinished = null })
            else -> SettingsScreen(state, padding, version, settingsExtras)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(P.bg)) {
        if (allowTwoPane && maxWidth >= 860.dp) {
            Row(Modifier.fillMaxSize()) {
                SideBar(tab) { tab = it }
                SceneCard(state, Modifier.padding(vertical = 16.dp).weight(1f).fillMaxHeight()) { SceneLabel(state) }
                Box(Modifier.width(420.dp).fillMaxHeight()) { Screen(showScene = false) }
            }
        } else {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f)) { Screen(showScene = true) }
                if (showTabs) TabBar(tab) { tab = it }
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
            TABS.forEachIndexed { i, t -> TabItem(t, i == selected, Modifier.weight(1f).height(64.dp)) { onSelect(i) } }
        }
    }
}

/** The same tabs down the left edge of a wide window. */
@Composable
private fun SideBar(selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.width(88.dp).fillMaxHeight().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TABS.forEachIndexed { i, t -> TabItem(t, i == selected, Modifier.fillMaxWidth().height(64.dp)) { onSelect(i) } }
    }
}

@Composable
private fun TabItem(tab: Tab, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (on) P.text else P.textTertiary
    Column(
        modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(tab.icon, null, tint = color, modifier = Modifier.size(24.dp))
        Text(
            tab.label,
            style = Type.small.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
            color = color,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
