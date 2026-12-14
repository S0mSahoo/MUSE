package com.music.muse.playback

import androidx.media3.common.MediaItem
import com.music.muse.data.model.QueueEntryIdentity
import com.music.muse.data.model.QueueTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueUndoPolicyTest {

    private fun entry(
        mediaId: String,
        entryId: String? = null,
        tier: QueueTier = QueueTier.USER_QUEUE,
        canonicalIndex: Int? = null,
        cycleId: Long? = null,
    ) = QueueUndoEntry(mediaId, entryId, tier, canonicalIndex, cycleId)

    @Test
    fun resolvesDuplicateMediaIdsByEntryIdentity() {
        val entries = listOf(entry("same", "entry-a"), entry("same", "entry-b"), entry("other", "entry-c"))
        val indices = QueueUndoPolicy.resolveEntries(
            entries,
            currentIndex = 0,
            identities = listOf(QueueEntryIdentity("same", "entry-b", 0)),
            window = null,
        )
        assertEquals(listOf(1), indices)
    }

    @Test
    fun resolvesOccurrenceAmongRowsWithoutEntryIds() {
        val entries = listOf(entry("same"), entry("other"), entry("same"))
        val indices = QueueUndoPolicy.resolveEntries(
            entries,
            currentIndex = 0,
            identities = listOf(QueueEntryIdentity("same", null, 1)),
            window = null,
        )
        assertEquals(listOf(2), indices)
    }

    @Test
    fun ignoresInvalidAndRepeatedRequestsAndReturnsQueueOrder() {
        val entries = listOf(entry("a", "a"), entry("b", "b"), entry("c", "c"))
        val a = QueueEntryIdentity("a", "a", 0)
        val c = QueueEntryIdentity("c", "c", 0)
        val indices = QueueUndoPolicy.resolveEntries(
            entries,
            currentIndex = 0,
            identities = listOf(c, a, a, QueueEntryIdentity("missing", null, 0), QueueEntryIdentity("b", "b", 3)),
            window = null,
        )
        assertEquals(listOf(0, 2), indices)
    }

    @Test
    fun contextRowsRequireAValidUpcomingWindowOccurrence() {
        val entries = listOf(
            entry("current", "current", QueueTier.CONTEXT, canonicalIndex = 0, cycleId = 0L),
            entry("next", "next", QueueTier.CONTEXT, canonicalIndex = 1, cycleId = 0L),
        )
        val window = QueueWindow.startAt(canonicalSize = 3, canonicalIndex = 0)
        val indices = QueueUndoPolicy.resolveEntries(
            entries,
            currentIndex = 0,
            identities = listOf(QueueEntryIdentity("next", "next", 0)),
            window = window,
        )
        assertEquals(listOf(1), indices)
        assertTrue(window.snapshot().excludedEntries.contains(QueueWindowEntry(1, 0L)))
    }

    @Test
    fun contextRowsAreRejectedWithoutWindowOrOccurrenceMetadata() {
        val current = entry("current", "current", QueueTier.CONTEXT, canonicalIndex = 0, cycleId = 0L)
        val noWindow = listOf(
            current,
            entry("next", "next", QueueTier.CONTEXT, canonicalIndex = 1, cycleId = 0L),
        )
        assertTrue(
            QueueUndoPolicy.resolveEntries(
                noWindow, 0, listOf(QueueEntryIdentity("next", "next", 0)), null,
            ).isEmpty(),
        )
        val noMetadata = listOf(current, entry("next", "next", QueueTier.CONTEXT))
        val window = QueueWindow.startAt(canonicalSize = 3, canonicalIndex = 0)
        assertTrue(
            QueueUndoPolicy.resolveEntries(
                noMetadata, 0, listOf(QueueEntryIdentity("next", "next", 0)), window,
            ).isEmpty(),
        )
    }

    @Test
    fun subsequenceRequiresTheSameItemInstancesInTheSameOrder() {
        val a = MediaItem.Builder().setMediaId("a").build()
        val b = MediaItem.Builder().setMediaId("b").build()
        val c = MediaItem.Builder().setMediaId("c").build()
        val differentA = MediaItem.Builder().setMediaId("a").build()
        assertTrue(QueueUndoPolicy.isSubsequence(listOf(a, c), listOf(a, b, c)))
        assertFalse(QueueUndoPolicy.isSubsequence(listOf(c, a), listOf(a, b, c)))
        assertFalse(QueueUndoPolicy.isSubsequence(listOf(differentA), listOf(a)))
    }
}
