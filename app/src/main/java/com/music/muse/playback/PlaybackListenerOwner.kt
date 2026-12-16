package com.music.muse.playback

/**
 * Identifies the physical player that owns a listener registration.
 *
 * Equality is deliberately referential: two ExoPlayers can represent the same
 * media item and queue position while only one currently owns the session.
 */
internal class PlaybackListenerOwner<T : Any>(private val owner: T) {
    fun isCurrent(active: T?): Boolean = active === owner
}
