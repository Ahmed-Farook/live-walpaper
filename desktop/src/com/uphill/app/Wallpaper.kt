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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.IS_MAC
import com.uphill.app.platform.MacDesktop
import com.uphill.app.platform.WindowsDesktop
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
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Surface

private const val TITLE = "Uphill wallpaper"

/** True while the desktop won't take the wallpaper, which Settings then says. */
private var refused by mutableStateOf(false)

/**
 * The live wallpaper on a computer: the scene in a window on each display, pinned behind the desktop
 * icons. The user's own wallpaper is never touched, so it is back the moment these windows close.
 */
@Composable
fun DesktopWallpaper() {
    var screens by remember { mutableStateOf(emptyList<Screen>()) }
    var round by remember { mutableStateOf(0) }
    val windows = remember { mutableSetOf<WallpaperWindow>() }
    LaunchedEffect(Unit) {
        while (true) {
            screens = withContext(Dispatchers.IO) { runCatching { screens() }.getOrDefault(screens) }
            // Windows' desktop may not be up yet, or may have been restarted, and then has to be asked again.
            if (windows.any { it.lost }) round++
            delay(3_000) // displays come and go, and change size
        }
    }
    screens.forEach { screen ->
        key(screen, round) {
            DisposableEffect(Unit) {
                val window = WallpaperWindow(screen).also { windows += it }
                onDispose {
                    windows -= window
                    window.close()
                }
            }
        }
    }
}

/** [bounds] in the system's own units, and [width] by [height] real pixels. */
private data class Screen(val bounds: Rectangle, val width: Int, val height: Int)

private fun screens(): List<Screen> =
    if (IS_MAC) GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { device ->
        val (bounds, scale) = device.defaultConfiguration.run { bounds to defaultTransform.scaleX }
        Screen(bounds, (bounds.width * scale).toInt(), (bounds.height * scale).toInt())
    } else WindowsDesktop.monitors().map { Screen(Rectangle(it.x, it.y, it.width, it.height), it.width, it.height) }

/** What holds the pictures up on one display. */
private interface Backdrop {
    /** Called off the UI thread. */
    fun show(picture: Picture)
    val lost: Boolean get() = false
    /** Called on the UI thread, once. [show] may still be running. */
    fun close()
    /** Called after the last [show]. */
    fun end() {}
}

private class MacBackdrop(private val screen: Screen) : Backdrop {
    /** Only touched on the UI thread: a window switched off while still starting must stay off. */
    private var closed = false
    private var up = false
    @Volatile private var shown: Picture? = null

    private val view = object : JComponent() {
        override fun paintComponent(g: Graphics) {
            (g as Graphics2D).setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(shown?.image ?: return, 0, 0, getWidth(), getHeight(), null)
        }
    }

    private val frame = JFrame(TITLE).apply {
        isUndecorated = true
        focusableWindowState = false
        contentPane = view
        bounds = screen.bounds
    }

    override fun show(picture: Picture) {
        picture.toImage()
        shown = picture
        if (!up) {
            up = true
            // Pinned before it is shown, or it would flash in front of everything.
            SwingUtilities.invokeAndWait { if (!closed) frame.addNotify() }
            MacDesktop.pinToWallpaper(TITLE)
            SwingUtilities.invokeAndWait { if (!closed) frame.isVisible = true }
            MacDesktop.pinToWallpaper(TITLE)
        }
        SwingUtilities.invokeAndWait { view.paintImmediately(0, 0, view.width, view.height) }
    }

    override fun close() {
        closed = true
        frame.dispose()
    }
}

private class WindowsBackdrop(private val screen: Screen) : Backdrop {
    private var window: WindowsDesktop.Backdrop? = null
    @Volatile private var failed = false

    override fun show(picture: Picture) {
        if (failed) return
        val window = window ?: runCatching { WindowsDesktop.Backdrop(screen.bounds.run { WindowsDesktop.Monitor(x, y, width, height) }) }
            .onFailure { System.err.println("No wallpaper: $it") }.getOrNull()
        this.window = window
        failed = window == null
        refused = failed
        window?.show(picture.pixels)
    }

