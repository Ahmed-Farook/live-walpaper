package com.uphill.app.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.scene.Frame
import com.uphill.app.scene.SceneAnimator
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import kotlinx.coroutines.delay

// ---------------------------------------------------------------- tokens

/**
 * A monochrome system in the spirit of Uber's: black and white, a few greys, strong type.
 * The only colour is the scene's amber, used for progress.
 */
@Immutable
data class Palette(
    val bg: Color,
    val surface: Color,
    val surfaceStrong: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val divider: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color = Color(0xFFF2A33A),
    val dark: Boolean,
)

private val Light = Palette(
    bg = Color(0xFFFFFFFF), surface = Color(0xFFF3F3F3), surfaceStrong = Color(0xFFE2E2E2),
    text = Color(0xFF000000), textSecondary = Color(0xFF5E5E5E), textTertiary = Color(0xFF9E9E9E),
    divider = Color(0xFFEAEAEA), primary = Color(0xFF000000), onPrimary = Color(0xFFFFFFFF), dark = false,
)

private val Dark = Palette(
    bg = Color(0xFF000000), surface = Color(0xFF161616), surfaceStrong = Color(0xFF2A2A2A),
    text = Color(0xFFFFFFFF), textSecondary = Color(0xFFAFAFAF), textTertiary = Color(0xFF6E6E6E),
    divider = Color(0xFF1F1F1F), primary = Color(0xFFFFFFFF), onPrimary = Color(0xFF000000), dark = true,
)

val LocalPalette = staticCompositionLocalOf { Light }

val P: Palette @Composable get() = LocalPalette.current

object Type {
    val display = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp, lineHeight = 40.sp)
    val title = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
    val body = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.1).sp)
    val caption = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal)
    val small = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
    val label = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp)
}

@Composable
fun UphillTheme(content: @Composable () -> Unit) {
    val palette = if (isSystemInDarkTheme()) Dark else Light
    val scheme = if (palette.dark) {
        darkColorScheme(primary = palette.primary, onPrimary = palette.onPrimary, background = palette.bg, surface = palette.bg, onSurface = palette.text)
    } else {
        lightColorScheme(primary = palette.primary, onPrimary = palette.onPrimary, background = palette.bg, surface = palette.bg, onSurface = palette.text)
    }
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

// ---------------------------------------------------------------- icons (Material Symbols paths, Apache 2.0)

private fun icon(name: String, d: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black))
        .build()

object Icons {
    val Home = icon("home", "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z")
    val Timer = icon(
        "timer",
        "M15,1H9v2h6V1zM11,14h2V8h-2v6zM19.03,7.39l1.42,-1.42c-0.43,-0.51 -0.9,-0.99 -1.41,-1.41l-1.42,1.42C16.07,4.74 14.12,4 12,4c-4.97,0 -9,4.03 -9,9s4.02,9 9,9 9,-4.03 9,-9c0,-2.12 -0.74,-4.07 -1.97,-5.61zM12,20c-3.87,0 -7,-3.13 -7,-7s3.13,-7 7,-7 7,3.13 7,7 -3.13,7 -7,7z",
    )
    val Tune = icon(
        "tune",
        "M3,17v2h6v-2L3,17zM3,5v2h10L13,5L3,5zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2L3,11v2h4v2h2L9,9L7,9zM21,13v-2L11,11v2h10zM15,9h2L17,7h4L21,5h-4L17,3h-2v6z",
    )
    val Check = icon("check", "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")
    val Close = icon("close", "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z")
    val Add = icon("add", "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    val Play = icon("play", "M8,5v14l11,-7z")
}

// ---------------------------------------------------------------- scene

/**
 * The scene as a rounded hero card. It animates on its own: when a task is checked off the
 * boulder is pushed to its new place; then it rests and only refreshes the light.
 */
@Composable
fun SceneCard(state: AppState, modifier: Modifier = Modifier, overlay: @Composable BoxScope.() -> Unit = {}) {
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
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF140803))) {
        Canvas(Modifier.matchParentSize()) {
            val f = frame ?: return@Canvas
            drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, f) }
        }
        overlay()
    }
}

// ---------------------------------------------------------------- components

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.display, color = P.text)
            if (subtitle != null) Text(subtitle, style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}

@Composable
fun SectionTitle(title: String, trailing: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Type.title, color = P.text, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = Type.caption, color = P.textSecondary)
    }
}

/** Full-width primary button: solid black (white in dark mode), like Uber's. */
@Composable
fun PrimaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) P.primary else P.surfaceStrong)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Type.body.copy(fontWeight = FontWeight.Bold), color = if (enabled) P.onPrimary else P.textTertiary)
    }
}

@Composable
fun SecondaryButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(P.surface).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Type.body.copy(fontWeight = FontWeight.Bold), color = P.text)
    }
}

/** A small pill button, for actions inside rows and banners. */
@Composable
fun PillButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = Type.label,
        color = if (primary) P.onPrimary else P.text,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (primary) P.primary else P.surfaceStrong)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}

/** Segmented control: a grey track with the selected option raised on a white (or dark) thumb. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(P.surface).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (on) (if (P.dark) P.surfaceStrong else Color.White) else Color.Transparent)
                    .clickable { onSelect(o) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = Type.label, color = if (on) P.text else P.textSecondary)
            }
        }
    }
}

@Composable
fun IconBadge(icon: ImageVector, filled: Boolean, size: Dp = 40.dp, description: String? = null, onClick: (() -> Unit)? = null) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(50))
            .background(if (filled) P.primary else P.surface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (filled) P.onPrimary else P.text, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun Divider(start: Dp = 20.dp) {
    Box(Modifier.fillMaxWidth().padding(start = start).height(1.dp).background(P.divider))
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

fun View.confirmHaptic() {
    performHapticFeedback(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
    )
}
