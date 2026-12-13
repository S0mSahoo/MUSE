package com.music.muse.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.joinAll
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
    private val jobs = LinkedHashSet<Job>()
    private var activeClears = 0

    fun launch(
        scope: CoroutineScope,
        context: CoroutineContext = EmptyCoroutineContext,
        block: suspend CoroutineScope.() -> Unit,
    ): Job? = synchronized(lock) {
        if (activeClears > 0) return null

        val job = scope.launch(context = context, start = CoroutineStart.LAZY, block = block)
        jobs += job
        job.invokeOnCompletion {
            synchronized(lock) { jobs.remove(job) }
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
        jobs.toList()
    }

    suspend fun cancelAndJoin(writers: List<Job>) {
        writers.forEach(Job::cancel)
        writers.joinAll()
    }

    fun endClear() {
        synchronized(lock) {
            check(activeClears > 0) { "Audio cache clear fence is not active" }
            activeClears -= 1
        }
    }
}
