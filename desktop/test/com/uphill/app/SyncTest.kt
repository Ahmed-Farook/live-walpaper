package com.uphill.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.uphill.app.data.AppState
import com.uphill.app.data.Drive
import com.uphill.app.data.FocusSession
import com.uphill.app.data.GoogleAccess
import com.uphill.app.data.LightMode
import com.uphill.app.data.SignInNeeded
import com.uphill.app.data.Step
import com.uphill.app.data.SyncDoc
import com.uphill.app.data.SyncProblem
import com.uphill.app.data.SyncState
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.ThemeMode
import com.uphill.app.data.Weight
import com.uphill.app.data.join
import com.uphill.app.data.merge
import com.uphill.app.platform.GoogleAccount
import com.uphill.app.ui.P
import com.uphill.app.ui.SyncGroup
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val BIG = 1_790_000_000_000_000L

class SyncTest {
    @get:Rule val rule = createComposeRule()

    private fun task(id: Long, title: String = "$id", done: Boolean = false, date: String = "2026-01-02") = Task(id, title, Weight.MEDIUM, date, done)
    private fun AppState.change(f: (AppState) -> AppState) = TaskStore.stamp(this, f(this))
    private fun AppState.doc() = SyncDoc.decode(SyncDoc.of(this).encode())!!
    private fun AppState.tick(id: Long) = change { s -> s.copy(tasks = s.tasks.map { if (it.id == id) it.copy(done = !it.done) else it }) }
    private fun AppState.drop(id: Long) = change { s -> s.copy(tasks = s.tasks.filterNot { it.id == id }) }

    /** Three devices change things at random and hear from each other late, twice or not at all, yet end up the same. */
    @Test fun devicesAlwaysAgree() = repeat(300) { seed ->
        val random = Random(seed)
        val devices = Array(3) { AppState() }
        val old = mutableListOf<SyncDoc>()
        var id = BIG
        repeat(40) {
            val i = random.nextInt(3)
            val some = devices[i].tasks.randomOrNull(random)
            devices[i] = when (random.nextInt(10)) {
                0, 1 -> devices[i].change { it.copy(tasks = it.tasks + task(++id)) }
                2 -> if (some == null) devices[i] else devices[i].tick(some.id)
                3 -> if (some == null) devices[i] else devices[i].drop(some.id)
                4 -> devices[i].change { s -> s.copy(tasks = s.tasks.map { if (it.id == some?.id) it.copy(weight = Weight.entries.random(random), date = "2026-01-0${random.nextInt(3, 9)}") else it }) }
                5 -> devices[i].change { it.copy(settings = it.settings.copy(light = LightMode.entries.random(random), dailyCap = random.nextInt(1, 20))) }
                6 -> devices[i].merge(devices[random.nextInt(3)].doc()).also { old += it.doc() }
                7 -> devices[i].change { s -> s.copy(tasks = s.tasks.map { if (it.id == some?.id) it.copy(note = "\u201C${random.nextInt(9)}\"\n") else it }) }
                8 -> devices[i].change { s -> s.copy(tasks = s.tasks.map { if (it.id == some?.id) it.copy(steps = List(random.nextInt(4)) { n -> Step("$n", random.nextBoolean()) }) else it }) }
                else -> old.randomOrNull(random)?.let { devices[i].merge(it) } ?: devices[i]
            }
        }
        val last = devices.map { it.doc() }
        val ends = devices.map { d -> last.shuffled(random).fold(d) { s, doc -> s.merge(doc) } }
        assertEquals("seed $seed", 1, ends.map { SyncDoc.of(it).encode() }.toSet().size)
        assertEquals("hearing it again changes nothing", ends[0], ends[0].merge(last[1]))
    }

    @Test fun bothChangesToOneTaskAreKept() {
        val start = AppState(listOf(task(BIG), task(BIG + 1)))
        val phone = start.tick(BIG)
        val mac = start.change { s -> s.copy(tasks = s.tasks.map { it.copy(weight = Weight.HEAVY) }) }
        val both = phone.merge(mac.doc()).tasks.first()
        assertTrue(both.done && both.weight == Weight.HEAVY)
        assertEquals("unticking later wins", false, mac.merge(phone.doc()).tick(BIG).merge(phone.doc()).tasks.first().done)
        val less = start.drop(BIG)
        assertEquals("deleted stays deleted", listOf(BIG + 1), less.merge(phone.doc()).tasks.map { it.id })
        assertEquals(listOf(BIG + 1), phone.merge(less.doc()).tasks.map { it.id })
        assertNull("no more focus on it", start.copy(focus = FocusSession(BIG, 0, 1)).merge(phone.doc()).focus)
    }

