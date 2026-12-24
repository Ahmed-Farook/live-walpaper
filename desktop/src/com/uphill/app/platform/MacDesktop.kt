package com.uphill.app.platform

import com.sun.jna.Callback
import com.sun.jna.Function
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.uphill.app.SystemWallpaper
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

val IS_MAC = "mac" in System.getProperty("os.name").lowercase()

/**
 * What Java has no API for, asked of AppKit directly: placing a window where macOS draws the wallpaper
 * (behind the desktop icons and every other window, on all Spaces, ignoring the mouse), and reading and
 * changing the system's own wallpaper.
 */
object MacDesktop : SystemWallpaper {
    private interface Work : Callback {
        fun invoke(context: Pointer?)
    }

    private val system by lazy { NativeLibrary.getInstance("System") }
    private val objc by lazy { NativeLibrary.getInstance("objc") }
    private val graphics by lazy { NativeLibrary.getInstance("CoreGraphics") }

    // Native code calls these later, so they must not be garbage collected before then.
    private val pending = mutableSetOf<Work>()

    override fun current(): List<String?> = fromMainThread {
        val workspace = ask(type("NSWorkspace"), "sharedWorkspace")
        screens().map { ask(ask(ask(workspace, "desktopImageURLForScreen:", it), "path"), "UTF8String")?.getString(0, "UTF-8") }
    } ?: emptyList()

    override fun set(display: Int, path: String) {
        fromMainThread {
            val workspace = ask(type("NSWorkspace"), "sharedWorkspace")
            val screen = screens().getOrNull(display) ?: return@fromMainThread
            val url = ask(type("NSURL"), "fileURLWithPath:", ask(type("NSString"), "stringWithUTF8String:", path)!!)!!
            // The same way of fitting the screen as before, so the user's choice survives.
            val options = ask(workspace, "desktopImageOptionsForScreen:", screen) ?: ask(type("NSDictionary"), "dictionary")!!
            ask(workspace, "setDesktopImageURL:forScreen:options:error:", url, screen, options, Pointer.NULL)
        }
    }

    private fun type(name: String) = objc.getFunction("objc_getClass").invokePointer(arrayOf(name))

    private fun screens(): List<Pointer> {
        val all = ask(type("NSScreen"), "screens")
        val count = Pointer.nativeValue(ask(all, "count") ?: Pointer.NULL)
        return (0 until count).mapNotNull { ask(all, "objectAtIndex:", it) }
    }

    /** Pins every window of this app called [title]. */
    fun pinToWallpaper(title: String) = onMainThread {
        val app = ask(type("NSApplication"), "sharedApplication")
        val windows = ask(app, "windows")
        val count = Pointer.nativeValue(ask(windows, "count") ?: Pointer.NULL)
        for (i in 0 until count) {
            val window = ask(windows, "objectAtIndex:", i) ?: continue
            if (ask(ask(window, "title"), "UTF8String")?.getString(0, "UTF-8") != title) continue
            val level = graphics.getFunction("CGWindowLevelForKey").invokeInt(arrayOf(DESKTOP_WINDOW_LEVEL_KEY))
            send(window, "setLevel:", level.toLong())
            send(window, "setCollectionBehavior:", ALL_SPACES or STATIONARY or IGNORES_CYCLE or FULL_SCREEN_NONE)
            send(window, "setIgnoresMouseEvents:", 1.toByte())
            send(window, "setHasShadow:", 0.toByte())
        }
    }

    /** The app in front, to give the screen back to; null if that is Uphill itself. */
    fun appInFront(): Pointer? = fromMainThread {
        val app = ask(ask(type("NSWorkspace"), "sharedWorkspace"), "frontmostApplication") ?: return@fromMainThread null
        val own = Pointer.nativeValue(ask(app, "processIdentifier") ?: Pointer.NULL).toInt() == ProcessHandle.current().pid().toInt()
        if (own) null else ask(app, "retain")
    }

    fun bringBack(app: Pointer) = onMainThread {
        ask(app, "activateWithOptions:", 0L)
        ask(app, "release")
    }

    private fun ask(target: Pointer?, selector: String, vararg arguments: Any?): Pointer? {
        val sel = objc.getFunction("sel_registerName").invokePointer(arrayOf(selector))
        return objc.getFunction("objc_msgSend").invokePointer(arrayOf(target, sel, *arguments))
    }

    private fun send(target: Pointer, selector: String, argument: Any) {
        val sel = objc.getFunction("sel_registerName").invokePointer(arrayOf(selector))
        val msgSend: Function = objc.getFunction("objc_msgSend")
        msgSend.invokeVoid(arrayOf(target, sel, argument))
    }

    /** Waits for the answer, so it must not be called on the main thread itself. */
    internal fun <T> fromMainThread(block: () -> T): T? {
        val answer = CompletableFuture<T?>()
        onMainThread { answer.complete(runCatching(block).getOrNull()) }
        return runCatching { answer.get(5, TimeUnit.SECONDS) }.getOrNull()
    }

    /** AppKit only allows windows to be changed on the process's main thread, which isn't Java's UI thread. */
    private fun onMainThread(block: () -> Unit) {
        val work = object : Work {
            override fun invoke(context: Pointer?) {
                runCatching(block)
                synchronized(pending) { pending.remove(this) }
            }
        }
        synchronized(pending) { pending.add(work) }
        val mainQueue = system.getGlobalVariableAddress("_dispatch_main_q")
        system.getFunction("dispatch_async_f").invokeVoid(arrayOf(mainQueue, Pointer.NULL, work))
    }

    private const val DESKTOP_WINDOW_LEVEL_KEY = 2
    private const val ALL_SPACES = 1L
    private const val STATIONARY = 1L shl 4
    private const val IGNORES_CYCLE = 1L shl 6
    private const val FULL_SCREEN_NONE = 1L shl 9
}
