package com.music.muse.playback

import com.music.muse.data.innertube.StreamResolver

/**
 * Identifies resolver errors that are known not to become playable on retry.
 *
 * Media3 and coroutine boundaries may wrap the original exception, so inspect
 * a bounded cause chain while avoiding a self-referential cause.
 */
internal object PermanentLoadErrorClassifier {
    /** Media3 and coroutine wrappers are shallow; retain the existing bound. */
    private const val MAX_CAUSE_DEPTH = 8

    fun isPermanent(error: Throwable?): Boolean {
        var cause = error
        var depth = 0
        while (cause != null && depth++ < MAX_CAUSE_DEPTH) {
            if (cause is StreamResolver.PermanentlyUnplayableException) return true
            cause = cause.cause?.takeIf { it !== cause }
        }
        return false
    }
}
