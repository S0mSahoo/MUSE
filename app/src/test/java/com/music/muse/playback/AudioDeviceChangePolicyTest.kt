package com.music.muse.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDeviceChangePolicyTest {

    @Test
    fun noDeviceChangesDoNotReconfigurePlayback() {
        assertFalse(AudioRouting.shouldReconfigureForDevices(emptyList()))
    }

    @Test
    fun captureOnlyDeviceChangesDoNotReconfigurePlayback() {
        assertFalse(AudioRouting.shouldReconfigureForDevices(listOf(false, false)))
    }

    @Test
    fun anyOutputDeviceChangeReconfiguresPlayback() {
        assertTrue(AudioRouting.shouldReconfigureForDevices(listOf(false, true)))
        assertTrue(AudioRouting.shouldReconfigureForDevices(listOf(true)))
    }
}