    /** Up to 1.8 both devices numbered their tasks 1, 2, 3. */
    @Test fun olderDevicesMeet() {
        val phone = AppState(listOf(task(1, "Gym"), task(2, "Milk", done = true)), focus = FocusSession(1, 0, 1)).join(emptyList(), 1_790_000_000_000)
        assertEquals(listOf("Gym", "Milk"), phone.tasks.sortedBy { it.id }.map { it.title })
        assertEquals(phone.tasks[0].id, phone.focus!!.taskId)
        val mac = AppState(listOf(task(1, "Report"), task(2, "milk"), task(3, "gym", done = true))).join(listOf(phone.doc()), 1_790_000_100_000)
        val both = mac.merge(phone.doc())
        assertEquals(setOf("Gym" to true, "Milk" to true, "Report" to false), both.tasks.map { it.title to it.done }.toSet())
        assertEquals(SyncDoc.of(both), SyncDoc.of(phone.merge(both.doc())))
        assertEquals("only once", both, both.join(listOf(phone.doc()), 1_790_000_200_000))
    }

    @Test fun summitsComeAlong() {
        val a = AppState(listOf(task(BIG, done = true)), summits = setOf("2026-01-02", "2026-01-01"))
        assertEquals(setOf("2026-01-02", "2026-01-01"), AppState().merge(a.doc()).summits)
        assertEquals("the other device still had one to do", setOf("2026-01-01"), AppState(listOf(task(BIG + 1))).merge(a.doc()).summits)
    }

    @Test fun damagedFilesAreSkipped() {
        val good = AppState(listOf(task(BIG, "\"Quotes\" \\ ünï 🏔\n"))).run { SyncDoc.of(this).encode() }
        assertEquals("\"Quotes\" \\ ünï 🏔\n", SyncDoc.decode(good)!!.tasks.single().title)
        listOf("", "{}", good.dropLast(9), good.replace("\"v\":1", "\"v\":2"), good.replace("2026-01-02", "soon")).forEach { assertNull(it, SyncDoc.decode(it)) }
    }

    @Test fun driveKeepsFiles() = FakeGoogle().use { google ->
        runBlocking {
            var token = "old"
            val drive = Drive(google.url) { rejected -> if (rejected != null) token = "good"; token }
            assertEquals("me@example.com", drive.account())
            val text = "{\"title\":\"ünï 🏔\"}"
            val id = drive.create("device-a.json", text)
            val item = drive.list().single()
            assertEquals(id, item.id)
            assertEquals(item.md5, drive.md5(id))
            assertEquals("device-a.json" to text, item.name to drive.read(item.id))
            assertEquals(MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }, item.md5)
            drive.replace(item.id, "{}")
            assertEquals("{}", drive.read(drive.list().single().id))
            assertThrows(SignInNeeded::class.java) { runBlocking { Drive(google.url) { "bad" }.list() } }
            Unit
        }
    }

    @Test fun signsInThroughTheBrowser() = FakeGoogle().use { google ->
        val file = File(Files.createTempDirectory("uphill").toFile(), "google.json")
        var access = GoogleAccess.TASKS
        fun account() = GoogleAccount(file, access, "id", "secret", google.url + "/auth", google.url + "/token")
        var page = ""
        val visit = { url: String -> thread { page = URI(url).toURL().readText() }; Unit }
        assertThrows(SignInNeeded::class.java) { account().token(null) }

        google.allow = false
        assertFalse(account().signIn(visit) { true })
        google.allow = true
        assertTrue(account().signIn(visit) { true })
        Thread.sleep(200)
        assertTrue(page, "Uphill is connected" in page)
        assertEquals("good", account().token(null)) // still signed in after a restart
        if (File.separatorChar == '/') assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))

        access = GoogleAccess.CALENDAR
        google.scopes = "https://www.googleapis.com/auth/calendar.events.owned.readonly https://www.googleapis.com/auth/userinfo.email"
        google.granted = "https://www.googleapis.com/auth/userinfo.email"
        assertFalse("left out the calendar", account().signIn(visit) { true })
        google.granted = google.scopes
        assertTrue(account().signIn(visit) { true })

        google.allow = false // taken back in the Google account
        assertThrows(SignInNeeded::class.java) { account().token(null) }
        assertFalse("cancelled", account().signIn({ }) { false })
    }

    /** Any page or program can reach the port while Uphill waits for Google. */
    @Test fun nonsenseDoesNotEndSigningIn() = FakeGoogle().use { google ->
        val file = File(Files.createTempDirectory("uphill").toFile(), "google.json")
        val account = GoogleAccount(file, GoogleAccess.TASKS, "id", "secret", google.url + "/auth", google.url + "/token")
        var answer = ""
        val visit = { url: String ->
            thread {
                val home = URI(URLDecoder.decode(url.substringAfter("redirect_uri=").substringBefore("&"), "UTF-8"))
                Socket(home.host, home.port).use {
                    it.getOutputStream().write("GET /?code=%zz&state=% HTTP/1.1\r\n\r\n".toByteArray())
                    answer = it.getInputStream().bufferedReader().readLine()
                }
                URI(url).toURL().readText() // then the user says yes
            }
            Unit
        }
        val until = System.currentTimeMillis() + 10_000
        assertTrue(account.signIn(visit) { System.currentTimeMillis() < until })
        assertEquals("HTTP/1.1 404 Not Found", answer)
        assertEquals("good", account.token(null))
    }

    @Test fun settingsTellWhatIsGoingOn() {
        rule.setContent {
            UphillTheme(ThemeMode.LIGHT, desktop = true) {
                Column(Modifier.background(P.bg)) {
                    listOf(
                        SyncState(), SyncState(signingIn = true), SyncState(on = true),
                        SyncState(on = true, account = "me@example.com", syncedAt = System.currentTimeMillis()),
                        SyncState(on = true, account = "me@example.com", problem = SyncProblem.OFFLINE),
                        SyncState(on = true, account = "a.rather.long.address.indeed@example.com", problem = SyncProblem.SIGN_IN),
                    ).forEach { SyncGroup(it, {}, {}, {}) }
                }
            }
        }
        rule.onNodeWithText("Synced just now").assertExists()
        ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", File("build/sync.png"))
    }
}

