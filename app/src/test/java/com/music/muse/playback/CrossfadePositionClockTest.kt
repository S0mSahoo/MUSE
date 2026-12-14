package com.music.muse.playback

import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class CrossfadePositionClockTest {

    private data class PlayerState(
        var positionMs: Long = 1_000L,
        var playing: Boolean = true,
        var speed: Float = 1f,
    )

    private fun fakePlayer(state: PlayerState): ExoPlayer =
        Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "getCurrentPosition" -> state.positionMs
                "isPlaying" -> state.playing
                "getPlaybackParameters" -> PlaybackParameters(state.speed)
                "toString" -> "FakeExoPlayer"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                else -> null
            }
        } as ExoPlayer

    @Test
    fun `first report anchors without extrapolation then advances at playback speed`() {
        val state = PlayerState(speed = 1.5f)
        val player = fakePlayer(state)
        val clock = CrossfadePositionClock(100_000_000L, 600_000_000L)

        assertEquals(1_000.0, clock.read(player, 1_000_000_000L), 0.001)
        assertEquals(1_150.0, clock.read(player, 1_100_000_000L), 0.001)
    }

    @Test
    fun `subsequent reports are midpoint anchored to smooth position steps`() {
        val state = PlayerState(speed = 2f)
        val player = fakePlayer(state)
        val clock = CrossfadePositionClock(100_000_000L, 600_000_000L)

        clock.read(player, 1_000_000_000L)
        state.positionMs = 2_000L

        assertEquals(2_200.0, clock.read(player, 1_100_000_000L), 0.001)
        assertEquals(2_300.0, clock.read(player, 1_150_000_000L), 0.001)
    }

    @Test
    fun `paused players return the reported position without extrapolation`() {
        val state = PlayerState(playing = false)
        val player = fakePlayer(state)
        val clock = CrossfadePositionClock(100_000_000L, 600_000_000L)

        clock.read(player, 1_000_000_000L)
        assertEquals(1_000.0, clock.read(player, 1_500_000_000L), 0.001)
    }

    @Test
    fun `extrapolation is bounded when a player report is delayed`() {
        val state = PlayerState(speed = 2f)
        val player = fakePlayer(state)
        val clock = CrossfadePositionClock(100_000_000L, 200_000_000L)

        clock.read(player, 1_000_000_000L)
        assertEquals(1_400.0, clock.read(player, 2_000_000_000L), 0.001)
    }

    @Test
    fun `reset establishes a fresh anchor and discards the prior clock history`() {
        val player = fakePlayer(PlayerState())
        val clock = CrossfadePositionClock(100_000_000L, 600_000_000L)

        clock.read(player, 1_000_000_000L)
        clock.reset()

        assertEquals(1_000.0, clock.read(player, 1_500_000_000L), 0.001)
    }
}
