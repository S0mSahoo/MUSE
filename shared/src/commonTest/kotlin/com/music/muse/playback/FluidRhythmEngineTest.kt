package com.music.muse.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FluidRhythmEngineTest {
    @Test
    fun consumesLoudestWindowOnlyWhenItsAudioIsDue() {
        FluidRhythmFeed.setEnabled(true)
        FluidRhythmEngine.reset()
        FluidRhythmFeed.enqueue(
            listOf(
                FluidRhythmEvent(dueAtNanos = 200L, level = 0.4f),
                FluidRhythmEvent(dueAtNanos = 300L, level = 0.9f),
            ),
        )
        val beforeDue = FluidRhythmEngine.tick(0.033f, true, nowNanos = 199L)
        assertEquals(0f, beforeDue)
        val atFirstDue = FluidRhythmEngine.tick(0.033f, true, nowNanos = 250L)
        assertTrue(atFirstDue > 0f)
        val afterAllDue = FluidRhythmEngine.tick(0.033f, true, nowNanos = 350L)
        assertTrue(afterAllDue > atFirstDue)
        FluidRhythmFeed.setEnabled(false)
        FluidRhythmEngine.reset()
    }

    @Test
    fun pauseClearsQueuedEventsAndReleasesEnvelope() {
        FluidRhythmFeed.setEnabled(true)
        FluidRhythmEngine.reset()
        FluidRhythmFeed.enqueue(listOf(FluidRhythmEvent(dueAtNanos = 100L, level = 1f)))
        val playing = FluidRhythmEngine.tick(0.033f, true, nowNanos = 100L)
        assertTrue(playing > 0f)
        FluidRhythmFeed.enqueue(listOf(FluidRhythmEvent(dueAtNanos = 101L, level = 1f)))
        val paused = FluidRhythmEngine.tick(0.033f, false, nowNanos = 101L)
        assertTrue(paused < playing)
        assertEquals(null, FluidRhythmFeed.consumeDue(10_000L))
        FluidRhythmFeed.setEnabled(false)
        FluidRhythmEngine.reset()
    }

    @Test
    fun resetClearsTheEnvelopeAndPendingEvents() {
        FluidRhythmFeed.setEnabled(true)
        FluidRhythmFeed.enqueue(listOf(FluidRhythmEvent(dueAtNanos = 0L, level = 1f)))
        FluidRhythmEngine.tick(0.033f, true, nowNanos = 0L)
        FluidRhythmEngine.reset()
        assertEquals(0f, FluidRhythmEngine.currentRhythmValue)
        assertEquals(null, FluidRhythmFeed.consumeDue(Long.MAX_VALUE))
        FluidRhythmFeed.setEnabled(false)
    }

    @Test
    fun analyzerDetectsBassKickAndSchedulesItForAudibleTime() {
        val analyzer = FluidRhythmAnalyzer()
        val rate = 48_000
        val frames = 4_800
        val samples = FloatArray(frames) { index ->
            (0.8 * kotlin.math.sin(2.0 * kotlin.math.PI * 60.0 * index / rate)).toFloat()
        }
        val events = analyzer.analyze(
            samples = samples,
            frameCount = frames,
            channelCount = 1,
            sampleRateHz = rate,
            presentationTimeUs = 1_000_000L,
            audiblePositionUs = 0L,
            playbackSpeed = 2f,
            nowNanos = 5_000_000_000L,
        )
        val kick = events.firstOrNull { it.isKick } ?: error("Expected a detected bass kick")
        assertTrue(kick.isSharpTransient)
        assertTrue(kick.dueAtNanos >= 5_000_000_000L)
        assertTrue(kick.dueAtNanos <= 5_600_000_000L)
    }

    @Test
    fun analyzerDetectsMidrangeAccents() {
        val analyzer = FluidRhythmAnalyzer()
        val rate = 48_000
        val frames = 4_800
        val samples = FloatArray(frames) { index ->
            (0.65 * kotlin.math.sin(2.0 * kotlin.math.PI * 1_100.0 * index / rate)).toFloat()
        }
        val events = analyzer.analyze(
            samples = samples,
            frameCount = frames,
            channelCount = 1,
            sampleRateHz = rate,
            presentationTimeUs = 2_000_000L,
            audiblePositionUs = 1_000_000L,
            playbackSpeed = 1f,
            nowNanos = 7_000_000_000L,
        )
        val accent = events.firstOrNull { it.isAccent } ?: error("Expected a midrange transient")
        assertTrue(accent.midEnergy > 0f)
        assertTrue(accent.level > 0f)
    }

    @Test
    fun silenceDoesNotCreateKickOrAccentTriggers() {
        val analyzer = FluidRhythmAnalyzer()
        val rate = 48_000
        val frames = 4_800
        val events = analyzer.analyze(
            samples = FloatArray(frames),
            frameCount = frames,
            channelCount = 1,
            sampleRateHz = rate,
            presentationTimeUs = 1_000_000L,
            audiblePositionUs = 0L,
            playbackSpeed = 1f,
            nowNanos = 5_000_000_000L,
        )
        assertTrue(events.none { it.isKick || it.isAccent || it.level > 0f })
    }

    @Test
    fun analyzerDoesNotEmitForUnusableTiming() {
        val analyzer = FluidRhythmAnalyzer()
        val rate = 48_000
        val frames = 4_800
        val samples = FloatArray(frames) { index ->
            (0.8 * kotlin.math.sin(2.0 * kotlin.math.PI * 60.0 * index / rate)).toFloat()
        }
        val events = analyzer.analyze(
            samples = samples,
            frameCount = frames,
            channelCount = 1,
            sampleRateHz = rate,
            presentationTimeUs = 10_000_000L,
            audiblePositionUs = 0L,
            playbackSpeed = 1f,
            nowNanos = 1_000_000L,
        )
        assertTrue(events.isEmpty())
    }
    @Test
    fun analyzerPreservesDecimationAcrossOddSizedPcmBlocks() {
        val rate = 48_000
        val frames = 4_800
        val samples = FloatArray(frames) { index ->
            (0.8 * kotlin.math.sin(2.0 * kotlin.math.PI * 60.0 * index / rate)).toFloat()
        }
        val whole = FluidRhythmAnalyzer().analyze(
            samples = samples,
            frameCount = frames,
            channelCount = 1,
            sampleRateHz = rate,
            presentationTimeUs = 1_000_000L,
            audiblePositionUs = 0L,
            playbackSpeed = 1f,
            nowNanos = 5_000_000_000L,
        )

        val chunkedAnalyzer = FluidRhythmAnalyzer()
        val chunked = mutableListOf<FluidRhythmEvent>()
        var offset = 0
        while (offset < frames) {
            val count = minOf(101, frames - offset)
            chunked += chunkedAnalyzer.analyze(
                samples = samples.copyOfRange(offset, offset + count),
                frameCount = count,
                channelCount = 1,
                sampleRateHz = rate,
                presentationTimeUs = 1_000_000L + offset.toLong() * 1_000_000L / rate,
                audiblePositionUs = 0L,
                playbackSpeed = 1f,
                nowNanos = 5_000_000_000L,
            )
            offset += count
        }

        assertEquals(whole, chunked)
    }

    @Test
    fun analyzerKeepsWarmingWhenAudiblePositionIsUnavailable() {
        val analyzer = FluidRhythmAnalyzer()
        val rate = 48_000
        val frames = 4_800
        val samples = FloatArray(frames) { index ->
            (0.8 * kotlin.math.sin(2.0 * kotlin.math.PI * 60.0 * index / rate)).toFloat()
        }
        val untimed = analyzer.analyze(
            samples = samples,
            frameCount = frames,
            channelCount = 1,
            sampleRateHz = rate,
            presentationTimeUs = 1_000_000L,
            audiblePositionUs = Long.MIN_VALUE,
            playbackSpeed = 1f,
            nowNanos = 5_000_000_000L,
        )
        assertTrue(untimed.isEmpty())

        val timed = analyzer.analyze(
            samples = samples,
            frameCount = frames,
            channelCount = 1,
            sampleRateHz = rate,
            presentationTimeUs = 1_100_000L,
            audiblePositionUs = 1_100_000L,
            playbackSpeed = 1f,
            nowNanos = 5_100_000_000L,
        )
        assertTrue(timed.isNotEmpty(), "The analyser should retain its warmed filters and envelopes")
    }

}
