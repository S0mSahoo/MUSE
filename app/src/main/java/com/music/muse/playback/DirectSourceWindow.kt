package com.music.muse.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Testable process-wide admission window for Direct Source Stream. */
internal class DirectSourceWindow {
    data class State(val playing: Set<String>, val next: String?) {
        fun admits(mediaId: String): Boolean = mediaId in playing || mediaId == next
    }

    private val mutableState = MutableStateFlow(State(emptySet(), null))
    val state: StateFlow<State> = mutableState.asStateFlow()

    fun onPlaying(mediaIds: Set<String>): Boolean {
        val previous = mutableState.value
        if (previous.playing == mediaIds) return false
        mutableState.value = State(mediaIds, null)
        return true
    }

    fun openNext(mediaId: String): Boolean {
        val previous = mutableState.value
        if (previous.next == mediaId || mediaId in previous.playing) return false
        mutableState.value = previous.copy(next = mediaId)
        return true
    }

    fun closeNext() {
        val previous = mutableState.value
        if (previous.next != null) mutableState.value = previous.copy(next = null)
    }

    fun reset() {
        mutableState.value = State(emptySet(), null)
    }
}
