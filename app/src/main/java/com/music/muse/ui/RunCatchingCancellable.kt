package com.music.muse.ui

import kotlinx.coroutines.CancellationException

/**
 * Captures recoverable failures from a suspending UI/data request as a Result.
 *
 * The owning ViewModel/search coroutine remains responsible for cancellation;
 * fatal JVM Errors must not be disguised as an empty result either.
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
