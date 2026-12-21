package com.uphill.app.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.scene.Frame
import com.uphill.app.scene.SceneAnimator
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import kotlinx.coroutines.delay

// Warm lightbox palette: dark wood, amber glow, paper cream.
val Bg = Color(0xFF120B07)
val Surface = Color(0xFF1C130D)
val Line = Color(0xFF33251B)
val Amber = Color(0xFFF2A33A)
val Glow = Color(0xFFFFC86A)
val Cream = Color(0xFFF3E6D3)
val Muted = Color(0xFF9C8B7A)
val FrameWood = Color(0xFF0A0503)

val Heading = TextStyle(
    fontFamily = FontFamily.Serif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 22.sp,
    letterSpacing = 5.sp,
    color = Cream,
)

/**
 * The scene in a dark frame, like the paper-cut lightbox. It animates on its own: when a task is
 * checked off, the boulder is pushed to its new place; then it rests and only refreshes the light.
 */
@Composable
fun Lightbox(state: AppState, modifier: Modifier = Modifier) {
    val renderer = remember { SceneRenderer() }
    val animator = remember { SceneAnimator() }
    // Draw the first frame straight away rather than waiting for the animation loop.
    var frame by remember { mutableStateOf<Frame?>(animator.step(SceneModel.target(state), 0f).first) }
    LaunchedEffect(state) {
        var last = 0L
        while (true) {
            val t = withFrameNanos { it }
            val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.1f)
            last = t
            val (f, animating) = animator.step(SceneModel.target(state), dt)
            frame = f
            if (!animating) {
                delay(30_000)
                last = 0L
            }
        }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(FrameWood)
            .border(1.dp, Line, RoundedCornerShape(14.dp))
            .padding(10.dp),
    ) {
        Canvas(Modifier.matchParentSize().clip(RoundedCornerShape(4.dp))) {
            val f = frame ?: return@Canvas
            drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, f) }
        }
    }
}

/** A rounded chip for picking one value from a few. */
@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        label,
        color = if (selected) Bg else Muted,
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Amber else Surface)
            .border(1.dp, if (selected) Amber else Line, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

fun View.confirmHaptic() {
    performHapticFeedback(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
    )
}
