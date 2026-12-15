package com.music.muse.playback

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopMixBuildFailurePolicyTest {

    @Test
    fun recoverableBuildExceptionUsesNormalCrossfadeFallback() {
        val expected = IllegalStateException("renderer could not be prepared")
        var reported: Exception? = null

        val result = buildLoopMixOrNull(
            build = { throw expected },
            onFailure = { reported = it },
        )

        assertNull(result)
        assertSame(expected, reported)
    }

    @Test
    fun successfulBuildResultPassesThroughUnchanged() {
        val session = Any()
        assertSame(session, buildLoopMixOrNull(build = { session }))
    }

    @Test
    fun cancellationIsPropagatedWithoutBeingLoggedAsBuildFailure() {
        val expected = CancellationException("loop build cancelled")
        var reported: Exception? = null
        var actual: CancellationException? = null

        try {
            buildLoopMixOrNull(
                build = { throw expected },
                onFailure = { reported = it },
            )
        } catch (cancelled: CancellationException) {
            actual = cancelled
        }

        assertSame(expected, actual)
        assertNull(reported)
    }

    @Test
    fun fatalOutOfMemoryErrorIsNotConvertedIntoFallback() {
        val expected = OutOfMemoryError("native deck allocation failed")
        var actual: OutOfMemoryError? = null
        var reported: Exception? = null

        try {
            buildLoopMixOrNull(
                build = { throw expected },
                onFailure = { reported = it },
            )
        } catch (failure: OutOfMemoryError) {
            actual = failure
        }

        assertSame(expected, actual)
        assertNull(reported)
    }

    @Test
    fun otherFatalErrorsAlsoPropagate() {
        val expected = LinkageError("native renderer linkage failed")
        var actual: LinkageError? = null

        try {
            buildLoopMixOrNull(build = { throw expected })
        } catch (failure: LinkageError) {
            actual = failure
        }

        assertSame(expected, actual)
    }
}
