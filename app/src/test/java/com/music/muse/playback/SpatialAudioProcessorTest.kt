package com.music.muse.playback

import com.music.muse.playback.audio.AudioBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialAudioProcessorTest {
    @Test
    fun `headphones use stateless stereo widening without interaural delay`() {
        val processor = SpatialAudioProcessor().apply {
            configure(48_000, 2)
            enabled = true
            outputMode = SpatialAudioProcessor.OutputMode.HEADPHONES
        }
        val block = AudioBlock(channelCount = 2, capacityFrames = 2).apply {
            reset(2)
            samples[0] = 1f
            samples[1] = 0f
            samples[2] = 0f
            samples[3] = 1f
        }

        processor.process(block)

        assertTrue(processor.isProcessingEnabled)
        assertEquals(1.012f, block.samples[0], 0.0001f)
        assertEquals(-0.092f, block.samples[1], 0.0001f)
        assertEquals(-0.092f, block.samples[2], 0.0001f)
        assertEquals(1.012f, block.samples[3], 0.0001f)
    }

    @Test
    fun `external speakers retain a gentler stereo width`() {
        val processor = SpatialAudioProcessor().apply {
            configure(48_000, 2)
            enabled = true
            outputMode = SpatialAudioProcessor.OutputMode.EXTERNAL_SPEAKERS
        }
        val block = AudioBlock(channelCount = 2, capacityFrames = 1).apply {
            reset(1)
            samples[0] = 1f
            samples[1] = 0f
        }

        processor.process(block)

        assertTrue(processor.isProcessingEnabled)
        assertEquals(1.0192f, block.samples[0], 0.0001f)
        assertEquals(-0.0392f, block.samples[1], 0.0001f)
    }

    @Test
    fun `mono output and non stereo blocks remain untouched`() {
        val processor = SpatialAudioProcessor().apply {
            configure(48_000, 1)
            enabled = true
            outputMode = SpatialAudioProcessor.OutputMode.MONO_SPEAKER
        }
        val block = AudioBlock(channelCount = 1, capacityFrames = 1).apply {
            reset(1)
            samples[0] = 0.75f
        }

        processor.process(block)

        assertFalse(processor.isProcessingEnabled)
        assertEquals(0.75f, block.samples[0], 0f)
    }

    @Test
    fun `disabled processing leaves stereo samples unchanged`() {
        val processor = SpatialAudioProcessor().apply {
            configure(48_000, 2)
            enabled = false
        }
        val block = AudioBlock(channelCount = 2, capacityFrames = 1).apply {
            reset(1)
            samples[0] = 0.75f
            samples[1] = -0.25f
        }

        processor.process(block)

        assertEquals(0.75f, block.samples[0], 0f)
        assertEquals(-0.25f, block.samples[1], 0f)
    }
}