/** As much of Google as Uphill uses. */
private class FakeGoogle : AutoCloseable {
    var allow = true
    var scopes = "https://www.googleapis.com/auth/drive.appdata"
    var granted: String? = null
    private val files = LinkedHashMap<String, Pair<String, ByteArray>>()
    private var challenge = ""
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { runCatching { answer(it) }.onFailure { e -> e.printStackTrace() } }
        start()
    }
    val url = "http://127.0.0.1:${server.address.port}"

    private fun answer(x: HttpExchange) {
        val q = fields(x.requestURI.rawQuery.orEmpty())
        val body = x.requestBody.readBytes()
        val path = x.requestURI.path
        when {
            path == "/auth" -> {
                assertEquals(scopes, q["scope"])
                challenge = q["code_challenge"]!!
                x.responseHeaders.add("Location", q["redirect_uri"] + "/?state=${q["state"]}&" + if (allow) "code=c%2F1" + granted?.let { "&scope=" + java.net.URLEncoder.encode(it, "UTF-8") }.orEmpty() else "error=access_denied")
                return x.send(302, "")
            }
            path == "/token" -> {
                val f = fields(body.decodeToString())
                val right = f["client_secret"] == "secret" && if (f["grant_type"] == "refresh_token") f["refresh_token"] == "r" else {
                    f["code"] == "c/1" && challenge == Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(f["code_verifier"]!!.toByteArray()))
                }
                return if (right && allow) x.send(200, """{"access_token":"good","expires_in":3599,"refresh_token":"r"}""") else x.send(400, """{"error":"invalid_grant"}""")
            }
            x.requestHeaders.getFirst("Authorization") != "Bearer good" -> return x.send(401, "{}")
            path == "/drive/v3/about" -> x.send(200, """{"user":{"emailAddress":"me@example.com"}}""")
            path == "/drive/v3/files" -> x.send(200, """{"files":[${files.entries.joinToString(",") { (id, f) -> """{"id":"$id","name":"${f.first}","md5Checksum":"${MessageDigest.getInstance("MD5").digest(f.second).joinToString("") { "%02x".format(it) }}"}""" }}]}""")
            x.requestMethod == "GET" && q["alt"] != "media" -> x.send(200, """{"md5Checksum":"${MessageDigest.getInstance("MD5").digest(files[path.substringAfterLast("/")]!!.second).joinToString("") { "%02x".format(it) }}"}""")
            x.requestMethod == "GET" -> x.send(200, files[path.substringAfterLast("/")]!!.second.decodeToString())
            x.requestHeaders.getFirst("X-HTTP-Method-Override") == "PATCH" -> {
                val id = path.substringAfterLast("/")
                files[id] = files[id]!!.first to body
                x.send(200, "{}")
            }
            else -> {
                val edge = x.requestHeaders.getFirst("Content-Type").substringAfter("boundary=")
                val parts = body.decodeToString().split("--$edge").map { it.substringAfter("\r\n\r\n").removeSuffix("\r\n") }
                assertTrue("appDataFolder" in parts[1])
                files["f${files.size}"] = parts[1].substringAfter("\"name\":\"").substringBefore("\"") to parts[2].toByteArray()
                x.send(200, """{"id":"f${files.size - 1}"}""")
            }
        }
    }

    private fun fields(s: String) = s.split("&").filter { "=" in it }.associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
    private fun HttpExchange.send(code: Int, text: String) {
        val bytes = text.toByteArray()
        sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) responseBody.write(bytes)
        close()
    }
    override fun close() = server.stop(0)
}
