package com.uphill.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.data.repeatOf

/** The widget's + button: just the "Add a task" bar above the keyboard, with the home screen still behind it. */
class AddTaskActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val state by TaskStore.state.collectAsStateWithLifecycle()
            Sheet(state) {
                val count = state.tasksOn(TaskStore.today()).size
                SectionTitle("New task", "$count of ${state.settings.dailyCap}")
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                AddTask(focus, onAdded = ::finish)
            }
        }
    }
}

/** A task's text in the widget: everything there is to change about it, over the home screen in the same way. */
class EditTaskActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra(TASK, 0)
        setContent {
            val state by TaskStore.state.collectAsStateWithLifecycle()
            val today = TaskStore.today()
            // Gone once it is deleted or moved to another day, here or on another device.
            val task = state.tasksOn(today).firstOrNull { it.id == id }
            if (task == null) LaunchedEffect(Unit) { finish() } else Sheet(state) {
                Row(Modifier.fillMaxWidth().padding(end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Edit task", modifier = Modifier.weight(1f))
                    PillButton("Done", primary = true, onClick = ::finish)
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    val tomorrow = today.plusDays(1)
                    TaskOptions(task, state.repeatOf(task)?.days ?: 0, LIST_TODAY, canMove = state.tasksOn(tomorrow).size < state.settings.dailyCap, naming = true) {
                        TaskStore.move(task.id, tomorrow)
                    }
                }
            }
        }
    }

    /** Left for something else, it would come back with this task when the next one is pressed. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    companion object {
        const val TASK = "taskId"
    }
}

/** A panel at the bottom of the screen; pressing beside it closes it. */
@Composable
private fun ComponentActivity.Sheet(state: AppState, content: @Composable ColumnScope.() -> Unit) = UphillTheme(state.settings.theme) {
    val quiet = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize().clickable(quiet, null) { finish() }.safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.bg)
                .clickable(remember { MutableInteractionSource() }, null) { }.padding(top = 18.dp, bottom = 6.dp),
            content = content,
        )
    }
}