    override val lost get() = failed || window?.lost == true
    override fun close() { refused = false }
    override fun end() { window?.close() }
}

/**
 * One display's wallpaper. A plain window showing a picture, not a Compose one: those hold hundreds
 * of megabytes of graphics memory each, too much for something that is nearly always still.
 */
private class WallpaperWindow(screen: Screen) {
    private val width = screen.width
    private val height = screen.height
    private val still = Picture(width, height)
    /** Half size, a quarter of the work: smooth while things move, when nobody can see the difference. */
    private val moving = Picture(width / 2, height / 2)
    private val backdrop = if (IS_MAC) MacBackdrop(screen) else WindowsBackdrop(screen)
    private val renderer = SceneRenderer()
    private val animator = SceneAnimator()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val lost get() = backdrop.lost

    init { scope.launch { TaskStore.state.collectLatest { animate() } } }

    /** Runs until the scene rests, then only keeps up with the clock. Restarted by every change. */
    private suspend fun animate() {
        var last = 0L
        while (true) {
            val now = System.nanoTime()
            val moving = draw(if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f))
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
        backdrop.show(picture)
        return animating
    }

    fun close() {
        backdrop.close()
        // Drawing uses memory outside the Java heap, so it must have stopped before that is freed.
        scope.coroutineContext[Job]!!.apply { invokeOnCompletion { backdrop.end(); still.close(); moving.close() } }.cancel()
    }
}

/** A bitmap that Skia draws into, and Swing or Windows can show. */
private class Picture(val width: Int, val height: Int) {
    val image by lazy { BufferedImage(width, height, BufferedImage.TYPE_INT_RGB) }
    private val memory = Memory(width * height * 4L)
    private val surface = Surface.makeRasterDirect(
        ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL), Pointer.nativeValue(memory), width * 4,
    )

    val pixels = WindowsDesktop.Pixels(memory, width, height)

    fun draw(block: (Canvas) -> Unit) = block(surface.canvas)

    fun toImage() { (image.raster.dataBuffer as DataBufferInt).data.let { memory.read(0, it, 0, it.size) } }

    fun close() {
        surface.close()
        memory.close()
    }
}

/** The computer-only part of Settings. */
@Composable
fun WallpaperSettings(on: Boolean, lockScreen: Boolean) {
    Group(
        "Live wallpaper",
        if (on && refused) "Your desktop isn't taking the wallpaper yet. Uphill keeps trying."
        else if (on && !IS_MAC) "Closing the window keeps the wallpaper going, with an icon near the clock. To stop it, turn it off here, or right-click the icon and choose Quit."
        else if (on) "Closing the window keeps the wallpaper going; quitting Uphill stops it. To have it back after a restart, " +
            "right-click Uphill in the Dock and choose Options > Open at Login."
        else "Puts the climb behind your desktop icons, on every display. The boulder moves whenever you finish a task. " +
            "Your own wallpaper isn't changed.",
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (on) SecondaryButton("Turn off live wallpaper") { TaskStore.setDesktopWallpaper(false) }
            else PrimaryButton("Set as wallpaper") { TaskStore.setDesktopWallpaper(true) }
        }
    }
    if (on && !IS_MAC && WindowsDesktop.Startup.possible) {
        var starts by remember { mutableStateOf<Boolean?>(null) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(Unit) { starts = withContext(Dispatchers.IO) { WindowsDesktop.Startup.isOn() } }
        Group("Open with Windows", "Brings the wallpaper back by itself after a restart, without opening the window.") {
            Segmented(listOf(false, true), starts, { if (it == true) "On" else "Off" }, {
                starts = it
                scope.launch(Dispatchers.IO) { WindowsDesktop.Startup.set(it == true) }
            })
        }
    }
    if (on && IS_MAC) {
        Group(
            "Lock screen",
            "Shows the climb there too, as a still picture that follows your progress. This replaces your Mac's own wallpaper; " +
                "turning it off puts your picture back.",
        ) {
            Segmented(listOf(false, true), lockScreen, { if (it) "On" else "Off" }, { TaskStore.setLockScreen(it) })
        }
    }
}
