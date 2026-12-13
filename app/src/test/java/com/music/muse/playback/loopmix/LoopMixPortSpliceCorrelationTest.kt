package com.music.muse.playback.loopmix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LoopMixPortSpliceCorrelationTest {

    @Test
    fun `fft correlation preserves positive and negative splice offsets`() {
        for (lag in listOf(-731, -127, -1, 0, 1, 239, 887)) {
            val random = Random(10_000 + lag)
            val song = FloatArray(LoopMixPort.SPLICE_CAPTURE) {
                random.nextFloat() * 2f - 1f
            }
            val deck = FloatArray(song.size) { index ->
                val sourceIndex = index - lag
                if (sourceIndex in song.indices) song[sourceIndex]
                else random.nextFloat() * 0.02f - 0.01f
            }

            val port = LoopMixPort().apply {
                song.copyInto(spliceSong)
                deck.copyInto(spliceDeck)
                spliceCaptured = true
            }

            val result = port.spliceLag()
            assertEquals("incorrect lag for $lag", lag, result?.first)
            assertTrue("weak correlation for $lag: $result", (result?.second ?: 0.0) > 0.99)
        }
    }

    @Test
    fun `uncaptured and silent splice buffers have no result`() {
        val port = LoopMixPort()
        assertNull(port.spliceLag())

        port.spliceCaptured = true
        assertNull(port.spliceLag())
    }

    @Test
    fun `search range is respected`() {
        val random = Random(77)
        val song = FloatArray(LoopMixPort.SPLICE_CAPTURE) {
            random.nextFloat() * 2f - 1f
        }
        val expectedLag = 500
        val deck = FloatArray(song.size) { index ->
            val sourceIndex = index - expectedLag
            if (sourceIndex in song.indices) song[sourceIndex] else 0f
        }
        val port = LoopMixPort().apply {
            song.copyInto(spliceSong)
            deck.copyInto(spliceDeck)
            spliceCaptured = true
        }

        val result = port.spliceLag(maxLag = 200)
        assertTrue(result == null || result.first in -200..200)
    }
}
