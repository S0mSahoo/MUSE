package com.music.muse.playback

import com.music.muse.data.sources.AddonAudioMatch

/**
 * Short-lived decisions for the current and next music-video queue rows.
 *
 * Both positive and negative addon searches are memoized for the same ordered
 * active-addon set. Editing, disabling, removing, or reordering an addon makes
 * the old decision inapplicable and forces a fresh lookup.
 */
internal class MusicOnlyAddonAudioCache {

    internal data class Attempt(
        val activeAddonIds: List<String>,
        val match: AddonAudioMatch?,
    )

    private val attempts = HashMap<String, Attempt>()

    @Synchronized
    fun get(videoId: String, activeAddonIds: List<String>): Attempt? {
        if (activeAddonIds.isEmpty()) {
            attempts.remove(videoId)
            return null
        }
        val cached = attempts[videoId] ?: return null
        if (cached.activeAddonIds != activeAddonIds) {
            attempts.remove(videoId)
            return null
        }
        return cached
    }

    @Synchronized
    fun remember(videoId: String, activeAddonIds: List<String>, match: AddonAudioMatch?) {
        if (activeAddonIds.isEmpty()) {
            attempts.remove(videoId)
            return
        }
        attempts[videoId] = Attempt(activeAddonIds.toList(), match)
    }

    /** Keep only queue rows that can be converted now or prepared next. */
    @Synchronized
    fun retain(videoIds: Set<String>) {
        attempts.keys.retainAll(videoIds)
    }
}
