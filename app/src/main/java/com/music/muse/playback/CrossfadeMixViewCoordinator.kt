package com.music.muse.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import com.music.muse.data.settings.AppSettings
import com.music.muse.data.settings.MixDeck
import com.music.muse.data.settings.MixTransitionView
import com.music.muse.playback.smart.MixWaveform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the mix popup's preview/view lifecycle and its decoded waveform cache.
 *
 * This is deliberately downstream of transition planning and audio rendering:
 * the controller supplies immutable mix geometry, deck metadata and fader
 * samples. The coordinator only prepares and publishes the visual model.
 * No method touches an ExoPlayer or an audio render callback.
 */
internal class CrossfadeMixViewCoordinator(
    private val scope: CoroutineScope,
    private val mixWaveform: (MediaItem, Long, Double, Double, Int) -> MixWaveform.Bands?,
) {
    private data class DeckWave(
        val mediaId: String,
        val from: Double,
        val to: Double,
        val bands: MixWaveform.Bands,
    ) {
        fun covers(id: String, start: Double, end: Double) =
            id == mediaId && from <= start + WINDOW_EPSILON_SECONDS &&
                to >= end - WINDOW_EPSILON_SECONDS
    }

    private var mixViewJob: Job? = null
    private var mixWavePair: String? = null
    private val pendingWaveIds = mutableSetOf<String>()
    private val failedWaveAt = mutableMapOf<String, Long>()
    private var outgoingWave: DeckWave? = null
    private var incomingWave: DeckWave? = null

    private var mixViewIds: Pair<String, String>? = null
    private var mixPreviewIds: Pair<String, String>? = null
    private var mixPreviewAt = 0L
    private var mixPreviewKey = ""

    /**
     * Decode only the windows the mix view can display. Runs well ahead of the
     * transition so waveform work never delays the audio handoff.
     */
    fun prefetch(
        outItem: MediaItem,
        inItem: MediaItem,
        outDurationMs: Long,
        inDurationMs: Long,
        outStart: Double,
        outEnd: Double,
        inStart: Double,
        ratio: Double,
        wantOut: Boolean = true,
        wantIn: Boolean = true,
    ) {
        if (!shouldPrefetchMixWaves(AppSettings.smartMixView.value, AppSettings.smartMixPreview.value)) return

        val (outWindow, inWindow) = MixWaveWindowPolicy.calculate(
            outStart = outStart,
            outEnd = outEnd,
            inStart = inStart,
            ratio = ratio,
            context = MIX_VIEW_CONTEXT,
            padSeconds = MIX_PREFETCH_PAD_SECONDS,
        )
        val outFrom = outWindow.from
        val outTo = outWindow.to
        val inFrom = inWindow.from
        val inTo = inWindow.to
        val pair = "${outItem.mediaId}->${inItem.mediaId}"
        if (mixWavePair != null && mixWavePair != pair) failedWaveAt.clear()

        val outReady = !wantOut || waveFailedRecently(outItem.mediaId) ||
            outgoingWave?.covers(
                outItem.mediaId,
                outFrom + MIX_PREFETCH_PAD_SECONDS,
                outTo - MIX_PREFETCH_PAD_SECONDS,
            ) == true
        val inReady = !wantIn || waveFailedRecently(inItem.mediaId) ||
            incomingWave?.covers(
                inItem.mediaId,
                inFrom + MIX_PREFETCH_PAD_SECONDS,
                inTo - MIX_PREFETCH_PAD_SECONDS,
            ) == true
        if (outReady && inReady) return
        if (mixViewJob?.isActive == true && mixWavePair == pair) return

        mixViewJob?.cancel()
        mixWavePair = pair
        pendingWaveIds.clear()
        if (!outReady) pendingWaveIds += outItem.mediaId
        if (!inReady) pendingWaveIds += inItem.mediaId
        republishWaves()

        mixViewJob = scope.launch {
            suspend fun wave(
                item: MediaItem,
                durationMs: Long,
                from: Double,
                to: Double,
            ): DeckWave? = withContext(Dispatchers.IO) {
                val began = SystemClock.elapsedRealtime()
                val bins = MixWaveWindowPolicy.binCount(from, to)
                val bands = try {
                    mixWaveform(item, durationMs, from, to, bins)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.w(TAG, "mix waveform failed for ${item.mediaId}", failure)
                    null
                }
                Log.d(
                    TAG,
                    "mix waveform ${item.mediaId} ${String.format(java.util.Locale.ROOT, "%.1f-%.1fs", from, to)}: " +
                        "${if (bands == null) "none" else "ok"} in ${SystemClock.elapsedRealtime() - began}ms",
                )
                bands?.let { DeckWave(item.mediaId, from, to, it) }
            }

            if (!outReady) {
                outgoingWave = wave(outItem, outDurationMs, outFrom, outTo)
                if (outgoingWave == null) failedWaveAt[outItem.mediaId] = SystemClock.elapsedRealtime()
                pendingWaveIds -= outItem.mediaId
                republishWaves()
            }
            if (!inReady) {
                incomingWave = wave(inItem, inDurationMs, inFrom, inTo)
                if (incomingWave == null) failedWaveAt[inItem.mediaId] = SystemClock.elapsedRealtime()
                pendingWaveIds -= inItem.mediaId
                republishWaves()
            }
        }
    }

    /** Refresh the preview's TTL/key even when the published model is unchanged. */
    fun shouldUpdatePreview(ids: Pair<String, String>, key: String): Boolean {
        mixPreviewAt = SystemClock.elapsedRealtime()
        if (key == mixPreviewKey && mixPreviewIds == ids && AppSettings.smartMixPreview.value != null) {
            return false
        }
        mixPreviewKey = key
        return true
    }

    fun publishPreview(ids: Pair<String, String>, view: MixTransitionView) {
        mixPreviewIds = ids
        AppSettings.smartMixPreview.value = withWaves(view, ids)
    }

    fun publishActiveView(ids: Pair<String, String>, view: MixTransitionView) {
        AppSettings.smartMixProgress.value = 0f
        mixViewIds = ids
        AppSettings.smartMixPreview.value = null
        mixPreviewIds = null
        mixPreviewKey = ""
        AppSettings.smartMixView.value = withWaves(view, ids)
        republishWaves()
    }

    fun expirePreview(phaseIdle: Boolean) {
        if (AppSettings.smartMixPreview.value == null) return
        val stale = phaseIdle && SystemClock.elapsedRealtime() - mixPreviewAt > MIX_PREVIEW_STALE_MS
        if (AppSettings.mixViewOpen.value && AppSettings.smartMixView.value == null && !stale) return
        AppSettings.smartMixPreview.value = null
        mixPreviewIds = null
        mixPreviewKey = ""
    }

    fun clearActiveView() {
        mixViewJob?.cancel()
        mixViewJob = null
        mixWavePair = null
        mixViewIds = null
        outgoingWave = null
        incomingWave = null
        pendingWaveIds.clear()
        failedWaveAt.clear()
        AppSettings.smartMixView.value = null
    }

    private fun waveFailedRecently(id: String): Boolean =
        failedWaveAt[id]?.let { SystemClock.elapsedRealtime() - it < MIX_WAVE_RETRY_MS } == true

    private fun republishWaves() {
        AppSettings.smartMixView.value?.let {
            AppSettings.smartMixView.value = withWaves(it, mixViewIds)
        }
        AppSettings.smartMixPreview.value?.let {
            AppSettings.smartMixPreview.value = withWaves(it, mixPreviewIds)
        }
    }

    private fun withWaves(view: MixTransitionView, ids: Pair<String, String>?): MixTransitionView {
        fun MixDeck.with(wave: DeckWave?, id: String?): MixDeck {
            val decoded = if (wave != null && wave.mediaId == id) {
                withWave(wave.bands.low, wave.bands.mid, wave.bands.high, wave.from, wave.to)
            } else {
                this
            }
            return decoded.withDecoding(id != null && id in pendingWaveIds)
        }
        return view.withDecks(
            view.outgoing.with(outgoingWave, ids?.first),
            view.incoming.with(incomingWave, ids?.second),
        )
    }

    private companion object {
        const val TAG = "MuseCrossfade"
        const val MIX_VIEW_CONTEXT = 0.24
        const val MIX_PREFETCH_PAD_SECONDS = 3.0
        const val MIN_MIX_SPAN_SECONDS = 0.5
        const val MIX_WAVE_BINS_PER_SECOND = 40.0
        const val MIX_WAVE_MAX_BINS = 3_000
        const val MIX_WAVE_RETRY_MS = 5_000L
        const val MIX_PREVIEW_STALE_MS = 1_500L
        const val WINDOW_EPSILON_SECONDS = 0.05
    }
}

internal object MixWaveWindowPolicy {
    data class Window(val from: Double, val to: Double)

    fun calculate(
        outStart: Double,
        outEnd: Double,
        inStart: Double,
        ratio: Double,
        context: Double = 0.24,
        padSeconds: Double = 3.0,
    ): Pair<Window, Window> {
        val span = (outEnd - outStart).coerceAtLeast(0.5)
        val pad = span * context + padSeconds
        return Window((outStart - pad).coerceAtLeast(0.0), outEnd + pad) to
            Window((inStart - pad * ratio).coerceAtLeast(0.0), inStart + (span + pad) * ratio)
    }

    fun binCount(from: Double, to: Double): Int =
        ((to - from) * 40.0).toInt().coerceIn(64, 3_000)
}
