package com.uphill.app

import com.uphill.app.platform.IS_MAC
import com.uphill.app.platform.macCommand
import com.uphill.app.platform.windowsCommand
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The scripts that swap the app once it has quit, on folders and programs that only pretend to be it. */
class UpdateScriptTest {
    private val folder = Files.createTempDirectory("it's an update").toFile()

    @Test fun macSwapsTheAppOrPutsItBack() {
        assumeTrue(IS_MAC)
        val app = File(folder, "My App.app").apply { mkdirs() }
        val fresh = File(folder, "work/Uphill.app").apply { mkdirs() }
        File(app, "Contents/old").apply { parentFile.mkdirs() }.writeText("")
        File(fresh, "Contents/new").apply { parentFile.mkdirs() }.writeText("")
        val running = ProcessBuilder("sleep", "1").start()
        fun swap() {
            // "open" would fail on a pretend app, noisily; what matters is where the folders end up.
            ProcessBuilder(macCommand(running.pid(), app, fresh, fresh.parentFile)).redirectErrorStream(true).start()
                .apply { inputStream.readAllBytes() }.waitFor()
        }
        swap()
        assertFalse("waited for the app to quit", running.isAlive)
        assertEquals(listOf("new"), File(app, "Contents").list()!!.toList())
        assertEquals(emptyList<String>(), fresh.parentFile.list()!!.toList())

        swap() // with nothing to put in its place
        assertEquals(listOf("new"), File(app, "Contents").list()!!.toList())
        assertEquals(listOf("failed"), fresh.parentFile.list()!!.toList())
    }

    @Test fun macEndsTheWidgetOfTheVersionBefore() {
        assumeTrue(IS_MAC)
        val app = File(folder, "My App.app")
        val program = File(app, "Contents/PlugIns/UphillWidget.appex/Contents/MacOS/UphillWidget").apply { parentFile.mkdirs() }
        val other = File(folder, "UphillWidget")
        for (file in listOf(program, other)) {
            File("/bin/sleep").copyTo(file).setExecutable(true)
            // macOS won't run a copy of its own programs until it is signed as something else.
            ProcessBuilder("codesign", "-f", "-s", "-", file.path).start().waitFor()
        }
        val widget = MacWidget(folder)
        Thread.sleep(1_100)
        val running = ProcessBuilder(program.path, "60").start()
        val notOurs = ProcessBuilder(other.path, "60").start()
        try {
            Thread.sleep(1_100)
            widget.endOld(app)
            assertFalse("the current one stays", running.waitFor(1, TimeUnit.SECONDS))
            // What the update script does.
            ProcessBuilder("touch", app.path).start().waitFor()
            widget.endOld(app)
            assertTrue("the old one ends", running.waitFor(5, TimeUnit.SECONDS))
            assertTrue("another copy's stays", notOurs.isAlive)
        } finally {
            running.destroyForcibly()
            notOurs.destroyForcibly()
        }
    }

    @Test fun windowsRunsTheInstallerThenTheApp() {
        assumeTrue(!IS_MAC)
        val installer = File(folder, "Uphill-Windows.cmd").apply { writeText("@echo %1> \"%~dp0installed\"\r\n@exit /b 0\r\n") }
        val app = File(folder, "Uphill.cmd").apply { writeText("@echo started> \"%~dp0started\"\r\n") }
        val failed = File(folder, "failed")
        ProcessBuilder(windowsCommand(999_999, installer, app, failed)).inheritIO().start().waitFor()
        val started = File(folder, "started")
        for (i in 0 until 50) if (started.exists()) break else Thread.sleep(100)
        assertEquals("/passive", File(folder, "installed").readText().trim())
        assertTrue(started.exists())
        assertFalse(failed.exists())

        installer.writeText("@exit /b 3\r\n")
        ProcessBuilder(windowsCommand(999_999, installer, app, failed)).inheritIO().start().waitFor()
        assertTrue(failed.exists())
    }
}
