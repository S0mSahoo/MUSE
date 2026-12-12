package com.music.muse.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A rhythm window scheduled for the time its audio should reach the listener. */
data class FluidRhythmEvent(
    val dueAtNanos: Long,
    val level: Float,
)

/**
 * Small event queue shared by the audible sink and the player animation.
 * It is only enabled while the Fluid player theme is actually on screen.
 */
object FluidRhythmFeed {
    private val mutableEvents = MutableStateFlow<List<FluidRhythmEvent>>(emptyList())
    val events: StateFlow<List<FluidRhythmEvent>> = mutableEvents.asStateFlow()

    @Volatile
    var isEnabled: Boolean = false
        private set

    fun setEnabled(enabled: Boolean) {
        isEnabled = enabled
        if (!enabled) clear()
    }

    fun enqueue(events: List<FluidRhythmEvent>) {
        if (!isEnabled || events.isEmpty()) return
        mutableEvents.update { current -> (current + events).takeLast(MAX_PENDING_EVENTS) }
    }

    /**
     * Atomically removes every event due by [nowNanos] and returns the loudest.
     * Keeping the queue, rather than a single StateFlow sample, prevents the
     * 30 Hz UI clock from skipping 10 ms analysis windows.
     */
    fun consumeDue(nowNanos: Long): Float? {
        while (true) {
            val current = mutableEvents.value
            if (current.isEmpty()) return null
            var loudest = -1f
            val pending = ArrayList<FluidRhythmEvent>(current.size)
            current.forEach { event ->
                if (event.dueAtNanos <= nowNanos) loudest = maxOf(loudest, event.level)
                else pending += event
            }
            if (mutableEvents.compareAndSet(current, pending)) {
                return loudest.takeIf { it >= 0f }
            }
        }
    }

    fun clear() {
        mutableEvents.value = emptyList()
    }

    private const val MAX_PENDING_EVENTS = 512
}
