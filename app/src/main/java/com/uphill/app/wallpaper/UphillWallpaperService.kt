package com.uphill.app.wallpaper

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import com.uphill.app.data.Sync
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.init
import com.uphill.app.scene.SceneAnimator
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import com.uphill.app.widget.WidgetLight
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The live wallpaper. It draws only while visible: about 30 frames a second while the boulder is
 * moving, then nothing but a redraw once a minute so the sky follows the clock. A check-off in the
 * app or widget reaches it through [TaskStore.state].
 */
class UphillWallpaperService : WallpaperService() {

    override fun onCreate() {
        super.onCreate()
        TaskStore.init(this)
    }

    override fun onCreateEngine(): Engine = UphillEngine()

    private inner class UphillEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val scope = MainScope()
        private val renderer = SceneRenderer()
        private val animator = SceneAnimator()
        private var visible = false
        private var width = 0f
        private var height = 0f
        private var parallax = 0f
        private var lastFrameAt = 0L

        private val frame = Runnable { renderFrame() }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(true)
            scope.launch {
                TaskStore.state.collect { if (visible) schedule(0) }
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
                TaskStore.settle()
                Sync.returned()
                lastFrameAt = 0L
                schedule(0)
            } else {
                handler.removeCallbacks(frame)
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            this.width = width.toFloat()
            this.height = height.toFloat()
            schedule(0)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            handler.removeCallbacks(frame)
            super.onSurfaceDestroyed(holder)
        }

        override fun onOffsetsChanged(
            xOffset: Float, yOffset: Float, xOffsetStep: Float, yOffsetStep: Float,
            xPixelOffset: Int, yPixelOffset: Int,
        ) {
            // Launchers report 0..1 across home-screen pages; centre it for a gentle parallax.
            parallax = if (isPreview) 0f else xOffset - 0.5f
            if (visible) schedule(0)
        }

        override fun onDestroy() {
            handler.removeCallbacks(frame)
            scope.cancel()
            super.onDestroy()
        }

        private fun schedule(delayMs: Long) {
            handler.removeCallbacks(frame)
            handler.postDelayed(frame, delayMs)
        }

        private fun renderFrame() {
            if (!visible || width <= 0f) return
            TaskStore.settle()
            val now = SystemClock.uptimeMillis()
            val dt = if (lastFrameAt == 0L) 0f else ((now - lastFrameAt) / 1000f).coerceAtMost(0.1f)
            lastFrameAt = now

            val target = SceneModel.target(TaskStore.state.value)
            val (f, animating) = animator.step(target, dt, parallax)

            val holder = surfaceHolder
            val canvas = runCatching { holder.lockCanvas() }.getOrNull() ?: return
            try {
                renderer.draw(canvas, width, height, f)
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }

            when {
                animating && !target.focusing -> schedule(33)
                animating -> schedule(50) // a slow, steady push during a focus session
                else -> {
                    lastFrameAt = 0L
                    Sync.returned()
                    WidgetLight.follow(this@UphillWallpaperService) // so that both change together
                    schedule(60_000) // the sky and the midnight reset follow the clock
                }
            }
        }
    }
}
