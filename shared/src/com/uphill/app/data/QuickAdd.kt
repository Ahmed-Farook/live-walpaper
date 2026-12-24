package com.uphill.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** A line typed as a new task, with the day, time and repeating that it asked for taken out of its name. */
data class Plan(val title: String, val day: LocalDate, val time: Int = -1, val days: Int = 0)

private const val DOW = "mon(?:day)?|tue(?:s|sday)?|wed(?:s|nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?"
private const val MONTH = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"
private const val NAMED = "today|tomorrow|tmrw|tmr"
private const val PART = "morning|afternoon|evening|night"
private const val AMOUNT = "\\d{1,3}|an?|one|two|three|four|five|six|seven"

/** What is looked for, in this order, at the end of the line. [first] ones may also open it: "Tomorrow gym". */
private class Phrase(val kind: String, pattern: String, val first: Boolean = false) {
    val atEnd = Regex("^(.*?)[\\s,]+(?:$pattern)[.,]?$")
    val atStart = Regex("^(?:$pattern)[\\s,]+(.*)$")
}

// website/app/quick.js has the same ones; tools/quick-add.txt checks both.
private val PHRASES = listOf(
    Phrase("clock", "(?:at\\s+|@\\s*)?(\\d{1,2})(?:[:.](\\d{2}))?\\s*([ap])\\.?m\\.?", first = true),
    Phrase("clock", "(?:at\\s+|@\\s*)?(\\d{1,2}):(\\d{2})()", first = true),
    Phrase("clock", "(?:at\\s+|@\\s*)(\\d{1,2})()()", first = true),
    Phrase("noon", "(?:at\\s+)?noon"),
    Phrase("soon", "in\\s+($AMOUNT|half\\s+an)\\s+(m|min|mins|minutes?|h|hrs?|hours?)", first = true),
    Phrase("tonight", "tonight", first = true),
    Phrase("every", "(?:every|each)\\s+($PART)", first = true),
    Phrase("part", "(?:this|in\\s+the)\\s+($PART)"),
    Phrase("part", "(?<=(?:$NAMED|$DOW)\\s)($PART)"),
    Phrase("daily", "(?:every|each)\\s+day", first = true),
    Phrase("daily", "daily|everyday"),
    Phrase("weekdays", "every\\s+weekdays?", first = true),
    Phrase("weekdays", "weekdays"),
    Phrase("weekends", "every\\s+weekends?", first = true),
    Phrase("weekends", "weekends"),
    Phrase("on", "(?:every|each)\\s+((?:$DOW)s?(?:(?:\\s*,\\s*and\\s+|\\s*[,&]\\s*|\\s+and\\s+|\\s+)(?:$DOW)s?)*)", first = true),
    Phrase("named", "($NAMED)", first = true),
    Phrase("next", "next\\s+(week|$DOW)", first = true),
    Phrase("weekday", "(?:on|this)\\s+($DOW)", first = true),
    // Not "sat" and "sun", which end other sentences too.
    Phrase("weekday", "(mon(?:day)?|tue(?:s|sday)?|wed(?:s|nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|saturday|sunday)"),
    Phrase("weekend", "(?:this|on\\s+the|at\\s+the)\\s+weekend"),
    Phrase("ahead", "in\\s+($AMOUNT)\\s+(day|week)s?", first = true),
    Phrase("date", "(?:on\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MONTH)"),
    Phrase("date", "(?:on\\s+)?($MONTH)\\s+(\\d{1,2})(?:st|nd|rd|th)?"),
)

/** A name that would end like this has lost a part of its sentence: "Prepare for", "Gym every other". */
private val CUT = Regex("(?:^|.*\\s)(?:at|by|for|on|in|to|of|the|a|an|and|or|every|each|other|next|last|this|until|till|before|after|from|since|with|about|than|is|[&+,-])$")

private fun weekday(text: String) = DayOfWeek.entries.first { it.name.lowercase().startsWith(text.take(3)) }
private fun amount(text: String) = text.toIntOrNull() ?: (listOf("one", "two", "three", "four", "five", "six", "seven").indexOf(text) + 1).coerceAtLeast(1)
private fun hourOf(part: String) = when (part) { "morning" -> 9; "afternoon" -> 13; "evening" -> 18; else -> 20 }

/**
 * Understands lines such as "Gym tomorrow 6pm" and "Water plants every Monday". Null when nothing in
 * [text] asks for a day or time. [day] is where the task goes if only a time is given.
 */
