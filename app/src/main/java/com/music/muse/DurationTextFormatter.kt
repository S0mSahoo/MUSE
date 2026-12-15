package com.music.muse

import java.util.Locale

/**
 * Formats a playback duration in the M:SS / H:MM:SS shape accepted by
 * [com.music.muse.data.model.Song.durationMillis].
 *
 * Durations are floored to whole seconds, matching the player and row
 * duration semantics. Negative or unavailable values render as zero.
 */
internal fun formatDurationText(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1_000L
    val totalMinutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L

    return if (totalMinutes >= 60L) {
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
    } else {
        "%d:%02d".format(Locale.ROOT, totalMinutes, seconds)
    }
}
