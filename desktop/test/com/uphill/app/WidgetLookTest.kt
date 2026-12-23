package com.uphill.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.uphill.app.data.AppState
import com.uphill.app.data.LightMode
import com.uphill.app.data.Settings
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.ThemeMode
import com.uphill.app.data.Weight
import com.uphill.app.data.WidgetPalette
import com.uphill.app.data.WidgetTheme
import com.uphill.app.data.contrast
import com.uphill.app.data.widgetPalette
import com.uphill.app.ui.Hsv
import com.uphill.app.ui.P
import com.uphill.app.ui.UphillTheme
import com.uphill.app.ui.WidgetLook
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import javax.imageio.ImageIO
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WidgetLookTest {
    @get:Rule val rule = createComposeRule()

    @Test fun everyThemeIsReadable() = (WidgetTheme.entries - WidgetTheme.CUSTOM).forEach {
        val p = it.palette
        assertTrue("$it text", contrast(p.background, p.text) >= 7f)
        assertTrue("$it circles", contrast(p.background, p.circle) >= 4.5f)
    }

    @Test fun autoFollowsTheScene() {
        val clock = Settings(light = LightMode.CLOCK)
        assertEquals(listOf(WidgetTheme.NIGHT, WidgetTheme.DAWN, WidgetTheme.DAY, WidgetTheme.DUSK, WidgetTheme.NIGHT).map { it.palette }, listOf(3, 6, 12, 18, 22).map(clock::widgetPalette))
        assertEquals(WidgetTheme.LAMP, Settings(light = LightMode.LAMP).widgetPalette(12))
    }

    /** A colour picked in 1.7 or before stays, with text that suits it; nobody else notices anything. */
    @Test fun olderColorsAreKept() {
        fun read(settings: String) = File.createTempFile("uphill", null).run { writeText("""{"settings":{$settings}}"""); TaskStore.decode(this)!!.settings }
        assertEquals(WidgetPalette(0xF3E6D3, 0x17100B, 0x9A5200), read(""""widgetColor":${0xF3E6D3}""").widgetPalette(12))
        assertEquals(WidgetTheme.AUTO, read(""""widgetColor":${0x140C07}""").widgetTheme)
        assertEquals(WidgetTheme.AUTO, read("").widgetTheme)
    }

    @Test fun wheelKeepsColors() = listOf(0, 0xFFFFFF, 0x140C07, 0x9DB5E8, 0x6FCF97, 0xFF0001, 0x808080).forEach { rgb ->
        val back = Hsv.of(rgb).rgb()
        assertTrue("%06X became %06X".format(rgb, back), listOf(16, 8, 0).all { abs(((rgb shr it) and 0xFF) - ((back shr it) and 0xFF)) <= 1 })
    }

    /** One tap for a theme, or any colour for one part, which leaves the other two as they were. */
    @Test fun themesAndTheWheel() {
        TaskStore.init(Files.createTempDirectory("uphill").toFile())
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            UphillTheme(ThemeMode.LIGHT, desktop = true) { Column(Modifier.background(P.bg)) { WidgetLook(state) } }
        }
        fun settings() = TaskStore.state.value.settings
        rule.onNodeWithText("Dawn").performClick()
        assertEquals(WidgetTheme.DAWN, settings().widgetTheme)
        ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", File("build/widget-look.png"))

        rule.onNodeWithText("Circles").performClick()
        rule.onNodeWithContentDescription("Any color").performClick()
        rule.onNodeWithContentDescription("Color wheel").performTouchInput { click(Offset(width * 0.97f, height / 2f)) }
        ImageIO.write(rule.onNodeWithContentDescription("Color wheel").captureToImage().toAwtImage(), "png", File("build/wheel.png"))
        assertEquals("nothing changes until it is confirmed", WidgetTheme.DAWN, settings().widgetTheme)
        rule.onNodeWithText("Use this color").performClick()
        val dawn = WidgetTheme.DAWN.palette
        assertEquals(WidgetTheme.CUSTOM, settings().widgetTheme)
        assertEquals(dawn.background to dawn.text, settings().widgetCustom.run { background to text })
        val circle = Hsv.of(settings().widgetCustom.circle)
        assertTrue("$circle", (circle.hue < 5f || circle.hue > 355f) && circle.saturation > 0.85f)
    }

    @Test fun unfinishedTasksComeFirst() {
        val day = LocalDate.of(2026, 1, 1)
        fun task(id: Long, done: Boolean) = Task(id, "$id", Weight.LIGHT, "$day", done)
        assertEquals(listOf(2L, 4L, 1L, 3L), AppState(listOf(task(1, true), task(2, false), task(3, true), task(4, false))).listOn(day).map { it.id })
    }
}
