package com.music.muse.ui.screens

import com.music.muse.R
import com.music.muse.data.settings.BitPerfectMode
import com.music.muse.playback.audio.bitperfect.BitPerfectOutput

/** Localized-message inputs for the bit-perfect setting's current output state. */
internal sealed interface BitPerfectStatusPresentation {
    data class ModeDescription(val resourceId: Int) : BitPerfectStatusPresentation
    data class DacLimited(val deviceName: String, val sampleRateHz: Int, val outputBits: Int) : BitPerfectStatusPresentation
    data class Inexact(val deviceName: String) : BitPerfectStatusPresentation
    data class Active(val deviceName: String, val sampleRateHz: Int, val outputBits: Int) : BitPerfectStatusPresentation
    data class Unavailable(val reason: String) : BitPerfectStatusPresentation
    data object Waiting : BitPerfectStatusPresentation
}

/** Whether this mode is supported by the given Android API level. */
internal fun BitPerfectMode.isSupportedOn(apiLevel: Int): Boolean = when (this) {
    BitPerfectMode.OFF -> true
    BitPerfectMode.USB_ANDROID -> apiLevel >= 34
    BitPerfectMode.DAP_EXCLUSIVE -> apiLevel >= 27
    BitPerfectMode.USB_DIRECT -> true
}

/** Resource used to describe a selected mode, including unsupported-device guidance. */
internal fun BitPerfectMode.descriptionResource(isSupported: Boolean): Int = when {
    this == BitPerfectMode.USB_ANDROID && !isSupported -> R.string.bit_perfect_requires_android_14
    this == BitPerfectMode.DAP_EXCLUSIVE && !isSupported -> R.string.bit_perfect_requires_android_8_1
    this == BitPerfectMode.OFF -> R.string.bit_perfect_mode_off_subtitle
    this == BitPerfectMode.USB_ANDROID -> R.string.bit_perfect_mode_usb_android_subtitle
    this == BitPerfectMode.USB_DIRECT -> R.string.bit_perfect_mode_usb_direct_subtitle
    else -> R.string.bit_perfect_mode_dap_exclusive_subtitle
}

/**
 * Resolves the current output status to display data without touching Compose
 * or changing the status-priority order used by Settings.
 */
internal fun bitPerfectStatusPresentation(
    mode: BitPerfectMode,
    status: BitPerfectOutput.Status,
    apiLevel: Int,
): BitPerfectStatusPresentation {
    val supported = mode.isSupportedOn(apiLevel)
    return when {
        mode == BitPerfectMode.OFF || !supported ->
            BitPerfectStatusPresentation.ModeDescription(mode.descriptionResource(supported))
        status.active && status.dacLimited -> BitPerfectStatusPresentation.DacLimited(
            deviceName = status.deviceName.orEmpty(),
            sampleRateHz = status.sampleRateHz,
            outputBits = status.outputBits,
        )
        status.active && !status.exact ->
            BitPerfectStatusPresentation.Inexact(deviceName = status.deviceName.orEmpty())
        status.active -> BitPerfectStatusPresentation.Active(
            deviceName = status.deviceName.orEmpty(),
            sampleRateHz = status.sampleRateHz,
            outputBits = status.outputBits,
        )
        status.fallbackReason != null -> BitPerfectStatusPresentation.Unavailable(status.fallbackReason)
        else -> BitPerfectStatusPresentation.Waiting
    }
}
