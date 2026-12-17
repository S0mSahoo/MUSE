package com.music.muse.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryPolicyTest {

    @Test
    fun `transient failures get exactly the existing recovery allowance`() {
        assertFalse(PlaybackRecoveryPolicy.shouldGiveUp(false, attempts = 1, maxRecoveries = 2))
        assertFalse(PlaybackRecoveryPolicy.shouldGiveUp(false, attempts = 2, maxRecoveries = 2))
        assertTrue(PlaybackRecoveryPolicy.shouldGiveUp(false, attempts = 3, maxRecoveries = 2))
    }

    @Test
    fun `permanent verdict ends recovery on the first failure`() {
        assertTrue(PlaybackRecoveryPolicy.shouldGiveUp(true, attempts = 1, maxRecoveries = 2))
    }

    @Test
    fun `permanent verdict is skippable even after audio became audible`() {
        val decision = PlaybackRecoveryPolicy.skipDecision(
            permanentVerdict = "region restricted",
            neverStarted = false,
            attempts = 1,
            errorCodeName = "ERROR_CODE_IO_BAD_HTTP_STATUS",
            consecutiveErrorSkips = 4,
            maxConsecutiveSkips = 4,
        )

        assertEquals("region restricted", decision.reason)
        assertFalse(decision.skipLimitReached)
    }

    @Test
    fun `transient failure skips only when the track never became audible`() {
        val audible = PlaybackRecoveryPolicy.skipDecision(
            permanentVerdict = null,
            neverStarted = false,
            attempts = 3,
            errorCodeName = "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT",
            consecutiveErrorSkips = 0,
            maxConsecutiveSkips = 4,
        )
        val neverAudible = PlaybackRecoveryPolicy.skipDecision(
            permanentVerdict = null,
            neverStarted = true,
            attempts = 3,
            errorCodeName = "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT",
            consecutiveErrorSkips = 0,
            maxConsecutiveSkips = 4,
        )

        assertEquals(null, audible.reason)
        assertEquals("failed to start after 3 attempts (ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)", neverAudible.reason)
    }

    @Test
    fun `consecutive transient skip limit stops the queue without skipping another track`() {
        val decision = PlaybackRecoveryPolicy.skipDecision(
            permanentVerdict = null,
            neverStarted = true,
            attempts = 3,
            errorCodeName = "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT",
            consecutiveErrorSkips = 4,
            maxConsecutiveSkips = 4,
        )

        assertEquals(null, decision.reason)
        assertTrue(decision.skipLimitReached)
    }

    @Test
    fun `network failures keep complete cache entries while decoder failures do not`() {
        assertTrue(
            PlaybackRecoveryPolicy.isNetworkFault(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                offline = false,
            ),
        )
        assertTrue(
            PlaybackRecoveryPolicy.isNetworkFault(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                offline = false,
            ),
        )
        assertTrue(
            PlaybackRecoveryPolicy.isNetworkFault(
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                offline = true,
            ),
        )
        assertFalse(
            PlaybackRecoveryPolicy.isNetworkFault(
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                offline = false,
            ),
        )
    }
}
