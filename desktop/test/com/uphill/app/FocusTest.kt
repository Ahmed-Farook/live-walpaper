package com.uphill.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.ui.App
import com.uphill.app.ui.Navigator
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Which task Focus opens with. */
class FocusTest {
    @get:Rule val rule = createComposeRule()
    /** One store serves all tests here, in the first one's folder. */
    private companion object { val folder: File = Files.createTempDirectory("uphill").toFile() }
    private val focused get() = TaskStore.state.value.run { tasks.firstOrNull { it.id == focus?.taskId }?.title }

    private fun show(phone: Boolean) {
        TaskStore.init(folder)
        TaskStore.stopFocus()
        TaskStore.state.value.tasks.forEach { TaskStore.delete(it.id) }
        TaskStore.setFocusMinutes(25)
        listOf("First", "Second", "Third").forEach { TaskStore.add(it, Weight.MEDIUM) }
        assertEquals(listOf("First", "Second", "Third"), TaskStore.state.value.tasksOn(TaskStore.today()).map { it.title })
        val navigator = Navigator()
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            Box(if (phone) Modifier.requiredSize(412.dp, 740.dp) else Modifier.requiredSize(1000.dp, 740.dp)) {
                UphillTheme(state.settings.theme, desktop = !phone) { App(state, "test", allowTwoPane = !phone, navigator = navigator) }
            }
        }
    }
    private fun play(place: Int) = tap(rule.onAllNodesWithContentDescription("Focus on this task")[place].performScrollTo())
    private fun tab(name: String) = tap(rule.onNodeWithText(name))
    private fun tap(node: SemanticsNodeInteraction) { settle(); node.performClick(); settle() }
    /** The hill never rests during a session, so waiting for the screen to would take forever: its clock is moved by hand. */
    private fun settle() { if (!rule.mainClock.autoAdvance) rule.mainClock.advanceTimeBy(500) }
    private fun start() {
        rule.onNodeWithText("Start 25-minute focus").performScrollTo()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Start 25-minute focus").performClick()
        settle()
    }
    private fun end() {
        rule.onNodeWithText("End session").performSemanticsAction(SemanticsActions.OnClick) // it may be below the edge
        settle()
        assertEquals(null, TaskStore.state.value.focus)
        rule.mainClock.autoAdvance = true
    }

    @Test fun playOpensItsOwnTaskOnAPhone() = playOpensItsOwnTask(phone = true)

    @Test fun playOpensItsOwnTaskOnAComputer() = playOpensItsOwnTask(phone = false)

    private fun playOpensItsOwnTask(phone: Boolean) {
        show(phone)
        play(1); start()
        assertEquals("Second", focused)

        // Another one's button shows the session under way, and leaves it alone.
        val session = TaskStore.state.value.focus
        tab("Home"); play(2)
        rule.onNodeWithText("End session").assertExists()
        assertEquals(session, TaskStore.state.value.focus)

        // With that over, the one tapped last is next.
        end(); start()
        assertEquals("Third", focused)
    }

    @Test fun theTabStartsWithTheFirstTask() {
        show(phone = true)
        tab("Focus"); start()
        assertEquals("First", focused)
        end()

        // A task picked with its button counts for that visit only.
        tab("Home"); play(2)
        tab("Home"); tab("Focus"); start()
        assertEquals("First", focused)
    }

    @Test fun aTaskGoneMeanwhileGivesWayToTheFirst() {
        show(phone = true)
        play(1)
        rule.runOnIdle { TaskStore.delete(TaskStore.state.value.tasks.first { it.title == "Second" }.id) }
        start()
        assertEquals("First", focused)
        end()

        tab("Home"); play(1)
        rule.runOnIdle { TaskStore.toggle(TaskStore.state.value.tasks.first { it.title == "Third" }.id) }
        start()
        assertEquals("First", focused)
    }
}
