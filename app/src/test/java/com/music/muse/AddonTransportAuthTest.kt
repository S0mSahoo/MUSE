package com.music.muse

import com.music.muse.data.Http
import com.music.muse.data.sources.SourceStream
import com.music.muse.data.sources.StreamLengthProbe
import com.music.muse.data.sources.addon.AddonClient
import com.music.muse.data.sources.module.ModuleManager
import com.music.muse.data.webdav.WebDavAuth
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonTransportAuthTest {

    @Test
    fun downloadAndAddonTrafficHaveIndependentDispatchersButShareConnections() {
        assertNotSame(Http.transportClient.dispatcher, Http.downloadClient.dispatcher)
        assertSame(Http.transportClient.connectionPool, Http.downloadClient.connectionPool)
        assertNotSame(Http.transportClient.dispatcher, AddonClient.client.dispatcher)
        assertSame(Http.transportClient.connectionPool, AddonClient.client.connectionPool)
        assertNotSame(Http.transportClient.dispatcher, Http.moduleClient.dispatcher)
        assertSame(Http.transportClient.connectionPool, Http.moduleClient.connectionPool)
        assertEquals(8, Http.moduleClient.dispatcher.maxRequests)
        assertEquals(4, Http.moduleClient.dispatcher.maxRequestsPerHost)
        assertEquals(45_000, Http.moduleClient.callTimeoutMillis)
        assertEquals(4, Http.downloadClient.dispatcher.maxRequests)
        assertEquals(4, Http.downloadClient.dispatcher.maxRequestsPerHost)
        assertEquals(16, AddonClient.client.dispatcher.maxRequests)
        assertEquals(4, AddonClient.client.dispatcher.maxRequestsPerHost)
    }

    @Test
    fun canvasProviderTransportHasItsOwnBoundedDispatcher() {
        assertNotSame(Http.transportClient.dispatcher, Http.canvasClient.dispatcher)
        assertSame(Http.transportClient.connectionPool, Http.canvasClient.connectionPool)
        assertEquals(8, Http.canvasClient.dispatcher.maxRequests)
        assertEquals(4, Http.canvasClient.dispatcher.maxRequestsPerHost)
        assertEquals(20_000, Http.canvasClient.callTimeoutMillis)
    }

    @Test
    fun webDavControlPlaneHasAnIsolatedBoundedDispatcher() {
        assertNotSame(Http.client.dispatcher, Http.webDavClient.dispatcher)
        assertSame(Http.client.connectionPool, Http.webDavClient.connectionPool)
        assertEquals(8, Http.webDavClient.dispatcher.maxRequests)
        assertEquals(4, Http.webDavClient.dispatcher.maxRequestsPerHost)
        assertEquals(60_000, Http.webDavClient.writeTimeoutMillis)
        assertEquals(300_000, Http.webDavClient.callTimeoutMillis)
    }

    @Test
    fun addonRequestsDoNotInheritWebDavCredentials() {
        val server = MockWebServer().apply { start() }
        WebDavAuth.update(server.url("/").host, "Basic dXNlcjpwYXNz")
        try {
            server.enqueue(MockResponse().setBody("{}"))
            AddonClient.client
                .newCall(Request.Builder().url(server.url("/manifest.json")).build())
                .execute()
                .use { assertEquals(200, it.code) }
            assertNull(
                "an addon endpoint must not receive the saved WebDAV Authorization header",
                server.takeRequest().getHeader("Authorization"),
            )

            server.enqueue(MockResponse().setBody("{}"))
            Http.canvasClient
                .newCall(Request.Builder().url(server.url("/canvas")).build())
                .execute()
                .use { assertEquals(200, it.code) }
            assertNull(
                "a canvas provider must not receive the saved WebDAV Authorization header",
                server.takeRequest().getHeader("Authorization"),
            )

            server.enqueue(MockResponse().setBody("{}"))
            Http.webDavClient
                .newCall(Request.Builder().url(server.url("/webdav")).build())
                .execute()
                .use { assertEquals(200, it.code) }
            assertEquals(
                "the WebDAV client must still authenticate its own host",
                "Basic dXNlcjpwYXNz",
                server.takeRequest().getHeader("Authorization"),
            )
        } finally {
            WebDavAuth.update(null, null)
            server.shutdown()
        }
    }

    @Test
    fun moduleIndexRequestsDoNotInheritWebDavCredentials() = runBlocking {
        val server = MockWebServer().apply { start() }
        WebDavAuth.update(server.url("/").host, "Basic dXNlcjpwYXNz")
        try {
            server.enqueue(MockResponse().setBody("""{"category:music":[]}"""))
            val result = ModuleManager().fetchIndex(server.url("/index.json").toString())
            assertTrue(result.isSuccess)
            assertNull(
                "a module index must not receive the saved WebDAV Authorization header",
                server.takeRequest().getHeader("Authorization"),
            )
        } finally {
            WebDavAuth.update(null, null)
            server.shutdown()
        }
    }

    @Test
    fun addonStreamProbeDoesNotInheritWebDavCredentials() = runBlocking {
        val server = MockWebServer().apply { start() }
        WebDavAuth.update(server.url("/").host, "Basic dXNlcjpwYXNz")
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes 0-0/12345"),
            )
            val bytes = StreamLengthProbe.bytesOf(SourceStream(server.url("/stream").toString()))
            assertEquals(12345L, bytes)
            assertNull(
                "an addon stream probe must not receive the saved WebDAV Authorization header",
                server.takeRequest().getHeader("Authorization"),
            )
        } finally {
            WebDavAuth.update(null, null)
            server.shutdown()
        }
    }
}
