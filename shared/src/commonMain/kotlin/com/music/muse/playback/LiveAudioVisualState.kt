package com.music.muse.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Read-only, low-rate view of the audible PCM signal for the player UI. */
data class LiveAudioBands(
    val low: Float,
    val mid: Float,
    val high: Float,
    val sampledAtNanos: Long,
)

object LiveAudioVisualFeed {
    private val mutableState = MutableStateFlow<LiveAudioBands?>(null)
    val state: StateFlow<LiveAudioBands?> = mutableState.asStateFlow()

    /** Called by the audible normal PCM sink; never participates in sample output. */
    fun publish(low: Float, mid: Float, high: Float, sampledAtNanos: Long) {
        mutableState.value = LiveAudioBands(
            low = low.coerceIn(0f, 1f),
            mid = mid.coerceIn(0f, 1f),
            high = high.coerceIn(0f, 1f),
            sampledAtNanos = sampledAtNanos,
        )
    }

    fun clear() {
        mutableState.value = null
    }
}
