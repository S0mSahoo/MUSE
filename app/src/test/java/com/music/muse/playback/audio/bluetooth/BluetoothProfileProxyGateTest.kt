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
    fun disconnectedProfileAcceptsAndroidsReconnectionCallback() {
        val gate = BluetoothProfileProxyGate<Any>()
        val request = requireNotNull(gate.beginRequest())
        assertTrue(gate.accept(request, Any()))

        assertTrue(gate.disconnected(request))
        assertNull(gate.current())
        // Android retains the listener after an unexpected disconnect and
        // reconnects that same request generation when the profile returns.
        assertNull(gate.beginRequest())
        val reconnectedProxy = Any()
        assertTrue(gate.accept(request, reconnectedProxy))
        assertSame(reconnectedProxy, gate.current())
    }

    @Test
    fun oldDisconnectedGenerationCannotBeAcceptedAfterStopAndRestart() {
        val gate = BluetoothProfileProxyGate<Any>()
        val oldRequest = requireNotNull(gate.beginRequest())
        assertTrue(gate.disconnected(oldRequest))
        gate.stop()

        val newRequest = requireNotNull(gate.beginRequest())
        assertTrue(newRequest > oldRequest)
        assertFalse(gate.accept(oldRequest, Any()))
        assertTrue(gate.accept(newRequest, Any()))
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
