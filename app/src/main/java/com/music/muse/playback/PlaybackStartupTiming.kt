package com.music.muse.playback

/**
 * Correlates a player media-item transition with the first ready and audio-
 * advancing events for that item.
 *
 * This deliberately measures the player stage only. StreamResolver emits its
 * own per-strategy and total-resolution timings; comparing both on the same
 * media id separates resolver delay from player preparation / audio output.
 *
 * Callbacks run on Media3's application/event threads, never the real-time
 * audio render callback.
 */
internal class PlaybackStartupTiming(
    private val maxEntries: Int = 32,
) {
    data class Ready(
        val mediaId: String,
        val transitionToReadyMs: Long,
    )

    data class AudioStarted(
        val mediaId: String,
        val transitionToReadyMs: Long?,
        val transitionToAudioMs: Long,
    )

    private data class Started(
        val atMs: Long,
        var readyAtMs: Long? = null,
    )

    private val started = LinkedHashMap<String, Started>()

    init {
        require(maxEntries > 0) { "At least one startup entry must be retained" }
    }

    @Synchronized
    fun onMediaItemTransition(mediaId: String?, atMs: Long): Boolean {
        if (mediaId.isNullOrBlank()) return false
        started.remove(mediaId)
        started[mediaId] = Started(atMs)
        while (started.size > maxEntries) {
            val oldest = started.entries.iterator()
            if (!oldest.hasNext()) break
            oldest.next()
            oldest.remove()
        }
        return true
    }

    @Synchronized
    fun onReady(mediaId: String?, atMs: Long): Ready? {
        if (mediaId.isNullOrBlank()) return null
        val state = started[mediaId] ?: return null
        if (state.readyAtMs != null) return null
        val elapsed = elapsedSince(state.atMs, atMs) ?: return null
        state.readyAtMs = atMs
        return Ready(mediaId, elapsed)
    }

    @Synchronized
    fun onAudioPositionAdvancing(mediaId: String?, atMs: Long): AudioStarted? {
        if (mediaId.isNullOrBlank()) return null
        val state = started[mediaId] ?: return null
        val elapsed = elapsedSince(state.atMs, atMs) ?: return null
        started.remove(mediaId)
        val readyElapsed = state.readyAtMs?.let { elapsedSince(state.atMs, it) }
        return AudioStarted(
            mediaId = mediaId,
            transitionToReadyMs = readyElapsed,
            transitionToAudioMs = elapsed,
        )
    }

    @Synchronized
    fun clear(mediaId: String?) {
        if (!mediaId.isNullOrBlank()) started.remove(mediaId)
    }

    private fun elapsedSince(start: Long, end: Long): Long? =
        (end - start).takeIf { it >= 0L }
}
