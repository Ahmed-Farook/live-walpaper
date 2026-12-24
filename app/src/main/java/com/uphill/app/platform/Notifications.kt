package com.uphill.app.platform

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.uphill.app.R
import com.uphill.app.data.Reminder
import com.uphill.app.data.Reminders
import com.uphill.app.data.TaskStore
import com.uphill.app.ui.MainActivity
import com.uphill.app.widget.WidgetLight
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Whether reminders can be seen, how to change that, and what to tell the user about their [limits] here. */
class Notifications(val allowed: Boolean, val limits: String, val ask: () -> Unit)

private const val CHANNEL = "reminders"

/** Keeps one alarm set, for the next reminder. Android wakes [ReminderReceiver] then, even if Uphill is closed. */
object Notifier {
    fun refresh(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val next = Reminders.next(TaskStore.state.value, LocalDateTime.now())
        if (next == null) return alarms.cancel(intent)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }

    /** Shows what has come due since the last time, but nothing over an hour old, as after the phone was off. */
    fun showDue(context: Context) {
        val memory = context.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE)
        val now = LocalDateTime.now()
        val seen = LocalDateTime.ofInstant(Instant.ofEpochMilli(memory.getLong("seen", 0)), ZoneId.systemDefault())
        memory.edit().putLong("seen", System.currentTimeMillis()).apply()
        Reminders.between(TaskStore.state.value, maxOf(seen, now.minusHours(1)), now).forEach { show(context, it) }
    }

    private fun show(context: Context, reminder: Reminder) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder).setColor(0xFFFFB627.toInt())
            .setContentTitle(reminder.title).setContentText(reminder.text)
            .setContentIntent(open).setAutoCancel(true).build()
        manager.notify("${reminder.task ?: "evening"}", 0, notification)
    }
}

/** Woken at the time of a reminder, and when alarms are lost or shift: a restart, an update, a change of the clock. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == null) {
            TaskStore.settle()
            Notifier.showDue(context)
        }
        Notifier.refresh(context)
        WidgetLight.follow(context)
    }
}

@Composable
fun rememberNotifications(): Notifications {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val manager = remember { context.getSystemService(NotificationManager::class.java) }
    var allowed by remember { mutableStateOf(manager.areNotificationsEnabled()) }
    LifecycleResumeEffect(Unit) {
        allowed = manager.areNotificationsEnabled()
        onPauseOrDispose { }
    }
    fun openSettings() {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
    fun refusedBefore() = Build.VERSION.SDK_INT >= 33 && activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        allowed = yes
        // Android stops asking after a second no, and answers for the user; only its settings help then.
        if (!yes && !refused && !refusedBefore()) openSettings()
    }
    return Notifications(allowed, "") {
        refused = refusedBefore()
        if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else openSettings()
    }
}
