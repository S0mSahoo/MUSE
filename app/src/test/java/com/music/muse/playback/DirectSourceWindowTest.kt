package com.music.muse.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectSourceWindowTest {

    @Test
    fun audibleAndNextTracksAreTheOnlyAdmittedItems() {
        val window = DirectSourceWindow()

        assertTrue(window.onPlaying(setOf("outgoing")))
        assertTrue(window.openNext("incoming"))
        assertTrue(window.state.value.admits("outgoing"))
        assertTrue(window.state.value.admits("incoming"))
        assertFalse(window.state.value.admits("later"))
    }

    @Test
    fun changingAudibleDecksClosesTheOldNextGrant() {
        val window = DirectSourceWindow()
        window.onPlaying(setOf("outgoing"))
        window.openNext("incoming")

        assertTrue(window.onPlaying(setOf("incoming")))

        assertFalse(window.state.value.admits("outgoing"))
        assertTrue(window.state.value.admits("incoming"))
        assertEquals(null, window.state.value.next)
    }

    @Test
    fun cancelledPrefetchCanReopenTheSameNextTrackOnResume() {
        val window = DirectSourceWindow()
        window.onPlaying(setOf("current"))
        assertTrue(window.openNext("next"))

        window.closeNext()

        assertFalse(window.state.value.admits("next"))
        assertTrue(window.openNext("next"))
        assertTrue(window.state.value.admits("next"))
    }

    @Test
    fun serviceResetClosesStalePlaybackAndPrefetchGrants() {
        val window = DirectSourceWindow()
        window.onPlaying(setOf("old-current"))
        window.openNext("old-next")

        window.reset()

        assertEquals(emptySet<String>(), window.state.value.playing)
        assertEquals(null, window.state.value.next)
        assertFalse(window.state.value.admits("old-current"))
        assertFalse(window.state.value.admits("old-next"))
    }

    @Test
    fun unchangedAudibleDecksDoNotDiscardAnOpenNextGrant() {
        val window = DirectSourceWindow()
        window.onPlaying(setOf("current"))
        window.openNext("next")

        assertFalse(window.onPlaying(setOf("current")))
        assertTrue(window.state.value.admits("next"))
    }
}
