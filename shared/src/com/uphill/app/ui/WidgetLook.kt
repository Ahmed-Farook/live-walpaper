package com.uphill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.LightMode
import com.uphill.app.data.TaskStore
import com.uphill.app.data.WidgetPalette
import com.uphill.app.data.WidgetTheme
import com.uphill.app.data.contrast
import com.uphill.app.data.quarterNow
import com.uphill.app.data.widgetPalette
import kotlin.math.roundToInt

internal fun solid(rgb: Int) = Color(0xFF000000L or rgb.toLong())

/** Everything the widget is drawn with, mixed from its [palette]. The Mac widget mixes the same. */
class WidgetColors(palette: WidgetPalette, opacity: Int) {
    val solid = solid(palette.background)
    val background = solid.copy(alpha = opacity.coerceIn(0, 100) / 100f)
    val text = solid(palette.text)
    /** Mixed rather than see-through: Android ignores transparency when it tints the circles. */
    val muted = lerp(solid, text, 0.62f)
    val circle = solid(palette.circle)
}

/** The three things that can have a colour of their own, each with a few that suit the scene. */
private enum class Part(val label: String, val choices: List<Int>) {
    BACKGROUND("Background", listOf(0x140C07, 0x141B33, 0x3B2238, 0x1E3A2B, 0xFFF4DC)),
    TEXT("Text", listOf(0xFFFFFF, 0xF7EEE1, 0xC9D7F7, 0x5A2C0A, 0x17100B)),
    CIRCLE("Circles", listOf(0xF2A33A, 0xFFA98F, 0x9DB5E8, 0x6FCF97, 0xA8570F));

    fun of(p: WidgetPalette) = when (this) { BACKGROUND -> p.background; TEXT -> p.text; CIRCLE -> p.circle }
    fun put(p: WidgetPalette, rgb: Int) = when (this) {
        BACKGROUND -> p.copy(background = rgb)
        TEXT -> p.copy(text = rgb)
        CIRCLE -> p.copy(circle = rgb)
    }
}

/**
 * The widget's colours, with a preview over the scene it may well sit on: one tap for a theme, or a
 * colour for each part. [seeThrough] is false where the system decides how solid widgets are.
 */
