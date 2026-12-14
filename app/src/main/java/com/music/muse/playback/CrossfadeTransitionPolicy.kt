package com.music.muse.playback

import androidx.media3.common.Player

/**
 * Shared trim for two tracks overlapping.
 *
 * Equal-power faders assume uncorrelated material. DJ bass-swap curves can
 * hold both faders at 1.0, and correlated bass then sums coherently, so
 * `1/sqrt(sum)` still permits ~1.19 full scale and hard clipping. Dividing by
 * the gain sum guarantees the pair cannot exceed full scale for any
 * correlation; it costs at most the extra trim at the overlap.
 */
internal fun crossfadeHeadroom(incomingGain: Float, outgoingGain: Float): Float {
    val sum = incomingGain.coerceAtLeast(0f) + outgoingGain.coerceAtLeast(0f)
    return if (sum <= 1f) 1f else 1f / sum
}

/**
 * A queue replacement or seek changes what the incoming item is, so the standby
 * copy is no longer a valid tail and the blend must be dropped. AutoPlay's
 * append does not change the playing item and is reconciled instead.
 */
internal fun shouldBailOnTransition(reason: Int): Boolean =
    reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED ||
        reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK

/** True when the transition would pair the current item with itself. */
internal fun isSelfTransition(currentIndex: Int, nextIndex: Int): Boolean = currentIndex == nextIndex

/** Whether any surface can show a mix waveform, making prefetch worthwhile. */
internal fun shouldPrefetchMixWaves(view: Any?, preview: Any?): Boolean = view != null || preview != null
