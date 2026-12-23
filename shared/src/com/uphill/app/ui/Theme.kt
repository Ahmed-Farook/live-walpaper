package com.uphill.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.ThemeMode
import com.uphill.app.scene.Frame
import com.uphill.app.scene.SceneAnimator
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

/** A window is seen beside others, so it sits a step above pure black. */
private val DesktopDark = Dark.copy(
    bg = Color(0xFF121212), surface = Color(0xFF1E1E1E), surfaceStrong = Color(0xFF323232),
    textSecondary = Color(0xFFA6A6A6), textTertiary = Color(0xFF7A7A7A), divider = Color(0xFF232323),
)

val LocalPalette = staticCompositionLocalOf { Light }

val P: Palette @Composable get() = LocalPalette.current

@Immutable
data class TypeScale(
    val display: TextStyle, val title: TextStyle, val body: TextStyle,
    val caption: TextStyle, val small: TextStyle, val label: TextStyle,
)

private val PhoneType = TypeScale(
    display = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp, lineHeight = 40.sp),
    title = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    body = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.1).sp),
    caption = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal),
    small = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    label = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp),
)

private val DesktopType = TypeScale(
    display = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, lineHeight = 36.sp),
    title = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    body = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.1).sp),
    caption = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp),
    small = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal),
    label = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
)

/** Sizes that depend on whether a finger or a pointer is doing the pressing. */
@Immutable
data class Metrics(
    val desktop: Boolean,
    val button: Dp, val segment: Dp, val field: Dp, val fieldButton: Dp,
    val check: Dp, val hit: Dp, val rowPadding: Dp, val corner: Dp,
) {
    /** Where a row's text starts, so dividers can line up with it. */
    val textStart: Dp get() = 20.dp + check + 16.dp
}

private val PhoneMetrics = Metrics(
    desktop = false, button = 56.dp, segment = 40.dp, field = 60.dp, fieldButton = 40.dp,
    check = 24.dp, hit = 44.dp, rowPadding = 12.dp, corner = 12.dp,
)

private val DesktopMetrics = Metrics(
    desktop = true, button = 42.dp, segment = 32.dp, field = 50.dp, fieldButton = 32.dp,
    check = 22.dp, hit = 34.dp, rowPadding = 12.dp, corner = 10.dp,
)

private val LocalType = staticCompositionLocalOf { PhoneType }
private val LocalMetrics = staticCompositionLocalOf { PhoneMetrics }

val Type: TypeScale @Composable get() = LocalType.current
val M: Metrics @Composable get() = LocalMetrics.current

/** [desktop] swaps in pointer-sized controls, smaller type, and hover shading instead of ripples. */
@Composable
fun UphillTheme(mode: ThemeMode = ThemeMode.SYSTEM, desktop: Boolean = false, content: @Composable () -> Unit) {
    val dark = if (mode == ThemeMode.SYSTEM) isSystemInDarkTheme() else mode == ThemeMode.DARK
    val palette = when {
        !dark -> Light
        desktop -> DesktopDark
        else -> Dark
    }
    val scheme = if (palette.dark) {
        darkColorScheme(primary = palette.primary, onPrimary = palette.onPrimary, background = palette.bg, surface = palette.bg, onSurface = palette.text)
    } else {
        lightColorScheme(primary = palette.primary, onPrimary = palette.onPrimary, background = palette.bg, surface = palette.bg, onSurface = palette.text)
    }
    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalType provides if (desktop) DesktopType else PhoneType,
        LocalMetrics provides if (desktop) DesktopMetrics else PhoneMetrics,
    ) {
        MaterialTheme(colorScheme = scheme) {
            if (desktop) CompositionLocalProvider(LocalIndication provides HoverShade, content = content) else content()
        }
    }
}

