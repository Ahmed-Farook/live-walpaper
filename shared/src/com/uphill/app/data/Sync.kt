package com.uphill.app.data

import com.uphill.app.platform.GOOGLE_TEST
import com.uphill.app.platform.googleToken
import com.uphill.app.platform.forgetGoogle
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/** Google wants the user to sign in again: the permission was taken back, or has run out. */
class SignInNeeded : IOException("Sign in needed")

/** Google understood and said no. [code] is its HTTP status. */
class Refused(val code: Int, message: String) : IOException(message)

enum class SyncProblem { OFFLINE, SIGN_IN, REFUSED }

data class SyncState(
    val on: Boolean = false,
    /** The browser or Google's own screen is open, waiting for the user. */
    val signingIn: Boolean = false,
    val account: String = "",
    val syncedAt: Long = 0,
    val problem: SyncProblem? = null,
)

/** Uphill's hidden folder in the user's Drive, which is all of the Drive it is allowed to see. */
internal class Drive(private val base: String = GOOGLE_TEST ?: "https://www.googleapis.com", private val token: suspend (rejected: String?) -> String) {
    /** [changed] is when it last was, in a form that sorts. */
    class Item(val id: String, val name: String, val md5: String, val changed: String = "")

    suspend fun list(): List<Item> {
        val items = mutableListOf<Item>()
        var page = ""
        do {
            val json = JSONObject(call("GET", "/drive/v3/files?spaces=appDataFolder&pageSize=100&orderBy=createdTime&fields=nextPageToken,files(id,name,md5Checksum,modifiedTime)$page"))
            val files = json.optJSONArray("files") ?: JSONArray()
            for (i in 0 until files.length()) files.getJSONObject(i).let { items += Item(it.getString("id"), it.getString("name"), it.optString("md5Checksum"), it.optString("modifiedTime")) }
            page = json.optString("nextPageToken").let { if (it.isEmpty()) "" else "&pageToken=" + java.net.URLEncoder.encode(it, "UTF-8") }
        } while (page.isNotEmpty())
        return items
    }

    /** The checksum one file has now. To Google this is a twentieth of the work of a [list]. */
    suspend fun md5(id: String): String = JSONObject(call("GET", "/drive/v3/files/$id?fields=md5Checksum")).optString("md5Checksum")

    suspend fun read(id: String): String = call("GET", "/drive/v3/files/$id?alt=media")

    suspend fun replace(id: String, text: String) { call("PATCH", "/upload/drive/v3/files/$id?uploadType=media&fields=id", "application/json", text) }

    /** Returns the new file's id. */
    suspend fun create(name: String, text: String): String {
        val edge = "uphill-" + UUID.randomUUID()
        val about = """{"name":"$name","parents":["appDataFolder"]}"""
        val json = "Content-Type: application/json; charset=UTF-8\r\n\r\n"
        val answer = call("POST", "/upload/drive/v3/files?uploadType=multipart&fields=id", "multipart/related; boundary=$edge", "--$edge\r\n$json$about\r\n--$edge\r\n$json$text\r\n--$edge--\r\n")
        return JSONObject(answer).getString("id")
    }

    /** Whose Drive this is, so that the user can tell their devices share one. */
    suspend fun account(): String =
        JSONObject(call("GET", "/drive/v3/about?fields=user(emailAddress)")).optJSONObject("user")?.optString("emailAddress").orEmpty()

    private suspend fun call(method: String, path: String, type: String? = null, body: String? = null): String {
        var rejected: String? = null
        while (true) {
            val key = token(rejected)
            val (code, answer) = Net.send(method, base + path, key, type, body?.toByteArray())
            when {
                code in 200..299 -> return answer
                code == 401 && rejected == null -> rejected = key // an hour is up; a fresh one will do
                code == 401 -> throw SignInNeeded()
                code == 404 || code == 429 || code >= 500 || "ateLimitExceeded" in answer -> throw IOException("HTTP $code")
                else -> throw Refused(code, answer.take(500))
            }
        }
    }
}

