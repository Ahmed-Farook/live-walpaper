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
}
