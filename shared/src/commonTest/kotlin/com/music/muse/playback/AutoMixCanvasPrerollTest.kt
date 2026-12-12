package com.music.muse.playback

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutoMixCanvasPrerollTest {
    private val window = AutoMixArtworkWindow(startSeconds = 12.0, endSeconds = 14.6)

    @Test
    fun `standby decoder starts only when ready and within preroll lead`() {
        assertFalse(AutoMixArtworkTuning.shouldPreRollCanvas(11.49, window, incomingReady = true))
        assertFalse(AutoMixArtworkTuning.shouldPreRollCanvas(11.5, window, incomingReady = false))
        assertTrue(AutoMixArtworkTuning.shouldPreRollCanvas(11.5, window, incomingReady = true))
        assertTrue(AutoMixArtworkTuning.shouldPreRollCanvas(12.0, window, incomingReady = true))
    }

    @Test
    fun `standby decoder does not pre roll when no reveal window exists`() {
        assertFalse(AutoMixArtworkTuning.shouldPreRollCanvas(12.0, null, incomingReady = true))
    }
}
