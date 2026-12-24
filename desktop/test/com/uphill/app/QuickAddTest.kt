package com.uphill.app

import com.uphill.app.data.Plan
import com.uphill.app.data.describe
import com.uphill.app.data.readPlan
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickAddTest {
    private val now = LocalDateTime.of(2026, 12, 24, 10, 0)
    private val today = now.toLocalDate()

    @Test fun understandsTheExamples() {
        val lines = File("../tools/quick-add.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertEquals(true, lines.size > 50)
        fun text(plan: Plan?) = plan?.run { listOf(title, "$day", if (time < 0) "-" else "%02d:%02d".format(time / 60, time % 60), if (days == 0) "-" else "$days").joinToString(" | ") }
        val wrong = lines.mapNotNull { line ->
            val typed = line.substringBefore(" | ")
            val wanted = line.substringAfter(" | ", "").ifEmpty { null }
            val got = text(readPlan(typed, today, now))
            if (got == wanted) null else "$typed: wanted $wanted, got $got"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun usesTheOpenList() {
        val tomorrow = today.plusDays(1)
        assertEquals(Plan("Gym", tomorrow, 18 * 60), readPlan("gym 6pm", tomorrow, now))
        assertEquals("nine in the morning, as that is still to come", Plan("Gym", tomorrow, 9 * 60), readPlan("gym at 9", tomorrow, now))
        assertEquals(Plan("Gym", tomorrow, -1, 127), readPlan("gym every day", tomorrow, now))
        assertEquals(Plan("Gym", today), readPlan("gym today", tomorrow, now))
    }

    @Test fun saysWhatItUnderstood() {
        fun say(text: String) = readPlan(text, today, now)!!.describe(today)
        assertEquals("Tomorrow \u00B7 6:00 PM", say("Gym tomorrow 6pm"))
        assertEquals("Mon from Dec 28", say("Gym every monday"))
        assertEquals("Every day from tomorrow \u00B7 7:00 AM", say("Gym daily 7am"))
        assertEquals("Fri, Jan 1", say("Gym next friday"))
        assertEquals(LocalDate.of(2026, 12, 24), today)
    }
}
