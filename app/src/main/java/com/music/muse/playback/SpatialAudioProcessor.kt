package com.music.muse.playback

import com.music.muse.playback.audio.AudioBlock
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt

/** Route-aware stereo spatial processing with a native HRTF path and a cheap fallback. */
class SpatialAudioProcessor {
    enum class OutputMode { HEADPHONES, EXTERNAL_SPEAKERS, MONO_SPEAKER }

    @Volatile var enabled: Boolean = false
    /** Decoder fact belongs to this physical player, not its active/spare role. */
    @Volatile var isDolbyAtmos: Boolean = false
    @Volatile var outputMode: OutputMode = OutputMode.HEADPHONES

    private var sampleRate = 0
    private var channelCount = 0
    private var delayLeft = FloatArray(0)
    private var delayRight = FloatArray(0)
    private var delayIndex = 0
    private var lowpassLeft = 0f
    private var lowpassRight = 0f
    private var lowpassCoeff = 0f
    private var nativeHandle = 0L
    private var wasEnabled = false

    /** Built-in MIT HRTF rates: 44.1, 48, 88.2 and 96 kHz. Other rates fall back. */
    fun configure(sampleRate: Int, channelCount: Int) {
        releaseNative()
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        wasEnabled = false
        resetFilterState()
        if (sampleRate <= 0 || channelCount != 2) {
            delayLeft = FloatArray(0)
            delayRight = FloatArray(0)
            return
        }
        val delayMs = if (outputMode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_DELAY_MS else HEADPHONE_FALLBACK_DELAY_MS
        val delaySamples = (sampleRate * delayMs / 1000f).roundToInt().coerceAtLeast(1)
        delayLeft = FloatArray(delaySamples)
        delayRight = FloatArray(delaySamples)
        lowpassCoeff = lowPassCoefficientFor(sampleRate)
        if (outputMode == OutputMode.HEADPHONES) {
            nativeHandle = NativeSpatialRenderer.create(sampleRate, AudioBlock.DEFAULT_CAPACITY_FRAMES, true)
        }
    }

    /** Processes interleaved Float32 audio in-place; no allocations on the steady-state path. */
    fun process(block: AudioBlock) {
        if (!enabled) {
            if (wasEnabled) resetProcessingState()
            wasEnabled = false
            return
        }
        if (!wasEnabled) {
            resetProcessingState()
            wasEnabled = true
        }
        if (block.frameCount == 0 || block.channelCount != 2 || channelCount != 2) return
        if (outputMode == OutputMode.MONO_SPEAKER) return

        if (outputMode == OutputMode.HEADPHONES && nativeHandle != 0L) {
            if (NativeSpatialRenderer.process(nativeHandle, block.samples, block.frameCount)) return
            releaseNative()
            resetFilterState()
        }
        processStereoEnhancement(block, outputMode)
    }

    fun flush() {
        resetProcessingState()
        if (nativeHandle != 0L) NativeSpatialRenderer.reset(nativeHandle)
        wasEnabled = false
    }

    fun reset() {
        releaseNative()
        sampleRate = 0
        channelCount = 0
        delayLeft = FloatArray(0)
        delayRight = FloatArray(0)
        lowpassCoeff = 0f
        wasEnabled = false
        resetFilterState()
    }

    private fun processStereoEnhancement(block: AudioBlock, mode: OutputMode) {
        val delaySize = delayLeft.size
        if (delaySize == 0) return
        val widthGain = if (mode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_WIDTH_GAIN else FALLBACK_WIDTH_GAIN
        val outputGain = if (mode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_OUTPUT_GAIN else FALLBACK_OUTPUT_GAIN
        val crossfeedGain = if (mode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_CROSSFEED_GAIN else FALLBACK_CROSSFEED_GAIN
        var dIdx = delayIndex
        var lpL = lowpassLeft
        var lpR = lowpassRight
        var idx = 0
        val totalSamples = block.frameCount * 2
        while (idx < totalSamples) {
            val left = block.samples[idx]
            val right = block.samples[idx + 1]
            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f * widthGain
            var widenedLeft = mid + side
            var widenedRight = mid - side
            val delayedRight = delayRight[dIdx]
            val delayedLeft = delayLeft[dIdx]
            lpL += lowpassCoeff * (delayedRight - lpL)
            lpR += lowpassCoeff * (delayedLeft - lpR)
            widenedLeft += lpL * crossfeedGain
            widenedRight += lpR * crossfeedGain
            delayLeft[dIdx] = left
            delayRight[dIdx] = right
            dIdx++
            if (dIdx == delaySize) dIdx = 0
            block.samples[idx] = widenedLeft * outputGain
            block.samples[idx + 1] = widenedRight * outputGain
            idx += 2
        }
        delayIndex = dIdx
        lowpassLeft = lpL
        lowpassRight = lpR
    }

    private fun resetProcessingState() {
        resetFilterState()
        if (nativeHandle != 0L) NativeSpatialRenderer.reset(nativeHandle)
    }

    private fun resetFilterState() {
        delayLeft.fill(0f)
        delayRight.fill(0f)
        delayIndex = 0
        lowpassLeft = 0f
        lowpassRight = 0f
    }

    private fun releaseNative() {
        if (nativeHandle != 0L) {
            NativeSpatialRenderer.release(nativeHandle)
            nativeHandle = 0L
        }
    }

    companion object {
        private const val HEADPHONE_FALLBACK_DELAY_MS = 15
        private const val SPEAKER_DELAY_MS = 8
        private const val FALLBACK_WIDTH_GAIN = 2.5f
        private const val FALLBACK_OUTPUT_GAIN = 0.82f
        private const val FALLBACK_CROSSFEED_GAIN = 0.2f
        private const val SPEAKER_WIDTH_GAIN = 1.18f
        private const val SPEAKER_OUTPUT_GAIN = 0.94f
        private const val SPEAKER_CROSSFEED_GAIN = 0.06f
        private const val CROSSFEED_CUTOFF_HZ = 2_500.0

        internal fun lowPassCoefficientFor(sampleRate: Int): Float {
            if (sampleRate <= 0) return 0f
            return (1.0 - exp(-2.0 * PI * CROSSFEED_CUTOFF_HZ / sampleRate)).toFloat()
        }
    }
}

/** Applies the setting independently to the two physical player processors. */
internal fun applySpatialAudioPreference(
    requested: Boolean,
    processorA: SpatialAudioProcessor,
    processorB: SpatialAudioProcessor,
) {
    processorA.enabled = requested && !processorA.isDolbyAtmos
    processorB.enabled = requested && !processorB.isDolbyAtmos
}
