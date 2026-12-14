package com.music.muse.ui

import android.app.Application
import com.music.muse.data.lyrics.EmbeddedLyrics
import com.music.muse.data.lyrics.LyricLine
import com.music.muse.data.lyrics.LyricsRepository
import com.music.muse.data.lyrics.LyricsSource
import com.music.muse.data.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * The settings snapshot that determines which providers a track may contact
 * and which answer wins. Capturing it per track keeps the existing lookup-key
 * and provider-order semantics intact.
 */
internal data class LyricsLookupPreferences(
    val sources: Set<LyricsSource>,
    val order: List<LyricsSource>,
    val prioritizeSyllableSync: Boolean,
)

internal fun interface LyricsLookupPreferencesProvider {
    fun current(): LyricsLookupPreferences
}

internal object AppSettingsLyricsLookupPreferences : LyricsLookupPreferencesProvider {
    override fun current(): LyricsLookupPreferences = LyricsLookupPreferences(
        sources = if (AppSettings.syncedLyrics.value) AppSettings.lyricsSources.value else emptySet(),
        order = AppSettings.lyricsSourceOrder.value,
        prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
    )
}

/** One track and the matching details held for its current lyrics request. */
internal data class LyricsLookupRequest(
    val videoId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val album: String?,
)

/**
 * I/O boundary for the coordinator. Keeping the repository and file reader
 * behind this interface lets the generation, cancellation and provider-choice
 * state machine be tested without Android files or live network providers.
 */
internal interface LyricsLookupDataSource {
    suspend fun embeddedLyrics(localUri: String): List<LyricLine>?

    fun embeddedLyricsAreSynced(lines: List<LyricLine>): Boolean

    suspend fun lookup(
        request: LyricsLookupRequest,
        preferences: LyricsLookupPreferences,
        onSourceStarted: (LyricsSource) -> Unit,
        onSourceResult: (LyricsSource, LyricsRepository.Result?) -> Unit,
        onSourceCancelled: (LyricsSource) -> Unit,
    ): LyricsRepository.Result?
}

/** Production adapter; provider ordering and racing remain in LyricsRepository. */
internal class RepositoryLyricsLookupDataSource(
    private val application: Application,
) : LyricsLookupDataSource {
    override suspend fun embeddedLyrics(localUri: String): List<LyricLine>? =
        EmbeddedLyrics.forUri(application, localUri)

    override fun embeddedLyricsAreSynced(lines: List<LyricLine>): Boolean =
        EmbeddedLyrics.isSynced(lines)

    override suspend fun lookup(
        request: LyricsLookupRequest,
        preferences: LyricsLookupPreferences,
        onSourceStarted: (LyricsSource) -> Unit,
        onSourceResult: (LyricsSource, LyricsRepository.Result?) -> Unit,
        onSourceCancelled: (LyricsSource) -> Unit,
    ): LyricsRepository.Result? = LyricsRepository.lyrics(
        videoId = request.videoId,
        title = request.title,
        artist = request.artist,
        durationMs = request.durationMs,
        album = request.album,
        sources = preferences.sources,
        order = preferences.order,
        prioritizeSyllableSync = preferences.prioritizeSyllableSync,
        onSourceStarted = onSourceStarted,
        onSourceResult = onSourceResult,
        onSourceCancelled = onSourceCancelled,
    )
}

/**
 * Owns the playing track's lyrics lookup, provider picker state and request
 * lifecycle. Playback/UI owners observe the StateFlows and send track/provider
 * changes here; no player or Compose state is owned by this class.
 */
