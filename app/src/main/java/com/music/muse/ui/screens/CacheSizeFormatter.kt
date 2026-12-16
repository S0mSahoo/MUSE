package com.music.muse.ui.screens

import java.util.Locale

/** Formats a cache limit using MB below 1 GB and compact GB above it. */
internal fun formatCacheSize(mb: Int): String {
    if (mb < 1024) return "$mb MB"
    val gb = mb / 1024f
    return if (gb == gb.toInt().toFloat()) "${gb.toInt()} GB" else "%.1f GB".format(Locale.ROOT, gb)
}
