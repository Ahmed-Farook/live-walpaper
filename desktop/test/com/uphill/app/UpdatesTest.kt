package com.uphill.app

import com.uphill.app.data.Net
import com.uphill.app.data.Updates
import com.uphill.app.platform.INSTALLER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    private fun release(tag: String, file: String = INSTALLER) =
        """{"tag_name":"$tag","body":"Now with **hats**.\n\n### More","assets":[{"name":"$file","digest":"sha256:abc"}]}"""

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
        assertTrue(update.url.endsWith("/download/v1.6.0/$INSTALLER"))
        assertEquals("abc", update.sha256)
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

    @Test fun readsHttpHeadersAndStopsAtTheBody() {
        val answer = "HTTP/1.1 302 Found\r\nLocation: https://a.b/c?d=e:f\r\nContent-Length: 4\r\n\r\nbody".byteInputStream()
        val (code, headers) = Net.head(answer)
        assertEquals(302, code)
        assertEquals("https://a.b/c?d=e:f", headers["location"])
        assertEquals("body", answer.bufferedReader().readText())
        assertTrue(runCatching { Net.head("".byteInputStream()) }.isFailure)
        assertTrue(runCatching { Net.head("nonsense\r\n\r\n".byteInputStream()) }.isFailure)
    }

    /** A server that drops the connection half way, then honours the request for the rest. */
    @Test fun downloadCarriesOnAfterADroppedConnection() {
        val content = ByteArray(300_000) { (it * 7).toByte() }
        val asked = mutableListOf<String?>()
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/moved") { it.responseHeaders.add("Location", "/file"); it.sendResponseHeaders(302, -1); it.close() }
        server.createContext("/file") {
            val range = it.requestHeaders.getFirst("Range").also(asked::add)
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            it.sendResponseHeaders(if (range == null) 200 else 206, (content.size - from).toLong())
            val end = if (range == null) 100_000 else content.size
            runCatching { it.responseBody.write(content, from, end - from); it.responseBody.flush() }
            it.close()
        }
        server.start()
        try {
            val file = java.io.File.createTempFile("download", null)
            val seen = mutableListOf<Float>()
            Net.file("http://127.0.0.1:${server.address.port}/moved", file) { seen += it }
            assertTrue(content.contentEquals(file.readBytes()))
            assertTrue("$asked", asked.first() == null && asked.size == 2)
            assertEquals(1f, seen.last())
            assertEquals(seen.sorted(), seen)
            assertEquals(java.security.MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }, Updates.sha256(file))
        } finally {
            server.stop(0)
        }
    }

    /** What tools/update-json.sh writes must be what the app reads. */
    @Test fun readsTheReleaseFile() {
        val notes = java.io.File.createTempFile("notes", ".md").apply { writeText("Now with **hats**.\n\n### More\n") }
        val script = java.io.File("../tools/update-json.sh")
        org.junit.Assume.assumeFalse("needs a Unix shell", System.getProperty("os.name").startsWith("Windows"))
        val files = java.nio.file.Files.createTempDirectory("files").toFile()
        listOf("Uphill-Android.apk", "Uphill-Windows.exe", "Uphill-Mac-Apple-Silicon.dmg", "Uphill-Mac-Intel.dmg").forEach { java.io.File(files, it).writeText(it) }
        val json = ProcessBuilder(script.path, "v9.0.0", notes.path, files.path).start().inputStream.bufferedReader().readText()
        val update = Updates.parse(json, "1.5.0")!!
        assertEquals(Updates.sha256(java.io.File(files, INSTALLER)), update.sha256)
        assertEquals("9.0.0", update.version)
        assertEquals("Now with hats.", update.summary)
    }
}
