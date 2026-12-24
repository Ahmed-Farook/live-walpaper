package com.uphill.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.graphics.toAwtImage
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.data.ThemeMode
import com.uphill.app.data.Weight
import com.uphill.app.data.WidgetPalette
import com.uphill.app.scene.SceneAnimator
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import com.uphill.app.ui.App
import com.uphill.app.ui.Navigator
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import org.jetbrains.skia.Surface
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
        // Left by a power cut: an empty file, with a good copy from the last run beside it.
        File(folder, "uphill.json").writeText("")
        File(folder, "uphill.json.bak").writeText("""{"tasks":[{"id":1,"title":"Saved","date":"${TaskStore.today()}"}]}""")
        TaskStore.init(folder)
        assertEquals(listOf("Saved"), TaskStore.state.value.tasks.map { it.title })
        TaskStore.delete(1)

        val navigator = Navigator()
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            UphillTheme(state.settings.theme, desktop = true) {
                App(state, "test", allowTwoPane = true, navigator = navigator) { WallpaperSettings(state.settings.desktopWallpaper, state.settings.lockScreen) }
            }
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
        rule.onNodeWithText("Dark").performClick()
        assertEquals(ThemeMode.DARK, TaskStore.state.value.settings.theme)

        // More than ten tasks is allowed, but only that comes with a warning.
        val warning = hasText("overloaded", substring = true)
        rule.onAllNodesWithText("Custom")[1].performScrollTo().performClick()
        val cap = rule.onNodeWithContentDescription("Number of tasks")
        cap.performTextReplacement("10")
        rule.onNode(warning).assertDoesNotExist()
        cap.performTextReplacement("12")
        assertEquals(12, TaskStore.state.value.settings.dailyCap)
        rule.onNode(warning).assertExists()
        cap.performTextReplacement("0")
        assertEquals(12, TaskStore.state.value.settings.dailyCap)

        rule.onAllNodesWithText("Custom")[0].performScrollTo().performClick()
        rule.onNodeWithContentDescription("Number of minutes").performTextReplacement("90")
        assertEquals(90, TaskStore.state.value.settings.focusMinutes)

        // Every setting comes back after a restart.
        TaskStore.setWidgetColors(WidgetPalette(0xFFFFFF, 0x112233, 0x445566))
        TaskStore.setWidgetOpacity(40)
        TaskStore.save()
        assertEquals(TaskStore.state.value.settings, TaskStore.decode(File(folder, "uphill.json"))!!.settings)
        rule.onNodeWithText("Set as wallpaper").performScrollTo().performClick()
        assertTrue(TaskStore.state.value.settings.desktopWallpaper)
        rule.onNodeWithText("Turn off live wallpaper").assertIsDisplayed()
        val out = File("build/app-test.png").apply { parentFile.mkdirs() }
        ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", out)

        rule.onNodeWithText("Turn off live wallpaper").performClick()
        assertTrue(!TaskStore.state.value.settings.desktopWallpaper)

        // The menu's New Task, from another tab: straight to Home with the cursor in the field.
        rule.runOnIdle { navigator.newTask() }
        rule.waitUntil(3_000) { rule.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1 }
    }

    /** The wallpaper repaints a whole display without the graphics chip, so it has to be quick about it. */
    @Test fun wallpaperFramesAreFast() {
        val surface = Surface.makeRasterN32Premul(1440, 900)
        surface.canvas.scale(0.5f, 0.5f) // as it does while the boulder moves
        val renderer = SceneRenderer()
        val animator = SceneAnimator()
        val state = AppState()
        val times = List(20) {
            val start = System.nanoTime()
            renderer.draw(surface.canvas, 2880f, 1800f, animator.step(SceneModel.target(state), 0.03f).first)
            (System.nanoTime() - start) / 1_000_000
        }
        println("wallpaper frame: ${times.sorted()[10]} ms")
        // The fastest, as other tests may be running beside this one.
        assertTrue("$times", times.min() < 100)
    }
}
