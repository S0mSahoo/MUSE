package com.music.muse.data

import com.music.muse.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class QuickPicksFallbackPolicyTest {

    private fun song(id: String) = Song(
        videoId = id,
        title = "Title $id",
        artist = "Artist",
        thumbnailUrl = null,
    )

    @Test
    fun `home success keeps an empty fallback as a valid empty result`() {
        val exploreFailure = IllegalStateException("new releases unavailable")

        assertNull(
            YtMusicRepository.unresolvedQuickPicksFailure(
                homeFailure = null,
                exploreFailure = exploreFailure,
                exploreSongs = emptyList(),
            ),
        )
    }

    @Test
    fun `successful Explore results recover a failed Home request`() {
        val homeFailure = IllegalStateException("home unavailable")

        assertNull(
            YtMusicRepository.unresolvedQuickPicksFailure(
                homeFailure = homeFailure,
                exploreFailure = null,
                exploreSongs = listOf(song("fallback")),
            ),
        )
    }

    @Test
    fun `a failed Home request with no Explore tracks remains a failure`() {
        val homeFailure = IllegalStateException("home unavailable")

        val actual = YtMusicRepository.unresolvedQuickPicksFailure(
            homeFailure = homeFailure,
            exploreFailure = null,
            exploreSongs = emptyList(),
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
            exploreSongs = emptyList(),
        )

        assertSame(homeFailure, actual)
        assertEquals(listOf(exploreFailure), actual?.suppressedExceptions?.toList())
    }

    @Test
    fun `successful fallback tracks take precedence over a fallback endpoint error`() {
        val homeFailure = IllegalStateException("home unavailable")
        val exploreFailure = IllegalStateException("partial fallback warning")

        assertNull(
            YtMusicRepository.unresolvedQuickPicksFailure(
                homeFailure = homeFailure,
                exploreFailure = exploreFailure,
                exploreSongs = listOf(song("fallback")),
            ),
        )
    }
}
