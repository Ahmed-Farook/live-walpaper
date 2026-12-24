package com.uphill.app.scene

import com.uphill.app.platform.Canvas
import com.uphill.app.platform.Paint
import com.uphill.app.platform.PointF
import com.uphill.app.platform.ScenePath
import com.uphill.app.platform.clipPath
import com.uphill.app.platform.drawPath
import com.uphill.app.platform.fillPaint
import com.uphill.app.platform.linearGradient
import com.uphill.app.platform.radialGradient
import com.uphill.app.platform.strokePaint
import com.uphill.app.data.Scene
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws the scene onto the platform's [Canvas]; shared by the Android app, its live wallpaper and
 * the desktop app.
 *
 * Art direction: a backlit paper-cut lightbox. A warm light glows from behind the climber,
 * the slope is a dark cut-out against it, and stacked paper layers with contour lines fill
 * the foreground, each casting a soft shadow on the one behind.
 */
class SceneRenderer {
    private val fill: Paint = fillPaint()
    private val stroke: Paint = strokePaint()
    private val path = ScenePath()
    private val layerPath = ScenePath()
    private val windows = ScenePath()
    private val stars = Random(7).let { r -> List(70) { Triple(r.nextFloat(), r.nextFloat() * 0.55f, r.nextFloat()) } }
    private val rain = Random(11).let { r -> List(70) { PointF(r.nextFloat(), r.nextFloat()) } }

    private var geo: Geometry? = null

    fun draw(canvas: Canvas, w: Float, h: Float, f: Frame) {
        val g = geo?.takeIf { it.w == w && it.h == h && it.scene == f.scene } ?: Geometry(w, h, f.scene).also { geo = it }
        val light = Light.at(f.hour, f.lamp, f.scene)

        val s = g.sStart + (g.length - g.sStart) * f.progress.coerceIn(0f, 1f)
        val ground = g.pointAt(s)
        val n = g.normalAt(s)
        val center = PointF(ground.x + n.x * g.r, ground.y + n.y * g.r)
        val shift = -f.parallax * w * 0.04f

        // The light sits just behind the ridge below the boulder, so the climber is always backlit.
        val glow = PointF(center.x + g.r * 0.7f, center.y + g.r * 1.3f)
        drawBackdrop(canvas, w, h, g, light, glow.x + shift, glow.y)
        if (light.night > 0.02f) drawNightSky(canvas, w, h, g, light)
        if (f.scene == Scene.OCEAN) drawGulls(canvas, w, g, light)

        canvas.save(); canvas.translate(shift, 0f)
        drawSlope(canvas, g, light)
        if (f.scene == Scene.SNOW) drawSnowCap(canvas, g, light)
        drawFlag(canvas, g, light, glow, f.progress)
        if (f.dust > 0.01f) drawDust(canvas, g, s, f.dust, light)
        val summit = f.progress >= 0.999f
        drawBoulder(canvas, g, center, s, light)
        if (summit) drawSitting(canvas, g, center, light.figure)
        else drawClimber(canvas, g, s, center, f, light.figure)
        canvas.restore()
        if (f.scene == Scene.SNOW) drawSnowfall(canvas, w, h, f, light)
        if (f.scene == Scene.AUTUMN) drawLeaves(canvas, w, h, f, light)

        drawLayers(canvas, w, h, g, light, f)
        if (f.mist > 0f) drawMist(canvas, w, h, f)
        drawVignette(canvas, w, h)
    }

    // ---------------------------------------------------------------- light

    private fun drawBackdrop(c: Canvas, w: Float, h: Float, g: Geometry, light: Light, gx: Float, gy: Float) {
        fill.color = light.stops[4]
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = radialGradient(gx, gy, g.glowRadius, light.stops, GLOW_STOPS)
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
    }

