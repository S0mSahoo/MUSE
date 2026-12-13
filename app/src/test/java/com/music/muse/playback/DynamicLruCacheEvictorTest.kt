package com.music.muse.playback

import androidx.media3.datasource.cache.Cache
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicLruCacheEvictorTest {

    @Test
    fun applyNowWaitsForSimpleCacheMonitor() {
        val cache = Proxy.newProxyInstance(
            Cache::class.java.classLoader,
            arrayOf(Cache::class.java),
        ) { _, _, _ -> null } as Cache
        val evictor = DynamicLruCacheEvictor(maxBytes = 1024L)
        val cacheLocked = CountDownLatch(1)
        val releaseCache = CountDownLatch(1)
        val applyFinished = CountDownLatch(1)

        val cacheOwner = Thread {
            synchronized(cache) {
                cacheLocked.countDown()
                releaseCache.await()
            }
        }
        cacheOwner.start()
        assertTrue("test thread did not acquire cache monitor", cacheLocked.await(1, TimeUnit.SECONDS))

        Thread {
            evictor.applyNow(cache)
            applyFinished.countDown()
        }.start()

        try {
            assertFalse(
                "applyNow must wait while SimpleCache owns its monitor",
                applyFinished.await(100, TimeUnit.MILLISECONDS),
            )
        } finally {
            releaseCache.countDown()
        }

        assertTrue("applyNow did not resume after the cache monitor was released", applyFinished.await(1, TimeUnit.SECONDS))
        cacheOwner.join(1_000)
    }
}
