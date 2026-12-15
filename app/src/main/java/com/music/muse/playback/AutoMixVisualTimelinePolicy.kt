package com.music.muse.playback

import androidx.media3.common.MediaItem

/**
 * Validates whether a pending AutoMix visual generation still refers to the
 * active queue after service-owned append and post-handoff history mutations.
 *
 * The controller remains responsible for reading the player timeline and for
 * cancelling/publishing the visual generation. This policy owns only the
 * deterministic snapshot reconciliation rules.
 */
internal object AutoMixVisualTimelinePolicy {

    fun isValid(
        armedQueue: List<MediaItem>,
        armedCurrentIndex: Int,
        currentIndex: Int,
        currentQueueSize: Int,
        currentItemAt: (Int) -> MediaItem?,
        handedOff: Boolean,
        currentNextIndex: Int,
        incomingArmedIndex: Int,
    ): Boolean {
        val trim = armedCurrentIndex - currentIndex
        val retained = armedQueue.size - trim
        if (currentIndex !in 0 until currentQueueSize || trim < 0 || (!handedOff && trim != 0) ||
            retained > currentQueueSize
        ) return false

        if ((0 until retained).any { !sameQueueItem(armedQueue[it + trim], currentItemAt(it)) }) {
            return false
        }
        return handedOff || currentNextIndex == incomingArmedIndex
    }

    // MediaMetadata.equals does not compare the contents of extras.
    private fun sameQueueItem(expected: MediaItem, actual: MediaItem?): Boolean =
        actual != null && expected == actual && expected.queueEntryId == actual.queueEntryId &&
            expected.queueTier == actual.queueTier
}
