package com.music.muse.playback

import androidx.media3.common.MimeTypes

/**
 * The sample rate, channel count and bit depth stated by a FLAC STREAMINFO block.
 *
 * Kept independent of PlaybackService so the container/header parsing can be
 * tested without constructing a player or entering the playback lifecycle.
 */
internal data class FlacStreamInfo(
    val sampleRateHz: Int,
    val channels: Int,
    val bitDepth: Int,
)

/** Parses the STREAMINFO metadata block carried in a FLAC format's initialization data. */
internal object FlacStreamInfoParser {
    private const val STREAM_INFO_BYTES = 34

    fun parse(sampleMimeType: String?, initializationData: List<ByteArray>): FlacStreamInfo? {
        if (sampleMimeType != MimeTypes.AUDIO_FLAC) return null
        val data = initializationData.firstOrNull() ?: return null

        fun byteAt(index: Int) = data[index].toInt() and 0xFF
        fun headerAt(index: Int) = data.size > index + 3 &&
            (byteAt(index) and 0x7F) == 0 &&
            byteAt(index + 1) == 0 &&
            byteAt(index + 2) == 0 &&
            byteAt(index + 3) == STREAM_INFO_BYTES

        // Media3 can supply the marker plus metadata header, marker plus bare
        // body, a bare metadata header, or the bare STREAMINFO body.
        val bodyOffset = when {
            data.size >= 4 && String(data, 0, 4, Charsets.US_ASCII) == "fLaC" ->
                if (headerAt(4)) 8 else 4
            headerAt(0) -> 4
            else -> 0
        }
        if (data.size < bodyOffset + STREAM_INFO_BYTES) return null

        fun at(index: Int) = byteAt(bodyOffset + index)

        // Ten bytes of block/frame sizes precede the packed 20-bit sample
        // rate, 3-bit channel count and 5-bit sample depth. The latter two
        // values are stored one less than their actual values.
        val sampleRate = (at(10) shl 12) or (at(11) shl 4) or (at(12) shr 4)
        val channels = ((at(12) shr 1) and 0x07) + 1
        val bitDepth = (((at(12) and 0x01) shl 4) or (at(13) shr 4)) + 1

        return FlacStreamInfo(sampleRate, channels, bitDepth).takeIf { sampleRate > 0 }
    }
}
