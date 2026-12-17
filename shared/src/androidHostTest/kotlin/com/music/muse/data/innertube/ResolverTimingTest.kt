package com.music.muse.data.innertube

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolverTimingTest {

    @Test
    fun `records successful duration and returns the original value`() = runBlocking {
        var now = 100L
        val events = mutableListOf<Pair<Long, String>>()

        val result = ResolverTiming.measure(
            nowMs = { now },
            onFinished = { elapsed, outcome -> events += elapsed to outcome },
        ) {
            now = 145L
            "stream"
        }

        assertEquals("stream", result)
        assertEquals(listOf(45L to "success"), events)
    }

    @Test
    fun `records failed duration and rethrows the same exception`() = runBlocking {
        var now = 1_000L
        val events = mutableListOf<Pair<Long, String>>()
        val failure = IllegalStateException("resolver failed")

        val thrown = try {
            ResolverTiming.measure(
                nowMs = { now },
                onFinished = { elapsed, outcome -> events += elapsed to outcome },
            ) {
                now = 1_080L
                throw failure
            }
            null
        } catch (caught: IllegalStateException) {
            caught
        }

        assertSame(failure, thrown)
        assertEquals(listOf(80L to "failed:IllegalStateException"), events)
    }

    @Test
    fun `records cancellation without swallowing or replacing it`() = runBlocking {
        var now = 5L
        val events = mutableListOf<Pair<Long, String>>()
        val cancelled = CancellationException("caller left")

        val thrown = try {
            ResolverTiming.measure(
                nowMs = { now },
                onFinished = { elapsed, outcome -> events += elapsed to outcome },
            ) {
                now = 17L
                throw cancelled
            }
            null
        } catch (caught: CancellationException) {
            caught
        }

        assertSame(cancelled, thrown)
        assertEquals(listOf(12L to "cancelled"), events)
    }

    @Test
    fun `negative monotonic delta is clamped to zero for diagnostics`() = runBlocking {
        var now = 20L
        var elapsed = -1L

        ResolverTiming.measure(
            nowMs = { now },
            onFinished = { duration, _ -> elapsed = duration },
        ) {
            now = 10L
            Unit
        }

        assertEquals(0L, elapsed)
    }
}
