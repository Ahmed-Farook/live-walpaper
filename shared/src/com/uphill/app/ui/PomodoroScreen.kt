package com.uphill.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import java.time.LocalDate
import kotlinx.coroutines.delay

private val FOCUS_LENGTHS = listOf(15, 25, 45, 60)

/** The usual lengths, or any other up to three hours. */
@Composable
fun FocusLength(minutes: Int, modifier: Modifier = Modifier) = NumberChoice(
    FOCUS_LENGTHS, minutes, { "$it min" }, unit = "minutes", range = 1..180, onSet = { TaskStore.setFocusMinutes(it) }, modifier = modifier,
)

/**
 * Focus on one task against the clock. [justFinished] is the title of a task whose session has just
 * run out; the app shell watches the clock, so a session ends on time whichever tab is open.
 */
@Composable
fun PomodoroScreen(
    state: AppState,
    today: LocalDate,
    navigator: Navigator,
    contentPadding: PaddingValues,
    showScene: Boolean,
    justFinished: String?,
    onStart: () -> Unit,
) {
    val focus = state.focus
    val tasks = state.tasksOn(today)
    val open = tasks.filter { !it.done }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(focus) {
        while (focus != null) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }

    var selected by rememberSaveable { mutableStateOf(navigator.picked) }
    LaunchedEffect(navigator.picked) {
        selected = navigator.picked ?: return@LaunchedEffect
        navigator.picked = null
    }
    val pick = open.firstOrNull { it.id == selected } ?: open.firstOrNull()

    Column(Modifier.fillMaxSize().background(P.bg).verticalScroll(rememberScrollState()).padding(contentPadding)) {
        if (focus != null) {
            val task = tasks.firstOrNull { it.id == focus.taskId }
            val total = (focus.endsAt - focus.startedAt).coerceAtLeast(1)
            val left = (focus.endsAt - now).coerceAtLeast(0)
            ScreenHeader("Focus", "Pushing one rock at a time")
            if (showScene) SceneCard(state, Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(1.9f))
            Box(Modifier.fillMaxWidth().padding(top = 28.dp), contentAlignment = Alignment.Center) {
                Ring(1f - left.toFloat() / total, Modifier.size(if (M.desktop) 220.dp else 248.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "%d:%02d".format(left / 60_000, (left / 1000) % 60),
                        style = Type.display.copy(fontSize = if (M.desktop) 48.sp else 56.sp, lineHeight = 60.sp, fontFeatureSettings = "tnum"),
                        color = P.text,
                    )
                    Text("remaining", style = Type.caption, color = P.textSecondary)
                }
            }
            Text(
                task?.title ?: "",
                style = Type.title,
                color = P.text,
                textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
            )
            SecondaryButton("End session", Modifier.padding(horizontal = 16.dp)) { TaskStore.stopFocus() }
        } else {
            ScreenHeader("Focus", "Pick a task. The climber pushes while you work.")
            justFinished?.let {
                Text(
                    "Done: $it. The boulder moved up.",
                    style = Type.body,
                    color = P.text,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp).fillMaxWidth()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(P.surface).padding(16.dp),
                )
            }
            if (open.isEmpty()) {
                if (showScene) SceneCard(state, Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(1.6f))
                Text(
                    if (tasks.isEmpty()) "Add a task on Home, then come back to focus on it."
                    else "Every task is done today. Enjoy the view.",
                    style = Type.body, color = P.textSecondary,
                    modifier = Modifier.padding(20.dp),
                )
            } else {
                SectionTitle("Task", modifier = Modifier.padding(bottom = 4.dp))
                open.forEach { t ->
                    val on = t.id == pick?.id
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = t.id }.padding(horizontal = 20.dp, vertical = M.rowPadding + 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Radio(on)
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text(t.title, style = Type.body, color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.weight.label, style = Type.caption, color = P.textSecondary)
                        }
                    }
                    Divider(start = M.textStart)
                }
                SectionTitle("Length", modifier = Modifier.padding(top = 24.dp, bottom = 12.dp))
                FocusLength(state.settings.focusMinutes, Modifier.padding(horizontal = 16.dp))
                VSpace(28.dp)
                PrimaryButton("Start ${state.settings.focusMinutes}-minute focus", Modifier.padding(horizontal = 16.dp)) {
                    pick?.let {
                        onStart()
                        TaskStore.startFocus(it.id, state.settings.focusMinutes)
                    }
                }
            }
        }
        VSpace(20.dp)
    }
}

@Composable
private fun Radio(on: Boolean) {
    val ring = if (on) P.primary else P.textTertiary
    Canvas(Modifier.size(M.check)) {
        val r = size.minDimension / 2
        if (on) {
            drawCircle(ring, r)
            drawCircle(if (ring.red > 0.5f) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White, r * 0.36f)
        } else {
            drawCircle(ring, r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun Ring(fraction: Float, modifier: Modifier) {
    val track = P.surfaceStrong
    val fill = P.accent
    Canvas(modifier) {
        val w = 12.dp.toPx()
        val inset = w / 2
        val arcSize = Size(size.width - w, size.height - w)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
        drawArc(fill, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
    }
}
