package com.uphill.app.ui

import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.uphill.app.data.AppState
import com.uphill.app.wallpaper.UphillWallpaperService
import com.uphill.app.widget.SmallWidgetReceiver
import com.uphill.app.widget.TaskWidgetReceiver
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The live wallpaper part of Settings. */
@Composable
fun WallpaperSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var placement by remember { mutableStateOf(wallpaperPlacement(context)) }
    var confirmOff by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        placement = wallpaperPlacement(context)
        onPauseOrDispose { }
    }

    if (confirmOff) {
        AlertDialog(
            onDismissRequest = { confirmOff = false },
            containerColor = if (P.dark) P.surface else P.bg,
            title = { Text("Turn off live wallpaper?", style = Type.title, color = P.text) },
            text = {
                Text(
                    "Your phone goes back to its default wallpaper. You can turn the climb on again any time.",
                    style = Type.caption, color = P.textSecondary,
                )
            },
            confirmButton = {
                PillButton("Turn off", primary = true) {
                    confirmOff = false
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { turnOffWallpaper(context, placement) }
                        placement = wallpaperPlacement(context)
                        if (!ok) Toast.makeText(context, "Couldn't turn it off. Pick another wallpaper in your phone's settings.", Toast.LENGTH_LONG).show()
                    }
                }
            },
            dismissButton = { PillButton("Keep it", primary = false) { confirmOff = false } },
        )
    }

    Column(Modifier.padding(bottom = 24.dp)) {
        SectionTitle("Live wallpaper", modifier = Modifier.padding(bottom = 6.dp))
        Text(
            "The climb, on your home or lock screen. The boulder moves whenever you finish a task.",
            style = Type.caption, color = P.textSecondary,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        StatusRow("Home screen", placement.home)
        Divider()
        StatusRow("Lock screen", placement.lock)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(if (placement.any) "Change home or lock screen" else "Set as wallpaper") { setWallpaper(context) }
            if (placement.any) SecondaryButton("Turn off live wallpaper") { confirmOff = true }
        }
        Text(
            "Your phone asks where to show it. Some phones, Samsung among them, only allow still pictures on the lock screen.",
            style = Type.caption, color = P.textSecondary,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

/** The home-screen widget part of Settings. */
@Composable
fun WidgetSettings(state: AppState) {
    val context = LocalContext.current
    Column(Modifier.padding(bottom = 8.dp)) {
        SectionTitle("Widget", modifier = Modifier.padding(bottom = 6.dp))
        Text(
            "Tick off and add tasks on your home screen. Long-press the widget to get back to these options.",
            style = Type.caption, color = P.textSecondary,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        WidgetLook(state)
        val widgets = remember { AppWidgetManager.getInstance(context) }
        if (widgets.isRequestPinAppWidgetSupported) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Add widget to home screen") {
                    widgets.requestPinAppWidget(ComponentName(context, TaskWidgetReceiver::class.java), null, null)
                }
                SecondaryButton("Add the small one, with your next task") {
                    widgets.requestPinAppWidget(ComponentName(context, SmallWidgetReceiver::class.java), null, null)
                }
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, on: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Type.body, color = P.text, modifier = Modifier.weight(1f))
        Text(if (on) "On" else "Off", style = Type.label, color = if (on) P.text else P.textSecondary)
    }
}

/** Where our live wallpaper is showing right now. */
private data class Placement(val home: Boolean, val lock: Boolean) {
    val any get() = home || lock
}

private fun wallpaperPlacement(context: Context): Placement {
    val wm = WallpaperManager.getInstance(context)
    val home = wm.wallpaperInfo?.packageName == context.packageName
    // A negative id means the lock screen has no wallpaper of its own and shows the home one.
    val lock = when {
        wm.getWallpaperId(WallpaperManager.FLAG_LOCK) < 0 -> home
        Build.VERSION.SDK_INT >= 34 -> wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.packageName == context.packageName
        else -> false
    }
    return Placement(home, lock)
}

/** Clears only the screens showing our wallpaper, so a separate lock screen picture is left alone. */
private fun turnOffWallpaper(context: Context, at: Placement): Boolean {
    val which = (if (at.home) WallpaperManager.FLAG_SYSTEM else 0) or (if (at.lock) WallpaperManager.FLAG_LOCK else 0)
    return try {
        if (which != 0) WallpaperManager.getInstance(context).clear(which)
        true
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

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
