package com.music.muse.playback

import kotlinx.coroutines.CancellationException

/**
 * Converts recoverable LoopMix construction failures into a normal fallback.
 *
 * Coroutine cancellation and fatal JVM Errors (including OutOfMemoryError)
 * must remain visible to the owner rather than being disguised as a failed
 * optional crossfade enhancement.
 */
internal inline fun <T> buildLoopMixOrNull(
    build: () -> T?,
    onFailure: (Exception) -> Unit = {},
): T? = try {
    build()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    onFailure(failure)
    null
}
