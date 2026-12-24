package com.uphill.app.data

import com.uphill.app.platform.GOOGLE_TEST
import com.uphill.app.platform.forgetGoogle
import com.uphill.app.platform.googleToken
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Something on the user's calendar. [start] and [end] are moments in milliseconds, or, when [allDay], days
 * counted from 1970: such an event is on the same date wherever the user is. The end isn't part of it.
 */
data class CalendarEvent(val title: String, val start: Long, val end: Long, val allDay: Boolean) {
    fun isOn(day: LocalDate, zone: ZoneId): Boolean {
        if (allDay) return day.toEpochDay() in start until maxOf(end, start + 1)
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start < to && (end > from || start == end && start >= from)
    }

    fun isOver(now: Long): Boolean = !allDay && end <= now
    fun isNow(now: Long): Boolean = !allDay && now in start until end

    /** When it is, for someone looking at [day]. */
    fun timeOn(day: LocalDate, zone: ZoneId): String {
        if (allDay) return "All day"
        fun minutes(at: Long) = Instant.ofEpochMilli(at).atZone(zone).run { hour * 60 + minute }
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return if (start >= from) timeText(minutes(start)) else if (end >= to) "All day" else "Until ${timeText(minutes(end))}"
    }
}

/** Those of [day], with what lasts all day first. */
fun List<CalendarEvent>.on(day: LocalDate, zone: ZoneId): List<CalendarEvent> =
    filter { it.isOn(day, zone) }.sortedWith(compareBy({ !it.allDay }, { if (it.allDay) 0 else it.start }, { it.end }))

/** Understands Google's list of events. Leaves out what the user said no to, and where they said they'd be working. */
internal fun readEvents(answer: String): List<CalendarEvent> {
    val items = JSONObject(answer).optJSONArray("items") ?: return emptyList()
    return (0 until items.length()).mapNotNull { i ->
        val item = items.getJSONObject(i)
        val guests = item.optJSONArray("attendees") ?: JSONArray()
        val declined = (0 until guests.length()).any { guests.getJSONObject(it).run { optBoolean("self") && optString("responseStatus") == "declined" } }
        if (declined || item.optString("status") == "cancelled" || item.optString("eventType") == "workingLocation") return@mapNotNull null
        val start = item.optJSONObject("start") ?: return@mapNotNull null
        val end = item.optJSONObject("end") ?: start
        val allDay = start.has("date")
        fun at(o: JSONObject) = if (allDay) LocalDate.parse(o.getString("date")).toEpochDay() else OffsetDateTime.parse(o.getString("dateTime")).toInstant().toEpochMilli()
        runCatching { CalendarEvent(item.optString("summary").trim().ifEmpty { "Busy" }.take(200), at(start), at(end), allDay) }.getOrNull()
    }
}

/** What to ask Google for: today and tomorrow, and a bit around them for calendars kept in another time zone. */
internal fun eventsPath(today: LocalDate, zone: ZoneId): String {
    val from = today.atStartOfDay(zone).toInstant().minusSeconds(14 * 3600)
    val to = today.plusDays(2).atStartOfDay(zone).toInstant().plusSeconds(14 * 3600)
    return "/calendar/v3/calendars/primary/events?singleEvents=true&orderBy=startTime&maxResults=250&maxAttendees=1&timeMin=$from&timeMax=$to" +
        "&fields=items(status,summary,start(date,dateTime),end(date,dateTime),eventType,attendees(self,responseStatus))"
}

/**
 * Shows what is on the user's Google Calendar beside their tasks. It only reads titles and times. They stay on
 * this device: not in the synced file, not on the wallpaper or widgets, and not for AI assistants.
 */
object GoogleCalendar : GoogleLink {
    private const val FRESH = 5 * 60_000L

    override val access = GoogleAccess.CALENDAR
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nudges = Channel<Unit>(Channel.CONFLATED)
    private val turn = Mutex()
    private lateinit var file: File
    @Volatile private var present = false
    @Volatile private var triedAt = 0L

    private val _state = MutableStateFlow(SyncState())
    override val state: StateFlow<SyncState> = _state.asStateFlow()
    private val _events = MutableStateFlow(emptyList<CalendarEvent>())
    /** Today's and tomorrow's, as last seen, so that they are there without internet too. */
    val events: StateFlow<List<CalendarEvent>> = _events.asStateFlow()

    /** [folder] should be one the system doesn't copy to a new phone. */
    @Synchronized
    fun init(folder: File) {
        if (::file.isInitialized) return
        folder.mkdirs()
        file = File(folder, "calendar.json")
        runCatching {
            val saved = JSONObject(file.readText())
            _state.value = SyncState(on = true, account = saved.getString("account"), syncedAt = saved.getLong("at"))
            val list = saved.getJSONArray("events")
            _events.value = (0 until list.length()).map { i -> list.getJSONObject(i).run { CalendarEvent(getString("title"), getLong("start"), getLong("end"), getBoolean("allDay")) } }
        }
        scope.launch { watch() }
    }

    private suspend fun watch() {
        var failures = 0
        while (true) {
            val wait = if (failures > 0) (10_000L shl (failures - 1).coerceAtMost(5)).coerceAtMost(FRESH) else FRESH
            if (present) withTimeoutOrNull(wait) { nudges.receive() } else nudges.receive()
            if (!_state.value.on || _state.value.problem == SyncProblem.SIGN_IN) continue
            failures = if (now()) 0 else failures + 1
        }
    }

    /** True once what is shown is what the calendar says, or when there is nothing to do. */
    suspend fun now(): Boolean = turn.withLock {
        if (!_state.value.on) return true
        triedAt = System.currentTimeMillis()
        val base = GOOGLE_TEST ?: "https://www.googleapis.com"
        val token: suspend (String?) -> String = { googleToken(access, _state.value.account, it) }
        val problem = problemWith("Calendar") {
            // Play services needs to know whose calendar it was.
            if (_state.value.account.isEmpty()) {
                val account = JSONObject(askGoogle(base, token, "GET", "/oauth2/v2/userinfo?fields=email")).getString("email")
                _state.update { it.copy(account = account) }
            }
            _events.value = readEvents(askGoogle(base, token, "GET", eventsPath(LocalDate.now(), ZoneId.systemDefault())))
        }
        _state.update { it.copy(problem = problem, syncedAt = if (problem == null) System.currentTimeMillis() else it.syncedAt) }
        if (problem == null) save()
        problem == null
    }

    /** Whether someone is looking at Uphill. */
    fun present(yes: Boolean) {
        present = yes
        if (yes) returned()
    }

    fun returned() {
        if (_state.value.on && System.currentTimeMillis() - triedAt > 20_000) nudges.trySend(Unit)
    }

    override fun signingIn(yes: Boolean) = _state.update { it.copy(signingIn = yes) }

    override fun turnOn() {
        scope.launch {
            // Perhaps another account than before.
            turn.withLock {
                _events.value = emptyList()
                _state.value = SyncState(on = true)
                save()
            }
            nudges.trySend(Unit)
        }
    }

    override fun turnOff() {
        scope.launch {
            turn.withLock {
                _state.value = SyncState()
                _events.value = emptyList()
                file.delete()
                forgetGoogle(access)
            }
        }
    }

    private fun save() {
        val s = _state.value
        val list = JSONArray()
        _events.value.forEach { list.put(JSONObject().put("title", it.title).put("start", it.start).put("end", it.end).put("allDay", it.allDay)) }
        val tmp = File(file.parentFile, "calendar.json.tmp")
        tmp.writeText(JSONObject().put("account", s.account).put("at", s.syncedAt).put("events", list).toString())
        java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
}
