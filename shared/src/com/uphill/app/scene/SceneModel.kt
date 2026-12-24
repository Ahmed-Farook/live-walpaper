package com.uphill.app.scene

import com.uphill.app.data.AppState
import com.uphill.app.data.LightMode
import com.uphill.app.data.Scene
import com.uphill.app.data.Task
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.min

/** Everything the scene needs, derived from the tasks and the clock. Pure, so it is easy to reason about. */
data class SceneTarget(
    /** 0 = boulder at the foot of the hill, 1 = at the summit. */
    val progress: Float,
    val total: Int,
    val done: Int,
    /** Hour of day as a fraction, 0..24, drives the sky. */
    val hour: Float,
    val focusing: Boolean,
    /** 0..1: mist rolls in on an afternoon with nothing done yet. */
    val mist: Float,
    /** Completed days in the last month, drawn as cairns on the far ridge. */
    val cairns: Int,
    val streak: Int,
    /** True: a fixed warm lamp lights the scene. False: the light follows the clock. */
    val lamp: Boolean,
    val scene: Scene = Scene.MOUNTAIN,
)

object SceneModel {
    fun target(state: AppState, now: LocalDateTime = LocalDateTime.now()): SceneTarget {
        val today: LocalDate = now.toLocalDate()
        val tasks = state.tasksOn(today)
        val total = tasks.sumOf { it.weight.units }

        // Steps, and a running focus session, creep the boulder up by their task's share, stopping just short.
        val focus = state.focus
        val focusTask = focus?.let { f -> tasks.firstOrNull { it.id == f.taskId && !it.done } }
        val climbed = tasks.fold(0f) { sum, t ->
            val left = if (focus != null && t.id == focusTask?.id) (Task.ALMOST - t.share) * focus.fraction(System.currentTimeMillis()) else 0f
            sum + t.weight.units * (t.share + left)
        }

        val progress = if (total == 0) 0f else (climbed / total).coerceIn(0f, 1f)
        val hour = now.hour + now.minute / 60f

        // Rolls in from 14:00 to 17:00 if nothing is done yet, and clears after 21:00: nights stay calm.
        val mist = if (tasks.isNotEmpty() && tasks.all { it.share == 0f }) {
            min(((hour - 14f) / 3f), ((22f - hour) / 1f)).coerceIn(0f, 1f)
        } else 0f

        val monthAgo = today.minusDays(30).toString()
        val cairns = state.summits.count { it >= monthAgo && it <= today.toString() }

        return SceneTarget(
            progress = progress,
            total = tasks.size,
            done = tasks.count { it.done },
            hour = hour,
            focusing = focusTask != null,
            mist = mist,
            cairns = cairns,
            streak = state.streak(today),
            lamp = state.settings.light == LightMode.LAMP,
            scene = state.settings.scene,
        )
    }
}

/** What is drawn on one frame: the target plus animation values. */
data class Frame(
    val progress: Float,
    val hour: Float,
    /** Advances while the climber pushes; drives the walk cycle. */
    val pushPhase: Float,
    /** True while the climber is actively pushing (moving or focusing). */
    val pushing: Boolean,
    /** 0..1 dust burst after a heavy push, fades out. */
    val dust: Float,
    val mist: Float,
    val cairns: Int,
    /** Horizontal parallax from the launcher's home-screen swipes, -0.5..0.5. */
    val parallax: Float = 0f,
    /** Drives drifting mist and rain. */
    val time: Float = 0f,
    val lamp: Boolean = true,
    val scene: Scene = Scene.MOUNTAIN,
)
