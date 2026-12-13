package com.music.muse.download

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
internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) continuation.resume(response) else response.close()
        }
    })
}
