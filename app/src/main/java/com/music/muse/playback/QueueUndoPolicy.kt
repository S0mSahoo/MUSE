package com.music.muse.playback

import androidx.media3.common.MediaItem
import com.music.muse.data.model.QueueEntryIdentity
import com.music.muse.data.model.QueueTier

/**
 * The queue facts needed to resolve one UI identity. Kept independent of Media3
 * so the deterministic policy can be tested without Android Bundle metadata.
 */
internal data class QueueUndoEntry(
    val mediaId: String,
    val queueEntryId: String?,
    val queueTier: QueueTier,
    val canonicalIndex: Int?,
    val contextCycleId: Long?,
) {
    companion object {
        fun from(item: MediaItem) = QueueUndoEntry(
            mediaId = item.mediaId,
            queueEntryId = item.queueEntryId,
            queueTier = item.queueTier,
            canonicalIndex = item.canonicalIndex,
            contextCycleId = item.contextCycleId,
        )
    }
}

/**
 * Deterministic identity and ordering rules for the queue screen's short-lived undo.
 *
 * The service owns the player timeline, route fingerprint and undo lifecycle.
 * This policy owns only the deterministic mapping from UI row identities to
 * the original queue snapshot and the identity-preserving inverse check.
 */
internal object QueueUndoPolicy {

    /**
     * Media3 adapter used by PlaybackService. The policy itself operates on
     * immutable queue facts so its validation is reliable in local JVM tests.
     */
    fun resolveEntryIndices(
        items: List<MediaItem>,
        currentIndex: Int,
        identities: List<QueueEntryIdentity>,
        window: QueueWindow?,
    ): List<Int> = resolveEntries(
        entries = items.map(QueueUndoEntry::from),
        currentIndex = currentIndex,
        identities = identities,
        window = window,
    )

    /**
     * Resolve requested UI identities against one immutable queue snapshot.
     *
     * Duplicate media IDs are disambiguated by entry ID and occurrence. A
     * bounded-context occurrence is accepted only when its canonical
     * occurrence can be excluded from the supplied snapshot of the window.
     * [window] is expected to be a restored copy because exclude() mutates it.
     */
    fun resolveEntries(
        entries: List<QueueUndoEntry>,
        currentIndex: Int,
        identities: List<QueueEntryIdentity>,
        window: QueueWindow?,
    ): List<Int> {
        val candidates = HashMap<Pair<String, String?>, MutableList<Int>>()
        entries.forEachIndexed { index, entry ->
            candidates.getOrPut(entry.mediaId to entry.queueEntryId) { mutableListOf() } += index
        }

        val requested = HashSet<QueueEntryIdentity>()
        val indices = mutableListOf<Int>()
        identities.forEach { identity ->
            if (!requested.add(identity)) return@forEach
            val index = candidates[identity.mediaId to identity.queueEntryId]
                ?.getOrNull(identity.occurrence) ?: return@forEach
            val entry = entries[index]
            if (index > currentIndex && entry.queueTier == QueueTier.CONTEXT) {
                val canonicalIndex = entry.canonicalIndex
                val cycleId = entry.contextCycleId
                if (window == null || canonicalIndex == null || cycleId == null ||
                    !window.exclude(QueueWindowEntry(canonicalIndex, cycleId))
                ) return@forEach
            }
            indices += index
        }
        return indices.sorted()
    }

    /**
     * Whether reinsertion alone can recover the original snapshot without
     * replacing the player timeline or disturbing its decoder/clock.
     */
    fun isSubsequence(held: List<MediaItem>, original: List<MediaItem>): Boolean {
        var next = 0
        original.forEach { if (next < held.size && held[next] === it) next++ }
        return next == held.size
    }
}
