package com.uphill.app.platform

import org.jetbrains.skia.Color4f
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.Path
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.Shader

// The same drawing calls as the Android module's Graphics.kt, on Skia.

typealias Canvas = org.jetbrains.skia.Canvas
typealias Paint = org.jetbrains.skia.Paint

class PointF(val x: Float, val y: Float)

class ScenePath {
    private val builder = PathBuilder()
    private var built: Path? = null
    val native: Path get() = built ?: builder.snapshot().also { built = it }
    fun reset() { builder.reset(); built = null }
    fun moveTo(x: Float, y: Float) { builder.moveTo(x, y); built = null }
    fun lineTo(x: Float, y: Float) { builder.lineTo(x, y); built = null }
    fun close() { builder.closePath(); built = null }
}

/** Dithered: the glow is one huge gradient, which shows rings on a big screen otherwise. */
fun fillPaint() = Paint().apply { isAntiAlias = true; isDither = true }

fun strokePaint() = Paint().apply {
    isAntiAlias = true
    mode = PaintMode.STROKE
    strokeCap = PaintStrokeCap.ROUND
    strokeJoin = PaintStrokeJoin.ROUND
}

private fun gradient(colors: IntArray, stops: FloatArray?) = Gradient(
    Gradient.Colors(Array(colors.size) { Color4f(colors[it]) }, stops, FilterTileMode.CLAMP),
)

fun radialGradient(x: Float, y: Float, r: Float, colors: IntArray, stops: FloatArray): Shader =
    Shader.makeRadialGradient(x, y, r, gradient(colors, stops))

fun radialGradient(x: Float, y: Float, r: Float, from: Int, to: Int): Shader =
    Shader.makeRadialGradient(x, y, r, gradient(intArrayOf(from, to), null))

fun linearGradient(x0: Float, y0: Float, x1: Float, y1: Float, from: Int, to: Int): Shader =
    Shader.makeLinearGradient(x0, y0, x1, y1, gradient(intArrayOf(from, to), null))

fun Canvas.drawPath(path: ScenePath, paint: Paint) { drawPath(path.native, paint) }
fun Canvas.clipPath(path: ScenePath) { clipPath(path.native, true) }
