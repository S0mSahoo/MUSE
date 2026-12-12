package com.music.muse.data.canvas

import java.text.Normalizer
import java.util.Locale

/**
 * Which provider a clip came from — read in one place, by
 * [CanvasArtworkPlayer][com.music.muse.ui.player.CanvasArtworkPlayer]'s
 * caller, to decide whether the backdrop should keep re-tinting itself off
 * the clip as it loops rather than settling on its first frame. See that
 * call site for why Spotify's Canvas gets the periodic re-tint and the other
 * providers don't.
 */
enum class CanvasSource { SPOTIFY, APPLE, TIDAL, COMMUNITY, OTHER }

/**
 * A looping video that stands in for a track's cover art — what Spotify calls
 * a Canvas and Apple calls motion artwork.
 *
 * [url] is what the player mounts; [fallbackUrl] is tried once if that errors,
 * which is how the Apple provider hands over a second rendition of the same
 * clip when the preferred one won't decode. The three metadata fields are not
 * decoration: providers search by free text and will happily return the wrong
 * album's clip, so [matches] re-checks the answer against what's playing.
 */
data class CanvasArtwork(
    val url: String,
    val fallbackUrl: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val source: CanvasSource = CanvasSource.OTHER,
    /**
     * The same clip framed 3:4, when the provider has one. Only the phone
     * player takes it (it runs the clip under the whole screen); everywhere
     * else keeps the square [url].
     */
    val portraitUrl: String? = null,
    /** A wide landscape framing when the provider publishes one. */
    val wideUrl: String? = null,
) {
    /**
     * Whether this clip really belongs to the track we asked about.
     *
     * Artist credits remain strict, and track/album titles allow only known
     * trailing packaging labels (deluxe, remastered, etc.) to differ. Remix,
     * live and other alternate recordings stay distinct. The album is only
     * checked when both sides know it: Muse resolves a track's album
     * asynchronously after the player opens, and a track queued from search
     * may never get one, so requiring it outright would mean no canvas at all
     * for most of a session.
     */
    fun matches(wantTitle: String, wantArtist: String, wantAlbum: String?): Boolean {
        // A provider result without its own title and artist cannot be
        // independently verified. Treat missing metadata as a miss rather
        // than allowing an unrelated search result to become the artwork.
        val foundTitle = title?.takeIf { it.isNotBlank() } ?: return false
        val foundArtist = artist?.takeIf { it.isNotBlank() } ?: return false
        val titleOk = wantTitle.isNotBlank() && sameReleaseTitle(foundTitle, wantTitle)

        val titleArtists = splitArtists(wantArtist)
        val ourArtists = splitArtists(foundArtist)
        val artistOk = wantArtist.isNotBlank() &&
            if (titleArtists.isNotEmpty() && ourArtists.isNotEmpty()) {
                titleArtists.all { want -> ourArtists.any { it == want } }
            } else {
                // Preserve exact non-Latin credits when the ASCII search
                // normaliser cannot represent either name.
                foundArtist.trim().equals(wantArtist.trim(), ignoreCase = true)
            }

        val albumOk = album.isNullOrBlank() || wantAlbum.isNullOrBlank() ||
            sameReleaseTitle(album, wantAlbum)

        return titleOk && artistOk && albumOk
    }
}

/**
 * Case, accents and punctuation all differ between YouTube Music, Apple and
 * Tidal for the same release — "Beyoncé - CRAZY IN LOVE (feat. JAY-Z)" against
 * "Beyonce Crazy in Love feat Jay Z". Fold all three away before comparing.
 */
fun String.normalizeForMatch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

/**
 * One credit string into its individual artists. Every service picks its own
 * separator — commas, ampersands, "feat.", a bare "x" between collaborators —
 * so comparing the joined strings would fail on formatting alone.
 */
fun splitArtists(raw: String): List<String> =
    raw.split(ARTIST_SEPARATORS)
        .map { it.normalizeForMatch() }
        .filter { it.isNotBlank() }

private val ARTIST_SEPARATORS = Regex(
    "(?:\\s*,\\s*|\\s*&\\s*|\\s+×\\s+|\\s+x\\s+|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bwith\\b)",
    RegexOption.IGNORE_CASE,
)


/** Only explicit trailing packaging qualifiers are ignored. Remix, live,
 * acoustic and radio edits remain distinct recordings. */
private val RELEASE_PACKAGING_SUFFIX = Regex(
    """(?i)\s*(?:\((?:deluxe(?: edition)?|expanded(?: edition)?|anniversary(?: edition)?|remaster(?:ed)?(?: \d{4})?|bonus(?: track)?)\)|\[(?:deluxe(?: edition)?|expanded(?: edition)?|anniversary(?: edition)?|remaster(?:ed)?(?: \d{4})?|bonus(?: track)?)\]|[-–—:]\s*(?:deluxe(?: edition)?|expanded(?: edition)?|anniversary(?: edition)?|remaster(?:ed)?(?: \d{4})?|bonus(?: track)?))\s*$""",
    RegexOption.IGNORE_CASE,
)

private fun String.releasePackagingKey(): String {
    var value = trim()
    while (true) {
        val next = value.replace(RELEASE_PACKAGING_SUFFIX, "").trim()
        if (next == value) break
        value = next
    }
    val normalized = value.normalizeForMatch()
    return normalized.ifBlank { value.lowercase(Locale.ROOT) }
}

private fun sameReleaseTitle(left: String, right: String): Boolean {
    val leftExact = left.normalizeForMatch()
    val rightExact = right.normalizeForMatch()
    if (leftExact.isNotBlank() && rightExact.isNotBlank() && leftExact == rightExact) return true
    if (leftExact.isBlank() || rightExact.isBlank()) {
        if (left.trim().equals(right.trim(), ignoreCase = true)) return true
    }
    val leftBase = left.releasePackagingKey()
    val rightBase = right.releasePackagingKey()
    return leftBase.isNotBlank() && leftBase == rightBase
}
