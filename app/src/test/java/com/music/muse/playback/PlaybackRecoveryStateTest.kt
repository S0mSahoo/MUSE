package com.music.muse.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class PlaybackRecoveryStateTest {

    @Test
    fun duplicateFailuresForSameItemShareOneRecoveryTicket() {
        val state = PlaybackRecoveryState()

        val first = state.begin("track-a")
        val duplicate = state.begin("track-a")

        assertNotNull(first)
        assertNull("a second Media3 error must not schedule another retry", duplicate)
        assertEquals(1, first!!.attempt)
        assertTrue(state.isCurrent(first))
    }

    @Test
    fun concurrentFailuresForOneItemCreateExactlyOneTicket() {
        val state = PlaybackRecoveryState()
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(8)
        try {
            val results = (0 until 8).map {
                pool.submit<PlaybackRecoveryState.Ticket?> {
                    start.await()
                    state.begin("same-track")
                }
            }
            start.countDown()
            val tickets = results.map { it.get() }
            assertEquals(1, tickets.count { it != null })
            assertEquals(1, tickets.filterNotNull().single().attempt)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun retryTransitionPreservesBudgetButManualReplayResetsIt() {
        val state = PlaybackRecoveryState()
        val first = state.begin("track-a")!!
        state.onTrackBecameCurrent("track-a", retryingMediaId = "track-a")
        state.finish(first)

        val second = state.begin("track-a")!!
        assertEquals(2, second.attempt)

        state.onTrackBecameCurrent("track-a", retryingMediaId = null)
        assertFalse("manual replay must invalidate an old delayed recovery", state.isCurrent(second))
        assertEquals(1, state.begin("track-a")!!.attempt)
    }

    @Test
    fun changingTrackInvalidatesOldTicketAndStartsFreshBudget() {
        val state = PlaybackRecoveryState()
        val old = state.begin("track-a")!!

        state.onTrackBecameCurrent("track-b", retryingMediaId = null)

        assertFalse(state.isCurrent(old))
        assertEquals(1, state.begin("track-b")!!.attempt)
    }

    @Test
    fun staleCompletionCannotReleaseNewerRecovery() {
        val state = PlaybackRecoveryState()
        val old = state.begin("track-a")!!
        state.onTrackBecameCurrent("track-b", retryingMediaId = null)
        val current = state.begin("track-b")!!

        state.finish(old)

        assertTrue(state.isCurrent(current))
    }

    @Test
    fun clearAndResetReleaseOnlyTheRelevantState() {
        val state = PlaybackRecoveryState()
        val ticket = state.begin("track-a")!!
        state.clear("track-a")
        assertFalse(state.isCurrent(ticket))
        assertEquals(1, state.begin("track-a")!!.attempt)

        state.reset()
        assertEquals(1, state.begin("track-b")!!.attempt)
    }
}
