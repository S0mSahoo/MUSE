package com.music.muse.ui.player

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Reject a near-black first buffer after TextureView surface recreation.
 * The last valid Canvas mesh remains visible until actual decoded pixels arrive.
 */
internal fun isLikelyBlackFrame(bitmap: ImageBitmap): Boolean {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return true
    val stride = maxOf(1, minOf(width, height) / 32)
    val row = IntArray(width)
    var sumLuminance = 0L
    var count = 0
    for (y in 0 until height step stride) {
        bitmap.readPixels(row, startX = 0, startY = y, width = width, height = 1)
        for (x in 0 until width step stride) {
            val pixel = row[x]
            sumLuminance += (
                ((pixel shr 16) and 0xFF) * 30 +
                    ((pixel shr 8) and 0xFF) * 59 +
                    (pixel and 0xFF) * 11
                ) / 100
            count++
        }
    }
    return count == 0 || sumLuminance / count < 12
}
