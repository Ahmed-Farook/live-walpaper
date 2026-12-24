package com.uphill.app

import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.MacDesktop
import com.uphill.app.scene.SceneAnimator
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import java.awt.GraphicsEnvironment
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.delay
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface

/** The Mac's own wallpaper on each display, as file paths; a seam for tests. */
interface SystemWallpaper {
    fun current(): List<String?>
    fun set(display: Int, path: String)
}

/**
 * The climb on the Mac's lock screen. macOS shows its own wallpaper there and hides every app's
 * windows, live wallpaper included, so this keeps a still of the scene as that wallpaper.
 *
 * It replaces the user's picture, so that is remembered first and put back when this is turned off.
 * macOS only lets the Space in view be changed; the others are caught up as they are visited.
 */
class LockScreen(dataFolder: File, private val wallpaper: SystemWallpaper = MacDesktop) {
    private val folder = File(dataFolder, "lock-screen")
    private var drawn: List<Any?>? = null
    private var still: File? = null

    /** Runs until cancelled, which is how a change of [on] takes effect. */
    suspend fun run(on: Boolean) {
        while (true) {
            // Never turned on: nothing of ours can be showing, so there is nothing to put back.
            if (!on && !folder.exists()) return
            runCatching { step(on, TaskStore.state.value) }
            delay(5_000)
        }
    }

    internal fun step(on: Boolean, state: AppState) {
        if (on) redraw(state)
        wallpaper.current().forEachIndexed { display, path ->
            val ours = path != null && File(path).parentFile == folder
            val previous = File(folder, "previous-$display")
            if (on) {
                val picture = still ?: return
                if (!ours) {
                    // Without a picture to go back to, leave this display alone.
                    if (path == null) return@forEachIndexed
                    previous.writeText(path)
                }
                if (path != picture.path) wallpaper.set(display, picture.path)
            } else if (ours) {
                val back = (if (previous.exists()) previous else File(folder, "previous-0")).takeIf { it.exists() }?.readText()
                if (back != null) wallpaper.set(display, back)
            }
        }
    }

    /** Draws a new still when the scene looks different. A new name each time, or macOS shows its cached copy. */
    private fun redraw(state: AppState) {
        val target = SceneModel.target(state)
        val look = listOf(
            LocalDate.now(), (target.progress * 20).toInt(), target.total, target.done, target.cairns, target.focusing, target.scene,
            (target.mist * 4).toInt(), target.lamp, if (target.lamp) 0 else (target.hour * 2).toInt(),
        )
        if (look == drawn) return
        folder.mkdirs()
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        val scale = screen.defaultTransform.scaleX
        val width = (screen.bounds.width * scale).toInt()
        val height = (screen.bounds.height * scale).toInt()
        val file = File(folder, "climb-${System.currentTimeMillis()}.jpg")
        Surface.makeRasterN32Premul(width, height).use { surface ->
            SceneRenderer().draw(surface.canvas, width.toFloat(), height.toFloat(), SceneAnimator().step(target, 0f).first)
            surface.makeImageSnapshot().use { image ->
                val data = image.encodeToData(EncodedImageFormat.JPEG, 95) ?: return
                data.use { file.writeBytes(it.bytes) }
            }
        }
        drawn = look
        still = file
        // Spaces not visited lately may still show an older one, so a few are kept.
        folder.listFiles { f -> f.name.startsWith("climb-") }.orEmpty().sortedByDescending { it.name }.drop(5).forEach { it.delete() }
    }
}
