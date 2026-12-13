package com.music.muse.playback.audio.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothProfileProxyGateTest {

    @Test
    fun repeatedStartDoesNotCreateDuplicateProfileRequests() {
        val gate = BluetoothProfileProxyGate<Any>()

        val request = gate.beginRequest()
        assertTrue(request != null)
        assertNull(gate.beginRequest())
    }

    @Test
    fun callbackArrivingAfterStopIsRejected() {
        val gate = BluetoothProfileProxyGate<Any>()
        val request = requireNotNull(gate.beginRequest())
        val lateProxy = Any()

        assertNull(gate.stop())
        assertFalse(gate.accept(request, lateProxy))
        assertNull(gate.current())
    }

    @Test
    fun stopReturnsOwnedProxyAndInvalidatesItsGeneration() {
        val gate = BluetoothProfileProxyGate<Any>()
        val request = requireNotNull(gate.beginRequest())
        val activeProxy = Any()

        assertTrue(gate.accept(request, activeProxy))
        assertSame(activeProxy, gate.current())
        assertSame(activeProxy, gate.stop())
        assertNull(gate.current())
        assertFalse(gate.accept(request, Any()))
    }

    @Test
    fun disconnectedProfileCanBeRequestedAgain() {
        val gate = BluetoothProfileProxyGate<Any>()
        val firstRequest = requireNotNull(gate.beginRequest())
        assertTrue(gate.accept(firstRequest, Any()))

        assertTrue(gate.disconnected(firstRequest))
        assertNull(gate.current())

        val nextRequest = requireNotNull(gate.beginRequest())
        assertTrue(nextRequest > firstRequest)
        assertFalse(gate.disconnected(firstRequest))
    }

    @Test
    fun failedRequestCanBeRetriedWithoutAcceptingAnOldCallback() {
        val gate = BluetoothProfileProxyGate<Any>()
        val firstRequest = requireNotNull(gate.beginRequest())
        gate.fail(firstRequest)

        val retry = requireNotNull(gate.beginRequest())
        assertTrue(retry > firstRequest)
        assertFalse(gate.accept(firstRequest, Any()))
        val proxy = Any()
        assertTrue(gate.accept(retry, proxy))
        assertSame(proxy, gate.current())
    }
}
