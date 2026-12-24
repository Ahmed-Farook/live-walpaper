package com.uphill.app.data

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import org.json.JSONObject

/**
 * A task that comes back on some days of the week. Its tasks are made a few days ahead, with ids every
 * device works out for itself, so that two devices making the same one end up with one.
 */
data class Repeat(
    /** The task it was made from. */
    val id: Long,
    val title: String,
    val weight: Weight,
    /** Monday is 1, Tuesday 2, Wednesday 4 and so on. 0 once stopped, which is kept so that other devices stop too. */
    val days: Int,
    /** The first day it decides about. Earlier ones stay as they are. */
    val from: String,
    val changedAt: Long = 0,
    /** As in [Task.time]. */
    val time: Int = -1,
    /** What each of its tasks starts with, and as in [Task.notedAt]. */
    val note: String = "",
    val steps: List<Step> = emptyList(),
    val notedAt: Long = 0,
) {
    fun on(day: LocalDate) = days and bit(day) != 0

    // Half a day away from the task it was made from, whose own id might otherwise be one of these.
    private val part get() = (id + DAY / 2) % DAY

    fun idOn(day: LocalDate) = day.toEpochDay() * DAY + part

    /** Two days back, so that it comes before anything the user adds for that day, even the evening before. */
    fun rankOn(day: LocalDate) = idOn(day.minusDays(2))

    fun made(task: Task) = task.id == id || task.id % DAY == part

    companion object {
        const val EVERY_DAY = 127
        /** Ids are microseconds, and so is this. */
        private const val DAY = 24 * 3600 * 1_000_000L

        fun bit(day: LocalDate) = 1 shl day.dayOfWeek.ordinal

        fun describe(days: Int): String = when (days) {
            0 -> "Doesn't repeat"
            EVERY_DAY -> "Every day"
            31 -> "Weekdays"
            96 -> "Weekends"
            else -> java.time.DayOfWeek.entries.filter { days and (1 shl it.ordinal) != 0 }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) }
        }
    }
}

/** How many days, today included, already have their repeating tasks. The Mac widget needs them while Uphill is closed. */
private const val AHEAD = 7L

/** What repeats [task], or used to. */
fun AppState.repeatOf(task: Task): Repeat? = repeats.firstOrNull { it.made(task) }

/** Makes the coming days match what repeats. Doing it again changes nothing. */
internal fun AppState.withRepeats(today: LocalDate): AppState {
    if (repeats.isEmpty()) return this
    val key = today.toString()
    val kept = tasks.mapNotNull { t ->
        val r = if (t.done || t.date <= key) null else repeats.firstOrNull { it.id != t.id && it.made(t) && t.date >= it.from }
        if (r == null) t else if (r.on(LocalDate.parse(t.date))) t.copy(title = r.title, weight = r.weight, time = r.time, note = r.note, steps = r.steps) else null
    }
    val there = kept.mapTo(HashSet()) { it.id }
    val new = (0 until AHEAD).map(today::plusDays).flatMap { day ->
        repeats.filter { it.on(day) && day.toString() >= it.from && it.idOn(day) !in there && it.idOn(day) !in gone }
            // Not stamped with a time: a device that makes it later must not undo a tick made in between.
            .map { Task(it.idOn(day), it.title, it.weight, day.toString(), time = it.time, rank = it.rankOn(day), note = it.note, steps = it.steps) }
    }
    return if (new.isEmpty() && kept == tasks) this else copy(tasks = kept + new)
}

internal fun readRepeat(r: JSONObject) = Repeat(
    id = r.getLong("id"),
    title = r.getString("title"),
    weight = Weight.fromUnits(r.optInt("weight", 2)),
    days = r.getInt("days") and Repeat.EVERY_DAY,
    from = LocalDate.parse(r.getString("from")).toString(),
    changedAt = r.optLong("changedAt"),
    time = r.optInt("time", -1),
    note = r.optString("note"),
    steps = readSteps(r),
    notedAt = r.optLong("notedAt"),
)

/** Always the same text for the same repeat. */
internal fun Repeat.encode() =
    """{"id":$id,"title":${JSONObject.quote(title)},"weight":${weight.units},"days":$days,"from":"$from","changedAt":$changedAt${timeField(time)}${noteFields(note, steps, notedAt)}}"""

internal fun noteFields(note: String, steps: List<Step>, at: Long): String =
    (if (note.isEmpty()) "" else ",\"note\":" + JSONObject.quote(note)) +
        (if (steps.isEmpty()) "" else ",\"steps\":[" + steps.joinToString(",") { """{"text":${JSONObject.quote(it.text)},"done":${it.done}}""" } + "]") +
        if (at > 0) ",\"notedAt\":$at" else ""

internal fun readSteps(json: JSONObject): List<Step> =
    json.optJSONArray("steps")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Step(it.optString("text"), it.optBoolean("done")) } } ?: emptyList()

/** Decides between two versions noted at the same time, the same way on every device. */
internal fun stepsKey(steps: List<Step>) = steps.joinToString("") { (if (it.done) "1" else "0") + it.text + "\n" }

/** Left out when there is none, so that files stay as they were. */
internal fun timeField(time: Int) = if (time < 0) "" else ",\"time\":$time"
