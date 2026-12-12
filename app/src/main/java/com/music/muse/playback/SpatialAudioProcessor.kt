package com.music.muse.playback

import com.music.muse.playback.audio.AudioBlock
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Route-aware stereo spatial processing with a native HRTF path and a cheap fallback. */
class SpatialAudioProcessor {
    enum class OutputMode { HEADPHONES, EXTERNAL_SPEAKERS, MONO_SPEAKER, PLATFORM_SPATIALIZED }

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

    // Publish mode and generation as one atomic snapshot. Separate volatile mode
    // and generation fields can be observed between writes by the PCM thread,
    // allowing one block to use the new route with the old route's filter state.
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

    /** True only when this route will actually be modified by this processor. */
    val isProcessingEnabled: Boolean
        get() = enabled && channelCount == 2 &&
            outputMode != OutputMode.MONO_SPEAKER &&
            outputMode != OutputMode.PLATFORM_SPATIALIZED

    private var sampleRate = 0
    private var channelCount = 0
    private var delayLeft = FloatArray(0)
    private var delayRight = FloatArray(0)
    private var delayIndex = 0
    private var lowpassLeft = 0f
    private var lowpassRight = 0f
    private var lowpassCoeff = 0f
    private var nativeHandle = 0L

    /** Built-in MIT HRTF rates: 44.1, 48, 88.2 and 96 kHz. Other rates fall back. */
    fun configure(sampleRate: Int, channelCount: Int) {
        releaseNative()
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        resetFilterState()
        processedEnabledGeneration = enabledControl.get() ushr 1
        processedOutputModeGeneration = routeGeneration(outputRouteState.get())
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
        // Prepare the native renderer for every stereo sink, not only the
        // route active at configure time. Android can change the output device
        // without rebuilding Media3's sink; eager preparation lets a later
        // headphone route use HRTF immediately instead of silently remaining on
        // the inexpensive fallback until the next track/reconfiguration.
        nativeHandle = NativeSpatialRenderer.create(
            sampleRate,
            AudioBlock.DEFAULT_CAPACITY_FRAMES,
            false,
        )
    }

    /** Processes interleaved Float32 audio in-place; no allocations on the steady-state path. */
    fun process(block: AudioBlock) {
        val control = enabledControl.get()
        val generation = control ushr 1
        val currentlyEnabled = (control and 1) != 0
        if (generation != processedEnabledGeneration) {
            // Also catches an off/on toggle that happened between PCM blocks.
            resetProcessingState()
            processedEnabledGeneration = generation
        }
        val routeState = outputRouteState.get()
        val routeGeneration = routeGeneration(routeState)
        if (routeGeneration != processedOutputModeGeneration) {
            // Never clear native/filter state from the service thread: the
            // renderer is owned by this sink's audio thread.
            resetProcessingState()
            processedOutputModeGeneration = routeGeneration
        }
        if (!currentlyEnabled) return
        if (block.frameCount == 0 || block.channelCount != 2 || channelCount != 2) return
        val mode = routeMode(routeState)
        if (mode == OutputMode.MONO_SPEAKER || mode == OutputMode.PLATFORM_SPATIALIZED) return

        if (mode == OutputMode.HEADPHONES && nativeHandle != 0L) {
            if (NativeSpatialRenderer.process(nativeHandle, block.samples, block.frameCount)) return
            releaseNative()
            resetFilterState()
        }
        processStereoEnhancement(block, mode)
    }

    fun flush() {
        resetProcessingState()
        processedEnabledGeneration = enabledControl.get() ushr 1
        processedOutputModeGeneration = routeGeneration(outputRouteState.get())
    }

    fun reset() {
        releaseNative()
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
        private const val ROUTE_MODE_BITS = 3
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
