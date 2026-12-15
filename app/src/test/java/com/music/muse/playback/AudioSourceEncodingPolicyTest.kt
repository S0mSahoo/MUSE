package com.music.muse.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioSourceEncodingPolicyTest {

    @Test
    fun encodedInputFormatTakesPrecedenceOverOutputFormat() {
        assertEquals(
            "audio/flac",
            resolveAudioSourceEncoding(inputMimeType = "audio/flac", outputMimeType = "audio/raw"),
        )
    }

    @Test
    fun rawInputFormatFallsBackToTheOutputFormat() {
        assertEquals(
            "audio/pcm",
            resolveAudioSourceEncoding(inputMimeType = "audio/raw", outputMimeType = "audio/pcm"),
        )
    }

    @Test
    fun absentInputFormatUsesTheOutputFormat() {
        assertEquals(
            "audio/opus",
            resolveAudioSourceEncoding(inputMimeType = null, outputMimeType = "audio/opus"),
        )
    }

    @Test
    fun absentInputAndOutputFormatsUseTheRawAudioFallback() {
        assertEquals(
            "audio/raw",
            resolveAudioSourceEncoding(inputMimeType = null, outputMimeType = null),
        )
    }
}
