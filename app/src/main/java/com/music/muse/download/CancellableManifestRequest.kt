package com.music.muse.download

import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Await an OkHttp response without leaving a blocking execute() call behind
 * when the owning download coroutine is cancelled.
 *
 * Manifest and segment bodies are consumed by the caller on Dispatchers.IO.
 * Cancelling that coroutine cancels the call, which closes an in-progress
 * response body read as well as a request still waiting for response headers.
 */
@OptIn(InternalCoroutinesApi::class)
internal suspend fun Call.awaitResponse(): Response {
    // Keep cancellation wired to the call after headers arrive as well. The
    // response body is consumed by the caller after this function resumes, and
    // a cancellation handler attached only to the suspended continuation no
    // longer runs once that continuation has completed.
    currentCoroutineContext()[Job]?.invokeOnCompletion(
        onCancelling = true,
        invokeImmediately = true,
    ) { cause ->
        if (cause != null) cancel()
    }
    return suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isActive) return
                // Cancelling the owning job closes the socket. OkHttp can call
                // onFailure with that resulting SocketException before the
                // cancellable continuation has observed parent cancellation;
                // do not let that transport error replace cancellation.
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
    }
}


/**
 * Consume and close a response while preserving coroutine cancellation.
 *
 * OkHttp cancels an in-flight body read by closing its socket. Depending on
 * timing and platform, that read can surface as SocketException/IOException
 * rather than CancellationException. Translate it only when the owning job is
 * already cancelled; ordinary network IO failures remain ordinary IO failures.
 */
internal suspend fun <T> Call.useResponse(block: (Response) -> T): T {
    val context = currentCoroutineContext()
    return try {
        awaitResponse().use(block)
    } catch (e: IOException) {
        if (!context.isActive) {
            throw CancellationException("HTTP response read cancelled").also { it.initCause(e) }
        }
        throw e
    }
}
