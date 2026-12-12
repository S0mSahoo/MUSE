package com.music.muse.playback

import kotlin.math.exp
import kotlin.math.max

/**
 * Smooth bass/mid envelope for the player fluid-art layer.
 *
 * This observes the existing post-DSP visual feed only. It never receives or
 * mutates PCM buffers and is deliberately independent of Automix timing.
 */
object FluidRhythmEngine {
    private const val ATTACK_MS = 35f
    private const val RELEASE_MS = 180f

    @Volatile
    var currentRhythmValue: Float = 0f
        private set

    /**
     * Advance once per rendered frame. The strongest of the current bass and
     * mid bands wins so a kick or a snare-like mid transient can both move art.
     */
    fun tick(dtSeconds: Float, low: Float, mid: Float, isPlaying: Boolean): Float {
        val dtMs = (dtSeconds * 1_000f).coerceIn(1f, 100f)
        val target = if (isPlaying) {
            max(low.coerceIn(0f, 1f) * 0.85f, mid.coerceIn(0f, 1f) * 0.62f)
        } else {
            0f
        }
        val tau = if (target > currentRhythmValue) ATTACK_MS else RELEASE_MS
        currentRhythmValue = (
            currentRhythmValue + (target - currentRhythmValue) * (1f - exp(-dtMs / tau))
        ).coerceIn(0f, 1f)
        return currentRhythmValue
    }

    fun reset() {
        currentRhythmValue = 0f
    }
}
