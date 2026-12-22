package com.uphill.app.platform

import com.sun.jna.Callback
import com.sun.jna.Function
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer

val IS_MAC = "mac" in System.getProperty("os.name").lowercase()

/**
 * Places a window where macOS draws the wallpaper: behind the desktop icons and every other window,
 * on all Spaces, ignoring the mouse. Java has no API for this, so it asks AppKit directly.
 */
object MacDesktop {
    private interface Work : Callback {
        fun invoke(context: Pointer?)
    }

    private val system by lazy { NativeLibrary.getInstance("System") }
    private val objc by lazy { NativeLibrary.getInstance("objc") }
    private val graphics by lazy { NativeLibrary.getInstance("CoreGraphics") }

    // Native code calls these later, so they must not be garbage collected before then.
    private val pending = mutableSetOf<Work>()

    /** Pins every window of this app called [title]. */
    fun pinToWallpaper(title: String) = onMainThread {
        val app = ask(objc.getFunction("objc_getClass").invokePointer(arrayOf("NSApplication")), "sharedApplication")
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

    private fun ask(target: Pointer?, selector: String, vararg arguments: Any): Pointer? {
        val sel = objc.getFunction("sel_registerName").invokePointer(arrayOf(selector))
        return objc.getFunction("objc_msgSend").invokePointer(arrayOf(target, sel, *arguments))
    }

    private fun send(target: Pointer, selector: String, argument: Any) {
        val sel = objc.getFunction("sel_registerName").invokePointer(arrayOf(selector))
        val msgSend: Function = objc.getFunction("objc_msgSend")
        msgSend.invokeVoid(arrayOf(target, sel, argument))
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
