package com.music.muse.download

import com.music.muse.data.OkHttpCallScope
import com.music.muse.data.useCancellableResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.io.ByteArrayOutputStream

class CancellableManifestRequestTest {

    @Test
    fun callRegisteredAfterScopeCancellationIsCancelledImmediately() {
        val scope = OkHttpCallScope()
        scope.cancel()
        val call = OkHttpClient().newCall(
            Request.Builder().url("http://localhost/late-call").build(),
        )

        scope.register(call)

        assertTrue("a call registered after cancellation must not start", call.isCanceled())
    }

    @Test
    fun blockingExtractorCallScopeCancelsOnlyRegisteredCalls() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val scope = OkHttpCallScope()
            val call = OkHttpClient.Builder()
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
                .newCall(Request.Builder().url(server.url("extractor")).build())
            scope.register(call)

            val request = launch(Dispatchers.IO) {
                runCatching { call.execute().use { it.body?.string() } }
            }
            val received = withContext(Dispatchers.IO) { server.takeRequest(2, TimeUnit.SECONDS) }
            assertTrue("the blocking extractor call should reach the server", received != null)

            scope.cancel()
            withTimeout(2_000) { request.join() }
            assertTrue("scope cancellation must cancel the registered OkHttp call", call.isCanceled())
        }
    }

    @Test
    fun sharedHttpBridgeCancelsTheUnderlyingCall() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val call = OkHttpClient.Builder()
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
                .newCall(Request.Builder().url(server.url("stream-probe")).build())

            val request = launch {
                withContext(Dispatchers.IO) {
                    call.useCancellableResponse { }
                }
            }
            val received = withContext(Dispatchers.IO) { server.takeRequest(2, TimeUnit.SECONDS) }
            assertTrue("the shared HTTP request should reach the server", received != null)
            request.cancel()
            withTimeout(2_000) { request.join() }
            assertTrue("cancelling the coroutine must cancel the OkHttp call", call.isCanceled())
        }
    }

    @Test
    fun cancellingAStalledManifestRequestCancelsTheUnderlyingCall() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val call = OkHttpClient.Builder()
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
                .newCall(Request.Builder().url(server.url("manifest.m3u8")).build())

            val request = launch {
                withContext(Dispatchers.IO) {
                    call.awaitResponse().use { }
                }
            }
            val received = withContext(Dispatchers.IO) { server.takeRequest(2, TimeUnit.SECONDS) }
            assertTrue("the stalled request should reach the server", received != null)
            request.cancelAndJoin()

            assertTrue("the OkHttp call should be cancelled with its coroutine", call.isCanceled())
        }
    }

    @Test
    fun cancellationDoesNotWaitForTheHttpReadTimeout() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val call = OkHttpClient.Builder()
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
                .newCall(Request.Builder().url(server.url("segment.m4s")).build())

            val request = launch {
                withContext(Dispatchers.IO) {
                    call.awaitResponse().use { }
                }
            }
            val received = withContext(Dispatchers.IO) { server.takeRequest(2, TimeUnit.SECONDS) }
            assertTrue("the stalled request should reach the server", received != null)
            var completionFailure: Throwable? = null
            request.invokeOnCompletion { completionFailure = it }
            request.cancel()
            withTimeout(2_000) { request.join() }
            assertTrue(call.isCanceled())
            assertTrue(
                "socket closure from cancelling the request must complete as cancellation, got $completionFailure",
                completionFailure is kotlinx.coroutines.CancellationException,
            )
        }
    }
    @Test
    fun cancellingDuringResponseBodyReadCancelsTheUnderlyingCall() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setBody("ab")
                    .throttleBody(1, 30, TimeUnit.SECONDS),
            )
            val call = OkHttpClient.Builder()
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
                .newCall(Request.Builder().url(server.url("slow-body.m4s")).build())
            val firstByteRead = CompletableDeferred<Unit>()
            val request = launch {
                withContext(Dispatchers.IO) {
                    call.useResponse { response ->
                        val source = requireNotNull(response.body).byteStream()
                        assertEquals('a'.code, source.read())
                        firstByteRead.complete(Unit)
                        source.read()
                    }
                }
            }
            val received = withContext(Dispatchers.IO) { server.takeRequest(2, TimeUnit.SECONDS) }
            assertTrue("the body request should reach the server", received != null)
            withTimeout(2_000) { firstByteRead.await() }
            request.cancel()
            withTimeout(2_000) { request.join() }

            assertTrue("cancelling the body read should cancel OkHttp", call.isCanceled())
        }
    }

    @Test
    fun cancellingADirectDownloadStopsAStalledRequestPromptly() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val request = launch {
                Downloader.fetchDirect(
                    server.url("audio.flac").toString(),
                    emptyMap(),
                    ByteArrayOutputStream(),
                ) { _, _ -> }
            }
            val received = withContext(Dispatchers.IO) { server.takeRequest(2, TimeUnit.SECONDS) }
            assertTrue("the direct download should reach the server", received != null)
            request.cancel()
            withTimeout(2_000) { request.join() }
        }
    }

}
