package com.music.muse.playback

import com.music.muse.data.model.Song
import com.music.muse.data.sources.AddonAudioMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Races installed-addon catalogue matching against YouTube Music's own
 * music-video-to-audio lookup.
 *
 * An addon that answers first may win immediately. If YouTube Music answers
 * first with a valid audio row, an addon gets only a short preference window;
 * slow catalogues never extend the wait beyond the caller's overall timeout.
 */
internal object MusicOnlyAudioResolver {

    const val ADDON_PREFERENCE_WINDOW_MS = 400L

    internal data class Resolution(
        val song: Song?,
        val addonSourceConfigId: String? = null,
    )

    suspend fun resolve(
        video: Song,
        youtube: suspend () -> Song?,
        addon: suspend () -> AddonAudioMatch?,
        addonPreferenceWindowMs: Long = ADDON_PREFERENCE_WINDOW_MS,
    ): Resolution = coroutineScope {
        require(addonPreferenceWindowMs >= 0L) { "Addon preference window cannot be negative" }

        val addonJob = async { attempt(addon) }
        val youtubeJob = async { attempt(youtube) }

        try {
            val first = select<Boolean> {
                addonJob.onAwait { true }
                youtubeJob.onAwait { false }
            }

            if (first) {
                val addonMatch = addonJob.await()?.takeIf { it.song.isUsableAudioFor(video) }
                if (addonMatch != null) {
                    youtubeJob.cancel()
                    return@coroutineScope Resolution(
                        song = addonMatch.song,
                        addonSourceConfigId = addonMatch.sourceConfigId,
                    )
                }
                val youtubeSong = youtubeJob.await()
                return@coroutineScope Resolution(song = youtubeSong ?: video)
            }

            val youtubeSong = youtubeJob.await()
            val usableYoutube = youtubeSong?.takeIf { it.isUsableAudioFor(video) }
            if (usableYoutube == null) {
                // YouTube has no acceptable audio row. The addon is now the
                // only remaining chance and may use the caller's remaining
                // bounded hold time.
                val addonMatch = addonJob.await()?.takeIf { it.song.isUsableAudioFor(video) }
                return@coroutineScope if (addonMatch != null) {
                    Resolution(
                        song = addonMatch.song,
                        addonSourceConfigId = addonMatch.sourceConfigId,
                    )
                } else {
                    Resolution(song = youtubeSong ?: video)
                }
            }

            val nearbyAddon = withTimeoutOrNull(addonPreferenceWindowMs) {
                addonJob.await()
            }?.takeIf { it.song.isUsableAudioFor(video) }

            if (nearbyAddon != null) {
                Resolution(
                    song = nearbyAddon.song,
                    addonSourceConfigId = nearbyAddon.sourceConfigId,
                )
            } else {
                Resolution(song = usableYoutube)
            }
        } finally {
            // A timed-out await does not cancel its sibling Deferred. Explicitly
            // stop whichever lookup did not supply the selected result.
            addonJob.cancel()
            youtubeJob.cancel()
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun Song.isUsableAudioFor(video: Song): Boolean =
        videoId != video.videoId && !isVideo
}
