package com.uphill.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.uphill.app.data.CalendarEvent
import com.uphill.app.data.SyncProblem
import com.uphill.app.data.SyncState
import com.uphill.app.data.ThemeMode
import com.uphill.app.data.eventsPath
import com.uphill.app.data.on
import com.uphill.app.data.readEvents
import com.uphill.app.ui.CalendarGroup
import com.uphill.app.ui.EventList
import com.uphill.app.ui.P
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.imageio.ImageIO
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CalendarTest {
    @get:Rule val rule = createComposeRule()

    private val india = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.parse("2026-12-24")
    private val events = JSONObject(File("../tools/calendar.json").readText())
    private fun at(time: String) = day.atTime(LocalTime.parse(time)).atZone(india).toInstant().toEpochMilli()

    @Test fun showsWhatGoogleSays() {
        val read = readEvents(events.getJSONObject("answer").toString())
        val days = events.getJSONObject("days")
        for (key in days.keys()) {
            val date = LocalDate.parse(key)
            assertEquals(key, days.getJSONArray(key).toList(), read.on(date, india).map { "${it.timeOn(date, india)} | ${it.title}" })
        }
        assertEquals(emptyList<CalendarEvent>(), readEvents("{}"))
    }

    @Test fun daysHoldWhereverTheUserIs() {
        val holiday = readEvents("""{"items":[{"summary":"Holiday","start":{"date":"2026-12-24"},"end":{"date":"2026-12-25"}}]}""")
        for (zone in listOf("Pacific/Honolulu", "UTC", "Pacific/Kiritimati").map(ZoneId::of)) {
            assertEquals(1, holiday.on(day, zone).size)
            assertEquals(0, holiday.on(day.plusDays(1), zone).size + holiday.on(day.minusDays(1), zone).size)
        }
    }

    @Test fun asksForTitlesAndTimesOnly() {
        val path = eventsPath(day, india)
        assertTrue(path, "timeMin=2026-12-23T04:30:00Z&timeMax=2026-12-26T08:30:00Z" in path)
        listOf("description", "location", "email", "hangoutLink").forEach { assertTrue(it, it !in path) }
    }

    @Test fun homeKeepsItShort() {
        fun event(title: String, from: String, to: String) = CalendarEvent(title, at(from), at(to), false)
        val list = listOf(
            CalendarEvent("Parents visiting", day.toEpochDay(), day.toEpochDay() + 1, true), event("Breakfast with Sam", "08:00", "09:00"),
            event("Design review with the whole team and two guests from the other office", "09:30", "10:30"), event("Dentist", "11:00", "11:30"), event("Call the bank", "12:00", "12:10"),
        )
        rule.setContent {
            UphillTheme(ThemeMode.LIGHT, desktop = false) {
                Column(Modifier.width(380.dp).background(P.bg)) {
                    EventList(list, day, at("10:00"), india)
                    EventList(list.filter { !it.allDay }, day, at("20:00"), india)
                    EventList(emptyList(), day, at("20:00"), india)
                    CalendarGroup(SyncState(), {}, {}, {})
                    CalendarGroup(SyncState(on = true, account = "me@example.com", problem = SyncProblem.OFFLINE), {}, {}, {})
                }
            }
        }
        rule.onNodeWithText("Now", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Breakfast with Sam", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Nothing more on your calendar today").assertExists()
        ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", File("build/calendar.png"))
        rule.onNodeWithText("Show all 5").performClick()
        rule.onNodeWithText("Breakfast with Sam", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Show less").assertExists()
    }
}
