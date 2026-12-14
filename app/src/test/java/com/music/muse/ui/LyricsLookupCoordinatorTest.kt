package com.music.muse.ui

import com.music.muse.data.lyrics.LyricLine
import com.music.muse.data.lyrics.LyricsRepository
import com.music.muse.data.lyrics.LyricsSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsLookupCoordinatorTest {

    private fun preferences(
        sources: Set<LyricsSource> = setOf(LyricsSource.LRCLIB, LyricsSource.GENIUS),
        order: List<LyricsSource> = listOf(LyricsSource.LRCLIB, LyricsSource.GENIUS),
        prioritizeSyllableSync: Boolean = false,
    ) = FakePreferencesProvider(LyricsLookupPreferences(sources, order, prioritizeSyllableSync))

    @Test
    fun `a streamed track without duration does not claim the lookup`() = runTest {
        val source = FakeLyricsLookupDataSource()
        val coordinator = LyricsLookupCoordinator(backgroundScope, preferences(), source)

        coordinator.loadLyrics("track", "Title", "Artist", durationMs = 0L)
        runCurrent()

        assertFalse(coordinator.lyricsChecked.value)
        assertEquals(0, source.lookupCount)

        coordinator.loadLyrics("track", "Title", "Artist", durationMs = 180_000L)
        runCurrent()

        assertTrue(coordinator.lyricsChecked.value)
        assertEquals(1, source.lookupCount)
    }

    @Test
    fun `disabled lyrics finish without contacting a provider`() = runTest {
        val source = FakeLyricsLookupDataSource()
        val coordinator = LyricsLookupCoordinator(
            backgroundScope,
            preferences(sources = emptySet(), order = emptyList()),
            source,
        )

        coordinator.loadLyrics("track", "Title", "Artist", durationMs = 180_000L)
        runCurrent()

        assertTrue(coordinator.lyricsChecked.value)
        assertNull(coordinator.lyrics.value)
        assertEquals(0, source.lookupCount)
    }

    @Test
    fun `plain embedded lyrics remain the fallback when providers only return plain text`() = runTest {
        val source = FakeLyricsLookupDataSource().apply {
            embedded = listOf(LyricLine(0L, "words stored in the file"))
            lookupBlock = { _, prefs, started, result, _ ->
                val provider = prefs.order.first()
                started(provider)
                val plain = LyricsRepository.Result(provider, listOf(LyricLine(0L, "plain provider copy")))
                result(provider, plain)
                plain
            }
        }
        val coordinator = LyricsLookupCoordinator(backgroundScope, preferences(), source)

        coordinator.loadLyrics(
            "track", "Title", "Artist",
            durationMs = 180_000L,
            localUri = "file:///downloaded-track",
        )
        runCurrent()

        assertEquals(listOf(LyricLine(0L, "words stored in the file")), coordinator.lyrics.value)
        assertNull(coordinator.lyricsSource.value)
        assertTrue(coordinator.lyricsChecked.value)
    }

    @Test
    fun `a selected provider hit is applied from the current track cache`() = runTest {
        val source = FakeLyricsLookupDataSource().apply {
            lookupBlock = { _, prefs, started, result, _ ->
                started(prefs.order.first())
                val selected = LyricsRepository.Result(
                    LyricsSource.GENIUS,
                    listOf(LyricLine(1_000L, "chosen provider result")),
                )
                result(LyricsSource.GENIUS, selected)
                null
            }
        }
        val coordinator = LyricsLookupCoordinator(backgroundScope, preferences(), source)

        coordinator.loadLyrics("track", "Title", "Artist", durationMs = 180_000L)
        runCurrent()

        assertEquals(LyricsProviderState.FOUND, coordinator.lyricsProviderStates.value[LyricsSource.GENIUS])
        assertNull(coordinator.lyrics.value)

        coordinator.selectLyricsProvider(LyricsSource.GENIUS)

        assertEquals("chosen provider result", coordinator.lyrics.value?.single()?.text)
        assertEquals(LyricsSource.GENIUS, coordinator.lyricsSource.value)
        assertTrue(coordinator.lyricsChecked.value)
    }

    @Test
    fun `a provider selected while fetching is applied when its result arrives`() = runTest {
        val pending = CompletableDeferred<LyricsRepository.Result?>()
        val source = FakeLyricsLookupDataSource().apply {
            lookupBlock = { _, prefs, started, result, _ ->
                val provider = prefs.order.first()
                started(provider)
                val found = pending.await()
                result(provider, found)
                found
            }
        }
        val coordinator = LyricsLookupCoordinator(backgroundScope, preferences(), source)

        coordinator.loadLyrics("track", "Title", "Artist", durationMs = 180_000L)
        runCurrent()
        assertEquals(LyricsProviderState.FETCHING, coordinator.lyricsProviderStates.value[LyricsSource.LRCLIB])

        coordinator.selectLyricsProvider(LyricsSource.LRCLIB)
        pending.complete(
            LyricsRepository.Result(
                LyricsSource.LRCLIB,
                listOf(LyricLine(2_000L, "picked while fetching")),
            ),
        )
        runCurrent()

        assertEquals("picked while fetching", coordinator.lyrics.value?.single()?.text)
        assertEquals(LyricsSource.LRCLIB, coordinator.lyricsSource.value)
    }

    @Test
    fun `callbacks from an older track generation cannot replace current lyrics`() = runTest {
        var staleResult: ((LyricsSource, LyricsRepository.Result?) -> Unit)? = null
        val source = FakeLyricsLookupDataSource().apply {
            lookupBlock = { request, prefs, started, result, cancelled ->
                val provider = prefs.order.first()
                started(provider)
                if (request.videoId == "old-track") {
                    staleResult = result
                    try {
                        awaitCancellation()
                    } catch (cancelledException: kotlinx.coroutines.CancellationException) {
                        cancelled(provider)
                        throw cancelledException
                    }
                } else {
                    val current = LyricsRepository.Result(
                        provider,
                        listOf(LyricLine(3_000L, "current track lyrics")),
                    )
                    result(provider, current)
                    current
                }
            }
        }
        val coordinator = LyricsLookupCoordinator(backgroundScope, preferences(), source)

        coordinator.loadLyrics("old-track", "Old", "Artist", durationMs = 180_000L)
        runCurrent()
        assertEquals(LyricsProviderState.FETCHING, coordinator.lyricsProviderStates.value[LyricsSource.LRCLIB])

        coordinator.loadLyrics("new-track", "New", "Artist", durationMs = 180_000L)
        runCurrent()
        assertEquals("current track lyrics", coordinator.lyrics.value?.single()?.text)

        staleResult?.invoke(
            LyricsSource.LRCLIB,
            LyricsRepository.Result(LyricsSource.LRCLIB, listOf(LyricLine(4_000L, "stale lyrics"))),
        )

        assertEquals("current track lyrics", coordinator.lyrics.value?.single()?.text)
        assertEquals(LyricsSource.LRCLIB, coordinator.lyricsSource.value)
    }

    @Test
    fun `synced embedded lyrics finish without a provider request`() = runTest {
        val embedded = listOf(LyricLine(1_000L, "timed words in the file"))
        val source = FakeLyricsLookupDataSource().apply { this.embedded = embedded }
        val coordinator = LyricsLookupCoordinator(backgroundScope, preferences(), source)

        coordinator.loadLyrics(
            "track", "Title", "Artist",
            durationMs = 180_000L,
            localUri = "file:///downloaded-track",
        )
        runCurrent()

        assertEquals(embedded, coordinator.lyrics.value)
        assertNull(coordinator.lyricsSource.value)
        assertTrue(coordinator.lyricsChecked.value)
        assertEquals(0, source.lookupCount)
    }

    @Test
    fun `timed provider lyrics replace plain embedded fallback text`() = runTest {
        val source = FakeLyricsLookupDataSource().apply {
            embedded = listOf(LyricLine(0L, "untimed words from the file"))
            lookupBlock = { _, prefs, started, result, _ ->
                val provider = prefs.order.first()
                started(provider)
                val timed = LyricsRepository.Result(
                    provider,
                    listOf(LyricLine(1_000L, "timed provider words")),
                )
                result(provider, timed)
                timed
            }
        }
        val coordinator = LyricsLookupCoordinator(backgroundScope, preferences(), source)

        coordinator.loadLyrics(
            "track", "Title", "Artist",
            durationMs = 180_000L,
            localUri = "file:///downloaded-track",
        )
        runCurrent()

        assertEquals("timed provider words", coordinator.lyrics.value?.single()?.text)
        assertEquals(LyricsSource.LRCLIB, coordinator.lyricsSource.value)
        assertTrue(coordinator.lyricsChecked.value)
    }

    @Test
    fun `a selected provider cancelled by the priority race is requested directly`() = runTest {
        lateinit var coordinator: LyricsLookupCoordinator
        var requests = 0
        val source = FakeLyricsLookupDataSource().apply {
            lookupBlock = { _, prefs, started, result, cancelled ->
                requests++
                val provider = prefs.order.first()
                started(provider)
                if (requests == 1) {
                    coordinator.selectLyricsProvider(provider)
                    cancelled(provider)
                    null
                } else {
                    val retry = LyricsRepository.Result(
                        provider,
                        listOf(LyricLine(1_500L, "manually retried provider")),
                    )
                    result(provider, retry)
                    retry
                }
            }
        }
        coordinator = LyricsLookupCoordinator(backgroundScope, preferences(), source)

        coordinator.loadLyrics("track", "Title", "Artist", durationMs = 180_000L)
        runCurrent()

        assertEquals(2, requests)
        assertEquals("manually retried provider", coordinator.lyrics.value?.single()?.text)
        assertEquals(LyricsSource.LRCLIB, coordinator.lyricsSource.value)
        assertEquals(LyricsProviderState.FOUND, coordinator.lyricsProviderStates.value[LyricsSource.LRCLIB])
    }

}

