package com.uphill.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.rememberFeedback
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay

private data class Tab(val label: String, val icon: ImageVector)

private val TABS = listOf(Tab("Home", Icons.Home), Tab("Focus", Icons.Timer), Tab("Climbs", Icons.Flag), Tab("Settings", Icons.Tune))

const val TAB_FOCUS = 1
const val TAB_CLIMBS = 2
const val TAB_SETTINGS = 3

/** Also how many days ahead each list begins. */
const val LIST_TODAY = 0
const val LIST_TOMORROW = 1
const val LIST_LATER = 2

/** Which tab is open, held outside [App] so menus and shortcuts can change it too. */
class Navigator(tab: Int = 0) {
    var tab by mutableIntStateOf(tab)

    /** Goes up each time something asks for the "Add a task" field. */
    var addRequests by mutableIntStateOf(0)
        private set

    /** Which tasks Home lists: today's, tomorrow's or later ones. */
    var list by mutableIntStateOf(LIST_TODAY)

    /** The week, by its Monday, that Climbs should open with; null for this one, closed. */
    var week by mutableStateOf<LocalDate?>(null)

    /** The task of today that Home should unfold, with the cursor in its name. */
    var editing by mutableStateOf<Long?>(null)

    /** The task that Focus should open with; null for the first open one. */
    var picked by mutableStateOf<Long?>(null)

    fun edit(id: Long) {
        tab = 0
        list = LIST_TODAY
        editing = id
    }

    fun focus(id: Long) {
        tab = TAB_FOCUS
        picked = id
    }

    fun newTask() {
        tab = 0
        list = LIST_TODAY
        addRequests++
    }

    companion object {
        val Saver = Saver<Navigator, Int>({ it.tab }, { Navigator(it) })
    }
}

private fun isEvening() = LocalTime.now().hour >= 17

/**
 * The whole app. A phone, or a narrow window, gets one column with tabs at the bottom. With
 * [allowTwoPane] a wide window fills its left side with the scene and shows the current tab on the
 * right. [topInset] is the height of a title bar the content runs under.
 */
@Composable
fun App(
    state: AppState,
    version: String,
    allowTwoPane: Boolean = false,
    showTabs: Boolean = true,
    navigator: Navigator = rememberSaveable(saver = Navigator.Saver) { Navigator() },
    topInset: Dp = 0.dp,
    widgetSettings: @Composable () -> Unit = {},
    settingsExtras: @Composable () -> Unit = {},
) {
    var today by remember { mutableStateOf(TaskStore.today()) }
    var evening by remember { mutableStateOf(isEvening()) }
    var justFinished by remember { mutableStateOf<String?>(null) }
    val feedback = rememberFeedback()

    // Watches the clock: ends a focus session on time and starts a fresh list after midnight.
    LaunchedEffect(state.focus) {
        while (true) {
            if (today != TaskStore.today()) navigator.list = LIST_TODAY // it has come
            today = TaskStore.today()
            evening = isEvening()
            TaskStore.settle()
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

    val addFocus = remember { FocusRequester() }
    LaunchedEffect(navigator.addRequests) {
        if (navigator.addRequests == 0) return@LaunchedEffect
        // Home may still be on its way in, and has no field at all once the day is full.
        repeat(10) {
            withFrameNanos { }
            if (runCatching { addFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(30)
        }
    }

    @Composable
    fun Screen(showScene: Boolean) {
        val padding = PaddingValues(0.dp)
        Crossfade(navigator.tab, animationSpec = tween(160)) { tab -> when (tab) {
            0 -> HomeScreen(state, today, evening, navigator, padding, showScene, addFocus, onFocus = navigator::focus)
            TAB_FOCUS -> PomodoroScreen(state, today, navigator, padding, showScene, justFinished, onStart = { justFinished = null })
            TAB_CLIMBS -> ClimbsScreen(state, today, navigator)
            else -> SettingsScreen(state, padding, version, widgetSettings, settingsExtras)
        } }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(P.bg)) {
        if (allowTwoPane && maxWidth >= 780.dp) {
            // The tasks are what gets used, so they take the larger share.
            val pane = (maxWidth * 0.58f).coerceIn(440.dp, 860.dp)
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    SceneView(state, Modifier.fillMaxSize())
                    SceneCaption(state)
                }
                // The window's buttons sit over the scene, so nothing here has to make room for a title bar.
                Column(Modifier.width(pane).fillMaxHeight()) {
                    TopTabs(navigator.tab) { navigator.tab = it }
                    UpdateBanner(state, version)
                    Box(Modifier.weight(1f)) { Screen(showScene = false) }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = topInset)) {
                UpdateBanner(state, version)
                Box(Modifier.weight(1f)) { Screen(showScene = true) }
                if (showTabs) TabBar(navigator.tab) { navigator.tab = it }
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

/** The same tabs as a quiet row of words above the pane of a wide window. */
@Composable
private fun TopTabs(selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TABS.forEachIndexed { i, t ->
            val on = i == selected
            Text(
                t.label,
                style = Type.title,
                color = animateColorAsState(if (on) P.text else P.textSecondary, tween(160)).value,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(animateColorAsState(if (on) P.surface else P.bg, tween(160)).value)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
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
