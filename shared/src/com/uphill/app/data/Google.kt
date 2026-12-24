package com.uphill.app.data

import java.io.IOException
import kotlinx.coroutines.flow.StateFlow

/** What the user can let Uphill into, each asked for by itself and only when they turn it on. */
enum class GoogleAccess(val scope: String, vararg others: String) {
    /** The hidden folder with the user's tasks. */
    TASKS("https://www.googleapis.com/auth/drive.appdata"),

    /** Reading events, only of calendars that are the user's own. The address tells which account it is. */
    CALENDAR("https://www.googleapis.com/auth/calendar.events.owned.readonly", "https://www.googleapis.com/auth/userinfo.email");

    val scopes: List<String> = listOf(scope) + others
}

/** Something that works through the user's Google account. */
interface GoogleLink {
    val access: GoogleAccess
    val state: StateFlow<SyncState>
    fun signingIn(yes: Boolean)
    /** The user has signed in. */
    fun turnOn()
    fun turnOff()
}

/** One question to Google, with a fresh key if the last one has run out. */
internal suspend fun askGoogle(
    base: String, token: suspend (rejected: String?) -> String, method: String, path: String, type: String? = null, body: String? = null,
): String {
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

/** What came of [work], or null if all went well. */
internal suspend fun problemWith(name: String, work: suspend () -> Unit): SyncProblem? = try {
    work()
    null
} catch (e: SignInNeeded) {
    SyncProblem.SIGN_IN
} catch (e: Refused) {
    System.err.println("$name: HTTP ${e.code} ${e.message}")
    SyncProblem.REFUSED
} catch (e: IOException) {
    SyncProblem.OFFLINE
} catch (e: org.json.JSONException) {
    SyncProblem.OFFLINE // a hotel's sign-in page, say, answering in Google's place
}
