package com.uphill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.data.bestStreak
import com.uphill.app.data.durationText
import com.uphill.app.data.focusByDay
import com.uphill.app.data.week
import com.uphill.app.data.weekStart
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The days behind you: streaks, and a calendar in which every finished day is a full circle. */
@Composable
fun ClimbsScreen(state: AppState, today: LocalDate, navigator: Navigator) {
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var picked by remember { mutableStateOf(today) }
    // Home leads here to a certain week, already open.
    var week by remember { mutableStateOf(navigator.week ?: weekStart(today)) }
    var open by remember { mutableStateOf(navigator.week != null) }
    LaunchedEffect(Unit) { navigator.week = null }
    val focus = remember(state.focused) { state.focusByDay() }
    val inMonth = state.summits.count { it.startsWith("$month") }
    val focusInMonth = focus.filterKeys { YearMonth.from(it) == month }.values.sum()
    val first = remember(state.summits, state.focused, state.tasks) {
        listOfNotNull(state.summits.minOrNull()?.let(LocalDate::parse), focus.keys.minOrNull(), state.tasks.minOfOrNull { it.date }?.let(LocalDate::parse), today).min()
    }

    Column(Modifier.fillMaxSize().background(P.bg).verticalScroll(rememberScrollState())) {
        ScreenHeader("Climbs", if (state.summits.isEmpty()) "Finish every task of a day and it shows up here" else "Every day you reached the top")
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Figure("${state.streak(today)}", "day streak", Modifier.weight(1f))
            Figure("${state.bestStreak()}", "best streak", Modifier.weight(1f))
            Figure("${state.summits.size}", if (state.summits.size == 1) "day finished" else "days finished", Modifier.weight(1f))
        }
        WeekLook(state, state.week(week, today), today, open, { open = it }) {
            // Tasks are kept for some weeks only, and without them there is nothing to look back on.
            Arrow(Icons.Back, "Earlier week", week > weekStart(maxOf(first, today.minusDays(TaskStore.KEEP_DAYS - 6)))) { week = week.minusDays(7) }
            Arrow(Icons.Forward, "Later week", week < weekStart(today)) { week = week.plusDays(7) }
        }

        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 24.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)), style = Type.title, color = P.text)
                Text(
                    (if (inMonth == 1) "1 day finished" else "$inMonth days finished") + if (focusInMonth > 0) " \u00B7 ${durationText(focusInMonth)} of focus" else "",
                    style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(top = 2.dp),
                )
            }
            Arrow(Icons.Back, "Earlier month", month > YearMonth.from(first)) { month = month.minusMonths(1) }
            Arrow(Icons.Forward, "Later month", month < YearMonth.from(today)) { month = month.plusMonths(1) }
        }
        // As wide as the pane on a phone; on a computer the circles would grow silly.
        Column(Modifier.padding(horizontal = 12.dp).widthIn(max = 460.dp).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth()) {
                "MTWTFSS".forEach { Text("$it", style = Type.small, color = P.textTertiary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(vertical = 6.dp)) }
            }
            val lead = month.atDay(1).dayOfWeek.ordinal
            (0 until (lead + month.lengthOfMonth() + 6) / 7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    (0..6).forEach { column ->
                        val n = week * 7 + column - lead + 1
                        if (n !in 1..month.lengthOfMonth()) Box(Modifier.weight(1f)) else {
                            val day = month.atDay(n)
                            DayCircle(
                                day, finished = "$day" in state.summits, started = state.tasksOn(day).any { it.done }, isToday = day == today,
                                picked = day == picked, future = day > today, Modifier.weight(1f),
                            ) { picked = day }
                        }
                    }
                }
            }
        }
        DayDetail(state, picked, focus[picked] ?: 0, today)
        VSpace(24.dp)
    }
}

@Composable
private fun Figure(number: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(P.surface).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(number, style = Type.display, color = P.text)
        Text(label, style = Type.small, color = P.textSecondary, maxLines = 1)
    }
}

@Composable
private fun Arrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(M.hit).alpha(if (enabled) 1f else 0.25f).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = P.text, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun DayCircle(day: LocalDate, finished: Boolean, started: Boolean, isToday: Boolean, picked: Boolean, future: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val state = if (finished) "finished" else if (started) "partly done" else "not finished"
    Box(
        modifier.aspectRatio(1f).padding(3.dp).clip(CircleShape)
            .border(2.dp, if (picked) P.text else Color.Transparent, CircleShape)
            .clickable(enabled = !future, onClick = onPick)
            .padding(4.dp).clip(CircleShape)
            .background(if (finished) P.accent else if (started) P.surfaceStrong else Color.Transparent)
            .semantics {
                selected = picked
                contentDescription = day.format(DateTimeFormatter.ofPattern("MMMM d", Locale.ENGLISH)) + ", " + state
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${day.dayOfMonth}",
            style = Type.caption.copy(fontWeight = if (finished || isToday) FontWeight.Bold else FontWeight.Normal),
            color = if (finished) Color.Black else if (future) P.textTertiary else if (isToday) P.text else P.textSecondary,
        )
    }
}

@Composable
private fun DayDetail(state: AppState, day: LocalDate, focus: Int, today: LocalDate) {
    val tasks = state.listOn(day)
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(P.surface).padding(16.dp)) {
        Text(if (day == today) "Today" else day.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.ENGLISH)), style = Type.body.copy(fontWeight = FontWeight.Bold), color = P.text)
        val facts = buildList {
            if ("$day" in state.summits) add("Reached the top")
            else if (tasks.isNotEmpty()) add("${tasks.count { it.done }} of ${tasks.size} done")
            else add("No finished climb")
            if (focus > 0) add("${durationText(focus)} of focus")
        }
        Text(facts.joinToString(" \u00B7 "), style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(top = 2.dp))
        tasks.forEach { task ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (task.done) IconBadge(Icons.Check, filled = true, size = 18.dp, description = "Done")
                else Box(Modifier.size(18.dp).border(1.5.dp, P.textTertiary, CircleShape))
                Text(task.title, style = Type.caption, color = P.text, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
}
