package com.uphill.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.uphill.app.data.AppState
import com.uphill.app.data.FocusSession
import com.uphill.app.data.Reminders
import com.uphill.app.data.Repeat
import com.uphill.app.data.Settings
import com.uphill.app.data.SyncDoc
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.data.bestStreak
import com.uphill.app.data.durationText
import com.uphill.app.data.focusByDay
import com.uphill.app.data.merge
import com.uphill.app.data.parseTime
import com.uphill.app.data.timeText
import com.uphill.app.data.withRepeats
import com.uphill.app.ui.App
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneOffset
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private val DAY = LocalDate.of(2026, 1, 5)

class ReminderTest {
    @get:Rule val rule = createComposeRule()

    private fun task(id: Long, title: String, time: Int = -1, day: LocalDate = DAY, done: Boolean = false) = Task(id, title, Weight.LIGHT, "$day", done, time = time)

    @Test fun readsTimes() {
        mapOf(
            "7:30 pm" to 1170, "7pm" to 1140, "19:30" to 1170, "7.30" to 450, "12am" to 0, "12 pm" to 720, "0:05" to 5, "23:59" to 1439, " 9 A.M. " to 540,
        ).forEach { (text, minutes) -> assertEquals(text, minutes, parseTime(text)) }
        listOf("", "24:00", "13pm", "0am", "7:60", "soon", "7:3", "123").forEach { assertNull(it, parseTime(it)) }
        (0..1439).forEach { assertEquals(it, parseTime(timeText(it))) }
    }

    @Test fun remindsOnceAndOnlyOfWhatIsOpen() {
        val state = AppState(
            listOf(task(1, "Gym", 540), task(2, "Read", 540, done = true), task(3, "Later", 600, DAY.plusDays(1)), task(4, "Any time")),
            settings = Settings(eveningNudge = 20),
        )
        val nine = DAY.atTime(9, 0)
        assertEquals(listOf("Gym"), Reminders.between(state, nine.minusMinutes(1), nine).map { it.title })
        assertEquals("not again", emptyList<Any>(), Reminders.between(state, nine, nine.plusMinutes(1)))
        assertEquals(listOf("2 tasks from the top"), Reminders.between(state, nine, DAY.atTime(23, 59)).map { it.title })
        assertEquals("over midnight", listOf("Later", "One task from the top"), Reminders.between(state, DAY.atTime(22, 0), DAY.plusDays(1).atTime(22, 0)).map { it.title })
        assertEquals(DAY.atTime(20, 0), Reminders.next(state, nine))
        val done = state.copy(tasks = state.tasks.map { it.copy(done = true) })
        assertNull("a finished day is left alone", Reminders.next(done, nine.minusHours(1)))
    }

    @Test fun repeatsKeepTheirTime() {
        val id = 1_790_000_000_000_000L
        val state = AppState(listOf(task(id, "Gym", 540)), repeats = listOf(Repeat(id, "Gym", Weight.LIGHT, Repeat.EVERY_DAY, "${DAY.plusDays(1)}", 1, time = 540)))
            .withRepeats(DAY)
        assertEquals(7, state.tasks.count { it.time == 540 })
    }

    @Test fun syncsTimesAndFocus() {
        val plain = SyncDoc.of(AppState(listOf(task(1, "Gym")))).encode()
        assertTrue("files without the new things stay as they were", "time\"" !in plain && "focused" !in plain)
        val here = AppState(listOf(task(1, "Gym")), focused = mapOf(1000L to 25))
        val there = here.copy(tasks = listOf(task(1, "Gym", 540).copy(changedAt = 9)), focused = mapOf(1000L to 20, 2000L to 10))
        val merged = here.merge(SyncDoc.decode(SyncDoc.of(there).encode())!!)
        assertEquals(540, merged.tasks.single().time)
        assertEquals(mapOf(1000L to 25, 2000L to 10), merged.focused)
        assertEquals(merged.focused, there.merge(SyncDoc.of(here)).focused)
    }

    @Test fun countsFocusAndStreaks() {
        val now = System.currentTimeMillis()
        val task = task(1, "Gym", day = LocalDate.now())
        val before = AppState(listOf(task), focus = FocusSession(1, now - 10 * 60_000 - 500, now + 60_000))
        assertEquals("cut short", listOf(10), TaskStore.stamp(before, before.copy(focus = null)).focused.values.toList())
        val zone = ZoneOffset.UTC
        val at = DAY.atTime(23, 0).toInstant(zone).toEpochMilli()
        assertEquals(mapOf(DAY to 40), AppState(focused = mapOf(at to 25, at + 60_000 to 15)).focusByDay(zone))
        assertEquals(3, AppState(summits = setOf("2026-01-31", "2026-02-01", "2026-02-02", "2026-02-05", "2025-12-01")).bestStreak())
        assertEquals(0, AppState().bestStreak())
        assertEquals(listOf("45 min", "1 h", "2 h 5 min"), listOf(45, 60, 125).map(::durationText))
    }

    @Test fun setsAReminderAndShowsClimbs() {
        val folder = Files.createTempDirectory("uphill").toFile()
        TaskStore.init(folder) // or already by another test, which is as good
        TaskStore.state.value.tasks.forEach { TaskStore.delete(it.id) }
        val today = LocalDate.now()
        val first = today.withDayOfMonth(1)
        val summits = (0L until today.dayOfMonth - 1L).filter { it % 4 != 2L }.map { "${first.plusDays(it)}" }.toSet()
        TaskStore.add("Read 10 pages", Weight.LIGHT)
        TaskStore.add("Water the plants", Weight.LIGHT)
        fun plants(s: AppState) = s.tasks.first { it.title == "Water the plants" }
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            UphillTheme(state.settings.theme, desktop = true) {
                App(state.copy(summits = summits, focused = mapOf(System.currentTimeMillis() - 1000 to 25)), "test", allowTwoPane = true)
            }
        }
        rule.onAllNodesWithContentDescription("More")[TaskStore.state.value.listOn(today).indexOf(plants(TaskStore.state.value))].performClick()
        rule.onNodeWithText("Other").performClick()
        rule.onNodeWithContentDescription("Reminder time").performTextInput("7:30 pm")
        rule.waitForIdle()
        assertEquals(1170, plants(TaskStore.state.value).time)
        rule.onNodeWithText("Light \u00B7 7:30 PM").assertExists()
        rule.onNodeWithText("Other").performClick()
        rule.onNodeWithContentDescription("Reminder time").performTextInput("8pm")
        rule.waitForIdle()
        assertEquals("replaces the old one", 1200, plants(TaskStore.state.value).time)
        save("reminder")
        rule.onNodeWithText("Climbs").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("best streak").assertExists()
        save("climbs")
        TaskStore.save()
        val file = File(folder, "uphill.json")
        if (file.exists()) assertEquals("saved", 1200, plants(TaskStore.decode(file)!!).time)
        TaskStore.state.value.tasks.forEach { TaskStore.delete(it.id) }
    }

    private fun save(name: String) = ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", File("build/$name.png").apply { parentFile.mkdirs() })
}
