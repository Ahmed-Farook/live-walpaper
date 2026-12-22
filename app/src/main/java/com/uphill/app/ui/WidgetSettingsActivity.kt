package com.uphill.app.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uphill.app.data.TaskStore

/** The widget's options, opened from the widget itself: long-press it, then tap the pencil or Settings. */
class WidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Every choice is saved as it is made, so leaving in any way keeps the widget.
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        setContent {
            val state by TaskStore.state.collectAsStateWithLifecycle()
            UphillTheme(state.settings.theme) {
                Column(Modifier.fillMaxSize().background(P.bg).safeDrawingPadding()) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        ScreenHeader("Widget")
                        WidgetLook(state)
                    }
                    Box(Modifier.padding(16.dp)) { PrimaryButton("Done") { finish() } }
                }
            }
        }
    }
}
