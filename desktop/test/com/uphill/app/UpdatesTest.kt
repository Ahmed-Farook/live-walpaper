package com.uphill.app

import com.uphill.app.data.Updates
import com.uphill.app.platform.INSTALLER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    private fun release(tag: String, file: String = INSTALLER) =
        """{"tag_name":"$tag","body":"Now with **hats**.\n\n### More","assets":[{"name":"$file"}]}"""

    @Test fun comparesVersionsAsNumbers() {
        assertTrue(Updates.isNewer("1.10.0", "1.9.3"))
        assertTrue(Updates.isNewer("2.0", "1.9.9"))
        assertFalse(Updates.isNewer("1.5.0", "1.5"))
        assertFalse(Updates.isNewer("1.4.0", "1.5.0"))
        assertFalse(Updates.isNewer("1.6.0-beta", "1.5.0"))
    }

    @Test fun offersOnlyANewerReleaseWithAFileForThisSystem() {
        val update = Updates.parse(release("v1.6.0"), "1.5.0")!!
        assertEquals("1.6.0", update.version)
        assertEquals("Now with hats.", update.summary)
        assertTrue(update.url.endsWith("/latest/download/$INSTALLER"))
        assertNull(Updates.parse(release("v1.5.0"), "1.5.0"))
        assertNull(Updates.parse(release("v1.6.0", file = "notes.txt"), "1.5.0"))
        assertNull(Updates.parse("<html>Sign in to this Wi-Fi</html>", "1.5.0"))
    }

    @Test fun summaryIsOnePlainLine() {
        assertEquals("Read more here.", Updates.summary("# Title\n\n| a | b |\n- item\nRead [more](https://x.y) `here`."))
        assertEquals("Bold start.", Updates.summary("**Bold** start."))
        assertEquals("Improvements and fixes.", Updates.summary("### Only headings"))
        assertEquals(118, Updates.summary("a".repeat(300)).length)
    }

    @Test fun retriesSoonThenLessOften() {
        assertEquals(listOf(1L, 2L, 4L, 8L, 16L, 30L, 30L), (0..6).map { Updates.retryDelay(it) / 60_000 })
        assertEquals(30L, Updates.retryDelay(1000) / 60_000)
    }

    @Test fun readsOnlyASuccessfulAnswer() {
        assertEquals("{}\r\n\r\nx", Updates.body("HTTP/1.1 200 OK\r\nA: b\r\n\r\n{}\r\n\r\nx"))
        assertTrue(runCatching { Updates.body("HTTP/1.1 404 Not Found\r\n\r\n404") }.isFailure)
        assertTrue(runCatching { Updates.body("") }.isFailure)
    }

    /** What tools/update-json.sh writes must be what the app reads. */
    @Test fun readsTheReleaseFile() {
        val notes = java.io.File.createTempFile("notes", ".md").apply { writeText("Now with **hats**.\n\n### More\n") }
        val script = java.io.File("../tools/update-json.sh")
        org.junit.Assume.assumeFalse("needs a Unix shell", System.getProperty("os.name").startsWith("Windows"))
        val json = ProcessBuilder(script.path, "v9.0.0", notes.path).start().inputStream.bufferedReader().readText()
        val update = Updates.parse(json, "1.5.0")!!
        assertEquals("9.0.0", update.version)
        assertEquals("Now with hats.", update.summary)
    }
}
