package com.uphill.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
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
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlin.math.roundToInt
import com.uphill.app.R
import com.uphill.app.data.Settings
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.init
import com.uphill.app.scene.SceneModel
import com.uphill.app.ui.MainActivity

private fun fixed(c: Color) = ColorProvider(day = c, night = c)

/** The widget's colours, all following from the background the user picked. Settings previews with the same. */
class WidgetColors(settings: Settings) {
    private val solid = Color(0xFF000000L or settings.widgetColor.toLong())
    private val onDark = solid.luminance() < 0.4f
    val background = solid.copy(alpha = settings.widgetOpacity.coerceIn(0, 100) / 100f)
    val text = if (onDark) Color(0xFFF7EEE1) else Color(0xFF17100B)
    /** Mixed rather than see-through: Android ignores transparency when it tints the circles. */
    val muted = lerp(solid, text, 0.62f)
    val accent = if (onDark) Color(0xFFF2A33A) else Color(0xFF9A5200)
}

/** Home-screen widget: tick off today's rocks without opening the app; the wallpaper follows. */
class TaskWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        TaskStore.init(context)
        TaskStore.settle()
        provideContent { Content() }
    }

    @Composable
    private fun Content() {
        val state by TaskStore.state.collectAsState()
        val tasks = state.tasksOn(TaskStore.today())
        val target = SceneModel.target(state)
        val colors = WidgetColors(state.settings)
        Column(
            GlanceModifier.fillMaxSize().background(fixed(colors.background)).cornerRadius(20.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(GlanceModifier.fillMaxWidth().clickable(actionStartActivity<MainActivity>())) {
                Text(
                    "Today's climb",
                    style = TextStyle(color = fixed(colors.text), fontSize = 18.sp, fontWeight = FontWeight.Bold),
                )
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    if (tasks.isEmpty()) "" else "${(target.progress * 100).roundToInt()}%",
                    style = TextStyle(color = fixed(colors.accent), fontSize = 18.sp, fontWeight = FontWeight.Bold),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            if (tasks.isEmpty()) {
                Text(
                    "No rocks yet. Tap to pick today's.",
                    style = TextStyle(color = fixed(colors.muted), fontSize = 16.sp),
                    modifier = GlanceModifier.clickable(actionStartActivity<MainActivity>()),
                )
            } else {
                LazyColumn {
                    items(tasks, itemId = { it.id }) { task ->
                        // Not a CheckBox: Android fixes the size of its circle.
                        Row(
                            GlanceModifier.fillMaxWidth().padding(vertical = 7.dp)
                                .clickable(actionRunCallback<ToggleTask>(actionParametersOf(TaskIdKey to task.id))),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(
                                ImageProvider(if (task.done) R.drawable.widget_done else R.drawable.widget_open),
                                contentDescription = if (task.done) "Done" else "Not done",
                                modifier = GlanceModifier.size(28.dp),
                                colorFilter = ColorFilter.tint(fixed(if (task.done) colors.accent else colors.muted)),
                            )
                            Text(
                                task.title,
                                style = TextStyle(color = fixed(if (task.done) colors.muted else colors.text), fontSize = 17.sp),
                                maxLines = 1,
                                modifier = GlanceModifier.defaultWeight().padding(start = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private val TaskIdKey = ActionParameters.Key<Long>("taskId")

class ToggleTask : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        TaskStore.init(context)
        parameters[TaskIdKey]?.let { TaskStore.toggle(it) }
    }
}

class TaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskWidget()
}
