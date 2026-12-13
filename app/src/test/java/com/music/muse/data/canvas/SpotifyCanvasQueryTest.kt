package com.music.muse.data.canvas

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyCanvasQueryTest {
    private val hash = "a".repeat(64)

    @Test
    fun requestBodyCarriesTrackUriAndPersistedQueryHash() {
        val body = SpotifyCanvasQuery.requestBody("spotify:track:abc123", hash)
        assertTrue(body.contains("\"operationName\":\"canvas\""))
        assertTrue(body.contains("\"trackUri\":\"spotify:track:abc123\""))
        assertTrue(body.contains(hash))
    }

    @Test
    fun parsesPlayableHttpsMp4Canvas() {
        val answer = SpotifyCanvasQuery.parse(
            """
            {"data":{"trackUnion":{"canvas":{
              "type":"VIDEO","url":"https://canvaz.scdn.co/video/loop.cnvs.mp4"
            }}}}
            """.trimIndent(),
        )
        assertTrue(answer is SpotifyCanvasQuery.Answer.Found)
        answer as SpotifyCanvasQuery.Answer.Found
        assertEquals("https://canvaz.scdn.co/video/loop.cnvs.mp4", answer.url)
        assertEquals("VIDEO", answer.type)
        assertFalse(SpotifyCanvasQuery.shouldTryLegacyFallback(answer))
    }

    @Test
    fun noCanvasOrUnplayableCanvasUsesLegacyFallback() {
        val noCanvas = SpotifyCanvasQuery.parse(
            """{"data":{"trackUnion":{"canvas":null}}}""",
        )
        assertTrue(noCanvas is SpotifyCanvasQuery.Answer.NoCanvas)
        assertTrue(SpotifyCanvasQuery.shouldTryLegacyFallback(noCanvas))

        val image = SpotifyCanvasQuery.parse(
            """{"data":{"trackUnion":{"canvas":{"type":"IMAGE","url":"https://i.scdn.co/image/cover.gif"}}}}""",
        )
        assertTrue(image is SpotifyCanvasQuery.Answer.NoCanvas)
        assertTrue(SpotifyCanvasQuery.shouldTryLegacyFallback(image))

        val insecure = SpotifyCanvasQuery.parse(
            """{"data":{"trackUnion":{"canvas":{"type":"VIDEO","url":"http://cdn.test/clip.mp4"}}}}""",
        )
        assertTrue(insecure is SpotifyCanvasQuery.Answer.NoCanvas)
        assertTrue(SpotifyCanvasQuery.shouldTryLegacyFallback(insecure))
    }

    @Test
    fun malformedBodyAndGraphQlErrorsAreFailuresThatUseLegacyFallback() {
        val malformed = SpotifyCanvasQuery.parse("not JSON")
        assertTrue(malformed is SpotifyCanvasQuery.Answer.Failed)
        assertTrue(SpotifyCanvasQuery.shouldTryLegacyFallback(malformed))

        val stale = SpotifyCanvasQuery.parse(
            """{"errors":[{"message":"PersistedQueryNotFound"}],"data":null}""",
        )
        assertTrue(stale is SpotifyCanvasQuery.Answer.Failed)
        assertTrue((stale as SpotifyCanvasQuery.Answer.Failed).staleHash)
        assertTrue(SpotifyCanvasQuery.shouldTryLegacyFallback(stale))
    }

    @Test
    fun findsCanvasOperationHashWithoutMatchingOtherOperations() {
        val script = """
            ["searchTracks","query","${"b".repeat(64)}"];
            ["canvas","query","$hash"];
            ["canvas","mutation","${"c".repeat(64)}"];
        """.trimIndent()
        assertEquals(hash, SpotifyCanvasQuery.findQueryHash(script))
    }

    @Test
    fun extractsDistinctWebPlayerBundles() {
        val html = """
            <script src="https://open.spotifycdn.com/cdn/build/web-player/abc.js"></script>
            <script src="https://open.spotifycdn.com/cdn/build/web-player/abc.js"></script>
            <script src="https://open.spotifycdn.com/cdn/build/web-player/def-1.js"></script>
        """.trimIndent()
        assertEquals(
            listOf(
                "https://open.spotifycdn.com/cdn/build/web-player/abc.js",
                "https://open.spotifycdn.com/cdn/build/web-player/def-1.js",
            ),
            SpotifyCanvasQuery.webPlayerScripts(html),
        )
    }

    @Test
    fun queryHashLookupCachesSuccessfulResultAndRefreshesOnDemand() = runBlocking {
        var now = 1_000L
        var fetches = 0
        val html = """<script src="https://open.spotifycdn.com/cdn/build/web-player/app.js"></script>"""
        val script = """["canvas","query","$hash"]"""
        val hashes = SpotifyCanvasQuery.QueryHashes(
            fetch = {
                fetches++
                when (it) {
                    "https://open.spotify.com/" -> html
                    "https://open.spotifycdn.com/cdn/build/web-player/app.js" -> script
                    else -> null
                }
            },
            now = { now },
        )

        assertEquals(hash, hashes.canvasHash())
        assertEquals(2, fetches)
        now += 60_000L
        assertEquals(hash, hashes.canvasHash())
        assertEquals(2, fetches)
        assertEquals(hash, hashes.canvasHash(forceRefresh = true))
        assertEquals(4, fetches)
    }

    @Test
    fun cancelledQueryHashLookupDoesNotCacheANegativeResult() = runBlocking {
        var cancelledOnce = false
        val html = """<script src="https://open.spotifycdn.com/cdn/build/web-player/app.js"></script>"""
        val script = """["canvas","query","$hash"]"""
        val hashes = SpotifyCanvasQuery.QueryHashes(
            fetch = { url ->
                if (!cancelledOnce) {
                    cancelledOnce = true
                    throw CancellationException("test cancellation")
                }
                when (url) {
                    "https://open.spotify.com/" -> html
                    "https://open.spotifycdn.com/cdn/build/web-player/app.js" -> script
                    else -> null
                }
            },
        )

        try {
            hashes.canvasHash()
            throw AssertionError("the first lookup should be cancelled")
        } catch (_: CancellationException) {
            // Expected: a cancelled lookup must not start the negative-cache TTL.
        }
        assertEquals(hash, hashes.canvasHash())
    }

    @Test
    fun pathfinderSearchSkipsWrongRankedHitAndSelectsExactTrackAndCredits() {
        val body = """
            {
              "data": {
                "searchV2": {
                  "tracksV2": {
                    "items": [
                      {"item":{"data":{
                        "uri":"spotify:track:wrong",
                        "name":"Halo",
                        "artists":{"items":[{"profile":{"name":"Beyoncé"}}]}
                      }}},
                      {"item":{"data":{
                        "uri":"spotify:track:correct",
                        "name":"Crazy in Love",
                        "artists":{"items":[
                          {"profile":{"name":"Beyoncé"}},
                          {"profile":{"name":"Jay-Z"}}
                        ]},
                        "albumOfTrack":{"name":"Dangerously in Love"}
                      }}}
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val hit = SpotifyCanvas.parsePathfinderSearch(
            body,
            wantedTitle = "Crazy In Love",
            wantedArtist = "Beyonce feat. Jay-Z",
        )

        assertEquals("spotify:track:correct", hit?.uri)
        assertEquals("Crazy in Love", hit?.title)
        assertEquals("Beyoncé, Jay-Z", hit?.artist)
        assertEquals("Dangerously in Love", hit?.album)
    }

    @Test
    fun pathfinderSearchRejectsNonTrackUris() {
        val body = """
            {"data":{"searchV2":{"tracksV2":{"items":[
              {"item":{"data":{
                "uri":"spotify:album:not-a-track",
                "name":"Song",
                "artists":{"items":[{"profile":{"name":"Artist"}}]}
              }}}
            ]}}}}
        """.trimIndent()
        assertEquals(
            null,
            SpotifyCanvas.parsePathfinderSearch(body, "Song", "Artist"),
        )
    }

    @Test
    fun pathfinderSearchFailsClosedWhenProviderOmitsTrackCredits() {
        val body = """
            {"data":{"searchV2":{"tracksV2":{"items":[
              {"item":{"data":{"uri":"spotify:track:unknown"}}}
            ]}}}}
        """.trimIndent()
        assertEquals(
            null,
            SpotifyCanvas.parsePathfinderSearch(
                body,
                wantedTitle = "Song",
                wantedArtist = "Artist",
            ),
        )
    }

    @Test
    fun protobufFallbackSelectsTheExactRequestedTrackFromMultipleResults() {
        val selected = SpotifyCanvas.selectCanvazUrl(
            hits = listOf(
                SpotifyCanvas.CanvasHit("wrong", "https://cdn.test/wrong.cnvs.mp4", "spotify:track:wrong"),
                SpotifyCanvas.CanvasHit("right", "https://cdn.test/right.cnvs.mp4", "spotify:track:right"),
            ),
            trackUri = "spotify:track:right",
            fallbackUrls = listOf("https://cdn.test/wrong.cnvs.mp4", "https://cdn.test/right.cnvs.mp4"),
        )
        assertEquals("https://cdn.test/right.cnvs.mp4", selected)
    }

    @Test
    fun protobufFallbackAcceptsSingleUnattributedResultButRejectsWrongOrAmbiguousResults() {
        assertEquals(
            "https://cdn.test/single.cnvs.mp4",
            SpotifyCanvas.selectCanvazUrl(
                listOf(SpotifyCanvas.CanvasHit(null, "https://cdn.test/single.cnvs.mp4", null)),
                "spotify:track:requested",
                emptyList(),
            ),
        )
        assertEquals(
            null,
            SpotifyCanvas.selectCanvazUrl(
                listOf(SpotifyCanvas.CanvasHit(null, "https://cdn.test/wrong.cnvs.mp4", "spotify:track:other")),
                "spotify:track:requested",
                listOf("https://cdn.test/wrong.cnvs.mp4"),
            ),
        )
        assertEquals(
            null,
            SpotifyCanvas.selectCanvazUrl(
                listOf(
                    SpotifyCanvas.CanvasHit(null, "https://cdn.test/one.cnvs.mp4", null),
                    SpotifyCanvas.CanvasHit(null, "https://cdn.test/two.cnvs.mp4", null),
                ),
                "spotify:track:requested",
                emptyList(),
            ),
        )
    }

    @Test
    fun rawProtobufUrlFallbackRequiresOneDistinctUrl() {
        assertEquals(
            "https://cdn.test/only.cnvs.mp4",
            SpotifyCanvas.selectCanvazUrl(
                emptyList(),
                "spotify:track:requested",
                listOf("https://cdn.test/only.cnvs.mp4", "https://cdn.test/only.cnvs.mp4"),
            ),
        )
        assertEquals(
            null,
            SpotifyCanvas.selectCanvazUrl(
                emptyList(),
                "spotify:track:requested",
                listOf("https://cdn.test/one.cnvs.mp4", "https://cdn.test/two.cnvs.mp4"),
            ),
        )
    }

    @Test
    fun spotifyTrackMatcherRejectsWrongTrackAndIncompleteArtistCredit() {
        assertTrue(
            SpotifyCanvas.isMatch(
                "Crazy in Love",
                listOf("Beyoncé", "Jay-Z"),
                "CRAZY IN LOVE",
                "Beyonce feat. Jay-Z",
            ),
        )
        assertFalse(SpotifyCanvas.isMatch("Halo", listOf("Beyoncé"), "Crazy in Love", "Beyoncé"))
        assertFalse(
            SpotifyCanvas.isMatch(
                "Crazy in Love",
                listOf("Beyoncé"),
                "Crazy in Love",
                "Beyoncé feat. Jay-Z",
            ),
        )
    }
}