private class FakePreferencesProvider(
    private val value: LyricsLookupPreferences,
) : LyricsLookupPreferencesProvider {
    override fun current(): LyricsLookupPreferences = value
}

private class FakeLyricsLookupDataSource : LyricsLookupDataSource {
    var embedded: List<LyricLine>? = null
    var lookupCount = 0

    var lookupBlock: suspend (
        LyricsLookupRequest,
        LyricsLookupPreferences,
        (LyricsSource) -> Unit,
        (LyricsSource, LyricsRepository.Result?) -> Unit,
        (LyricsSource) -> Unit,
    ) -> LyricsRepository.Result? = { _, prefs, started, result, _ ->
        val provider = prefs.order.firstOrNull() ?: LyricsSource.LRCLIB
        started(provider)
        result(provider, null)
        null
    }

    override suspend fun embeddedLyrics(localUri: String): List<LyricLine>? = embedded

    override fun embeddedLyricsAreSynced(lines: List<LyricLine>): Boolean =
        lines.any { it.timeMs > 0L }

    override suspend fun lookup(
        request: LyricsLookupRequest,
        preferences: LyricsLookupPreferences,
        onSourceStarted: (LyricsSource) -> Unit,
        onSourceResult: (LyricsSource, LyricsRepository.Result?) -> Unit,
        onSourceCancelled: (LyricsSource) -> Unit,
    ): LyricsRepository.Result? {
        lookupCount++
        return lookupBlock(request, preferences, onSourceStarted, onSourceResult, onSourceCancelled)
    }
}
