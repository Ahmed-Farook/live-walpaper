package com.uphill.app.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Reads from GitHub, on networks that can't reach all of its servers too. Each of its names has several
 * addresses, but Java only ever tries the first; when that fails, this asks the others in turn.
 */
internal object Net {
    private const val ATTEMPTS = 4

    private class Response(val code: Int, val headers: Map<String, String>, val body: InputStream, private val end: () -> Unit) {
        fun close() { runCatching(end) }
    }

    fun text(url: String): String = retrying { attempt -> get(url, 0, attempt) { it.body.bufferedReader().readText() } }

    /** Downloads [url] into [to], carrying on where it stopped if the connection drops. */
    fun file(url: String, to: File, onProgress: (Float) -> Unit) {
        to.delete()
        retrying { attempt ->
            val have = to.length()
            get(url, have, attempt) { response ->
                val resumed = response.code == 206
                val left = response.headers["content-length"]?.toLongOrNull() ?: throw IOException("Unknown size")
                val total = left + if (resumed) have else 0
                var done = if (resumed) have else 0L
                FileOutputStream(to, resumed).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = response.body.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        onProgress(done.toFloat() / total)
                    }
                    out.fd.sync()
                }
                if (done != total) throw IOException("Stopped at $done of $total")
            }
        }
    }

    /** Talks to Google: the status and text of its answer, whatever it says. [key] proves who is asking. */
    fun send(method: String, url: String, key: String?, type: String?, body: ByteArray?): Pair<Int, String> {
        // Asking twice does no harm, nor does replacing a file twice; making one twice might.
        repeat(if (method == "POST") 0 else 1) {
            try { return sendOnce(method, url, key, type, body) } catch (e: IOException) { }
        }
        return sendOnce(method, url, key, type, body)
    }

    private fun sendOnce(method: String, url: String, key: String?, type: String?, body: ByteArray?): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            // Java on computers doesn't know PATCH, so Google takes it this way too.
            connection.requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") connection.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            connection.setRequestProperty("User-Agent", "Uphill")
            if (key != null) connection.setRequestProperty("Authorization", "Bearer $key")
            if (body != null) {
                connection.setRequestProperty("Content-Type", type)
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val answer = (if (code < 400) connection.inputStream else connection.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            return code to answer // left open, so that the next one needn't start a new connection
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
    }

    private fun <T> retrying(block: (Int) -> T): T {
        var failure: IOException? = null
        repeat(ATTEMPTS) { attempt ->
            try { return block(attempt) } catch (e: IOException) { failure = e }
        }
        throw failure!!
    }

    private fun <T> get(url: String, from: Long, attempt: Int, read: (Response) -> T): T {
        var at = URL(url)
        repeat(6) {
            val response = open(at, from, attempt)
            try {
                when (response.code) {
                    200, 206 -> return read(response)
                    301, 302, 303, 307, 308 -> {
                        val next = URL(at, response.headers["location"] ?: throw IOException("Redirected nowhere"))
                        if (at.protocol == "https" && next.protocol != "https") throw IOException("Redirected to an open connection")
                        at = next
                    }
                    else -> throw IOException("HTTP ${response.code}")
                }
            } finally {
                response.close()
            }
        }
        throw IOException("Redirected too often")
    }

    private fun open(url: URL, from: Long, attempt: Int): Response {
        // The usual way first: it knows about proxies.
        if (attempt == 0 || url.protocol != "https") {
            try { return usual(url, from) } catch (e: IOException) { if (url.protocol != "https") throw e }
        }
        var failure: IOException? = null
        for (address in InetAddress.getAllByName(url.host).toList().shuffled()) {
            try { return direct(address, url, from) } catch (e: IOException) { failure = e }
        }
        throw failure ?: IOException("No address for ${url.host}")
    }

    private fun usual(url: URL, from: Long): Response {
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 6_000
        connection.readTimeout = 15_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", "Uphill")
        if (from > 0) connection.setRequestProperty("Range", "bytes=$from-")
        try {
            val code = connection.responseCode
            val headers = connection.headerFields.filterKeys { it != null }.map { (k, v) -> k.lowercase() to v.last() }.toMap()
            return Response(code, headers, if (code < 400) connection.inputStream else "".byteInputStream(), connection::disconnect)
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
    }

    /** Asks the server at one particular [address]. Its certificate is still checked against the name in [url]. */
    private fun direct(address: InetAddress, url: URL, from: Long): Response {
        val plain = Socket()
        try {
            plain.connect(InetSocketAddress(address, 443), 4_000)
            plain.soTimeout = 15_000
            val socket = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(plain, url.host, 443, true) as SSLSocket
            socket.sslParameters = socket.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            // HTTP/1.0, so that the answer arrives in one piece and ends when the connection does.
            val range = if (from > 0) "Range: bytes=$from-\r\n" else ""
            socket.outputStream.write("GET ${url.file} HTTP/1.0\r\nHost: ${url.host}\r\nUser-Agent: Uphill\r\n$range\r\n".toByteArray())
            socket.outputStream.flush()
            val input = socket.inputStream.buffered(64 * 1024)
            val (code, headers) = head(input)
            return Response(code, headers, input, socket::close)
        } catch (e: IOException) {
            runCatching { plain.close() }
            throw e
        }
    }

    /** Reads the status and headers of an HTTP answer, leaving [input] at the start of the body. */
    internal fun head(input: InputStream): Pair<Int, Map<String, String>> {
        fun line(): String {
            val bytes = java.io.ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0) throw IOException("Cut off")
                if (b == '\n'.code) return bytes.toString("ISO-8859-1").trimEnd('\r')
                if (bytes.size() > 16_384) throw IOException("Not HTTP")
                bytes.write(b)
            }
        }
        val code = line().split(" ").getOrNull(1)?.toIntOrNull() ?: throw IOException("Not HTTP")
        val headers = generateSequence { line().ifEmpty { null } }
            .associate { it.substringBefore(":").trim().lowercase() to it.substringAfter(":").trim() }
        return code to headers
    }
}
