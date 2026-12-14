package com.music.muse.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeMixGeometryTest {

    @Test
    fun `preview context is derived from outgoing overlap span`() {
        val geometry = CrossfadeMixGeometry(
            outStart = 10.0,
            outEnd = 20.0,
            inStart = 30.0,
            inEnd = 50.0,
            ratio = 2.0,
            contextFraction = 0.24,
        )

        assertEquals(10.0, geometry.outSpan, 0.000001)
        assertEquals(2.4, geometry.context, 0.000001)
        assertEquals(7.6, geometry.outFrom, 0.000001)
        assertEquals(22.4, geometry.outTo, 0.000001)
        assertEquals(25.2, geometry.inFrom, 0.000001)
        assertEquals(54.8, geometry.inTo, 0.000001)
    }

    @Test
    fun `equal speed preview applies the same context on both timelines`() {
        val geometry = CrossfadeMixGeometry(
            outStart = 4.0,
            outEnd = 14.0,
            inStart = 8.0,
            inEnd = 18.0,
            ratio = 1.0,
            contextFraction = 0.24,
        )

        assertEquals(2.4, geometry.context, 0.000001)
        assertEquals(1.6, geometry.outFrom, 0.000001)
        assertEquals(16.4, geometry.outTo, 0.000001)
        assertEquals(5.6, geometry.inFrom, 0.000001)
        assertEquals(20.4, geometry.inTo, 0.000001)
    }
}
