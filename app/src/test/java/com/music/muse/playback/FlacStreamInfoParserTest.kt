package com.music.muse.playback

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FlacStreamInfoParserTest {

    @Test
    fun parsesMarkerAndMetadataHeader() {
        assertEquals(EXPECTED, FlacStreamInfoParser.parse(MimeTypes.AUDIO_FLAC, listOf(streamInfo(prefix = byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(), 0, 0, 0, 34)))))
    }

    @Test
    fun parsesMarkerAndBareBody() {
        assertEquals(EXPECTED, FlacStreamInfoParser.parse(MimeTypes.AUDIO_FLAC, listOf(streamInfo(prefix = "fLaC".encodeToByteArray()))))
    }

    @Test
    fun parsesBareMetadataHeaderAndBody() {
        assertEquals(EXPECTED, FlacStreamInfoParser.parse(MimeTypes.AUDIO_FLAC, listOf(streamInfo(prefix = byteArrayOf(0, 0, 0, 34)))))
    }

    @Test
    fun parsesBareBody() {
        assertEquals(EXPECTED, FlacStreamInfoParser.parse(MimeTypes.AUDIO_FLAC, listOf(streamInfo())))
    }

    @Test
    fun rejectsNonFlacFormatsAndMissingInitializationData() {
        assertNull(FlacStreamInfoParser.parse(MimeTypes.AUDIO_AAC, listOf(streamInfo())))
        assertNull(FlacStreamInfoParser.parse(MimeTypes.AUDIO_FLAC, emptyList()))
    }

    @Test
    fun rejectsTruncatedStreamInfo() {
        assertNull(FlacStreamInfoParser.parse(MimeTypes.AUDIO_FLAC, listOf(byteArrayOf(0, 0, 0, 34, 1, 2, 3))))
    }

    @Test
    fun rejectsZeroSampleRate() {
        val bytes = streamInfo().also {
            it[10] = 0
            it[11] = 0
            it[12] = 0
        }
        assertNull(FlacStreamInfoParser.parse(MimeTypes.AUDIO_FLAC, listOf(bytes)))
    }

    private fun streamInfo(prefix: ByteArray = byteArrayOf()): ByteArray {
        val body = ByteArray(34)
        // 44,100 Hz, 2 channels, 16-bit samples.
        body[10] = 0x0A
        body[11] = 0xC4.toByte()
        body[12] = 0x42
        body[13] = 0xF0.toByte()
        return prefix + body
    }

    private companion object {
        val EXPECTED = FlacStreamInfo(sampleRateHz = 44_100, channels = 2, bitDepth = 16)
    }
}
