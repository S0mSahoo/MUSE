package com.music.muse.ui.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import com.music.muse.playback.AutoMixVisualFeed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** The attached Now Playing slots share these two leases. Main only. */
internal object NowPlayingCanvasDecoders {
    private const val MAX_DECODERS = 2
    /** See CanvasArtworkPlayer's DEFERRED_RELEASE_MS: release() blocks main for 40-50ms. */
    private const val DEFERRED_RELEASE_MS = 1_000L
    private val inUse = MutableStateFlow(0)
    private val mainHandler = Handler(Looper.getMainLooper())

    suspend fun awaitCapacity() {
        inUse.first { it < MAX_DECODERS }
    }

    fun open(context: Context): Lease? {
        if (inUse.value >= MAX_DECODERS) return null
        val player = runCatching { newCanvasDecoder(context) }.getOrNull() ?: return null
        inUse.value++
        return Lease(player) { inUse.value-- }
    }

    class Lease(val player: ExoPlayer, private val returnSlot: () -> Unit) {
        var closed = false
            private set

        /** Set once the deferred release has run; a surface destroyed after that is not ours to hold. */
        var released = false
            private set

        /**
         * Do not stop or release an ExoPlayer from Compose disposal. Even stop()
         * can synchronously wait on its playback thread and consume several UI
         * frames. Keep the decoder lease occupied until the deferred teardown is
         * complete; this also prevents a replacement decoder being opened while
         * the old player still owns its TextureView surface.
         */
        fun close(afterRelease: () -> Unit = {}) {
            if (closed) return
            closed = true
            pendingRelease = afterRelease
            mainHandler.postDelayed(::stopWhenIdle, DEFERRED_RELEASE_MS)
        }

        private var pendingRelease: () -> Unit = {}

        private fun stopWhenIdle() {
            if (!AutoMixVisualFeed.canReleaseCanvasDecoders()) {
                mainHandler.postDelayed(::stopWhenIdle, DEFERRED_RELEASE_MS)
                return
            }
            // The slot is returned only after stop/release has finished. Doing
            // both together avoids a replacement racing the old surface teardown.
            runCatching { player.stop() }
            runCatching { player.release() }
            released = true
            returnSlot()
            pendingRelease()
        }
    }
}
