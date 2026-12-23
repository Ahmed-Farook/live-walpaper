package com.uphill.app.data

import com.uphill.app.platform.INSTALLER
import com.uphill.app.platform.UPDATE_FEED
import com.uphill.app.platform.installUpdate
import com.uphill.app.platform.updateFolder
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** A newer release. [summary] is the first sentence of its notes on GitHub; [sha256] is what its file must hash to. */
data class Update(val version: String, val summary: String, val url: String, val sha256: String?)

/** What became of the user's own request to look for an update. */
enum class Check { IDLE, LOOKING, DONE, OFFLINE }

/** How far along the update the user asked for is. */
sealed interface UpdateStep {
    data class Downloading(val fraction: Float) : UpdateStep
    data object Installing : UpdateStep
    data object Failed : UpdateStep
}

/**
 * Looks for a newer release on GitHub when the app opens, when the user comes back to it, and every hour
 * while it stays open.
 * It only reads the public release page: nothing about the user or their tasks is sent. When the user
 * says so, [install] downloads the new version and puts it in place of this one.
 */
object Updates {
    private const val DOWNLOADS = "https://github.com/Ahmed-Farook/uphill/releases/download"

    /**
     * Written by tools/update-json.sh once a release is out. Read from the repository, not from the release:
     * the server behind release files does not complete a secure connection with Java on every computer.
     */
    private const val FILE = "https://raw.githubusercontent.com/Ahmed-Farook/uphill/main/update.json"

    /** The same facts from GitHub's API, should the file be out of reach. It only answers 60 times an hour per
     *  address, and a mobile network shares one address between many phones, so it can't be the first choice. */
    private const val API = "https://api.github.com/repos/Ahmed-Farook/uphill/releases/latest"
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    private val _available = MutableStateFlow<Update?>(null)
    val available: StateFlow<Update?> = _available.asStateFlow()

    private val _step = MutableStateFlow<UpdateStep?>(null)
    val step: StateFlow<UpdateStep?> = _step.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nudges = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var checkedAt = 0L
    @Volatile private var nextAt = 0L

    private val _check = MutableStateFlow(Check.IDLE)
    val check: StateFlow<Check> = _check.asStateFlow()

    /** Runs for as long as the app is on screen. [current] is the running version. */
    suspend fun watch(current: String) {
        if (numbers(current) == null) return // a development build
        var failures = 0
        while (true) {
            // Looks at the clock often instead of sleeping for the whole wait: a computer or phone that is
            // asleep doesn't count that time, so an hour's sleep could take days.
            if (System.currentTimeMillis() < nextAt) {
                withTimeoutOrNull(MINUTE / 2) { nudges.receive() }
                continue
            }
            val notes = withContext(Dispatchers.IO) {
                runCatching { Net.text(UPDATE_FEED ?: FILE) }.recoverCatching { Net.text(API) }.getOrNull()
            }
            val now = System.currentTimeMillis()
            if (notes == null) {
                nextAt = now + retryDelay(failures++)
                if (_check.value == Check.LOOKING) _check.value = Check.OFFLINE
                continue
            }
            failures = 0
            checkedAt = now
            nextAt = now + HOUR
            _available.value = parse(notes, current)
            _check.value = if (_check.value == Check.LOOKING) Check.DONE else Check.IDLE
        }
    }

    /** The user is back at the app: a good moment to look, unless that was only minutes ago. */
    fun returned() {
        if (System.currentTimeMillis() - checkedAt > 5 * MINUTE) lookNow()
    }

    /** The user asked. What came of it is in [check]. */
    fun ask() {
        _check.value = Check.LOOKING
        lookNow()
    }

    private fun lookNow() {
        nextAt = 0
        nudges.trySend(Unit)
    }

    /** Soon at first, as the network may only be waking up, then ever less often: 1, 2, 4… up to 30 minutes. */
    internal fun retryDelay(failures: Int): Long = (MINUTE shl failures.coerceIn(0, 5)).coerceAtMost(30 * MINUTE)

    /**
     * Downloads [update], makes sure it arrived whole and unchanged, and hands it to the system's way of
     * installing it, which usually ends this process. Goes on if the screen that asked for it closes.
     */
    fun install(update: Update) {
        val now = _step.value
        if (now is UpdateStep.Downloading || now == UpdateStep.Installing) return
        _step.value = UpdateStep.Downloading(0f)
        scope.launch {
            try {
                val expected = requireNotNull(update.sha256) { "Nothing to check the file against" }
                val file = File(updateFolder().apply { mkdirs() }, INSTALLER)
                Net.file(update.url, file) { _step.value = UpdateStep.Downloading(it) }
                check(sha256(file) == expected) { "The file is damaged" }
                _step.value = UpdateStep.Installing
                installUpdate(file)
            } catch (e: Exception) {
                System.err.println("Update failed: $e")
                _step.value = UpdateStep.Failed
            }
        }
    }

    /** For the platform's installer: it only learns later that the update failed, or that the user said no. */
    fun installEnded(failed: Boolean) { _step.value = if (failed) UpdateStep.Failed else null }

    internal fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** The release described by [json], if it is newer than [current] and has a file for this system. */
    internal fun parse(json: String, current: String): Update? = runCatching {
        val release = JSONObject(json)
        val version = release.getString("tag_name").removePrefix("v")
        if (!isNewer(version, current)) return null
        val assets = release.getJSONArray("assets")
        val asset = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.getString("name") == INSTALLER } ?: return null
        val folder = UPDATE_FEED?.substringBeforeLast("/") ?: "$DOWNLOADS/v$version"
        // The same form in update.json and in GitHub's API.
        val digest = asset.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
        Update(version, summary(release.optString("body")), "$folder/$INSTALLER", digest)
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
