package com.uphill.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uphill.app.BuildConfig
import com.uphill.app.data.TaskStore

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            UphillTheme {
                // Status bar icons follow the theme: dark icons on white, light icons on black.
                val dark = isSystemInDarkTheme()
                val bg = P.bg.toArgb()
                DisposableEffect(dark) {
                    val style = if (dark) SystemBarStyle.dark(bg) else SystemBarStyle.light(bg, bg)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    onDispose { }
                }
                val state by TaskStore.state.collectAsStateWithLifecycle()
                LifecycleResumeEffect(Unit) {
                    TaskStore.settle()
                    onPauseOrDispose { }
                }
                Box(Modifier.background(P.bg).imePadding()) {
                    App(
                        state,
                        BuildConfig.VERSION_NAME,
                        // The bar steps aside while the keyboard is up, so the field being typed in stays in view.
                        showTabs = !WindowInsets.isImeVisible,
                        settingsExtras = { WallpaperAndWidgetSettings() },
                    )
                }
            }
        }
    }
}
