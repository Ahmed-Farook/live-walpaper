package com.uphill.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlin.math.roundToInt
import com.uphill.app.R
import com.uphill.app.data.Sync
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.platform.init
import com.uphill.app.scene.SceneModel
import com.uphill.app.data.widgetPalette
import com.uphill.app.ui.AddTaskActivity
import com.uphill.app.ui.EditTaskActivity
import com.uphill.app.ui.MainActivity
import com.uphill.app.ui.WidgetColors

internal fun fixed(c: Color) = ColorProvider(day = c, night = c)

/** Redraws every widget on the home screen, whichever kind. */
suspend fun updateWidgets(context: Context) {
    TaskWidget().updateAll(context)
    SmallWidget().updateAll(context)
}

/** Home-screen widget: tick off and edit today's rocks without opening the app; the wallpaper follows. */
class TaskWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        TaskStore.init(context)
        TaskStore.settle()
        WidgetLight.follow(context)
        Sync.returned()
        provideContent { Content() }
    }

    @Composable
    private fun Content() {
        val state by TaskStore.state.collectAsState()
        val quarter by WidgetLight.quarter.collectAsState()
        val tasks = state.listOn(TaskStore.today())
        val target = SceneModel.target(state)
        val colors = WidgetColors(state.settings.widgetPalette(quarter), state.settings.widgetOpacity)
        Column(
            GlanceModifier.fillMaxSize().background(fixed(colors.background)).cornerRadius(20.dp).padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 12.dp),
        ) {
            Row(GlanceModifier.fillMaxWidth().clickable(actionStartActivity<MainActivity>()), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Today's climb",
                    style = TextStyle(color = fixed(colors.text), fontSize = 18.sp, fontWeight = FontWeight.Bold),
                )
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    if (tasks.isEmpty()) "" else "${(target.progress * 100).roundToInt()}%",
                    style = TextStyle(color = fixed(colors.circle), fontSize = 18.sp, fontWeight = FontWeight.Bold),
                )
                Image(
                    ImageProvider(R.drawable.widget_add),
                    contentDescription = "Add a task",
                    // Larger than it looks, so it is easy to hit.
                    modifier = GlanceModifier.size(44.dp).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp).clickable(actionStartActivity<AddTaskActivity>()),
                    colorFilter = ColorFilter.tint(fixed(colors.circle)),
                )
            }
            if (tasks.isEmpty()) {
                Text(
                    "No rocks yet. Tap + to add one.",
                    style = TextStyle(color = fixed(colors.muted), fontSize = 16.sp),
                    modifier = GlanceModifier.clickable(actionStartActivity<AddTaskActivity>()),
                )
            } else {
                LazyColumn {
                    items(tasks, itemId = { it.id }) { task ->
                        // Not a CheckBox: Android fixes the size of its circle.
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            // The circle ticks, the text opens the task.
                            Row(GlanceModifier.padding(top = 7.dp, bottom = 7.dp, end = 12.dp).clickable(actionRunCallback<ToggleTask>(actionParametersOf(TaskIdKey to task.id)))) {
                                Image(
                                    ImageProvider(if (task.done) R.drawable.widget_done else R.drawable.widget_open),
                                    contentDescription = if (task.done) "Done" else "Not done",
                                    modifier = GlanceModifier.size(28.dp),
                                    colorFilter = ColorFilter.tint(fixed(colors.circle)),
                                )
                            }
                            Text(
                                task.title,
                                style = TextStyle(color = fixed(if (task.done) colors.muted else colors.text), fontSize = 17.sp, fontWeight = task.look),
                                modifier = GlanceModifier.defaultWeight().padding(vertical = 9.dp).clickable(editTask(task.id)),
                            )
                        }
                    }
                }
            }
        }
    }
}

internal val TaskIdKey = ActionParameters.Key<Long>(EditTaskActivity.TASK)

/** As in the app: what is left to do is as bold as it is heavy. */
internal val Task.look get() = when {
    done || weight == Weight.LIGHT -> FontWeight.Normal
    weight == Weight.HEAVY -> FontWeight.Bold
    else -> FontWeight.Medium
}

internal fun editTask(id: Long) = actionStartActivity<EditTaskActivity>(actionParametersOf(TaskIdKey to id))

class ToggleTask : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        TaskStore.init(context)
        parameters[TaskIdKey]?.let { TaskStore.toggle(it) }
    }
}

class TaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetLight.follow(context)
    }
}
