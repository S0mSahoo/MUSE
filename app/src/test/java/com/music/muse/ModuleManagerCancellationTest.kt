package com.music.muse

import com.music.muse.data.sources.module.ModuleManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class ModuleManagerCancellationTest {

    @Test
    fun cancellingAStalledModuleIndexFetchCancelsTheHttpCall() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val manager = ModuleManager()
            val request = launch {
                manager.fetchIndex(server.url("/index.json").toString())
            }
            val received = withContext(Dispatchers.IO) {
                server.takeRequest(2, TimeUnit.SECONDS)
            }
            assertNotNull("the module index request should reach the server", received)

            request.cancel()
            withTimeout(2_000) { request.join() }
            assertTrue("module index cancellation must propagate to the caller", request.isCancelled)
        }
    }
}
