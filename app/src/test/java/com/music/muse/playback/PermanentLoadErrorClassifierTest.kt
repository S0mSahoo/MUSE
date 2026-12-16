package com.music.muse.playback

import com.music.muse.data.innertube.StreamResolver
import java.io.IOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermanentLoadErrorClassifierTest {

    @Test
    fun recognizesPermanentResolverFailure() {
        assertTrue(PermanentLoadErrorClassifier.isPermanent(
            StreamResolver.PermanentlyUnplayableException("not available"),
        ))
    }

    @Test
    fun recognizesPermanentFailureThroughWrappedCauses() {
        val permanent = StreamResolver.PermanentlyUnplayableException("not available")
        val wrapped = IOException("media source failed", IOException("resolver failed", permanent))

        assertTrue(PermanentLoadErrorClassifier.isPermanent(wrapped))
    }

    @Test
    fun doesNotClassifyOrdinaryNetworkFailuresAsPermanent() {
        assertFalse(PermanentLoadErrorClassifier.isPermanent(IOException("connection reset")))
        assertFalse(PermanentLoadErrorClassifier.isPermanent(null))
    }

    @Test
    fun retainsTheExistingEightCauseInspectionBound() {
        var nested: Throwable = StreamResolver.PermanentlyUnplayableException("not available")
        repeat(8) { nested = IOException("wrapper", nested) }

        assertFalse(PermanentLoadErrorClassifier.isPermanent(nested))
    }
}
