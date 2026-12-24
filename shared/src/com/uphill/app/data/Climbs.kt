package com.uphill.app.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Minutes of focus on each day, from the sessions in [AppState.focused]. */
fun AppState.focusByDay(zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, Int> =
    focused.entries.groupBy({ Instant.ofEpochMilli(it.key).atZone(zone).toLocalDate() }, { it.value }).mapValues { it.value.sum() }

/** The longest run of finished days there has been. */
fun AppState.bestStreak(): Int {
    var best = 0
    var run = 0
    var last: LocalDate? = null
    for (day in summits.map(LocalDate::parse).sorted()) {
        run = if (last?.plusDays(1) == day) run + 1 else 1
        best = maxOf(best, run)
        last = day
    }
    return best
}

/** 45 min, 1 h, 2 h 5 min. */
fun durationText(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}
/** What one week, Monday to Sunday, came to. */
data class Week(
    val start: LocalDate,
    /** The days on which every task was finished. */
    val finished: Set<LocalDate>,
    val tasksDone: Int,
    /** How much of what was planned got done, 0..1, the heavier tasks counting more. */
    val share: Float,
    val focus: Int,
    /** The day with the most done, or null if nothing was. */
    val best: LocalDate?,
) {
    val end: LocalDate get() = start.plusDays(6)
}

fun weekStart(day: LocalDate): LocalDate = day.minusDays(day.dayOfWeek.ordinal.toLong())

/** The week that [day] is in, as far as it has come by [today]. */
fun AppState.week(day: LocalDate, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Week {
    val start = weekStart(day)
    val days = (0L..6L).map(start::plusDays).filter { it <= today }
    val tasks = days.associateWith { tasksOn(it) }
    val focus = focusByDay(zone)
    fun done(on: LocalDate) = tasks.getValue(on).filter { it.done }.sumOf { it.weight.units }
    val planned = tasks.values.flatten().sumOf { it.weight.units }
    return Week(
        start,
        finished = days.filter { "$it" in summits }.toSet(),
        tasksDone = tasks.values.flatten().count { it.done },
        share = if (planned == 0) 0f else days.sumOf(::done).toFloat() / planned,
        focus = days.sumOf { focus[it] ?: 0 },
        best = days.filter { done(it) > 0 }.maxWithOrNull(compareBy({ done(it) }, { focus[it] ?: 0 }, { -it.toEpochDay() })),
    )
}

/** The week to look back on now: from Sunday evening until Monday is over, once, and only if something got done. */
fun AppState.weekToShow(today: LocalDate, evening: Boolean): Week? {
    val day = when (today.dayOfWeek) {
        DayOfWeek.SUNDAY -> if (evening) today else return null
        DayOfWeek.MONDAY -> today.minusDays(1)
        else -> return null
    }
    return week(day, today).takeIf { it.tasksDone > 0 && settings.seenWeek < "${it.start}" }
}

/** Dec 21 – 27, or Dec 28 – Jan 3. */
fun weekText(start: LocalDate): String {
    val end = start.plusDays(6)
    val full = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
    return start.format(full) + " \u2013 " + if (end.month == start.month) "${end.dayOfMonth}" else end.format(full)
}
