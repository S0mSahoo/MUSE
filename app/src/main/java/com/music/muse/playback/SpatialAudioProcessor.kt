package com.music.muse.playback

import com.music.muse.playback.audio.AudioBlock
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight route-aware stereo widening. This is deliberately not a
 * binaural renderer: it uses a mid/side width adjustment only, with no
 * interaural delay, HRTF, phase rotation, or crossfeed.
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

    private var channelCount = 0

    /** True when this processor will modify the current stereo PCM route. */
    val isProcessingEnabled: Boolean
        get() = enabled && channelCount == 2 && outputMode != OutputMode.MONO_SPEAKER

    /** No buffers or filter history are needed for the stateless mid/side stage. */
    fun configure(sampleRate: Int, channelCount: Int) {
        this.channelCount = if (sampleRate > 0) channelCount else 0
        processedEnabledGeneration = enabledControl.get() ushr 1
        processedOutputModeGeneration = routeGeneration(outputRouteState.get())
    }

    /** Processes interleaved Float32 audio in-place with no steady-state allocations. */
    fun process(block: AudioBlock) {
        val control = enabledControl.get()
        val generation = control ushr 1
        val currentlyEnabled = (control and 1) != 0
        if (generation != processedEnabledGeneration) {
            processedEnabledGeneration = generation
        }
        val routeState = outputRouteState.get()
        val routeGeneration = routeGeneration(routeState)
        if (routeGeneration != processedOutputModeGeneration) {
            processedOutputModeGeneration = routeGeneration
        }
        if (!currentlyEnabled || block.frameCount == 0 || block.channelCount != 2 || channelCount != 2) return

        val mode = routeMode(routeState)
        if (mode == OutputMode.MONO_SPEAKER) return
        val widthGain = if (mode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_WIDTH_GAIN else HEADPHONE_WIDTH_GAIN
        val outputGain = if (mode == OutputMode.EXTERNAL_SPEAKERS) SPEAKER_OUTPUT_GAIN else HEADPHONE_OUTPUT_GAIN
        var index = 0
        val totalSamples = block.frameCount * 2
        while (index < totalSamples) {
            val left = block.samples[index]
            val right = block.samples[index + 1]
            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f * widthGain
            block.samples[index] = (mid + side) * outputGain
            block.samples[index + 1] = (mid - side) * outputGain
            index += 2
        }
    }

    fun flush() {
        processedEnabledGeneration = enabledControl.get() ushr 1
        processedOutputModeGeneration = routeGeneration(outputRouteState.get())
    }

    fun reset() {
        channelCount = 0
        flush()
    }

    companion object {
        private const val HEADPHONE_WIDTH_GAIN = 1.20f
        private const val HEADPHONE_OUTPUT_GAIN = 0.92f
        private const val SPEAKER_WIDTH_GAIN = 1.08f
        private const val SPEAKER_OUTPUT_GAIN = 0.98f
        private const val ROUTE_MODE_BITS = 2
        private const val ROUTE_MODE_MASK = (1L shl ROUTE_MODE_BITS) - 1L

        private fun packRouteState(generation: Long, mode: OutputMode): Long =
            (generation shl ROUTE_MODE_BITS) or mode.ordinal.toLong()

        private fun routeGeneration(state: Long): Long = state ushr ROUTE_MODE_BITS

        private fun routeMode(state: Long): OutputMode =
            OutputMode.values()[(state and ROUTE_MODE_MASK).toInt()]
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
