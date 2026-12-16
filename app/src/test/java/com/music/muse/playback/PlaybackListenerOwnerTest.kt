package com.music.muse.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackListenerOwnerTest {

    @Test
    fun onlyTheRegisteredPlayerOwnsTheCallback() {
        val owner = Any()
        val replacement = Any()
        val gate = PlaybackListenerOwner(owner)

        assertTrue(gate.isCurrent(owner))
        assertFalse(gate.isCurrent(replacement))
        assertFalse(gate.isCurrent(null))
    }

    @Test
    fun ownershipUsesIdentityRatherThanValueEquality() {
        data class PlayerToken(val id: String)

        val registered = PlayerToken("same-session")
        val replacement = PlayerToken("same-session")

        assertTrue(registered == replacement)
        assertFalse(PlaybackListenerOwner(registered).isCurrent(replacement))
    }
}
