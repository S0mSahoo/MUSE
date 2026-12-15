package com.music.muse.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RunCatchingCancellableTest {

    @Test
    fun successfulSuspendCallReturnsSuccess() = runTest {
        val result = runCatchingCancellable { "loaded" }

        assertTrue(result.isSuccess)
        assertEquals("loaded", result.getOrThrow())
    }

    @Test
    fun recoverableExceptionRemainsAResultFailure() = runTest {
        val expected = IllegalStateException("service unavailable")

        val result = runCatchingCancellable<String> { throw expected }

        assertTrue(result.isFailure)
        assertSame(expected, result.exceptionOrNull())
    }

    @Test
    fun cancellationPropagatesToTheViewModelOwner() = runTest {
        val expected = CancellationException("search superseded")
        var actual: CancellationException? = null

        try {
            runCatchingCancellable<String> { throw expected }
        } catch (cancelled: CancellationException) {
            actual = cancelled
        }

        assertSame(expected, actual)
    }

    @Test
    fun fatalErrorsAreNotCapturedAsOrdinaryFailures() = runTest {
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
