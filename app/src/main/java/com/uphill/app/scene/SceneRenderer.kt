package com.uphill.app.scene

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws the whole scene onto an Android [Canvas]. Shared by the live wallpaper and the in-app preview.
 *
 * Art direction: layered silhouettes tinted by the sky, so the mood changes with the time of day
 * (cool dawn, bright noon, golden hour, moonlit night) with nothing but colour interpolation.
 */
class SceneRenderer {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val stars = Random(7).let { r -> List(90) { Triple(r.nextFloat(), r.nextFloat() * 0.6f, r.nextFloat()) } }
    private val rain = Random(11).let { r -> List(70) { PointF(r.nextFloat(), r.nextFloat()) } }

    private var geo: Geometry? = null

    fun draw(canvas: Canvas, w: Float, h: Float, f: Frame) {
        val g = geo?.takeIf { it.w == w && it.h == h } ?: Geometry(w, h).also { geo = it }
        val sky = Sky.at(f.hour)

        drawSky(canvas, w, h, g, sky)
        drawCelestial(canvas, w, h, g.farBase, f.hour, sky)

        // Far ranges move less than the foreground when the launcher pages: cheap depth.
        canvas.save(); canvas.translate(-f.parallax * w * 0.015f, 0f)
        drawRidge(canvas, w, h, g.farBase, g.farAmp, seed = 1.3f, color = mix(sky.bottom, FAR, 0.42f))
        drawCairns(canvas, w, g, f.cairns, mix(sky.bottom, CAIRN, 0.55f))
        canvas.restore()

        canvas.save(); canvas.translate(-f.parallax * w * 0.025f, 0f)
        drawRidge(canvas, w, h, g.midBase, g.midAmp, seed = 4.1f, color = mix(sky.bottom, MID, 0.62f))
        canvas.restore()

        canvas.save(); canvas.translate(-f.parallax * w * 0.04f, 0f)
        drawHill(canvas, g, sky)
        drawFlag(canvas, g, sky, f.progress)
        drawBoulderAndClimber(canvas, g, sky, f)
        canvas.restore()

        if (f.mist > 0f) drawMist(canvas, w, h, f)
    }

    // ---------------------------------------------------------------- sky

