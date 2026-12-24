package com.uphill.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uphill.app.data.CalendarEvent
import com.uphill.app.data.GoogleCalendar
import com.uphill.app.data.on
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

/** How many events to list before the rest has to be asked for: the tasks are what Home is about. */
private const val EVENTS_SHOWN = 3

/** What is on the user's calendar on [day]. Nothing at all when nothing is, or no calendar is connected. */
@Composable
internal fun Events(day: LocalDate, today: LocalDate) {
    val all by GoogleCalendar.events.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    EventList(all.on(day, ZoneId.systemDefault()), day, if (day == today) now else null, ZoneId.systemDefault())
}

/** [now] is null when [day] isn't today, where nothing has passed yet. */
@Composable
internal fun EventList(events: List<CalendarEvent>, day: LocalDate, now: Long?, zone: ZoneId) {
    if (events.isEmpty()) return
    var whole by remember(day) { mutableStateOf(false) }
    val coming = events.filter { now == null || !it.isOver(now) }
    val short = coming.take(EVENTS_SHOWN)
    Column(
        Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 10.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)).background(P.surface).animateContentSize()
            // The button at the end brings enough room of its own.
            .padding(top = if (M.desktop) 8.dp else 10.dp, bottom = if (events.size > short.size) 2.dp else if (M.desktop) 8.dp else 10.dp),
    ) {
        if (short.isEmpty() && !whole) {
            Text("Nothing more on your calendar today", style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp))
        }
        (if (whole) events else short).forEach { event ->
            val over = now != null && event.isOver(now)
            val current = now != null && event.isNow(now)
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 16.dp, vertical = if (M.desktop) 4.dp else 5.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(if (current) P.accent else P.surfaceStrong))
                Text(
                    event.title, style = Type.caption, color = if (over) P.textTertiary else P.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp, end = 12.dp),
                )
                Text(if (current) "Now" else event.timeOn(day, zone), style = Type.label, color = if (over) P.textTertiary else if (current) P.text else P.textSecondary, maxLines = 1)
            }
        }
        if (events.size > short.size) {
            Box(
                Modifier.padding(horizontal = 6.dp).clip(RoundedCornerShape(10.dp)).clickable { whole = !whole }
                    .heightIn(min = if (M.desktop) 28.dp else 44.dp).padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(if (whole) "Show less" else "Show all ${events.size}", style = Type.label, color = P.textSecondary)
            }
        }
    }
}
