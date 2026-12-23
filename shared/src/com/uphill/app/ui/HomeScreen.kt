package com.uphill.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.platform.rememberFeedback
import com.uphill.app.scene.SceneModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Today's tasks. [showScene] is false when the scene has its own pane beside this one. */
@Composable
fun HomeScreen(
    state: AppState,
    today: LocalDate,
    contentPadding: PaddingValues,
    showScene: Boolean,
    addFocus: FocusRequester,
    onFocus: (Long) -> Unit,
) {
    val tasks = state.listOn(today)
    val leftovers = state.leftovers(today)
    val target = SceneModel.target(state)
    val cap = state.settings.dailyCap

    LazyColumn(Modifier.fillMaxSize().background(P.bg), contentPadding = contentPadding) {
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
        if (tasks.isNotEmpty()) {
            item { ProgressSegments(tasks, Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) }
        } else {
            item { VSpace(14.dp) }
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

        item { SectionTitle("Tasks", "${tasks.size} of $cap", Modifier.padding(top = 6.dp, bottom = 4.dp)) }

        if (tasks.isEmpty()) {
            item {
                Text(
                    "What would make today a good day? Add up to $cap.",
                    style = Type.caption, color = P.textSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
        items(tasks, key = { it.id }) { task ->
            // A ticked task slides down to the finished ones instead of jumping there.
            Column(Modifier.animateItem()) {
                TaskRow(task, focusing = state.focus?.taskId == task.id, onFocus = { onFocus(task.id) })
                Divider(start = M.textStart)
            }
        }
        item {
            if (tasks.size < cap) AddTask(addFocus)
            else Text(
                "Today's hill is full. Finish these first.",
                style = Type.caption, color = P.textSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
        }
        item { VSpace(16.dp) }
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

/** One segment per task, as wide as its weight; the finished ones come first and are filled. */
@Composable
private fun ProgressSegments(tasks: List<Task>, modifier: Modifier) {
    Row(modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tasks.sortedByDescending { it.done }.forEach { t ->
            Box(
                Modifier.weight(t.weight.units.toFloat()).height(6.dp).clip(RoundedCornerShape(3.dp))
                    .background(animateColorAsState(if (t.done) P.accent else P.surfaceStrong, tween(350)).value),
            )
        }
    }
}

@Composable
private fun TaskRow(task: Task, focusing: Boolean, onFocus: () -> Unit) {
    val feedback = rememberFeedback()
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    // With a pointer, a row's actions appear when it is hovered; on a phone they are always there.
    val actions by animateFloatAsState(if (hovered || focusing || !M.desktop) 1f else 0f, tween(120))
    Row(
        Modifier
            .fillMaxWidth()
            .hoverable(pointer)
            .clickable {
                if (!task.done) feedback.ticked()
                TaskStore.toggle(task.id)
            }
            .padding(start = 20.dp, end = if (M.desktop) 14.dp else 8.dp, top = M.rowPadding, bottom = M.rowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (task.done) {
            IconBadge(Icons.Check, filled = true, size = M.check, description = "Done")
        } else {
            Box(Modifier.size(M.check).border(if (M.desktop) 1.5.dp else 2.dp, P.textTertiary, CircleShape).semantics { contentDescription = "Not done" })
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(
                task.title,
                style = Type.body,
                color = if (task.done) P.textTertiary else P.text,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    focusing -> "Focusing now"
                    else -> task.weight.label
                },
                style = Type.caption,
                color = if (focusing) P.accent else P.textSecondary,
                modifier = Modifier.clickable(enabled = !task.done && !focusing) {
                    TaskStore.setWeight(task.id, Weight.entries[(task.weight.ordinal + 1) % Weight.entries.size])
                },
            )
        }
        if (!task.done) {
            Box(Modifier.alpha(actions).size(M.hit).clip(RoundedCornerShape(50)).clickable(onClick = onFocus), contentAlignment = Alignment.Center) {
                Icon(Icons.Play, "Focus on this task", tint = if (focusing) P.accent else P.text, modifier = Modifier.size(M.hit / 2))
            }
        }
        Box(Modifier.alpha(actions).size(M.hit).clip(RoundedCornerShape(50)).clickable { TaskStore.delete(task.id) }, contentAlignment = Alignment.Center) {
            Icon(Icons.Close, "Delete", tint = P.textTertiary, modifier = Modifier.size(if (M.desktop) 16.dp else 20.dp))
        }
    }
}

/**
 * One grey bar, like Uber's "Where to?" box: type the task, tap the weight pill to change how heavy
 * it is, and the round button adds it. Everything stays on one line above the keyboard.
 */
@Composable
internal fun AddTask(focus: FocusRequester, onAdded: () -> Unit = {}) {
    var title by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf(Weight.MEDIUM) }
    fun submit() {
        if (TaskStore.add(title, weight)) {
            title = ""
            onAdded()
        }
    }
    Row(
        Modifier.padding(horizontal = 16.dp).padding(top = 14.dp).fillMaxWidth().height(M.field)
            .clip(RoundedCornerShape(M.corner + 2.dp)).background(P.surface).padding(start = if (M.desktop) 12.dp else 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Add, null, tint = if (M.desktop) P.textSecondary else P.text, modifier = Modifier.size(if (M.desktop) 18.dp else 22.dp))
        BasicTextField(
            value = title,
            onValueChange = { title = it.take(80) },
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
            IconBadge(Icons.Add, filled = title.isNotBlank(), size = M.fieldButton, description = "Add task", onClick = { submit() })
        }
    }
    Text(
        if (M.desktop) "Click the weight to change it. Heavier moves the boulder more."
        else "Tap the weight to change it. Heavier tasks push the boulder further.",
        style = Type.small, color = P.textTertiary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}
