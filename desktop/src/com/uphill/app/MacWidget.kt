package com.uphill.app

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sun.jna.NativeLibrary
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.MAC_APP
import com.uphill.app.ui.Group
import com.uphill.app.ui.WidgetLook
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import kotlinx.coroutines.delay

/**
 * The app's side of the desktop widget in desktop/widget, which macOS runs as a process of its own. It
 * reads the saved tasks itself. While the app is open it can't change them, so it leaves requests in a
 * folder; while the app is closed it makes the change on its own.
 */
class MacWidget(dataFolder: File) {
    private val requests = File(dataFolder, "widget-requests")
    private val reload by lazy {
        val library = MAC_APP?.let { File(it, "Contents/Frameworks/libUphillReload.dylib") }?.takeIf { it.exists() }
        library?.let { NativeLibrary.getInstance(it.path).getFunction("uphill_reload_widgets") }
    }

    /** Tells macOS to draw the widget again. The tasks must have been saved. */
    fun reload() { runCatching { reload?.invokeVoid(emptyArray()) } }

    /**
     * macOS can keep the widget's process through an update. It is then the old version still, and macOS turns
     * down whatever it draws, so the widget stands still. Ended here, a new one starts when the widget is next drawn.
     */
    internal fun endOld(app: File? = MAC_APP) {
        val program = File(app ?: return, "Contents/PlugIns/UphillWidget.appex/Contents/MacOS/UphillWidget").path
        runCatching {
            val changed = (Files.getAttribute(app.toPath(), "unix:ctime") as FileTime).toInstant()
            ProcessHandle.allProcesses()
                .filter { it.info().command().orElse("") == program && it.info().startInstant().map(changed::isAfter).orElse(true) }
                .forEach { it.destroyForcibly() }
        }
    }

    /** Ticks what is clicked in the widget, for as long as the app runs. */
    suspend fun watch() {
        while (true) {
            answer()
            delay(200)
        }
    }

    internal fun answer() {
        requests.listFiles()?.sortedBy { it.lastModified() }?.forEach { request ->
            // The widget has long given up on an old one: carrying it out now would only surprise.
            val fresh = System.currentTimeMillis() - request.lastModified() < 10_000
            if (request.delete() && fresh) request.name.substringBefore("-").toLongOrNull()?.let { TaskStore.toggle(it) }
        }
    }
}

@Composable
fun MacWidgetSettings(state: AppState) {
    Group(
        "Widget",
        "Ticks tasks off from your desktop, even while Uphill is closed, and + adds a new one. In the medium and large sizes, click a task's text to edit it. To add the widget, right-click the desktop, choose Edit Widgets and " +
            "search for Uphill. Needs macOS 14 or later.",
    ) {}
    WidgetLook(state, seeThrough = false)
    Spacer(Modifier.height(8.dp))
}