/**
 * Keeps this device's tasks the same as those on the user's others, through a hidden folder in their own
 * Google Drive. See [SyncDoc] for what is shared and how changes from two devices come together.
 */
object Sync {
    /** How often to look for changes: while things are happening, with Uphill on screen, and with only the wallpaper. */
    private const val LIVELY = 2_000L
    private const val SHOWN = 5_000L
    private const val HIDDEN = 10_000L
    /** How long after a change, or after someone came back, more may be expected. */
    private const val LIVELY_FOR = 5 * 60_000L
    private const val SETTLE = 250L
    /** How often to ask for the whole folder, which is how new devices are noticed. */
    private const val LIST = 30_000L
    /** How many other devices to ask about in between. */
    private const val CLOSEST = 4

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nudges = Channel<Unit>(Channel.CONFLATED)
    private val turn = Mutex()
    private lateinit var file: File
    private var device = ""
    private var joined = false
    /** Whether someone may be looking, so that changes made elsewhere are worth fetching by themselves. */
    @Volatile private var present = false
    @Volatile private var shown = true
    @Volatile private var activeAt = 0L
    @Volatile private var triedAt = 0L
    /** The files already read, by id, with the checksum they had. */
    private val seen = HashMap<String, String>()
    /** The other devices' files, the latest to change first, as of [listedAt]. */
    private var others = emptyList<Drive.Item>()
    private var listedAt = 0L
    /** This device's own file and the checksum it was left with. Nothing else writes to it. */
    private var ownId: String? = null
    private var ownMd5 = ""

    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state.asStateFlow()

