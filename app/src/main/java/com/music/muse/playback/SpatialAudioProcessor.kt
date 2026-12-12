package com.music.muse.playback

import com.music.muse.playback.audio.AudioBlock
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Route-aware MUSE stereo enhancement. All stereo routes use MUSE's own DSP;
 * no platform or native HRTF/binaural renderer is involved.
 */
class SpatialAudioProcessor {
    enum class OutputMode { HEADPHONES, EXTERNAL_SPEAKERS, MONO_SPEAKER }

    private val enabledControl = AtomicInteger(0)
    private var processedEnabledGeneration = 0
    var enabled: Boolean
        get() = (enabledControl.get() and 1) != 0
        set(value) {
            while (true) {
                val current = enabledControl.get()
                if (((current and 1) != 0) == value) return
                val next = (((current ushr 1) + 1) shl 1) + if (value) 1 else 0
                if (enabledControl.compareAndSet(current, next)) return
            }
        }

    /** Decoder fact belongs to this physical player, not its active/spare role. */
    @Volatile var isDolbyAtmos: Boolean = false

    private val outputRouteState = AtomicLong(packRouteState(0L, OutputMode.HEADPHONES))
    private var processedOutputModeGeneration = 0L
    var outputMode: OutputMode
        get() = routeMode(outputRouteState.get())
        set(value) {
            while (true) {
                val current = outputRouteState.get()
                if (routeMode(current) == value) return
                val next = packRouteState(routeGeneration(current) + 1L, value)
                if (outputRouteState.compareAndSet(current, next)) return
            }
        }

    /** True when this processor will modify the current stereo PCM route. */
    val isProcessingEnabled: Boolean
        get() = enabled && channelCount == 2 && outputMode != OutputMode.MONO_SPEAKER

    private var sampleRate = 0
    private var channelCount = 0
    private var delayLeft = FloatArray(0)
    private var delayRight = FloatArray(0)
    private var delayIndex = 0
    private var lowpassLeft = 0f
    private var lowpassRight = 0f
    private var lowpassCoeff = 0f

    /** Allocate for the longest route delay; route changes never allocate on the audio thread. */
    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        resetFilterState()
        processedEnabledGeneration = enabledControl.get() ushr 1
        processedOutputModeGeneration = routeGeneration(outputRouteState.get())
        if (sampleRate <= 0 || channelCount != 2) {
            delayLeft = FloatArray(0)
            delayRight = FloatArray(0)
            lowpassCoeff = 0f
            return
        }
        val maxDelaySamples = (sampleRate * HEADPHONE_DELAY_MS / 1000f).roundToInt().coerceAtLeast(1)
        delayLeft = FloatArray(maxDelaySamples)
        delayRight = FloatArray(maxDelaySamples)
        lowpassCoeff = lowPassCoefficientFor(sampleRate)
    }

    /** Processes interleaved Float32 audio in-place; no allocations on the steady-state path. */
    fun process(block: AudioBlock) {
        val control = enabledControl.get()
        val generation = control ushr 1
        val currentlyEnabled = (control and 1) != 0
        if (generation != processedEnabledGeneration) {
            resetProcessingState()
            processedEnabledGeneration = generation
        }
        val routeState = outputRouteState.get()
        val routeGeneration = routeGeneration(routeState)
        if (routeGeneration != processedOutputModeGeneration) {
            // Reset history on the audio thread when a route changes; never carry
            // delay/filter state from one physical output to another.
            resetProcessingState()
            processedOutputModeGeneration = routeGeneration
        }
        if (!currentlyEnabled || block.frameCount == 0 || block.channelCount != 2 || channelCount != 2) return
        val mode = routeMode(routeState)
        if (mode == OutputMode.MONO_SPEAKER) return
        processStereoEnhancement(block, mode)
    }

    fun flush() {
        resetProcessingState()
        processedEnabledGeneration = enabledControl.get() ushr 1
        processedOutputModeGeneration = routeGeneration(outputRouteState.get())
    }

    fun reset() {
        sampleRate = 0
        channelCount = 0
        delayLeft = FloatArray(0)
        delayRight = FloatArray(0)
        lowpassCoeff = 0f
        resetFilterState()
        processedEnabledGeneration = enabledControl.get() ushr 1
        processedOutputModeGeneration = routeGeneration(outputRouteState.get())
    }

    private fun processStereoEnhancement(block: AudioBlock, mode: OutputMode) {
        if (delayLeft.isEmpty()) return
        val delayMs = if (mode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_DELAY_MS else HEADPHONE_DELAY_MS
        val delaySize = (sampleRate * delayMs / 1000f).roundToInt().coerceIn(1, delayLeft.size)
        val widthGain = if (mode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_WIDTH_GAIN else HEADPHONE_WIDTH_GAIN
        val outputGain = if (mode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_OUTPUT_GAIN else HEADPHONE_OUTPUT_GAIN
        val crossfeedGain = if (mode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_CROSSFEED_GAIN else HEADPHONE_CROSSFEED_GAIN
        var dIdx = delayIndex.coerceAtMost(delaySize - 1)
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

    private fun resetProcessingState() = resetFilterState()

    private fun resetFilterState() {
        delayLeft.fill(0f)
        delayRight.fill(0f)
        delayIndex = 0
        lowpassLeft = 0f
        lowpassRight = 0f
    }

    companion object {
        private const val HEADPHONE_DELAY_MS = 15
        private const val SPEAKER_DELAY_MS = 8
        private const val HEADPHONE_WIDTH_GAIN = 2.5f
        private const val HEADPHONE_OUTPUT_GAIN = 0.82f
        private const val HEADPHONE_CROSSFEED_GAIN = 0.2f
        private const val SPEAKER_WIDTH_GAIN = 1.18f
        private const val SPEAKER_OUTPUT_GAIN = 0.94f
        private const val SPEAKER_CROSSFEED_GAIN = 0.06f
        private const val CROSSFEED_CUTOFF_HZ = 2_500.0
        private const val ROUTE_MODE_BITS = 2
        private const val ROUTE_MODE_MASK = (1L shl ROUTE_MODE_BITS) - 1L

        private fun packRouteState(generation: Long, mode: OutputMode): Long =
            (generation shl ROUTE_MODE_BITS) or mode.ordinal.toLong()

        private fun routeGeneration(state: Long): Long = state ushr ROUTE_MODE_BITS

        private fun routeMode(state: Long): OutputMode =
            OutputMode.values()[(state and ROUTE_MODE_MASK).toInt()]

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
