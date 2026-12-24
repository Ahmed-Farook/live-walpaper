package com.uphill.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.LightMode
import com.uphill.app.data.Scene
import com.uphill.app.data.Settings
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.data.week
import com.uphill.app.data.weekToShow
import com.uphill.app.data.weekText
import com.uphill.app.platform.savePicture
import com.uphill.app.ui.App
import com.uphill.app.ui.UphillTheme
import com.uphill.app.ui.WeekPicture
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

class WeekTest {
    @get:Rule val rule = createComposeRule()

    private val monday = LocalDate.of(2026, 12, 21)
    private fun task(id: Long, day: LocalDate, done: Boolean, weight: Weight = Weight.MEDIUM) = Task(id, "Task $id", weight, "$day", done)
    private fun at(day: LocalDate) = day.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    /** A light task on Monday, two done on Tuesday, a heavy one left on Wednesday, and one planned for Thursday. */
    private val state = AppState(
        tasks = listOf(
            task(1, monday, true, Weight.LIGHT), task(2, monday.plusDays(1), true), task(3, monday.plusDays(1), true),
            task(4, monday.plusDays(2), false, Weight.HEAVY), task(5, monday.plusDays(3), false), task(6, monday.minusDays(1), true),
        ),
        summits = setOf("$monday", "${monday.plusDays(1)}", "${monday.minusDays(1)}"),
        focused = mapOf(at(monday) to 25, at(monday.plusDays(1)) to 50, at(monday.minusDays(1)) to 100),
    )

    @Test fun addsUpAWeek() {
        val week = state.week(monday.plusDays(2), today = monday.plusDays(2), ZoneOffset.UTC)
        assertEquals(monday, week.start)
        assertEquals(setOf(monday, monday.plusDays(1)), week.finished)
        assertEquals(3, week.tasksDone)
        assertEquals("what is still to come doesn't count against it", 5f / 8, week.share, 1e-5f)
        assertEquals(75, week.focus)
        assertEquals(monday.plusDays(1), week.best)
        assertNull(AppState().week(monday, monday).best)
        assertEquals("Dec 21 \u2013 27", weekText(monday))
        assertEquals("Dec 28 \u2013 Jan 3", weekText(monday.plusDays(7)))
    }

    @Test fun comesUpOnceAWeek() {
        val sunday = monday.plusDays(6)
        assertNull(state.weekToShow(monday.plusDays(5), evening = true))
        assertNull("the week isn't over", state.weekToShow(sunday, evening = false))
        assertEquals(monday, state.weekToShow(sunday, evening = true)!!.start)
        assertEquals("still there on Monday", monday, state.weekToShow(sunday.plusDays(1), evening = false)!!.start)
        assertNull(state.weekToShow(sunday.plusDays(2), evening = true))
        val seen = state.copy(settings = Settings(seenWeek = "$monday"))
        assertNull(seen.weekToShow(sunday, evening = true))
        assertNull("nothing to look back on", AppState().weekToShow(sunday, evening = true))
    }

    @Test fun drawsThePicture() {
        val looks = Scene.entries.map { it to LightMode.LAMP } + (Scene.CITY to LightMode.CLOCK)
        val busy = state.copy(
            summits = (0L..4L).map { "${monday.plusDays(it)}" }.toSet(),
            tasks = (0L..6L).flatMap { d -> (1L..4L).map { task(d * 10 + it, monday.plusDays(d), done = d < 5 || it < 3) } },
            focused = mapOf(at(monday) to 645),
        )
        rule.setContent {
            Column {
                looks.chunked(4).forEach { row ->
                    Row {
                        row.forEach { (scene, light) ->
                            val s = busy.copy(settings = Settings(scene = scene, light = light))
                            Box(Modifier.width(240.dp)) { WeekPicture(s, s.week(monday, monday.plusDays(6))) }
                        }
                    }
                }
            }
        }
        val picture = rule.onRoot().captureToImage()
        assertTrue(picture.height >= 300)
        assertTrue(savePicture(picture, File("build/weeks.png").apply { parentFile.mkdirs() }))
    }

    @Test fun opensInTheApp() {
        TaskStore.init(Files.createTempDirectory("uphill-week").toFile())
        TaskStore.add("Water the plants", Weight.MEDIUM)
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            UphillTheme(state.settings.theme, desktop = true) { App(state, "test", allowTwoPane = true) }
        }
        rule.onNodeWithText("Climbs").performClick()
        rule.onNodeWithText("This week").assertExists()
        rule.onNodeWithText("Look back").assertDoesNotExist()
        rule.runOnIdle { TaskStore.toggle(TaskStore.state.value.tasks.first().id) }
        rule.onNodeWithText("Look back").performClick()
        rule.onNodeWithText("Save picture").assertExists()
        ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", File("build/week-app.png"))
        rule.onNodeWithText("Close").performScrollTo().performClick()
        rule.onNodeWithText("Look back").assertExists()
    }
}
