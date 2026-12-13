package com.music.muse.data.listentogether

import io.ktor.client.plugins.websocket.WebSocketException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PartyHandshakeFailureTest {

    @Test
    fun missingPartyHandshakeIsTerminal() {
        val failure = WebSocketException(
            "Handshake exception, expected status code 101 but was 404",
        )
        assertEquals(404, partyHandshakeHttpStatus(failure))
        assertTrue(shouldAbandonPartyAfterHandshakeFailure(failure))
    }

    @Test
    fun rejectedMembershipHandshakeIsTerminal() {
        val failure = WebSocketException(
            "Handshake exception, expected status code 101 but was 401",
        )
        assertEquals(401, partyHandshakeHttpStatus(failure))
        assertTrue(shouldAbandonPartyAfterHandshakeFailure(failure))
    }

    @Test
    fun transientServerHandshakeFailureRemainsRetryable() {
        val failure = WebSocketException(
            "Handshake exception, expected status code 101 but was 503",
        )
        assertEquals(503, partyHandshakeHttpStatus(failure))
        assertFalse(shouldAbandonPartyAfterHandshakeFailure(failure))
    }

    @Test
    fun wrappedHandshakeFailureIsRecognized() {
        val failure = IllegalStateException(
            "request failed",
            WebSocketException("Handshake exception, expected status code 101 but was 404"),
        )
        assertEquals(404, partyHandshakeHttpStatus(failure))
        assertTrue(shouldAbandonPartyAfterHandshakeFailure(failure))
    }

    @Test
    fun transportFailureWithoutHandshakeResponseRemainsRetryable() {
        val failure = IOException("connection reset")
        assertNull(partyHandshakeHttpStatus(failure))
        assertFalse(shouldAbandonPartyAfterHandshakeFailure(failure))
    }
}
