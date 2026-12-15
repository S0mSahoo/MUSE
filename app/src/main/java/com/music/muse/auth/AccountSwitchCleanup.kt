package com.music.muse.auth

import kotlin.coroutines.cancellation.CancellationException

/**
 * Releases best-effort party membership before an account switch.
 *
 * A network/server failure must not prevent switching to another account,
 * but cancellation belongs to the owner of the switch and must be propagated.
 * Fatal Errors are not caught.
 */
internal suspend fun runBestEffortAccountSwitchCleanup(
    cleanup: suspend () -> Unit,
) {
    try {
        cleanup()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Party cleanup is best-effort; the account transition journal owns recovery.
    }
}
