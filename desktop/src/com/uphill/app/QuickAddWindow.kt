package com.uphill.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.IS_MAC
import com.uphill.app.platform.MacDesktop
import com.uphill.app.platform.QUICK_KEYS
import com.uphill.app.platform.WindowsDesktop
import com.uphill.app.ui.AddTask
import com.uphill.app.ui.Group
import com.uphill.app.ui.P
import com.uphill.app.ui.SectionTitle
import com.uphill.app.ui.Segmented
import com.uphill.app.ui.Type
import com.uphill.app.ui.UphillTheme
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlin.concurrent.thread
import kotlinx.coroutines.delay

private val SIZE = DpSize(600.dp, 168.dp)

/** Just the "Add a task" bar, over whatever app is in front. Adding, Escape or a click elsewhere closes it. */
@Composable
fun QuickAddWindow(state: AppState, onClose: () -> Unit) {
    val place = remember {
        // On the display with the pointer, a bit above the middle.
        val screen = runCatching { MouseInfo.getPointerInfo().device }.getOrElse { GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice }.defaultConfiguration.bounds
        WindowState(size = SIZE, position = WindowPosition((screen.x + (screen.width - SIZE.width.value) / 2).dp, (screen.y + screen.height * 0.24f).dp))
    }
    // Asked before the window is there, as afterwards it is Uphill.
    val before = remember { if (IS_MAC) MacDesktop.appInFront() else null }
    Window(
        icon = if (IS_MAC) null else painterResource("icon.png"),
        onCloseRequest = onClose, state = place, title = "New task", undecorated = true, transparent = true, resizable = false, alwaysOnTop = true,
        onPreviewKeyEvent = { event -> (event.key == Key.Escape).also { if (it && event.type == KeyEventType.KeyDown) onClose() } },
    ) {
        val focus = remember { FocusRequester() }
        DisposableEffect(Unit) {
            val leave = object : WindowAdapter() {
                override fun windowLostFocus(e: WindowEvent) = onClose()
            }
            window.addWindowFocusListener(leave)
            onDispose {
                val own = window.isFocused
                window.removeWindowFocusListener(leave)
                // Unless the user has gone on to another app already. Windows does this by itself.
                if (before != null && own) MacDesktop.bringBack(before)
            }
        }
        LaunchedEffect(Unit) {
            // Java misses that a window has the keyboard if it was brought forward before it could be seen.
            while (!window.isShowing) delay(10)
            repeat(10) {
                delay(100)
                if (window.isFocused) return@LaunchedEffect
                if (IS_MAC) runCatching { Desktop.getDesktop().requestForeground(false) } else WindowsDesktop.bringForward(window)
                window.toFront()
            }
        }
        // The field can only take the keyboard once the window has it.
        val focused = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(focused) {
            if (focused) repeat(20) {
                if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect
                delay(25)
            }
        }
        UphillTheme(state.settings.theme, desktop = true) {
            Box(Modifier.fillMaxSize().padding(1.dp), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(P.bg)
                        .border(1.dp, P.surfaceStrong, RoundedCornerShape(20.dp)).padding(top = 16.dp, bottom = 10.dp),
                ) {
                    SectionTitle("New task", "${state.tasksOn(TaskStore.today()).size} of ${state.settings.dailyCap} today")
                    AddTask(focus, onAdded = onClose)
                }
            }
        }
    }
}

private fun spelledOut(choice: Int) = QUICK_KEYS[choice - 1].replace("\u2303", "Control+").replace("\u2325", "Option+").replace("\u21E7", "Shift+")

/** The computer-only part of Settings about it. [failed] when another app has the keys. */
@Composable
fun QuickAddSettings(choice: Int, failed: Boolean) {
    Group(
        "Quick add",
        when {
            failed -> "Another app already uses ${spelledOut(choice)}. Try the other one."
            choice == 0 -> "Keys that open a small bar over any app, to add a task without leaving what you are doing."
            else -> "Press ${spelledOut(choice)} in any app. It works while Uphill is running, even with its window closed." +
                if (IS_MAC) "" else " Uphill then has an icon near the clock."
        },
    ) {
        Segmented(listOf(0, 1, 2), choice, { if (it == 0) "Off" else QUICK_KEYS[it - 1] }, { TaskStore.setQuickKeys(it) })
    }
}
