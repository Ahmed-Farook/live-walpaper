package com.uphill.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.uphill.app.data.TaskStore
import com.uphill.app.ui.App
import com.uphill.app.ui.UphillTheme
import java.awt.Dimension
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import javax.swing.JOptionPane
import kotlin.system.exitProcess

private val VERSION = System.getProperty("uphill.version") ?: "dev"

fun main() {
    val folder = dataFolder()
    folder.mkdirs()
    // Two copies would overwrite each other's tasks. The lock is held until the process ends.
    if (lock(folder) == null) {
        JOptionPane.showMessageDialog(null, "Uphill is already open.", "Uphill", JOptionPane.INFORMATION_MESSAGE)
        exitProcess(0)
    }
    TaskStore.init(folder)
    // Runs however the app quits: closing the window, Cmd+Q, or logging out.
    Runtime.getRuntime().addShutdownHook(Thread { runCatching { TaskStore.save() } })

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Uphill",
            icon = painterResource("icon.png"),
            state = rememberWindowState(size = DpSize(1120.dp, 740.dp), position = WindowPosition(androidx.compose.ui.Alignment.Center)),
        ) {
            window.minimumSize = Dimension(400, 620)
            val state by TaskStore.state.collectAsState()
            UphillTheme { App(state, VERSION, allowTwoPane = true) }
        }
    }
}

private var held: FileLock? = null

private fun lock(folder: File): FileLock? {
    held = runCatching { RandomAccessFile(File(folder, "lock"), "rw").channel.tryLock() }.getOrNull()
    return held
}

/** Where each system keeps app data. UPHILL_DATA overrides it, for testing without touching real tasks. */
private fun dataFolder(): File {
    System.getenv("UPHILL_DATA")?.let { return File(it) }
    val home = System.getProperty("user.home")
    val os = System.getProperty("os.name").lowercase()
    return when {
        "mac" in os -> File(home, "Library/Application Support/Uphill")
        "win" in os -> File(System.getenv("APPDATA") ?: home, "Uphill")
        else -> File(home, ".local/share/uphill")
    }
}
