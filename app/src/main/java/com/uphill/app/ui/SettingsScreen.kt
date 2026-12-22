package com.uphill.app.ui

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.uphill.app.BuildConfig
import com.uphill.app.data.AppState
import com.uphill.app.data.LightMode
import com.uphill.app.data.TaskStore
import com.uphill.app.wallpaper.UphillWallpaperService

@Composable
fun SettingsScreen(state: AppState, contentPadding: PaddingValues) {
    val context = LocalContext.current
    var wallpaperActive by remember { mutableStateOf(isOurWallpaper(context)) }
    LifecycleResumeEffect(Unit) {
        wallpaperActive = isOurWallpaper(context)
        onPauseOrDispose { }
    }
    val settings = state.settings

    Column(Modifier.fillMaxSize().background(P.bg).verticalScroll(rememberScrollState()).padding(contentPadding)) {
        ScreenHeader("Settings")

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

        Divider(start = 0.dp)
        SectionTitle("Live wallpaper", if (wallpaperActive) "On" else null, Modifier.padding(top = 24.dp, bottom = 6.dp))
        Text(
            if (wallpaperActive) "The climb is on your home screen. The boulder moves whenever you finish a task."
            else "Put the climb on your home screen. The boulder moves whenever you finish a task.",
            style = Type.caption, color = P.textSecondary,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Text(
            "Some phones, Samsung among them, only allow still pictures on the lock screen.",
            style = Type.caption, color = P.textTertiary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        if (!wallpaperActive) {
            PrimaryButton("Set as wallpaper", Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { setWallpaper(context) }
        }

        SectionTitle("Widget", modifier = Modifier.padding(top = 24.dp, bottom = 6.dp))
        Text(
            "Long-press your home screen, choose Widgets, then Uphill to tick tasks off without opening the app.",
            style = Type.caption, color = P.textSecondary,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        Text(
            "Uphill ${BuildConfig.VERSION_NAME}",
            style = Type.small, color = P.textTertiary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp),
        )
    }
}

@Composable
private fun Group(title: String, note: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        SectionTitle(title, modifier = Modifier.padding(bottom = 10.dp))
        Column(Modifier.padding(horizontal = 16.dp)) { content() }
        if (note != null) {
            Text(note, style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp))
        }
    }
}

private fun isOurWallpaper(context: Context): Boolean =
    WallpaperManager.getInstance(context).wallpaperInfo?.packageName == context.packageName

private fun setWallpaper(context: Context) {
    val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
        WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
        ComponentName(context, UphillWallpaperService::class.java),
    )
    try {
        context.startActivity(direct)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
    }
}
