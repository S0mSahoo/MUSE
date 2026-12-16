package com.music.muse.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class CacheSizeFormatterTest {

    @Test
    fun formatsMegabytesBelowOneGigabyte() {
        assertEquals("0 MB", formatCacheSize(0))
        assertEquals("512 MB", formatCacheSize(512))
        assertEquals("1023 MB", formatCacheSize(1023))
    }

    @Test
    fun formatsWholeGigabytesWithoutDecimalPlaces() {
        assertEquals("1 GB", formatCacheSize(1024))
        assertEquals("2 GB", formatCacheSize(2048))
        assertEquals("10 GB", formatCacheSize(10240))
    }

    @Test
    fun formatsHalfGigabyteStepsWithOneDecimalPlace() {
        assertEquals("1.5 GB", formatCacheSize(1536))
        assertEquals("2.5 GB", formatCacheSize(2560))
    }

    @Test
    fun preservesExistingNegativeValueFormatting() {
        assertEquals("-1 MB", formatCacheSize(-1))
    }
}
