package com.music.muse.playback

import androidx.media3.common.MediaItem
import com.music.muse.data.model.QueueEntryIdentity
import com.music.muse.data.model.QueueTier

/**
 * Deterministic identity and ordering rules for the queue screen's short-lived undo.
 *
 * The service owns the player timeline, route fingerprint and undo lifecycle.
 * This policy owns only the deterministic mapping from UI row identities to
 * the original queue snapshot and the identity-preserving inverse check.
 */
internal object QueueUndoPolicy {

    /**
     * Resolve requested UI identities against one immutable queue snapshot.
     *
     * Duplicate media IDs are disambiguated by entry ID and occurrence. A
     * bounded-context occurrence is accepted only when its canonical
     * occurrence can be excluded from the supplied snapshot of the window.
     * [window] is expected to be a restored copy because exclude() is a
     * deliberate state mutation.
     */
    fun resolveEntryIndices(
        items: List<MediaItem>,
        currentIndex: Int,
        identities: List<QueueEntryIdentity>,
        window: QueueWindow?,
    ): List<Int> {
        val candidates = HashMap<Pair<String, String?>, MutableList<Int>>()
        items.forEachIndexed { index, item ->
            candidates.getOrPut(item.mediaId to item.queueEntryId) { mutableListOf() } += index
        }

        val requested = HashSet<QueueEntryIdentity>()
        val indices = mutableListOf<Int>()
        identities.forEach { identity ->
            if (!requested.add(identity)) return@forEach
            val index = candidates[identity.mediaId to identity.queueEntryId]
                ?.getOrNull(identity.occurrence) ?: return@forEach
            val item = items[index]
            if (index > currentIndex && item.queueTier == QueueTier.CONTEXT) {
                val canonicalIndex = item.canonicalIndex
                val cycleId = item.contextCycleId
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
