package com.music.muse.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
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

class AppUpdateCheckerCancellationTest {

    @Test
    fun cancellingWhileWaitingForResponseCancelsTheOkHttpCall() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        server.start()
        try {
            val call = OkHttpClient().newCall(Request.Builder().url(server.url("/release")).build())
            val request = launch(Dispatchers.IO) {
                call.useCancellableResponse { response -> response.body.string() }
            }

            withContext(Dispatchers.IO) {
                server.takeRequest(5, TimeUnit.SECONDS)
            }
            request.cancelAndJoin()

            assertTrue(call.isCanceled())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun cancellingWhileReadingResponseBodyCancelsTheOkHttpCall() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setBody("0123456789")
                .throttleBody(1, 1, TimeUnit.SECONDS),
        )
        server.start()
        try {
            val call = OkHttpClient().newCall(Request.Builder().url(server.url("/release")).build())
            val responseBlockEntered = CompletableDeferred<Unit>()
            val request = launch(Dispatchers.IO) {
                call.useCancellableResponse { response ->
                    responseBlockEntered.complete(Unit)
                    response.body.string()
                }
            }

            withTimeout(5_000) { responseBlockEntered.await() }
            delay(100)
            request.cancelAndJoin()

            assertTrue(call.isCanceled())
        } finally {
            server.shutdown()
        }
    }
}
