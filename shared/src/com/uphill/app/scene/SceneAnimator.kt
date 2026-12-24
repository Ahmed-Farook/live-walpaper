package com.uphill.app.scene

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Turns a [SceneTarget] into smooth [Frame]s: the boulder eases toward its new place, the climber
 * walks while it moves, and a heavy push throws up dust. [step] says whether more frames are
 * needed, so the caller can stop drawing (and stop using battery) once everything has settled.
 */
class SceneAnimator {
    private var progress = -1f
    private var lastTarget = -1f
    private var phase = 0f
    private var dust = 0f
    private var time = 0f
    /** True while the boulder is on its way to a new place, rather than creeping or resting. */
    var moving = false
        private set

    /** Advances by [dt] seconds toward [target]. Returns the frame to draw and whether to keep animating. */
    fun step(target: SceneTarget, dt: Float, parallax: Float = 0f): Pair<Frame, Boolean> {
        if (progress < 0f) {
            progress = target.progress
            lastTarget = target.progress
        }
        // A jump of a heavy task's size or more earns a dramatic heave of dust.
        if (target.progress - lastTarget >= 0.18f) dust = 1f
        lastTarget = target.progress

        val diff = target.progress - progress
        moving = abs(diff) > 0.0015f
        if (moving) {
            // Ease out, with a minimum speed so the last stretch doesn't crawl.
            val speed = max(abs(diff) * 2.2f, 0.06f) * dt
            progress += if (diff > 0) min(speed, diff) else max(-speed, diff)
        } else {
            progress = target.progress
        }

        val pushing = (moving && diff > 0) || target.focusing
        if (pushing) phase += dt * (if (moving) 7f else 2.6f)
        dust = max(0f, dust - dt * 0.6f)
        time += dt

        val frame = Frame(
            progress = progress,
            hour = target.hour,
            pushPhase = phase,
            pushing = pushing,
            dust = dust,
            mist = target.mist,
            cairns = target.cairns,
            parallax = parallax,
            time = time,
            lamp = target.lamp,
            scene = target.scene,
        )
        return frame to (moving || dust > 0f || target.focusing)
    }
}
