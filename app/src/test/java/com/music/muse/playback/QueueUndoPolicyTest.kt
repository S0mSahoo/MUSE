package com.music.muse.playback

import androidx.media3.common.MediaItem
import com.music.muse.data.model.QueueEntryIdentity
import com.music.muse.data.model.QueueTier
import com.music.muse.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueUndoPolicyTest {

    private fun item(
        mediaId: String,
        entryId: String? = null,
        tier: QueueTier = QueueTier.USER_QUEUE,
        canonicalIndex: Int? = null,
        cycleId: Long? = null,
    ): MediaItem = QueueShuffle.withQueueMetadata(
        Song(
            videoId = mediaId,
            title = mediaId,
            artist = "",
            thumbnailUrl = null,
            queueTier = tier,
            queueEntryId = entryId,
        ).toMediaItem(),
        newEntryId = entryId,
        newCanonicalIndex = canonicalIndex,
        newTier = tier,
        newContextCycleId = cycleId,
    )

    @Test
    fun resolvesDuplicateMediaIdsByEntryIdentity() {
        val items = listOf(item("same", "entry-a"), item("same", "entry-b"), item("other", "entry-c"))
        val indices = QueueUndoPolicy.resolveEntryIndices(
            items,
            currentIndex = 0,
            identities = listOf(QueueEntryIdentity("same", "entry-b", 0)),
            window = null,
        )
        assertEquals(listOf(1), indices)
    }

    @Test
    fun resolvesOccurrenceAmongRowsWithoutEntryIds() {
        val items = listOf(item("same"), item("other"), item("same"))
        val indices = QueueUndoPolicy.resolveEntryIndices(
            items,
            currentIndex = 0,
            identities = listOf(QueueEntryIdentity("same", null, 1)),
            window = null,
        )
        assertEquals(listOf(2), indices)
    }

    @Test
    fun ignoresInvalidAndRepeatedRequestsAndReturnsQueueOrder() {
        val items = listOf(item("a", "a"), item("b", "b"), item("c", "c"))
        val a = QueueEntryIdentity("a", "a", 0)
        val c = QueueEntryIdentity("c", "c", 0)
        val indices = QueueUndoPolicy.resolveEntryIndices(
            items,
            currentIndex = 0,
            identities = listOf(c, a, a, QueueEntryIdentity("missing", null, 0), QueueEntryIdentity("b", "b", 3)),
            window = null,
        )
        assertEquals(listOf(0, 2), indices)
    }

    @Test
    fun contextRowsRequireAValidUpcomingWindowOccurrence() {
        val items = listOf(
            item("current", "current", QueueTier.CONTEXT, canonicalIndex = 0, cycleId = 0L),
            item("next", "next", QueueTier.CONTEXT, canonicalIndex = 1, cycleId = 0L),
        )
        val window = QueueWindow.startAt(canonicalSize = 3, canonicalIndex = 0)
        val indices = QueueUndoPolicy.resolveEntryIndices(
            items,
            currentIndex = 0,
            identities = listOf(QueueEntryIdentity("next", "next", 0)),
            window = window,
        )
        assertEquals(listOf(1), indices)
        assertTrue(window.snapshot().excludedEntries.contains(QueueWindowEntry(1, 0L)))
    }

    @Test
    fun contextRowsAreRejectedWithoutWindowOrOccurrenceMetadata() {
        val noWindow = listOf(item("next", "next", QueueTier.CONTEXT, canonicalIndex = 1, cycleId = 0L))
        assertTrue(
            QueueUndoPolicy.resolveEntryIndices(
                noWindow, 0, listOf(QueueEntryIdentity("next", "next", 0)), null,
            ).isEmpty(),
        )
        val noMetadata = listOf(item("next", "next", QueueTier.CONTEXT))
        val window = QueueWindow.startAt(canonicalSize = 3, canonicalIndex = 0)
        assertTrue(
            QueueUndoPolicy.resolveEntryIndices(
                noMetadata, 0, listOf(QueueEntryIdentity("next", "next", 0)), window,
            ).isEmpty(),
        )
    }

    @Test
    fun subsequenceRequiresTheSameItemInstancesInTheSameOrder() {
        val a = item("a", "a")
        val b = item("b", "b")
        val c = item("c", "c")
        assertTrue(QueueUndoPolicy.isSubsequence(listOf(a, c), listOf(a, b, c)))
        assertFalse(QueueUndoPolicy.isSubsequence(listOf(c, a), listOf(a, b, c)))
        assertFalse(QueueUndoPolicy.isSubsequence(listOf(item("a", "a")), listOf(a)))
    }
}
