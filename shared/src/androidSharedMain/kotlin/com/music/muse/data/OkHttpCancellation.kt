package com.music.muse.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Tracks the synchronous OkHttp calls owned by one operation. This is useful
 * for libraries such as NewPipe whose Downloader API is blocking rather than
 * suspendable: the coroutine can still cancel exactly the calls it started.
 */
class OkHttpCallScope {
    private val calls = ConcurrentHashMap.newKeySet<Call>()
    private val cancelled = AtomicBoolean(false)

    fun register(call: Call) {
        if (cancelled.get()) {
            call.cancel()
            return
        }
        calls.add(call)
        // Close the race where cancel() runs between the first check and add().
        if (cancelled.get() && calls.remove(call)) call.cancel()
    }

    fun release(call: Call) {
        calls.remove(call)
    }

    fun cancel() {
        cancelled.set(true)
        calls.toList().forEach { it.cancel() }
    }
}

/**
 * Consume an OkHttp response as part of the calling coroutine.
 *
 * Cancellation is wired both while waiting for headers and while the response
 * body is being consumed. OkHttp closes the socket on cancel; translate the
 * resulting IOException back to CancellationException only when the owner
 * coroutine is already cancelled.
 */
@OptIn(InternalCoroutinesApi::class)
suspend fun <T> Call.useCancellableResponse(block: (Response) -> T): T {
    val context = currentCoroutineContext()
    context[Job]?.invokeOnCompletion(
        onCancelling = true,
        invokeImmediately = true,
    ) { cause ->
        if (cause != null) cancel()
    }
    return try {
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    if (continuation.context[Job]?.isActive == false) {
                        continuation.cancel(
                            CancellationException("HTTP request cancelled").also { it.initCause(e) },
                        )
                    } else {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isActive) continuation.resume(response) else response.close()
                }
            })
        }.use(block)
    } catch (e: IOException) {
        if (!context.isActive) {
            throw CancellationException("HTTP response read cancelled").also { it.initCause(e) }
        }
        throw e
    }
}
