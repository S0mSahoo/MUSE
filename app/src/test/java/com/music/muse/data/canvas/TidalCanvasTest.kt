package com.music.muse.data.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TidalCanvasTest {
    @Test
    fun tidalArtworkCarriesDistinctTidalSource() {
        val artwork = TidalCanvas.createArtwork(
            url = "https://example.invalid/tidal.mp4",
            title = "Song",
            artist = "Artist",
            album = "Album",
        )
        assertEquals(CanvasSource.TIDAL, artwork.source)
        assertFalse(artwork.source == CanvasSource.COMMUNITY)
    }


    @Test
    fun formatsCanonicalVideoCoverUuidAsCdnPath() {
        assertEquals(
            "https://resources.tidal.com/videos/a1b2c3d4/e5f6/7890/abcd/ef1234567890/1280x1280.mp4",
            TidalCanvas.coverUrl("a1b2c3d4-e5f6-7890-abcd-ef1234567890"),
        )
    }

    @Test
    fun normalizesUppercaseUuidBeforeBuildingCdnPath() {
        assertEquals(
            "https://resources.tidal.com/videos/a1b2c3d4/e5f6/7890/abcd/ef1234567890/1280x1280.mp4",
            TidalCanvas.coverUrl("A1B2C3D4-E5F6-7890-ABCD-EF1234567890"),
        )
    }

    @Test
    fun rejectsMalformedVideoCoverIdentifiers() {
        assertNull(TidalCanvas.coverUrl("invalid-uuid"))
        assertNull(TidalCanvas.coverUrl("a1b2c3d4-e5f6-7890-abcd-ef1234567890-extra"))
        assertNull(TidalCanvas.coverUrl("zzzzzzzz-e5f6-7890-abcd-ef1234567890"))
    }

    @Test
    fun matchesExactTrackAndAllRequestedArtists() {
        assertTrue(
            TidalCanvas.isMatch(
                "Crazy in Love",
                listOf("Beyoncé", "Jay-Z"),
                "CRAZY IN LOVE",
                "Beyonce feat. Jay-Z",
            ),
        )
    }

    @Test
    fun rejectsWrongTrackAndMissingCollaborator() {
        assertFalse(
            TidalCanvas.isMatch(
                "Halo",
                listOf("Beyoncé"),
                "Crazy in Love",
                "Beyoncé",
            ),
        )
        assertFalse(
            TidalCanvas.isMatch(
                "Crazy in Love",
                listOf("Beyoncé"),
                "Crazy in Love",
                "Beyoncé feat. Jay-Z",
            ),
        )
    }

    @Test
    fun rejectsWrongArtistAndEmptyCredits() {
        assertFalse(TidalCanvas.isMatch("Crazy in Love", listOf("Adele"), "Crazy in Love", "Beyoncé"))
        assertFalse(TidalCanvas.isMatch("Crazy in Love", emptyList(), "Crazy in Love", "Beyoncé"))
    }
}
