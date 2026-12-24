package com.uphill.app.data

import java.time.LocalDate

/** How hard a task pushes the boulder: a light task nudges it, a heavy one heaves it. */
enum class Weight(val units: Int, val label: String) {
    LIGHT(1, "Light"),
    MEDIUM(2, "Medium"),
    HEAVY(3, "Heavy");

    companion object {
        fun fromUnits(units: Int) = entries.firstOrNull { it.units == units } ?: MEDIUM
    }
}

/** One small part of a task. */
data class Step(val text: String, val done: Boolean = false)

data class Task(
    val id: Long,
    val title: String,
    val weight: Weight,
    /** The day the task belongs to, ISO yyyy-MM-dd. A new day starts empty without any midnight job. */
    val date: String,
    val done: Boolean = false,
    /** When its name, day, weight, time or place last changed, and when it was last ticked or unticked. Syncing keeps the later one. */
    val changedAt: Long = 0,
    val tickedAt: Long = 0,
    /** When to remind of it, in minutes since midnight; -1 for never. */
    val time: Int = -1,
    /** Its place in the day's list once the user has moved it. Until then that is the order of creation, which [id] tells. */
    val rank: Long = 0,
    val note: String = "",
    val steps: List<Step> = emptyList(),
    /** When its note or steps last changed. Apart from [changedAt], as versions before 1.13 don't know them. */
    val notedAt: Long = 0,
) {
    val place: Long get() = if (rank > 0) rank else id

    /** How much of it is behind the climber, 0..1. Its steps take it nearly there; ticking it does the rest. */
    val share: Float get() = if (done) 1f else if (steps.isEmpty()) 0f else ALMOST * steps.count { it.done } / steps.size

    companion object { const val ALMOST = 0.9f }
}

/** A running focus timer on one task. The task is completed when the timer runs out. */
data class FocusSession(
    val taskId: Long,
    val startedAt: Long,
    val endsAt: Long,
) {
    fun fraction(now: Long): Float =
        ((now - startedAt).toFloat() / (endsAt - startedAt).coerceAtLeast(1)).coerceIn(0f, 1f)
}

/** Where the climb takes place. New ones go last: when two devices disagree, syncing prefers the later one, and versions that don't know it give in. */
enum class Scene(val label: String) { MOUNTAIN("Mountain"), SNOW("Snow"), DESERT("Desert"), FOREST("Forest"), OCEAN("Ocean"), CITY("City"), AUTUMN("Autumn") }

/** How the scene is lit: a fixed warm lamp like a paper lightbox, or light that follows the clock. */
enum class LightMode { LAMP, CLOCK }

/** The colours of the app itself: the system's choice, or always one of the two. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val light: LightMode = LightMode.LAMP,
    val scene: Scene = Scene.MOUNTAIN,
    val focusMinutes: Int = 25,
    val dailyCap: Int = MAX_TASKS_PER_DAY,
    /** Computers only: show the live scene behind the desktop icons. Android asks the system instead. */
    val desktopWallpaper: Boolean = false,
    /** Mac only: also keep a still of the scene as the system wallpaper, which the lock screen shows. */
    val lockScreen: Boolean = false,
    /** The widget's colours: a time of day, or [widgetCustom]. How solid it is, in percent, counts on Android only. */
    val widgetTheme: WidgetTheme = WidgetTheme.AUTO,
    val widgetCustom: WidgetPalette = WidgetTheme.LAMP,
    val widgetOpacity: Int = 100,
    /** The version whose update banner was closed; only a newer one shows it again. */
    val dismissedUpdate: String = "",
    /** The hour for one reminder of an unfinished day, on this device only; 0 for none. */
    val eveningNudge: Int = 0,
    /** Computers only: which keys open the small "Add a task" bar from any other app, as numbered there; 0 for none. */
    val quickKeys: Int = 0,
    /** The Monday of the last week whose look back was opened or waved away on this device. */
    val seenWeek: String = "",
)

data class AppState(
    val tasks: List<Task> = emptyList(),
    val settings: Settings = Settings(),
    /** Days on which every task was finished: each leaves a cairn on the horizon. */
    val summits: Set<String> = emptySet(),
    val focus: FocusSession? = null,
    /** Deleted tasks and when, so that syncing doesn't bring them back. */
    val gone: Map<Long, Long> = emptyMap(),
    /** When the settings that all devices share, the scene, its light and the daily cap, last changed. */
    val settingsAt: Long = 0,
    /** What comes back by itself, and on which days of the week. */
    val repeats: List<Repeat> = emptyList(),
    /** Focus sessions, finished or cut short: when each began and how many minutes it lasted. */
    val focused: Map<Long, Int> = emptyMap(),
) {
    fun tasksOn(day: LocalDate): List<Task> {
        val key = day.toString()
        return tasks.filter { it.date == key }.sortedWith(compareBy({ it.place }, { it.id }))
    }

    /** The day's tasks as every list shows them: what is left to do first, then what is done. */
    fun listOn(day: LocalDate): List<Task> = tasksOn(day).sortedBy { it.done }

    /** What is planned for after [day], without the days a repeating task comes back on. */
    fun later(day: LocalDate): List<Task> {
        val key = day.toString()
        return tasks.filter { t -> t.date > key && repeats.none { it.id != t.id && it.made(t) } }.sortedWith(compareBy({ it.date }, { it.done }, { it.place }))
    }

    /** Unfinished tasks from earlier days, offered for carrying over to today. Repeating ones come back anyway. */
    fun leftovers(today: LocalDate): List<Task> {
        val key = today.toString()
        return tasks.filter { !it.done && it.date < key && repeatOf(it) == null }
    }

    /** Consecutive summit days, ending today, or yesterday if today isn't finished yet. */
    fun streak(today: LocalDate): Int {
        var day = if (today.toString() in summits) today else today.minusDays(1)
        var count = 0
        while (day.toString() in summits) {
            count++
            day = day.minusDays(1)
        }
        return count
    }
}

const val MAX_STEPS = 10
const val MAX_STEP_LENGTH = 120
const val MAX_NOTE_LENGTH = 1000

/** The cap until the user picks another. */
const val MAX_TASKS_PER_DAY = 5

/** A day can hold more than this, but Settings says why it may not be a good idea. */
const val COMFORTABLE_TASKS_PER_DAY = 10
