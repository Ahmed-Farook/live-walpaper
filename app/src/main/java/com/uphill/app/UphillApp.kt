package com.uphill.app

import android.app.Application
import com.uphill.app.data.TaskStore

class UphillApp : Application() {
    override fun onCreate() {
        super.onCreate()
        TaskStore.init(this)
    }
}
