package com.uphill.app

import com.uphill.app.data.Scene
import com.uphill.app.data.WidgetTheme
import com.uphill.app.data.contrast
import com.uphill.app.scene.Frame
import com.uphill.app.scene.SceneRenderer
import java.io.File
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneTest {
    private fun picture(scene: Scene, w: Int, h: Int, progress: Float, hour: Float?): Image {
        val surface = Surface.makeRasterN32Premul(w, h)
        SceneRenderer().draw(surface.canvas, w.toFloat(), h.toFloat(), Frame(progress, hour ?: 12f, 0f, true, 0f, 0f, 12, lamp = hour == null, scene = scene))
        return surface.makeImageSnapshot()
    }

    /** Every scene in every light, on one sheet to look at. */
    @Test fun drawsEveryScene() {
        val looks = listOf(Triple(300, 620, null), Triple(420, 300, null), Triple(300, 620, 12f), Triple(300, 620, 18.5f), Triple(300, 620, 23f))
        val sheet = Surface.makeRasterN32Premul(looks.sumOf { it.first }, 620 * Scene.entries.size)
        Scene.entries.forEachIndexed { row, scene ->
            var x = 0f
            looks.forEachIndexed { i, (w, h, hour) ->
                sheet.canvas.drawImage(picture(scene, w, h, listOf(0.35f, 0.6f, 0f, 1f, 0.8f)[i], hour), x, row * 620f)
                x += w
            }
        }
        File("build/scenes.png").writeBytes(sheet.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        val pixels = Scene.entries.map { s -> Bitmap.makeFromImage(picture(s, 300, 300, 0.4f, null)).getColor(280, 280) }
        assertTrue("each looks different", pixels.toSet().size == Scene.entries.size)
    }

    @Test fun widgetIsReadableInEveryScene() = Scene.entries.forEach {
        val p = WidgetTheme.lamp(it)
        assertTrue("$it", contrast(p.text, p.background) > 7 && contrast(p.circle, p.background) > 3)
        assertNotEquals(p.text, p.circle)
    }
}
