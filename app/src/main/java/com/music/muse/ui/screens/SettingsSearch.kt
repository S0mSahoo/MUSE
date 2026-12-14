package com.music.muse.ui.screens

/**
 * Tracks whether a settings row matches the current query.
 *
 * Matching is deliberately small and deterministic: whitespace around the
 * query is ignored, matching is case-insensitive, and an empty query keeps all
 * rows. [anyMatch] accumulates across the groups drawn for one settings page.
 */
internal class SettingsSearch(
    query: String,
    /** Drawing one category's page rather than the main one: its top bar names it. */
    val inPage: Boolean = false,
) {
    private val needle = query.trim()

    var anyMatch = false
        private set

    fun matches(vararg keywords: String?): Boolean {
        val hit = needle.isEmpty() ||
            keywords.any { it?.contains(needle, ignoreCase = true) == true }
        if (hit) anyMatch = true
        return hit
    }
}
