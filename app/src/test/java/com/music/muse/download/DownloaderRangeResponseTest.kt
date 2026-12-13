package com.music.muse.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DownloaderRangeResponseTest {

    @Test
    fun acceptsTheExactRequestedRangeAndRepresentationLength() {
        assertEquals(
            1_000L,
            Downloader.validateRangeResponse(
                statusCode = 206,
                contentRange = "bytes 200-299/1000",
                requestedStart = 200,
                requestedLength = 100,
                expectedTotal = 1_000,
            ),
        )
    }

    @Test
    fun rejectsA200ResponseWhenTheServerIgnoresRange() {
        assertThrows(IllegalStateException::class.java) {
            Downloader.validateRangeResponse(
                statusCode = 200,
                contentRange = null,
                requestedStart = 200,
                requestedLength = 100,
                expectedTotal = 1_000,
            )
        }
    }

    @Test
    fun rejectsAResponseStartingAtTheWrongOffset() {
        assertThrows(IllegalStateException::class.java) {
            Downloader.validateRangeResponse(
                statusCode = 206,
                contentRange = "bytes 0-99/1000",
                requestedStart = 200,
                requestedLength = 100,
                expectedTotal = 1_000,
            )
        }
    }

    @Test
    fun rejectsAResponseWhoseRepresentationLengthChanged() {
        assertThrows(IllegalStateException::class.java) {
            Downloader.validateRangeResponse(
                statusCode = 206,
                contentRange = "bytes 200-299/1200",
                requestedStart = 200,
                requestedLength = 100,
                expectedTotal = 1_000,
            )
        }
    }

    @Test
    fun rejectsAnIncompleteRangeEvenWhenTheOffsetIsCorrect() {
        assertThrows(IllegalStateException::class.java) {
            Downloader.validateRangeResponse(
                statusCode = 206,
                contentRange = "bytes 200-249/1000",
                requestedStart = 200,
                requestedLength = 100,
                expectedTotal = 1_000,
            )
        }
    }
}
