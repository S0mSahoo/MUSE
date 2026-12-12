package com.music.muse.data.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityCanvasTest {
    @Test
    fun communityArtworkCarriesDistinctCommunitySource() {
        val artwork = CommunityCanvas.createArtwork(
            url = "https://example.invalid/community.mp4",
            title = "Song",
            artist = "Artist",
            album = "Album",
        )
        assertEquals(CanvasSource.COMMUNITY, artwork.source)
        assertFalse(artwork.source == CanvasSource.TIDAL)
    }


    @Test
    fun stripsOnlyEditorialVideoLabelsBeforeExactTrackMatching() {
        assertTrue(
            CommunityCanvas.matchesTrack(
                listedSong = "Song (Official Video)",
                listedArtist = "Artist",
                listedAlbum = "Album",
                wantedTitle = "Song",
                wantedArtist = "Artist",
                wantedAlbum = "Album",
            ),
        )
        assertTrue(
            CommunityCanvas.matchesTrack(
                listedSong = "Song - Lyrical Video",
                listedArtist = "Artist",
                listedAlbum = "Album",
                wantedTitle = "Song",
                wantedArtist = "Artist",
                wantedAlbum = null,
            ),
        )
    }

    @Test
    fun rejectsPartialSongAndArtistSubstrings() {
        assertFalse(
            CommunityCanvas.matchesTrack(
                "Love",
                "Artist",
                "Album",
                "Love Story",
                "Artist",
                null,
            ),
        )
        assertFalse(
            CommunityCanvas.matchesTrack(
                "Song",
                "Artist One",
                "Album",
                "Song",
                "Artist",
                null,
            ),
        )
    }

    @Test
    fun knownAlbumMustMatchTheCommunityEntry() {
        assertFalse(
            CommunityCanvas.matchesTrack(
                "Song",
                "Artist",
                "Different Album",
                "Song",
                "Artist",
                "Wanted Album",
            ),
        )
    }

    @Test
    fun albumLookupRequiresExactReleaseAndArtistCredits() {
        assertTrue(CommunityCanvas.matchesAlbum("Album (Deluxe Edition)", "Artist", "Album", "Artist"))
        assertFalse(CommunityCanvas.matchesAlbum("Album", "Other Artist", "Album", "Artist"))
        assertFalse(CommunityCanvas.matchesAlbum("Album One", "Artist", "Album", "Artist"))
    }
}
