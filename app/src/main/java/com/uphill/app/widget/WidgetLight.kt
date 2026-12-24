package com.uphill.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.uphill.app.data.QUARTERS
import com.uphill.app.data.TaskStore
import com.uphill.app.data.quarterNow
import com.uphill.app.data.widgetPalette
import com.uphill.app.platform.init
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Keeps the widget's colours in step with the wallpaper as the day goes by, when no task changes to redraw it. */
object WidgetLight {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _quarter = MutableStateFlow(quarterNow())
    /** The time the widget is drawn for. */
    val quarter: StateFlow<Int> = _quarter.asStateFlow()

    /** Redraws the widget if its colours have changed by now, and waits for the next time they do. */
    fun follow(context: Context, done: () -> Unit = {}) {
        val app = context.applicationContext
        val settings = TaskStore.state.value.settings
        val now = quarterNow()
        val changed = settings.widgetPalette(now) != settings.widgetPalette(_quarter.value)
        _quarter.value = now
        wait(app, (1..QUARTERS).firstOrNull { settings.widgetPalette((now + it) % QUARTERS) != settings.widgetPalette(now) }?.let { now + it })
        if (!changed) return done()
        scope.launch { try { updateWidgets(app) } finally { done() } }
    }

    /** Asks for a call once [quarter] of today begins, which may be past midnight. Never wakes a sleeping phone: nobody is looking. */
    private fun wait(app: Context, quarter: Int?) {
        val alarms = app.getSystemService(AlarmManager::class.java)
        val call = PendingIntent.getBroadcast(app, 0, Intent(app, WidgetLightReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val placed = listOf(TaskWidgetReceiver::class.java, SmallWidgetReceiver::class.java)
            .any { AppWidgetManager.getInstance(app)?.getAppWidgetIds(ComponentName(app, it))?.isNotEmpty() == true }
        if (quarter == null || !placed) return alarms.cancel(call)
        val at = LocalDate.now().plusDays((quarter / QUARTERS).toLong()).atTime(quarter % QUARTERS / 4, quarter % 4 * 15, 1)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.RTC, at, call) else alarms.set(AlarmManager.RTC, at, call)
    }
}

class WidgetLightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TaskStore.init(context)
        val result = goAsync()
        WidgetLight.follow(context) { result.finish() }
    }
}
