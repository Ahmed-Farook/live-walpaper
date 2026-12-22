package com.uphill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.LightMode
import com.uphill.app.data.TaskStore

/** Settings common to every platform; [extras] adds what only one of them has. */
@Composable
fun SettingsScreen(state: AppState, contentPadding: PaddingValues, version: String, extras: @Composable () -> Unit) {
    val settings = state.settings
    Column(Modifier.fillMaxSize().background(P.bg).verticalScroll(rememberScrollState()).padding(contentPadding)) {
        ScreenHeader("Settings")
        // The wallpaper is a computer's most hidden feature, so it leads there.
        if (M.desktop) extras()

        Group("Scene light", "Warm lamp glows like a paper lightbox. Follow the clock shifts from dawn to moonlight.") {
            Segmented(
                listOf(LightMode.LAMP, LightMode.CLOCK), settings.light,
                { if (it == LightMode.LAMP) "Warm lamp" else "Follow the clock" },
                { TaskStore.setLight(it) },
            )
        }
        Group("Focus length") {
            Segmented(FOCUS_LENGTHS, settings.focusMinutes, { "$it min" }, { TaskStore.setFocusMinutes(it) })
        }
        Group("Tasks per day", "A short list keeps the hill meaningful.") {
            Segmented(listOf(3, 4, 5, 7), settings.dailyCap, { "$it" }, { TaskStore.setDailyCap(it) })
        }

        if (!M.desktop) extras()

        Text(
            "Uphill $version",
            style = Type.small, color = P.textTertiary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp),
        )
    }
}

@Composable
fun Group(title: String, note: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        SectionTitle(title, modifier = Modifier.padding(bottom = 10.dp))
        Column(Modifier.padding(horizontal = 16.dp)) { content() }
        if (note != null) {
            Text(note, style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp))
        }
    }
}
