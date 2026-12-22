package com.uphill.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.MacDesktop
import com.uphill.app.scene.SceneAnimator
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import com.uphill.app.ui.Group
import com.uphill.app.ui.PrimaryButton
import com.uphill.app.ui.SecondaryButton
import com.uphill.app.ui.Segmented
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import javax.swing.JComponent
import javax.swing.JFrame
import javax.swing.SwingUtilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Surface

private const val TITLE = "Uphill wallpaper"

/**
 * The live wallpaper on a Mac: the scene in a window on each display, pinned behind the desktop
 * icons. The user's own wallpaper is never touched, so it is back the moment these windows close.
 */
@Composable
fun DesktopWallpaper() {
    var screens by remember { mutableStateOf(screens()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3_000) // displays come and go, and change size
            screens = screens()
        }
    }
    screens.forEach { screen ->
        key(screen) {
            DisposableEffect(Unit) {
                val window = WallpaperWindow(screen)
                onDispose { window.close() }
            }
        }
    }
}

private data class Screen(val bounds: Rectangle, val scale: Double)

private fun screens(): List<Screen> = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
    .map { Screen(it.defaultConfiguration.bounds, it.defaultConfiguration.defaultTransform.scaleX) }

/**
 * One display's wallpaper. A plain window showing a picture, not a Compose one: those hold hundreds
 * of megabytes of graphics memory each, too much for something that is nearly always still.
 */
private class WallpaperWindow(screen: Screen) {
    private val width = (screen.bounds.width * screen.scale).toInt()
    private val height = (screen.bounds.height * screen.scale).toInt()
    private val still = Picture(width, height)
    /** Half size, a quarter of the work: smooth while things move, when nobody can see the difference. */
    private val moving = Picture(width / 2, height / 2)
    @Volatile private var shown = still
    private val renderer = SceneRenderer()
    private val animator = SceneAnimator()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Only touched on the UI thread: a window switched off while still starting must stay off. */
    private var closed = false

    private val view = object : JComponent() {
        override fun paintComponent(g: Graphics) {
            (g as Graphics2D).setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(shown.image, 0, 0, getWidth(), getHeight(), null)
        }
    }

    private val frame = JFrame(TITLE).apply {
        isUndecorated = true
        focusableWindowState = false
        contentPane = view
        bounds = screen.bounds
    }

    init {
        scope.launch {
            draw(0f)
            // Pinned before it is shown, or it would flash in front of everything.
            SwingUtilities.invokeAndWait { if (!closed) frame.addNotify() }
            MacDesktop.pinToWallpaper(TITLE)
            SwingUtilities.invokeAndWait { if (!closed) frame.isVisible = true }
            MacDesktop.pinToWallpaper(TITLE)
            TaskStore.state.collectLatest { animate() }
        }
    }

    /** Runs until the scene rests, then only keeps up with the clock. Restarted by every change. */
    private suspend fun animate() {
        var last = 0L
        while (true) {
            val now = System.nanoTime()
            val moving = draw(if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f))
            SwingUtilities.invokeAndWait { view.paintImmediately(0, 0, view.width, view.height) }
            val focusing = TaskStore.state.value.focus != null
            when {
                // In a focus session the boulder creeps up in small steps.
                moving && focusing && !animator.moving -> { last = 0L; delay(5_000) }
                moving -> { last = now; delay((33 - (System.nanoTime() - now) / 1_000_000).coerceAtLeast(1)) }
                else -> { last = 0L; delay(60_000) }
            }
        }
    }

    private fun draw(dt: Float): Boolean {
        val (f, animating) = animator.step(SceneModel.target(TaskStore.state.value), dt)
        val picture = if (animating && TaskStore.state.value.focus == null || animator.moving) moving else still
        picture.draw { canvas ->
            canvas.save()
            canvas.scale(picture.width / width.toFloat(), picture.height / height.toFloat())
            renderer.draw(canvas, width.toFloat(), height.toFloat(), f)
            canvas.restore()
        }
        shown = picture
        return animating
    }

    fun close() {
        closed = true
        frame.dispose()
        // Drawing uses memory outside the Java heap, so it must have stopped before that is freed.
        scope.coroutineContext[Job]!!.apply { invokeOnCompletion { still.close(); moving.close() } }.cancel()
    }
}

/** A bitmap that Skia draws into and Swing can show. */
private class Picture(val width: Int, val height: Int) {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    private val pixels = (image.raster.dataBuffer as DataBufferInt).data
    private val memory = Memory(width * height * 4L)
    private val surface = Surface.makeRasterDirect(
        ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL), Pointer.nativeValue(memory), width * 4,
    )

    fun draw(block: (Canvas) -> Unit) {
        block(surface.canvas)
        memory.read(0, pixels, 0, pixels.size)
    }

    fun close() {
        surface.close()
        memory.close()
    }
}

/** The Mac-only part of Settings. */
@Composable
fun WallpaperSettings(on: Boolean, lockScreen: Boolean) {
    Group(
        "Live wallpaper",
        if (on) "Closing the window keeps the wallpaper going; quitting Uphill stops it. To have it back after a restart, " +
            "right-click Uphill in the Dock and choose Options > Open at Login."
        else "Puts the climb behind your desktop icons, on every display. The boulder moves whenever you finish a task. " +
            "Your own wallpaper isn't changed.",
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (on) SecondaryButton("Turn off live wallpaper") { TaskStore.setDesktopWallpaper(false) }
            else PrimaryButton("Set as wallpaper") { TaskStore.setDesktopWallpaper(true) }
        }
    }
    if (on) {
        Group(
            "Lock screen",
            "Shows the climb there too, as a still picture that follows your progress. This replaces your Mac's own wallpaper; " +
                "turning it off puts your picture back.",
        ) {
            Segmented(listOf(false, true), lockScreen, { if (it) "On" else "Off" }, { TaskStore.setLockScreen(it) })
        }
    }
}
