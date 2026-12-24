package com.uphill.app.platform

import com.sun.jna.Callback
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.WString
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Drawing where Windows draws the wallpaper. There is no official way, but the desktop makes a layer of its
 * own behind the icons for its wallpaper animations, and a window can be put into that.
 */
object WindowsDesktop {
    data class Monitor(val x: Int, val y: Int, val width: Int, val height: Int)

    private val user by lazy { NativeLibrary.getInstance("user32") }
    private val gdi by lazy { NativeLibrary.getInstance("gdi32") }

    private interface EachMonitor : Callback { fun invoke(monitor: Pointer?, dc: Pointer?, rect: Pointer?, data: Pointer?): Int }
    private interface EachWindow : Callback { fun invoke(window: Pointer?, data: Pointer?): Int }
    private interface WindowProcedure : Callback { fun invoke(window: Pointer?, message: Int, w: Pointer?, l: Pointer?): Pointer? }

    private fun call(name: String, vararg arguments: Any?) = user.getFunction(name).invokeInt(arrayOf(*arguments))
    private fun window(name: String, vararg arguments: Any?): Pointer? = user.getFunction(name).invokePointer(arrayOf(*arguments))
    private fun find(parent: Pointer?, after: Pointer?, type: String) = window("FindWindowExW", parent, after, WString(type), null)

    /** Real pixels for this thread, whatever the display's scaling, as in Explorer. Not before Windows 10. */
    private fun realPixels() { runCatching { window("SetThreadDpiAwarenessContext", Pointer(-4)) } }

    /** Every display, in the real pixels of the whole desktop. */
    fun monitors(): List<Monitor> {
        val answer = CompletableFuture<List<Monitor>>()
        thread(isDaemon = true, name = "displays") {
            realPixels()
            val all = mutableListOf<Monitor>()
            val each = object : EachMonitor {
                override fun invoke(monitor: Pointer?, dc: Pointer?, rect: Pointer?, data: Pointer?): Int {
                    val (left, top, right, bottom) = rect!!.getIntArray(0, 4)
                    all += Monitor(left, top, right - left, bottom - top)
                    return 1
                }
            }
            runCatching { call("EnumDisplayMonitors", null, null, each, null) }
            answer.complete(all)
        }
        return answer.get(5, TimeUnit.SECONDS)
    }

    /** Where to go: into [parent], just below [above] if that is given, with Windows' own wallpaper in [picture]. */
    private class Layer(val parent: Pointer, val above: Pointer?, val picture: Pointer?)

    private fun layer(): Layer? {
        val shell = window("FindWindowW", WString("Progman"), null) ?: return null
        // Asks for the layer, if it isn't there yet.
        user.getFunction("SendMessageTimeoutW").invokePointer(arrayOf(shell, 0x052C, Pointer(0xD), Pointer(1), 0, 1000, Memory(8)))
        // Since Windows 11 24H2 everything is inside the shell's window, which has no surface of its own.
        val flat = Pointer.nativeValue(window("GetWindowLongPtrW", shell, GWL_EXSTYLE) ?: Pointer.NULL) and WS_EX_NOREDIRECTIONBITMAP != 0L
        if (flat) return find(shell, null, "SHELLDLL_DefView")?.let { Layer(shell, it, find(shell, null, "WorkerW")) }
        var found: Pointer? = null
        val each = object : EachWindow {
            override fun invoke(window: Pointer?, data: Pointer?): Int {
                if (find(window, null, "SHELLDLL_DefView") != null) found = find(null, window, "WorkerW")
                return 1
            }
        }
        call("EnumWindows", each, null)
        return (found ?: find(shell, null, "WorkerW"))?.let { Layer(it, null, null) }
    }

    /** A picture, as rows of blue, green, red and a spare byte from the top down. */
    class Pixels(val memory: Memory, val width: Int, val height: Int)

    /**
     * A window filling [monitor] behind the desktop icons. Throws if the desktop has no place for it.
     * It is a layered one, with a surface of its own: the newest desktop shows no other, and on the older one it
     * leaves Windows' wallpaper below untouched, even if Uphill is ended by force. Windows only allows that inside
     * another window to programs that say they know Windows 8, see manifest.ps1.
     */
    class Backdrop(private val monitor: Monitor) {
        private val handle: Pointer
        private val runner: Thread
        private val lock = Any()
        private var shown: Pixels? = null

        // Windows calls it for as long as the window is there, so it must not be garbage collected before.
        private val procedure = object : WindowProcedure {
            override fun invoke(window: Pointer?, message: Int, w: Pointer?, l: Pointer?): Pointer? {
                when (message) {
                    WM_PAINT -> {
                        val paint = Memory(128)
                        val dc = window("BeginPaint", window, paint)
                        if (dc != null) runCatching { draw(dc) }
                        call("EndPaint", window, paint)
                        return null
                    }
                    WM_ERASEBKGND -> return Pointer(1)
                    WM_CLOSE -> { call("DestroyWindow", window); return null }
                    WM_DESTROY -> { user.getFunction("PostQuitMessage").invokeVoid(arrayOf(0)); return null }
                }
                return window("DefWindowProcW", window, message, w, l)
            }
        }

        init {
            val made = CompletableFuture<Pointer>()
            runner = thread(isDaemon = true, name = "wallpaper window") {
                realPixels()
                try { made.complete(open()) } catch (e: Throwable) { made.completeExceptionally(e); return@thread }
                val message = Memory(64)
                while (call("GetMessageW", message, null, 0, 0) > 0) window("DispatchMessageW", message)
            }
            handle = made.get(10, TimeUnit.SECONDS)
        }

