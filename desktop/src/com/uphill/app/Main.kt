package com.uphill.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.uphill.app.data.AppState
import com.uphill.app.data.GoogleCalendar
import com.uphill.app.data.Sync
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.HotKey
import com.uphill.app.platform.IS_MAC
import com.uphill.app.platform.WindowsDesktop
import com.uphill.app.platform.prepareGoogle
import com.uphill.app.platform.prepareUpdates
import com.uphill.app.ui.App
import com.uphill.app.ui.Navigator
import com.uphill.app.platform.Notifier
import com.uphill.app.ui.TAB_CLIMBS
import com.uphill.app.ui.TAB_SETTINGS
import com.uphill.app.ui.UphillTheme
import java.awt.Desktop
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.desktop.AppReopenedListener
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import javax.swing.JOptionPane
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val VERSION = System.getProperty("uphill.version") ?: "dev"

fun main(args: Array<String>) {
    val folder = dataFolder()
    if ("--mcp" in args) return serveAssistant(folder, VERSION)
    folder.mkdirs()
    // Two copies would overwrite each other's tasks. The lock is held until the process ends.
    if (lock(folder) == null) {
        if (askToShow(folder)) exitProcess(0)
        JOptionPane.showMessageDialog(null, "Uphill is already open.", "Uphill", JOptionPane.INFORMATION_MESSAGE)
        exitProcess(0)
    }
    val widget = MacWidget(folder)
    TaskStore.init(folder) {
        if (IS_MAC) {
            TaskStore.save() // the widget reads the file, so it must be up to date first
            widget.reload()
        }
        Notifier.refresh()
    }
    Notifier.start()
    prepareGoogle(folder)
    Sync.init(folder)
    GoogleCalendar.init(folder)
    Sync.present(true) // the wallpaper may be showing even when the window isn't
    // Runs however the app quits: closing the window, Cmd+Q, or logging out.
    Runtime.getRuntime().addShutdownHook(Thread { runCatching { TaskStore.save() } })

    val placement = WindowPlacementFile(File(folder, "window"))
    application {
        val state by TaskStore.state.collectAsState()
        val navigator = remember { Navigator() }
        val windowState = remember { placement.load() }
        val wallpaper = state.settings.desktopWallpaper
        /** Whether it goes on without its window. */
        val stays = wallpaper || state.settings.quickKeys != 0
        var open by remember { mutableStateOf(!(stays && "--background" in args)) }
        var quickAdd by remember { mutableStateOf(false) }
        var keysTaken by remember { mutableStateOf(false) }

        var shows by remember { mutableStateOf(0) }
        fun show() {
            open = true
            shows++
            windowState.isMinimized = false
        }
        fun close() {
            placement.save(windowState)
            // The wallpaper and the keys live in this process, so closing the window must not end it.
            if (stays) open = false else exitApplication()
        }

        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { AssistantLink(folder).watch() } }
        remember { prepareUpdates(folder) { close(); exitApplication() } }
        LaunchedEffect(Unit) {
            while (true) {
                if (withContext(Dispatchers.IO) { showRequest(folder).delete() }) show()
                delay(300)
            }
        }
        LaunchedEffect(state.settings.quickKeys) {
            keysTaken = !withContext(Dispatchers.IO) { HotKey.use(state.settings.quickKeys) { quickAdd = !quickAdd } }
        }
        if (quickAdd) QuickAddWindow(state) { quickAdd = false }
        if (wallpaper) DesktopWallpaper()
        // The open window ends focus sessions itself; without it, something still has to.
        LaunchedEffect(open) {
            while (!open) {
                TaskStore.settle()
                delay(1_000)
            }
        }
        if (!IS_MAC && stays) {
            Tray(painterResource("icon.png"), tooltip = "Uphill", onAction = ::show) {
                Item("Open Uphill", onClick = ::show)
                Item("New task") { quickAdd = true }
                Separator()
                Item("Quit") {
                    placement.save(windowState)
                    exitApplication()
                }
            }
        }

        if (IS_MAC) {
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    widget.endOld()
                    widget.reload() // the app itself may be new
                    widget.watch()
                }
            }
            LaunchedEffect(Unit) {
                val desktop = Desktop.getDesktop()
                desktop.addAppEventListener(AppReopenedListener { show() }) // a click on the Dock icon
                // The widget's links, which also start the app if need be: uphill://add, uphill://edit/<task>, or uphill://open.
                desktop.setOpenURIHandler { event ->
                    show()
                    when (event.uri.host) {
                        "add" -> navigator.newTask()
                        "edit" -> event.uri.path.trim('/').toLongOrNull()?.let(navigator::edit)
                    }
                }
                desktop.setPreferencesHandler { // the app menu's Settings, Cmd+comma
                    navigator.tab = TAB_SETTINGS
                    show()
                }
                desktop.setQuitHandler { _, response ->
                    placement.save(windowState)
                    response.performQuit()
                }
            }
            val lockScreen = remember { LockScreen(folder) }
            val onLockScreen = wallpaper && state.settings.lockScreen
            LaunchedEffect(onLockScreen) { withContext(Dispatchers.IO) { lockScreen.run(onLockScreen) } }
        }

        Window(
            onCloseRequest = ::close,
            visible = open,
            title = "Uphill",
            icon = if (IS_MAC) null else painterResource("icon.png"),
            state = windowState,
            onPreviewKeyEvent = { if (IS_MAC) false else shortcut(it, navigator) },
        ) {
            remember {
                window.minimumSize = Dimension(400, 620)
                if (IS_MAC) {
                    // The scene runs to the top edge, under the close, minimise and zoom buttons.
                    window.rootPane.putClientProperty("apple.awt.fullWindowContent", true)
                    window.rootPane.putClientProperty("apple.awt.transparentTitleBar", true)
                    window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
                }
            }
            LaunchedEffect(open) { if (open) window.toFront() }
            // Asked for while it may be open behind other apps.
            LaunchedEffect(shows) {
                if (shows == 0) return@LaunchedEffect
                while (!window.isShowing) delay(10)
                if (IS_MAC) runCatching { Desktop.getDesktop().requestForeground(false) } else WindowsDesktop.bringForward(window)
                window.toFront()
            }
            LaunchedEffect(open, windowState.isMinimized) {
                Sync.shown(open && !windowState.isMinimized)
                GoogleCalendar.present(open && !windowState.isMinimized)
            }
            val focused = LocalWindowInfo.current.isWindowFocused
            LaunchedEffect(focused) {
                if (focused) {
                    Sync.returned()
                    GoogleCalendar.returned()
                }
            }
            if (IS_MAC) MacMenus(state, navigator, ::close) { windowState.isMinimized = true }
            UphillTheme(state.settings.theme, desktop = true) {
                App(
                    state, VERSION, allowTwoPane = true,
                    navigator = navigator,
                    topInset = if (IS_MAC) 28.dp else 0.dp,
                    settingsExtras = {
                        WallpaperSettings(wallpaper, state.settings.lockScreen)
                        QuickAddSettings(state.settings.quickKeys, keysTaken)
                        AssistantSettings()
                    },
                    widgetSettings = { if (IS_MAC) MacWidgetSettings(state) },
                )
            }
        }
    }
}

