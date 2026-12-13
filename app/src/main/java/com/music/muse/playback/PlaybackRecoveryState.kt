package com.music.muse.playback

/**
 * Single-flight recovery state for the active playback item.
 *
 * Media3 may report the same load failure more than once while a retry is
 * being prepared. A ticket makes those callbacks idempotent and lets delayed
 * recovery work prove that the same item still owns the retry before it
 * mutates the live queue.
 */
internal class PlaybackRecoveryState {
    internal data class Ticket(val mediaId: String, val attempt: Int, internal val generation: Long)

    private val lock = Any()
    private val attempts = HashMap<String, Int>()
    private var generation = 0L
    private var active: Ticket? = null

    fun begin(mediaId: String): Ticket? = synchronized(lock) {
        if (active?.mediaId == mediaId) return null
        Ticket(mediaId, (attempts[mediaId] ?: 0) + 1, ++generation).also {
            attempts[mediaId] = it.attempt
            active = it
        }
    }

    fun isCurrent(ticket: Ticket): Boolean = synchronized(lock) { active == ticket }

    fun finish(ticket: Ticket) = synchronized(lock) {
        if (active == ticket) active = null
    }

    fun clearAttempts(mediaId: String) = synchronized(lock) {
        attempts.remove(mediaId)
    }

    fun clear(mediaId: String) = synchronized(lock) {
        attempts.remove(mediaId)
        if (active?.mediaId == mediaId) active = null
    }

    fun onTrackBecameCurrent(mediaId: String?, retryingMediaId: String?) = synchronized(lock) {
        if (mediaId == null || mediaId != retryingMediaId) {
            attempts.clear()
            active = null
        }
    }

    fun reset() = synchronized(lock) {
        attempts.clear()
        active = null
        generation++
    }
}
