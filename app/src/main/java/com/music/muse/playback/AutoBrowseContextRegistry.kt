package com.music.muse.playback

import com.music.muse.data.YtMusicRepository
import com.music.muse.data.model.PlaybackSourceType
import com.music.muse.data.model.Song
import java.util.LinkedHashMap
import java.util.UUID

/** A browse response's immutable rows and the account/source needed to play them. */
internal data class AutoBrowseContext(
    val page: YtMusicRepository.SongPage,
    val cookie: String?,
    val source: QueueSource,
)

/** A stale browse token is rejected before it can replace the active queue. */
internal class ExpiredBrowseContextException :
    IllegalArgumentException("Browse context expired; reopen the folder")

/**
 * Bounded MRU registry for Android Auto's browse-only media ids.
 *
 * The registry owns only token/context identity. MediaItem construction, queue
 * mutation and player/session lifecycle remain in PlaybackService.
 */
internal class AutoBrowseContextRegistry(
    private val maxContexts: Int = DEFAULT_MAX_CONTEXTS,
    private val tokenFactory: () -> String = { UUID.randomUUID().toString() },
) {
    init {
        require(maxContexts > 0) { "Browse context capacity must be positive" }
    }

    private val contexts = LinkedHashMap<String, AutoBrowseContext>()

    /**
     * Reuse the token for an identical page and move it to the MRU end.
     * A new entry evicts the least recently remembered context at capacity.
     */
    fun remember(context: AutoBrowseContext): String = synchronized(contexts) {
        val existing = contexts.entries.firstOrNull { it.value == context }
        if (existing != null) {
            contexts.remove(existing.key)
            contexts[existing.key] = context
            return@synchronized existing.key
        }

        if (contexts.size >= maxContexts) contexts.remove(contexts.keys.first())
        val key = tokenFactory()
        contexts[key] = context
        key
    }

    /**
     * Resolve a browser-only id using the same validation order as the service:
     * malformed id, expired context, account change, then row index.
     *
     * Reads deliberately do not change MRU order. Existing behavior only
     * refreshes order when the same browse response is remembered again.
     */
    fun selection(
        mediaId: String,
        currentCookie: String?,
    ): Pair<AutoBrowseContext, Int> {
        val parts = mediaId.split(':')
        require(parts.size == 3 && parts[0] == MEDIA_ID_PREFIX) { "Invalid browse id" }

        val context = synchronized(contexts) { contexts[parts[1]] }
            ?: throw ExpiredBrowseContextException()

        if (context.cookie != null) {
            require(context.cookie == currentCookie) { "Account changed; reopen the folder" }
        }

        val index = parts[2].toIntOrNull()
        require(index != null && index in context.page.songs.indices) { "Invalid browse index" }
        return context to index
    }

    internal companion object {
        const val DEFAULT_MAX_CONTEXTS = 32
        private const val MEDIA_ID_PREFIX = "auto-browse"
    }
}

/** Test fixture helper deliberately mirrors the account/source type the service stores. */
internal fun autoBrowseContext(
    songs: List<Song>,
    continuation: String? = null,
    cookie: String? = null,
    sourceId: String = "browse-folder",
): AutoBrowseContext = AutoBrowseContext(
    page = YtMusicRepository.SongPage(songs, continuation),
    cookie = cookie,
    source = QueueSource("Browse", PlaybackSourceType.BROWSE, sourceId),
)