@Composable
private fun FrameWindowScope.MacMenus(state: AppState, navigator: Navigator, onClose: () -> Unit, onMinimize: () -> Unit) {
    MenuBar {
        Menu("File") {
            Item("New Task", shortcut = KeyShortcut(Key.N, meta = true)) { navigator.newTask() }
            Separator()
            Item("Close Window", shortcut = KeyShortcut(Key.W, meta = true), onClick = onClose)
        }
        Menu("Focus") {
            val next = state.tasksOn(TaskStore.today()).firstOrNull { !it.done }
            if (state.focus == null) {
                Item("Start ${state.settings.focusMinutes}-Minute Focus", enabled = next != null, shortcut = KeyShortcut(Key.F, meta = true, shift = true)) {
                    next?.let { TaskStore.startFocus(it.id, state.settings.focusMinutes) }
                    navigator.tab = 1
                }
            } else {
                Item("End Session", shortcut = KeyShortcut(Key.F, meta = true, shift = true)) { TaskStore.stopFocus() }
            }
        }
        Menu("View") {
            Item("Today", shortcut = KeyShortcut(Key.One, meta = true)) { navigator.tab = 0 }
            Item("Focus", shortcut = KeyShortcut(Key.Two, meta = true)) { navigator.tab = 1 }
            Item("Climbs", shortcut = KeyShortcut(Key.Three, meta = true)) { navigator.tab = TAB_CLIMBS }
            Separator()
            CheckboxItem("Live Wallpaper", state.settings.desktopWallpaper) { TaskStore.setDesktopWallpaper(it) }
        }
        Menu("Window") {
            Item("Minimize", shortcut = KeyShortcut(Key.M, meta = true), onClick = onMinimize)
        }
    }
}

