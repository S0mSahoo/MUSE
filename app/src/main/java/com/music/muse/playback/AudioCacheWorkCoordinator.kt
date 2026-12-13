package com.music.muse.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Tracks every background coroutine that can write audio bytes into SimpleCache.
 *
 * A clear operation first fences new work, then cancels and joins the writers
 * already registered. This makes the subsequent cache removal pass final:
 * no prefetch or analysis writer can publish another span behind it.
 */
internal class AudioCacheWorkCoordinator {
    private val lock = Any()
    private val jobs = LinkedHashMap<Job, Int>()
    private var activeClears = 0

    fun launch(
        scope: CoroutineScope,
        context: CoroutineContext = EmptyCoroutineContext,
        block: suspend CoroutineScope.() -> Unit,
    ): Job? = synchronized(lock) {
        if (activeClears > 0) return null

        val job = scope.launch(context = context, start = CoroutineStart.LAZY, block = block)
        addLocked(job)
        job.invokeOnCompletion {
            synchronized(lock) { removeLocked(job) }
        }
        job.start()
        job
    }

    /**
     * Prevent new writers from starting and cancel every writer active at this
     * boundary. Multiple overlapping clear requests keep the fence raised until
     * all of their removal passes have finished.
     */
    fun beginClear(): List<Job> = synchronized(lock) {
        activeClears += 1
        jobs.keys.toList()
    }

    /**
     * Track a suspending cache write owned by an existing caller coroutine.
     * Used by upgrade auditions, whose warm-range work must finish before the
     * audition starts but still has to be joined by a concurrent cache clear.
     */
    suspend fun <T> runTracked(block: suspend () -> T): T? {
        val writer = currentCoroutineContext().job
        val accepted = synchronized(lock) {
            if (activeClears > 0) {
                false
            } else {
                addLocked(writer)
                true
            }
        }
        if (!accepted) return null
        return try {
            block()
        } finally {
            synchronized(lock) { removeLocked(writer) }
        }
    }

    private fun addLocked(job: Job) {
        jobs[job] = (jobs[job] ?: 0) + 1
    }

    private fun removeLocked(job: Job) {
        val references = jobs[job] ?: return
        if (references <= 1) jobs.remove(job) else jobs[job] = references - 1
    }

    suspend fun cancelAndJoin(writers: List<Job>) {
        writers.forEach(Job::cancel)
        writers.joinAll()
    }

    /**
     * Release a clear fence whenever its removal coroutine completes, including
     * cancellation before it enters a mutex-protected body. invokeOnCompletion
     * also runs immediately when the job has already completed.
     */
    fun endClearWhenComplete(clearJob: Job) {
        clearJob.invokeOnCompletion { endClear() }
    }

    fun endClear() {
        synchronized(lock) {
            check(activeClears > 0) { "Audio cache clear fence is not active" }
            activeClears -= 1
        }
    }
}
