package com.music.muse.playback

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCacheWorkCoordinatorTest {

    @Test
    fun clearCancelsAndJoinsEveryRegisteredWriterBeforeReturning() = runBlocking {
        val coordinator = AudioCacheWorkCoordinator()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()

        val writer = coordinator.launch(scope) {
            started.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                stopped.complete(Unit)
            }
        }
        assertNotNull(writer)
        withTimeout(2_000) { started.await() }

        val activeWriters = coordinator.beginClear()
        assertTrue(activeWriters.contains(writer))
        coordinator.cancelAndJoin(activeWriters)

        assertTrue("writer cleanup must finish before cache deletion begins", stopped.isCompleted)
        assertTrue("writer must be complete before clear proceeds", writer!!.isCompleted)
        coordinator.endClear()
        scope.cancel()
    }

    @Test
    fun clearCancelsAndJoinsCallerOwnedWarmRangeWork() = runBlocking {
        val coordinator = AudioCacheWorkCoordinator()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()

        val warmRange = scope.launch {
            coordinator.runTracked {
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    stopped.complete(Unit)
                }
            }
        }
        withTimeout(2_000) { started.await() }

        val writers = coordinator.beginClear()
        assertTrue(writers.contains(warmRange))
        coordinator.cancelAndJoin(writers)

        assertTrue("caller-owned warm range must finish before deletion", stopped.isCompleted)
        assertTrue(warmRange.isCompleted)
        coordinator.endClear()
        scope.cancel()
    }

    @Test
    fun newWritersAreRejectedUntilEveryConcurrentClearFinishes() = runBlocking {
        val coordinator = AudioCacheWorkCoordinator()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val firstClear = coordinator.beginClear()
        val secondClear = coordinator.beginClear()
        assertNull(coordinator.launch(scope) {})

        coordinator.cancelAndJoin(firstClear)
        coordinator.endClear()
        // A second clear is still pending, so its fence remains active.
        assertNull(coordinator.launch(scope) {})

        coordinator.cancelAndJoin(secondClear)
        coordinator.endClear()
        val resumed = CompletableDeferred<Unit>()
        val writer = coordinator.launch(scope) { resumed.complete(Unit) }
        assertNotNull(writer)
        withTimeout(2_000) { resumed.await() }
        writer!!.join()
        scope.cancel()
    }

    @Test
    fun cancelledClearJobReleasesItsFenceEvenBeforeItGetsTheMutex() = runBlocking {
        val coordinator = AudioCacheWorkCoordinator()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val clearMutex = Mutex()
        clearMutex.lock()

        val snapshot = coordinator.beginClear()
        val clearJob = scope.launch { clearMutex.withLock { } }
        coordinator.endClearWhenComplete(clearJob)
        clearJob.cancel()
        clearJob.join()

        val resumed = CompletableDeferred<Unit>()
        val writer = coordinator.launch(scope) { resumed.complete(Unit) }
        assertNotNull("a cancelled clear must not leave the cache write fence raised", writer)
        withTimeout(2_000) { resumed.await() }
        writer!!.join()

        clearMutex.unlock()
        scope.cancel()
    }

    @Test
    fun writerLaunchedBeforeClearCannotEscapeTheClearSnapshot() = runBlocking {
        val coordinator = AudioCacheWorkCoordinator()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()

        val writer = coordinator.launch(scope) {
            started.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                finished.complete(Unit)
            }
        }
        withTimeout(2_000) { started.await() }
        val snapshot = coordinator.beginClear()
        assertTrue(snapshot.contains(writer))
        assertNull(coordinator.launch(scope) {})
        coordinator.cancelAndJoin(snapshot)
        assertTrue(finished.isCompleted)
        coordinator.endClear()
        scope.cancel()
    }
}
