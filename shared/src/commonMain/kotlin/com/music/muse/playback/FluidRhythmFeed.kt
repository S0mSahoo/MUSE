package com.music.muse.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Low-rate rhythm telemetry for visual effects.
 *
 * This feed is separate from the optional live visualizer setting: turning off
 * the waveform must not disable BeatSync. Values are observations of the
 * post-DSP signal and are never fed back into the audio path.
 */
data class FluidRhythmSample(
    val low: Float,
    val mid: Float,
    val sampledAtNanos: Long,
    val leadTimeMs: Long,
)

object FluidRhythmFeed {
    private val mutableState = MutableStateFlow<FluidRhythmSample?>(null)
    val state: StateFlow<FluidRhythmSample?> = mutableState.asStateFlow()

    fun publish(low: Float, mid: Float, sampledAtNanos: Long, leadTimeMs: Long) {
        mutableState.value = FluidRhythmSample(
            low = low.coerceIn(0f, 1f),
            mid = mid.coerceIn(0f, 1f),
            sampledAtNanos = sampledAtNanos,
            leadTimeMs = leadTimeMs.coerceIn(0L, 5_000L),
        )
    }

    fun clear() {
        mutableState.value = null
    }
}
