package com.music.muse.playback.audio.bluetooth

/**
 * Pure Bluetooth codec telemetry mappings. These values describe Android's
 * codec configuration fields only; they do not infer a codec or realtime
 * bitrate from sample rate, bit depth, or a nominal quality mode.
 */
internal object BluetoothCodecMappings {
    fun mapCodecType(type: Int): String = when (type) {
        BluetoothAudioTracker.SOURCE_CODEC_TYPE_SBC -> "SBC"
        BluetoothAudioTracker.SOURCE_CODEC_TYPE_AAC -> "AAC"
        BluetoothAudioTracker.SOURCE_CODEC_TYPE_APTX -> "aptX"
        BluetoothAudioTracker.SOURCE_CODEC_TYPE_APTX_HD -> "aptX HD"
        BluetoothAudioTracker.SOURCE_CODEC_TYPE_LDAC -> "LDAC"
        BluetoothAudioTracker.SOURCE_CODEC_TYPE_LC3 -> "LC3"
        BluetoothAudioTracker.SOURCE_CODEC_TYPE_OPUS -> "Opus"
        else -> if (type > 6) "Vendor Codec ($type)" else "Unknown"
    }

    fun mapSampleRate(mask: Int): Int? = when {
        mask in setOf(44100, 48000, 88200, 96000, 176400, 192000) -> mask
        mask <= 0 || mask > 63 -> null
        (mask and (1 shl 5)) != 0 -> 192000
        (mask and (1 shl 4)) != 0 -> 176400
        (mask and (1 shl 3)) != 0 -> 96000
        (mask and (1 shl 2)) != 0 -> 88200
        (mask and (1 shl 1)) != 0 -> 48000
        (mask and (1 shl 0)) != 0 -> 44100
        else -> null
    }

    fun mapBitDepth(mask: Int): Int? = when {
        mask in setOf(16, 24, 32) -> mask
        mask <= 0 || mask > 7 -> null
        (mask and (1 shl 2)) != 0 -> 32
        (mask and (1 shl 1)) != 0 -> 24
        (mask and (1 shl 0)) != 0 -> 16
        else -> null
    }

    /**
     * AOSP LDAC values: 1000 HQ, 1001 Standard, 1002 Connection Priority,
     * and 1003 Adaptive Bitrate. These are nominal modes, not live bitrate.
     */
    fun parseLdacQualityMode(param1: Long): String? = when (param1) {
        1000L -> "High Quality (990 kbps nominal)"
        1001L -> "Standard (660 kbps nominal)"
        1002L -> "Connection Priority (330 kbps nominal)"
        1003L -> "Adaptive Bitrate (ABR)"
        else -> null
    }
}
