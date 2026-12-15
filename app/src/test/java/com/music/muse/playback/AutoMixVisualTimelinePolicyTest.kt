package com.music.muse.playback

import androidx.media3.common.MediaItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMixVisualTimelinePolicyTest {

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).build()

    @Test
    fun `unchanged queue and expected incoming index remain valid before handoff`() {
        val queue = listOf(item("a"), item("b"), item("c"))

        assertTrue(
            AutoMixVisualTimelinePolicy.isValid(
                armedQueue = queue,
                armedCurrentIndex = 0,
                currentIndex = 0,
                currentQueueSize = queue.size,
                currentItemAt = queue::getOrNull,
                handedOff = false,
                currentNextIndex = 1,
                incomingArmedIndex = 1,
            ),
        )
    }

    @Test
    fun `append-only queue mutation remains valid before handoff`() {
        val armed = listOf(item("a"), item("b"))
        val current = armed + item("c")

        assertTrue(
            AutoMixVisualTimelinePolicy.isValid(
                armedQueue = armed,
                armedCurrentIndex = 0,
                currentIndex = 0,
                currentQueueSize = current.size,
                currentItemAt = current::getOrNull,
                handedOff = false,
                currentNextIndex = 1,
                incomingArmedIndex = 1,
            ),
        )
    }

    @Test
    fun `pre-handoff current item advance invalidates visual generation`() {
        val queue = listOf(item("a"), item("b"), item("c"))

        assertFalse(
            AutoMixVisualTimelinePolicy.isValid(
                armedQueue = queue,
                armedCurrentIndex = 1,
                currentIndex = 0,
                currentQueueSize = queue.size,
                currentItemAt = queue::getOrNull,
                handedOff = false,
                currentNextIndex = 2,
                incomingArmedIndex = 2,
            ),
        )
    }

    @Test
    fun `post-handoff history trim and append preserve retained queue identity`() {
        val armed = listOf(item("a"), item("b"), item("c"))
        val current = listOf(armed[1], armed[2], item("d"))

        assertTrue(
            AutoMixVisualTimelinePolicy.isValid(
                armedQueue = armed,
                armedCurrentIndex = 1,
                currentIndex = 0,
                currentQueueSize = current.size,
                currentItemAt = current::getOrNull,
                handedOff = true,
                currentNextIndex = 1,
                incomingArmedIndex = 2,
            ),
        )
    }

    @Test
    fun `reordered or replaced retained items invalidate visual generation`() {
        val armed = listOf(item("a"), item("b"), item("c"))

        assertFalse(
            AutoMixVisualTimelinePolicy.isValid(
                armedQueue = armed,
                armedCurrentIndex = 0,
                currentIndex = 0,
                currentQueueSize = 3,
                currentItemAt = listOf(armed[0], armed[2], armed[1])::getOrNull,
                handedOff = true,
                currentNextIndex = 1,
                incomingArmedIndex = 1,
            ),
        )
        assertFalse(
            AutoMixVisualTimelinePolicy.isValid(
                armedQueue = armed,
                armedCurrentIndex = 0,
                currentIndex = 0,
                currentQueueSize = 3,
                currentItemAt = listOf(armed[0], item("replacement"), armed[2])::getOrNull,
                handedOff = true,
                currentNextIndex = 1,
                incomingArmedIndex = 1,
            ),
        )
    }

    @Test
    fun `unexpected next item invalidates pre-handoff generation`() {
        val queue = listOf(item("a"), item("b"), item("c"))

        assertFalse(
            AutoMixVisualTimelinePolicy.isValid(
                armedQueue = queue,
                armedCurrentIndex = 0,
                currentIndex = 0,
                currentQueueSize = queue.size,
                currentItemAt = queue::getOrNull,
                handedOff = false,
                currentNextIndex = 2,
                incomingArmedIndex = 1,
            ),
        )
    }

    @Test
    fun `invalid current index and excessive history trim are rejected`() {
        val queue = listOf(item("a"), item("b"))

        assertFalse(
            AutoMixVisualTimelinePolicy.isValid(
                armedQueue = queue,
                armedCurrentIndex = 0,
                currentIndex = 2,
                currentQueueSize = queue.size,
                currentItemAt = queue::getOrNull,
                handedOff = true,
                currentNextIndex = 1,
                incomingArmedIndex = 1,
            ),
        )
        assertFalse(
            AutoMixVisualTimelinePolicy.isValid(
                armedQueue = queue,
                armedCurrentIndex = 0,
                currentIndex = 1,
                currentQueueSize = queue.size,
                currentItemAt = queue::getOrNull,
                handedOff = true,
                currentNextIndex = 1,
                incomingArmedIndex = 1,
            ),
        )
    }
}
