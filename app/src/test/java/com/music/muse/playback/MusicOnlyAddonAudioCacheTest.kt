package com.music.muse.playback

import com.music.muse.data.model.Song
import com.music.muse.data.sources.AddonAudioMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicOnlyAddonAudioCacheTest {

    private fun match(sourceId: String) = AddonAudioMatch(
        sourceConfigId = sourceId,
        song = Song("addon-track", "Song", "Artist", null),
    )

    @Test
    fun `positive addon result is reused only for the same ordered source set`() {
        val cache = MusicOnlyAddonAudioCache()
        val result = match("addon-a")

        cache.remember("video", listOf("addon-a", "addon-b"), result)

        assertSame(result, cache.get("video", listOf("addon-a", "addon-b"))?.match)
        assertNull(cache.get("video", listOf("addon-b", "addon-a")))
        assertNull(cache.get("video", listOf("addon-a", "addon-b")))
    }

    @Test
    fun `editing a source instance invalidates the old match even when its config id is unchanged`() {
        val cache = MusicOnlyAddonAudioCache()
        cache.remember("video", listOf("addon-a#instance-1"), match("addon-a"))

        assertNull(cache.get("video", listOf("addon-a#instance-2")))
    }

    @Test
    fun `negative addon result is memoized for the same active source set`() {
        val cache = MusicOnlyAddonAudioCache()

        cache.remember("video", listOf("addon-a"), null)

        assertTrue(cache.get("video", listOf("addon-a")) != null)
        assertNull(cache.get("video", listOf("addon-b")))
    }

    @Test
    fun `removed or disabled addons invalidate cached matches`() {
        val cache = MusicOnlyAddonAudioCache()
        cache.remember("video", listOf("addon-a"), match("addon-a"))

        assertNull(cache.get("video", emptyList()))
        assertNull(cache.get("video", listOf("addon-a")))
    }

    @Test
    fun `attempt retention bounds the cache to current and next queue entries`() {
        val cache = MusicOnlyAddonAudioCache()
        cache.remember("current", listOf("addon-a"), match("addon-a"))
        cache.remember("next", listOf("addon-a"), null)
        cache.remember("later", listOf("addon-a"), match("addon-a"))

        cache.retain(setOf("current", "next"))

        assertTrue(cache.get("current", listOf("addon-a")) != null)
        assertTrue(cache.get("next", listOf("addon-a")) != null)
        assertNull(cache.get("later", listOf("addon-a")))
    }
}
