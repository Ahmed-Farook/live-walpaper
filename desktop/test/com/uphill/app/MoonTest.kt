package com.uphill.app

import com.uphill.app.scene.Frame
import com.uphill.app.scene.SceneRenderer
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Surface
import org.junit.Assert.assertTrue
import org.junit.Test

/** The moon was once cut off by the top edge of wide windows, with a black disc over part of it. */
class MoonTest {
    @Test fun wholeMoonIsInViewWithNothingBlackBesideIt() {
        for ((w, h) in listOf(1440 to 900, 454 to 720, 380 to 271, 1080 to 2340, 2560 to 1080)) {
            val surface = Surface.makeRasterN32Premul(w, h)
            SceneRenderer().draw(surface.canvas, w.toFloat(), h.toFloat(), Frame(0.6f, 23f, 0f, true, 0f, 0f, 0, lamp = false))
            val pixels = Bitmap().apply { allocN32Pixels(w, h) }.also { surface.readPixels(it, 0, 0) }
            fun channel(x: Int, y: Int, shift: Int) = (pixels.getColor(x, y) shr shift) and 0xFF
            // Its cream is the only warm colour in this corner of the night sky.
            val moon = (0 until h / 2).flatMap { y -> (0 until w * 2 / 5).map { x -> x to y } }
                .filter { (x, y) -> channel(x, y, 16) > 200 && channel(x, y, 16) > channel(x, y, 0) + 8 }
            val size = minOf(w, h) * 0.084f
            val top = moon.minOf { it.second }
            assertTrue("$w x $h: cut off at $top", top > h * 0.08f)
            assertTrue("$w x $h: not all there", moon.maxOf { it.second } - top > size * 0.6f) // its hairline tips fade out when it is small
            val beside = moon.map { (x, y) -> (x + (size / 3).toInt()) to y }
            assertTrue("$w x $h: black beside it", beside.all { (x, y) -> channel(x, y, 0) > 25 })
        }
    }
}
