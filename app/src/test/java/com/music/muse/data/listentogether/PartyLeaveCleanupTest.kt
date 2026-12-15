package com.music.muse.data.listentogether

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyLeaveCleanupTest {

    @Test
    fun ordinaryCleanupFailureRemainsBestEffort() = runTest {
        val expected = IllegalStateException("server unavailable")
        var reported: Exception? = null
        var callerContinued = false

        runBestEffortPartyLeave(
            leave = { throw expected },
            onFailure = { reported = it },
        )
        callerContinued = true

        assertTrue(callerContinued)
        assertSame(expected, reported)
    }

    @Test
    fun cancellationPropagatesToTheApplicationScopeOwner() = runTest {
        val expected = CancellationException("cleanup cancelled")
        var actual: CancellationException? = null
        var reported: Exception? = null

        try {
            runBestEffortPartyLeave(
                leave = { throw expected },
                onFailure = { reported = it },
            )
        } catch (cancelled: CancellationException) {
            actual = cancelled
        }

        assertSame(expected, actual)
        assertTrue(reported == null)
    }

    @Test
    fun fatalErrorsAreNotConvertedIntoExpectedCleanupFailures() = runTest {
        val expected = OutOfMemoryError("allocation failed")
        var actual: OutOfMemoryError? = null
        var reported: Exception? = null

        try {
            runBestEffortPartyLeave(
                leave = { throw expected },
                onFailure = { reported = it },
            )
        } catch (failure: OutOfMemoryError) {
            actual = failure
        }

        assertSame(expected, actual)
        assertTrue(reported == null)
    }
}
