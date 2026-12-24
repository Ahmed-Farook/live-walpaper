package com.uphill.app.platform

import android.content.Context
import com.uphill.app.data.GoogleCalendar
import com.uphill.app.data.Sync
import com.uphill.app.data.TaskStore
import com.uphill.app.widget.WidgetLight
import com.uphill.app.widget.updateWidgets

/** Opens the task store in the app's private storage and keeps the home-screen widget in step. */
fun TaskStore.init(context: Context) {
    val app = context.applicationContext
    prepareGoogle(app)
    init(app.filesDir) {
        Notifier.refresh(app)
        syncSoon(app)
        WidgetLight.follow(app)
        updateWidgets(app)
    }
    Notifier.refresh(app)
    WidgetLight.follow(app)
    // Not part of Android's backup: a new phone must not pass for this one.
    Sync.init(app.noBackupFilesDir)
    GoogleCalendar.init(app.noBackupFilesDir)
}
