package com.music.muse.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMixCanvasReleasePolicyTest {
    @Test
    fun `decoder release stays blocked while standby is armed or mixing`() {
        assertFalse(AutoMixCanvasReleasePolicy.canRelease(AutoMixVisualPhase.ARMED, 20_000L, 1L))
        assertFalse(AutoMixCanvasReleasePolicy.canRelease(AutoMixVisualPhase.MIXING, 20_000L, 1L))
    }

    @Test
    fun `completed mix keeps decoder teardown off the terminal reveal frames`() {
        val completedAt = 10_000L
        assertFalse(
            AutoMixCanvasReleasePolicy.canRelease(
                AutoMixVisualPhase.COMPLETED,
                completedAt + AutoMixCanvasReleasePolicy.COMPLETED_RELEASE_GRACE_MS - 1,
                completedAt,
            ),
        )
        assertTrue(
            AutoMixCanvasReleasePolicy.canRelease(
                AutoMixVisualPhase.COMPLETED,
                completedAt + AutoMixCanvasReleasePolicy.COMPLETED_RELEASE_GRACE_MS,
                completedAt,
            ),
        )
    }

    @Test
    fun `cancelled mix releases after its shorter teardown grace`() {
        val cancelledAt = 20_000L
        assertFalse(
            AutoMixCanvasReleasePolicy.canRelease(
                AutoMixVisualPhase.CANCELLED,
                cancelledAt + AutoMixCanvasReleasePolicy.CANCELLED_RELEASE_GRACE_MS - 1,
                cancelledAt,
            ),
        )
        assertTrue(
            AutoMixCanvasReleasePolicy.canRelease(
                AutoMixVisualPhase.CANCELLED,
                cancelledAt + AutoMixCanvasReleasePolicy.CANCELLED_RELEASE_GRACE_MS,
                cancelledAt,
            ),
        )
    }

    @Test
    fun `decoder can release when no AutoMix visual generation exists`() {
        assertTrue(AutoMixCanvasReleasePolicy.canRelease(null, 0L, 0L))
    }
}
