package com.music.muse

import com.music.muse.data.model.Song
import com.music.muse.data.model.durationMillis
import org.junit.Assert.assertEquals
import org.junit.Test

class DurationTextFormatterTest {

    @Test
    fun formatsMinuteAndSecondDurations() {
        assertEquals("0:00", formatDurationText(0L))
        assertEquals("0:59", formatDurationText(59_999L))
        assertEquals("1:00", formatDurationText(60_000L))
        assertEquals("59:59", formatDurationText(3_599_999L))
    }

    @Test
    fun formatsDurationsOfOneHourOrMoreWithAnHourField() {
        assertEquals("1:00:00", formatDurationText(3_600_000L))
        assertEquals("1:02:33", formatDurationText(3_753_000L))
        assertEquals("12:00:01", formatDurationText(43_201_000L))
    }

    @Test
    fun durationTextRoundTripsThroughSongDurationParser() {
        val durationMs = 3_753_000L
        val song = Song(
            videoId = "duration-test",
            title = "Long mix",
            artist = "MUSE",
            thumbnailUrl = null,
            durationText = formatDurationText(durationMs),
        )

        assertEquals(durationMs, song.durationMillis())
    }

    @Test
    fun negativeDurationsRenderAsZero() {
        assertEquals("0:00", formatDurationText(-1L))
    }
}
