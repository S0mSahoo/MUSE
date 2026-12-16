package com.music.muse.playback

import kotlinx.coroutines.Job
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackJobOwnerTest {
    @Test
    fun replacingJobCancelsPreviousOwner() {
        val owner = PlaybackJobOwner()
        val previous = Job()
        val current = Job()

        owner.replace(previous)
        owner.replace(current)

        assertTrue(previous.isCancelled)
        assertFalse(current.isCancelled)
    }

    @Test
    fun releaseCancelsAndClearsCurrentOwner() {
        val owner = PlaybackJobOwner()
        val current = Job()
        owner.replace(current)

        owner.cancel()
        owner.cancel()

        assertTrue(current.isCancelled)
    }
}
