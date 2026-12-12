package com.music.muse.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FluidRhythmEngineTest {
    @Test
    fun bassAndMidDriveTheEnvelopeIndependentlyOfAutomix() {
        FluidRhythmEngine.reset()
        val bass = FluidRhythmEngine.tick(0.033f, low = 0.9f, mid = 0f, isPlaying = true)
        assertTrue(bass > 0f)
        val mid = FluidRhythmEngine.tick(0.033f, low = 0f, mid = 0.9f, isPlaying = true)
        assertTrue(mid > 0f)
    }

    @Test
    fun pausedPlaybackReleasesTheEnvelope() {
        FluidRhythmEngine.reset()
        repeat(8) { FluidRhythmEngine.tick(0.033f, low = 1f, mid = 0.5f, isPlaying = true) }
        val beforePause = FluidRhythmEngine.currentRhythmValue
        val afterPause = FluidRhythmEngine.tick(0.033f, low = 1f, mid = 1f, isPlaying = false)
        assertTrue(afterPause < beforePause)
    }

    @Test
    fun resetClearsTheEnvelope() {
        FluidRhythmEngine.tick(0.033f, low = 1f, mid = 1f, isPlaying = true)
        FluidRhythmEngine.reset()
        assertEquals(0f, FluidRhythmEngine.currentRhythmValue)
    }
}
