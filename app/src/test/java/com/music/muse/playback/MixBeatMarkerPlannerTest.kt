package com.music.muse.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MixBeatMarkerPlannerTest {

    @Test
    fun usesLatestDownbeatAtOrBeforeTransitionStart() {
        val marks = MixBeatMarkerPlanner.plan(
            downbeats = listOf(1.0, 2.0, 4.0, 7.0),
            outStart = 5.0,
            outEnd = 9.0,
            beatSeconds = 1.0,
        )
        assertArrayEquals(floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f), marks, 0.0001f)
    }

    @Test
    fun fallsBackToTransitionStartWhenNoEarlierDownbeatExists() {
        val marks = MixBeatMarkerPlanner.plan(
            downbeats = listOf(8.0, 10.0),
            outStart = 5.0,
            outEnd = 7.0,
            beatSeconds = 0.5,
        )
        assertArrayEquals(floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f), marks, 0.0001f)
    }

    @Test
    fun includesBeatExactlyAtTransitionEnd() {
        val marks = MixBeatMarkerPlanner.plan(
            downbeats = listOf(0.0),
            outStart = 1.0,
            outEnd = 3.0,
            beatSeconds = 1.0,
        )
        assertEquals(3, marks.size)
        assertEquals(1f, marks.last(), 0.0001f)
    }

    @Test
    fun returnsNoMarkersWhenBeatDurationIsNonpositive() {
        assertEquals(0, MixBeatMarkerPlanner.plan(listOf(0.0), 1.0, 3.0, 0.0).size)
        assertEquals(0, MixBeatMarkerPlanner.plan(listOf(0.0), 1.0, 3.0, -1.0).size)
    }
}
