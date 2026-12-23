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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uphill.app.data.TaskStore

/** The widget's + button: just the "Add a task" bar above the keyboard, with the home screen still behind it. */
class AddTaskActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val state by TaskStore.state.collectAsStateWithLifecycle()
            UphillTheme(state.settings.theme) {
                val quiet = remember { MutableInteractionSource() }
                Box(Modifier.fillMaxSize().clickable(quiet, null) { finish() }.safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
                    Column(
                        Modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.bg)
                            .clickable(remember { MutableInteractionSource() }, null) { }.padding(top = 18.dp, bottom = 6.dp),
                    ) {
                        val count = state.tasksOn(TaskStore.today()).size
                        SectionTitle("New task", "$count of ${state.settings.dailyCap}")
                        if (count < state.settings.dailyCap) {
                            val focus = remember { FocusRequester() }
                            LaunchedEffect(Unit) { focus.requestFocus() }
                            AddTask(focus, onAdded = ::finish)
                        } else {
                            Text(
                                "Today's hill is full. Finish these first.",
                                style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
