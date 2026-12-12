package com.music.muse.data.canvas

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasArtworkMatchingTest {
    @Test
    fun exactTrackAndAlbumStillMatch() {
        val artwork = CanvasArtwork(
            url = "https://example.invalid/canvas.m3u8",
            title = "Crazy in Love",
            artist = "Beyoncé feat. Jay-Z",
            album = "Dangerously in Love",
        )
        assertTrue(artwork.matches("Crazy in Love", "Beyonce & Jay Z", "Dangerously in Love"))
    }

    @Test
    fun packagingEditionSuffixesDoNotBreakTheSameReleaseMatch() {
        val artwork = CanvasArtwork(
            url = "https://example.invalid/canvas.m3u8",
            title = "The Less I Know the Better (Remastered 2020)",
            artist = "Tame Impala",
            album = "Currents (Deluxe Edition)",
        )
        assertTrue(artwork.matches("The Less I Know the Better", "Tame Impala", "Currents"))
        assertTrue(artwork.matches("The Less I Know the Better (Remastered 2020)", "Tame Impala", "Currents (Deluxe Edition)"))
    }

    @Test
    fun remixAndLiveVersionsRemainDistinctRecordings() {
        val remix = CanvasArtwork(
            url = "https://example.invalid/canvas.m3u8",
            title = "Song (Remix)",
            artist = "Artist",
            album = "Album",
        )
        assertFalse(remix.matches("Song", "Artist", "Album"))
        assertFalse(remix.copy(title = "Song (Live)").matches("Song", "Artist", "Album"))
    }

    @Test
    fun anotherTrackByTheSameArtistIsRejected() {
        val artwork = CanvasArtwork(
            url = "https://example.invalid/canvas.m3u8",
            title = "Bad Guy",
            artist = "Billie Eilish",
            album = "When We All Fall Asleep, Where Do We Go?",
        )
        assertFalse(artwork.matches("Everything I Wanted", "Billie Eilish", null))
    }

    @Test
    fun artistMismatchIsStillRejected() {
        val artwork = CanvasArtwork(
            url = "https://example.invalid/canvas.m3u8",
            title = "Song",
            artist = "Artist One",
        )
        assertFalse(artwork.matches("Song", "Artist Two", null))
    }

    @Test
    fun wideAndPortraitRenditionsAreRetainedSeparately() {
        val artwork = CanvasArtwork(
            url = "https://example.invalid/square.m3u8",
            portraitUrl = "https://example.invalid/portrait.m3u8",
            wideUrl = "https://example.invalid/wide.m3u8",
        )
        assertTrue(artwork.portraitUrl!!.endsWith("portrait.m3u8"))
        assertTrue(artwork.wideUrl!!.endsWith("wide.m3u8"))
    }

    @Test
    fun providerResultWithoutTitleOrArtistMetadataIsRejected() {
        val noTitle = CanvasArtwork(
            url = "https://example.invalid/no-title.mp4",
            artist = "Artist",
        )
        val noArtist = CanvasArtwork(
            url = "https://example.invalid/no-artist.mp4",
            title = "Song",
        )
        assertFalse(noTitle.matches("Song", "Artist", null))
        assertFalse(noArtist.matches("Song", "Artist", null))
    }

    @Test
    fun artistCreditMustContainEveryRequestedCollaborator() {
        val artwork = CanvasArtwork(
            url = "https://example.invalid/song.mp4",
            title = "Song",
            artist = "Artist One",
        )
        assertFalse(artwork.matches("Song", "Artist One feat. Artist Two", null))
    }

    @Test
    fun exactNonLatinArtistCreditsRemainMatchable() {
        val artwork = CanvasArtwork(
            url = "https://example.invalid/artist.m3u8",
            title = "椎名林檎",
            artist = "椎名林檎",
        )
        assertTrue(artwork.matches("椎名林檎", "椎名林檎", null))
        assertFalse(artwork.matches("椎名林檎", "中島美嘉", null))
    }
}