/** Shades a control lightly under the pointer and a little more while pressed. */
private object HoverShade : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1

    private class Node(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
        private val alpha = Animatable(0f)

        override fun onAttach() {
            coroutineScope.launch {
                var hovers = 0
                var presses = 0
                var focuses = 0
                source.interactions.collect { i ->
                    when (i) {
                        is HoverInteraction.Enter -> hovers++
                        is HoverInteraction.Exit -> hovers--
                        is PressInteraction.Press -> presses++
                        is PressInteraction.Release, is PressInteraction.Cancel -> presses--
                        is FocusInteraction.Focus -> focuses++
                        is FocusInteraction.Unfocus -> focuses--
                    }
                    val to = if (presses > 0) 0.18f else if (focuses > 0) 0.14f else if (hovers > 0) 0.08f else 0f
                    launch { alpha.animateTo(to, tween(120)) }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            // Mid-grey shows on black, white and every grey in between.
            if (alpha.value > 0f) drawRect(Color(0xFF808080), alpha = alpha.value)
        }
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
    val More = icon("more", "M6,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM18,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z")
    val Back = icon("back", "M15.41,7.41L14,6l-6,6 6,6 1.41,-1.41L10.83,12z")
    val Forward = icon("forward", "M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z")
    val Flag = icon("flag", "M14.4,6L14,4H5v17h2v-7h5.6l0.4,2h7V6z")
    val Play = icon("play", "M8,5v14l11,-7z")
}

// ---------------------------------------------------------------- scene

/**
 * The live scene, filling whatever space it is given. It animates on its own: when a task is checked
 * off the boulder is pushed to its new place; then it rests and only refreshes the light.
 */
@Composable
fun SceneView(state: AppState, modifier: Modifier = Modifier, hour: Float? = null) {
    // A given hour shows the scene in that light, whatever the clock says.
    fun target() = SceneModel.target(state).let { if (hour == null) it else it.copy(hour = hour, lamp = false) }
    val renderer = remember { SceneRenderer() }
    val animator = remember { SceneAnimator() }
    // Draw the first frame straight away rather than waiting for the animation loop.
    var frame by remember { mutableStateOf<Frame?>(animator.step(target(), 0f).first) }
    LaunchedEffect(state, hour) {
        var last = 0L
        while (true) {
            val t = withFrameNanos { it }
            val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.1f)
            last = t
            val target = target()
            val (f, animating) = animator.step(target, dt)
            val moved = f.progress != frame?.progress
            frame = f
            if (!animating) {
                delay(30_000)
                last = 0L
            } else if (target.focusing && !moved) {
                delay(33)
            }
        }
    }
    Canvas(modifier.background(Color(0xFF140803)).clipToBounds()) {
        val f = frame ?: return@Canvas
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, f) }
    }
}

/** The scene as a rounded hero card. */
@Composable
fun SceneCard(state: AppState, modifier: Modifier = Modifier, hour: Float? = null, overlay: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.clip(RoundedCornerShape(20.dp))) {
        SceneView(state, Modifier.matchParentSize(), hour)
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
            .height(M.button)
            .clip(RoundedCornerShape(M.corner))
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
        modifier.fillMaxWidth().height(M.button).clip(RoundedCornerShape(M.corner)).background(P.surface).clickable(onClick = onClick),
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
            .padding(horizontal = 16.dp, vertical = if (M.desktop) 6.dp else 9.dp),
    )
}

/** Segmented control: a grey track with the selected option raised on a white (or dark) thumb. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, track: Color = P.surface, thumb: Color = if (P.dark) P.surfaceStrong else Color.White) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(M.corner)).background(track).padding(if (M.desktop) 3.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(M.segment)
                    .clip(RoundedCornerShape(M.corner - 3.dp))
                    .background(if (on) thumb else Color.Transparent)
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
        Icon(icon, description, tint = if (filled) P.onPrimary else P.text, modifier = Modifier.size(size * 0.6f))
    }
}

@Composable
fun Divider(start: Dp = 20.dp) {
    Box(Modifier.fillMaxWidth().padding(start = start, end = if (M.desktop) 20.dp else 0.dp).height(1.dp).background(P.divider))
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))
