package com.music.muse

import com.music.muse.ui.player.runOptionalArtworkStage
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class OptionalArtworkStageTest {

    @Test
    fun successfulStageReturnsItsValue() = runBlocking {
        assertEquals("ready", runOptionalArtworkStage { "ready" })
    }

    @Test
    fun failedOptionalStageReturnsNullSoOtherArtworkCanContinue() = runBlocking {
        assertNull(runOptionalArtworkStage<String> { throw IOException("artwork cache unavailable") })
    }

    @Test
    fun cancellationStillPropagatesToTheOwningTransition() = runBlocking {
        val expected = CancellationException("transition replaced")
        val actual = try {
            runOptionalArtworkStage<String> { throw expected }
            null
        } catch (failure: CancellationException) {
            failure
        }
        assertSame(expected, actual)
    }
}
