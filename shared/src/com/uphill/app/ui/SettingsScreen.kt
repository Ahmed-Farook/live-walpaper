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
import com.uphill.app.data.COMFORTABLE_TASKS_PER_DAY
import com.uphill.app.data.LightMode
import com.uphill.app.data.TaskStore
import com.uphill.app.data.ThemeMode
import com.uphill.app.platform.SYNC_AVAILABLE

/** Settings common to every platform; [extras] adds what only one of them has, and [widget] its widget's options. */
@Composable
fun SettingsScreen(state: AppState, contentPadding: PaddingValues, version: String, widget: @Composable () -> Unit, extras: @Composable () -> Unit) {
    val settings = state.settings
    Column(Modifier.fillMaxSize().background(P.bg).verticalScroll(rememberScrollState()).padding(contentPadding)) {
        ScreenHeader("Settings")
        Group("Appearance") {
            Segmented(
                ThemeMode.entries, settings.theme,
                { when (it) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" } },
                { TaskStore.setTheme(it) },
            )
        }
        if (SYNC_AVAILABLE) SyncSettings()
        // The wallpaper is a computer's most hidden feature, so it comes early there.
        if (M.desktop) extras()

        Group("Scene light", "Warm lamp glows like a paper lightbox. Follow the clock shifts from dawn to moonlight.") {
            Segmented(
                listOf(LightMode.LAMP, LightMode.CLOCK), settings.light,
                { if (it == LightMode.LAMP) "Warm lamp" else "Follow the clock" },
                { TaskStore.setLight(it) },
            )
        }
        Group("Focus length") {
            FocusLength(settings.focusMinutes)
        }
        Group("Tasks per day", "A short list keeps the hill meaningful.") {
            NumberChoice(
                listOf(3, 5, 7, COMFORTABLE_TASKS_PER_DAY), settings.dailyCap, { "$it" }, unit = "tasks", range = 1..99,
                onSet = { TaskStore.setDailyCap(it) },
                advice = {
                    if (it <= COMFORTABLE_TASKS_PER_DAY) null
                    else "That's a lot for one day. A long list can leave you feeling overloaded, so $COMFORTABLE_TASKS_PER_DAY or fewer usually works better."
                },
            )
        }

        ReminderSettings(state)
        if (!M.desktop) extras()
        widget()
        VersionRow(version)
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
