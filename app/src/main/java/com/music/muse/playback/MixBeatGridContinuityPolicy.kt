package com.music.muse.playback

import kotlin.math.abs

/**
 * Determines whether a newly sampled Smart Mix beat grid is close enough to
 * the last published grid that its visual timeline need not be republished.
 */
internal object MixBeatGridContinuityPolicy {
    const val ANCHOR_TOLERANCE_NANOS = 25_000_000L
    private const val TEMPO_TOLERANCE = 0.005f

    fun isSameGrid(
        lastBeatMs: Float,
        lastAnchorNanos: Long,
        beatMs: Float,
        anchorNanos: Long,
    ): Boolean {
        if (beatMs <= 0f || lastBeatMs <= 0f) return beatMs <= 0f && lastBeatMs <= 0f
        if (abs(beatMs - lastBeatMs) > beatMs * TEMPO_TOLERANCE) return false
        val beatNanos = (beatMs * 1_000_000.0).toLong().coerceAtLeast(1L)
        // Compare anchors modulo one beat, choosing the shorter direction.
        val offset = Math.floorMod(anchorNanos - lastAnchorNanos, beatNanos)
        return minOf(offset, beatNanos - offset) <= ANCHOR_TOLERANCE_NANOS
    }
}
