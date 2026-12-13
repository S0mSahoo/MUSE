package com.music.muse.playback.loopmix

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.music.muse.playback.smart.VersionAudioAligner
import java.util.concurrent.atomic.AtomicLong

/**
 * One player's side of the loop mix, inside its audio sink
 * ([com.music.muse.playback.audio.PrecisionAudioSink]).
 *
 * **Outgoing** ([armOutgoing]): at the decoded frame where the song reaches its
 * loop start, the sink crosses from the song's own audio to the [LoopMixRenderer]
 * over 25 ms — sample-exact, because both are counted in the same frames — and
 * from then on writes the renderer's mix and stops consuming the song's input.
 * The player keeps playing (its sink always has data), but its song is
 * finished: the mix plays on its AudioTrack until the incoming player takes
 * over and the controller retires this one.
 *
 * **Incoming** ([armIncoming]): the song is silent up to [InArm.handoverUs] and
 * fades in over 25 ms there, while the renderer's incoming deck fades out at
 * the same track position. Before that, frames may be dropped or silence
 * inserted ([requestShift]) to put this player exactly in step with the deck;
 * the sink keeps its own clock continuous through that and reports the true
 * track position back ([positionShiftUs]).
 *
 * Written by the controller's thread ([armOutgoing], [armIncoming],
 * [requestShift], [disarm]) and the playback thread (everything else).
 */
class LoopMixPort {

    class OutArm(
        val renderer: LoopMixRenderer,
        /** Track microseconds of the loop start: mix frame 0. */
        val takeoverUs: Long,
        val sampleRate: Int,
        /** The first mix frame the renderer needs to see (its decks' pre-roll). */
        val firstFrame: Long,
    )

    class InArm(
        /** Track microseconds at which this player becomes audible. */
        val handoverUs: Long,
    )

    @Volatile var outArm: OutArm? = null
        private set

    @Volatile var inArm: InArm? = null
        private set

    /** Bumped for every arm and disarm, so the sink drops state that belonged to an older one. */
    @Volatile var generation: Int = 0
        private set

    fun armOutgoing(arm: OutArm) {
        inArm = null
        outArm = arm
        generation++
    }

    fun armIncoming(arm: InArm) {
        outArm = null
        inArm = arm
        pendingShift.set(0)
        generation++
    }

    fun disarm() {
        outArm = null
        inArm = null
        pendingShift.set(0)
        generation++
    }

    // ---- What the sink publishes ---------------------------------------------------------

    /** The sink's format, as last configured: a loop mix needs linear PCM, stereo. */
    @Volatile var sampleRate: Int = 0
    @Volatile var channelCount: Int = 0
    @Volatile var precision: Boolean = false

    val supportsLoopMix: Boolean get() = precision && channelCount == 2 && sampleRate > 0

    /** The renderer timebase's offset: track µs = presentation µs - this. */
    @Volatile var streamOffsetUs: Long = 0L

    /** True from the block where the outgoing sink switched to the renderer. */
    @Volatile var tookOver: Boolean = false

    /** Set by a flush or a reset: whatever was armed is gone (a seek, a stop). */
    @Volatile var interrupted: Boolean = false

    /**
     * The last position reading, in track µs, and when it was taken
     * ([System.nanoTime]); the player's own clock, at sub-millisecond
     * resolution, read on every renderer tick.
     */
    @Volatile var positionUs: Long = C.TIME_UNSET
    @Volatile var positionNanos: Long = 0L

    /** Where the presented audio is now, in track seconds, extrapolated from the last reading. */
    fun presentedSeconds(nowNanos: Long, playing: Boolean): Double? {
        val position = positionUs
        if (position == C.TIME_UNSET) return null
        val elapsed = if (playing) (nowNanos - positionNanos) / 1e9 else 0.0
        return position / 1e6 + elapsed
    }

    // ---- The incoming side's alignment ------------------------------------------------------

    /** Frames to drop (positive) or of silence to insert (negative), applied before the handover. */
    val pendingShift = AtomicLong()

    /** The track position the sink has processed up to, µs: a shift lands there, not where it's heard. */
    @Volatile var processedUs: Long = C.TIME_UNSET

    fun requestShift(frames: Long) {
        pendingShift.addAndGet(frames)
    }

    // ---- The splice, checked ---------------------------------------------------------------

    /**
     * The song's own audio and the renderer's, mono, over the [SPLICE_CAPTURE]
     * frames before mix frame 0 — the same stretch of the same song from two
     * decoders. [spliceLag] says how far apart they really are, which is the
     * one thing that can make the takeover audible.
     */
    val spliceSong = FloatArray(SPLICE_CAPTURE)
    val spliceDeck = FloatArray(SPLICE_CAPTURE)
    @Volatile var spliceCaptured = false

    fun resetSplice() {
        spliceCaptured = false
        spliceSong.fill(0f)
        spliceDeck.fill(0f)
    }

    /**
     * The lag (frames, positive: the deck late) at which the deck's pre-roll
     * best matches the song it takes over from, and the correlation there.
     * Null before the capture, or for silence.
     */
    @OptIn(UnstableApi::class)
    fun spliceLag(maxLag: Int = 960): Pair<Int, Double>? {
        if (!spliceCaptured || maxLag < 0) return null

        // The same FFT-backed correlation engine already used by version alignment
        // computes every lag in O(n log n), avoiding ~15.7M sample operations for
        // the default 8192-frame capture and ±960-frame search.
        //
        // The samples are individual PCM frames, so a 1ms hop makes maxLagFrames
        // equal to maxLag when expressed as maxLag / 1000 seconds. Its centered
        // normalized correlation is also less sensitive to DC offset than the
        // previous raw dot-product normalization. This is diagnostic only; the
        // measured lag is still reported, never applied to playback.
        val correlation = VersionAudioAligner.crossCorrelate(
            sourceEnv = spliceSong,
            targetEnv = spliceDeck,
            hopMs = 1.0,
            maxLagSec = maxLag / 1000.0,
        )
        return if (correlation.confidence <= -1.0) {
            null
        } else {
            correlation.lagFrames to correlation.confidence
        }
    }

    companion object {
        const val SPLICE_CAPTURE = 8192
    }
}
