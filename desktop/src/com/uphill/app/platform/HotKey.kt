package com.uphill.app.platform

import com.sun.jna.Callback
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The keys that open the small "Add a task" bar from any app. Settings keeps the number of one, from 1. */
val QUICK_KEYS = if (IS_MAC) listOf("\u2303\u2325U", "\u2303\u21E7U") else listOf("Ctrl+Shift+U", "Alt+Shift+U")

/** Keys that reach Uphill while another app is in front. The systems hand over only these, never what else is typed. */
object HotKey {
    @Volatile private var pressed: () -> Unit = {}
    private var release: () -> Unit = {}

    /** Listens for number [choice] of [QUICK_KEYS] in place of the last one; 0 for none. False if another app has it. */
    @Synchronized
    fun use(choice: Int, onPress: () -> Unit): Boolean {
        release()
        release = {}
        pressed = onPress
        if (choice !in 1..QUICK_KEYS.size) return true
        val undo = runCatching { if (IS_MAC) onMac(choice) else onWindows(choice) }.getOrNull() ?: return false
        release = undo
        return true
    }

    // ------------------------------------------------------------ macOS, whose old Carbon still does this without asking for any permission

    private interface Handler : Callback {
        fun invoke(next: Pointer?, event: Pointer?, data: Pointer?): Int
    }

    private val handler = object : Handler {
        override fun invoke(next: Pointer?, event: Pointer?, data: Pointer?): Int {
            pressed()
            return 0
        }
    }
    private var listening = false

    private fun onMac(choice: Int): (() -> Unit)? {
        val carbon = NativeLibrary.getInstance("Carbon")
        val key = MacDesktop.fromMainThread {
            val target = carbon.getFunction("GetEventDispatcherTarget").invokePointer(emptyArray())
            if (!listening) {
                val kind = Memory(8).apply { setInt(0, 0x6B657962 /* 'keyb' */); setInt(4, 5 /* pressed */) }
                listening = carbon.getFunction("InstallEventHandler").invokeInt(arrayOf(target, handler, 1L, kind, Pointer.NULL, Pointer.NULL)) == 0
            }
            val modifiers = 0x1000 /* control */ or if (choice == 1) 0x0800 /* option */ else 0x0200 /* shift */
            val made = Memory(8).apply { setPointer(0, Pointer.NULL) }
            val status = carbon.getFunction("RegisterEventHotKey").invokeInt(arrayOf(U_ON_MAC, modifiers, (1L shl 32) or 0x55504849, target, 0, made))
            made.getPointer(0)?.takeIf { status == 0 && listening }
        } ?: return null
        return { MacDesktop.fromMainThread { carbon.getFunction("UnregisterEventHotKey").invokeInt(arrayOf(key)) } }
    }

    // ------------------------------------------------------------ Windows, which sends a message to the thread that asked

    private fun onWindows(choice: Int): (() -> Unit)? {
        val user = NativeLibrary.getInstance("user32")
        val answer = CompletableFuture<Int>()
        thread(isDaemon = true, name = "hot key") {
            val modifiers = 0x4000 /* not again while held */ or 4 /* shift */ or if (choice == 1) 2 /* control */ else 1 /* alt */
            val got = runCatching { user.getFunction("RegisterHotKey").invokeInt(arrayOf(Pointer.NULL, 1, modifiers, 'U'.code)) }.getOrDefault(0)
            answer.complete(if (got == 0) 0 else NativeLibrary.getInstance("kernel32").getFunction("GetCurrentThreadId").invokeInt(emptyArray()))
            if (got == 0) return@thread
            val message = Memory(64)
            while (user.getFunction("GetMessageW").invokeInt(arrayOf(message, Pointer.NULL, 0, 0)) > 0) {
                if (message.getInt(8) == WM_HOTKEY) pressed()
            }
            user.getFunction("UnregisterHotKey").invokeInt(arrayOf(Pointer.NULL, 1))
        }
        val id = answer.get(5, TimeUnit.SECONDS).takeIf { it != 0 } ?: return null
        return { user.getFunction("PostThreadMessageW").invokeInt(arrayOf(id, WM_QUIT, Pointer.NULL, Pointer.NULL)) }
    }

    private const val U_ON_MAC = 32
    private const val WM_HOTKEY = 0x0312
    private const val WM_QUIT = 0x0012
}
