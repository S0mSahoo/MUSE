package com.music.muse.playback.loopmix

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class LoopMixRendererLifecycleTest {

    @Test
    fun concurrentRenderDisarmReleaseAndCloseAreSafe() {
        assumeTrue("native LoopMix library is unavailable", LoopMixRenderer.available)

        val sampleRate = 48_000
        val samples = FloatArray(sampleRate * 2) { index ->
            sin(index * 0.03125).toFloat()
        }
        val renderer = LoopMixRenderer(sampleRate)
        renderer.setDeck(LoopMixRenderer.OUT, deck(samples, releaseAt = 1e18))
        renderer.setDeck(LoopMixRenderer.IN, deck(samples, releaseAt = 48_000.0))
        renderer.prepare()

        val port = LoopMixPort()
        port.armOutgoing(
            LoopMixPort.OutArm(
                renderer = renderer,
                takeoverUs = 0L,
                sampleRate = sampleRate,
                firstFrame = renderer.firstFrame(),
            ),
        )

        val running = AtomicBoolean(true)
        val firstRender = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        val output = FloatArray(4_096 * 2)
        val worker = Thread {
            try {
                var frame = renderer.firstFrame()
                while (running.get()) {
                    val arm = port.outArm ?: break
                    arm.renderer.render(frame, output, 0, 4_096)
                    frame += 4_096
                    firstRender.countDown()
                }
            } catch (problem: Throwable) {
                failure.set(problem)
            }
        }.apply { name = "LoopMix-lifecycle-render-test" }

        worker.start()
        assertTrue("render thread did not enter the native renderer", firstRender.await(5, TimeUnit.SECONDS))

        // Fade/release updates share the renderer with the audio thread; disarm
        // prevents new sink-side use, and close must wait for any leased JNI call.
        renderer.setFadeOut(LoopMixRenderer.IN, 1.75)
        port.disarm()
        renderer.close()
        renderer.close() // close remains idempotent
        running.set(false)
        worker.join(5_000)

        assertFalse("render thread did not stop after disarm/close", worker.isAlive)
        assertNull("concurrent native lifecycle call failed", failure.get())

        // A stale wrapper call after close must overwrite the reusable sink
        // buffer with silence rather than replaying the previous callback's PCM.
        output.fill(1f)
        renderer.render(0L, output, 0, 4_096)
        assertTrue("retired renderer must not leave stale samples in the sink buffer", output.all { it == 0f })
    }

    @Test
    fun oversizedRenderBlockProducesSilence() {
        assumeTrue("native LoopMix library is unavailable", LoopMixRenderer.available)

        val sampleRate = 48_000
        val samples = FloatArray(sampleRate * 2) { index -> sin(index * 0.03125).toFloat() }
        val renderer = LoopMixRenderer(sampleRate)
        try {
            renderer.setDeck(LoopMixRenderer.OUT, deck(samples, releaseAt = 1e18))
            renderer.prepare()

            val oversized = FloatArray((4_096 + 1) * 2) { 1f }
            renderer.render(0L, oversized, 0, 4_096 + 1)

            assertTrue("unsupported oversized blocks must not replay old PCM", oversized.all { it == 0f })
        } finally {
            renderer.close()
        }
    }

    private fun deck(samples: FloatArray, releaseAt: Double) = LoopMixRenderer.DeckSetup(
        left = samples,
        right = samples,
        regionStart = 0.0,
        loopStart = 0L,
        loopEnd = 48_000L,
        releaseAt = releaseAt,
        knotFrames = doubleArrayOf(0.0, 48_000.0),
        knotPositions = doubleArrayOf(0.0, 48_000.0),
        runOn = true,
        stopAt = 4.0,
        preroll = 0.0,
        level = 1f,
    )
}
