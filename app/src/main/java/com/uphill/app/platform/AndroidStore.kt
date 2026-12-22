package com.uphill.app.platform

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.uphill.app.data.TaskStore
import com.uphill.app.widget.TaskWidget

/** Opens the task store in the app's private storage and keeps the home-screen widget in step. */
fun TaskStore.init(context: Context) {
    val app = context.applicationContext
    init(app.filesDir) { TaskWidget().updateAll(app) }
}
