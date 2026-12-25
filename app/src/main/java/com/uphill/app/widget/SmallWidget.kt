package com.uphill.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.uphill.app.R
import com.uphill.app.data.Sync
import com.uphill.app.data.TaskStore
import com.uphill.app.data.widgetPalette
import com.uphill.app.platform.init
import com.uphill.app.scene.SceneModel
import com.uphill.app.ui.AddTaskActivity
import com.uphill.app.ui.MainActivity
import com.uphill.app.ui.WidgetColors
import kotlin.math.roundToInt

/** One line for a crowded home screen: the next task, a circle to tick it, and how far up the boulder is. */
class SmallWidget : GlanceAppWidget() {
    /** So that a long task can use all the lines there is room for. */
    override val sizeMode = SizeMode.Exact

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
        val next = tasks.firstOrNull { !it.done }
        val colors = WidgetColors(state.settings.widgetPalette(quarter), state.settings.widgetOpacity)
        val open = actionStartActivity<MainActivity>()
        val lines = (LocalSize.current.height.value / (21 * LocalContext.current.resources.configuration.fontScale)).toInt().coerceAtLeast(1)
        val tick = when {
            next != null -> actionRunCallback<ToggleTask>(actionParametersOf(TaskIdKey to next.id))
            tasks.isEmpty() -> actionStartActivity<AddTaskActivity>()
            else -> open
        }
        Row(
            GlanceModifier.fillMaxSize().background(fixed(colors.background)).cornerRadius(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The whole left end can be hit, not just the circle.
            Row(GlanceModifier.fillMaxHeight().padding(start = 14.dp, end = 10.dp).clickable(tick), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    ImageProvider(if (next != null) R.drawable.widget_open else if (tasks.isEmpty()) R.drawable.widget_add else R.drawable.widget_done),
                    contentDescription = if (next != null) "Tick off ${next.title}" else if (tasks.isEmpty()) "Add a task" else "All done",
                    modifier = GlanceModifier.size(28.dp),
                    colorFilter = ColorFilter.tint(fixed(colors.circle)),
                )
            }
            Row(
                GlanceModifier.defaultWeight().fillMaxHeight().clickable(if (next != null) editTask(next.id) else tick),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    next?.title ?: if (tasks.isEmpty()) "Add a task" else "Summit reached",
                    style = TextStyle(color = fixed(colors.text), fontSize = 16.sp, fontWeight = next?.look ?: FontWeight.Medium),
                    maxLines = lines,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
            if (tasks.isNotEmpty()) Row(GlanceModifier.fillMaxHeight().padding(start = 8.dp, end = 16.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${(SceneModel.target(state).progress * 100).roundToInt()}%",
                    style = TextStyle(color = fixed(colors.circle), fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}

class SmallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetLight.follow(context)
    }
}
