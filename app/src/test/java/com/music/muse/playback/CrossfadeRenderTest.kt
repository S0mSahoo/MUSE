package com.music.muse.playback

import com.music.muse.playback.smart.FilterTransitionVariant
import com.music.muse.playback.smart.TransitionStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadeRenderTest {

    private val config = CrossfadeRender.Config(
        bassSwapWidth = 0.10,
        swapBeats = 0.5,
        entryOpenBy = 0.60,
        vocalSafeEntryOpenBy = 0.80,
        blendEntryOpenBy = 0.45,
        blendEntryClashOpenBy = 0.70,
        blendExitFrom = 0.30,
        blendExitClashFrom = 0.12,
        filterBassSwapAt = 0.50,
        filterEchoAt = 0.80,
        echoKillBeats = 4.0,
        handoffAt = 0.5f,
    )

    @Test
    fun `classic crossfade keeps unsnapped defaults and midpoint handoff`() {
        val render = CrossfadeRender(
            config = config,
            style = TransitionStyle.EQUAL_POWER,
            bassSwap = false,
            advanced = false,
            beats = 16.0,
            lockPhase = true,
        )

        assertEquals(0.7, render.swapAt, 0.0001)
        assertEquals(0.2, render.swapWidth, 0.0001)
        assertEquals(0.5f, render.handoffAt, 0.0001f)
        assertFalse(render.phaseLock)
        assertFalse(render.echo)
    }

    @Test
    fun `advanced bass handoff snaps transition markers to beat and bar grid`() {
        val render = CrossfadeRender(
            config = config,
            style = TransitionStyle.DJ_FILTER,
            bassSwap = true,
            bassSwapFraction = 0.43,
            filterVariant = FilterTransitionVariant.BASS_HANDOFF,
            vocalOverlap = 0.5,
            advanced = true,
            beats = 16.0,
            lockPhase = true,
            echoSeconds = 0.25,
        )

        assertEquals(0.4375, render.swapAt, 0.0001)
        assertEquals(0.03125, render.swapWidth, 0.0001)
        assertEquals(0.5, render.filterSwapAt, 0.0001)
        assertEquals(0.5f, render.handoffAt, 0.0001f)
        assertEquals(0.5f, render.holdFaders, 0.0001f)
        assertEquals(0.75, render.echoAt, 0.0001)
        assertEquals(0.6875, render.echoFrom, 0.0001)
        assertEquals(0.25, render.echoKill, 0.0001)
        assertTrue(render.phaseLock)
        assertTrue(render.echo)
    }

    @Test
    fun `vocal clash is bounded and removes DJ fader hold at full collision`() {
        val render = CrossfadeRender(
            config = config,
            style = TransitionStyle.DJ_BLEND,
            bassSwap = true,
            advanced = true,
            beats = 16.0,
            vocalOverlap = 1.5,
        )

        assertEquals(1.0, render.clash, 0.0001)
        assertEquals(0f, render.holdFaders, 0.0001f)
        assertTrue(render.handoffAt in 0f..1f)
    }
}
