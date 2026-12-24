package com.uphill.app

import com.sun.jna.Memory
import com.uphill.app.platform.HotKey
import com.uphill.app.platform.IS_MAC
import com.uphill.app.platform.WindowsDesktop
import java.awt.Color
import java.awt.Rectangle
import java.awt.Robot
import java.awt.event.KeyEvent
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** What is asked of Windows itself; it only runs there. */
class WindowsTest {
    @Before fun onlyThere() = assumeTrue(System.getProperty("os.name").startsWith("Windows"))

    private fun share(screen: Rectangle, name: String, color: Color): Double {
        val picture = Robot().createScreenCapture(screen)
        ImageIO.write(picture, "png", File("build/$name.png"))
        val points = (0 until 40).flatMap { x -> (0 until 30).map { y -> picture.getRGB(x * picture.width / 40, y * picture.height / 30) and 0xFFFFFF } }
        return points.count { it == color.rgb and 0xFFFFFF }.toDouble() / points.size
    }

    @Test fun drawsBehindTheIcons() {
        ProcessBuilder("powershell", "-Command", "(New-Object -ComObject Shell.Application).MinimizeAll()").start().waitFor()
        Thread.sleep(1_500)
        val monitors = WindowsDesktop.monitors()
        assertTrue("$monitors", monitors.isNotEmpty() && monitors.all { it.width > 0 && it.height > 0 })
        val m = monitors.first { it.x == 0 && it.y == 0 }
        val screen = Rectangle(0, 0, m.width, m.height)
        val color = Color(200, 30, 90)
        assertTrue(share(screen, "windows-before", color) < 0.01)
        // Half size, as while the boulder moves.
        val memory = Memory(m.width / 2 * (m.height / 2) * 4L)
        for (i in 0 until memory.size() / 4) memory.setInt(i * 4, color.rgb)
        val backdrop = WindowsDesktop.Backdrop(m)
        backdrop.show(WindowsDesktop.Pixels(memory, m.width / 2, m.height / 2))
        Thread.sleep(1_000)
        val shown = share(screen, "windows-backdrop", color)
        assertTrue("only $shown of the screen", shown > 0.7)
        assertFalse(backdrop.lost)
        backdrop.close()
        assertTrue(backdrop.lost)
        Thread.sleep(1_500)
        assertTrue("the wallpaper is back", share(screen, "windows-after", color) < 0.01)
    }

    @Test fun hearsItsKeys() {
        val presses = AtomicInteger()
        val robot = Robot()
        fun press(vararg keys: Int) { keys.forEach(robot::keyPress); robot.delay(60); keys.reversed().forEach(robot::keyRelease); robot.delay(400) }
        assertTrue(HotKey.use(1) { presses.incrementAndGet() })
        press(KeyEvent.VK_CONTROL, KeyEvent.VK_SHIFT, KeyEvent.VK_U)
        assertEquals(1, presses.get())
        press(KeyEvent.VK_CONTROL, KeyEvent.VK_U)
        assertEquals("not without Shift", 1, presses.get())
        assertTrue(HotKey.use(2) { presses.addAndGet(10) })
        press(KeyEvent.VK_CONTROL, KeyEvent.VK_SHIFT, KeyEvent.VK_U)
        assertEquals("the old keys no longer count", 1, presses.get())
        press(KeyEvent.VK_ALT, KeyEvent.VK_SHIFT, KeyEvent.VK_U)
        assertEquals(11, presses.get())
        assertTrue(HotKey.use(0) { })
        press(KeyEvent.VK_ALT, KeyEvent.VK_SHIFT, KeyEvent.VK_U)
        assertEquals(11, presses.get())
    }

    @Test fun opensWithWindows() {
        System.setProperty("jpackage.app-path", "C:\\Some Folder\\Uphill.exe")
        assertFalse(WindowsDesktop.Startup.isOn())
        WindowsDesktop.Startup.set(true)
        try {
            assertTrue(WindowsDesktop.Startup.isOn())
            val line = ProcessBuilder("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run", "/v", "Uphill").start().inputStream.bufferedReader().readText()
            assertTrue(line, "\"C:\\Some Folder\\Uphill.exe\" --background" in line)
        } finally { WindowsDesktop.Startup.set(false) }
        assertFalse(WindowsDesktop.Startup.isOn())
        assertFalse(IS_MAC)
    }
}
