package com.music.muse.ui.player

/** Resolves the ordinary artwork sleeve share while the incoming AutoMix clip reveals. */
internal fun autoMixStaticSleeveShare(
    fullBleed: Boolean,
    settledShare: Float,
    revealing: Boolean,
): Float = if (!revealing) settledShare else if (fullBleed) 1f else 0f
