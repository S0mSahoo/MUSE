package com.music.muse.ui.player

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * LastWave-style ambient motion layer: a tiny copy of the current Canvas frame,
 * stack-blurred away from the UI thread and stretched behind the player.
 *
 * The decoder owns the capture cadence. This composable only transforms the
 * latest frame, so pausing playback naturally leaves the last image in place.
 */
@Composable
internal fun CanvasMotionBackdrop(
    frameState: State<ImageBitmap?>,
    modifier: Modifier = Modifier,
) {
    val frame by frameState
    var blurredFrame by remember { mutableStateOf<ImageBitmap?>(null) }

    val frameSnapshot = frame

    LaunchedEffect(frameSnapshot) {
        if (frameSnapshot == null) {
            blurredFrame = null
        } else {
            blurredFrame = withContext(Dispatchers.Default) {
                frameSnapshot.downsampleAndStackBlur(maxDimension = 36, radius = 6)
            }
        }
    }

    Canvas(modifier) {
        val image = blurredFrame ?: return@Canvas
        if (image.width <= 0 || image.height <= 0 || size.width <= 0f || size.height <= 0f) {
            return@Canvas
        }
        val scale = maxOf(size.width / image.width, size.height / image.height)
        val sourceWidth = (size.width / scale).roundToInt().coerceIn(1, image.width)
        val sourceHeight = (size.height / scale).roundToInt().coerceIn(1, image.height)
        drawImage(
            image = image,
            srcOffset = IntOffset((image.width - sourceWidth) / 2, (image.height - sourceHeight) / 2),
            srcSize = IntSize(sourceWidth, sourceHeight),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        )
    }
}

/** Area-average the captured image to at most 36px, then apply a triangular stack blur. */
private suspend fun ImageBitmap.downsampleAndStackBlur(maxDimension: Int, radius: Int): ImageBitmap {
    val sourceWidth = width
    val sourceHeight = height
    if (sourceWidth <= 0 || sourceHeight <= 0) return this
    val context = currentCoroutineContext()

    val scale = maxDimension.toFloat() / max(sourceWidth, sourceHeight)
    val targetWidth = (sourceWidth * min(1f, scale)).roundToInt().coerceAtLeast(1)
    val targetHeight = (sourceHeight * min(1f, scale)).roundToInt().coerceAtLeast(1)
    val sourcePixels = IntArray(sourceWidth * sourceHeight)
    readPixels(sourcePixels)

    val reduced = IntArray(targetWidth * targetHeight)
    for (y in 0 until targetHeight) {
        context.ensureActive()
        val top = y * sourceHeight / targetHeight
        val bottom = max(top + 1, (y + 1) * sourceHeight / targetHeight).coerceAtMost(sourceHeight)
        for (x in 0 until targetWidth) {
            val left = x * sourceWidth / targetWidth
            val right = max(left + 1, (x + 1) * sourceWidth / targetWidth).coerceAtMost(sourceWidth)
            var a = 0L
            var r = 0L
            var g = 0L
            var b = 0L
            var count = 0L
            for (sy in top until bottom) {
                for (sx in left until right) {
                    val pixel = sourcePixels[sy * sourceWidth + sx]
                    a += (pixel ushr 24).toLong()
                    r += ((pixel ushr 16) and 0xff).toLong()
                    g += ((pixel ushr 8) and 0xff).toLong()
                    b += (pixel and 0xff).toLong()
                    count++
                }
            }
            reduced[y * targetWidth + x] =
                (((a / count).toInt() and 0xff) shl 24) or
                (((r / count).toInt() and 0xff) shl 16) or
                (((g / count).toInt() and 0xff) shl 8) or
                ((b / count).toInt() and 0xff)
        }
    }

    val horizontal = blurAxis(reduced, targetWidth, targetHeight, radius, horizontal = true)
    // Avoid allocating the vertical-pass output if a newer Canvas frame has arrived.
    context.ensureActive()
    val blurred = blurAxis(horizontal, targetWidth, targetHeight, radius, horizontal = false)
    context.ensureActive()
    return Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888).apply {
        setPixels(blurred, 0, targetWidth, 0, 0, targetWidth, targetHeight)
    }.asImageBitmap()
}

/**
 * One separable triangular blur pass. Its radius and weighting match the
 * StackBlur profile used by LastWave without allocating full-screen bitmaps.
 */
private suspend fun blurAxis(
    input: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean,
): IntArray {
    if (radius < 1) return input
    val context = currentCoroutineContext()
    val output = IntArray(input.size)
    val lineCount = if (horizontal) height else width
    val lineLength = if (horizontal) width else height
    val weightSum = (radius + 1) * (radius + 1)

    for (line in 0 until lineCount) {
        context.ensureActive()
        for (position in 0 until lineLength) {
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (offset in -radius..radius) {
                val samplePosition = (position + offset).coerceIn(0, lineLength - 1)
                val index = if (horizontal) line * width + samplePosition else samplePosition * width + line
                val pixel = input[index]
                val weight = radius + 1 - kotlin.math.abs(offset)
                a += (pixel ushr 24) * weight
                r += ((pixel ushr 16) and 0xff) * weight
                g += ((pixel ushr 8) and 0xff) * weight
                b += (pixel and 0xff) * weight
            }
            val result =
                ((a / weightSum).coerceIn(0, 255) shl 24) or
                ((r / weightSum).coerceIn(0, 255) shl 16) or
                ((g / weightSum).coerceIn(0, 255) shl 8) or
                (b / weightSum).coerceIn(0, 255)
            val outputIndex = if (horizontal) line * width + position else position * width + line
            output[outputIndex] = result
        }
    }
    return output
}