    private fun drawNightSky(c: Canvas, w: Float, h: Float, g: Geometry, light: Light) {
        val mr = min(w, h) * 0.042f
        val mx = w * 0.2f
        // Well inside the top edge, whatever the shape: a wide window's summit is so high that the sky
        // above it has no room, and a Mac's menu bar covers the first strip of the wallpaper.
        val my = max(g.summitY - g.rise * 0.55f, h * 0.13f + mr)
        stars.forEach { (x, y, b) ->
            if (y * h > g.summitY || hypot(x * w - mx, y * h - my) < mr * 1.4f) return@forEach
            fill.color = withAlpha(0xFFF4EEDF.toInt(), light.night * (0.35f + 0.5f * b))
            c.drawCircle(x * w, y * h, (1f + b * 1.5f) * w / 1080f * 2f, fill)
        }
        // A crescent cut out as its own shape. Covering part of a full moon with a disc of sky colour
        // would show, as the sky is never one flat colour.
        path.reset()
        // From the upper tip round the lit edge to the lower one, then back along a flatter curve.
        for (i in 0 until 2 * MOON_STEPS) {
            val a = PI.toFloat() * i / MOON_STEPS
            val along = cos(a) * mr
            val out = abs(sin(a)) * mr * if (i <= MOON_STEPS) 1f else 0.5f
            val x = mx + sin(MOON_TILT) * along - cos(MOON_TILT) * out
            val y = my - cos(MOON_TILT) * along - sin(MOON_TILT) * out
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        fill.color = withAlpha(0xFFF1EEDC.toInt(), light.night)
        c.drawPath(path, fill)
    }

    private fun drawVignette(c: Canvas, w: Float, h: Float) {
        fill.shader = radialGradient(
            w / 2, h / 2, hypot(w, h) * 0.62f,
            intArrayOf(0x00000000, 0x00000000, 0x99000000.toInt()), floatArrayOf(0f, 0.6f, 1f))
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
    }

    // ---------------------------------------------------------------- slope and paper layers

    private fun drawSlope(c: Canvas, g: Geometry, light: Light) {
        path.reset()
        var x = -0.2f * g.w
        path.moveTo(x, g.h)
        while (x <= g.w * 1.2f) {
            path.lineTo(x, g.ridgeY(x)); x += g.w / 140f
        }
        path.lineTo(g.w * 1.2f, g.h); path.close()
        fill.color = light.slope
        c.drawPath(path, fill)
        // Light catching the paper's cut edge.
        stroke.color = withAlpha(light.stops[2], 0.55f)
        stroke.strokeWidth = g.w / 360f
        path.reset()
        x = -0.2f * g.w
        path.moveTo(x, g.ridgeY(x))
        while (x <= g.w * 1.2f) {
            path.lineTo(x, g.ridgeY(x)); x += g.w / 140f
        }
        c.drawPath(path, stroke)
    }

    /** Snow lying on the slope, deeper in some places than in others. */
    private fun drawSnowCap(c: Canvas, g: Geometry, light: Light) {
        val step = g.w / 140f
        path.reset()
        var x = -0.2f * g.w
        path.moveTo(x, g.ridgeY(x))
        while (x <= g.w * 1.2f) { path.lineTo(x, g.ridgeY(x)); x += step }
        while (x >= -0.2f * g.w) {
            val t = x / g.w
            path.lineTo(x, g.ridgeY(x) + g.r * (0.3f + 0.12f * sin(t * 23f + 1f) + 0.08f * sin(t * 61f)))
            x -= step
        }
        path.close()
        fill.color = mix(mix(0xFFF3F7FC.toInt(), light.stops[2], 0.25f), NIGHT_PAPER, light.night * 0.45f)
        c.drawPath(path, fill)
    }

    /** Flakes hang in the air, and fall while anything else moves. */
    private fun drawSnowfall(c: Canvas, w: Float, h: Float, f: Frame, light: Light) {
        fill.color = withAlpha(0xFFFFFFFF.toInt(), 0.75f - 0.3f * light.night)
        rain.forEachIndexed { i, p ->
            val y = ((p.y + f.time * (0.02f + 0.015f * (i % 3))) % 1f) * h
            val x = p.x * w + sin(f.time * 0.6f + i) * w * 0.01f
            c.drawCircle(x, y, min(w, h) * (0.0022f + 0.0013f * (i % 4)), fill)
        }
    }

    /** A few leaves on the wind, which like the snow move while anything else does. */
    private fun drawLeaves(c: Canvas, w: Float, h: Float, f: Frame, light: Light) {
        val size = min(w, h) * 0.011f
        rain.take(LEAVES).forEachIndexed { i, p ->
            val y = ((p.y + f.time * (0.025f + 0.012f * (i % 3))) % 1f) * h
            val x = ((p.x + f.time * 0.012f) % 1f) * w + sin(f.time * 0.9f + i) * w * 0.02f
            val turn = i * 1.3f + f.time * (0.5f + 0.2f * (i % 3))
            val long = size * (0.8f + 0.2f * (i % 4))
            val dx = cos(turn) * long
            val dy = sin(turn) * long
            path.reset()
            path.moveTo(x - dx, y - dy); path.lineTo(x - dy * 0.5f, y + dx * 0.5f); path.lineTo(x + dx, y + dy); path.lineTo(x + dy * 0.5f, y - dx * 0.5f); path.close()
            fill.color = withAlpha(mix(AUTUMN_PAPER[2 + i % 3], NIGHT_PAPER, light.night * 0.55f), 0.95f)
            c.drawPath(path, fill)
        }
    }

    /** Three gulls over the water. They sleep at night. */
    private fun drawGulls(c: Canvas, w: Float, g: Geometry, light: Light) {
        if (light.night > 0.6f) return
        stroke.color = withAlpha(light.stops[1], 0.8f * (1f - light.night))
        stroke.strokeWidth = g.r * 0.07f
        GULLS.forEach { (gx, gy, size) ->
            val x = w * gx
            val y = g.summitY + g.rise * gy
            val s = g.r * size
            path.reset()
            path.moveTo(x - s, y - s * 0.22f); path.lineTo(x - s * 0.55f, y - s * 0.42f); path.lineTo(x, y); path.lineTo(x + s * 0.55f, y - s * 0.42f); path.lineTo(x + s, y - s * 0.22f)
            c.drawPath(path, stroke)
        }
    }

    /** Stacked paper mountains in the foreground, back to front, each with contour lines and a shadow. */
    private fun drawLayers(c: Canvas, w: Float, h: Float, g: Geometry, light: Light, f: Frame) {
        val count = PAPER.size
        for (i in 0 until count) {
            val depth = 0.02f + 0.012f * i
            c.save(); c.translate(-f.parallax * w * depth * 2f, 0f)

            layerPath.reset()
            var x = -0.25f * w
            layerPath.moveTo(x, h * 1.1f)
            while (x <= w * 1.25f) {
                layerPath.lineTo(x, g.layerY(x, i)); x += w / 120f
            }
            layerPath.lineTo(w * 1.25f, h * 1.1f); layerPath.close()
            windows.reset()
            when (f.scene) {
                Scene.OCEAN -> addBoats(g, i)
                Scene.CITY -> addBuildings(g, i)
                Scene.AUTUMN -> addTrees(g, i)
                else -> addPlants(g, i, f.scene)
            }

            // Shadow cast on the layer behind.
            c.save(); c.translate(w * 0.004f, w * 0.012f)
            fill.color = 0x59000000
            c.drawPath(layerPath, fill)
            c.restore()

            val color = light.paper(i)
            fill.color = color
            c.drawPath(layerPath, fill)
            if (f.scene == Scene.CITY) {
                // Dark panes by day, lit ones by lamp and by night.
                fill.color = mix(mix(color, 0xFF000000.toInt(), 0.2f), 0xFFFFDC96.toInt(), if (f.lamp) 0.9f else light.night.pow(0.6f) * 0.9f)
                c.drawPath(windows, fill)
            }

            // Contour lines, like a topographic map cut into the paper.
            c.save(); c.clipPath(layerPath)
            stroke.color = if (i < 2) withAlpha(mix(color, 0xFFFFFFFF.toInt(), 0.5f), 0.45f)
            else withAlpha(mix(color, 0xFF000000.toInt(), 0.35f), 0.5f)
            stroke.strokeWidth = w / 720f
            for (j in 1..4) {
                path.reset()
                x = -0.25f * w
                val off = g.rise * 0.032f * j
                path.moveTo(x, g.layerY(x, i) + off)
                while (x <= w * 1.25f) {
                    val wobble = sin(x / w * (19f + j * 7f) + i * 1.9f + j) * g.rise * 0.008f * j
                    path.lineTo(x, g.layerY(x, i) + off + wobble); x += w / 120f
                }
                c.drawPath(path, stroke)
            }
            c.restore()

            // The lit top edge of the paper.
            val foam = f.scene == Scene.OCEAN && i >= SEA
            stroke.color = if (foam) withAlpha(mix(color, 0xFFFFFFFF.toInt(), 0.65f - 0.3f * light.night), 0.9f) else withAlpha(mix(color, light.stops[1], 0.5f), 0.7f)
            stroke.strokeWidth = if (foam) w / 260f else w / 500f
            path.reset()
            x = -0.25f * w
            path.moveTo(x, g.layerY(x, i))
            while (x <= w * 1.25f) {
                path.lineTo(x, g.layerY(x, i)); x += w / 120f
            }
            c.drawPath(path, stroke)

            // Each finished day in the last month leaves a cairn on the second layer: the streak horizon.
            if (i == 1) drawCairns(c, g, f.cairns, mix(color, 0xFFFFFFFF.toInt(), 0.55f))
            c.restore()
        }
    }

    /** Pines or cacti, cut from the same sheet as layer [i]. None on the one that carries the cairns. */
    private fun addPlants(g: Geometry, i: Int, scene: Scene) {
        if (scene == Scene.MOUNTAIN || i == 1 || i > 4) return
        val pines = scene != Scene.DESERT
        val spacing = g.w * if (scene == Scene.FOREST) 0.06f + 0.016f * i else 0.17f + 0.05f * i
        var k = 0
        var x = -0.2f * g.w
        while (x < g.w * 1.2f) {
            // Irregular, yet the same on every frame.
            val chance = chance(k, i)
            val px = x + spacing * (chance - 0.5f) * 0.8f
            val size = g.rise * (if (pines) 0.085f + 0.02f * i else 0.075f + 0.018f * i) * (0.75f + 0.5f * chance)
            if (scene == Scene.FOREST || chance > 0.3f) if (pines) addPine(px, g.layerY(px, i), size) else addCactus(px, g.layerY(px, i), size * 0.8f)
            x += spacing
            k++
        }
    }

    private fun chance(k: Int, i: Int) = abs(sin((k * 12.9898f + i * 78.233f)) * 43758.547f) % 1f

    /** Sails on the nearer waves. */
    private fun addBoats(g: Geometry, i: Int) {
        if (i < SEA || i > 4) return
        val spacing = g.w * (0.3f + 0.06f * i)
        var k = 0
        var x = -0.1f * g.w
        while (x < g.w * 1.2f) {
            val chance = chance(k, i)
            val px = x + spacing * (chance - 0.5f) * 0.8f
            val y = g.layerY(px, i)
            val s = g.rise * (0.075f + 0.014f * i) * (0.8f + 0.4f * chance)
            if (chance > 0.35f) {
                layerPath.moveTo(px - s * 0.55f, y - s * 0.16f); layerPath.lineTo(px + s * 0.6f, y - s * 0.16f); layerPath.lineTo(px + s * 0.4f, y + s * 0.2f); layerPath.lineTo(px - s * 0.42f, y + s * 0.2f); layerPath.close()
                layerPath.moveTo(px - s * 0.5f, y - s * 0.24f); layerPath.lineTo(px - s * 0.03f, y - s * 1.3f); layerPath.lineTo(px - s * 0.03f, y - s * 0.24f); layerPath.close()
                layerPath.moveTo(px + s * 0.05f, y - s * 0.24f); layerPath.lineTo(px + s * 0.05f, y - s * 1.12f); layerPath.lineTo(px + s * 0.5f, y - s * 0.24f); layerPath.close()
            }
            x += spacing
            k++
        }
    }

    /** A street of houses and towers on each layer, side by side, with the windows that are lit. */
    private fun addBuildings(g: Geometry, i: Int) {
        if (i == 1 || i > 4) return
        val spacing = g.w * (0.052f + 0.012f * i)
        var k = 0
        var x = -0.2f * g.w
        while (x < g.w * 1.2f) {
            val chance = chance(k, i)
            val other = chance(k + 40, i)
            val half = spacing * (0.34f + 0.14f * other)
            val left = x - half
            val right = x + half
            val foot = max(g.layerY(left, i), g.layerY(right, i)) + g.rise * 0.02f
            val top = g.layerY(x, i) - g.rise * (0.03f + 0.012f * i + (0.075f + 0.012f * i) * chance)
            addBlock(left, right, top, foot)
            when (k % 5) {
                0 -> addBlock(x - half * 0.08f, x + half * 0.08f, top - half * 1.1f, top + 1f)
                2 -> addBlock(x - half * 0.55f, x + half * 0.55f, top - half * 0.6f, top + 1f)
                3 -> { layerPath.moveTo(left, top + 1f); layerPath.lineTo(x, top - half * 0.8f); layerPath.lineTo(right, top + 1f); layerPath.close() }
            }
            val columns = if (half * 2 > spacing * 0.82f) 3 else 2
            val pane = half * 2 / (columns * 2 + 1)
            var y = top + pane
            var row = 0
            while (y + pane * 1.3f < foot - g.rise * 0.03f && row < 6) {
                for (column in 0 until columns) if (chance(k * 7 + row * 3 + column, i + 9) > 0.42f) {
                    val wx = left + pane * (1 + column * 2)
                    windows.moveTo(wx, y + pane * 1.3f); windows.lineTo(wx, y); windows.lineTo(wx + pane, y); windows.lineTo(wx + pane, y + pane * 1.3f); windows.close()
                }
                y += pane * 2.4f
                row++
            }
            x += spacing
            k++
        }
    }

    private fun addBlock(left: Float, right: Float, top: Float, foot: Float) {
        layerPath.moveTo(left, foot); layerPath.lineTo(left, top); layerPath.lineTo(right, top); layerPath.lineTo(right, foot); layerPath.close()
    }

    /** Broad trees with round crowns, in loose groups. */
    private fun addTrees(g: Geometry, i: Int) {
        if (i == 1 || i > 4) return
        val spacing = g.w * (0.085f + 0.022f * i)
        var k = 0
        var x = -0.2f * g.w
        while (x < g.w * 1.2f) {
            val chance = chance(k, i)
            val px = x + spacing * (chance - 0.5f) * 0.9f
            val y = g.layerY(px, i)
            val s = g.rise * (0.08f + 0.018f * i) * (0.75f + 0.5f * chance)
            if (chance > 0.18f) {
                addBlock(px - s * 0.05f, px + s * 0.05f, y - s * 0.5f, y + s * 0.1f)
                addCrown(px, y - s * 0.72f, s * 0.34f)
                addCrown(px - s * 0.24f, y - s * 0.52f, s * 0.24f)
                addCrown(px + s * 0.25f, y - s * 0.55f, s * 0.25f)
            }
            x += spacing
            k++
        }
    }

    private fun addCrown(x: Float, y: Float, r: Float) {
        for (a in 0 until 16) {
            val turn = 2 * PI.toFloat() * a / 16
            if (a == 0) layerPath.moveTo(x + r, y) else layerPath.lineTo(x + cos(turn) * r, y + sin(turn) * r)
        }
        layerPath.close()
    }

    // All run the same way round as the layer itself, so they join it instead of cutting holes in it.
    private fun addPine(x: Float, y: Float, size: Float) {
        for (tier in 0 until 3) {
            val foot = y + size * 0.08f - size * 0.27f * tier
            val half = size * (0.27f - 0.06f * tier)
            layerPath.moveTo(x - half, foot); layerPath.lineTo(x, foot - size * 0.5f); layerPath.lineTo(x + half, foot); layerPath.close()
        }
    }

    private fun addCactus(x: Float, y: Float, size: Float) {
        addPost(x, y + size * 0.1f, y - size, size * 0.11f)
        addPost(x - size * 0.34f, y - size * 0.36f, y - size * 0.72f, size * 0.08f)
        addPost(x + size * 0.34f, y - size * 0.5f, y - size * 0.9f, size * 0.08f)
        // The elbows of the two arms.
        addBar(x - size * 0.4f, x, y - size * 0.36f, size * 0.075f)
        addBar(x, x + size * 0.4f, y - size * 0.5f, size * 0.075f)
    }

    /** An upright with a rounded top. */
    private fun addPost(x: Float, bottom: Float, top: Float, half: Float) {
        layerPath.moveTo(x - half, bottom)
        for (a in 0..8) layerPath.lineTo(x - half * cos(PI.toFloat() * a / 8), top + half - half * sin(PI.toFloat() * a / 8))
        layerPath.lineTo(x + half, bottom); layerPath.close()
    }

    private fun addBar(from: Float, to: Float, y: Float, half: Float) {
        layerPath.moveTo(from, y + half); layerPath.lineTo(from, y - half); layerPath.lineTo(to, y - half); layerPath.lineTo(to, y + half); layerPath.close()
    }

    private fun drawCairns(c: Canvas, g: Geometry, count: Int, color: Int) {
        fill.color = color
        val s = g.w * 0.009f
        for (i in 0 until min(count, 30)) {
            val x = g.w * 0.05f + i * g.w * 0.03f
            val y = g.layerY(x, 1)
            c.drawOval(x - s * 1.2f, y - s * 1.1f, x + s * 1.2f, y + s * 0.2f, fill)
            c.drawOval(x - s * 0.85f, y - s * 2.0f, x + s * 0.85f, y - s * 0.9f, fill)
            c.drawOval(x - s * 0.5f, y - s * 2.7f, x + s * 0.5f, y - s * 1.85f, fill)
        }
    }

    /**
     * The sky behind the flag runs from near white to near black with the hour and the boulder's
     * place on the hill, so the flag takes whichever of dark or cream stands out there. On the
     * summit the glow is always right behind it, and it turns red.
     */
    private fun drawFlag(c: Canvas, g: Geometry, light: Light, glow: PointF, progress: Float) {
        val x = g.summitX + g.r * 1.3f
        val y = g.ridgeY(x)
        val pole = g.r * 1.4f
        val sky = light.skyAt(hypot(x - glow.x, y - pole * 0.6f - glow.y) / g.glowRadius)
        val color = if (luminance(sky) > 0.17f) light.figure else FLAG_LIGHT
        stroke.color = color
        stroke.strokeWidth = g.r * 0.07f
        c.drawLine(x, y, x, y - pole, stroke)
        // Always at the top: it marks the goal, and the boulder already shows the progress.
        val fy = y - pole
        path.reset()
        path.moveTo(x, fy); path.lineTo(x + g.r * 0.6f, fy + g.r * 0.18f); path.lineTo(x, fy + g.r * 0.36f); path.close()
        fill.color = if (progress >= 0.999f) FLAG_SUMMIT else color
        c.drawPath(path, fill)
    }

    // ---------------------------------------------------------------- boulder and climber

    /** A crumpled, faceted paper boulder with light catching its top edge. */
    private fun drawBoulder(c: Canvas, g: Geometry, center: PointF, s: Float, light: Light) {
        val r = g.r
        val roll = s / r
        path.reset()
        val pts = Array(VERTS) { k ->
            val a = k * 2 * PI.toFloat() / VERTS + roll
            val rr = r * (1f + 0.07f * sin(k * 2.3f) + 0.05f * cos(k * 5.1f))
            PointF(center.x + cos(a) * rr, center.y + sin(a) * rr)
        }
        pts.forEachIndexed { k, p -> if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        path.close()

        // In the snow it is a big snowball.
        val body = if (light.scene == Scene.SNOW) mix(0xFF9DB2CF.toInt(), light.slope, 0.25f + 0.35f * light.night) else mix(light.slope, light.stops[2], 0.2f)
        // Rim light: a lit outline, then the body shifted away from the light hides its far side.
        fill.color = mix(light.stops[1], body, 0.35f)
        c.drawPath(path, fill)
        c.save(); c.translate(r * 0.06f, r * 0.07f)
        fill.color = body
        c.drawPath(path, fill)
        c.restore()

        // Facets of the crumpled paper: a few creases between irregular inner points and the edge,
        // turning with the boulder. Lighter planes catch the glow.
        val cr = cos(roll)
        val sr = sin(roll)
        fun inner(dx: Float, dy: Float) = PointF(center.x + (dx * cr - dy * sr) * r, center.y + (dx * sr + dy * cr) * r)
        val a = inner(-0.3f, -0.2f)
        val b = inner(0.25f, -0.05f)
        val d = inner(-0.05f, 0.35f)
        fill.color = withAlpha(light.stops[2], 0.14f)
        path.reset(); path.moveTo(a.x, a.y); path.lineTo(pts[9].x, pts[9].y); path.lineTo(pts[11].x, pts[11].y); path.lineTo(b.x, b.y); path.close()
        c.drawPath(path, fill)
        path.reset(); path.moveTo(b.x, b.y); path.lineTo(pts[1].x, pts[1].y); path.lineTo(d.x, d.y); path.close()
        fill.color = withAlpha(light.stops[2], 0.08f)
        c.drawPath(path, fill)
        stroke.color = withAlpha(light.stops[1], 0.3f)
        stroke.strokeWidth = r * 0.03f
        path.reset()
        path.moveTo(pts[8].x, pts[8].y); path.lineTo(a.x, a.y); path.lineTo(b.x, b.y); path.lineTo(pts[0].x, pts[0].y)
        path.moveTo(a.x, a.y); path.lineTo(d.x, d.y); path.lineTo(pts[4].x, pts[4].y)
        path.moveTo(b.x, b.y); path.lineTo(pts[12].x, pts[12].y)
        path.moveTo(d.x, d.y); path.lineTo(pts[6].x, pts[6].y)
        c.drawPath(path, stroke)
    }

    /**
     * The climber, placed behind the boulder so their hands rest on it. Pushing: a deep lean and a
     * stepping stride. Idle: a slacker lean against the rock, waiting.
     */
    private fun drawClimber(c: Canvas, g: Geometry, s: Float, center: PointF, f: Frame, color: Int) {
        val u = g.r * 1.12f
        val pushing = f.pushing
        var lean = Math.toRadians(if (pushing) 50.0 else 32.0).toFloat()

        fun pose(sFeet: Float): Pose {
            val mid = g.pointAt(sFeet)
            val hip = PointF(mid.x + 0.08f * u, mid.y - 1.0f * u)
            val shoulder = PointF(hip.x + sin(lean) * 1.0f * u, hip.y - cos(lean) * 1.0f * u)
            val armUp = if (pushing) 0.1f else 0.35f
            val hand = PointF(shoulder.x + 0.85f * u * cos(armUp), shoulder.y - 0.85f * u * sin(armUp) + (if (pushing) 0f else 0.25f * u))
            return Pose(mid, hip, shoulder, hand)
        }

        // Step back down the slope until the hands rest on the stone. A scan, not a bisection, so it
        // stays right on steep ground where the distance isn't monotonic. Where the hill is so steep that
        // the hands end up short of the stone, the climber stands up straighter to reach it.
        var back: Float
        while (true) {
            var gap = 0f
            back = g.r * 0.3f
            while (back < g.r * 5f) {
                val p = pose(max(0f, s - back))
                gap = hypot(p.hand.x - center.x, p.hand.y - center.y) - g.r * 0.97f
                if (gap >= 0f && p.hand.x < center.x) break
                back += g.r * 0.03f
            }
            if (gap < g.r * 0.06f || lean < 0.2f) break
            lean -= 0.06f
        }
        val sFeet = max(0f, s - back)
        val p = pose(sFeet)

        val swing = if (pushing) sin(f.pushPhase) * 0.22f * u else 0f
        // A long stride: the back leg drives from far behind, the front knee bends up the slope.
        val backFoot = g.pointAt(max(0f, sFeet - 0.7f * u + swing))
        val frontFoot = g.pointAt(sFeet + 0.25f * u - swing)
        val backKnee = PointF((p.hip.x + backFoot.x) / 2 + 0.04f * u, (p.hip.y + backFoot.y) / 2 + 0.03f * u)
        val frontKnee = PointF((p.hip.x + frontFoot.x) / 2 + 0.34f * u, (p.hip.y + frontFoot.y) / 2 - 0.12f * u)

        stroke.color = color
        fill.color = color
        // Back leg, then front leg: thigh thicker than shin.
        limb(c, p.hip, backKnee, 0.26f * u); limb(c, backKnee, backFoot, 0.18f * u)
        limb(c, p.hip, frontKnee, 0.27f * u); limb(c, frontKnee, frontFoot, 0.19f * u)
        // Foot.
        limb(c, backFoot, PointF(backFoot.x + 0.16f * u, backFoot.y - 0.02f * u), 0.12f * u)
        // Torso: broader at the chest.
        limb(c, p.hip, p.shoulder, 0.34f * u)
        val chest = PointF(p.hip.x + (p.shoulder.x - p.hip.x) * 0.72f, p.hip.y + (p.shoulder.y - p.hip.y) * 0.72f)
        c.drawCircle(chest.x, chest.y, 0.22f * u, fill)
        // Arms, straight out to the stone.
        limb(c, p.shoulder, p.hand, 0.14f * u)
        limb(c, PointF(p.shoulder.x - 0.04f * u, p.shoulder.y + 0.06f * u), PointF(p.hand.x - 0.02f * u, p.hand.y + 0.12f * u), 0.13f * u)
        // Head, tucked down between the arms.
        val head = PointF(p.shoulder.x + sin(lean + 0.25f) * 0.34f * u, p.shoulder.y - cos(lean + 0.25f) * 0.34f * u)
        limb(c, p.shoulder, head, 0.13f * u)
        c.drawCircle(head.x, head.y, 0.21f * u, fill)
    }

    /** At the summit the climber sits on the boulder and looks out at the light. */
    private fun drawSitting(c: Canvas, g: Geometry, center: PointF, color: Int) {
        val u = g.r * 1.05f
        val seat = PointF(center.x + g.r * 0.05f, center.y - g.r * 0.9f)
        stroke.color = color
        fill.color = color
        val knee = PointF(seat.x + 0.55f * u, seat.y - 0.12f * u)
        limb(c, seat, knee, 0.26f * u); limb(c, knee, PointF(seat.x + 0.72f * u, seat.y + 0.6f * u), 0.18f * u)
        val knee2 = PointF(seat.x + 0.5f * u, seat.y + 0.02f * u)
        limb(c, seat, knee2, 0.26f * u); limb(c, knee2, PointF(seat.x + 0.55f * u, seat.y + 0.68f * u), 0.18f * u)
        val shoulder = PointF(seat.x - 0.12f * u, seat.y - 0.92f * u)
        limb(c, seat, shoulder, 0.34f * u)
        limb(c, shoulder, PointF(seat.x - 0.42f * u, seat.y + 0.05f * u), 0.13f * u)
        limb(c, shoulder, PointF(shoulder.x + 0.05f * u, shoulder.y - 0.3f * u), 0.13f * u)
        c.drawCircle(shoulder.x + 0.06f * u, shoulder.y - 0.32f * u, 0.21f * u, fill)
    }

    private fun limb(c: Canvas, a: PointF, b: PointF, width: Float) {
        stroke.strokeWidth = width
        c.drawLine(a.x, a.y, b.x, b.y, stroke)
    }

    private fun drawDust(c: Canvas, g: Geometry, s: Float, dust: Float, light: Light) {
        val spread = 1f - dust
        for (i in 0 until 7) {
            val p = g.pointAt(max(0f, s - g.r * (0.2f + i * 0.28f)))
            val lift = g.r * (0.15f + 0.5f * spread) * (1 + i % 3) / 2
            val rad = g.r * (0.18f + 0.35f * spread) * (0.6f + (i % 4) * 0.2f)
            fill.color = withAlpha(mix(light.stops[1], 0xFFF3E6D3.toInt(), 0.5f), 0.5f * dust)
            c.drawCircle(p.x - g.r * 0.2f * spread * i / 7f, p.y - lift, rad, fill)
        }
    }

    // ---------------------------------------------------------------- weather

    /** A gentle nudge instead of a red badge: haze and drizzle when the afternoon has gone by untouched. */
    private fun drawMist(c: Canvas, w: Float, h: Float, f: Frame) {
        fill.shader = linearGradient(0f, h * 0.2f, 0f, h * 0.9f, 0x00B9AFA4, withAlpha(0xFFB9AFA4.toInt(), 0.34f * f.mist))
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
        for (i in 0 until 4) {
            val drift = ((f.time * 0.01f + i * 0.31f) % 1.6f) - 0.3f
            val cx = w * drift
            val cy = h * (0.4f + i * 0.1f)
            val rad = w * 0.45f
            fill.shader = radialGradient(cx, cy, rad, withAlpha(0xFFE1D8CC.toInt(), 0.16f * f.mist), 0x00E1D8CC)
            c.save(); c.translate(0f, cy * 0.7f); c.scale(1f, 0.3f)
            c.drawCircle(cx, cy, rad, fill)
            c.restore()
        }
        fill.shader = null
        val drizzle = ((f.mist - 0.5f) * 2f).coerceIn(0f, 1f)
        if (drizzle > 0f && f.scene != Scene.SNOW) {
            stroke.color = withAlpha(0xFFD8CFC4.toInt(), 0.22f * drizzle)
            stroke.strokeWidth = w / 540f
            rain.forEach { p ->
                val y = ((p.y + f.time * 0.6f) % 1f) * h
                val x = p.x * w
                c.drawLine(x, y, x - w * 0.008f, y + h * 0.025f, stroke)
            }
        }
    }

    private class Pose(val mid: PointF, val hip: PointF, val shoulder: PointF, val hand: PointF)

    // ---------------------------------------------------------------- geometry

    /** The slope: a curve from the bottom left to a summit on the right, sampled by arc length. */
    private class Geometry(val w: Float, val h: Float, val scene: Scene) {
        val r = min(w, h) * 0.075f
        // On a tall phone the climb sits mid-screen, clear of the dock; in a squarer frame
        // (the app's lightbox, tablets) it fills the frame.
        val tall = h > 1.4f * w
        val footY = if (tall) 0.62f * h else 0.92f * h
        val rise = if (tall) min(0.4f * h, 0.62f * w) else 0.6f * h
        val summitY = footY - rise
        val glowRadius = max(w, rise * 2.4f) * 0.95f
        private val p0 = PointF(-0.05f * w, footY)
        private val p1 = PointF(0.25f * w, footY - rise * 0.05f)
        private val p2 = PointF(0.55f * w, summitY + rise * 0.15f)
        private val p3 = PointF(0.82f * w, summitY)
        val summitX = p3.x
        private val samples = 240
        private val xs = FloatArray(samples + 1)
        private val ys = FloatArray(samples + 1)
        private val cum = FloatArray(samples + 1)
        val length: Float
        val sStart: Float

        init {
            for (i in 0..samples) {
                val t = i / samples.toFloat()
                val mt = 1 - t
                xs[i] = mt * mt * mt * p0.x + 3 * mt * mt * t * p1.x + 3 * mt * t * t * p2.x + t * t * t * p3.x
                ys[i] = mt * mt * mt * p0.y + 3 * mt * mt * t * p1.y + 3 * mt * t * t * p2.y + t * t * t * p3.y
                if (i > 0) cum[i] = cum[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            }
            length = cum[samples]
            // Start far enough in that the climber behind the boulder stays in view.
            sStart = cum[(0..samples).first { xs[it] >= 0.3f * w }]
        }

        /** Smooth height of the slope at x; a gentle downslope after the summit. */
        fun curveY(x: Float): Float {
            if (x <= xs[0]) return ys[0]
            if (x >= p3.x) {
                val t = ((x - p3.x) / (w * 0.4f)).coerceIn(0f, 1f)
                return summitY + rise * 0.12f * t * t
            }
            var lo = 0
            var hi = samples
            while (hi - lo > 1) {
                val m = (lo + hi) / 2
                if (xs[m] < x) lo = m else hi = m
            }
            val f = (x - xs[lo]) / (xs[hi] - xs[lo]).coerceAtLeast(1e-3f)
            return ys[lo] + (ys[hi] - ys[lo]) * f
        }

        /** The cut paper edge: the smooth curve, roughened a little (only downward, so feet stay on it). */
        fun ridgeY(x: Float): Float {
            val t = x / w
            val n = 0.5f * sin(t * 37f + 1f) + 0.3f * sin(t * 71f + 2f) + 0.2f * sin(t * 133f + 3f)
            return curveY(x) + r * 0.07f * (n + 1f) * 0.5f
        }

        /** Top edge of paper layer [i] (0 = back): mountains that follow the slope, flatter toward the front. */
        fun layerY(x: Float, i: Int): Float {
            val t = x / w
            val k = i + 1
            val base = curveY(x) + (h - curveY(x)) * (0.14f * k) + rise * (0.05f + 0.035f * k)
            // Dunes: long smooth waves instead of crags.
            if (scene == Scene.DESERT) return base - rise * (0.05f + 0.01f * k) * (0.6f * sin(t * (4f + k) + k * 1.7f) + 0.3f * sin(t * (9f + k) + k * 2.9f))
            when (scene) {
                Scene.OCEAN -> if (i >= SEA) {
                    // Waves: sharp crests between round troughs, on a sea that lies flatter than the hill.
                    val level = curveY(x) + (footY - curveY(x)) * 0.45f
                    val crest = 1f - abs(sin(t * (11f + 2.2f * k) + k * 1.3f))
                    return level + (h - level) * (0.14f * k) + rise * (0.02f + 0.035f * k) - rise * (0.04f + 0.007f * k) * crest - rise * 0.015f * sin(t * (5f + k) + k)
                }
                // Streets need gentler ground than crags, and the trees rounder hills.
                Scene.CITY -> return base - rise * 0.03f * (0.6f * sin(t * (4f + k) + k * 1.7f) + 0.4f * sin(t * (9f + k) + k * 2.9f))
                Scene.AUTUMN -> return base - rise * (0.045f + 0.008f * k) * (0.6f * sin(t * (6f + k) + k * 2.1f) + 0.35f * sin(t * (12f + k) + k * 0.8f))
                else -> Unit
            }
            val n = 0.5f * sin(t * (5f + k) + k * 1.7f) +
                0.3f * sin(t * (13f + 2 * k) + k * 2.9f) +
                0.35f * abs(sin(t * (27f + 3 * k) + k * 0.7f))
            return base - rise * (0.05f + 0.008f * k) * n
        }

        private fun index(s: Float): Float {
            val target = s.coerceIn(0f, length)
            var lo = 0
            var hi = samples
            while (hi - lo > 1) {
                val m = (lo + hi) / 2
                if (cum[m] < target) lo = m else hi = m
            }
            val span = cum[hi] - cum[lo]
            return lo + if (span > 0) (target - cum[lo]) / span else 0f
        }

        fun pointAt(s: Float): PointF {
            val i = index(s)
            val a = i.toInt().coerceAtMost(samples - 1)
            val f = i - a
            return PointF(xs[a] + (xs[a + 1] - xs[a]) * f, ys[a] + (ys[a + 1] - ys[a]) * f)
        }

        /** Unit normal pointing up, away from the ground. */
        fun normalAt(s: Float): PointF {
            val a = index(s).toInt().coerceAtMost(samples - 1)
            val ang = atan2(ys[a + 1] - ys[a], xs[a + 1] - xs[a])
            return PointF(sin(ang), -cos(ang))
        }
    }

    /**
     * The light: five gradient stops from the bright centre outwards, plus the slope and figure
     * colours. The lamp is the lightbox, in each scene's own colours; with the clock it moves through dawn, day, dusk and night.
     */
    private class Light(val stops: IntArray, val slope: Int, val figure: Int, val night: Float, val scene: Scene = Scene.MOUNTAIN) {
        /** The backdrop colour at [d] glow radii from the light's centre. */
        fun skyAt(d: Float): Int {
            if (d >= 1f) return stops[4]
            val i = (1 until GLOW_STOPS.size).first { d < GLOW_STOPS[it] } - 1
            return mix(stops[i], stops[i + 1], (d - GLOW_STOPS[i]) / (GLOW_STOPS[i + 1] - GLOW_STOPS[i]))
        }

        fun paper(i: Int): Int {
            val base = papers(scene)[i]
            val tinted = mix(base, stops[2], 0.12f)
            return mix(tinted, NIGHT_PAPER, night * 0.6f)
        }

        companion object {
            private val LAMP = Light(
                intArrayOf(0xFFFFF4D8.toInt(), 0xFFFFC86A.toInt(), 0xFFEC8A2C.toInt(), 0xFF7A360D.toInt(), 0xFF140803.toInt()),
                0xFF1E0E05.toInt(), 0xFF0E0603.toInt(), 0f,
            )
            private val NIGHT = Light(
                intArrayOf(0xFFDDE5F2.toInt(), 0xFF91A6CE.toInt(), 0xFF3F5080.toInt(), 0xFF161D36.toInt(), 0xFF05070E.toInt()),
                0xFF0B0E19.toInt(), 0xFF05060C.toInt(), 1f,
            )
            private val DAWN = Light(
                intArrayOf(0xFFFFF0E4.toInt(), 0xFFFFC0A2.toInt(), 0xFFD9788A.toInt(), 0xFF4E2F55.toInt(), 0xFF0E0814.toInt()),
                0xFF180C16.toInt(), 0xFF0C060C.toInt(), 0.2f,
            )
            private val DAY = Light(
                intArrayOf(0xFFFFFDF0.toInt(), 0xFFFFE6A0.toInt(), 0xFFF3B45A.toInt(), 0xFF98581F.toInt(), 0xFF2A1408.toInt()),
                0xFF21110A.toInt(), 0xFF0F0704.toInt(), 0f,
            )
            private val DUSK = Light(
                intArrayOf(0xFFFFE7BE.toInt(), 0xFFFFA157.toInt(), 0xFFD55027.toInt(), 0xFF661C10.toInt(), 0xFF110504.toInt()),
                0xFF1B0805.toInt(), 0xFF0D0302.toInt(), 0.1f,
            )
            private val hours = floatArrayOf(0f, 4.5f, 6.5f, 9f, 16f, 18.5f, 20.5f, 24f)
            private val keys = arrayOf(NIGHT, NIGHT, DAWN, DAY, DAY, DUSK, NIGHT, NIGHT)

            private val SNOW_LAMP = Light(
                intArrayOf(0xFFFFFAEE.toInt(), 0xFFFFE3B8.toInt(), 0xFFA9BEDC.toInt(), 0xFF3E587F.toInt(), 0xFF0C1526.toInt()),
                0xFF15233A.toInt(), 0xFF0A101C.toInt(), 0f, Scene.SNOW,
            )
            private val DESERT_LAMP = Light(
                intArrayOf(0xFFFFF3D2.toInt(), 0xFFFFCB7A.toInt(), 0xFFEE7440.toInt(), 0xFF96292A.toInt(), 0xFF240810.toInt()),
                0xFF2A0D0A.toInt(), 0xFF140504.toInt(), 0f, Scene.DESERT,
            )
            private val FOREST_LAMP = Light(
                intArrayOf(0xFFFFFCE0.toInt(), 0xFFF1E58C.toInt(), 0xFF9DB557.toInt(), 0xFF2F5A3C.toInt(), 0xFF07150F.toInt()),
                0xFF0B1D13.toInt(), 0xFF050E09.toInt(), 0f, Scene.FOREST,
            )

            private val OCEAN_LAMP = Light(
                intArrayOf(0xFFFFF8E4.toInt(), 0xFFFFDFA3.toInt(), 0xFF62B7B2.toInt(), 0xFF1C5A73.toInt(), 0xFF06151F.toInt()),
                0xFF0A212D.toInt(), 0xFF051017.toInt(), 0f, Scene.OCEAN,
            )
            private val CITY_LAMP = Light(
                intArrayOf(0xFFFFF1DC.toInt(), 0xFFFFC79A.toInt(), 0xFFDE8588.toInt(), 0xFF573A66.toInt(), 0xFF120D1E.toInt()),
                0xFF1A1427.toInt(), 0xFF0B0813.toInt(), 0f, Scene.CITY,
            )
            private val AUTUMN_LAMP = Light(
                intArrayOf(0xFFFFF9DC.toInt(), 0xFFFFDC78.toInt(), 0xFFDFA63A.toInt(), 0xFF7F4319.toInt(), 0xFF1B0E06.toInt()),
                0xFF260F08.toInt(), 0xFF120603.toInt(), 0f, Scene.AUTUMN,
            )

            fun lamp(scene: Scene) = when (scene) {
                Scene.MOUNTAIN -> LAMP
                Scene.SNOW -> SNOW_LAMP
                Scene.DESERT -> DESERT_LAMP
                Scene.FOREST -> FOREST_LAMP
                Scene.OCEAN -> OCEAN_LAMP
                Scene.CITY -> CITY_LAMP
                Scene.AUTUMN -> AUTUMN_LAMP
            }

            fun at(hour: Float, lamp: Boolean, scene: Scene): Light {
                if (lamp) return lamp(scene)
                val h = ((hour % 24f) + 24f) % 24f
                var i = 0
                while (i < hours.size - 2 && h >= hours[i + 1]) i++
                val t = ((h - hours[i]) / (hours[i + 1] - hours[i])).coerceIn(0f, 1f)
                val a = keys[i]
                val b = keys[i + 1]
                return Light(
                    IntArray(5) { mix(a.stops[it], b.stops[it], t) },
                    mix(a.slope, b.slope, t), mix(a.figure, b.figure, t),
                    a.night + (b.night - a.night) * t, scene,
                )
            }
        }
    }

    companion object {
        private const val VERTS = 13
        private const val LEAVES = 26
        /** The first layer of the ocean scene that is water rather than rock. */
        private const val SEA = 2
        private val GULLS = listOf(Triple(0.3f, 0.12f, 0.42f), Triple(0.4f, 0.02f, 0.3f), Triple(0.22f, 0.28f, 0.26f))
        private const val MOON_STEPS = 32
        private const val MOON_TILT = -0.5f
        private val GLOW_STOPS = floatArrayOf(0f, 0.16f, 0.42f, 0.72f, 1f)
        private val FLAG_LIGHT = 0xFFFFF2D6.toInt()
        private val FLAG_SUMMIT = 0xFFB0121B.toInt()

        /** WCAG relative luminance, 0 (black) to 1 (white). */
        private fun luminance(color: Int): Float {
            fun ch(shift: Int): Float {
                val v = ((color shr shift) and 0xFF) / 255f
                return if (v <= 0.03928f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
            }
            return 0.2126f * ch(16) + 0.7152f * ch(8) + 0.0722f * ch(0)
        }

        /** Paper colours, back to front: dark backlit card to pale front sheets. */
        private val PAPER = intArrayOf(
            0xFF3A1E0F.toInt(), 0xFF59361E.toInt(), 0xFF7E5F47.toInt(),
            0xFFA29181.toInt(), 0xFFC3B9AE.toInt(), 0xFFDCD5CB.toInt(),
        )
        private val SNOW_PAPER = intArrayOf(
            0xFF3C5474.toInt(), 0xFF5F7C9F.toInt(), 0xFF8AA5C4.toInt(),
            0xFFB4C8DE.toInt(), 0xFFD5E1EE.toInt(), 0xFFEDF3F9.toInt(),
        )
        private val DESERT_PAPER = intArrayOf(
            0xFF5E2217.toInt(), 0xFF87391F.toInt(), 0xFFAE5A30.toInt(),
            0xFFCC814A.toInt(), 0xFFE2A970.toInt(), 0xFFF0CD9F.toInt(),
        )
        private val FOREST_PAPER = intArrayOf(
            0xFF16351F.toInt(), 0xFF24502F.toInt(), 0xFF3D6D42.toInt(),
            0xFF66905E.toInt(), 0xFF96B386.toInt(), 0xFFC6D5B4.toInt(),
        )

        private val OCEAN_PAPER = intArrayOf(
            0xFF143B4D.toInt(), 0xFF1C566C.toInt(), 0xFF2E7D93.toInt(),
            0xFF5CA6B4.toInt(), 0xFF9ACBD0.toInt(), 0xFFD8EDEB.toInt(),
        )
        private val CITY_PAPER = intArrayOf(
            0xFF2C2541.toInt(), 0xFF443A5D.toInt(), 0xFF66587C.toInt(),
            0xFF9083A1.toInt(), 0xFFBAAFC3.toInt(), 0xFFDFD8E1.toInt(),
        )
        private val AUTUMN_PAPER = intArrayOf(
            0xFF4B1812.toInt(), 0xFF7C2B17.toInt(), 0xFFB2501E.toInt(),
            0xFFD8812D.toInt(), 0xFFEAB052.toInt(), 0xFFF6DA94.toInt(),
        )

        private fun papers(scene: Scene) = when (scene) {
            Scene.MOUNTAIN -> PAPER
            Scene.SNOW -> SNOW_PAPER
            Scene.DESERT -> DESERT_PAPER
            Scene.FOREST -> FOREST_PAPER
            Scene.OCEAN -> OCEAN_PAPER
            Scene.CITY -> CITY_PAPER
            Scene.AUTUMN -> AUTUMN_PAPER
        }

        private val NIGHT_PAPER = 0xFF1A2036.toInt()

        fun mix(a: Int, b: Int, t: Float): Int {
            val k = t.coerceIn(0f, 1f)
            fun ch(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * k).toInt()
            return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        fun withAlpha(color: Int, alpha: Float): Int =
            (((alpha.coerceIn(0f, 1f) * 255).toInt()) shl 24) or (color and 0x00FFFFFF)
    }
}
