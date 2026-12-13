package com.music.muse.download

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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.io.ByteArrayOutputStream

class CancellableManifestRequestTest {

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
            request.cancel()
            withTimeout(2_000) { request.join() }
            assertTrue(call.isCanceled())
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
