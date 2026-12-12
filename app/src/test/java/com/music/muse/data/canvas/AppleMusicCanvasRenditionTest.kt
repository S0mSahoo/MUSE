package com.music.muse.data.canvas

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleMusicCanvasRenditionTest {
    private fun video(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test
    fun squareIsPreferredAndOtherRenditionsAreRetainedAsFallbacks() {
        val node = video(
            """
            {
              "motionDetailSquare": {"video": "https://cdn.test/square.m3u8"},
              "motionDetailRaw": {"video": "https://cdn.test/raw.m3u8"},
              "motionDetailTall": {"video": "https://cdn.test/tall.m3u8"},
              "motionWideVideo": {"video": "https://cdn.test/wide.m3u8"}
            }
            """.trimIndent(),
        )

        assertEquals(
            "https://cdn.test/square.m3u8" to "https://cdn.test/raw.m3u8",
            AppleMusicCanvas.motionUrls(node),
        )
        assertEquals("https://cdn.test/tall.m3u8", AppleMusicCanvas.tallUrl(node))
        assertEquals("https://cdn.test/wide.m3u8", AppleMusicCanvas.wideUrl(node))
    }

    @Test
    fun rawThenTallThenWideAreUsedWhenSquareIsAbsent() {
        val raw = video(
            """
            {
              "motionDetailRaw": {"hlsUrl": "https://cdn.test/raw.m3u8"},
              "motionDetailTall": {"videoUrl": "https://cdn.test/tall.m3u8"},
              "motionDetailWide": {"url": "https://cdn.test/wide.m3u8"}
            }
            """.trimIndent(),
        )
        assertEquals(
            "https://cdn.test/raw.m3u8" to "https://cdn.test/tall.m3u8",
            AppleMusicCanvas.motionUrls(raw),
        )
    }

    @Test
    fun artistRenditionAliasesAreRecognized() {
        val node = video(
            """
            {
              "motionArtistSquare1x1": {"video": "https://cdn.test/artist-square.m3u8"},
              "motionArtistFullscreen16x9": {"video": "https://cdn.test/artist-tall.m3u8"},
              "motionArtistWide16x9": {"video": "https://cdn.test/artist-wide.m3u8"}
            }
            """.trimIndent(),
        )
        assertEquals(
            "https://cdn.test/artist-square.m3u8" to "https://cdn.test/artist-tall.m3u8",
            AppleMusicCanvas.motionUrls(node),
        )
        assertEquals("https://cdn.test/artist-tall.m3u8", AppleMusicCanvas.tallUrl(node))
        assertEquals("https://cdn.test/artist-wide.m3u8", AppleMusicCanvas.wideUrl(node))
    }

    @Test
    fun emptyOrMissingRenditionsAreNotInvented() {
        assertNull(AppleMusicCanvas.motionUrls(video("""{"motionDetailSquare": {}}""")))
        assertTrue(AppleMusicCanvas.motionUrls(video("""{}""")) == null)
    }
}
