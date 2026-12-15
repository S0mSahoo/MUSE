package com.music.muse.playback

import kotlin.math.ceil

/**
 * Builds the normalized beat-grid markers shown by the Smart Mix preview and
 * live transition view. Kept independent of player/UI state so the timeline
 * math can be regression-tested without a running playback service.
 */
internal object MixBeatMarkerPlanner {

    /**
     * Returns beat positions within [outStart, outEnd] as fractions of that
     * interval. The latest downbeat at or before [outStart] anchors the grid;
     * when none exists, the interval start is the fallback anchor.
     */
    fun plan(
        downbeats: List<Double>,
        outStart: Double,
        outEnd: Double,
        beatSeconds: Double,
    ): FloatArray {
        if (beatSeconds <= 0) return FloatArray(0)
        val span = outEnd - outStart
        val anchor = downbeats.lastOrNull { it <= outStart } ?: outStart
        val first = anchor + ceil((outStart - anchor) / beatSeconds) * beatSeconds
        return generateSequence(first) { it + beatSeconds }
            .takeWhile { it <= outEnd + 1e-6 }
            .map { ((it - outStart) / span).toFloat() }
            .toList().toFloatArray()
    }
}
