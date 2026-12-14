package com.music.muse.playback

import com.music.muse.data.settings.TrackAnalysisState
import com.music.muse.playback.smart.TrackAnalysis

/**
 * Maps stored analysis and in-flight work to the state exposed by the
 * crossfade controller. A usable provisional result remains REFINING while
 * the full-track pass improves it; it must not regress to ANALYSING.
 */
internal object CrossfadeAnalysisState {
    fun resolve(analysis: TrackAnalysis, analysisRunning: Boolean): TrackAnalysisState = when {
        analysis.isUsable ->
            if (analysisRunning) TrackAnalysisState.REFINING else TrackAnalysisState.ANALYSED
        analysisRunning -> TrackAnalysisState.ANALYSING
        analysis.status == TrackAnalysis.STATUS_READY -> TrackAnalysisState.FAILED
        else -> TrackAnalysisState.WAITING
    }
}
