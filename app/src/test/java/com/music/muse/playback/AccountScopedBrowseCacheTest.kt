package com.music.muse.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountScopedBrowseCacheTest {

    @Test
    fun `cache snapshots never cross accounts and switching back does not revive old rows`() {
        val cache = AccountScopedBrowseCache<List<String>>(ttlMs = 60_000L)

        assertTrue(cache.putIfCurrent("account-a", "account-a", 100L, listOf("a-row")))
        assertEquals(listOf("a-row"), cache.snapshot("account-a"))

        assertNull(cache.snapshot("account-b"))
        assertNull(cache.snapshot("account-a"))
    }

    @Test
    fun `a request started under an old account cannot populate the new account cache`() {
        val cache = AccountScopedBrowseCache<List<String>>(ttlMs = 60_000L)

        assertFalse(cache.putIfCurrent("account-a", "account-b", 200L, listOf("private-a-row")))
        assertNull(cache.snapshot("account-b"))
    }

    @Test
    fun `a successful empty response is cached as a value`() {
        val cache = AccountScopedBrowseCache<List<String>>(ttlMs = 60_000L)

        assertTrue(cache.putIfCurrent("account-a", "account-a", 1_000L, emptyList()))
        assertTrue(cache.isFresh("account-a", 1_001L))
        assertEquals(emptyList<String>(), cache.fresh("account-a", 1_001L))
    }

    @Test
    fun `expired values remain available only as same-account snapshots`() {
        val cache = AccountScopedBrowseCache<List<String>>(ttlMs = 1_000L)
        cache.putIfCurrent("account-a", "account-a", 1_000L, listOf("stale-row"))

        assertFalse(cache.isFresh("account-a", 2_000L))
        assertEquals(listOf("stale-row"), cache.snapshot("account-a"))
        assertNull(cache.snapshot("account-b"))
    }

    @Test
    fun `failure cooldown is bounded and scoped to its account`() {
        val cache = AccountScopedBrowseCache<List<String>>(
            ttlMs = 60_000L,
            failureCooldownMs = 5_000L,
        )

        assertTrue(cache.recordFailureIfCurrent("account-a", "account-a", 10_000L))
        assertTrue(cache.isFailureCoolingDown("account-a", 14_999L))
        assertFalse(cache.isFailureCoolingDown("account-a", 15_000L))
        assertFalse(cache.isFailureCoolingDown("account-b", 10_001L))
    }

    @Test
    fun `a failure from an old account cannot throttle the new account`() {
        val cache = AccountScopedBrowseCache<List<String>>(
            ttlMs = 60_000L,
            failureCooldownMs = 30_000L,
        )

        assertFalse(cache.recordFailureIfCurrent("account-a", "account-b", 10_000L))
        assertFalse(cache.isFailureCoolingDown("account-b", 10_001L))
    }

    @Test
    fun `successful refresh clears a previous failure cooldown`() {
        val cache = AccountScopedBrowseCache<List<String>>(
            ttlMs = 60_000L,
            failureCooldownMs = 30_000L,
        )
        cache.recordFailureIfCurrent("account-a", "account-a", 10_000L)

        assertTrue(cache.putIfCurrent("account-a", "account-a", 11_000L, listOf("fresh")))
        assertFalse(cache.isFailureCoolingDown("account-a", 11_001L))
        assertEquals(listOf("fresh"), cache.snapshot("account-a"))
    }
}
