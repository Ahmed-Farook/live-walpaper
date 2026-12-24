package com.uphill.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.uphill.app.data.QUARTERS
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
import com.uphill.app.ui.WidgetColors
import com.uphill.app.ui.WidgetLook
import com.uphill.app.ui.WidgetOverScene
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
        assertEquals(listOf(WidgetTheme.NIGHT, WidgetTheme.DAWN, WidgetTheme.DAY, WidgetTheme.DUSK, WidgetTheme.NIGHT).map { it.palette }, listOf(3, 7, 12, 18, 22).map { clock.widgetPalette(it * 4) })
        assertEquals(WidgetTheme.LAMP, Settings(light = LightMode.LAMP).widgetPalette(48))
        (0 until QUARTERS).forEach { q ->
            val p = clock.widgetPalette(q)
            assertTrue("text at ${q / 4f}", contrast(p.background, p.text) >= 7f)
            assertTrue("circles at ${q / 4f}", contrast(p.background, p.circle) >= 4.5f)
        }
        // Just after 8 in the evening the scene is mostly night already, and so must the widget be.
        val evening = clock.widgetPalette(80).background
        assertTrue("%06X".format(evening), (evening and 0xFF) > (evening shr 16))
    }

    /** Every quarter of an hour in the evening and morning over the scene behind it, to look at. */
    @Test fun eveningAndMorning() {
        var hour by mutableStateOf(0f)
        TaskStore.init(Files.createTempDirectory("uphill").toFile())
        val clock = Settings(light = LightMode.CLOCK)
        rule.setContent { UphillTheme(ThemeMode.LIGHT, desktop = true) { WidgetOverScene(AppState(settings = clock), hour, WidgetColors(clock.widgetPalette((hour * 4).toInt()), 100)) } }
        val shots = listOf(5f, 6f, 7.5f, 8f, 17f, 17.5f, 18.5f, 19f, 19.5f, 20.15f, 20.75f, 22f).map { hour = it; rule.waitForIdle(); rule.onRoot().captureToImage().toAwtImage() }
        val w = shots[0].width; val h = shots[0].height
        val sheet = java.awt.image.BufferedImage(w * 4, h * 3, java.awt.image.BufferedImage.TYPE_INT_RGB)
        shots.forEachIndexed { i, s -> sheet.graphics.drawImage(s, i % 4 * w, i / 4 * h, null) }
        ImageIO.write(sheet, "png", File("build/widget-day.png"))
    }

    /** A colour picked in 1.7 or before stays, with text that suits it; nobody else notices anything. */
    @Test fun olderColorsAreKept() {
        fun read(settings: String) = File.createTempFile("uphill", null).run { writeText("""{"settings":{$settings}}"""); TaskStore.decode(this)!!.settings }
        assertEquals(WidgetPalette(0xF3E6D3, 0x17100B, 0x9A5200), read(""""widgetColor":${0xF3E6D3}""").widgetPalette(48))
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
