package com.music.muse.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Read-only port of LastWave's 10 ms rhythm analysis path.
 *
 * It receives the already-processed Float32 audio block. Two adjacent frames
 * are averaged before the 100 Hz low-pass and 1.1 kHz band-pass filters, then
 * bass/mid envelopes are compared with adaptive peaks and valley floors.
 */
class FluidRhythmAnalyzer {
    private var sampleRate = 0
    private var channels = 0
    private var analysisWindowFrames = 480
    private var minBassIntervalFrames = 5_280
    private var minAnyIntervalFrames = 3_840

    private var lpB0 = 1f
    private var lpB1 = 0f
    private var lpB2 = 0f
    private var lpA1 = 0f
    private var lpA2 = 0f
    private var lpX1 = 0f
    private var lpX2 = 0f
    private var lpY1 = 0f
    private var lpY2 = 0f

    private var bpB0 = 1f
    private var bpB1 = 0f
    private var bpB2 = 0f
    private var bpA1 = 0f
    private var bpA2 = 0f
    private var bpX1 = 0f
    private var bpX2 = 0f
    private var bpY1 = 0f
    private var bpY2 = 0f

    private var fastBassEnv = 0f
    private var slowBassEnv = 0.01f
    private var fastMidEnv = 0f
    private var slowMidEnv = 0.01f
    private var bassPeak = 0.05f
    private var midPeak = 0.05f
    private var bassFloor = 0f
    private var midFloor = 0f
    private var framesSinceBassTrigger = COUNTER_CAP
    private var framesSinceAnyTrigger = COUNTER_CAP

    private var windowCount = 0
    private var windowBassAccum = 0f
    private var windowMidAccum = 0f
    private var totalFramesSeen = 0L
    private var pendingMonoSample: Float? = null
    private var streamStartTimeUs = TIME_UNSET

    /**
     * Analyze [frameCount] interleaved frames from [samples].
     *
     * [presentationTimeUs] is the first frame's media timestamp and
     * [audiblePositionUs] is the sink's current audible media position.
     * Returned events are timestamped for the audio's estimated audible time.
     */
    fun analyze(
        samples: FloatArray,
        frameCount: Int,
        channelCount: Int,
        sampleRateHz: Int,
        presentationTimeUs: Long,
        audiblePositionUs: Long,
        playbackSpeed: Float = 1f,
        nowNanos: Long,
    ): List<FluidRhythmEvent> {
        if (frameCount <= 0 || channelCount <= 0 || sampleRateHz < 8_000 ||
            samples.size < frameCount * channelCount || presentationTimeUs == TIME_UNSET
        ) return emptyList()

        ensureFormat(sampleRateHz, channelCount)
        val expectedStartUs = if (streamStartTimeUs == TIME_UNSET) TIME_UNSET else {
            streamStartTimeUs + totalFramesSeen * 1_000_000L / sampleRate
        }
        if (expectedStartUs == TIME_UNSET || kotlin.math.abs(presentationTimeUs - expectedStartUs) > TIMESTAMP_DISCONTINUITY_US) {
            resetSignalState()
            streamStartTimeUs = presentationTimeUs
            totalFramesSeen = 0L
        }

        val output = ArrayList<FluidRhythmEvent>(frameCount / analysisWindowFrames + 2)
        for (frame in 0 until frameCount) {
            var mono = 0f
            val base = frame * channels
            for (channel in 0 until channels) {
                mono += samples[base + channel]
            }
            mono = (mono / channels).coerceIn(-1f, 1f)
            totalFramesSeen++

            // Keep decimation continuous across sink blocks. Dropping the last
            // frame of every odd-sized block slowly shifts the analysis clock
            // and changes the filter input compared with the same PCM in one block.
            val first = pendingMonoSample
            if (first == null) {
                pendingMonoSample = mono
                continue
            }
            pendingMonoSample = null
            val decimated = (first + mono) * 0.5f

            val lpY = lpB0 * decimated + lpB1 * lpX1 + lpB2 * lpX2 - lpA1 * lpY1 - lpA2 * lpY2
            lpX2 = lpX1
            lpX1 = decimated
            lpY2 = lpY1
            lpY1 = lpY

            val bpY = bpB0 * decimated + bpB1 * bpX1 + bpB2 * bpX2 - bpA1 * bpY1 - bpA2 * bpY2
            bpX2 = bpX1
            bpX1 = decimated
            bpY2 = bpY1
            bpY1 = bpY

            windowBassAccum += lpY * lpY
            windowMidAccum += bpY * bpY
            windowCount += DECIMATION
            framesSinceBassTrigger = (framesSinceBassTrigger + DECIMATION).coerceAtMost(COUNTER_CAP)
            framesSinceAnyTrigger = (framesSinceAnyTrigger + DECIMATION).coerceAtMost(COUNTER_CAP)

            if (windowCount >= analysisWindowFrames) {
                val sampleCount = (windowCount / DECIMATION).coerceAtLeast(1)
                val bassRms = sqrt(windowBassAccum / sampleCount)
                val midRms = sqrt(windowMidAccum / sampleCount)
                windowBassAccum = 0f
                windowMidAccum = 0f
                windowCount = 0

                val lead = leadTimeMs(
                    onsetFrame = totalFramesSeen - analysisWindowFrames,
                    audiblePositionUs = audiblePositionUs,
                    playbackSpeed = playbackSpeed,
                )
                evaluate(
                    bassRms = bassRms,
                    midRms = midRms,
                    dueAtNanos = lead?.let { nowNanos + it * 1_000_000L },
                )?.let(output::add)
            }
        }
        return output
    }

