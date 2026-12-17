package com.music.muse.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MixWaveWindowPolicyTest {

    @Test
    fun `pads outgoing and incoming windows using the playback ratio`() {
        val (outgoing, incoming) = MixWaveWindowPolicy.calculate(
            outStart = 30.0,
            outEnd = 36.0,
            inStart = 5.0,
            ratio = 1.5,
        )

        assertEquals(25.56, outgoing.from, 0.000001)
        assertEquals(40.44, outgoing.to, 0.000001)
        assertEquals(0.0, incoming.from, 0.000001)
        assertEquals(20.66, incoming.to, 0.000001)
    }

    @Test
    fun `minimum overlap span prevents an empty waveform request`() {
        val (outgoing, incoming) = MixWaveWindowPolicy.calculate(
            outStart = 1.0,
            outEnd = 1.0,
            inStart = 0.5,
            ratio = 2.0,
        )

        assertTrue(outgoing.to > outgoing.from)
        assertTrue(incoming.to > incoming.from)
        assertEquals(4.12, outgoing.to, 0.000001)
        assertEquals(7.74, incoming.to, 0.000001)
    }

    @Test
    fun `waveform bins have a minimum and maximum bound`() {
        assertEquals(64, MixWaveWindowPolicy.binCount(0.0, 0.1))
        assertEquals(120, MixWaveWindowPolicy.binCount(0.0, 3.0))
        assertEquals(3_000, MixWaveWindowPolicy.binCount(0.0, 10_000.0))
    }

    @Test
    fun `faster incoming playback scales the incoming waveform window`() {
        val (_, faster) = MixWaveWindowPolicy.calculate(
            outStart = 10.0,
            outEnd = 18.0,
            inStart = 4.0,
            ratio = 0.5,
        )
        val (_, slower) = MixWaveWindowPolicy.calculate(
            outStart = 10.0,
            outEnd = 18.0,
            inStart = 4.0,
            ratio = 1.5,
        )

        assertTrue(slower.to - 4.0 > faster.to - 4.0)
    }
}
