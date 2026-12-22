package com.uphill.app.data

import com.uphill.app.platform.INSTALLER
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** A newer release. [summary] is the first sentence of its notes on GitHub. */
data class Update(val version: String, val summary: String, val url: String)

/**
 * Looks for a newer release on GitHub when the app opens and once a day while it stays open.
 * It only reads the public release page: nothing about the user or their tasks is sent.
 */
object Updates {
    private const val DOWNLOAD = "https://github.com/Ahmed-Farook/uphill/releases/latest/download/"

    /**
     * Written by tools/update-json.sh once a release is out. Read from the repository, not from the release:
     * the server behind release files does not complete a secure connection with Java on every computer.
     */
    private const val FILE = "https://raw.githubusercontent.com/Ahmed-Farook/uphill/main/update.json"

    /** The same facts from GitHub's API, should the file be out of reach. It only answers 60 times an hour per
     *  address, and a mobile network shares one address between many phones, so it can't be the first choice. */
    private const val API = "https://api.github.com/repos/Ahmed-Farook/uphill/releases/latest"
    private const val MINUTE = 60_000L
    private const val DAY = 24 * 60 * MINUTE

    private val _available = MutableStateFlow<Update?>(null)
    val available: StateFlow<Update?> = _available.asStateFlow()

    private var checkedAt = 0L

    /** Runs for as long as the app is on screen. [current] is the running version. */
    suspend fun watch(current: String) {
        if (numbers(current) == null) return // a development build
        var failures = 0
        while (true) {
            val wait = checkedAt + DAY - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            val notes = withContext(Dispatchers.IO) { 
                runCatching { fetch(FILE) }
                    .recoverCatching { fetchFromAnyAddress(URL(FILE)) }
                    .recoverCatching { fetch(API) }
                    .getOrNull()
            }
            if (notes == null) {
                delay(retryDelay(failures++))
                continue
            }
            failures = 0
            checkedAt = System.currentTimeMillis()
            _available.value = parse(notes, current)
        }
    }

    /** Soon at first, as the network may only be waking up, then ever less often: 1, 2, 4… up to 30 minutes. */
    internal fun retryDelay(failures: Int): Long = (MINUTE shl failures.coerceIn(0, 5)).coerceAtMost(30 * MINUTE)

    /**
     * GitHub's file server has several addresses and some networks can't reach all of them, but Java only ever
     * tries the first. This asks each in turn. The certificate is still checked against the server's name.
     */
    private fun fetchFromAnyAddress(url: URL): String {
        var failure: Throwable? = null
        for (address in InetAddress.getAllByName(url.host)) {
            runCatching { fetchFrom(address, url) }.onSuccess { return it }.onFailure { failure = it }
        }
        throw failure ?: java.io.IOException("No address for ${url.host}")
    }

    private fun fetchFrom(address: InetAddress, url: URL): String = Socket().use { plain ->
        plain.connect(InetSocketAddress(address, 443), 4_000)
        plain.soTimeout = 6_000
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        (factory.createSocket(plain, url.host, 443, true) as SSLSocket).use { socket ->
            socket.sslParameters = socket.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            // HTTP/1.0, so that the answer arrives in one piece and ends when the connection does.
            socket.outputStream.write("GET ${url.path} HTTP/1.0\r\nHost: ${url.host}\r\nUser-Agent: Uphill\r\n\r\n".toByteArray())
            socket.outputStream.flush()
            body(socket.inputStream.bufferedReader().readText())
        }
    }

    /** What follows the headers of a successful HTTP [response]. */
    internal fun body(response: String): String {
        if (response.substringBefore("\r\n").split(" ").getOrNull(1) != "200") throw java.io.IOException("Not found")
        return response.substringAfter("\r\n\r\n")
    }

    private fun fetch(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 6_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("User-Agent", "Uphill")
        try {
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /** The release described by [json], if it is newer than [current] and has a file for this system. */
    internal fun parse(json: String, current: String): Update? = runCatching {
        val release = JSONObject(json)
        val version = release.getString("tag_name").removePrefix("v")
        if (!isNewer(version, current)) return null
        val assets = release.getJSONArray("assets")
        if ((0 until assets.length()).none { assets.getJSONObject(it).getString("name") == INSTALLER }) return null
        Update(version, summary(release.optString("body")), DOWNLOAD + INSTALLER)
    }.getOrNull()

    internal fun isNewer(version: String, than: String): Boolean {
        val a = numbers(version) ?: return false
        val b = numbers(than) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (difference != 0) return difference > 0
        }
        return false
    }

    private fun numbers(version: String): List<Int>? =
        version.split(".").map { it.toIntOrNull() ?: return null }

    /** The first line of plain text in the notes, without its Markdown. */
    internal fun summary(notes: String): String {
        val line = notes.lineSequence().map { it.trim() }
            .firstOrNull { it.isNotEmpty() && it.first() !in "#|-*!<" || it.startsWith("**") }
            ?: return "Improvements and fixes."
        val plain = line.replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1").replace(Regex("[*`_]"), "")
        return if (plain.length <= 120) plain else plain.take(117).trimEnd() + "…"
    }
}