    fun reset() {
        streamStartTimeUs = TIME_UNSET
        totalFramesSeen = 0L
        resetSignalState()
    }

    private fun ensureFormat(rate: Int, channelCount: Int) {
        if (sampleRate == rate && channels == channelCount) return
        sampleRate = rate
        channels = channelCount
        analysisWindowFrames = (rate * 0.010f).toInt().coerceAtLeast(128)
        minBassIntervalFrames = (rate * BASS_COOLDOWN_S).toInt()
        minAnyIntervalFrames = (rate * ANY_COOLDOWN_S).toInt()
        computeCoefficients(rate.toFloat() / DECIMATION)
        reset()
    }

    private fun leadTimeMs(
        onsetFrame: Long,
        audiblePositionUs: Long,
        playbackSpeed: Float,
    ): Long? {
        if (streamStartTimeUs == TIME_UNSET || audiblePositionUs == TIME_UNSET) return null
        val pulseUs = streamStartTimeUs + onsetFrame * 1_000_000L / sampleRate
        val mediaLeadMs = (pulseUs - audiblePositionUs) / 1_000L
        val speed = playbackSpeed.coerceIn(0.25f, 4f)
        return when {
            mediaLeadMs in 0..MAX_LEAD_MS -> (mediaLeadMs / speed).toLong()
            mediaLeadMs in -MAX_LATE_MS until 0L -> 0L
            else -> null
        }
    }

    private fun evaluate(bassRms: Float, midRms: Float, dueAtNanos: Long?): FluidRhythmEvent? {
        fastBassEnv = if (bassRms > fastBassEnv) fastBassEnv * 0.45f + bassRms * 0.55f
        else fastBassEnv * 0.85f + bassRms * 0.15f
        slowBassEnv = slowBassEnv * 0.96f + bassRms * 0.04f
        fastMidEnv = if (midRms > fastMidEnv) fastMidEnv * 0.50f + midRms * 0.50f
        else fastMidEnv * 0.88f + midRms * 0.12f
        slowMidEnv = slowMidEnv * 0.95f + midRms * 0.05f

        bassPeak = max(fastBassEnv, bassPeak * PEAK_DECAY).coerceAtLeast(MIN_PEAK)
        midPeak = max(fastMidEnv, midPeak * PEAK_DECAY).coerceAtLeast(MIN_PEAK)

        val normBass = (fastBassEnv / bassPeak).coerceIn(0f, 1f)
        val normMid = (fastMidEnv / midPeak).coerceIn(0f, 1f)
        val bassRatio = fastBassEnv / max(slowBassEnv, 0.004f)
        val midRatio = fastMidEnv / max(slowMidEnv, 0.004f)

        bassFloor = followFloor(bassFloor, fastBassEnv)
        midFloor = followFloor(midFloor, fastMidEnv)
        val bassLevel = aboveFloor(fastBassEnv, bassFloor, bassPeak, 0.006f)
        val midLevel = aboveFloor(fastMidEnv, midFloor, midPeak, 0.005f)

        val isKick = framesSinceBassTrigger >= minBassIntervalFrames &&
            fastBassEnv > 0.006f && bassRatio > 1.30f && normBass > 0.45f
        val isAccent = framesSinceAnyTrigger >= minAnyIntervalFrames &&
            fastMidEnv > 0.005f && midRatio > 1.28f && normMid > 0.45f

        if (isKick || isAccent) {
            framesSinceAnyTrigger = 0
            if (isKick) framesSinceBassTrigger = 0
        }

        val due = dueAtNanos ?: return null
        return FluidRhythmEvent(
            dueAtNanos = due,
            level = max(bassLevel, MID_WEIGHT * midLevel).coerceIn(0f, 1f),
            bassEnergy = if (isKick) max(normBass, 0.55f) else normBass,
            midEnergy = normMid,
            isKick = isKick,
            isSharpTransient = isKick && bassRatio > 1.55f,
            isAccent = isAccent,
        )
    }

