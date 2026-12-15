package com.music.muse.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoMixSleeveSharePolicyTest {

    @Test
    fun keepsSettledSleeveShareWhenNoRevealIsActive() {
        assertEquals(0.42f, autoMixStaticSleeveShare(fullBleed = true, settledShare = 0.42f, revealing = false), 0f)
        assertEquals(0.42f, autoMixStaticSleeveShare(fullBleed = false, settledShare = 0.42f, revealing = false), 0f)
    }

    @Test
    fun fullBleedRevealKeepsTheStaticSleeveFullyShown() {
        assertEquals(1f, autoMixStaticSleeveShare(fullBleed = true, settledShare = 0.42f, revealing = true), 0f)
    }

    @Test
    fun nonFullBleedRevealHidesTheStaticSleeve() {
        assertEquals(0f, autoMixStaticSleeveShare(fullBleed = false, settledShare = 0.42f, revealing = true), 0f)
    }
}
