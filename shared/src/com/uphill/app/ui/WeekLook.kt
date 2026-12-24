package com.uphill.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.Week
import com.uphill.app.data.WidgetTheme
import com.uphill.app.data.durationText
import com.uphill.app.data.weekText
import com.uphill.app.platform.rememberPictureActions
import com.uphill.app.scene.Frame
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

/** 3 days finished · 14 tasks done · 2 h of focus. */
fun weekFacts(week: Week): String =
    if (week.tasksDone == 0 && week.finished.isEmpty() && week.focus == 0) "Nothing finished yet" else listOfNotNull(
        daysFinished(week),
        if (week.tasksDone == 1) "1 task done" else "${week.tasksDone} tasks done",
        if (week.focus > 0) "${durationText(week.focus)} of focus" else null,
    ).joinToString(" \u00B7 ")

private fun daysFinished(week: Week) = if (week.finished.size == 1) "1 day finished" else "${week.finished.size} days finished"

/** One week in a line, which opens into a picture to keep or share. */
@Composable
fun WeekLook(state: AppState, week: Week, today: LocalDate, open: Boolean, onOpen: (Boolean) -> Unit, arrows: @Composable () -> Unit) {
    val actions = rememberPictureActions()
    val scope = rememberCoroutineScope()
    val picture = rememberGraphicsLayer()
    var said by remember(week.start, open) { mutableStateOf<String?>(null) }
    val worth = week.tasksDone > 0
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(P.surface).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (today <= week.end) "This week" else if (today <= week.end.plusDays(7)) "Last week" else weekText(week.start),
                style = Type.title, color = P.text, modifier = Modifier.weight(1f),
            )
            arrows()
        }
        Text(weekFacts(week), style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(end = 12.dp))
        AnimatedVisibility(open && worth) {
            Box(Modifier.padding(top = 14.dp, end = 12.dp).widthIn(max = 360.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
                WeekPicture(
                    state, week,
                    Modifier.drawWithContent {
                        // The same drawing, always as large when saved, whatever the screen.
                        val k = PICTURE_WIDTH / size.width
                        picture.record(IntSize(PICTURE_WIDTH, PICTURE_WIDTH * 5 / 4)) { scale(k, Offset.Zero) { this@drawWithContent.drawContent() } }
                        scale(1 / k, Offset.Zero) { drawLayer(picture) }
                    },
                )
            }
        }
        if (worth) Row(Modifier.padding(top = 12.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!open) PillButton("Look back", primary = true) { onOpen(true) }
            else {
                actions.forEachIndexed { i, action ->
                    PillButton(action.label, primary = i == 0) {
                        scope.launch { said = action.run(picture.toImageBitmap(), "Uphill week ${week.start}.png") }
                    }
                }
                PillButton("Close", primary = false) { onOpen(false) }
            }
        }
        said?.let { Text(it, style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(top = 8.dp, end = 12.dp)) }
    }
}

private const val PICTURE_WIDTH = 1080

/** The week as a poster: how far up the hill it got, its days and its figures, in the colours of the scene. */
@Composable
fun WeekPicture(state: AppState, week: Week, modifier: Modifier = Modifier) {
    val target = SceneModel.target(state)
    val colors = if (target.lamp) WidgetTheme.lamp(target.scene) else WidgetTheme.at(target.hour)
    val text = Color(0xFF000000L or colors.text.toLong())
    val soft = text.copy(alpha = 0.72f)
    val accent = Color(0xFF000000L or colors.circle.toLong())
    val back = Color(0xFF000000L or colors.background.toLong())
    val words = "${weekText(week.start)}: ${weekFacts(week)}"
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(0.8f).clearAndSetSemantics { contentDescription = words }) {
        // It is 360 units wide on every screen, and its text doesn't follow the phone's font size.
        CompositionLocalProvider(LocalDensity provides Density(constraints.maxWidth / 360f, 1f)) {
            Column(Modifier.fillMaxSize().background(back)) {
                val renderer = remember { SceneRenderer() }
                val frame = Frame(week.share, target.hour, 0f, pushing = week.share < 1f, dust = 0f, mist = 0f, cairns = week.finished.size, lamp = target.lamp, scene = target.scene)
                Canvas(Modifier.fillMaxWidth().height(250.dp).clipToBounds()) { drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, frame) } }
                Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 14.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(daysFinished(week), color = text, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, maxLines = 1, modifier = Modifier.weight(1f))
                        Text(weekText(week.start), color = soft, fontSize = 13.sp, lineHeight = 22.sp, maxLines = 1)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        (0L..6L).forEach { i ->
                            val full = week.start.plusDays(i) in week.finished
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).then(if (full) Modifier.background(accent) else Modifier.border(1.5.dp, text.copy(alpha = 0.35f), CircleShape)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (full) Icon(Icons.Check, null, tint = back, modifier = Modifier.size(19.dp))
                                else Text("MTWTFSS"[i.toInt()].toString(), color = soft, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        buildList {
                            add("${week.tasksDone}" to if (week.tasksDone == 1) "task done" else "tasks done")
                            if (week.focus > 0) add((if (week.focus < 60) "${week.focus}m" else "${week.focus / 60}h" + if (week.focus % 60 > 0) " ${week.focus % 60}m" else "") to "of focus")
                            week.best?.let { add(it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) to "best day") }
                        }.forEach { (number, label) ->
                            Column(Modifier.weight(1f)) {
                                Text(number, color = accent, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(label, color = soft, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Row {
                        Text("Uphill", color = text, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("getuphill.vercel.app", color = soft, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.End)
                    }
                }
            }
        }
    }
}
