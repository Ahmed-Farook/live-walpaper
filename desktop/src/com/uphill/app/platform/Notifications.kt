package com.uphill.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sun.jna.NativeLibrary
import com.uphill.app.data.Reminder
import com.uphill.app.data.Reminders
import com.uphill.app.data.TaskStore
import java.awt.Desktop
import java.awt.SystemTray
import java.awt.TrayIcon
import java.io.File
import java.net.URI
import java.time.LocalDateTime
import java.time.ZoneId
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Whether reminders can be seen, how to change that, and what to tell the user about their [limits] here. */
class Notifications(val allowed: Boolean, val limits: String, val ask: () -> Unit)

/** Hands the Mac its reminders for the week ahead. Windows has no such place for them, so there Uphill shows them itself while open. */
object Notifier {
    private val library by lazy {
        val file = MAC_APP?.let { File(it, "Contents/Frameworks/libUphillReload.dylib") }?.takeIf { it.exists() }
        file?.let { NativeLibrary.getInstance(it.path) }
    }

    fun start() {
        runCatching { library?.getFunction("uphill_notify_start")?.invokeVoid(emptyArray()) }
        refresh()
        if (!IS_MAC) thread(isDaemon = true, name = "reminders") { watch() }
    }

    /** After every change of the tasks. */
    @Synchronized
    fun refresh() {
        val library = library ?: return
        val now = LocalDateTime.now()
        val coming = Reminders.between(TaskStore.state.value, now, now.plusDays(7)).take(60) // macOS keeps 64
        val json = JSONArray(coming.map { r ->
            JSONObject().put("id", "${r.task ?: "evening"}-${r.at}").put("title", r.title).put("text", r.text)
                .put("at", r.at.atZone(ZoneId.systemDefault()).toEpochSecond())
        }).toString()
        runCatching { library.getFunction("uphill_notify_schedule").invokeVoid(arrayOf(json.toByteArray() + 0)) }
    }

    /** As in Notify.swift: 0 not asked yet, 1 no, 2 yes. */
    fun status(): Int = library?.let { runCatching { it.getFunction("uphill_notify_status").invokeInt(emptyArray()) }.getOrNull() } ?: 2

    fun ask() {
        if (status() == 1) runCatching { Desktop.getDesktop().browse(URI("x-apple.systempreferences:com.apple.Notifications-Settings.extension")) }
        else runCatching { library?.getFunction("uphill_notify_ask")?.invokeVoid(emptyArray()) }
        // macOS drops reminders given to it before the user said yes, so it needs them again.
        thread(isDaemon = true, name = "permission") {
            for (i in 1..300) {
                Thread.sleep(1_000)
                if (status() == 2) return@thread refresh()
            }
        }
    }

    private fun watch() {
        var seen = LocalDateTime.now()
        while (true) {
            Thread.sleep(5_000)
            val now = LocalDateTime.now()
            // After a sleep only the last hour still matters.
            val due = Reminders.between(TaskStore.state.value, maxOf(seen, now.minusHours(1)), now)
            seen = now
            if (due.isNotEmpty()) runCatching { show(due) }
        }
    }

    /** Windows shows a notification only for an icon in its tray, so there is one for as long as that takes. */
    private fun show(due: List<Reminder>) {
        if (!SystemTray.isSupported()) return
        val icon = TrayIcon(ImageIO.read(Notifier::class.java.getResource("/icon.png")), "Uphill").apply { isImageAutoSize = true }
        SystemTray.getSystemTray().add(icon)
        due.forEach {
            icon.displayMessage(it.title, it.text, TrayIcon.MessageType.NONE)
            Thread.sleep(6_000)
        }
        SystemTray.getSystemTray().remove(icon)
    }
}

@Composable
fun rememberNotifications(): Notifications {
    var status by remember { mutableStateOf(2) }
    LaunchedEffect(Unit) {
        // The user answers in a window of the system's, or changes their mind in its settings.
        while (true) {
            status = withContext(Dispatchers.IO) { Notifier.status() }
            delay(2_000)
        }
    }
    return Notifications(status == 2, if (IS_MAC) "" else " Reminders come while Uphill is open.") { Notifier.ask() }
}
