package com.music.muse.data.listentogether

import kotlin.test.Test
import kotlin.test.assertEquals

class ServerClockSampleWindowTest {

    @Test
    fun oldestSampleIsEvictedWhenTheTwelveSampleWindowFills() {
        val clock = ServerClock { 50_000L }

        // The first sample is unusually fast and carries an older offset.
        clock.record(sentAtLocalMs = 0, serverMs = 1_000, receivedAtLocalMs = 1)
        // Twelve newer samples fill the bounded window. Their RTT is longer,
        // but their shared offset is the current estimate.
        for (index in 1..12) {
            val sentAt = index * 1_000L
            clock.record(
                sentAtLocalMs = sentAt,
                serverMs = sentAt + 2_005L,
                receivedAtLocalMs = sentAt + 10L,
            )
        }

        assertEquals(2_000L, clock.offsetMs)
        assertEquals(10L, clock.roundTripMs)
    }
}
