package com.music.muse

import com.music.muse.data.canvas.CANVAS_NEGATIVE_CACHE_TTL_MS
import com.music.muse.data.canvas.CANVAS_POSITIVE_CACHE_TTL_MS
import com.music.muse.data.canvas.canvasCacheEntryIsFresh
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasRepositoryCacheTest {

    @Test
    fun negativeCanvasAnswersExpireBeforePositiveArtwork() {
        assertTrue(canvasCacheEntryIsFresh(CANVAS_NEGATIVE_CACHE_TTL_MS - 1, hasArtwork = false))
        assertFalse(canvasCacheEntryIsFresh(CANVAS_NEGATIVE_CACHE_TTL_MS, hasArtwork = false))

        assertTrue(canvasCacheEntryIsFresh(CANVAS_POSITIVE_CACHE_TTL_MS - 1, hasArtwork = true))
        assertFalse(canvasCacheEntryIsFresh(CANVAS_POSITIVE_CACHE_TTL_MS, hasArtwork = true))
        assertFalse(canvasCacheEntryIsFresh(-1, hasArtwork = false))
    }
}
