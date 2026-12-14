package com.music.muse.playback

import androidx.media3.exoplayer.ExoPlayer

/**
 * Smooths Media3's intermittently reported playback position between callbacks.
 *
 * Media3 can leave its playback loop asleep while the output buffer is full.
 * During that interval currentPosition stays still, so transition automation
 * that reads it directly moves in visible/audible steps. A new report is
 * treated as having landed halfway through the reporting tick, then advanced
 * at the player's playback speed until the next report arrives.
 *
 * This helper is deliberately limited to position estimation: it owns no
 * player lifecycle, transition policy, scheduling, or audio processing.
 */
internal class CrossfadePositionClock(
    private val halfTickNanos: Long,
    private val maxExtrapolationNanos: Long,
) {
    private var player: ExoPlayer? = null
    private var reported = 0L
    private var seenAt = 0L

    fun reset() {
        player = null
    }

    /** Returns [player]'s estimated position now, in milliseconds. */
    fun read(player: ExoPlayer, nowNanos: Long = System.nanoTime()): Double {
        val position = player.currentPosition
        if (player !== this.player || position != reported) {
            seenAt = if (player === this.player) nowNanos - halfTickNanos else nowNanos
            this.player = player
            reported = position
        }
        if (!player.isPlaying) return position.toDouble()
        val since = (nowNanos - seenAt).coerceIn(0L, maxExtrapolationNanos)
        return position + since / 1e6 * player.playbackParameters.speed
    }
}
