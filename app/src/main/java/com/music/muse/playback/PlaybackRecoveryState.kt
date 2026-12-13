package com.music.muse.playback

/**
 * Single-flight recovery state for the active playback item.
 *
 * Media3 may report the same load failure more than once while a retry is
 * being prepared. A ticket makes those callbacks idempotent and lets delayed
 * recovery work prove that the same item still owns the retry before it
 * mutates the live queue. Attempts survive only the retry transition that
 * created them; a user-initiated replay or a genuinely new track starts clean.
 */
internal class PlaybackRecoveryState {

    internal data class Ticket(
        val mediaId: String,
        val attempt: Int,
        internal val generation: Long,
    )

    private val lock = Any()
    private val attempts = HashMap<String, Int>()
    private var generation = 0L
    private var active: Ticket? = null

    /** Starts one recovery for [mediaId], or null when that item is already recovering. */
    fun begin(mediaId: String): Ticket? = synchronized(lock) {
        if (active?.mediaId == mediaId) return null
        val ticket = Ticket(
            mediaId = mediaId,
            attempt = (attempts[mediaId] ?: 0) + 1,
            generation = ++generation,
        )
        attempts[mediaId] = ticket.attempt
        active = ticket
        ticket
    }

    /** Whether [ticket] still owns the current delayed recovery operation. */
    fun isCurrent(ticket: Ticket): Boolean = synchronized(lock) { active == ticket }

    /** Releases only the exact operation that is finishing. */
    fun finish(ticket: Ticket) = synchronized(lock) {
        if (active == ticket) active = null
    }

    /** Clears the source-specific retry budget after switching to a genuinely new rendition. */
    fun clear(mediaId: String) = synchronized(lock) {
        attempts.remove(mediaId)
        if (active?.mediaId == mediaId) active = null
    }

    /**
     * Called when Media3 reports a new current item. Only the transition
     * explicitly marked as our own retry retains its attempt budget/ticket.
     */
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
