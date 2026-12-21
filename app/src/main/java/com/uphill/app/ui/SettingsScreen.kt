package com.uphill.app.ui

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("SETTINGS", style = Heading, modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 4.dp))

        Section("Scene light") {
            Option(
                "Warm lamp",
                "The glow of a paper lightbox, day and night.",
                settings.light == LightMode.LAMP,
            ) { TaskStore.setLight(LightMode.LAMP) }
            Option(
                "Follow the clock",
                "Cool dawn, bright day, red dusk and moonlight.",
                settings.light == LightMode.CLOCK,
            ) { TaskStore.setLight(LightMode.CLOCK) }
        }

        Section("Focus length") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FOCUS_LENGTHS.forEach { m -> Chip("$m min", m == settings.focusMinutes, { TaskStore.setFocusMinutes(m) }) }
            }
        }

        Section("Rocks per day") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 4, 5, 7).forEach { n -> Chip("$n", n == settings.dailyCap, { TaskStore.setDailyCap(n) }) }
            }
            Text("A short list keeps the hill meaningful.", color = Muted, fontSize = 13.sp)
        }

        Section("Live wallpaper") {
            Text(
                if (wallpaperActive) "The climb is on your home screen. It moves whenever you finish a task."
                else "Put the climb on your home screen. The boulder moves whenever you finish a task.",
                color = Cream.copy(alpha = 0.9f), fontSize = 14.sp,
            )
            Text(
                "Some phones, Samsung among them, only allow still pictures on the lock screen. There you'll see the scene as it was when you last looked.",
                color = Muted, fontSize = 13.sp,
            )
            if (!wallpaperActive) PillButton("Set as wallpaper", primary = true) { setWallpaper(context) }
        }

        Section("Widget") {
            Text(
                "Long-press your home screen, choose Widgets, then Uphill to tick tasks off without opening the app.",
                color = Muted, fontSize = 13.sp,
            )
        }

        Text(
            "Uphill ${BuildConfig.VERSION_NAME}",
            color = Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp),
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Surface)
            .border(1.dp, Line, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = Cream, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun Option(title: String, body: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, if (selected) Amber else Line, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Text(title, color = if (selected) Amber else Cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = Muted, fontSize = 13.sp)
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
