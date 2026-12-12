package com.music.muse.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BeatSyncCanvasTest {
    private val beatMs = 500f
    private val beatNanos = 500_000_000L
    private val anchor = 10_000_000_000L

    @Test
    fun idleOrInvalidBeatReturnsNaturalScale() {
        assertEquals(1f, beatSyncCanvasScale(false, beatMs, anchor, anchor))
        assertEquals(1f, beatSyncCanvasScale(true, 0f, anchor, anchor))
        assertEquals(1f, beatSyncCanvasScale(true, -1f, anchor, anchor))
        assertEquals(1f, beatSyncCanvasScale(true, Float.NaN, anchor, anchor))
    }

    @Test
    fun beatAttackStartsAtTheConfiguredMaximum() {
        assertEquals(1.022f, beatSyncCanvasScale(true, beatMs, anchor, anchor), 0.00001f)
    }

    @Test
    fun pulseDecaysAcrossTheAttackWindowAndThenSettles() {
        val atStart = beatSyncCanvasScale(true, beatMs, anchor, anchor)
        val atTenPercent = beatSyncCanvasScale(true, beatMs, anchor, anchor + beatNanos / 10)
        val atTwentyPercent = beatSyncCanvasScale(true, beatMs, anchor, anchor + beatNanos / 5)
        val afterAttack = beatSyncCanvasScale(true, beatMs, anchor, anchor + beatNanos / 4)

        assertTrue(atStart > atTenPercent)
        assertTrue(atTenPercent > atTwentyPercent)
        assertEquals(1f, afterAttack)
    }

    @Test
    fun pulseRepeatsAtTheNextBeatBoundary() {
        assertEquals(
            beatSyncCanvasScale(true, beatMs, anchor, anchor),
            beatSyncCanvasScale(true, beatMs, anchor, anchor + beatNanos),
            0.00001f,
        )
    }

    @Test
    fun futureAnchorWrapsSafelyWithinTheBeat() {
        val beforeAnchor = beatSyncCanvasScale(true, beatMs, anchor, anchor - beatNanos / 10)
        val nearEndOfBeat = beatSyncCanvasScale(true, beatMs, anchor, anchor + beatNanos * 9 / 10)
        assertEquals(nearEndOfBeat, beforeAnchor, 0.00001f)
    }
}
