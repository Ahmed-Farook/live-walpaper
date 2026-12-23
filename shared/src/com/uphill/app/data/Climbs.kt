package com.uphill.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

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
