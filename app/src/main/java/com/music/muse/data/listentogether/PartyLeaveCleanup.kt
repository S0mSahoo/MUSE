package com.music.muse.data.listentogether

import kotlinx.coroutines.CancellationException

/**
 * Runs party-membership cleanup as best effort for expected failures.
 * Cancellation and fatal JVM Errors must remain observable to the owner.
 */
internal suspend fun runBestEffortPartyLeave(
    leave: suspend () -> Unit,
    onFailure: (Exception) -> Unit = {},
) {
    try {
        leave()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        onFailure(failure)
    }
}
