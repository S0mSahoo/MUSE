package com.music.muse.data.listentogether

import kotlinx.coroutines.CancellationException

/**
 * Runs a suspending request and captures expected failures as [Result].
 *
 * Cancellation belongs to the calling coroutine and must not be converted
 * into an ordinary request failure. Fatal JVM Errors are not captured either.
 */
internal suspend fun <T> runCatchingCancellable(
    block: suspend () -> T,
): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}
