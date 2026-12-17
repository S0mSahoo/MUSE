package com.music.muse.playback

/**
 * Pure decisions shared by the service's Media3 load-error and recovery paths.
 *
 * Side effects stay in PlaybackService: this object decides whether another
 * recovery is allowed and whether a track that never became audible should be
 * skipped. It does not seek, discard bytes, alter sources, or change player
 * state.
 */
internal object PlaybackRecoveryPolicy {

    data class SkipDecision(
        val reason: String? = null,
        val skipLimitReached: Boolean = false,
    )

    fun shouldGiveUp(
        permanentVerdict: Boolean,
        attempts: Int,
        maxRecoveries: Int,
    ): Boolean {
        require(attempts > 0) { "Recovery attempts are one-based" }
        require(maxRecoveries >= 0) { "Maximum recoveries cannot be negative" }
        return permanentVerdict || attempts > maxRecoveries
    }

    /**
     * Preserve permanent verdict behavior: a permanent failure is skippable
     * even after a track has played and does not consume the transient skip
     * streak. Ordinary errors only skip when the track never became audible.
     */
    fun skipDecision(
        permanentVerdict: String?,
        neverStarted: Boolean,
        attempts: Int,
        errorCodeName: String,
        consecutiveErrorSkips: Int,
        maxConsecutiveSkips: Int,
    ): SkipDecision {
        if (permanentVerdict != null) return SkipDecision(reason = permanentVerdict)
        if (!neverStarted) return SkipDecision()
        if (consecutiveErrorSkips >= maxConsecutiveSkips) {
            return SkipDecision(skipLimitReached = true)
        }
        return SkipDecision(reason = "failed to start after $attempts attempts ($errorCodeName)")
    }

    /** Whether a load error says nothing against a complete cached copy. */
    fun isNetworkFault(errorCode: Int, offline: Boolean): Boolean =
        errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
            offline
}
