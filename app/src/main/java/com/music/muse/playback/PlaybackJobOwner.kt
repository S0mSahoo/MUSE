package com.music.muse.playback

import kotlinx.coroutines.Job

/**
 * Owns one replaceable coroutine job and makes teardown unconditional.
 *
 * A controller can be released while its parent scope remains alive (for
 * example, when output players are rebuilt), so parent-scope cancellation
 * alone is not a sufficient lifecycle boundary.
 */
internal class PlaybackJobOwner {
    private var job: Job? = null

    fun replace(next: Job) {
        job?.cancel()
        job = next
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}