    private fun followFloor(floor: Float, env: Float): Float =
        if (env < floor) env else floor + (env - floor) * FLOOR_RISE

    private fun aboveFloor(env: Float, floor: Float, peak: Float, gate: Float): Float =
        if (env > gate) {
            val normalized = ((env - floor) / max(peak - floor, MIN_PEAK)).coerceIn(0f, 1f)
            normalized * normalized
        } else 0f

    private fun computeCoefficients(rate: Float) {
        val fcLp = 100f.coerceAtMost(rate * 0.45f)
        val w0Lp = (2.0 * PI * fcLp / rate).toFloat()
        val cosLp = cos(w0Lp)
        val alphaLp = sin(w0Lp) / (2f * 0.7071f)
        val a0Lp = 1f + alphaLp
        lpB0 = ((1f - cosLp) * 0.5f) / a0Lp
        lpB1 = (1f - cosLp) / a0Lp
        lpB2 = lpB0
        lpA1 = (-2f * cosLp) / a0Lp
        lpA2 = (1f - alphaLp) / a0Lp

        val fcBp = 1_100f.coerceAtMost(rate * 0.45f)
        val w0Bp = (2.0 * PI * fcBp / rate).toFloat()
        val cosBp = cos(w0Bp)
        val alphaBp = sin(w0Bp) / (2f * 0.85f)
        val a0Bp = 1f + alphaBp
        bpB0 = alphaBp / a0Bp
        bpB1 = 0f
        bpB2 = -alphaBp / a0Bp
        bpA1 = (-2f * cosBp) / a0Bp
        bpA2 = (1f - alphaBp) / a0Bp
    }

    private fun resetSignalState() {
        lpX1 = 0f
        lpX2 = 0f
        lpY1 = 0f
        lpY2 = 0f
        bpX1 = 0f
        bpX2 = 0f
        bpY1 = 0f
        bpY2 = 0f
        fastBassEnv = 0f
        slowBassEnv = 0.01f
        fastMidEnv = 0f
        slowMidEnv = 0.01f
        bassPeak = 0.05f
        midPeak = 0.05f
        bassFloor = 0f
        midFloor = 0f
        framesSinceBassTrigger = COUNTER_CAP
        framesSinceAnyTrigger = COUNTER_CAP
        windowCount = 0
        windowBassAccum = 0f
        windowMidAccum = 0f
        pendingMonoSample = null
    }

    private companion object {
        const val DECIMATION = 2
        const val MAX_LEAD_MS = 5_000L
        const val MAX_LATE_MS = 30L
        const val BASS_COOLDOWN_S = 0.110f
        const val ANY_COOLDOWN_S = 0.080f
        const val PEAK_DECAY = 0.9985f
        const val MIN_PEAK = 0.008f
        const val FLOOR_RISE = 0.003f
        const val MID_WEIGHT = 0.8f
        const val COUNTER_CAP = 1 shl 28
        const val TIMESTAMP_DISCONTINUITY_US = 100_000L
        const val TIME_UNSET = Long.MIN_VALUE
    }
}
