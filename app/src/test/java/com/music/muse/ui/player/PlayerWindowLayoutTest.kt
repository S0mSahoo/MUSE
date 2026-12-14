package com.music.muse.ui.player

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerWindowLayoutTest {

    @Test
    fun `full bleed availability preserves phone and tablet breakpoints`() {
        assertTrue(fullBleedArtworkAvailable(620.dp))
        assertFalse(fullBleedArtworkAvailable(621.dp))
        assertTrue(fullBleedArtworkAvailable(700.dp))
    }

    @Test
    fun `landscape player requires both minimum width and landscape proportions`() {
        assertTrue(landscapePlayerAvailable(560.dp, 400.dp))
        assertFalse(landscapePlayerAvailable(559.dp, 400.dp))
        assertFalse(landscapePlayerAvailable(700.dp, 700.dp))
        assertFalse(landscapePlayerAvailable(700.dp, 800.dp))
    }
}
