package com.music.muse.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Playback-window state for Direct Source Stream.
 *
 * Kept separate from the resolver so service teardown/recreation can close the
 * old window deterministically and the admission rules can be tested without
 * Android audio or network dependencies.
 */
internal class DirectSourceWindow {

    data class State(val playing: Set<String>, val next: String?) {
        fun admits(mediaId: String): Boolean = mediaId in playing || mediaId == next
    }

    private val mutableState = MutableStateFlow(State(emptySet(), null))
    val state: StateFlow<State> = mutableState.asStateFlow()

    /** Updates audible decks and drops a next-track grant that no longer belongs to one. */
    fun onPlaying(mediaIds: Set<String>): Boolean {
        val previous = mutableState.value
        if (previous.playing == mediaIds) return false
        mutableState.value = State(mediaIds, previous.next?.takeIf { it in mediaIds })
        return true
    }

    /** Opens one upcoming item. */
    fun openNext(mediaId: String): Boolean {
        val previous = mutableState.value
        if (previous.next == mediaId || mediaId in previous.playing) return false
        mutableState.value = previous.copy(next = mediaId)
        return true
    }

    /** Closes all grants when the owning playback service is torn down. */
    fun reset() {
        mutableState.value = State(emptySet(), null)
    }
}