    private fun drawSky(c: Canvas, w: Float, h: Float, g: Geometry, sky: Sky) {
        // The warm band of the gradient sits on the horizon, just above the hills.
        fill.shader = LinearGradient(0f, 0f, 0f, g.farBase + g.farAmp, sky.top, sky.bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
    }

    private fun drawCelestial(c: Canvas, w: Float, h: Float, horizon: Float, hour: Float, sky: Sky) {
        if (sky.night > 0.02f) {
            stars.forEach { (x, y, b) ->
                val twinkle = 0.55f + 0.45f * b
                fill.color = withAlpha(0xFFFFFFFF.toInt(), sky.night * twinkle)
                c.drawCircle(x * w, y * h, (0.8f + b * 1.6f) * w / 1080f * 2f, fill)
            }
        }
        // The sun crosses left to right from 6:00 to 19:30, setting behind the summit side.
        val sunF = (hour - 6f) / 13.5f
        if (sunF in -0.05f..1.05f) {
            val (x, y) = arcPos(w, h, horizon, sunF)
            val r = w * 0.055f
            fill.shader = RadialGradient(x, y, r * 4f, withAlpha(SUN_GLOW, 0.45f), 0, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r * 4f, fill)
            fill.shader = null
            fill.color = mix(SUN_NOON, SUN_LOW, 1f - sin(PI * sunF.coerceIn(0f, 1f)).toFloat())
            c.drawCircle(x, y, r, fill)
        }
        // The moon takes the night shift, 19:30 to 6:00.
        val moonF = ((hour + 24f - 19.5f) % 24f) / 10.5f
        if (moonF in 0f..1f && sky.night > 0f) {
            val (x, y) = arcPos(w, h, horizon, moonF)
            val r = w * 0.04f
            fill.color = withAlpha(MOON, sky.night)
            c.drawCircle(x, y, r, fill)
            fill.color = withAlpha(sky.top, sky.night * 0.9f)
            c.drawCircle(x + r * 0.45f, y - r * 0.25f, r * 0.85f, fill)
        }
    }

    /** Rises from the horizon at f = 0, peaks high in the sky, sets at f = 1. */
    private fun arcPos(w: Float, h: Float, horizon: Float, f: Float): Pair<Float, Float> {
        val x = w * (0.06f + 0.88f * f)
        val y = horizon - sin(PI * f).toFloat() * (horizon - h * 0.2f)
        return x to y
    }

    // ---------------------------------------------------------------- ranges

    /** Ridge height in pixels: [base] is the mean line, [amp] the peak height, both in pixels. */
    private fun ridgeY(w: Float, x: Float, base: Float, amp: Float, seed: Float): Float {
        val t = x / w
        val n = sin(t * 5.1f + seed) * 0.55f + sin(t * 11.3f + seed * 2.7f) * 0.3f + sin(t * 23.7f + seed * 1.3f) * 0.15f
        return base - amp * n
    }

    private fun drawRidge(c: Canvas, w: Float, h: Float, base: Float, amp: Float, seed: Float, color: Int) {
        path.reset()
        val from = -w * 0.2f
        val to = w * 1.2f
        path.moveTo(from, h)
        var x = from
        while (x <= to) {
            path.lineTo(x, ridgeY(w, x, base, amp, seed)); x += w / 60f
        }
        path.lineTo(to, h); path.close()
        fill.color = color
        c.drawPath(path, fill)
    }

    /** Each finished day in the last month leaves a little cairn on the far ridge: the streak horizon. */
    private fun drawCairns(c: Canvas, w: Float, g: Geometry, count: Int, color: Int) {
        fill.color = color
        val s = w * 0.011f
        for (i in 0 until min(count, 30)) {
            val x = w * 0.07f + i * w * 0.029f
            val y = ridgeY(w, x, g.farBase, g.farAmp, 1.3f)
            c.drawOval(x - s * 1.2f, y - s * 1.1f, x + s * 1.2f, y + s * 0.2f, fill)
            c.drawOval(x - s * 0.85f, y - s * 2.0f, x + s * 0.85f, y - s * 0.9f, fill)
            c.drawOval(x - s * 0.5f, y - s * 2.7f, x + s * 0.5f, y - s * 1.85f, fill)
        }
    }

    // ---------------------------------------------------------------- hill

    private fun drawHill(c: Canvas, g: Geometry, sky: Sky) {
        fill.color = mix(sky.bottom, HILL, 0.84f)
        c.drawPath(g.hillPath, fill)
        // A soft rim of sky light along the crest.
        stroke.color = withAlpha(sky.bottom, 0.25f + 0.2f * (1f - sky.night))
        stroke.strokeWidth = g.r * 0.06f
        c.drawPath(g.crestPath, stroke)
    }

    private fun drawFlag(c: Canvas, g: Geometry, sky: Sky, progress: Float) {
        val base = g.pointAt(g.length)
        val x = base.x + g.r * 1.1f
        val y = g.groundY(x)
        val pole = g.r * 1.5f
        stroke.color = mix(sky.bottom, FIGURE, 0.8f)
        stroke.strokeWidth = g.r * 0.06f
        c.drawLine(x, y, x, y - pole, stroke)
        // The flag climbs its pole with your progress.
        val fy = y - pole * (0.35f + 0.65f * progress)
        path.reset()
        path.moveTo(x, fy); path.lineTo(x + g.r * 0.6f, fy + g.r * 0.18f); path.lineTo(x, fy + g.r * 0.36f); path.close()
        fill.color = if (progress >= 0.999f) mix(FLAG_DONE, sky.bottom, 0.25f) else mix(sky.bottom, FLAG, 0.6f)
        c.drawPath(path, fill)
    }

    // ---------------------------------------------------------------- boulder and climber

    private fun drawBoulderAndClimber(c: Canvas, g: Geometry, sky: Sky, f: Frame) {
        val s = g.sStart + (g.length - g.sStart) * f.progress.coerceIn(0f, 1f)
        val ground = g.pointAt(s)
        val n = g.normalAt(s)
        val center = PointF(ground.x + n.x * g.r, ground.y + n.y * g.r)

        val figureColor = mix(sky.bottom, FIGURE, 0.9f)
        val summit = f.progress >= 0.999f

        if (f.dust > 0.01f) drawDust(c, g, s, f.dust, sky)

        drawBoulder(c, g, center, s, sky)
        if (!summit) drawClimber(c, g, s, center, f, figureColor)
        if (summit) drawSitting(c, g, center, figureColor)
    }

    private fun drawBoulder(c: Canvas, g: Geometry, center: PointF, s: Float, sky: Sky) {
        val r = g.r
        fill.color = mix(sky.bottom, STONE, 0.78f)
        c.drawCircle(center.x, center.y, r, fill)
        // Shade the downhill underside, light the side facing the sky.
        fill.color = withAlpha(mix(sky.bottom, FIGURE, 0.95f), 0.45f)
        c.drawCircle(center.x + r * 0.18f, center.y + r * 0.2f, r * 0.82f, fill)
        fill.color = mix(sky.bottom, STONE, 0.78f)
        c.drawCircle(center.x - r * 0.08f, center.y - r * 0.08f, r * 0.8f, fill)
        stroke.color = withAlpha(sky.bottom, 0.35f)
        stroke.strokeWidth = r * 0.07f
        c.drawArc(center.x - r, center.y - r, center.x + r, center.y + r, 200f, 90f, false, stroke)

        // Cracks turn with the distance rolled, so the boulder visibly rolls up the hill.
        val roll = Math.toDegrees((s / r).toDouble()).toFloat()
        c.save()
        c.rotate(roll, center.x, center.y)
        stroke.color = withAlpha(mix(sky.bottom, FIGURE, 0.95f), 0.55f)
        stroke.strokeWidth = r * 0.05f
        path.reset()
        path.moveTo(center.x - r * 0.5f, center.y - r * 0.15f)
        path.lineTo(center.x - r * 0.15f, center.y - r * 0.05f)
        path.lineTo(center.x + r * 0.05f, center.y + r * 0.3f)
        path.moveTo(center.x + r * 0.25f, center.y - r * 0.55f)
        path.lineTo(center.x + r * 0.4f, center.y - r * 0.25f)
        c.drawPath(path, stroke)
        c.restore()
    }

    /**
     * Places the climber behind the boulder so the hands just reach it, then draws them leaning in.
     * Pushing: deep lean and a walk cycle. Idle: a slack lean against the rock, waiting.
     */
    private fun drawClimber(c: Canvas, g: Geometry, s: Float, center: PointF, f: Frame, color: Int) {
        val u = g.r * 0.95f
        val pushing = f.pushing
        val leanDeg = if (pushing) 36f else 18f
        val hand = if (pushing) PointF(0.78f * u, -1.86f * u) else PointF(0.62f * u, -1.55f * u)

        // Step back down the slope from the boulder until the hands rest on the stone's surface.
        // A scan (not a bisection) stays correct on steep ground, where the distance isn't monotonic.
        val hw = rotate(hand, leanDeg)
        var back = g.r * 0.3f
        while (back < g.r * 5f) {
            val p = g.pointAt(max(0f, s - back))
            if (hypot(p.x + hw.x - center.x, p.y + hw.y - center.y) >= g.r * 0.98f && p.x + hw.x < center.x) break
            back += g.r * 0.04f
        }
        val feet = g.pointAt(max(0f, s - back))

        c.save()
        c.translate(feet.x, feet.y)
        c.rotate(leanDeg)
        stroke.color = color
        fill.color = color

        val phase = if (pushing) f.pushPhase else 0.6f
        val swing = sin(phase) * 0.32f * u
        val hip = PointF(0f, -1.05f * u)
        val shoulder = PointF(0.04f * u, -2.0f * u)

        // Legs: thigh and shin, the knees bend forward. The back leg is drawn first.
        stroke.strokeWidth = u * 0.2f
        drawLeg(c, hip, -swing, u)
        drawLeg(c, hip, swing, u)
        // Torso.
        stroke.strokeWidth = u * 0.34f
        c.drawLine(hip.x, hip.y, shoulder.x, shoulder.y, stroke)
        // Arms reach to the stone, bending a little with each step.
        stroke.strokeWidth = u * 0.15f
        val bend = if (pushing) cos(phase) * 0.06f * u else 0f
        val elbow = PointF((shoulder.x + hand.x) / 2 + bend, (shoulder.y + hand.y) / 2 + 0.12f * u)
        drawPolyline(c, shoulder, elbow, PointF(hand.x + bend, hand.y))
        drawPolyline(c, shoulder, PointF(elbow.x + 0.05f * u, elbow.y + 0.1f * u), PointF(hand.x + bend * 0.5f, hand.y + 0.14f * u))
        // Head, tucked down against the effort.
        c.drawCircle(shoulder.x + 0.16f * u, shoulder.y - 0.3f * u, 0.27f * u, fill)
        c.restore()
    }

    private fun drawLeg(c: Canvas, hip: PointF, footX: Float, u: Float) {
        val foot = PointF(footX, 0f)
        val knee = PointF((hip.x + foot.x) / 2 + 0.16f * u, (hip.y + foot.y) / 2)
        drawPolyline(c, hip, knee, foot)
    }

    /** At the summit the climber sits on the boulder and watches the sky. */
    private fun drawSitting(c: Canvas, g: Geometry, center: PointF, color: Int) {
        val u = g.r * 0.78f
        val seat = PointF(center.x + g.r * 0.05f, center.y - g.r * 0.92f)
        stroke.color = color
        fill.color = color
        stroke.strokeWidth = u * 0.2f
        // Legs over the front of the boulder.
        drawPolyline(c, seat, PointF(seat.x + 0.62f * u, seat.y - 0.05f * u), PointF(seat.x + 0.78f * u, seat.y + 0.68f * u))
        drawPolyline(c, seat, PointF(seat.x + 0.55f * u, seat.y + 0.05f * u), PointF(seat.x + 0.62f * u, seat.y + 0.75f * u))
        // Torso, leaning back a touch, at ease.
        val shoulder = PointF(seat.x - 0.12f * u, seat.y - 0.95f * u)
        stroke.strokeWidth = u * 0.34f
        c.drawLine(seat.x, seat.y, shoulder.x, shoulder.y, stroke)
        // Arms propped behind.
        stroke.strokeWidth = u * 0.15f
        drawPolyline(c, shoulder, PointF(shoulder.x - 0.3f * u, shoulder.y + 0.45f * u), PointF(seat.x - 0.45f * u, seat.y + 0.05f * u))
        c.drawCircle(shoulder.x + 0.05f * u, shoulder.y - 0.34f * u, 0.27f * u, fill)
    }

    private fun drawDust(c: Canvas, g: Geometry, s: Float, dust: Float, sky: Sky) {
        val spread = 1f - dust
        for (i in 0 until 7) {
            val p = g.pointAt(max(0f, s - g.r * (0.2f + i * 0.28f)))
            val lift = g.r * (0.15f + 0.5f * spread) * (1 + i % 3) / 2
            val rad = g.r * (0.18f + 0.35f * spread) * (0.6f + (i % 4) * 0.2f)
            fill.color = withAlpha(mix(sky.bottom, DUST, 0.5f), 0.55f * dust)
            c.drawCircle(p.x - g.r * 0.2f * spread * i / 7f, p.y - lift, rad, fill)
        }
    }

    // ---------------------------------------------------------------- weather

    /** A gentle nudge instead of a red badge: mist and drizzle when the afternoon has gone by untouched. */
    private fun drawMist(c: Canvas, w: Float, h: Float, f: Frame) {
        fill.shader = LinearGradient(0f, h * 0.3f, 0f, h * 0.8f, 0x00B8BFCC, withAlpha(0xFFB8BFCC.toInt(), 0.32f * f.mist), Shader.TileMode.CLAMP)
        c.drawRect(0f, h * 0.3f, w, h, fill)
        fill.shader = null
        for (i in 0 until 4) {
            val drift = ((f.time * 0.01f + i * 0.31f) % 1.6f) - 0.3f
            val cx = w * drift
            val cy = h * (0.45f + i * 0.08f)
            val rad = w * 0.45f
            fill.shader = RadialGradient(cx, cy, rad, withAlpha(0xFFD5DAE2.toInt(), 0.16f * f.mist), 0x00D5DAE2, Shader.TileMode.CLAMP)
            c.save(); c.scale(1f, 0.3f, cx, cy)
            c.drawCircle(cx, cy, rad, fill)
            c.restore()
        }
        fill.shader = null
        val drizzle = ((f.mist - 0.5f) * 2f).coerceIn(0f, 1f)
        if (drizzle > 0f) {
            stroke.color = withAlpha(0xFFC9D2E0.toInt(), 0.22f * drizzle)
            stroke.strokeWidth = w / 540f
            rain.forEach { p ->
                val y = ((p.y + f.time * 0.6f) % 1f) * h
                val x = p.x * w
                c.drawLine(x, y, x - w * 0.008f, y + h * 0.025f, stroke)
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun drawPolyline(c: Canvas, a: PointF, b: PointF, d: PointF) {
        path.reset(); path.moveTo(a.x, a.y); path.lineTo(b.x, b.y); path.lineTo(d.x, d.y)
        c.drawPath(path, stroke)
    }

    private fun rotate(p: PointF, deg: Float): PointF {
        val a = Math.toRadians(deg.toDouble())
        val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
        return PointF(p.x * ca - p.y * sa, p.x * sa + p.y * ca)
    }

    /** The hill: a curve from the valley floor to a flat summit, sampled by arc length so the boulder moves evenly. */
    private class Geometry(val w: Float, val h: Float) {
        val r = min(w, h) * 0.075f
        // The climb's height scales with the width, so the slope looks the same on a tall phone,
        // a tablet or the in-app preview; a tall screen just gets more sky.
        // On a tall phone the climb sits mid-screen, clear of the dock and icon rows; in a squarer
        // frame (the in-app preview, tablets) it fills the lower part.
        val footY = if (h > 1.4f * w) 0.66f * h else 0.84f * h
        val rise = min(0.42f * h, 0.52f * w)
        val summitY = footY - rise
        val farBase = summitY + rise * 0.12f
        val farAmp = rise * 0.16f
        val midBase = summitY + rise * 0.42f
        val midAmp = rise * 0.12f
        private val p0 = PointF(-0.05f * w, footY)
        private val p1 = PointF(0.30f * w, footY - rise * 0.02f)
        private val p2 = PointF(0.50f * w, summitY + rise * 0.1f)
        private val p3 = PointF(0.78f * w, summitY)
        private val endY = summitY + rise * 0.22f
        private val samples = 240
        private val xs = FloatArray(samples + 1)
        private val ys = FloatArray(samples + 1)
        private val cum = FloatArray(samples + 1)
        val length: Float
        val sStart: Float
        val hillPath = Path()
        val crestPath = Path()

        init {
            for (i in 0..samples) {
                val t = i / samples.toFloat()
                val mt = 1 - t
                xs[i] = mt * mt * mt * p0.x + 3 * mt * mt * t * p1.x + 3 * mt * t * t * p2.x + t * t * t * p3.x
                ys[i] = mt * mt * mt * p0.y + 3 * mt * mt * t * p1.y + 3 * mt * t * t * p2.y + t * t * t * p3.y
                if (i > 0) cum[i] = cum[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            }
            length = cum[samples]
            // Start far enough in that the climber behind the boulder stays on screen.
            sStart = cum[(0..samples).first { xs[it] >= 0.30f * w }]

            crestPath.moveTo(p0.x, p0.y)
            crestPath.cubicTo(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)
            crestPath.quadTo(0.93f * w, summitY - rise * 0.02f, 1.25f * w, endY)
            hillPath.addPath(crestPath)
            hillPath.lineTo(1.25f * w, h)
            hillPath.lineTo(-0.25f * w, h)
            hillPath.lineTo(-0.25f * w, p0.y)
            hillPath.close()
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

        /** Ground height on the summit plateau, right of the curve's end. */
        fun groundY(x: Float): Float {
            val t = ((x - p3.x) / (1.25f * w - p3.x)).coerceIn(0f, 1f)
            val mt = 1 - t
            return mt * mt * p3.y + 2 * mt * t * (summitY - rise * 0.02f) + t * t * endY
        }
    }

    /** Sky colours through the day, interpolated between keyframes. */
    private class Sky(val top: Int, val bottom: Int, val night: Float) {
        companion object {
            private val hours = floatArrayOf(0f, 4.5f, 6f, 7f, 9f, 12f, 16f, 18f, 19f, 20f, 21.5f, 24f)
            private val tops = intArrayOf(
                0xFF070B1F.toInt(), 0xFF0E1433.toInt(), 0xFF3A4A86.toInt(), 0xFF6C9BD2.toInt(),
                0xFF4E95DA.toInt(), 0xFF3C8BD9.toInt(), 0xFF4A86CF.toInt(), 0xFF3D5A9A.toInt(),
                0xFF2B2E63.toInt(), 0xFF1A1C45.toInt(), 0xFF0B0F2A.toInt(), 0xFF070B1F.toInt(),
            )
            private val bottoms = intArrayOf(
                0xFF151A3A.toInt(), 0xFF2B2C55.toInt(), 0xFFE8A989.toInt(), 0xFFF4CDA8.toInt(),
                0xFFBFE0F7.toInt(), 0xFFBDE2FA.toInt(), 0xFFE9DAB4.toInt(), 0xFFF6A66E.toInt(),
                0xFFD9706F.toInt(), 0xFF6B3F6E.toInt(), 0xFF1E1D45.toInt(), 0xFF151A3A.toInt(),
            )

            fun at(hour: Float): Sky {
                val h = ((hour % 24f) + 24f) % 24f
                var i = 0
                while (i < hours.size - 2 && h >= hours[i + 1]) i++
                val t = ((h - hours[i]) / (hours[i + 1] - hours[i])).coerceIn(0f, 1f)
                val night = when {
                    h < 4.5f || h >= 21f -> 1f
                    h < 7f -> 1f - (h - 4.5f) / 2.5f
                    h >= 18.5f -> (h - 18.5f) / 2.5f
                    else -> 0f
                }
                return Sky(mix(tops[i], tops[i + 1], t), mix(bottoms[i], bottoms[i + 1], t), night.coerceIn(0f, 1f))
            }
        }
    }

    companion object {
        private val FAR = 0xFF3A3658.toInt()
        private val MID = 0xFF2A2440.toInt()
        private val HILL = 0xFF17142A.toInt()
        private val FIGURE = 0xFF0B0914.toInt()
        private val STONE = 0xFF2C2838.toInt()
        private val CAIRN = 0xFFE9D7B5.toInt()
        private val FLAG = 0xFFB24A4A.toInt()
        private val FLAG_DONE = 0xFFFFC46B.toInt()
        private val DUST = 0xFFCDB69A.toInt()
        private val SUN_NOON = 0xFFFFF3D6.toInt()
        private val SUN_LOW = 0xFFFFB067.toInt()
        private val SUN_GLOW = 0xFFFFD9A0.toInt()
        private val MOON = 0xFFF1EEDC.toInt()

        fun mix(a: Int, b: Int, t: Float): Int {
            val k = t.coerceIn(0f, 1f)
            fun ch(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * k).toInt()
            return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        fun withAlpha(color: Int, alpha: Float): Int =
            (((alpha.coerceIn(0f, 1f) * 255).toInt()) shl 24) or (color and 0x00FFFFFF)
    }
}
