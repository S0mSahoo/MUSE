package com.music.muse.playback

import com.music.muse.data.settings.TrackAnalysisState
import com.music.muse.playback.smart.TrackAnalysis
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeAnalysisStateTest {
    @Test
    fun usableAnalysisBeingRefinedDoesNotRegressToAnalysing() {
        assertEquals(
            TrackAnalysisState.REFINING,
            CrossfadeAnalysisState.resolve(TrackAnalysis(status = TrackAnalysis.STATUS_READY, bpm = 120.0), true),
        )
    }

    @Test
    fun usableAnalysisWithoutWorkIsAnalysed() {
        assertEquals(
            TrackAnalysisState.ANALYSED,
            CrossfadeAnalysisState.resolve(TrackAnalysis(status = TrackAnalysis.STATUS_READY, bpm = 120.0), false),
        )
    }

    @Test
    fun analysisWithoutResultAndWithWorkIsAnalysing() {
        assertEquals(
            TrackAnalysisState.ANALYSING,
            CrossfadeAnalysisState.resolve(TrackAnalysis(), true),
        )
    }

    @Test
    fun completedButUnusableAnalysisIsFailed() {
        assertEquals(
            TrackAnalysisState.FAILED,
            CrossfadeAnalysisState.resolve(TrackAnalysis(status = TrackAnalysis.STATUS_READY), false),
        )
    }

    @Test
    fun missingAnalysisAndNoWorkIsWaiting() {
        assertEquals(
            TrackAnalysisState.WAITING,
            CrossfadeAnalysisState.resolve(TrackAnalysis(), false),
        )
    }
}
