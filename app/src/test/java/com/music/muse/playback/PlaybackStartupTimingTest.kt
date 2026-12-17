package com.music.muse.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStartupTimingTest {

    @Test
    fun `records transition to ready and first audio separately`() {
        val timing = PlaybackStartupTiming()
        assertTrue(timing.onMediaItemTransition("video", 1_000L))

        assertEquals(PlaybackStartupTiming.Ready("video", 350L), timing.onReady("video", 1_350L))
        assertEquals(
            PlaybackStartupTiming.AudioStarted("video", 350L, 1_250L),
            timing.onAudioPositionAdvancing("video", 2_250L),
        )
    }

    @Test
    fun `ready is recorded only once for a transition`() {
        val timing = PlaybackStartupTiming()
        timing.onMediaItemTransition("video", 10L)

        assertEquals(PlaybackStartupTiming.Ready("video", 20L), timing.onReady("video", 30L))
        assertNull(timing.onReady("video", 40L))
    }

    @Test
    fun `ignores callbacks without a matching transition`() {
        val timing = PlaybackStartupTiming()

        assertNull(timing.onReady("video", 100L))
        assertNull(timing.onAudioPositionAdvancing("video", 100L))
    }

    @Test
    fun `same track transition starts a new measurement`() {
        val timing = PlaybackStartupTiming()
        timing.onMediaItemTransition("video", 100L)
        timing.onReady("video", 150L)

        timing.onMediaItemTransition("video", 500L)

        assertEquals(PlaybackStartupTiming.Ready("video", 25L), timing.onReady("video", 525L))
        assertEquals(
            PlaybackStartupTiming.AudioStarted("video", 25L, 80L),
            timing.onAudioPositionAdvancing("video", 580L),
        )
    }

    @Test
    fun `invalid audio callback does not consume a pending measurement`() {
        val timing = PlaybackStartupTiming()
        timing.onMediaItemTransition("video", 100L)
        timing.onReady("video", 120L)

        assertNull(timing.onAudioPositionAdvancing("video", 90L))
        assertEquals(
            PlaybackStartupTiming.AudioStarted("video", 20L, 30L),
            timing.onAudioPositionAdvancing("video", 130L),
        )
    }

    @Test
    fun `transition cache is bounded`() {
        val timing = PlaybackStartupTiming(maxEntries = 2)
        timing.onMediaItemTransition("one", 1L)
        timing.onMediaItemTransition("two", 2L)
        timing.onMediaItemTransition("three", 3L)

        assertNull(timing.onReady("one", 4L))
        assertEquals(PlaybackStartupTiming.Ready("two", 2L), timing.onReady("two", 4L))
        assertEquals(PlaybackStartupTiming.Ready("three", 1L), timing.onReady("three", 4L))
    }

    @Test
    fun `invalid monotonic deltas are discarded without consuming later callbacks`() {
        val timing = PlaybackStartupTiming()
        timing.onMediaItemTransition("video", 100L)

        assertNull(timing.onReady("video", 90L))
        assertEquals(PlaybackStartupTiming.Ready("video", 20L), timing.onReady("video", 120L))
        assertFalse(timing.onMediaItemTransition("", 130L))
    }

}
