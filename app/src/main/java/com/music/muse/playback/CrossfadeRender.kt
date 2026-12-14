package com.music.muse.playback

import com.music.muse.playback.smart.FilterTransitionVariant
import com.music.muse.playback.smart.TransitionStyle
import com.music.muse.playback.smart.echoTailSeconds
import kotlin.math.round

/**
 * Immutable, per-transition render geometry derived from a Smart transition plan.
 *
 * This object owns no player, queue, lifecycle, coroutine, or audio-render state.
 * It resolves beat/bar-relative control points once when a transition is armed,
 * leaving the controller's periodic fade tick to apply the resolved values.
 */
internal class CrossfadeRender(
    private val config: Config,
    val style: TransitionStyle = TransitionStyle.EQUAL_POWER,
    val bassSwap: Boolean = false,
    bassSwapFraction: Double = 0.7,
    val filterSweep: Double = 0.0,
    val filterVariant: FilterTransitionVariant = FilterTransitionVariant.SWEEP,
    val vocalOverlap: Double = 0.0,
    /** Advanced Automix: DJ fader curves, moves on the beat, phase lock, tempo ease-back. */
    val advanced: Boolean = false,
    /** The overlap's length in outgoing beats; 0 when the grid is not trusted. */
    beats: Double = 0.0,
    lockPhase: Boolean = false,
    /** The plan's echo time; 0 for no echo out. */
    echoSeconds: Double = 0.0,
) {
    internal data class Config(
        val bassSwapWidth: Double,
        val swapBeats: Double,
        val entryOpenBy: Double,
        val vocalSafeEntryOpenBy: Double,
        val blendEntryOpenBy: Double,
        val blendEntryClashOpenBy: Double,
        val blendExitFrom: Double,
        val blendExitClashFrom: Double,
        val filterBassSwapAt: Double,
        val filterEchoAt: Double,
        val echoKillBeats: Double,
        val handoffAt: Float,
    )

    private val grid = if (advanced && beats >= 2.0) beats else 0.0
    val clash = vocalOverlap.coerceIn(0.0, 1.0)

    /** Echo the outgoing track out rather than fading or filtering it away. Needs the grid it repeats on. */
    val echo = grid > 0 && echoSeconds > 0.0
    val echoSecondsF = echoSeconds.toFloat()

    /** How long the repeats ring after the dry signal goes, in ms. */
    val echoTailMs = (echoTailSeconds(echoSeconds) * 1000).toFloat()

    /** Hold the two beats in phase by nudging the incoming track's speed. */
    val phaseLock = advanced && lockPhase

    val swapAt = onBeat(bassSwapFraction.coerceIn(0.05, 0.95))

    /** The low end changes hands over half a beat that ends on [swapAt]; classically, centred on it. */
    val swapWidth = if (grid > 0) config.swapBeats / grid else 2 * config.bassSwapWidth
    val swapFrom = if (grid > 0) swapAt - swapWidth else swapAt - config.bassSwapWidth
    val entryOpenBy = onBar(
        when (filterVariant) {
            FilterTransitionVariant.SWEEP -> config.entryOpenBy
            FilterTransitionVariant.BASS_HANDOFF -> 0.38
            FilterTransitionVariant.ECHO_RIDE -> 0.52
        },
    )
    val vocalEntryOpenBy = onBar(entryOpenBy + (config.vocalSafeEntryOpenBy - entryOpenBy) * clash)
    val blendEntryOpenBy = onBar(config.blendEntryOpenBy + (config.blendEntryClashOpenBy - config.blendEntryOpenBy) * clash)
    val blendExitFrom = onBar(config.blendExitFrom + (config.blendExitClashFrom - config.blendExitFrom) * clash)
    val filterSwapAt = onBar(
        when (filterVariant) {
            FilterTransitionVariant.SWEEP -> config.filterBassSwapAt
            FilterTransitionVariant.BASS_HANDOFF -> 0.43
            FilterTransitionVariant.ECHO_RIDE -> 0.58
        },
    )
    val filterSwapAtF = filterSwapAt.toFloat()

    /**
     * Where the dry outgoing signal is killed and only its echo goes on:
     * the filter ride's bass handover. The send opens across the beat before
     * it, so what repeats is that one beat — the DJ move of hitting echo on
     * the last beat and pulling the fader.
     */
    val echoAt = onBar(config.filterEchoAt)
    val echoFrom = if (grid > 0) echoAt - 1.0 / grid else echoAt
    val echoKill = if (grid > 0) config.echoKillBeats / grid else 0.0

    /**
     * How much of the DJ fader curve a blend keeps: all of it for two tracks
     * that don't sing over each other, none — plain equal power — for a
     * head-on vocal collision, where both faders up would only be louder.
     */
    val holdFaders = (1.0 - clash).toFloat()
    val swapAtF = swapAt.toFloat()

    /**
     * Where a held outgoing fader starts to fall: no later than the midpoint,
     * and at least a bar before the end, so no fall is ever steeper than one
     * bar.
     */
    val fallFrom = minOf(swapAtF, 0.5f, if (grid > 0) (1.0 - 4.0 / grid).toFloat() else 0.5f)
        .coerceAtLeast(0f)

    /** Where the session moves to the incoming track. */
    val handoffAt = when {
        !advanced -> config.handoffAt
        style == TransitionStyle.DJ_BLEND && bassSwap -> swapAtF
        style == TransitionStyle.DJ_FILTER && filterVariant == FilterTransitionVariant.BASS_HANDOFF -> filterSwapAtF
        else -> config.handoffAt
    }

    private fun onBeat(fraction: Double): Double =
        if (grid > 0) (round(fraction * grid) / grid).coerceIn(1.0 / grid, 1.0 - 1.0 / grid) else fraction

    private fun onBar(fraction: Double): Double =
        if (grid >= 8.0) {
            (round(fraction * grid / 4.0) * 4.0 / grid).coerceIn(4.0 / grid, 1.0 - 4.0 / grid)
        } else {
            onBeat(fraction)
        }
}
