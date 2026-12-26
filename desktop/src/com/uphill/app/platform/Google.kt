package com.uphill.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.uphill.app.data.GoogleAccess
import com.uphill.app.data.GoogleLink
import com.uphill.app.data.Net
import com.uphill.app.data.SignInNeeded
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.concurrent.thread
import org.json.JSONObject

/** For tests only: a stand-in for Google at this address. */
val GOOGLE_TEST: String? = System.getProperty("uphill.google.test")

// Google tells apps apart by these. In an app people install they can't be secret, and Google doesn't treat them so.
private val CLIENT_ID = System.getProperty("uphill.google.id").orEmpty()
private val CLIENT_SECRET = System.getProperty("uphill.google.secret").orEmpty()

/** False in a build made without Google's client id, which can't sync. */
val SYNC_AVAILABLE = CLIENT_ID.isNotEmpty() || GOOGLE_TEST != null

private const val PATIENCE = 5 * 60_000L

private var accounts = emptyMap<GoogleAccess, GoogleAccount>()

/** [folder] holds what keeps the user signed in. */
fun prepareGoogle(folder: File) {
    accounts = mapOf(
        GoogleAccess.TASKS to GoogleAccount(File(folder, "google.json"), GoogleAccess.TASKS),
        GoogleAccess.CALENDAR to GoogleAccount(File(folder, "google-calendar.json"), GoogleAccess.CALENDAR),
    )
}

internal suspend fun googleToken(access: GoogleAccess, @Suppress("UNUSED_PARAMETER") email: String, rejected: String?): String =
    (accounts[access] ?: throw SignInNeeded()).token(rejected)

internal fun forgetGoogle(access: GoogleAccess) { accounts[access]?.forget() }

@Composable
fun rememberGoogleSignIn(link: GoogleLink): () -> Unit = remember(link) {
    {
        val google = accounts[link.access]
        if (google != null) {
            link.signingIn(true)
            thread(isDaemon = true) {
                // Gives up when the user cancels in Settings.
                val done = runCatching { google.signIn(::browse) { link.state.value.signingIn } }.getOrDefault(false)
                if (done) link.turnOn() else link.signingIn(false)
            }
        }
    }
}

private fun browse(url: String) {
    if (GOOGLE_TEST != null) thread(isDaemon = true) { runCatching { URI(url).toURL().readText() } } else Desktop.getDesktop().browse(URI(url))
}

/**
 * Signing in the way Google asks of desktop apps: in the user's own browser, which then hands the result
 * to a port on this computer. Uphill never sees the password.
 */
internal class GoogleAccount(
    private val file: File,
    private val wanted: GoogleAccess = GoogleAccess.TASKS,
    private val id: String = CLIENT_ID,
    private val secret: String = CLIENT_SECRET,
    private val authPage: String = GOOGLE_TEST?.let { "$it/auth" } ?: "https://accounts.google.com/o/oauth2/v2/auth",
    private val tokenPage: String = GOOGLE_TEST?.let { "$it/token" } ?: "https://oauth2.googleapis.com/token",
) {
    private var access = ""
    private var expiresAt = 0L

    /** True once signed in, false if the user said no or [wanted] turned false. */
    fun signIn(browse: (String) -> Unit, wanted: () -> Boolean): Boolean {
        val verifier = random()
        val state = random()
        val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            val home = "http://127.0.0.1:${server.localPort}"
            browse(
                authPage + "?" + form(
                    "client_id" to id, "redirect_uri" to home, "response_type" to "code", "scope" to this.wanted.scopes.joinToString(" "), "state" to state,
                    "code_challenge" to challenge, "code_challenge_method" to "S256",
                    // Together these give a token that lasts, and let the user pick which account.
                    "access_type" to "offline", "prompt" to "consent select_account",
                ),
            )
            val code = answer(server, state, wanted) ?: return false
            val json = ask("grant_type" to "authorization_code", "code" to code, "code_verifier" to verifier, "redirect_uri" to home)
            val refresh = json.optString("refresh_token").ifEmpty { throw IOException("Nothing to stay signed in with") }
            write(refresh)
            keep(json)
            return true
        }
    }

    private fun answer(server: ServerSocket, state: String, wanted: () -> Boolean): String? {
        val until = System.currentTimeMillis() + PATIENCE
        server.soTimeout = 300
        while (wanted() && System.currentTimeMillis() < until) {
            val socket = try { server.accept() } catch (e: SocketTimeoutException) { continue }
            socket.use {
                it.soTimeout = 3_000
                val line = runCatching { it.getInputStream().bufferedReader().readLine() }.getOrNull().orEmpty()
                val query = line.split(" ").getOrNull(1).orEmpty().substringAfter("?", "").split("&").filter { p -> "=" in p }
                    .associate { p -> p.substringBefore("=") to runCatching { URLDecoder.decode(p.substringAfter("="), "UTF-8") }.getOrNull() } // null if it isn't proper encoding
                // Browsers also ask for an icon, and any other page could knock here; only Google knows the state.
                val ours = query["state"] == state
                val code = query["code"].takeIf { ours && (query["scope"]?.split(" ")?.contains(this.wanted.scope) ?: true) } // Google lets people leave one out and go on
                val words = if (code != null) "Uphill is connected. You can close this page." else "Uphill isn't connected. You can close this page and try again."
                val page = "<!doctype html><meta charset=utf-8><title>Uphill</title><body style=\"font:20px system-ui;display:grid;place-items:center;height:90vh\">$words"
                runCatching {
                    it.getOutputStream().write(
                        if (ours) "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: ${page.toByteArray().size}\r\nConnection: close\r\n\r\n$page".toByteArray()
                        else "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
                    )
                }
                if (ours) return code
            }
        }
        return null
    }

    @Synchronized
    fun token(rejected: String?): String {
        if (access.isNotEmpty() && access != rejected && System.currentTimeMillis() < expiresAt) return access
        val refresh = runCatching { JSONObject(file.readText()).getString("refresh") }.getOrNull() ?: throw SignInNeeded()
        keep(ask("grant_type" to "refresh_token", "refresh_token" to refresh))
        return access
    }

    @Synchronized
    fun forget() {
        file.delete()
        access = ""
    }

    @Synchronized
    private fun keep(json: JSONObject) {
        access = json.getString("access_token")
        expiresAt = System.currentTimeMillis() + (json.optLong("expires_in", 3600) - 60) * 1000
    }

    private fun ask(vararg fields: Pair<String, String>): JSONObject {
        val body = form("client_id" to id, "client_secret" to secret, *fields)
        val (code, answer) = Net.send("POST", tokenPage, null, "application/x-www-form-urlencoded", body.toByteArray())
        if (code in 200..299) return JSONObject(answer)
        if ("invalid_grant" in answer) throw SignInNeeded()
        throw IOException("HTTP $code")
    }

    /** Only this user of the computer may read it. */
    private fun write(refresh: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.delete()
        tmp.createNewFile()
        tmp.setReadable(false, false); tmp.setReadable(true, true)
        tmp.setWritable(false, false); tmp.setWritable(true, true)
        tmp.writeText(JSONObject().put("refresh", refresh).toString())
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun random() = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
    private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    private fun form(vararg fields: Pair<String, String>) =
        fields.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }
}