@Composable
fun WidgetLook(state: AppState, seeThrough: Boolean = true) {
    val settings = state.settings
    // Follows the finger here; the real widget is only redrawn once it lifts.
    var opacity by remember(settings.widgetOpacity) { mutableFloatStateOf(settings.widgetOpacity.toFloat()) }
    var part by remember { mutableStateOf(Part.BACKGROUND) }
    var wheel by remember { mutableStateOf(false) }
    val palette = settings.widgetPalette(quarterNow())
    val theme = settings.widgetTheme

    val hour = if (theme == WidgetTheme.AUTO || theme == WidgetTheme.CUSTOM) null else theme.hour
    WidgetOverScene(state, hour, WidgetColors(palette, if (seeThrough) opacity.roundToInt() else 100), Modifier.padding(horizontal = 16.dp).padding(top = 12.dp))

    Label("Theme")
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (WidgetTheme.entries - WidgetTheme.CUSTOM).forEach { t ->
            ThemeChip(t, t == theme, state.settings.light == LightMode.LAMP, Modifier.weight(1f)) { TaskStore.setWidgetTheme(t) }
        }
    }
    if (theme == WidgetTheme.AUTO) {
        Text(
            if (settings.light == LightMode.LAMP) "Matches the warm lamp. With Scene light on Follow the clock, it changes through the day."
            else "Changes with the wallpaper, from dawn to night.",
            style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
        )
    }

    Label("Your own colors")
    Column(Modifier.padding(horizontal = 16.dp)) {
        Segmented(Part.entries, part, { it.label }, { part = it })
        val current = part.of(palette)
        fun choose(rgb: Int) = TaskStore.setWidgetColors(part.put(palette, rgb))
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            part.choices.forEach { rgb ->
                val color = solid(rgb)
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(color).border(1.dp, P.textTertiary, CircleShape)
                        .clickable { choose(rgb) }.semantics { contentDescription = "${part.label} #%06X".format(rgb) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (rgb == current) {
                        Icon(Icons.Check, "Selected", tint = if (color.luminance() < 0.4f) Color.White else Color.Black, modifier = Modifier.size(20.dp))
                    }
                }
            }
            // The wheel, which holds the current colour when that is none of the five.
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Brush.sweepGradient(HUES)).clickable { wheel = true }
                    .semantics { contentDescription = "Any color" },
                contentAlignment = Alignment.Center,
            ) {
                if (current !in part.choices) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(solid(current)).border(2.dp, Color.White, CircleShape))
                }
            }
        }
        if (contrast(palette.background, palette.text) < 3f || contrast(palette.background, palette.circle) < 2f) {
            Text(
                "These colors are close together, so the widget may be hard to read.",
                style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(horizontal = 4.dp).padding(top = 12.dp),
            )
        }
        if (wheel) {
            ColorWheelDialog("${part.label} color", current, onPick = { choose(it) }, onClose = { wheel = false })
        }
    }

    if (!seeThrough) return
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp)) {
        Text("Opacity", style = Type.body, color = P.text, modifier = Modifier.weight(1f))
        Text("${opacity.roundToInt()}%", style = Type.body, color = P.textSecondary)
    }
    Slider(
        value = opacity,
        onValueChange = { opacity = it },
        onValueChangeFinished = { TaskStore.setWidgetOpacity(opacity.roundToInt()) },
        valueRange = 0f..100f,
        colors = SliderDefaults.colors(thumbColor = P.primary, activeTrackColor = P.primary, inactiveTrackColor = P.surfaceStrong),
        modifier = Modifier.padding(horizontal = 16.dp).semantics { contentDescription = "Widget opacity" },
    )
}

/** The widget as it looks over the wallpaper at [hour], or now. */
@Composable
internal fun WidgetOverScene(state: AppState, hour: Float?, colors: WidgetColors, modifier: Modifier = Modifier) =
    SceneCard(state, modifier.fillMaxWidth().height(180.dp), hour) { Preview(colors, Modifier.align(Alignment.Center).padding(horizontal = 28.dp)) }

@Composable
private fun Label(text: String) =
    Text(text, style = Type.body, color = P.text, modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 10.dp))

@Composable
private fun Preview(colors: WidgetColors, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.background).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Today's climb", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("50%", color = colors.circle, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Icon(Icons.Add, null, tint = colors.circle, modifier = Modifier.padding(start = 8.dp).size(24.dp))
        }
        listOf("Write the report" to false, "Morning walk" to true).forEach { (title, done) ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape)
                        .then(if (done) Modifier.background(colors.circle) else Modifier.border(2.dp, colors.circle, CircleShape)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Icon(Icons.Check, null, tint = colors.solid, modifier = Modifier.size(16.dp))
                }
                Text(title, color = if (done) colors.muted else colors.text, fontSize = 17.sp, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

/** A theme as a tiny widget. Auto shows the colours it moves through. */
@Composable
private fun ThemeChip(theme: WidgetTheme, selected: Boolean, lamp: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val auto = theme == WidgetTheme.AUTO
    val colors = WidgetColors(theme.palette, 100)
    val back = if (auto && !lamp) {
        Brush.linearGradient(listOf(WidgetTheme.DAWN, WidgetTheme.DAY, WidgetTheme.DUSK, WidgetTheme.NIGHT).map { solid(it.palette.background) })
    } else Brush.linearGradient(listOf(colors.solid, colors.solid))
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(back)
                .border(if (selected) 2.5.dp else 1.dp, if (selected) P.primary else P.surfaceStrong, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(colors.circle))
                Box(Modifier.size(width = 18.dp, height = 4.dp).clip(CircleShape).background(colors.text))
            }
        }
        Text(theme.label, style = Type.small, color = if (selected) P.text else P.textSecondary, modifier = Modifier.padding(top = 6.dp))
    }
}
