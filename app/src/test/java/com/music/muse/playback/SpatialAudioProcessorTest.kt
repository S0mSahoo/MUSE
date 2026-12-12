package com.music.muse.playback

import com.music.muse.playback.audio.AudioBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialAudioProcessorTest {
    @Test
    fun `headphones use MUSE stereo enhancement without native binaural rendering`() {
        val processor = SpatialAudioProcessor().apply {
            configure(48_000, 2)
            enabled = true
            outputMode = SpatialAudioProcessor.OutputMode.HEADPHONES
        }
        val block = AudioBlock(channelCount = 2, capacityFrames = 1).apply {
            reset(1)
            samples[0] = 1f
            samples[1] = 0f
        }

        processor.process(block)

        assertTrue(processor.isProcessingEnabled)
        assertEquals(1.435f, block.samples[0], 0.0001f)
        assertEquals(-0.615f, block.samples[1], 0.0001f)
    }

    @Test
    fun `external speakers retain their MUSE route tuning`() {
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
        assertEquals(1.0246f, block.samples[0], 0.0001f)
        assertEquals(-0.0846f, block.samples[1], 0.0001f)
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
}
