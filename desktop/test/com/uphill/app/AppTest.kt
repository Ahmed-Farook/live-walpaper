package com.uphill.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.graphics.toAwtImage
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.ui.App
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Drives the real app end to end; run on both macOS and Windows. */
class AppTest {
    @get:Rule val rule = createComposeRule()

    @Test fun addTickFocusAndSave() {
        val folder = Files.createTempDirectory("uphill").toFile()
        TaskStore.init(folder)
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            UphillTheme { App(state, "test", allowTwoPane = true) }
        }

        rule.onNode(hasSetTextAction()).performTextInput("Buy milk")
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.onNodeWithText("Buy milk").assertIsDisplayed()

        rule.onNodeWithText("Buy milk").performClick()
        rule.onNodeWithText("Summit reached").assertIsDisplayed()
        assertTrue(TaskStore.state.value.tasks.single().done)

        // A save must replace the file already there, which is where Windows differs.
        TaskStore.save()
        TaskStore.add("Read", Weight.HEAVY)
        TaskStore.save()
        val saved = JSONObject(File(folder, "uphill.json").readText()).getJSONArray("tasks")
        assertEquals(listOf("Buy milk", "Read"), (0 until saved.length()).map { saved.getJSONObject(it).getString("title") })

        // A session that has run out completes its task.
        TaskStore.startFocus(TaskStore.state.value.tasks.last().id, 0)
        TaskStore.settle()
        assertTrue(TaskStore.state.value.tasks.all { it.done } && TaskStore.state.value.focus == null)

        rule.onNodeWithText("Focus").performClick()
        rule.onNodeWithText("Every task is done today. Enjoy the view.").assertIsDisplayed()
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithText("Tasks per day").assertIsDisplayed()
        val out = File("build/app-test.png").apply { parentFile.mkdirs() }
        ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", out)
    }
}