    /** [folder] must be one the system doesn't copy to a new phone: each device needs a name of its own. */
    @Synchronized
    fun init(folder: File) {
        if (::file.isInitialized) return
        folder.mkdirs()
        file = File(folder, "sync.json")
        val saved = runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())
        device = saved.optString("device").ifEmpty { UUID.randomUUID().toString() }
        joined = saved.optBoolean("joined")
        _state.value = SyncState(on = saved.optBoolean("on"), account = saved.optString("account"))
        scope.launch { TaskStore.state.map { SyncDoc.of(it) }.distinctUntilChanged().drop(1).collect { activeAt = System.currentTimeMillis(); nudges.trySend(Unit) } }
        scope.launch { watch() }
    }

    private suspend fun watch() {
        var failures = 0
        nudges.trySend(Unit)
        while (true) {
            val wait = if (failures > 0) (5_000L shl (failures - 1).coerceAtMost(6)).coerceAtMost(300_000) else pace()
            val nudged = if (present) withTimeoutOrNull(wait) { nudges.receive() } != null else { nudges.receive(); true }
            // Several ticks in a row travel together.
            if (nudged) delay(SETTLE)
            if (!_state.value.on || _state.value.problem == SyncProblem.SIGN_IN) continue
            failures = if (now()) 0 else failures + 1
        }
    }

    private fun pace() = when {
        System.currentTimeMillis() - activeAt < LIVELY_FOR -> LIVELY
        shown -> SHOWN
        else -> HIDDEN
    }

    /** True once this device and the Drive agree, or when there is nothing to do. */
    suspend fun now(): Boolean = turn.withLock {
        if (!_state.value.on) return true
        triedAt = System.currentTimeMillis()
        val problem = try {
            exchange(Drive { googleToken(_state.value.account, it) })
            null
        } catch (e: SignInNeeded) {
            SyncProblem.SIGN_IN
        } catch (e: Refused) {
            System.err.println("Sync: HTTP ${e.code} ${e.message}")
            SyncProblem.REFUSED
        } catch (e: IOException) {
            SyncProblem.OFFLINE
        } catch (e: org.json.JSONException) {
            SyncProblem.OFFLINE // a hotel's sign-in page, say, answering in Google's place
        }
        if (problem != null) forgetFiles() // whatever went wrong, start from the whole folder next time
        _state.update { if (!it.on) it else it.copy(problem = problem, syncedAt = if (problem == null) System.currentTimeMillis() else it.syncedAt) }
        return problem == null
    }

    private suspend fun exchange(drive: Drive) {
        if (_state.value.account.isEmpty()) {
            val account = drive.account()
            _state.update { it.copy(account = account) }
            save()
        }
        // What changed here goes first, without waiting to hear what changed elsewhere.
        if (joined) ownId?.let { send(drive, it) }

        val now = System.currentTimeMillis()
        if (now - listedAt in 0 until LIST) {
            for (item in others.take(CLOSEST)) {
                val sum = drive.md5(item.id)
                if (sum == seen[item.id]) continue
                SyncDoc.decode(drive.read(item.id))?.let { TaskStore.merge(it) }
                seen[item.id] = sum
            }
            return // whatever that changed here is sent next, like any other change
        }

        val name = "device-$device.json"
        val files = drive.list().filter { it.name.startsWith("device-") }
        val own = files.firstOrNull { it.name == name }
        val news = files.filter { it !== own && seen[it.id] != it.md5 }.map { it to SyncDoc.decode(drive.read(it.id)) }
        val docs = news.mapNotNull { it.second }
        if (!joined) {
            TaskStore.join(docs)
            joined = true
            save()
        }
        docs.forEach { TaskStore.merge(it) }
        news.forEach { (item, _) -> seen[item.id] = item.md5 }

        if (own == null) {
            val mine = SyncDoc.of(TaskStore.state.value).encode()
            ownId = drive.create(name, mine)
            ownMd5 = md5(mine)
        } else {
            ownId = own.id
            ownMd5 = own.md5
            send(drive, own.id)
        }
        others = files.filter { it !== own }.sortedByDescending { it.changed }
        listedAt = now
    }

    private suspend fun send(drive: Drive, id: String) {
        val mine = SyncDoc.of(TaskStore.state.value).encode()
        val sum = md5(mine)
        if (sum == ownMd5) return
        drive.replace(id, mine)
        ownMd5 = sum
    }

    private fun forgetFiles() {
        others = emptyList()
        listedAt = 0
        ownId = null
    }

    /** Someone is looking at Uphill, or no longer is. */
    fun present(yes: Boolean) {
        present = yes
        if (yes) returned()
    }

    /** Whether Uphill's window is on screen, on a computer. */
    fun shown(yes: Boolean) {
        shown = yes
        if (yes) returned()
    }

    /** A good moment to look for changes, unless that was only seconds ago. */
    fun returned() {
        val now = System.currentTimeMillis()
        activeAt = now
        if (_state.value.on && now - triedAt > 1_500) nudges.trySend(Unit)
    }

    fun signingIn(yes: Boolean) = _state.update { it.copy(signingIn = yes) }

    /** The user has signed in. */
    fun turnOn() {
        scope.launch {
            turn.withLock {
                forgetFiles()
                // Signing in again to the same account carries on; anything else is a first meeting.
                if (!_state.value.on) {
                    joined = false
                    seen.clear()
                    _state.value = SyncState(on = true)
                } else {
                    seen.clear()
                    _state.update { it.copy(signingIn = false, problem = null, account = "") }
                }
                save()
            }
            nudges.trySend(Unit)
        }
    }

    /** Stops here. Every device keeps the tasks it has, and what is in the Drive stays for the others. */
    fun turnOff() {
        scope.launch {
            turn.withLock {
                _state.value = SyncState()
                joined = false
                save()
                forgetGoogle()
            }
        }
    }

    private fun save() {
        val s = _state.value
        val tmp = File(file.parentFile, "sync.json.tmp")
        tmp.writeText(JSONObject().put("device", device).put("joined", joined).put("on", s.on).put("account", s.account).toString())
        java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    private fun md5(text: String) = MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
