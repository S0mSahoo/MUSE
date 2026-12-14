package com.music.muse.playback

/**
 * Owns the bounded continuation request's consecutive-failure backoff.
 *
 * A successful page resets the retry budget. After the configured delays are
 * consumed, the next failure is terminal and lets the caller hand off loading.
 */
internal class BoundedContinuationRetryPolicy(
    private val retryDelaysMs: List<Long> = DEFAULT_RETRY_DELAYS_MS,
) {
    private var consecutiveFailures = 0

    /**
     * Returns the delay before the next attempt, or null when the retry budget
     * is exhausted. The first failure consumes the first delay.
     */
    fun onFailure(): Long? {
        consecutiveFailures += 1
        return retryDelaysMs.getOrNull(consecutiveFailures - 1)
    }

    /** A successful continuation page starts a fresh retry budget. */
    fun onSuccess() {
        consecutiveFailures = 0
    }

    private companion object {
        val DEFAULT_RETRY_DELAYS_MS = listOf(2_000L, 5_000L, 15_000L)
    }
}
