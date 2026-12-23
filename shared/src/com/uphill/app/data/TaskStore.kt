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

    private const val KEEP_DAYS = 45L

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

    fun add(title: String, weight: Weight): Boolean {
        val clean = title.trim()
        if (clean.isEmpty()) return false
        var added = false
        update { s ->
            if (s.tasksOn(today()).size >= s.settings.dailyCap) return@update s
            added = true
            val id = (s.tasks.maxOfOrNull { it.id } ?: 0L) + 1
            s.copy(tasks = s.tasks + Task(id, clean, weight, today().toString()))
        }
        return added
    }

    fun toggle(id: Long) = update { s ->
        val focus = s.focus?.takeUnless { it.taskId == id }
        s.copy(tasks = s.tasks.map { if (it.id == id) it.copy(done = !it.done) else it }, focus = focus)
    }

    fun delete(id: Long) = update { s ->
        s.copy(tasks = s.tasks.filterNot { it.id == id }, focus = s.focus?.takeUnless { it.taskId == id })
    }

    fun setWeight(id: Long, weight: Weight) = update { s ->
        s.copy(tasks = s.tasks.map { if (it.id == id) it.copy(weight = weight) else it })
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

    fun setFocusMinutes(minutes: Int) = update { it.copy(settings = it.settings.copy(focusMinutes = minutes)) }

    fun setDailyCap(cap: Int) = update { it.copy(settings = it.settings.copy(dailyCap = cap)) }

    fun setTheme(theme: ThemeMode) = update { it.copy(settings = it.settings.copy(theme = theme)) }

    fun setWidgetTheme(theme: WidgetTheme) = update { it.copy(settings = it.settings.copy(widgetTheme = theme)) }

    fun setWidgetColors(palette: WidgetPalette) =
        update { it.copy(settings = it.settings.copy(widgetTheme = WidgetTheme.CUSTOM, widgetCustom = palette)) }

    fun setWidgetOpacity(opacity: Int) = update { it.copy(settings = it.settings.copy(widgetOpacity = opacity)) }

    fun setLockScreen(on: Boolean) = update { it.copy(settings = it.settings.copy(lockScreen = on)) }

    fun dismissUpdate(version: String) = update { it.copy(settings = it.settings.copy(dismissedUpdate = version)) }

    fun setDesktopWallpaper(on: Boolean) = update { it.copy(settings = it.settings.copy(desktopWallpaper = on)) }

    /**
     * Completes a focus session whose timer has run out. Called whenever anything looks at the
     * state (app opens, wallpaper becomes visible, its minute tick), so no alarm is needed.
     */
    fun settle() {
        val focus = _state.value.focus ?: return
        if (System.currentTimeMillis() < focus.endsAt) return
        update { s ->
            s.copy(
                tasks = s.tasks.map { if (it.id == focus.taskId) it.copy(done = true) else it },
                focus = null,
            )
        }
    }

    private inline fun update(change: (AppState) -> AppState) {
        val before = _state.value
        val changed = change(before)
        if (changed == before) return
        val next = withSummits(prune(changed))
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
        return s.copy(tasks = s.tasks.filter { it.date >= cutoff })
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
            (0 until arr.length()).map { i ->
                val t = arr.getJSONObject(i)
                Task(
                    id = t.getLong("id"),
                    title = t.getString("title"),
                    weight = Weight.fromUnits(t.optInt("weight", 2)),
                    date = t.getString("date"),
                    done = t.optBoolean("done"),
                )
            }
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
                focusMinutes = it.optInt("focusMinutes", 25),
                dailyCap = it.optInt("dailyCap", MAX_TASKS_PER_DAY),
                desktopWallpaper = it.optBoolean("desktopWallpaper"),
                lockScreen = it.optBoolean("lockScreen"),
                widgetTheme = widgetTheme(it),
                widgetCustom = widgetCustom(it),
                widgetOpacity = it.optInt("widgetOpacity", plain.widgetOpacity),
                dismissedUpdate = it.optString("dismissedUpdate"),
            )
        } ?: Settings()
        AppState(tasks, settings, summits, focus)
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
                })
            }
        })
        put("summits", JSONArray(s.summits.sorted()))
        put("settings", JSONObject().apply {
            put("theme", s.settings.theme.name)
            put("light", s.settings.light.name)
            put("focusMinutes", s.settings.focusMinutes)
            put("dailyCap", s.settings.dailyCap)
            put("desktopWallpaper", s.settings.desktopWallpaper)
            put("lockScreen", s.settings.lockScreen)
            put("widgetTheme", s.settings.widgetTheme.name)
            put("widgetColor", s.settings.widgetCustom.background)
            put("widgetText", s.settings.widgetCustom.text)
            put("widgetCircle", s.settings.widgetCustom.circle)
            // For the Mac widget, which reads this file: its background, text and circles at every hour.
            put("widgetHours", JSONArray((0..23).map { hour -> s.settings.widgetPalette(hour).run { JSONArray(listOf(background, text, circle)) } }))
            put("widgetOpacity", s.settings.widgetOpacity)
            put("dismissedUpdate", s.settings.dismissedUpdate)
        })
        s.focus?.let { f ->
            put("focus", JSONObject().apply {
                put("taskId", f.taskId); put("startedAt", f.startedAt); put("endsAt", f.endsAt)
            })
        }
    }
}
