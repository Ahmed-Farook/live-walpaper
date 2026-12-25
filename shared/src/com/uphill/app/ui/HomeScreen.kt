package com.uphill.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.uphill.app.data.AppState
import com.uphill.app.data.Plan
import com.uphill.app.data.Repeat
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.data.dayName
import com.uphill.app.data.describe
import com.uphill.app.data.readPlan
import com.uphill.app.data.repeatOf
import com.uphill.app.data.timeText
import com.uphill.app.data.weekToShow
import com.uphill.app.platform.rememberFeedback
import com.uphill.app.platform.rememberNotifications
import com.uphill.app.scene.SceneModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Today's tasks, tomorrow's, or those of later days. The scene is always today's. [showScene] is false when the scene has its own pane beside this one. */
@Composable
fun HomeScreen(
    state: AppState,
    today: LocalDate,
    evening: Boolean,
    navigator: Navigator,
    contentPadding: PaddingValues,
    showScene: Boolean,
    addFocus: FocusRequester,
    onFocus: (Long) -> Unit,
) {
    val planning = navigator.list == LIST_TOMORROW
    val later = navigator.list == LIST_LATER
    val tomorrow = today.plusDays(1)
    val day = today.plusDays(navigator.list.toLong())
    val tasks = if (later) state.later(tomorrow) else state.listOn(day)
    var opened by remember(day) { mutableStateOf<Long?>(null) }
    /** The one opened to change its name, rather than for all that can be done with it. */
    var naming by remember(day) { mutableStateOf<Long?>(null) }
    val week = state.weekToShow(today, evening)
    val leftovers = state.leftovers(today).takeIf { navigator.list == LIST_TODAY }.orEmpty()
    val target = SceneModel.target(state)
    val cap = state.settings.dailyCap

    val list = rememberLazyListState()
    val sorter = remember(day) { Sorter(list) }
    // While one is dragged the list shows its new place, but only letting go makes it so.
    val shown = sorter.order?.let { order -> tasks.sortedBy { t -> order.indexOf(t.id).takeIf { it >= 0 } ?: Int.MAX_VALUE } } ?: tasks

    LaunchedEffect(navigator.editing) {
        val id = navigator.editing ?: return@LaunchedEffect
        val place = tasks.indexOfFirst { it.id == id }
        if (place >= 0) {
            opened = id
            naming = id
            // The header, the progress, the switch between days and the events are always above the tasks.
            if (list.layoutInfo.visibleItemsInfo.none { it.key == id }) list.scrollToItem(4 + place + listOf(showScene, week != null, leftovers.isNotEmpty()).count { it })
        }
        navigator.editing = null
    }

    LazyColumn(Modifier.fillMaxSize().background(P.bg), state = list, contentPadding = contentPadding) {
        item {
            ScreenHeader("Today", today.format(DateTimeFormatter.ofPattern("EEEE, MMMM d"))) {
                if (showScene && target.streak > 0) {
                    Text(
                        "${target.streak}-day streak",
                        style = Type.label,
                        color = P.text,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(P.surface).padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
        if (showScene) {
            item {
                SceneCard(state, Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(1.4f)) { SceneLabel(state) }
            }
        }
        if (state.tasksOn(today).isNotEmpty()) {
            item { ProgressSegments(state.tasksOn(today), Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) }
        } else {
            item { VSpace(14.dp) }
        }

        week?.let { week ->
            item(key = "week") {
                Column(
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp)).background(P.surface).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Look back on your week", style = Type.body.copy(fontWeight = FontWeight.Bold), color = P.text)
                    Text(weekFacts(week), style = Type.caption, color = P.textSecondary)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Look back", primary = true) {
                            navigator.week = week.start
                            navigator.tab = TAB_CLIMBS
                            TaskStore.sawWeek(week.start)
                        }
                        PillButton("Not now", primary = false) { TaskStore.sawWeek(week.start) }
                    }
                }
            }
        }

        if (leftovers.isNotEmpty()) {
            item {
                Column(
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp)).background(P.surface).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("${leftovers.size} unfinished from before", style = Type.body.copy(fontWeight = FontWeight.Bold), color = P.text)
                    Text("Bring them into today, or let them go.", style = Type.caption, color = P.textSecondary)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Carry over", primary = true) { TaskStore.carryOver() }
                        PillButton("Let go", primary = false) { TaskStore.dismissLeftovers() }
                    }
                }
            }
        }

        item { DaySwitch(navigator.list, if (later) "" else if (M.desktop) "${tasks.size} of $cap" else "${tasks.size}/$cap") { navigator.list = it } }

        if (!later) item(key = "events") { Events(day, today) }

        if (tasks.isEmpty()) {
            item {
                Text(
                    if (later) "Nothing planned further ahead. Type a task with its day, like \u201CDentist Friday 10am\u201D."
                    else if (planning) "What should tomorrow start with? Add up to $cap." else "What would make today a good day? Add up to $cap.",
                    style = Type.caption, color = P.textSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
        items(shown, key = { it.id }) { task ->
            // The tasks of later days belong to different ones, so they keep to those.
            val unfinished = if (later) emptyList() else shown.filter { !it.done }.map { it.id }
            val dragged = sorter.dragged == task.id
            // A ticked task slides down to the finished ones instead of jumping there.
            Column(
                (if (dragged) Modifier.zIndex(1f).graphicsLayer { translationY = sorter.lift(task.id) }.background(P.surface) else Modifier.animateItem())
                    .then(if (task.done || unfinished.size < 2 || opened == task.id) Modifier else Modifier.sortable(sorter, task.id, unfinished) { opened = null }),
            ) {
                val open = opened == task.id
                if (later && shown.firstOrNull { it.date == task.date }?.id == task.id) {
                    Text(dayName(LocalDate.parse(task.date), today), style = Type.label, color = P.textSecondary, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp))
                }
                TaskRow(
                    task, state.repeatOf(task)?.days ?: 0, focusing = state.focus?.taskId == task.id, planned = day != today, open = open,
                    onFocus = { onFocus(task.id) }, onOpen = {
                        opened = if (open) null else task.id
                        naming = null
                    },
                )
                AnimatedVisibility(task.steps.isNotEmpty() && !task.done && !open) { StepLines(task, planned = day != today) }
                AnimatedVisibility(open) {
                    val other = if (day != today) today else tomorrow
                    TaskOptions(task, state.repeatOf(task)?.days ?: 0, navigator.list, canMove = state.tasksOn(other).size < cap, naming = naming == task.id) { TaskStore.move(task.id, other) }
                }
                Divider(start = M.textStart)
            }
        }
        item {
            if (later || tasks.size < cap) AddTask(
                addFocus, day,
                hint = if (later) "Say when, like \u201CFriday 10am\u201D or \u201CMarch 3\u201D."
                else if (tasks.isEmpty()) null else if (M.desktop) "Drag a task to reorder it. For notes, steps, repeating and more, point at it and click \u22EF."
                else "Hold a task and drag to reorder it. Tap \u22EF for notes, steps, repeating and more.",
            )
            else Text(
                if (planning) "Tomorrow's hill is full." else "Today's hill is full. Finish these first.",
                style = Type.caption, color = P.textSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
        }
        item { VSpace(16.dp) }
    }
}

/** Today, tomorrow or later, as words where a section's title would be. */
@Composable
private fun DaySwitch(selected: Int, count: String, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("Today", "Tomorrow", "Later").forEachIndexed { value, label ->
            val on = value == selected
            Text(
                label,
                style = Type.title,
                color = if (on) P.text else P.textTertiary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(on, role = Role.Tab) { onSelect(value) }
                    .padding(start = 12.dp, end = if (M.desktop) 12.dp else 8.dp, top = if (M.desktop) 6.dp else 10.dp, bottom = if (M.desktop) 6.dp else 10.dp),
            )
        }
        Box(Modifier.weight(1f))
        Text(count, style = Type.caption, color = P.textSecondary, maxLines = 1)
    }
}

