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
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextReplacement
import com.uphill.app.data.AppState
import com.uphill.app.data.Repeat
import com.uphill.app.data.Scene
import com.uphill.app.data.Settings
import com.uphill.app.data.SyncDoc
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.data.merge
import com.uphill.app.data.withRepeats
import com.uphill.app.ui.App
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class OrderTest {
    @get:Rule val rule = createComposeRule()

    private val today get() = LocalDate.now()
    private fun names() = TaskStore.state.value.listOn(today).map { it.title }
    private fun id(title: String) = TaskStore.state.value.tasks.first { it.title == title }.id
    private fun open() {
        TaskStore.init(Files.createTempDirectory("uphill").toFile())
        TaskStore.state.value.tasks.forEach { TaskStore.delete(it.id) }
        listOf("One", "Two", "Three", "Four").forEach { TaskStore.add(it, Weight.LIGHT) }
    }
    private fun show() = rule.setContent {
        val state by TaskStore.state.collectAsState()
        UphillTheme(state.settings.theme, desktop = true) { App(state, "test", allowTwoPane = true) }
    }
    private fun save(name: String) = ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", File("build/$name.png"))

    @Test fun dragsIntoPlace() {
        open(); show()
        fun drag(title: String, rows: Float, let: Boolean = true) = rule.onNodeWithText(title).performMouseInput {
            moveTo(center); press()
            repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, rows * 60f / 20)) ; advanceEventTime(16) }
            if (let) release()
        }
        drag("One", 2f, let = false); rule.waitForIdle(); save("drag")
        assertEquals("not before it is let go", listOf("One", "Two", "Three", "Four"), names())
        rule.onNodeWithText("One").performMouseInput { release() }
        rule.waitForIdle()
        assertEquals(listOf("Two", "Three", "One", "Four"), names())
        drag("Four", -4f); rule.waitForIdle()
        assertEquals(listOf("Four", "Two", "Three", "One"), names())
        assertTrue("dragging ticks nothing", TaskStore.state.value.tasks.none { it.done })
        drag("One", -0.4f); rule.waitForIdle()
        assertEquals("not far enough", listOf("Four", "Two", "Three", "One"), names())
        drag("One", -0.6f); rule.waitForIdle()
        assertEquals("half covered is enough", listOf("Four", "Two", "One", "Three"), names())
        drag("One", 0.6f); rule.waitForIdle()
        rule.onNodeWithText("Two").performClick() // and a click still does
        rule.waitForIdle()
        assertEquals(listOf("Four", "Three", "One", "Two"), names())
    }

    @Test fun renames() {
        open(); TaskStore.setRepeat(id("One"), Repeat.EVERY_DAY); show()
        rule.onAllNodesWithContentDescription("More")[0].performClick()
        rule.waitForIdle(); save("rename")
        rule.onNodeWithContentDescription("Task name").performMouseInput {
            moveTo(centerLeft); press(); repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(3f, 8f)); advanceEventTime(16) }; release()
        }
        rule.waitForIdle()
        assertEquals("selecting text drags nothing", listOf("One", "Two", "Three", "Four"), names())
        rule.onNodeWithContentDescription("Task name").performTextReplacement("First")
        rule.onNodeWithContentDescription("Task name").performImeAction()
        rule.waitForIdle()
        assertEquals(listOf("First", "Two", "Three", "Four"), names())
        assertEquals("the ones to come as well", 7, TaskStore.state.value.tasks.count { it.title == "First" })
        rule.onNodeWithContentDescription("Task name").performTextReplacement("  ")
        rule.onAllNodesWithContentDescription("More")[0].performClick()
        rule.waitForIdle()
        assertEquals("an empty name is not one", "First", names()[0])
    }

    @Test fun picksAScene() {
        open(); show()
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithText("Snow").performClick()
        rule.waitForIdle(); save("scene-choice")
        assertEquals(Scene.SNOW, TaskStore.state.value.settings.scene)
    }

    @Test fun connectsClaudeOnScreen() {
        val claude = ClaudeApp(Files.createTempDirectory("claude").toFile())
        rule.setContent { UphillTheme(com.uphill.app.data.ThemeMode.DARK, desktop = true) { androidx.compose.foundation.layout.Column { AssistantSettings(claude, "/A/Uphill") } } }
        rule.onNodeWithText("Connect Claude app").performClick()
        rule.waitForIdle(); save("assistant-settings")
        assertTrue(claude.connected("/A/Uphill"))
        rule.onNodeWithText("Disconnect Claude app").performClick()
        rule.waitForIdle()
        assertTrue(!claude.connected("/A/Uphill"))
    }

    @Test fun arrangesAndSyncs() {
        val key = "$today"
        // Two tasks with the same place, as two devices may leave them.
        val base = AppState((1L..4L).map { Task(it + 5_000_000_000_000, "$it", Weight.LIGHT, key, rank = if (it > 2) 5_000_000_000_009 else 0) })
        TaskStore.init(Files.createTempDirectory("uphill").toFile())
        TaskStore.state.value.tasks.forEach { TaskStore.delete(it.id) }
        TaskStore.merge(SyncDoc.of(base))
        fun order(s: AppState) = s.tasksOn(today).joinToString("") { it.title }
        fun turn(to: String) { val s = TaskStore.state.value; TaskStore.arrange(to.map { t -> s.tasks.first { it.title == "$t" }.id }) }
        for (to in listOf("4321", "2143", "1234", "3412")) { turn(to); assertEquals(to, order(TaskStore.state.value)) }
        val other = base.merge(SyncDoc.decode(SyncDoc.of(TaskStore.state.value).encode())!!)
        assertEquals("3412", order(other))
        TaskStore.save()
        // An older version hands the tasks back without their places: they must not be lost here.
        val older = SyncDoc.of(TaskStore.state.value).let { d -> d.copy(tasks = d.tasks.map { it.copy(rank = 0) }, scene = null) }
        assertEquals("3412", order(TaskStore.state.value.merge(older)))
    }

    @Test fun sceneSyncs() {
        val snow = AppState(settings = Settings(scene = Scene.SNOW), settingsAt = 5)
        assertEquals(Scene.SNOW, AppState().merge(SyncDoc.decode(SyncDoc.of(snow).encode())!!).settings.scene)
        val back = snow.copy(settings = Settings(), settingsAt = 6)
        assertEquals("back to the first one too", Scene.MOUNTAIN, snow.merge(SyncDoc.decode(SyncDoc.of(back).encode())!!).settings.scene)
        val older = SyncDoc.of(back).copy(scene = null, dailyCap = 8, settingsAt = 9)
        assertEquals("an older version has no say", Scene.SNOW to 8, snow.merge(older).settings.let { it.scene to it.dailyCap })
        assertTrue("scene" !in SyncDoc.of(AppState()).encode())
    }

    @Test fun renamedRepeatKeepsItsDays() {
        val id = 1_790_000_000_000_000L
        val s = AppState(listOf(Task(id, "Gym", Weight.LIGHT, "$today")), repeats = listOf(Repeat(id, "Gym", Weight.LIGHT, 127, "${today.plusDays(1)}", 1))).withRepeats(today)
        val renamed = s.copy(repeats = s.repeats.map { it.copy(title = "Swim", changedAt = 2) }).withRepeats(today)
        val there = s.merge(SyncDoc.of(renamed)).withRepeats(today)
        assertEquals(6, there.tasks.count { it.title == "Swim" })
    }
}