/** The same shortcuts on Windows, where a menu bar would only get in the way. */
private fun shortcut(event: KeyEvent, navigator: Navigator): Boolean {
    if (event.type != KeyEventType.KeyDown || !event.isCtrlPressed || event.isAltPressed) return false
    when (event.key) {
        Key.N -> navigator.newTask()
        Key.One -> navigator.tab = 0
        Key.Two -> navigator.tab = 1
        Key.Three -> navigator.tab = TAB_CLIMBS
        Key.Comma -> navigator.tab = TAB_SETTINGS
        else -> return false
    }
    return true
}

/** Remembers the window's size and place between runs. */
private class WindowPlacementFile(private val file: File) {
    fun load(): WindowState {
        val (w, h, x, y) = runCatching { file.readText().trim().split(" ").map { it.toInt() } }.getOrNull()?.takeIf { it.size == 4 }
            ?: return WindowState(size = DpSize(1080.dp, 720.dp), position = WindowPosition(Alignment.Center))
        val size = DpSize(w.coerceAtLeast(400).dp, h.coerceAtLeast(620).dp)
        // The display it was on may be gone: its title bar must still be within reach.
        val reachable = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
            .any { it.defaultConfiguration.bounds.contains(Rectangle(x + w / 2 - 50, y, 100, 28)) }
        return WindowState(size = size, position = if (reachable) WindowPosition(x.dp, y.dp) else WindowPosition(Alignment.Center))
    }

    fun save(state: WindowState) {
        val at = state.position
        if (state.placement != WindowPlacement.Floating || !at.isSpecified) return
        runCatching { file.writeText(listOf(state.size.width, state.size.height, at.x, at.y).joinToString(" ") { "${it.value.toInt()}" }) }
    }
}

private var held: FileLock? = null

/** Null while another process has it. Closing it lets go. */
internal fun tryLock(folder: File): FileLock? {
    val file = runCatching { RandomAccessFile(File(folder, "lock"), "rw") }.getOrNull() ?: return null
    val lock = runCatching { file.channel.tryLock() }.getOrNull()
    if (lock == null) file.close()
    return lock
}

private fun lock(folder: File): FileLock? {
    // The Mac widget holds it too, for the moment it takes to tick a task while the app is closed.
    for (attempt in 0 until 5) {
        if (attempt > 0) Thread.sleep(150)
        held = tryLock(folder)
        if (held != null) break
    }
    return held
}

private fun showRequest(folder: File) = File(folder, "show-request")

/** Has the Uphill that is already running open its window. False if it doesn't answer. */
private fun askToShow(folder: File): Boolean {
    if (!IS_MAC) WindowsDesktop.letOthersForward()
    val request = showRequest(folder)
    runCatching { request.writeText("") }
    repeat(30) {
        if (!request.exists()) return true
        Thread.sleep(100)
    }
    request.delete()
    return false
}

/** Where each system keeps app data. UPHILL_DATA overrides it, for testing without touching real tasks. */
private fun dataFolder(): File {
    System.getenv("UPHILL_DATA")?.let { return File(it) }
    val home = System.getProperty("user.home")
    val os = System.getProperty("os.name").lowercase()
    return when {
        "mac" in os -> File(home, "Library/Application Support/${System.getProperty("uphill.folder") ?: "Uphill"}")
        "win" in os -> File(System.getenv("APPDATA") ?: home, "Uphill")
        else -> File(home, ".local/share/uphill")
    }
}
