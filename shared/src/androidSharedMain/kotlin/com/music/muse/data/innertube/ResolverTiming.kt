package com.music.muse.data.innertube

import kotlinx.coroutines.CancellationException

/**
 * Runs a resolver stage and records its elapsed monotonic duration on every
 * exit path, including failures and cancellation.
 *
 * The original result/exception is never replaced by timing or logging. The
 * callback is deliberately a tiny non-suspending hook, so callers can emit a
 * single structured diagnostic without adding another network or scheduling
 * boundary.
 */
internal object ResolverTiming {

    suspend fun <T> measure(
        nowMs: () -> Long,
        onFinished: (elapsedMs: Long, outcome: String) -> Unit,
        block: suspend () -> T,
    ): T {
        val startedAt = nowMs()
        var outcome = "success"
        return try {
            block()
        } catch (cancelled: CancellationException) {
            outcome = "cancelled"
            throw cancelled
        } catch (failure: Throwable) {
            outcome = "failed:${failure.javaClass.simpleName}"
            throw failure
        } finally {
            onFinished((nowMs() - startedAt).coerceAtLeast(0L), outcome)
        }
    }
}
