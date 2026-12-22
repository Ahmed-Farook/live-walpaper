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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.Settings
import com.uphill.app.data.TaskStore
import kotlin.math.roundToInt

private val COLORS = listOf(
    "Ember" to 0x140C07, "Black" to 0x000000, "Slate" to 0x26323D, "Forest" to 0x1E3A2B,
    "Plum" to 0x3B2140, "Amber" to 0xF2A33A, "Sand" to 0xF3E6D3, "White" to 0xFFFFFF,
)

/** The widget's colours, all following from the background the user picked. The widgets themselves use the same. */
class WidgetColors(settings: Settings) {
    private val solid = Color(0xFF000000L or settings.widgetColor.toLong())
    private val onDark = solid.luminance() < 0.4f
    val background = solid.copy(alpha = settings.widgetOpacity.coerceIn(0, 100) / 100f)
    val text = if (onDark) Color(0xFFF7EEE1) else Color(0xFF17100B)
    /** Mixed rather than see-through: Android ignores transparency when it tints the circles. */
    val muted = lerp(solid, text, 0.62f)
    val accent = if (onDark) Color(0xFFF2A33A) else Color(0xFF9A5200)
    val onAccent = if (onDark) Color(0xFF17100B) else Color.White
}

/** The widget's background colour and opacity, with a preview over the scene it may well sit on. */
@Composable
fun WidgetLook(state: AppState, seeThrough: Boolean = true) {
    val settings = if (seeThrough) state.settings else state.settings.copy(widgetOpacity = 100)
    // Follows the finger here; the real widget is only redrawn once it lifts.
    var opacity by remember(settings.widgetOpacity) { mutableFloatStateOf(settings.widgetOpacity.toFloat()) }
    val colors = WidgetColors(settings.copy(widgetOpacity = opacity.roundToInt()))

    SceneCard(state, Modifier.padding(horizontal = 16.dp).padding(top = 16.dp).fillMaxWidth().height(180.dp)) {
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = 28.dp).fillMaxWidth()
                .clip(RoundedCornerShape(20.dp)).background(colors.background).padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row {
                Text("Today's climb", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("50%", color = colors.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            listOf("Morning walk" to true, "Write the report" to false).forEach { (title, done) ->
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape)
                            .then(if (done) Modifier.background(colors.accent) else Modifier.border(2.dp, colors.muted, CircleShape)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) Icon(Icons.Check, null, tint = colors.onAccent, modifier = Modifier.size(16.dp))
                    }
                    Text(title, color = if (done) colors.muted else colors.text, fontSize = 17.sp, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
    }

    Text("Color", style = Type.body, color = P.text, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 10.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        COLORS.forEach { (name, rgb) ->
            val color = Color(0xFF000000L or rgb.toLong())
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(color)
                    .border(1.dp, P.textTertiary, CircleShape)
                    .clickable { TaskStore.setWidget(rgb, state.settings.widgetOpacity) }
                    .semantics { contentDescription = "$name widget" },
                contentAlignment = Alignment.Center,
            ) {
                if (rgb == settings.widgetColor) {
                    Icon(Icons.Check, "Selected", tint = if (color.luminance() < 0.4f) Color.White else Color.Black, modifier = Modifier.size(20.dp))
                }
            }
        }
    }

    if (!seeThrough) return
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
        Text("Opacity", style = Type.body, color = P.text, modifier = Modifier.weight(1f))
        Text("${opacity.roundToInt()}%", style = Type.body, color = P.textSecondary)
    }
    Slider(
        value = opacity,
        onValueChange = { opacity = it },
        onValueChangeFinished = { TaskStore.setWidget(settings.widgetColor, opacity.roundToInt()) },
        valueRange = 0f..100f,
        colors = SliderDefaults.colors(thumbColor = P.primary, activeTrackColor = P.primary, inactiveTrackColor = P.surfaceStrong),
        modifier = Modifier.padding(horizontal = 16.dp).semantics { contentDescription = "Widget opacity" },
    )
}
