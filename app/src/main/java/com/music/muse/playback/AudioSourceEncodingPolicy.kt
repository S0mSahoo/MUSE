package com.music.muse.playback

/**
 * Chooses the source encoding reported for the current playback format.
 *
 * A known encoded input is more informative than the output format, which may
 * already have passed through the audio pipeline. Raw or absent input metadata
 * falls back to the output MIME type, then to the generic raw-audio label.
 */
internal fun resolveAudioSourceEncoding(
    inputMimeType: String?,
    outputMimeType: String?,
): String = if (inputMimeType != null && inputMimeType != "audio/raw") {
    inputMimeType
} else {
    outputMimeType ?: "audio/raw"
}
