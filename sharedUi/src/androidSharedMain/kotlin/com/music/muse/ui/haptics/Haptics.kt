package com.music.muse.ui.haptics

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

/**
 * What a touch *meant*, not what it should feel like — the shape of the buzz is
 * this file's business, so a screen never has to know what the motor under it
 * can do.
 *
 * Everything here is deliberately brief. The longest pattern is a three-beat
 * one under 65ms; a haptic that outlasts the finger stops reading as a response
 * to the tap and starts reading as the phone ringing.
 */
enum class Haptic {
    /**
     * The lightest single beat, for something that repeats while a finger is
     * still down — a drag crossing a tab boundary, say. Anything firmer becomes
     * a rattle once it fires ten times in a row.
     */
    Tick,

    /** A plain button press with no state behind it: More, Download, Menu. */
    Tap,

    /** A discrete choice landing: a tab, a filter pill, the end of a scrub. */
    Select,

    /** Switching something on — one restrained, positive pulse. */
    ToggleOn,

    /** Switching something off — a lighter tick, distinct from enabling it. */
    ToggleOff,

    /** Forward through the queue: two light ticks. */
    SkipNext,

    /** Backward through the queue: the paired ticks in reverse emphasis. */
    SkipPrevious,

    /** Playback starting — one short, restrained click. */
    Resume,

    /** Playback stopping — one light tick. */
    Pause,

    /** Something growing to fill the screen, e.g. the mini player opening. */
    Expand,

    /**
     * Something heavy landing on the screen: a full-strength beat with a low
     * one under it, like a thud. For a story's big reveal, not for controls.
     */
    Slam,
}

/**
 * A handle on the device's motor, obtained with [rememberHaptics].
 *
 * The phone's is the vibrator; a desktop has nothing to buzz, and its handle
 * does nothing.
 */
expect class Haptics {
    fun play(haptic: Haptic)
}

/** `val haptics = rememberHaptics()`, then `haptics.play(Haptic.Select)`. */
@Composable
expect fun rememberHaptics(): Haptics


/** A single, preference-aware haptic for a deliberate user activation. */
@Composable
fun Modifier.hapticClickable(
    enabled: Boolean = true,
    haptic: Haptic = Haptic.Tap,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier {
    val haptics = rememberHaptics()
    return clickable(enabled = enabled, role = role) {
        haptics.play(haptic)
        onClick()
    }
}
