package com.music.muse.auth

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSwitchCleanupTest {

    @Test
    fun ordinaryPartyCleanupFailureDoesNotBlockAccountSwitch() = runTest {
        var switchContinued = false

        runBestEffortAccountSwitchCleanup {
            throw IllegalStateException("party server unavailable")
        }
        switchContinued = true

        assertTrue(switchContinued)
    }

    @Test
    fun cancellationFromPartyCleanupPropagatesToTheSwitchOwner() = runTest {
        val expected = CancellationException("account switch owner cancelled")
        var actual: CancellationException? = null

        try {
            runBestEffortAccountSwitchCleanup { throw expected }
        } catch (cancelled: CancellationException) {
            actual = cancelled
        }

        assertSame(expected, actual)
    }

    @Test
    fun fatalErrorsAreNotConvertedIntoBestEffortFailures() = runTest {
        val expected = OutOfMemoryError("allocation failed")
        var actual: OutOfMemoryError? = null

        try {
            runBestEffortAccountSwitchCleanup { throw expected }
        } catch (failure: OutOfMemoryError) {
            actual = failure
        }

        assertSame(expected, actual)
    }
}
