package com.music.muse.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoundedContinuationRetryPolicyTest {

    @Test
    fun `failures use the existing increasing backoff delays`() {
        val policy = BoundedContinuationRetryPolicy()

        assertEquals(2_000L, policy.onFailure())
        assertEquals(5_000L, policy.onFailure())
        assertEquals(15_000L, policy.onFailure())
    }

    @Test
    fun `failure after all delays is terminal`() {
        val policy = BoundedContinuationRetryPolicy()

        repeat(3) { policy.onFailure() }

        assertNull(policy.onFailure())
        assertNull(policy.onFailure())
    }

    @Test
    fun `successful page resets the retry budget`() {
        val policy = BoundedContinuationRetryPolicy()

        assertEquals(2_000L, policy.onFailure())
        assertEquals(5_000L, policy.onFailure())

        policy.onSuccess()

        assertEquals(2_000L, policy.onFailure())
    }

    @Test
    fun `policies keep independent retry budgets`() {
        val first = BoundedContinuationRetryPolicy()
        val second = BoundedContinuationRetryPolicy()

        assertEquals(2_000L, first.onFailure())
        assertEquals(2_000L, second.onFailure())
        assertEquals(5_000L, first.onFailure())
    }

    @Test
    fun `success after an exhausted budget starts a new retry sequence`() {
        val policy = BoundedContinuationRetryPolicy()

        repeat(4) { policy.onFailure() }
        policy.onSuccess()

        assertEquals(2_000L, policy.onFailure())
    }

    @Test
    fun `empty retry schedule makes the first failure terminal`() {
        assertNull(BoundedContinuationRetryPolicy(emptyList()).onFailure())
    }
}
