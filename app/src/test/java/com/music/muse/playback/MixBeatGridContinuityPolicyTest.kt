package com.music.muse.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MixBeatGridContinuityPolicyTest {

    @Test
    fun unchangedGridIsContinuous() {
        assertTrue(MixBeatGridContinuityPolicy.isSameGrid(500f, 100_000_000L, 500f, 100_000_000L))
    }

    @Test
    fun tempoDifferenceWithinHalfPercentIsContinuous() {
        assertTrue(MixBeatGridContinuityPolicy.isSameGrid(500f, 0L, 502f, 0L))
    }

    @Test
    fun tempoDifferenceBeyondHalfPercentIsNotContinuous() {
        assertFalse(MixBeatGridContinuityPolicy.isSameGrid(500f, 0L, 503f, 0L))
    }

    @Test
    fun anchorComparisonWrapsAtBeatBoundary() {
        assertTrue(MixBeatGridContinuityPolicy.isSameGrid(500f, 100_000_000L, 500f, 590_000_000L))
    }

    @Test
    fun anchorDriftBeyondToleranceIsNotContinuous() {
        assertFalse(MixBeatGridContinuityPolicy.isSameGrid(500f, 100_000_000L, 500f, 626_000_000L))
    }

    @Test
    fun nonpositiveBeatDurationsOnlyMatchEachOther() {
        assertTrue(MixBeatGridContinuityPolicy.isSameGrid(0f, 0L, -1f, 1L))
        assertFalse(MixBeatGridContinuityPolicy.isSameGrid(0f, 0L, 500f, 0L))
        assertFalse(MixBeatGridContinuityPolicy.isSameGrid(500f, 0L, 0f, 0L))
    }
}
