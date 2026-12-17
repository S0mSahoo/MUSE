package com.music.muse.data

import java.net.InetAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YouTubeAddressFamilyTest {
    private var now = 1_000_000L
    private var saved: String? = null
    private var network = "home"
    private val originalClock = MonotonicClock.nowMs

    private val store = object : YouTubeAddressFamily.Store {
        override fun read(): String? = saved
        override fun write(value: String) {
            saved = value
        }
    }

    private val v4 = InetAddress.getByName("142.250.0.1")
    private val v6 = InetAddress.getByName("2607:f8b0::1")

    @BeforeTest
    fun setUp() {
        YouTubeAddressFamily.reset()
        MonotonicClock.nowMs = { now }
        YouTubeAddressFamily.install(store)
        YouTubeAddressFamily.networkKey = { network }
    }

    @AfterTest
    fun tearDown() {
        YouTubeAddressFamily.reset()
        MonotonicClock.nowMs = originalClock
    }

    @Test
    fun successfulTrialIsPersistedOnlyAfterTheRetriedLinkWorks() {
        assertFalse(YouTubeAddressFamily.ipv4Only())
        val trial = assertNotNull(YouTubeAddressFamily.beginTrial())

        assertTrue(YouTubeAddressFamily.ipv4Only())
        assertNull(saved, "an unproven trial must not be persisted")

        YouTubeAddressFamily.endTrial(trial, played = true)
        assertEquals("home", saved)

        YouTubeAddressFamily.reset()
        YouTubeAddressFamily.install(store)
        YouTubeAddressFamily.networkKey = { network }
        assertTrue(YouTubeAddressFamily.ipv4Only())
        assertNull(YouTubeAddressFamily.beginTrial(), "a remembered network must not retry every track")
    }

    @Test
    fun failedTrialRollsBackAndHasACooldown() {
        val trial = assertNotNull(YouTubeAddressFamily.beginTrial())
        YouTubeAddressFamily.endTrial(trial, played = false)

        assertFalse(YouTubeAddressFamily.ipv4Only())
        assertNull(saved)
        now += 60_000L
        assertNull(YouTubeAddressFamily.beginTrial())
        now += 30 * 60 * 1000L
        assertNotNull(YouTubeAddressFamily.beginTrial())
    }

    @Test
    fun addressFamilyDecisionIsPerNetwork() {
        val trial = assertNotNull(YouTubeAddressFamily.beginTrial())
        YouTubeAddressFamily.endTrial(trial, played = true)

        network = "mobile"
        assertFalse(YouTubeAddressFamily.ipv4Only())
        assertNotNull(YouTubeAddressFamily.beginTrial())
        assertEquals("home", saved, "an unfinished second-network trial is not saved")
    }

    @Test
    fun onlyYouTubeHostsAreRestrictedAndIpv6OnlyHostsRemainReachable() {
        val both = listOf(v6, v4)
        assertEquals(both, YouTubeAddressFamily.addressesFor("rr3---sn-abc.googlevideo.com", both))

        YouTubeAddressFamily.endTrial(assertNotNull(YouTubeAddressFamily.beginTrial()), played = true)

        assertEquals(listOf(v4), YouTubeAddressFamily.addressesFor("rr3---sn-abc.googlevideo.com", both))
        assertEquals(listOf(v4), YouTubeAddressFamily.addressesFor("youtubei.googleapis.com", both))
        assertEquals(both, YouTubeAddressFamily.addressesFor("lrclib.net", both))
        assertEquals(both, YouTubeAddressFamily.addressesFor("notyoutube.com", both))
        assertEquals(listOf(v6), YouTubeAddressFamily.addressesFor("music.youtube.com", listOf(v6)))
    }
}
