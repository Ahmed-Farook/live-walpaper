package com.uphill.app.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.scene.SceneModel
import kotlin.math.roundToInt

@Composable
fun HomeScreen(state: AppState, contentPadding: PaddingValues, onFocus: () -> Unit) {
    val today = TaskStore.today()
    val tasks = state.tasksOn(today)
    val leftovers = state.leftovers(today)
    val target = SceneModel.target(state)
    val cap = state.settings.dailyCap

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Lightbox(state, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp).fillMaxWidth().aspectRatio(1.3f))
        }
        item {
            Row(Modifier.padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(statusLine(target.total, target.done, target.progress), color = Cream.copy(alpha = 0.85f), fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                if (target.streak > 0) Text("${target.streak}-day streak", color = Amber, fontSize = 13.sp)
            }
        }

        if (leftovers.isNotEmpty()) {
            item {
                Column(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Surface)
                        .border(1.dp, Line, RoundedCornerShape(16.dp))
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                ) {
                    Text("${leftovers.size} unfinished from before", color = Cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("The boulder starts each day in the valley.", color = Muted, fontSize = 13.sp)
                    Row {
                        TextButton(onClick = { TaskStore.carryOver() }) { Text("Carry over", color = Amber) }
                        TextButton(onClick = { TaskStore.dismissLeftovers() }) { Text("Let go", color = Muted) }
                    }
                }
            }
        }

        item {
            Row(Modifier.padding(horizontal = 22.dp).padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                Text("TASKS", style = Heading)
                Spacer(Modifier.weight(1f))
                Text("${tasks.size} / $cap", color = Muted, fontSize = 14.sp)
            }
        }

        if (tasks.isEmpty()) {
            item {
                Text(
                    "Pick a few rocks for today: the things that would make it a good day.",
                    color = Muted, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 22.dp),
                )
            }
        }

        items(tasks, key = { it.id }) { task ->
            TaskRow(task, focusing = state.focus?.taskId == task.id, onFocus = onFocus)
        }

        item {
            if (tasks.size < cap) AddTask()
            else Text(
                "That's a full hill. Finish these before adding more.",
                color = Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 22.dp),
            )
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

private fun statusLine(total: Int, done: Int, progress: Float): String = when {
    total == 0 -> "The boulder rests in the valley."
    done == total -> "Summit. Enjoy the view."
    else -> "$done of $total done · ${(progress * 100).roundToInt()}% up the hill"
}

@Composable
private fun TaskRow(task: Task, focusing: Boolean, onFocus: () -> Unit) {
    val view = LocalView.current
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Surface)
            .border(1.dp, if (focusing) Amber else Line, RoundedCornerShape(16.dp))
            .clickable {
                if (!task.done) view.confirmHaptic()
                TaskStore.toggle(task.id)
            }
            .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A round check, filled amber when done.
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (task.done) Amber else Surface)
                .border(2.dp, if (task.done) Amber else Muted, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (task.done) Text("✓", color = Bg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                task.title,
                color = if (task.done) Muted else Cream,
                fontSize = 16.sp,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (focusing) "${task.weight.label} rock · focusing" else "${task.weight.label} rock",
                color = if (focusing) Amber else Muted,
                fontSize = 12.sp,
                modifier = Modifier.clickable(enabled = !task.done) {
                    if (focusing) onFocus()
                    else TaskStore.setWeight(task.id, Weight.entries[(task.weight.ordinal + 1) % Weight.entries.size])
                },
            )
        }
        Text(
            "✕",
            color = Muted,
            modifier = Modifier.clip(CircleShape).clickable { TaskStore.delete(task.id) }.padding(12.dp),
        )
    }
}

@Composable
private fun AddTask() {
    var title by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf(Weight.MEDIUM) }
    fun submit() {
        if (TaskStore.add(title, weight)) {
            title = ""
            weight = Weight.MEDIUM
        }
    }
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(80) },
            placeholder = { Text("Add a rock…", color = Muted) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Cream, unfocusedTextColor = Cream,
                focusedBorderColor = Amber, unfocusedBorderColor = Line, cursorColor = Amber,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Weight.entries.forEach { w -> Chip(w.label, w == weight, { weight = w }) }
            Spacer(Modifier.weight(1f))
            Text(
                "Add",
                color = if (title.isNotBlank()) Bg else Muted,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (title.isNotBlank()) Amber else Surface)
                    .clickable(enabled = title.isNotBlank()) { submit() }
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            )
        }
    }
}
