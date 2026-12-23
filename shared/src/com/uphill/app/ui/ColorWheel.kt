package com.uphill.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** All the way round the wheel, starting and ending at red. */
internal val HUES = (0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }

/** Hue in degrees, then saturation and brightness from 0 to 1. */
internal data class Hsv(val hue: Float, val saturation: Float, val brightness: Float) {
    fun rgb(): Int = Color.hsv(hue, saturation, brightness).toArgb() and 0xFFFFFF

    companion object {
        fun of(rgb: Int): Hsv {
            val (r, g, b) = listOf(16, 8, 0).map { ((rgb shr it) and 0xFF) / 255f }
            val top = maxOf(r, g, b)
            val span = top - minOf(r, g, b)
            val sixth = when {
                span == 0f -> 0f
                top == r -> ((g - b) / span + 6f) % 6f
                top == g -> (b - r) / span + 2f
                else -> (r - g) / span + 4f
            }
            return Hsv((sixth * 60f) % 360f, if (top == 0f) 0f else span / top, top)
        }
    }
}

/** Any colour at all: around the wheel for the colour, toward its middle for paler, the slider for darker. */
@Composable
internal fun ColorWheelDialog(title: String, start: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    // Kept as hue and so on while it is open: black has no hue, so going through RGB would lose it.
    var color by remember { mutableStateOf(Hsv.of(start)) }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(24.dp)).background(if (P.dark) P.surface else P.bg).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = Type.title, color = P.text, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp))
            Wheel(color, Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(1f)) { color = it }
            Text("Brightness", style = Type.caption, color = P.textSecondary, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
            Slider(
                value = color.brightness,
                onValueChange = { color = color.copy(brightness = it) },
                colors = SliderDefaults.colors(thumbColor = P.primary, activeTrackColor = P.primary, inactiveTrackColor = P.surfaceStrong),
                modifier = Modifier.semantics { contentDescription = "Brightness" },
            )
            PrimaryButton("Use this color", Modifier.padding(top = 8.dp)) {
                onPick(color.rgb())
                onClose()
            }
        }
    }
}

@Composable
private fun Wheel(color: Hsv, modifier: Modifier, onChange: (Hsv) -> Unit) {
    val latest by androidx.compose.runtime.rememberUpdatedState(color)
    Canvas(
        modifier.semantics { contentDescription = "Color wheel" }.pointerInput(Unit) {
            awaitEachGesture {
                fun pick(at: Offset) {
                    val dx = at.x - size.width / 2f
                    val dy = at.y - size.height / 2f
                    val angle = (atan2(dy, dx) * 180f / PI.toFloat() + 360f) % 360f
                    // Dragging past the rim keeps following the angle. Black shows no colour, so picking one brightens it.
                    onChange(Hsv(angle, (hypot(dx, dy) / (min(size.width, size.height) / 2f)).coerceAtMost(1f), if (latest.brightness < 0.05f) 1f else latest.brightness))
                }
                val down = awaitFirstDown()
                down.consume()
                pick(down.position)
                drag(down.id) { it.consume(); pick(it.position) }
            }
        },
    ) {
        val radius = size.minDimension / 2
        drawCircle(Brush.sweepGradient(HUES))
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f))))
        drawCircle(Color.Black.copy(alpha = 1f - color.brightness))
        val angle = color.hue * PI.toFloat() / 180f
        val at = center + Offset(cos(angle), sin(angle)) * (color.saturation * radius)
        drawCircle(solid(color.rgb()), 11.dp.toPx(), at)
        drawCircle(Color.White, 11.dp.toPx(), at, style = Stroke(3.dp.toPx()))
        drawCircle(Color.Black.copy(alpha = 0.35f), 13.dp.toPx(), at, style = Stroke(1.dp.toPx()))
    }
}