internal class LyricsLookupCoordinator(
    private val scope: CoroutineScope,
    private val preferences: LyricsLookupPreferencesProvider,
    private val dataSource: LyricsLookupDataSource,
) {
    private val _lyrics = MutableStateFlow<List<LyricLine>?>(null)
    val lyrics: StateFlow<List<LyricLine>?> = _lyrics.asStateFlow()

    private val _lyricsSource = MutableStateFlow<LyricsSource?>(null)
    val lyricsSource: StateFlow<LyricsSource?> = _lyricsSource.asStateFlow()

    private val _lyricsChecked = MutableStateFlow(false)
    val lyricsChecked: StateFlow<Boolean> = _lyricsChecked.asStateFlow()

    private val _lyricsProviderStates = MutableStateFlow(
        LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED },
    )
    val lyricsProviderStates: StateFlow<Map<LyricsSource, LyricsProviderState>> =
        _lyricsProviderStates.asStateFlow()

    private var lyricsJob: Job? = null
    private val manualLyricsJobs = mutableMapOf<LyricsSource, Job>()
    private val lyricsProviderResults = ConcurrentHashMap<LyricsSource, LyricsRepository.Result>()

    private var currentLyricsRequest: LyricsLookupRequest? = null
    private var lyricsGeneration = 0L
    private var selectedLyricsSource: LyricsSource? = null

    /** Track plus settings: changing any answer-selection setting triggers a new lookup. */
    private var lyricsFor: List<Any>? = null

    /**
     * Called when the playing track changes. Embedded file lyrics are published
     * first; plain embedded text remains a fallback while timed provider results
     * are sought. A missing streamed duration does not claim the lookup, allowing
     * the later duration-bearing callback to start it.
     */
    fun loadLyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        localUri: String? = null,
    ) {
        val currentPreferences = preferences.current()
        val sources = currentPreferences.sources
        val key = lyricsLookupKey(
            videoId,
            sources,
            currentPreferences.order,
            currentPreferences.prioritizeSyllableSync,
        )
        if (lyricsFor == key) return
        if (localUri == null && durationMs <= 0L) return

        lyricsFor = key
        lyricsGeneration += 1
        val generation = lyricsGeneration
        val request = LyricsLookupRequest(videoId, title, artist, durationMs, album)
        currentLyricsRequest = request
        selectedLyricsSource = null
        manualLyricsJobs.values.forEach(Job::cancel)
        manualLyricsJobs.clear()
        lyricsProviderResults.clear()
        _lyricsProviderStates.value =
            LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED }
        _lyrics.value = null
        _lyricsSource.value = null
        lyricsJob?.cancel()

        if (sources.isEmpty()) {
            _lyricsChecked.value = true
            return
        }

        _lyricsChecked.value = false
        lyricsJob = scope.launch {
            var embeddedPlain: List<LyricLine>? = null
            if (localUri != null) {
                dataSource.embeddedLyrics(localUri)?.let { embedded ->
                    _lyrics.value = embedded
                    _lyricsSource.value = null
                    _lyricsChecked.value = true
                    if (dataSource.embeddedLyricsAreSynced(embedded)) return@launch
                    embeddedPlain = embedded
                }
            }

            if (durationMs <= 0L) {
                lyricsFor = null
                return@launch
            }

            // Sources are fixed for this track. Order and syllable preference
            // are read at the same point as before the extraction: when the
            // asynchronous lookup actually begins.
            val lookupPreferences = preferences.current().copy(sources = sources)
            val found = dataSource.lookup(
                request,
                lookupPreferences,
                onSourceStarted = { source -> providerStarted(generation, source) },
                onSourceResult = { source, result -> providerFinished(generation, source, result) },
                onSourceCancelled = { source -> providerCancelled(generation, source) },
            )
            val picked = selectedLyricsSource?.let(lyricsProviderResults::get)
            val selected = picked
                ?: found?.takeIf { embeddedPlain == null || dataSource.embeddedLyricsAreSynced(it.lines) }

            if (selected == null && embeddedPlain != null) {
                _lyrics.value = embeddedPlain
                _lyricsSource.value = null
            } else {
                _lyrics.value = selected?.lines
                _lyricsSource.value = selected?.source
            }
            _lyricsChecked.value = true
        }
    }

    /** A completed hit is applied from memory; an in-flight hit is selected when it completes. */
    fun selectLyricsProvider(source: LyricsSource) {
        val request = currentLyricsRequest ?: return
        when (_lyricsProviderStates.value[source]) {
            LyricsProviderState.FOUND -> {
                selectedLyricsSource = source
                lyricsProviderResults[source]?.let(::showLyricsResult)
            }
            LyricsProviderState.FETCHING -> selectedLyricsSource = source
            LyricsProviderState.NOT_FETCHED, null -> {
                selectedLyricsSource = source
                fetchLyricsProvider(request, lyricsGeneration, source)
            }
            LyricsProviderState.NOT_FOUND -> Unit
        }
    }

    private fun fetchLyricsProvider(
        request: LyricsLookupRequest,
        generation: Long,
        source: LyricsSource,
    ) {
        if (manualLyricsJobs[source]?.isActive == true) return
        val providerPreferences = preferences.current().copy(
            sources = setOf(source),
            order = listOf(source),
            prioritizeSyllableSync = false,
        )
        manualLyricsJobs[source] = scope.launch {
            dataSource.lookup(
                request,
                providerPreferences,
                onSourceStarted = { provider -> providerStarted(generation, provider) },
                onSourceResult = { provider, result -> providerFinished(generation, provider, result) },
                onSourceCancelled = { provider -> providerCancelled(generation, provider) },
            )
        }
    }

    private fun providerStarted(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FETCHING) }
    }

    private fun providerFinished(
        generation: Long,
        source: LyricsSource,
        result: LyricsRepository.Result?,
    ) {
        if (generation != lyricsGeneration) return
        if (result == null) {
            _lyricsProviderStates.update { it + (source to LyricsProviderState.NOT_FOUND) }
            return
        }
        lyricsProviderResults[source] = result
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FOUND) }
        if (selectedLyricsSource == source) showLyricsResult(result)
    }

    private fun providerCancelled(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { states ->
            if (states[source] == LyricsProviderState.FETCHING) {
                states + (source to LyricsProviderState.NOT_FETCHED)
            } else {
                states
            }
        }
        // If the priority race cancels a provider selected by the listener,
        // start that provider directly rather than leaving the row at Fetching.
        if (selectedLyricsSource == source) {
            currentLyricsRequest?.let { fetchLyricsProvider(it, generation, source) }
        }
    }

    private fun showLyricsResult(result: LyricsRepository.Result) {
        _lyrics.value = result.lines
        _lyricsSource.value = result.source
        _lyricsChecked.value = true
    }
}

/**
 * The lookup key includes the provider selection and ordering settings because
 * each can produce a different answer for the same recording.
 */
internal fun lyricsLookupKey(
    videoId: String,
    sources: Set<LyricsSource>,
    order: List<LyricsSource>,
    prioritizeSyllableSync: Boolean,
): List<Any> = listOf(videoId, sources, order, prioritizeSyllableSync)
