package com.music.muse.data.canvas

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasSourceCancellationTest {

    @Test
    fun cancellationIsRethrownInsteadOfTreatedAsProviderMiss() {
        val cancellation = CancellationException("lookup cancelled")

        try {
            runBlocking {
                canvasSourceOrNull<String>(source = { throw cancellation })
            }
            throw AssertionError("cancellation should propagate")
        } catch (actual: CancellationException) {
            assertSame(cancellation, actual)
        }
    }

    @Test
    fun ordinaryProviderFailureRemainsAnOptionalMiss() = runBlocking {
        val failure = IOException("provider unavailable")
        var reported: Exception? = null

        val result = canvasSourceOrNull<String>(
            source = { throw failure },
            onFailure = { reported = it },
        )

        assertNull(result)
        assertSame(failure, reported)
    }

    @Test
    fun successfulProviderResultPassesThrough() = runBlocking {
        val result = canvasSourceOrNull(source = { "canvas" })
        assertTrue(result == "canvas")
    }
}
