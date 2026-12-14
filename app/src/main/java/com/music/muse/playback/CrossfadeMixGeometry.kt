package com.music.muse.playback

/**
 * Immutable timeline geometry used by the Smart Mix preview.
 *
 * The values are resolved from the active transition plan by
 * [CrossfadeController]. This type only derives the preview context bounds;
 * it owns no player, transition, coroutine, or waveform state.
 */
internal class CrossfadeMixGeometry(
    val outStart: Double,
    val outEnd: Double,
    val inStart: Double,
    val inEnd: Double,
    val ratio: Double,
    private val contextFraction: Double,
) {
    val outSpan: Double get() = outEnd - outStart
    val context: Double get() = outSpan * contextFraction
    val outFrom: Double get() = outStart - context
    val outTo: Double get() = outEnd + context
    val inFrom: Double get() = inStart - context * ratio
    val inTo: Double get() = inEnd + context * ratio
}
