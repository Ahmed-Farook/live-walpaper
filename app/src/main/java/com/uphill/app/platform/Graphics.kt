package com.uphill.app.platform

import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader

// The small set of drawing calls the scene needs, on android.graphics. The desktop module has the
// same file on Skia. Calls that android.graphics.Canvas already has are used as they are.

typealias Canvas = android.graphics.Canvas
typealias Paint = android.graphics.Paint
typealias PointF = android.graphics.PointF

class ScenePath {
    val native = Path()
    fun reset() = native.reset()
    fun moveTo(x: Float, y: Float) = native.moveTo(x, y)
    fun lineTo(x: Float, y: Float) = native.lineTo(x, y)
    fun close() = native.close()
}

fun fillPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.FILL }

fun strokePaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = android.graphics.Paint.Style.STROKE
    strokeCap = android.graphics.Paint.Cap.ROUND
    strokeJoin = android.graphics.Paint.Join.ROUND
}

fun radialGradient(x: Float, y: Float, r: Float, colors: IntArray, stops: FloatArray): Shader =
    RadialGradient(x, y, r, colors, stops, Shader.TileMode.CLAMP)

fun radialGradient(x: Float, y: Float, r: Float, from: Int, to: Int): Shader =
    RadialGradient(x, y, r, from, to, Shader.TileMode.CLAMP)

fun linearGradient(x0: Float, y0: Float, x1: Float, y1: Float, from: Int, to: Int): Shader =
    LinearGradient(x0, y0, x1, y1, from, to, Shader.TileMode.CLAMP)

fun Canvas.drawPath(path: ScenePath, paint: Paint) = drawPath(path.native, paint)
fun Canvas.clipPath(path: ScenePath) { clipPath(path.native) }
