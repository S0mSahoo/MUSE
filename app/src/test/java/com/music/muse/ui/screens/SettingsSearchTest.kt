package com.music.muse.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    @Test
    fun `query matching ignores case`() {
        val search = SettingsSearch("PLAYBACK")

        assertTrue(search.matches("Playback", "Audio"))
        assertFalse(search.matches("Network", "Downloads"))
    }

    @Test
    fun `query matching trims surrounding whitespace`() {
        val search = SettingsSearch("  bluetooth  ")

        assertTrue(search.matches("Bluetooth routing"))
        assertFalse(search.matches("Audio output"))
    }

    @Test
    fun `empty and whitespace-only queries keep every row`() {
        assertTrue(SettingsSearch("").matches("Playback"))
        assertTrue(SettingsSearch("   ").matches(null, "Network"))
    }

    @Test
    fun `nullable keywords do not prevent a later keyword match`() {
        val search = SettingsSearch("spotify")

        assertTrue(search.matches(null, "Canvas provider", "Spotify integration"))
        assertFalse(search.matches(null, "Local files"))
    }

    @Test
    fun `anyMatch accumulates across all matching groups`() {
        val search = SettingsSearch("audio")

        assertFalse(search.anyMatch)
        assertTrue(search.matches("Audio"))
        assertTrue(search.anyMatch)
        assertFalse(search.matches("Network"))
        assertTrue(search.anyMatch)
    }

    @Test
    fun `category page context is preserved`() {
        assertTrue(SettingsSearch("audio", inPage = true).inPage)
        assertFalse(SettingsSearch("audio").inPage)
    }
}