/** What can be done with a task besides ticking it, unfolded below its row. When [naming], the cursor is in its name. */
@Composable
internal fun TaskOptions(task: Task, days: Int, list: Int, canMove: Boolean, naming: Boolean = false, onMove: () -> Unit) {
    val planned = list != LIST_TODAY
    // On a phone it opens largely below the edge; once unfolded, the list moves up to show all of it.
    val view = remember { BringIntoViewRequester() }
    val name = remember { FocusRequester() }
    LaunchedEffect(naming) {
        if (naming) repeat(20) {
            if (runCatching { name.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(25)
        }
        delay(350)
        view.bringIntoView()
    }
    Column(
        Modifier.bringIntoViewRequester(view).padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)).background(P.surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        EditField(
            task.title, "Task name", Type.body.copy(fontWeight = FontWeight.Bold),
            Modifier.fillMaxWidth().clip(RoundedCornerShape(M.corner)).background(P.surfaceStrong).padding(horizontal = 14.dp, vertical = if (M.desktop) 10.dp else 13.dp).focusRequester(name),
            needed = true, wraps = true,
        ) { TaskStore.setTitle(task.id, it) }
        NoteAndSteps(task)
        if (!task.done) Segmented(Weight.entries, task.weight, { it.label }, { TaskStore.setWeight(task.id, it) })
        Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Repeat", style = Type.body, color = P.text, modifier = Modifier.weight(1f))
            if (days != Repeat.EVERY_DAY) PillButton("Every day", primary = false) { TaskStore.setRepeat(task.id, Repeat.EVERY_DAY) }
            else Text("Every day", style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(end = 4.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DayOfWeek.entries.forEach { d ->
                val bit = 1 shl d.ordinal
                val on = days and bit != 0
                Box(
                    Modifier.weight(1f).height(if (M.desktop) 34.dp else 44.dp).clip(RoundedCornerShape(M.corner - 2.dp))
                        .background(if (on) P.primary else P.surfaceStrong)
                        .toggleable(on, role = Role.Checkbox) { TaskStore.setRepeat(task.id, days xor bit) }
                        .semantics { contentDescription = d.getDisplayName(TextStyle.FULL, Locale.ENGLISH) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(d.name.take(1), style = Type.label, color = if (on) P.onPrimary else P.text)
                }
            }
        }
        if (!task.done) {
            Text("Remind me", style = Type.body, color = P.text, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            ReminderChoice(task.time, past = { !planned && it <= LocalTime.now().toSecondOfDay() / 60 }) { TaskStore.setTime(task.id, it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (days != 0) {
                if (!task.done) PillButton(when (list) { LIST_TODAY -> "Skip today"; LIST_TOMORROW -> "Skip tomorrow"; else -> "Skip this day" }, primary = false) { TaskStore.delete(task.id) }
                PillButton("Stop repeating", primary = false) { TaskStore.stopRepeat(task.id) }
            } else {
                if (!task.done && canMove) PillButton(if (planned) "Move to today" else "Move to tomorrow", primary = false, onClick = onMove)
                PillButton("Delete", primary = false) { TaskStore.delete(task.id) }
            }
        }
    }
}

/** Today's climb in large type over the foot of a full-height scene. */
@Composable
fun BoxScope.SceneCaption(state: AppState) {
    val target = SceneModel.target(state)
    val climbing = target.total > 0 && target.done < target.total
    Column(
        Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
            .padding(start = 28.dp, end = 28.dp, top = 90.dp, bottom = 24.dp),
    ) {
        Text(
            if (climbing) "${(target.progress * 100).roundToInt()}%" else headline(target.total, target.done, target.progress),
            style = Type.display.copy(fontSize = if (climbing) 52.sp else 34.sp, lineHeight = 56.sp, letterSpacing = (-1.5).sp, fontFeatureSettings = "tnum"),
            color = Color.White,
        )
        val parts = buildList {
            if (target.total > 0) add("${target.done} of ${target.total} done")
            if (target.streak > 0) add("${target.streak}-day streak")
        }
        if (parts.isNotEmpty()) Text(parts.joinToString("  ·  "), style = Type.body, color = Color.White.copy(alpha = 0.8f))
    }
}

/** The small dark label in the corner of the scene: how far up the hill today is. */
@Composable
fun BoxScope.SceneLabel(state: AppState) {
    val target = SceneModel.target(state)
    Text(
        headline(target.total, target.done, target.progress),
        style = Type.label,
        color = Color.White,
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(14.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

private fun headline(total: Int, done: Int, progress: Float): String = when {
    total == 0 -> "Resting in the valley"
    done == total -> "Summit reached"
    else -> "${(progress * 100).roundToInt()}% up · $done of $total done"
}

/** One segment per task, as wide as its weight and filled as far as it is done; the finished ones come first. */
@Composable
private fun ProgressSegments(tasks: List<Task>, modifier: Modifier) {
    Row(modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tasks.sortedByDescending { it.done }.forEach { t ->
            Box(Modifier.weight(t.weight.units.toFloat()).height(6.dp).clip(RoundedCornerShape(3.dp)).background(P.surfaceStrong)) {
                Box(Modifier.fillMaxWidth(animateFloatAsState(t.share, tween(350)).value).height(6.dp).background(P.accent))
            }
        }
    }
}

/** What is left to do is as bold as it is heavy. Light is normal rather than thin, which is hard to read. */
private val Task.look get() = when {
    done || weight == Weight.LIGHT -> FontWeight.Normal
    weight == Weight.HEAVY -> FontWeight.Bold
    else -> FontWeight.Medium
}

@Composable
private fun TaskRow(task: Task, days: Int, focusing: Boolean, planned: Boolean, open: Boolean, onFocus: () -> Unit, onOpen: () -> Unit) {
    val feedback = rememberFeedback()
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    // With a pointer, a row's actions appear when it is hovered; on a phone they are always there.
    val actions by animateFloatAsState(if (hovered || focusing || open || !M.desktop) 1f else 0f, tween(120))
    Row(
        Modifier
            .fillMaxWidth()
            .hoverable(pointer)
            .clickable {
                // Tomorrow's tasks can't be done yet, so there a click opens them instead.
                if (planned) onOpen() else {
                    if (!task.done) feedback.ticked()
                    TaskStore.toggle(task.id)
                }
            }
            .padding(start = 20.dp, end = if (M.desktop) 14.dp else 8.dp, top = M.rowPadding, bottom = M.rowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (task.done) {
            IconBadge(Icons.Check, filled = true, size = M.check, description = "Done")
        } else if (planned) {
            Box(Modifier.size(M.check), contentAlignment = Alignment.Center) { Box(Modifier.size(8.dp).clip(CircleShape).background(P.textTertiary)) }
        } else {
            Box(Modifier.size(M.check).border(if (M.desktop) 1.5.dp else 2.dp, P.textTertiary, CircleShape).semantics { contentDescription = "Not done" })
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(
                task.title,
                style = Type.body.copy(fontWeight = task.look),
                color = if (task.done) P.textTertiary else P.text,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
            )
            Text(
                when {
                    focusing -> "Focusing now"
                    else -> listOfNotNull(
                        task.weight.label,
                        Repeat.describe(days).takeIf { days != 0 },
                        timeText(task.time).takeIf { task.time >= 0 && !task.done },
                        "${task.steps.count { it.done }} of ${task.steps.size} ${if (task.steps.size == 1) "step" else "steps"}".takeIf { task.steps.isNotEmpty() },
                    ).joinToString(" \u00B7 ")
                },
                style = Type.caption,
                color = if (focusing) P.accent else P.textSecondary,
                modifier = Modifier.clickable(enabled = !task.done && !focusing) {
                    TaskStore.setWeight(task.id, Weight.entries[(task.weight.ordinal + 1) % Weight.entries.size])
                },
            )
            if (task.note.isNotEmpty() && !task.done && !open) Text(
                task.note.lineSequence().joinToString(" "), style = Type.caption, color = P.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!task.done && !planned) {
            Box(Modifier.alpha(actions).size(M.hit).clip(RoundedCornerShape(50)).clickable(onClick = onFocus), contentAlignment = Alignment.Center) {
                Icon(Icons.Play, "Focus on this task", tint = if (focusing) P.accent else P.text, modifier = Modifier.size(M.hit / 2))
            }
        }
        Box(Modifier.alpha(actions).size(M.hit).clip(RoundedCornerShape(50)).clickable(onClick = onOpen), contentAlignment = Alignment.Center) {
            Icon(Icons.More, "More", tint = if (open) P.text else P.textSecondary, modifier = Modifier.size(if (M.desktop) 20.dp else 24.dp))
        }
    }
}

/**
 * One grey bar, like Uber's "Where to?" box: type the task, tap the weight pill to change how heavy
 * it is, and the round button adds it. A day or time typed along with it is understood, and shown
 * below before it counts. [day] is the open list's.
 */
@Composable
internal fun AddTask(focus: FocusRequester, day: LocalDate = TaskStore.today(), hint: String? = null, onAdded: () -> Unit = {}) {
    val state by TaskStore.state.collectAsState()
    val notifications = rememberNotifications()
    var title by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf(Weight.MEDIUM) }
    /** The user wants the line as it is, whatever it may seem to say. */
    var asTyped by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(added) {
        delay(5_000)
        added = null
    }
    val today = TaskStore.today()
    val understood = if (title.isBlank()) null else readPlan(title, day)
    val plan = understood?.takeUnless { asTyped } ?: Plan(title.trim(), day)
    val full = title.isNotBlank() && state.tasksOn(plan.day).size >= state.settings.dailyCap
    fun submit() {
        // Read again: the clock may have moved on since the last key.
        val now = if (asTyped) plan else readPlan(title, day) ?: plan
        if (!TaskStore.add(now.title, weight, now.day, now.time, now.days)) return
        if (now.time >= 0 && !notifications.allowed) notifications.ask()
        added = if (now.day == day) null else "Added for ${dayName(now.day, today).replaceFirstChar { if (now.day <= today.plusDays(1)) it.lowercase() else "$it" }}."
        title = ""
        asTyped = false
        onAdded()
    }
    // The keyboard only leaves room for the line itself; what was understood has to be seen too.
    val whole = remember { BringIntoViewRequester() }
    LaunchedEffect(understood != null, full) { if (title.isNotBlank()) whole.bringIntoView() }
    Column(Modifier.bringIntoViewRequester(whole)) {
        Row(
            Modifier.padding(horizontal = 16.dp).padding(top = 14.dp).fillMaxWidth().height(M.field)
                .clip(RoundedCornerShape(M.corner + 2.dp)).background(P.surface).padding(start = if (M.desktop) 12.dp else 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // On a phone the line needs the room.
            if (M.desktop || title.isEmpty()) Icon(Icons.Add, null, tint = if (M.desktop) P.textSecondary else P.text, modifier = Modifier.size(if (M.desktop) 18.dp else 22.dp))
            BasicTextField(
                value = title,
                onValueChange = {
                    title = it.take(120)
                    if (it.isBlank()) asTyped = false
                },
                singleLine = true,
                textStyle = Type.body.copy(color = P.text),
                cursorBrush = SolidColor(P.text),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp).focusRequester(focus),
                decorationBox = { field ->
                    Box {
                        if (title.isEmpty()) Text("Add a task", style = Type.body, color = P.textSecondary)
                        field()
                    }
                },
            )
            Text(
                weight.label,
                style = Type.label,
                color = P.text,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (P.dark) P.surfaceStrong else Color.White)
                    .clickable { weight = Weight.entries[(weight.ordinal + 1) % Weight.entries.size] }
                    .padding(horizontal = 12.dp, vertical = if (M.desktop) 5.dp else 8.dp),
            )
            Box(Modifier.padding(start = 8.dp)) {
                IconBadge(Icons.Add, filled = title.isNotBlank() && !full, size = M.fieldButton, description = "Add task", onClick = { submit() })
            }
        }
        // A plain task on the open list needs no explaining; one for later always says its day.
        if (understood != null || full || title.isNotBlank() && day > today.plusDays(1)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 4.dp).heightIn(min = if (M.desktop) 28.dp else 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (full) "${dayName(plan.day, today)} is full, with ${state.settings.dailyCap} tasks." else plan.describe(today),
                    style = Type.label, color = if (full) P.textSecondary else P.text, modifier = Modifier.weight(1f),
                )
                if (understood != null) Text(
                    if (asTyped) "Use the date" else "Keep as typed", style = Type.label, color = P.textSecondary,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { asTyped = !asTyped }.padding(horizontal = 10.dp, vertical = if (M.desktop) 5.dp else 12.dp),
                )
            }
        } else Text(
            added ?: hint ?: "Try \u201CGym tomorrow 6pm\u201D or \u201CRead every day\u201D.",
            style = Type.small, color = if (added != null) P.textSecondary else P.textTertiary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}
