package com.music.muse.playback

import kotlin.math.exp

/**
 * LastWave-compatible fluid envelope. Analysis windows are queued by the sink
 * for their estimated audible time; the animation clock consumes the loudest
 * window due on each frame and holds that target between windows.
 */
object FluidRhythmEngine {
    private const val ATTACK_MS = 35f
    private const val RELEASE_MS = 180f

    @Volatile
    var currentRhythmValue: Float = 0f
        private set

    private var target = 0f

    /** Advanced once per rendered frame, on the UI thread. */
    fun tick(dtSeconds: Float, isPlaying: Boolean, nowNanos: Long): Float {
        val dtMs = (dtSeconds * 1_000f).coerceIn(1f, 100f)
        if (!FluidRhythmFeed.isEnabled || !isPlaying) {
            FluidRhythmFeed.clear()
            target = 0f
        } else {
            val due = FluidRhythmFeed.consumeDue(nowNanos)
            if (due != null) target = due.level
        }

        val tau = if (target > currentRhythmValue) ATTACK_MS else RELEASE_MS
        currentRhythmValue = (
            currentRhythmValue + (target - currentRhythmValue) * (1f - exp(-dtMs / tau))
        ).coerceIn(0f, 1f)
        return currentRhythmValue
    }

    fun reset() {
        target = 0f
        currentRhythmValue = 0f
        FluidRhythmFeed.clear()
    }
}
