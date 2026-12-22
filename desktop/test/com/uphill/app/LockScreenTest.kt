package com.uphill.app

import com.uphill.app.data.AppState
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs against a pretend Mac: the real one's wallpaper is never touched. */
class LockScreenTest {
    private class Displays(vararg paths: String?) : SystemWallpaper {
        val showing = paths.toMutableList()
        override fun current() = showing.toList()
        override fun set(display: Int, path: String) { showing[display] = path }
    }

    private val data = Files.createTempDirectory("uphill").toFile()
    private val task = Task(1, "Walk", Weight.MEDIUM, TaskStore.today().toString())

    @Test fun followsProgressAndPutsPicturesBack() {
        val mac = Displays("/pictures/lake.jpg", "/pictures/café.png", null)
        val lock = LockScreen(data, mac)
        lock.step(true, AppState(listOf(task)))
        val first = mac.showing[0]!!
        assertTrue(File(first).length() > 10_000)
        assertEquals(listOf(first, first, null), mac.showing)

        lock.step(true, AppState(listOf(task)))
        assertEquals("nothing changed, so nothing is redrawn", first, mac.showing[0])
        Thread.sleep(2)
        lock.step(true, AppState(listOf(task.copy(done = true))))
        assertNotEquals(first, mac.showing[0])

        // Turned off after a restart, when only the files remember.
        LockScreen(data, mac).step(false, AppState())
        assertEquals(listOf("/pictures/lake.jpg", "/pictures/café.png", null), mac.showing)
    }

    @Test fun leavesAPictureChosenLaterAlone() {
        val mac = Displays("/pictures/lake.jpg")
        LockScreen(data, mac).step(true, AppState(listOf(task)))
        mac.showing[0] = "/pictures/new.jpg"
        LockScreen(data, mac).step(false, AppState())
        assertEquals("/pictures/new.jpg", mac.showing[0])
    }
}
