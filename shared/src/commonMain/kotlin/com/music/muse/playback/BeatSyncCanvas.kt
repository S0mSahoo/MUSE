package com.music.muse.playback

import kotlin.math.exp

/**
 * Subtle attack pulse for live Canvas artwork during a beat-matched Automix.
 *
 * The beat anchor and current time must use the same monotonic nanosecond clock.
 * The short attack envelope is deterministic, so the UI can sample it from its
 * graphics layer without driving recomposition of the player.
 */
fun beatSyncCanvasScale(
    playing: Boolean,
    beatMs: Float,
    beatAnchorNanos: Long,
    nowNanos: Long,
): Float {
    if (!playing || !beatMs.isFinite() || beatMs <= 0f) return 1f

    val beatNanos = (beatMs.toDouble() * 1_000_000.0)
        .coerceIn(1.0, Long.MAX_VALUE.toDouble())
        .toLong()
        .coerceAtLeast(1L)
    val elapsed = nowNanos - beatAnchorNanos
    val remainder = elapsed % beatNanos
    val phaseNanos = if (remainder < 0L) remainder + beatNanos else remainder
    val phase = phaseNanos.toDouble() / beatNanos.toDouble()

    // A short, decaying attack leaves the artwork at its natural size for the
    // rest of the beat. Keep the amplitude deliberately small and bounded.
    if (phase >= ATTACK_WINDOW) return 1f
    val pulse = exp(-phase * DECAY)
    return 1f + (pulse * MAX_SCALE_DELTA).toFloat()
}

private const val ATTACK_WINDOW = 0.22
private const val DECAY = 11.0
private const val MAX_SCALE_DELTA = 0.022
