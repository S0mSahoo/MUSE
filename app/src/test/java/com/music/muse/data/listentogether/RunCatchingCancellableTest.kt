package com.music.muse.data.listentogether

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RunCatchingCancellableTest {

    @Test
    fun successfulSuspendingCallReturnsSuccess() = runTest {
        val result = runCatchingCancellable { "party-created" }

        assertTrue(result.isSuccess)
        assertEquals("party-created", result.getOrThrow())
    }

    @Test
    fun expectedExceptionIsReturnedAsFailure() = runTest {
        val expected = IllegalStateException("party server unavailable")

        val result = runCatchingCancellable<String> { throw expected }

        assertTrue(result.isFailure)
        assertSame(expected, result.exceptionOrNull())
    }

    @Test
    fun cancellationPropagatesInsteadOfBecomingAResultFailure() = runTest {
        val expected = CancellationException("request owner cancelled")
        var actual: CancellationException? = null

        try {
            runCatchingCancellable<String> { throw expected }
        } catch (cancelled: CancellationException) {
            actual = cancelled
        }

        assertSame(expected, actual)
    }

    @Test
    fun fatalErrorsAreNotCapturedAsOrdinaryRequestFailures() = runTest {
        val expected = OutOfMemoryError("allocation failed")
        var actual: OutOfMemoryError? = null

        try {
            runCatchingCancellable<String> { throw expected }
        } catch (failure: OutOfMemoryError) {
            actual = failure
        }

        assertSame(expected, actual)
    }
}
