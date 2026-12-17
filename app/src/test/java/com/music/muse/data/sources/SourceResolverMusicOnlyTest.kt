package com.music.muse.data.sources

import com.music.muse.data.model.Song
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceResolverMusicOnlyTest {

    private val videoTarget = TrackMatcher.Target(
        title = "Song (Official Video)",
        artist = "Artist",
        durationSec = 540,
        isVideo = true,
    )

    private val audio = Song(
        videoId = "addon-audio",
        title = "Song",
        artist = "Artist",
        thumbnailUrl = null,
        durationText = "3:40",
    )

    private fun source(
        id: String,
        search: suspend (String) -> List<Song>,
    ): MusicSource = object : MusicSource {
        override val configId: String = id
        override val kind: SourceKind = SourceKind.ADDON
        override val displayName: String = id

        override suspend fun health(): SourceHealth = SourceHealth.Ok()

        override suspend fun search(
            query: String,
            limit: Int,
            waitForAll: Boolean,
            request: StreamRequest?,
            target: TrackMatcher.Target?,
        ): List<Song> = search(query)

        override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? = null
    }

    @Test
    fun `video row is rejected and official audio is accepted despite visual runtime drift`() = runBlocking {
        val result = SourceResolver.audioTrackAcross(
            sources = listOf(source("addon-a") { listOf(audio) }),
            target = videoTarget,
            request = StreamRequest.Best,
        )

        assertEquals("addon-a", result?.sourceConfigId)
        assertEquals(audio, result?.song)
    }

    @Test
    fun `video candidates are never returned as the audio substitute`() = runBlocking {
        val videoCandidate = audio.copy(videoId = "another-video", isVideo = true)

        val result = SourceResolver.audioTrackAcross(
            sources = listOf(source("addon-a") { listOf(videoCandidate) }),
            target = videoTarget,
            request = StreamRequest.Best,
        )

        assertNull(result)
    }

    @Test
    fun `empty first query is followed by the alternate TrackMatcher query`() = runBlocking {
        val queries = TrackMatcher.queries(videoTarget)
        val seen = mutableListOf<String>()
        val result = SourceResolver.audioTrackAcross(
            sources = listOf(source("addon-a") { query ->
                seen += query
                if (query == queries.last()) listOf(audio) else emptyList()
            }),
            target = videoTarget,
            request = StreamRequest.Best,
        )

        assertEquals(queries, seen)
        assertEquals(audio, result?.song)
    }

    @Test
    fun `first valid addon wins and cancels slower addon searches`() = runBlocking {
        var slowCancelled = false
        val slow = source("slow-addon") {
            try {
                awaitCancellation()
            } finally {
                slowCancelled = true
            }
        }
        val fast = source("fast-addon") { listOf(audio) }

        val result = SourceResolver.audioTrackAcross(
            sources = listOf(slow, fast),
            target = videoTarget,
            request = StreamRequest.Best,
        )

        assertEquals("fast-addon", result?.sourceConfigId)
        assertEquals(audio, result?.song)
        assertTrue(slowCancelled)
    }

    @Test
    fun `cancelling the music-only lookup cancels outstanding addon searches`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        var cancelled = false
        val waiting = source("waiting-addon") {
            try {
                started.complete(Unit)
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        val job = launch {
            SourceResolver.audioTrackAcross(
                sources = listOf(waiting),
                target = videoTarget,
                request = StreamRequest.Best,
            )
        }

        started.await()
        job.cancelAndJoin()

        assertTrue(cancelled)
    }

    @Test
    fun `one addon failure does not prevent another addon from matching`() = runBlocking {
        val broken = source("broken-addon") { error("catalogue unavailable") }
        val healthy = source("healthy-addon") { listOf(audio) }

        val result = SourceResolver.audioTrackAcross(
            sources = listOf(broken, healthy),
            target = videoTarget,
            request = StreamRequest.Best,
        )

        assertEquals("healthy-addon", result?.sourceConfigId)
        assertEquals(audio, result?.song)
    }
}
