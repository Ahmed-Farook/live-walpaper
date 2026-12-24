package com.uphill.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate

/**
 * The single source of truth for tasks, shared by the Android and desktop apps. On Android the app,
 * the live wallpaper and the widget all run in one process and observe [state], so a check-off
 * anywhere moves the boulder everywhere.
 * Persisted as a small JSON file; no database needed for a handful of tasks a day.
 */
object TaskStore {
    private lateinit var file: File
    private var onChange: suspend () -> Unit = {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saves = Channel<Unit>(Channel.CONFLATED)

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    const val KEEP_DAYS = 45L
    /** Longer than tasks are kept, so a device that was away can't bring one back. */
    private const val KEEP_GONE = 60 * 24 * 3600_000L
    /** On top of the above: a bit over a year of focus sessions. */
    private const val KEEP_FOCUSED = 340 * 24 * 3600_000L
    private val changes = Any()
    /** The day whose repeating tasks were last looked after. */
    @Volatile private var settled: LocalDate? = null

    /** Loads from [folder]; [onChange] runs in the background after every change. Later calls do nothing. */
    @Synchronized
    fun init(folder: File, onChange: suspend () -> Unit = {}) {
        if (::file.isInitialized) return
        this.onChange = onChange
        folder.mkdirs()
        file = File(folder, "uphill.json")
        _state.value = load()
        settle()
        scope.launch {
            saves.receiveAsFlow().collect { runCatching { save() } }
        }
    }

    /** For another process while the app is closed: opens the saved tasks, makes [change] and saves them. The caller holds the app's lock. */
    @Synchronized
    fun <T> visit(folder: File, change: () -> T): T {
        folder.mkdirs()
        file = File(folder, "uphill.json")
        _state.value = load()
        settled = null
        settle()
        val before = _state.value
        return change().also { if (_state.value != before) save() }
    }

    /** Writes the latest state now. The desktop app calls it on quit, when a background save may be pending. */
    @Synchronized
    fun save() {
        val tmp = File(file.parentFile, "uphill.json.tmp")
        // Forced onto the disk before it replaces the old file: otherwise a power cut in the next few
        // seconds can leave an empty file, and every task gone.
        FileOutputStream(tmp).use {
            it.write(encode(_state.value).toString().toByteArray())
            it.fd.sync()
        }
        // Unlike File.renameTo, this replaces an existing file on Windows too.
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    fun today(): LocalDate = LocalDate.now()

    /** With [days], as in [Repeat.days], it comes back on those from the day after [day]. */
    fun add(title: String, weight: Weight, day: LocalDate = today(), time: Int = -1, days: Int = 0): Boolean {
        val clean = title.trim()
        if (clean.isEmpty()) return false
        var added = false
        update { s ->
            if (s.tasksOn(day).size >= s.settings.dailyCap) return@update s
            added = true
            val task = Task(newId(s), clean, weight, day.toString(), time = time)
            s.copy(tasks = s.tasks + task, repeats = if (days == 0) s.repeats else s.repeats + repeatFrom(task, task.id, days))
        }
        return added
    }

    /** In order of creation, and different on every device. */
    private fun newId(s: AppState): Long {
        // Tasks made ahead for later days have later ids, which don't count here.
        val now = System.currentTimeMillis() * 1000
        val last = s.tasks.filter { it.id < now + 60_000_000 }.maxOfOrNull { it.id } ?: 0L
        return maxOf(now, last + 1) + (0..999).random()
    }

    fun move(id: Long, day: LocalDate) = update { s ->
        s.copy(tasks = s.tasks.map { if (it.id == id) it.copy(date = day.toString()) else it }, focus = s.focus?.takeUnless { it.taskId == id })
    }

    private fun repeatFrom(task: Task, id: Long, days: Int) = Repeat(
        id, task.title, task.weight, days, LocalDate.parse(task.date).plusDays(1).toString(),
        time = task.time, note = task.note, steps = task.steps.map { it.copy(done = false) },
    )

    /** Brings a task back on [days] of the week, as in [Repeat.days], from the day after the one it is on. */
    fun setRepeat(id: Long, days: Int) = update { s ->
        val task = s.tasks.firstOrNull { it.id == id } ?: return@update s
        val from = LocalDate.parse(task.date).plusDays(1).toString()
        val old = s.repeatOf(task)
        if (old != null) return@update s.copy(repeats = s.repeats.map { if (it.id == old.id) it.copy(days = days, from = from) else it })
        // Ids from before 1.9 are only 1, 2, 3, on every device.
        val lasting = if (id < FIRST_SHARED_ID) newId(s) else id
        s.copy(
            tasks = s.tasks.map { if (it.id == id) it.copy(id = lasting) else it },
            focus = s.focus?.let { if (it.taskId == id) it.copy(taskId = lasting) else it },
            repeats = s.repeats + repeatFrom(task, lasting, days),
        )
    }

    /** Today's task stays; the ones already made for later days go. */
    fun stopRepeat(id: Long) = update { s ->
        val old = s.tasks.firstOrNull { it.id == id }?.let(s::repeatOf) ?: return@update s
        s.copy(repeats = s.repeats.map { if (it.id == old.id) it.copy(days = 0, from = today().plusDays(1).toString()) else it })
    }

    fun toggle(id: Long) = update { s ->
        val focus = s.focus?.takeUnless { it.taskId == id }
        s.copy(tasks = s.tasks.map { if (it.id == id) it.copy(done = !it.done) else it }, focus = focus)
    }

    fun delete(id: Long) = update { s ->
        s.copy(tasks = s.tasks.filterNot { it.id == id }, focus = s.focus?.takeUnless { it.taskId == id })
    }

    /** Renames a task, and the ones to come if it repeats. */
    fun setTitle(id: Long, title: String) = update { s ->
        val clean = title.trim()
        if (clean.isEmpty()) return@update s
        val repeat = s.tasks.firstOrNull { it.id == id }?.let(s::repeatOf)
        s.copy(
            tasks = s.tasks.map { if (it.id == id) it.copy(title = clean) else it },
            repeats = s.repeats.map { if (it.id == repeat?.id) it.copy(title = clean) else it },
        )
    }

    /** Puts tasks of one day in the order of [ids]. They trade places among themselves, so any others stay where they are. */
    fun arrange(ids: List<Long>) = update { s ->
        val moving = s.tasks.filter { it.id in ids }
        // Two devices may have given the same place to two tasks, which would leave nothing to trade.
        var last = 0L
        val places = moving.map { it.place }.sorted().map { place -> maxOf(place, last + 1).also { last = it } }
        val ranks = ids.filter { id -> moving.any { it.id == id } }.zip(places).toMap()
        s.copy(tasks = s.tasks.map { t -> ranks[t.id]?.takeIf { it != t.place }?.let { t.copy(rank = it) } ?: t })
    }

    fun setWeight(id: Long, weight: Weight) = update { s ->
        val repeat = s.tasks.firstOrNull { it.id == id }?.let(s::repeatOf)
        s.copy(
            tasks = s.tasks.map { if (it.id == id) it.copy(weight = weight) else it },
            repeats = s.repeats.map { if (it.id == repeat?.id) it.copy(weight = weight) else it },
        )
    }

    /** Reminds of a task at [time], as in [Task.time], and of the ones to come if it repeats. */
    fun setTime(id: Long, time: Int) = update { s ->
        val repeat = s.tasks.firstOrNull { it.id == id }?.let(s::repeatOf)
        s.copy(
            tasks = s.tasks.map { if (it.id == id) it.copy(time = time) else it },
            repeats = s.repeats.map { if (it.id == repeat?.id) it.copy(time = time) else it },
        )
    }

    /** Changes a task's note, and of the ones to come if it repeats. */
    fun setNote(id: Long, note: String) = update { s ->
        val clean = note.trim().take(MAX_NOTE_LENGTH)
        val repeat = s.tasks.firstOrNull { it.id == id }?.let(s::repeatOf)
        s.copy(
            tasks = s.tasks.map { if (it.id == id) it.copy(note = clean) else it },
            repeats = s.repeats.map { if (it.id == repeat?.id) it.copy(note = clean) else it },
        )
    }

    /** Changes which steps a task has, and the ones to come if it repeats. Empty ones are left out. */
    fun setSteps(id: Long, change: (List<Step>) -> List<Step>) = update { s ->
        val task = s.tasks.firstOrNull { it.id == id } ?: return@update s
        val repeat = s.repeatOf(task)
        val steps = change(task.steps).map { it.copy(text = it.text.replace(Regex("\\s+"), " ").trim().take(MAX_STEP_LENGTH)) }.filter { it.text.isNotEmpty() }.take(MAX_STEPS)
        val fresh = steps.map { it.copy(done = false) }
        s.copy(
            tasks = s.tasks.map { if (it.id == id) it.copy(steps = steps) else it },
            repeats = s.repeats.map { if (it.id == repeat?.id) it.copy(steps = fresh) else it },
        )
    }

    fun tickStep(id: Long, index: Int) = update { s ->
        s.copy(tasks = s.tasks.map { t -> if (t.id != id) t else t.copy(steps = t.steps.mapIndexed { i, step -> if (i == index) step.copy(done = !step.done) else step }) })
    }

    /** Moves unfinished tasks from earlier days onto today, up to the daily cap. */
    fun carryOver() = update { s ->
        val today = today()
        val room = s.settings.dailyCap - s.tasksOn(today).size
        val moving = s.leftovers(today).sortedByDescending { it.date }.take(room.coerceAtLeast(0)).map { it.id }.toSet()
        val dropped = s.leftovers(today).map { it.id }.toSet() - moving
        s.copy(
            tasks = s.tasks.filterNot { it.id in dropped }
                .map { if (it.id in moving) it.copy(date = today.toString()) else it },
        )
    }

    fun dismissLeftovers() = update { s ->
        val ids = s.leftovers(today()).map { it.id }.toSet()
        s.copy(tasks = s.tasks.filterNot { it.id in ids })
    }

    fun startFocus(id: Long, minutes: Int) = update { s ->
        val now = System.currentTimeMillis()
        s.copy(focus = FocusSession(id, now, now + minutes * 60_000L))
    }

    fun stopFocus() = update { it.copy(focus = null) }

    fun setLight(light: LightMode) = update { it.copy(settings = it.settings.copy(light = light)) }

    fun setScene(scene: Scene) = update { it.copy(settings = it.settings.copy(scene = scene)) }

    fun setFocusMinutes(minutes: Int) = update { it.copy(settings = it.settings.copy(focusMinutes = minutes)) }

    fun setDailyCap(cap: Int) = update { it.copy(settings = it.settings.copy(dailyCap = cap)) }

    fun setTheme(theme: ThemeMode) = update { it.copy(settings = it.settings.copy(theme = theme)) }

    fun setWidgetTheme(theme: WidgetTheme) = update { it.copy(settings = it.settings.copy(widgetTheme = theme)) }

    fun setWidgetColors(palette: WidgetPalette) =
        update { it.copy(settings = it.settings.copy(widgetTheme = WidgetTheme.CUSTOM, widgetCustom = palette)) }

    fun setWidgetOpacity(opacity: Int) = update { it.copy(settings = it.settings.copy(widgetOpacity = opacity)) }

    fun setEveningNudge(hour: Int) = update { it.copy(settings = it.settings.copy(eveningNudge = hour)) }

    fun setQuickKeys(choice: Int) = update { it.copy(settings = it.settings.copy(quickKeys = choice)) }

    fun setLockScreen(on: Boolean) = update { it.copy(settings = it.settings.copy(lockScreen = on)) }

    fun dismissUpdate(version: String) = update { it.copy(settings = it.settings.copy(dismissedUpdate = version)) }

    fun sawWeek(start: LocalDate) = update { it.copy(settings = it.settings.copy(seenWeek = "$start")) }

    fun setDesktopWallpaper(on: Boolean) = update { it.copy(settings = it.settings.copy(desktopWallpaper = on)) }

    /**
     * Completes a focus session whose timer has run out. Called whenever anything looks at the
     * state (app opens, wallpaper becomes visible, its minute tick), so no alarm is needed. The same
     * goes for the repeating tasks of a new day.
     */
    fun settle() {
        val today = today()
        if (settled != today) {
            settled = today
            commit { it }
        }
        val focus = _state.value.focus ?: return
        if (System.currentTimeMillis() < focus.endsAt) return
        update { s ->
            s.copy(
                tasks = s.tasks.map { if (it.id == focus.taskId) it.copy(done = true) else it },
                focus = null,
            )
        }
    }

    /** Takes in what another device knows. */
    internal fun merge(other: SyncDoc) = commit { it.merge(other) }

    /** Before the first [merge] with [others]: see [AppState.join]. */
    internal fun join(others: List<SyncDoc>) = commit { it.join(others, System.currentTimeMillis()) }

    private inline fun update(change: (AppState) -> AppState) = commit { before -> stamp(before, change(before)) }

    /** Notes when each thing changed, for the user's other devices. Always later than the last time, even if the clock was set back. */
    internal fun stamp(before: AppState, after: AppState): AppState {
        val now = System.currentTimeMillis()
        val old = before.tasks.associateBy { it.id }
        val left = after.tasks.map { it.id }.toSet()
        val shared = before.settings.light != after.settings.light || before.settings.dailyCap != after.settings.dailyCap || before.settings.scene != after.settings.scene
        val repeated = before.repeats.associateBy { it.id }
        val session = before.focus?.takeIf { it != after.focus }
        val minutes = session?.let { (minOf(now, it.endsAt) - it.startedAt) / 60_000 }?.toInt() ?: 0
        return after.copy(
            focused = if (session != null && minutes > 0) after.focused + (session.startedAt to minutes) else after.focused,
            repeats = after.repeats.map { r ->
                val was = repeated[r.id]
                val noted = r.note != (was?.note ?: "") || r.steps != (was?.steps ?: emptyList<Step>())
                val rest = was == null || r.copy(note = was.note, steps = was.steps) != was
                r.copy(
                    changedAt = if (rest) maxOf(now, (was?.changedAt ?: 0) + 1) else r.changedAt,
                    notedAt = if (noted) maxOf(now, (was?.notedAt ?: 0) + 1) else r.notedAt,
                )
            },
            tasks = after.tasks.map { t ->
                val was = old[t.id] ?: return@map t.copy(changedAt = now, tickedAt = now, notedAt = if (t.note.isEmpty() && t.steps.isEmpty()) 0 else now)
                t.copy(
                    changedAt = if (t.copy(done = was.done, note = was.note, steps = was.steps) != was) maxOf(now, was.changedAt + 1) else was.changedAt,
                    tickedAt = if (t.done != was.done) maxOf(now, was.tickedAt + 1) else was.tickedAt,
                    notedAt = if (t.note != was.note || t.steps != was.steps) maxOf(now, was.notedAt + 1) else was.notedAt,
                )
            },
            gone = after.gone + (old.keys - left).associateWith { now },
            settingsAt = if (shared) maxOf(now, before.settingsAt + 1) else before.settingsAt,
        )
    }

    /** One change at a time: they come from the screen, the widget, the wallpaper and syncing. */
    private inline fun commit(change: (AppState) -> AppState): Unit = synchronized(changes) {
        val before = _state.value
        val next = withSummits(prune(change(before)).withRepeats(today()))
        if (next == before) return
        _state.value = next
        saves.trySend(Unit)
        scope.launch { runCatching { onChange() } }
    }

    /** Today counts as a summit when it has tasks and all of them are done. */
    private fun withSummits(s: AppState): AppState {
        val today = today()
        val todays = s.tasksOn(today)
        val key = today.toString()
        val summits = if (todays.isNotEmpty() && todays.all { it.done }) s.summits + key else s.summits - key
        return s.copy(summits = summits)
    }

    private fun prune(s: AppState): AppState {
        val cutoff = today().minusDays(KEEP_DAYS).toString()
        val forget = System.currentTimeMillis() - KEEP_GONE
        return s.copy(tasks = s.tasks.filter { it.date >= cutoff }, gone = s.gone.filterValues { it > forget }, repeats = s.repeats.filter { it.days != 0 || it.changedAt > forget }, focused = s.focused.filterKeys { it > forget - KEEP_FOCUSED })
    }

    /** Reads the saved tasks, or, if that file is damaged, the copy made the last time one was read. */
    private fun load(): AppState {
        val backup = File(file.parentFile, "uphill.json.bak")
        decode(file)?.let { state ->
            runCatching { Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING) }
            return state
        }
        return decode(backup) ?: AppState()
    }

    internal fun decode(from: File): AppState? = runCatching {
        val json = JSONObject(from.readText())
        val tasks = json.optJSONArray("tasks")?.let { arr ->
            (0 until arr.length()).map { readTask(arr.getJSONObject(it)) }
        } ?: emptyList()
        val summits = json.optJSONArray("summits")?.let { arr ->
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        } ?: emptySet()
        val focus = json.optJSONObject("focus")?.let {
            FocusSession(it.getLong("taskId"), it.getLong("startedAt"), it.getLong("endsAt"))
        }
        val settings = json.optJSONObject("settings")?.let {
            val plain = Settings()
            Settings(
                theme = runCatching { ThemeMode.valueOf(it.optString("theme")) }.getOrDefault(plain.theme),
                light = runCatching { LightMode.valueOf(it.optString("light")) }.getOrDefault(LightMode.LAMP),
                scene = Scene.entries.firstOrNull { scene -> scene.name == it.optString("scene") } ?: plain.scene,
                focusMinutes = it.optInt("focusMinutes", 25),
                dailyCap = it.optInt("dailyCap", MAX_TASKS_PER_DAY),
                desktopWallpaper = it.optBoolean("desktopWallpaper"),
                lockScreen = it.optBoolean("lockScreen"),
                widgetTheme = widgetTheme(it),
                widgetCustom = widgetCustom(it),
                widgetOpacity = it.optInt("widgetOpacity", plain.widgetOpacity),
                dismissedUpdate = it.optString("dismissedUpdate"),
                eveningNudge = it.optInt("eveningNudge").coerceIn(0, 23),
                quickKeys = it.optInt("quickKeys"),
                seenWeek = it.optString("seenWeek"),
            )
        } ?: Settings()
        val gone = json.optJSONObject("gone")?.let { g -> g.keys().asSequence().associate { it.toLong() to g.getLong(it) } } ?: emptyMap()
        AppState(tasks, settings, summits, focus, gone, json.optLong("settingsAt"), readRepeats(json), readFocused(json))
    }.getOrNull()

    /** Before 1.8 there was only a background colour. One the user had picked stays; the others now follow the scene. */
    private fun widgetTheme(json: JSONObject): WidgetTheme =
        runCatching { WidgetTheme.valueOf(json.getString("widgetTheme")) }.getOrElse {
            if (json.optInt("widgetColor", WidgetTheme.LAMP.background) == WidgetTheme.LAMP.background) WidgetTheme.AUTO else WidgetTheme.CUSTOM
        }

    private fun widgetCustom(json: JSONObject): WidgetPalette {
        val plain = paletteFor(json.optInt("widgetColor", WidgetTheme.LAMP.background))
        return WidgetPalette(plain.background, json.optInt("widgetText", plain.text), json.optInt("widgetCircle", plain.circle))
    }

    private fun encode(s: AppState) = JSONObject().apply {
        put("tasks", JSONArray().apply {
            s.tasks.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id); put("title", t.title); put("weight", t.weight.units)
                    put("date", t.date); put("done", t.done)
                    put("changedAt", t.changedAt); put("tickedAt", t.tickedAt)
                    if (t.time >= 0) put("time", t.time)
                    if (t.rank > 0) put("rank", t.rank)
                    if (t.note.isNotEmpty()) put("note", t.note)
                    if (t.steps.isNotEmpty()) put("steps", JSONArray(t.steps.map { JSONObject().put("text", it.text).put("done", it.done) }))
                    if (t.notedAt > 0) put("notedAt", t.notedAt)
                })
            }
        })
        put("summits", JSONArray(s.summits.sorted()))
        put("gone", JSONObject().apply { s.gone.forEach { (id, at) -> put("$id", at) } })
        put("settingsAt", s.settingsAt)
        put("focused", JSONObject().apply { s.focused.forEach { (at, minutes) -> put("$at", minutes) } })
        put("repeats", JSONArray(s.repeats.map { JSONObject(it.encode()) }))
        put("settings", JSONObject().apply {
            put("theme", s.settings.theme.name)
            put("light", s.settings.light.name)
            put("scene", s.settings.scene.name)
            put("focusMinutes", s.settings.focusMinutes)
            put("dailyCap", s.settings.dailyCap)
            put("desktopWallpaper", s.settings.desktopWallpaper)
            put("lockScreen", s.settings.lockScreen)
            put("widgetTheme", s.settings.widgetTheme.name)
            put("widgetColor", s.settings.widgetCustom.background)
            put("widgetText", s.settings.widgetCustom.text)
            put("widgetCircle", s.settings.widgetCustom.circle)
            // For the Mac widget, which reads this file: its background, text and circles at every hour.
            put("widgetHours", JSONArray((0 until QUARTERS).map { quarter -> s.settings.widgetPalette(quarter).run { JSONArray(listOf(background, text, circle)) } }))
            put("widgetOpacity", s.settings.widgetOpacity)
            put("dismissedUpdate", s.settings.dismissedUpdate)
            put("eveningNudge", s.settings.eveningNudge)
            put("quickKeys", s.settings.quickKeys)
            put("seenWeek", s.settings.seenWeek)
        })
        s.focus?.let { f ->
            put("focus", JSONObject().apply {
                put("taskId", f.taskId); put("startedAt", f.startedAt); put("endsAt", f.endsAt)
            })
        }
    }
}
