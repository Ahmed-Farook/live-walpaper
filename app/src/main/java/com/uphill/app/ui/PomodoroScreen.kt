package com.uphill.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import kotlinx.coroutines.delay

val FOCUS_LENGTHS = listOf(15, 25, 45, 60)

@Composable
fun PomodoroScreen(state: AppState, contentPadding: PaddingValues) {
    val focus = state.focus
    val tasks = state.tasksOn(TaskStore.today())
    val open = tasks.filter { !it.done }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var justFinished by remember { mutableStateOf<String?>(null) }
    val view = LocalView.current

    // Tick each second while the timer runs; settle() completes the task when time is up.
    LaunchedEffect(focus) {
        while (focus != null) {
            now = System.currentTimeMillis()
            if (now >= focus.endsAt) {
                justFinished = tasks.firstOrNull { it.id == focus.taskId }?.title
                view.confirmHaptic()
                TaskStore.settle()
                break
            }
            delay(250)
        }
    }

    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    val pick = open.firstOrNull { it.id == selected } ?: open.firstOrNull()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Lightbox(state, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp).fillMaxWidth().aspectRatio(1.7f))

        if (focus != null) {
            val task = tasks.firstOrNull { it.id == focus.taskId }
            val total = (focus.endsAt - focus.startedAt).coerceAtLeast(1)
            val left = (focus.endsAt - now).coerceAtLeast(0)
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Ring(1f - left.toFloat() / total, Modifier.size(230.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "%d:%02d".format(left / 60_000, (left / 1000) % 60),
                        color = Cream, fontSize = 52.sp, fontFamily = FontFamily.Serif,
                    )
                    Text("pushing", color = Muted, fontSize = 14.sp, letterSpacing = 3.sp)
                }
            }
            Text(
                task?.title ?: "",
                color = Cream, fontSize = 18.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                PillButton("Give up", primary = false) { TaskStore.stopFocus() }
            }
        } else {
            Text("POMODORO", style = Heading, modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp))
            justFinished?.let {
                Text(
                    "Done: \"$it\". The boulder moved up.",
                    color = Amber, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 22.dp),
                )
            }
            if (open.isEmpty()) {
                Text(
                    if (tasks.isEmpty()) "Add a task on Home, then come back to focus on it."
                    else "Every rock is up the hill today. Rest.",
                    color = Muted, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 22.dp),
                )
            } else {
                Text("What are you pushing?", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 22.dp))
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    open.forEach { t ->
                        val on = t.id == pick?.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Surface)
                                .border(1.dp, if (on) Amber else Line, RoundedCornerShape(16.dp))
                                .clickable { selected = t.id }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(18.dp).clip(CircleShape).border(2.dp, if (on) Amber else Muted, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(Amber)) }
                            Text(t.title, color = Cream, fontSize = 16.sp, modifier = Modifier.padding(start = 14.dp).weight(1f))
                            Text(t.weight.label, color = Muted, fontSize = 12.sp)
                        }
                    }
                }
                Text("Length", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 22.dp))
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FOCUS_LENGTHS.forEach { m ->
                        Chip("$m min", m == state.settings.focusMinutes, { TaskStore.setFocusMinutes(m) })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.Center) {
                    PillButton("Start pushing", primary = true) {
                        pick?.let {
                            justFinished = null
                            TaskStore.startFocus(it.id, state.settings.focusMinutes)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Ring(fraction: Float, modifier: Modifier) {
    Canvas(modifier) {
        val w = 10.dp.toPx()
        val inset = w / 2
        val arcSize = Size(size.width - w, size.height - w)
        drawArc(Line, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
        drawArc(Amber, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable
fun PillButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (primary) Bg else Cream,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (primary) Amber else Surface)
            .border(1.dp, if (primary) Amber else Line, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 13.dp),
    )
}
