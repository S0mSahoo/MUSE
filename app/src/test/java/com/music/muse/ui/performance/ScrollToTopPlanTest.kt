package com.music.muse.ui.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ScrollToTopPlanTest {

    @Test
    fun `already-at-top wins before empty-layout guard`() {
        assertSame(
            ScrollToTopPlan.AlreadyAtTop,
            scrollToTopPlan(0, 0, emptyList(), farListThreshold = 15),
        )
    }

    @Test
    fun `non-top empty layout is left untouched`() {
        assertSame(
            ScrollToTopPlan.NoVisibleItems,
            scrollToTopPlan(3, 12, emptyList(), farListThreshold = 15),
        )
    }

    @Test
    fun `near list estimates distance from average visible height`() {
        assertEquals(
            ScrollToTopPlan.Near(362f),
            scrollToTopPlan(3, 2, listOf(100, 120, 140), farListThreshold = 15),
        )
    }

    @Test
    fun `threshold itself remains on the animated near path`() {
        assertEquals(
            ScrollToTopPlan.Near(1_502f),
            scrollToTopPlan(15, 2, listOf(100, 100), farListThreshold = 15),
        )
    }

    @Test
    fun `far list jumps exactly one threshold closer to the top`() {
        assertEquals(
            ScrollToTopPlan.Far(targetIndex = 5),
            scrollToTopPlan(20, 7, listOf(100, 120), farListThreshold = 15),
        )
    }

    @Test
    fun `zero threshold does not produce a negative target`() {
        assertEquals(
            ScrollToTopPlan.Far(targetIndex = 4),
            scrollToTopPlan(4, 0, listOf(80), farListThreshold = 0),
        )
    }
}