        private fun failed(step: String): Nothing = error("$step ${Native.getLastError()}")

        private fun open(): Pointer {
            val layer = layer() ?: failed("layer")
            val name = "UphillWallpaper${System.identityHashCode(this)}"
            val title = Memory((name.length + 1) * 2L).apply { setWideString(0, name) }
            val kind = Memory(80).apply {
                clear()
                setInt(0, 80)
                setPointer(8, com.sun.jna.CallbackReference.getFunctionPointer(procedure))
                setPointer(64, title)
            }
            if (user.getFunction("RegisterClassExW").invokeInt(arrayOf(kind)) and 0xFFFF == 0) failed("class")
            val at = Memory(8).apply { setInt(0, monitor.x); setInt(4, monitor.y) }
            call("MapWindowPoints", null, layer.parent, at, 1)
            val window = window(
                "CreateWindowExW", WS_EX_NOACTIVATE or WS_EX_LAYERED, WString(name), WString("Uphill wallpaper"), WS_CHILD, at.getInt(0), at.getInt(4), monitor.width, monitor.height,
                layer.parent, null, null, null,
            ) ?: failed("window")
            call("SetLayeredWindowAttributes", window, 0, 255.toByte(), LWA_ALPHA)
            call("SetWindowPos", window, layer.above, at.getInt(0), at.getInt(4), monitor.width, monitor.height, SWP_NOACTIVATE)
            // Windows' own wallpaper has to stay below.
            if (layer.picture != null) call("SetWindowPos", layer.picture, window, 0, 0, 0, 0, SWP_NOACTIVATE or SWP_NOMOVE or SWP_NOSIZE)
            return window
        }

        /** Gone when Explorer was restarted. */
        val lost: Boolean get() = call("IsWindow", handle) == 0

        fun show(pixels: Pixels) {
            val first = shown == null
            synchronized(lock) { shown = pixels }
            if (first) {
                // Not while holding the lock: this waits for the window's own thread, which may be painting.
                call("ShowWindow", handle, SW_SHOWNOACTIVATE)
            }
            val dc = window("GetDC", handle) ?: return
            draw(dc)
            call("ReleaseDC", handle, dc)
        }

        private fun draw(dc: Pointer): Unit = synchronized(lock) {
            val p = shown ?: return
            val info = Memory(44).apply { clear(); setInt(0, 40); setInt(4, p.width); setInt(8, -p.height); setShort(12, 1); setShort(14, 32) }
            if (p.width != monitor.width) gdi.getFunction("SetStretchBltMode").invokeInt(arrayOf(dc, HALFTONE))
            gdi.getFunction("StretchDIBits").invokeInt(arrayOf(dc, 0, 0, monitor.width, monitor.height, 0, 0, p.width, p.height, p.memory, info, 0, SRCCOPY))
            Unit
        }

        /** The user's own wallpaper is back once this returns, and the last picture no longer needed. */
        fun close() {
            call("PostMessageW", handle, WM_CLOSE, null, null)
            runner.join(3_000)
            synchronized(lock) { shown = null }
        }
    }

    /** Whether Uphill opens by itself when the user signs in: a line in the user's own part of the registry. */
    object Startup {
        private const val KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"
        private val program get() = System.getProperty("jpackage.app-path")
        val possible get() = program != null

        private fun registry(vararg arguments: String) =
            ProcessBuilder("reg", *arguments).redirectErrorStream(true).start().run { inputStream.readBytes(); waitFor() == 0 }

        fun isOn(): Boolean = runCatching { registry("query", KEY, "/v", "Uphill") }.getOrDefault(false)

        fun set(on: Boolean) {
            runCatching {
                if (on) registry("add", KEY, "/v", "Uphill", "/t", "REG_SZ", "/d", "\\\"$program\\\" --background", "/f") else registry("delete", KEY, "/v", "Uphill", "/f")
            }
        }
    }

    /** Lets the Uphill that is already running come to the front, which Windows only allows with the say of the app in use. */
    fun letOthersForward() { runCatching { call("AllowSetForegroundWindow", -1) } }

    /** Windows lets a program come forward by itself only if it had the last input, so it gets one that does nothing. */
    fun bringForward(window: java.awt.Window) {
        runCatching {
            call("SendInput", 1, Memory(40).apply { clear() }, 40)
            call("SetForegroundWindow", Native.getWindowPointer(window))
        }
    }

    private const val GWL_EXSTYLE = -20
    private const val WS_EX_NOREDIRECTIONBITMAP = 0x00200000L
    private const val WS_EX_LAYERED = 0x00080000
    private const val WS_EX_NOACTIVATE = 0x08000000
    private const val WS_CHILD = 0x40000000
    private const val LWA_ALPHA = 2
    private const val SWP_NOSIZE = 0x1
    private const val SWP_NOMOVE = 0x2
    private const val SWP_NOACTIVATE = 0x10
    private const val SW_SHOWNOACTIVATE = 4
    private const val WM_DESTROY = 0x2
    private const val WM_PAINT = 0xF
    private const val WM_CLOSE = 0x10
    private const val WM_ERASEBKGND = 0x14
    private const val HALFTONE = 4
    private const val SRCCOPY = 0x00CC0020
}
