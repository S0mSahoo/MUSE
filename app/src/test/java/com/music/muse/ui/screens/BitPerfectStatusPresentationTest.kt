package com.music.muse.ui.screens

import com.music.muse.R
import com.music.muse.data.settings.BitPerfectMode
import com.music.muse.playback.audio.bitperfect.BitPerfectOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class BitPerfectStatusPresentationTest {

    @Test
    fun `mode support follows the existing Android API boundaries`() {
        assertEquals(true, BitPerfectMode.OFF.isSupportedOn(1))
        assertEquals(false, BitPerfectMode.USB_ANDROID.isSupportedOn(33))
        assertEquals(true, BitPerfectMode.USB_ANDROID.isSupportedOn(34))
        assertEquals(false, BitPerfectMode.DAP_EXCLUSIVE.isSupportedOn(26))
        assertEquals(true, BitPerfectMode.DAP_EXCLUSIVE.isSupportedOn(27))
        assertEquals(true, BitPerfectMode.USB_DIRECT.isSupportedOn(1))
    }

    @Test
    fun `off mode description takes precedence over an active status`() {
        val result = bitPerfectStatusPresentation(
            BitPerfectMode.OFF,
            BitPerfectOutput.Status(active = true, dacLimited = true),
            apiLevel = 35,
        )

        assertEquals(
            BitPerfectStatusPresentation.ModeDescription(R.string.bit_perfect_mode_off_subtitle),
            result,
        )
    }

    @Test
    fun `unsupported mode displays the platform requirement`() {
        assertEquals(
            BitPerfectStatusPresentation.ModeDescription(R.string.bit_perfect_requires_android_14),
            bitPerfectStatusPresentation(BitPerfectMode.USB_ANDROID, BitPerfectOutput.Status(active = true), 33),
        )
        assertEquals(
            BitPerfectStatusPresentation.ModeDescription(R.string.bit_perfect_requires_android_8_1),
            bitPerfectStatusPresentation(BitPerfectMode.DAP_EXCLUSIVE, BitPerfectOutput.Status(), 26),
        )
    }

    @Test
    fun `DAC limited status takes precedence over inexact status`() {
        assertEquals(
            BitPerfectStatusPresentation.DacLimited("USB DAC", 96_000, 24),
            bitPerfectStatusPresentation(
                BitPerfectMode.USB_DIRECT,
                BitPerfectOutput.Status(active = true, dacLimited = true, exact = false, deviceName = "USB DAC", sampleRateHz = 96_000, outputBits = 24),
                35,
            ),
        )
    }

    @Test
    fun `active inexact status is shown when DAC is not limited`() {
        assertEquals(
            BitPerfectStatusPresentation.Inexact("USB DAC"),
            bitPerfectStatusPresentation(
                BitPerfectMode.USB_DIRECT,
                BitPerfectOutput.Status(active = true, exact = false, deviceName = "USB DAC"),
                35,
            ),
        )
    }

    @Test
    fun `active exact status carries negotiated output details`() {
        assertEquals(
            BitPerfectStatusPresentation.Active("USB DAC", 192_000, 32),
            bitPerfectStatusPresentation(
                BitPerfectMode.USB_DIRECT,
                BitPerfectOutput.Status(active = true, deviceName = "USB DAC", sampleRateHz = 192_000, outputBits = 32),
                35,
            ),
        )
    }

    @Test
    fun `inactive fallback reason is displayed after active states`() {
        assertEquals(
            BitPerfectStatusPresentation.Unavailable("Device rejected exclusive output"),
            bitPerfectStatusPresentation(
                BitPerfectMode.USB_DIRECT,
                BitPerfectOutput.Status(fallbackReason = "Device rejected exclusive output"),
                35,
            ),
        )
    }

    @Test
    fun `missing device name is normalized to empty text`() {
        assertEquals(
            BitPerfectStatusPresentation.Inexact(""),
            bitPerfectStatusPresentation(
                BitPerfectMode.USB_DIRECT,
                BitPerfectOutput.Status(active = true, exact = false),
                35,
            ),
        )
    }

    @Test
    fun `idle status resolves to waiting`() {
        assertSame(
            BitPerfectStatusPresentation.Waiting,
            bitPerfectStatusPresentation(BitPerfectMode.USB_DIRECT, BitPerfectOutput.Status(), 35),
        )
    }

    @Test
    fun `description resources preserve each supported mode`() {
        assertEquals(R.string.bit_perfect_mode_usb_android_subtitle, BitPerfectMode.USB_ANDROID.descriptionResource(true))
        assertEquals(R.string.bit_perfect_mode_dap_exclusive_subtitle, BitPerfectMode.DAP_EXCLUSIVE.descriptionResource(true))
        assertEquals(R.string.bit_perfect_mode_usb_direct_subtitle, BitPerfectMode.USB_DIRECT.descriptionResource(true))
    }
}
