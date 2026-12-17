package com.music.muse.playback

import com.music.muse.data.model.Song
import com.music.muse.data.sources.AddonAudioMatch
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicOnlyAudioResolverTest {

    private val video = Song(
        videoId = "video",
        title = "Song (Official Video)",
        artist = "Artist",
        thumbnailUrl = null,
        durationText = "5:20",
        isVideo = true,
    )
    private val youtubeAudio = Song(
        videoId = "youtube-audio",
        title = "Song",
        artist = "Artist",
        thumbnailUrl = null,
        durationText = "3:40",
    )
    private val addonAudio = Song(
        videoId = "addon-audio",
        title = "Song",
        artist = "Artist",
        thumbnailUrl = null,
        durationText = "3:40",
    )

    @Test
    fun `an addon answer that arrives first wins and cancels YouTube lookup`() = runBlocking {
        var youtubeCancelled = false

        val result = MusicOnlyAudioResolver.resolve(
            video = video,
            youtube = {
                try {
                    awaitCancellation()
                } finally {
                    youtubeCancelled = true
                }
            },
            addon = { AddonAudioMatch("addon-a", addonAudio) },
        )

        assertEquals(addonAudio, result.song)
        assertEquals("addon-a", result.addonSourceConfigId)
        assertTrue(youtubeCancelled)
    }

    @Test
    fun `addon answer inside the preference window beats YouTube`() = runBlocking {
        val result = MusicOnlyAudioResolver.resolve(
            video = video,
            youtube = { youtubeAudio },
            addon = {
                delay(10)
                AddonAudioMatch("addon-a", addonAudio)
            },
            addonPreferenceWindowMs = 100,
        )

        assertEquals(addonAudio, result.song)
        assertEquals("addon-a", result.addonSourceConfigId)
    }

    @Test
    fun `slow addon is cancelled after YouTube has a valid audio row`() = runBlocking {
        var addonCancelled = false

        val result = MusicOnlyAudioResolver.resolve(
            video = video,
            youtube = { youtubeAudio },
            addon = {
                try {
                    delay(500)
                    AddonAudioMatch("addon-a", addonAudio)
                } finally {
                    addonCancelled = true
                }
            },
            addonPreferenceWindowMs = 10,
        )

        assertEquals(youtubeAudio, result.song)
        assertNull(result.addonSourceConfigId)
        assertTrue(addonCancelled)
    }

    @Test
    fun `when YouTube has no audio row the addon gets the remaining bounded hold`() = runBlocking {
        val result = MusicOnlyAudioResolver.resolve(
            video = video,
            youtube = { video },
            addon = {
                delay(10)
                AddonAudioMatch("addon-a", addonAudio)
            },
            addonPreferenceWindowMs = 0,
        )

        assertEquals(addonAudio, result.song)
        assertEquals("addon-a", result.addonSourceConfigId)
    }

    @Test
    fun `invalid addon and YouTube video rows do not replace the original video`() = runBlocking {
        val result = MusicOnlyAudioResolver.resolve(
            video = video,
            youtube = { video },
            addon = { AddonAudioMatch("addon-a", video) },
            addonPreferenceWindowMs = 0,
        )

        assertEquals(video, result.song)
        assertNull(result.addonSourceConfigId)
    }

    @Test
    fun `a source exception falls back to the other resolver`() = runBlocking {
        val result = MusicOnlyAudioResolver.resolve(
            video = video,
            youtube = { youtubeAudio },
            addon = { error("addon unavailable") },
            addonPreferenceWindowMs = 10,
        )

        assertEquals(youtubeAudio, result.song)
    }
}
