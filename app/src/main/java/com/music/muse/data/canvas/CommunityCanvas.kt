package com.music.muse.data.canvas

import com.music.muse.data.DebugLog as Log
import kotlinx.serialization.json.Json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A community-curated `song + artist -> looping video` index, published as one
 * JSON file and mirrored by whoever maintains it.
 *
 * The catalogue services only have motion artwork where a label paid to make
 * some, which is a thin slice of anything outside current chart releases. This
 * fills the gaps by hand: small, hit-or-miss, and the only source here that
 * ever covers back catalogue.
 *
 * One file for the whole index means one request and then local lookups, so
 * the manifest is held for [TTL_MS] rather than re-fetched per track.
 */
object CommunityCanvas {

    private const val TAG = "CommunityCanvas"
    private const val MANIFEST = "https://vivimusicanvas.mkmdevilmi.workers.dev/canvas.json"
    private const val TTL_MS = 30L * 60 * 1000

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private data class Entry(
        val song: String,
        val artist: String,
        val album: String,
        val url: String,
    )

    private val manifestMutex = Mutex()
    @Volatile private var entries: List<Entry> = emptyList()
    @Volatile private var fetchedAtMs = 0L
    @Volatile private var hasFetchedManifest = false

    suspend fun search(title: String, artist: String, album: String?): CanvasArtwork? {
        val index = manifest().ifEmpty { return null }

        val hit = index.firstOrNull { entry ->
            matchesTrack(entry.song, entry.artist, entry.album, title, artist, album)
        } ?: return null

        Log.d(TAG, "manifest hit for '${hit.song}' by '${hit.artist}'")
        return createArtwork(
            url = hit.url,
            title = hit.song,
            artist = hit.artist,
            album = hit.album.takeIf { it.isNotBlank() },
        )
    }

    /**
     * Any clip contributed for this release, for the album page. The index is
     * keyed by song, so this takes the first track of the album someone has
     * covered — every clip on a release is usually the same loop anyway.
     */
    suspend fun searchAlbum(album: String, artist: String): CanvasArtwork? {
        val index = manifest().ifEmpty { return null }

        if (album.isBlank() || artist.isBlank()) return null

        val hit = index.firstOrNull { entry ->
            matchesAlbum(entry.album, entry.artist, album, artist)
        } ?: return null

        Log.d(TAG, "manifest hit for album '${hit.album}' by '${hit.artist}'")
        return createArtwork(
            url = hit.url,
            title = hit.album,
            artist = hit.artist,
            album = hit.album,
        )
    }

    /** Construct a community-index result with its own provider identity. */
    internal fun createArtwork(
        url: String,
        title: String,
        artist: String,
        album: String?,
    ): CanvasArtwork = CanvasArtwork(
        url = url,
        title = title,
        artist = artist,
        album = album,
        source = CanvasSource.COMMUNITY,
    )

    /**
     * Community entries may append editorial labels, but a partial title or
     * artist substring is not enough to identify a recording. Strip only
     * non-recording presentation labels, then use the shared strict matcher.
     */
    internal fun matchesTrack(
        listedSong: String,
        listedArtist: String,
        listedAlbum: String,
        wantedTitle: String,
        wantedArtist: String,
        wantedAlbum: String?,
    ): Boolean {
        val cleanTitle = listedSong.replace(COMMUNITY_TITLE_SUFFIX, "").trim()
        return CanvasArtwork(
            url = "https://community.invalid/canvas.mp4",
            title = cleanTitle,
            artist = listedArtist,
            album = listedAlbum.takeIf { it.isNotBlank() },
        ).matches(wantedTitle, wantedArtist, wantedAlbum)
    }

    internal fun matchesAlbum(
        listedAlbum: String,
        listedArtist: String,
        wantedAlbum: String,
        wantedArtist: String,
    ): Boolean = CanvasArtwork(
        url = "https://community.invalid/canvas.mp4",
        title = listedAlbum,
        artist = listedArtist,
        album = listedAlbum,
    ).matches(wantedAlbum, wantedArtist, wantedAlbum)

    private val COMMUNITY_TITLE_SUFFIX = Regex(
        """(?i)\s*(?:\((?:official video|official audio|lyrical video|lyrics|audio)\)|\[(?:official video|official audio|lyrical video|lyrics|audio)\]|[-–—]\s*(?:official video|official audio|lyrical video|lyrics|audio))\s*$""",
    )

    private suspend fun manifest(): List<Entry> = manifestMutex.withLock {
        val now = System.currentTimeMillis()
        if (hasFetchedManifest && now - fetchedAtMs < TTL_MS) return@withLock entries

        val body = canvasGetCancellable(MANIFEST, mapOf("User-Agent" to CANVAS_UA))
        if (body == null) {
            // Serve an existing manifest rather than losing canvas because one
            // refresh failed. If we have never fetched successfully, leave the
            // timestamp untouched so the next lookup can retry.
            if (hasFetchedManifest) fetchedAtMs = now
            return@withLock entries
        }

        val parsed = runCatching {
            json.parseToJsonElement(body).jsonObject["items"]?.jsonArray
                ?.mapNotNull { item ->
                    val obj = item.jsonObject
                    Entry(
                        song = obj["song"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                        artist = obj["artist"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                        album = obj["album"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        url = obj["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                    )
                }
        }.getOrNull().orEmpty()

        if (parsed.isNotEmpty()) {
            Log.d(TAG, "manifest holds ${parsed.size} entries")
            entries = parsed
        }
        fetchedAtMs = now
        hasFetchedManifest = true
        entries
    }
}
