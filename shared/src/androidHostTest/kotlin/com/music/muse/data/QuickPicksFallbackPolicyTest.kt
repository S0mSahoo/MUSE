package com.music.muse.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class QuickPicksFallbackPolicyTest {

    @Test
    fun `home success keeps an empty Explore response as a valid empty result`() {
        val exploreFailure = IllegalStateException("new releases unavailable")

        assertNull(
            YtMusicRepository.unresolvedQuickPicksFailure(
                homeFailure = null,
                exploreFailure = exploreFailure,
                exploreSucceeded = false,
            ),
        )
    }

    @Test
    fun `empty successful Explore fallback recovers a failed Home request`() {
        val homeFailure = IllegalStateException("home unavailable")

        assertNull(
            YtMusicRepository.unresolvedQuickPicksFailure(
                homeFailure = homeFailure,
                exploreFailure = null,
                exploreSucceeded = true,
            ),
        )
    }

    @Test
    fun `a failed Home request without a successful Explore fallback remains a failure`() {
        val homeFailure = IllegalStateException("home unavailable")

        val actual = YtMusicRepository.unresolvedQuickPicksFailure(
            homeFailure = homeFailure,
            exploreFailure = null,
            exploreSucceeded = false,
        )

        assertSame(homeFailure, actual)
    }

    @Test
    fun `both endpoint failures preserve the primary error and suppress the fallback error`() {
        val homeFailure = IllegalStateException("home unavailable")
        val exploreFailure = IllegalStateException("new releases unavailable")

        val actual = YtMusicRepository.unresolvedQuickPicksFailure(
            homeFailure = homeFailure,
            exploreFailure = exploreFailure,
            exploreSucceeded = false,
        )

        assertSame(homeFailure, actual)
        assertEquals(listOf(exploreFailure), actual?.suppressedExceptions?.toList())
    }
}