fun readPlan(text: String, day: LocalDate, now: LocalDateTime = LocalDateTime.now()): Plan? {
    var rest = text.trim().replace(Regex("\\s+"), " ")
    val today = now.toLocalDate()
    var asked: LocalDate? = null
    var days = 0
    /** Minutes since midnight. */
    var time = -1
    /** An hour without AM or PM, below 13. */
    var vague = false

    fun take(kind: String, g: List<String>): Boolean {
        val setsTime = kind in setOf("clock", "noon", "soon", "every", "part")
        if (setsTime && time >= 0) return false
        if (kind !in setOf("clock", "noon", "part") && (asked != null || days != 0)) return false
        when (kind) {
            "clock" -> {
                val h = g[0].toInt()
                val m = g[1].ifEmpty { "0" }.toInt()
                if (m > 59 || h > 23 || g[2].isNotEmpty() && h !in 1..12) return false
                vague = g[2].isEmpty() && h in 1..12 && !g[0].startsWith("0")
                time = (if (g[2].isEmpty()) h else h % 12 + if (g[2] == "p") 12 else 0) * 60 + m
            }
            "noon" -> time = 12 * 60
            "soon" -> {
                val minutes = if (g[0].startsWith("half")) 30 else amount(g[0]) * if (g[1].startsWith("h")) 60 else 1
                val at = now.plusMinutes(minutes.toLong())
                asked = at.toLocalDate()
                time = at.hour * 60 + at.minute
            }
            "tonight" -> { asked = today; if (time < 0) time = 20 * 60 }
            "every" -> { days = Repeat.EVERY_DAY; time = hourOf(g[0]) * 60 }
            "part" -> time = hourOf(g[0]) * 60
            "daily" -> days = Repeat.EVERY_DAY
            "weekdays" -> days = 31
            "weekends" -> days = 96
            "on" -> days = Regex(DOW).findAll(g[0]).fold(0) { bits, d -> bits or (1 shl weekday(d.value).ordinal) }
            "named" -> asked = if (g[0] == "today") today else today.plusDays(1)
            // The one in the week after this one, which starts on a Monday.
            "next" -> asked = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).let { if (g[0] == "week") it else it.with(TemporalAdjusters.nextOrSame(weekday(g[0]))) }
            "weekday" -> asked = today.with(TemporalAdjusters.next(weekday(g[0])))
            "weekend" -> asked = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
            "ahead" -> asked = today.plusDays(amount(g[0]) * if (g[1] == "week") 7L else 1L)
            "date" -> {
                val (number, name) = if (g[0][0].isDigit()) g[0] to g[1] else g[1] to g[0]
                val month = java.time.Month.entries.first { it.name.lowercase().startsWith(name.take(3)) }
                val date = listOf(0, 1).firstNotNullOfOrNull { y -> runCatching { LocalDate.of(today.year + y, month, number.toInt()) }.getOrNull()?.takeIf { it >= today } }
                asked = date ?: return false
            }
        }
        return true
    }

    /** Takes one phrase out of the line, if there is one. */
    fun peel(): Boolean {
        val lower = rest.lowercase(Locale.ENGLISH)
        if (lower.length != rest.length) return false
        for (p in PHRASES) {
            p.atEnd.matchEntire(lower)?.let { m ->
                val left = rest.take(m.groupValues[1].length).trimEnd(' ', ',')
                if (left.isNotEmpty() && !CUT.matches(left.lowercase(Locale.ENGLISH)) && take(p.kind, m.groupValues.drop(2) + listOf("", "", ""))) {
                    rest = left
                    return true
                }
            }
            if (p.first) p.atStart.matchEntire(lower)?.let { m ->
                val left = m.groupValues.last()
                if (left.isNotEmpty() && !Regex("(?:and|or|to|until|till|[&+-])\\s.*").matches(left) && take(p.kind, m.groupValues.drop(1).dropLast(1) + listOf("", "", ""))) {
                    rest = rest.takeLast(left.length)
                    return true
                }
            }
        }
        return false
    }
    while (peel()) { /* until nothing is left to understand */ }
    if (asked == null && days == 0 && time < 0) return null

    val minute = now.hour * 60 + now.minute
    fun gone(on: LocalDate) = on == today && time in 0..minute
    if (vague) {
        // "At 6" is six in the evening, "at 9" nine in the morning, unless that has gone by.
        val first = asked ?: if (days == 0) day else null
        if (time < 7 * 60 || time < 12 * 60 && first != null && gone(first)) time += 12 * 60
    }
    val on = asked ?: when {
        days != 0 -> generateSequence(day) { it.plusDays(1) }.first { days and Repeat.bit(it) != 0 && !gone(it) }
        gone(day) -> day.plusDays(1)
        else -> day
    }
    return Plan(rest.replaceFirstChar { it.uppercase() }, on, time, days)
}

/** What will be done with it, as in "Tomorrow · 6:00 PM". */
fun Plan.describe(today: LocalDate): String {
    val name = dayName(day, today)
    return listOfNotNull(
        if (days == 0) name else Repeat.describe(days) + if (day == today) "" else " from " + if (day == today.plusDays(1)) "tomorrow" else day.format(MONTH_DAY),
        timeText(time).takeIf { time >= 0 },
    ).joinToString(" \u00B7 ")
}

private val MONTH_DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val DATE = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)

/** Today, Tomorrow, or Fri, Jan 1. */
fun dayName(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    else -> day.format(DATE)
}
