package com.music.muse.ui.player

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.music.muse.ui.graphics.forPixelAccess
import coil3.size.Precision
import coil3.size.Scale
import com.music.muse.ui.graphics.toImageBitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.muse.playback.FluidRhythmEngine
import com.music.muse.playback.FluidRhythmFeed
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Artwork-derived fluid field used by BeatSync. The caller owns artwork loading
 * and fallback selection; this layer only transforms the supplied bitmap.
 *
 * Android 13+ is required for AGSL RuntimeShader. Keep the existing artwork
 * backdrop mounted as the fallback on older devices or while artwork loads.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun BeatSyncFluidArtworkLayer(
    artwork: Bitmap,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val renderer = remember { FluidArtworkRenderer() }
    val sample by FluidRhythmFeed.state.collectAsStateWithLifecycle()
    val latestSample by rememberUpdatedState(sample)
    var rhythm by remember { mutableFloatStateOf(0f) }
    var animationClock by remember { mutableDoubleStateOf(0.0) }
    var frameToken by remember { mutableLongStateOf(0L) }

    // A 30 Hz visual clock is enough for the blurred colour field. The rhythm
    // envelope comes from the sink's passive post-DSP feed, not Automix timing.
    LaunchedEffect(isPlaying) {
        var lastNanos = System.nanoTime()
        while (isPlaying || FluidRhythmEngine.currentRhythmValue > 0.005f) {
            delay(33L)
            val now = System.nanoTime()
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.1f)
            lastNanos = now
            val current = latestSample
            val fresh = current != null && now - current.sampledAtNanos < 500_000_000L
            val level = FluidRhythmEngine.tick(
                dtSeconds = dt,
                low = if (fresh) current!!.low else 0f,
                mid = if (fresh) current!!.mid else 0f,
                isPlaying = isPlaying && fresh,
            )
            rhythm = level
            animationClock += dt * (1.0 + 1.8 * level * 0.85)
            frameToken = now
        }
        if (!isPlaying) {
            rhythm = 0f
            FluidRhythmEngine.reset()
        }
    }

    Canvas(modifier.fillMaxSize()) {
        // Reading this token invalidates only this drawing layer at ~30 Hz.
        @Suppress("UNUSED_VARIABLE")
        val frame = frameToken
        drawIntoCanvas { canvas ->
            renderer.draw(
                canvas.nativeCanvas,
                size.width,
                size.height,
                artwork,
                rhythm.coerceIn(0f, 1f),
                animationClock,
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class FluidArtworkRenderer {
    private val source = RuntimeShader(
        """
        uniform shader art;
        uniform float2 artSize;
        uniform float2 viewSize;
        uniform float3 angles;
        uniform float3 motion;
        uniform float3 lobes;
        uniform float rhythm;

        float2 rotateAt(float2 p, float2 c, float a) {
            float co = cos(a), s = sin(a);
            p -= c;
            return float2(co * p.x + s * p.y, -s * p.x + co * p.y) + c;
        }
        float2 crop(float2 p) {
            p = (p - 0.5) * (min(artSize.x, artSize.y) / artSize) + 0.5;
            return clamp(p * artSize, 0.5, artSize - 0.5);
        }
        bool inside(float2 p) {
            return all(greaterThanEqual(p, float2(0.0))) &&
                   all(lessThanEqual(p, float2(1.0)));
        }
        half4 main(float2 coord) {
            float side = max(viewSize.x, viewSize.y);
            float2 uv = (coord - (viewSize - side) * 0.5) / side;
            float2 field = (uv - 0.5) / (1.0 + motion.x) + 0.5 + motion.yz;
            half3 c = art.eval(crop(field)).rgb;
            float2 p = rotateAt(field, float2(0.5), angles.z);
            if (inside(p)) {
                float2 top = rotateAt(p - motion.yz * 0.6, float2(0.25), angles.x) / 0.5;
                top = (top - 0.5) / (1.0 + lobes.x + lobes.z) + 0.5;
                if (inside(top)) c = art.eval(crop(top)).rgb;
                float2 bottom = (rotateAt(p + motion.yz * 0.6, float2(0.75), angles.y) - 0.5) / 0.5;
                bottom = (bottom - 0.5) / (1.0 + lobes.y - lobes.z) + 0.5;
                if (inside(bottom)) c = art.eval(crop(bottom)).rgb;
            }
            half l = dot(c, half3(0.213, 0.715, 0.072));
            c = clamp(half3(l) + (c - half3(l)) * 2.0, 0.0, 1.0);
            c *= 0.70;
            half glow = half(rhythm * 0.12);
            c += c * (1.0 - c) * glow;
            return half4(c, 1.0);
        }
        """.trimIndent()
    )
    private val paint = Paint().apply { shader = source }
    private var cachedBitmap: Bitmap? = null
    private var bitmapShader: BitmapShader? = null

    fun draw(
        canvas: android.graphics.Canvas,
        width: Float,
        height: Float,
        bitmap: Bitmap,
        rhythm: Float,
        seconds: Double,
    ) {
        if (bitmap.isRecycled || width <= 0f || height <= 0f) return
        if (cachedBitmap !== bitmap) {
            cachedBitmap = bitmap
            bitmapShader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        source.setInputShader("art", bitmapShader!!)
        source.setFloatUniform("artSize", bitmap.width.toFloat(), bitmap.height.toFloat())
        source.setFloatUniform("viewSize", width, height)

        val beat = rhythm * 0.85f
        val push = 0.065f * beat
        val top = turn(seconds, 1.2, 0)
        val bottom = turn(seconds, 0.67, 1)
        val container = turn(seconds, -0.6, 2)
        source.setFloatUniform("angles", top, bottom, container)
        source.setFloatUniform(
            "motion",
            0.16f * beat,
            push * cos(container),
            push * sin(container),
        )
        val lobe = 0.5f * beat
        source.setFloatUniform("lobes", lobe, lobe, lobe * sin(top - bottom))
        source.setFloatUniform("rhythm", rhythm)
        canvas.drawRect(0f, 0f, width, height, paint)
    }

    private fun turn(seconds: Double, rate: Double, index: Int): Float {
        val phase = (index * 0.173)
        return ((seconds * rate / 0.034 / 360.0 + phase) % 1.0 * 2.0 * PI).toFloat()
    }
}


/** Load a small software artwork copy for AGSL; keyed to the selected cover. */
@Composable
internal fun rememberFluidArtworkBitmap(imageUrl: String?): Bitmap? {
    val context = LocalPlatformContext.current
    var loaded by remember(imageUrl) { mutableStateOf(imageUrl to null as Bitmap?) }
    LaunchedEffect(imageUrl) {
        if (imageUrl.isNullOrBlank()) {
            loaded = imageUrl to null
            return@LaunchedEffect
        }
        val request = ImageRequest.Builder(context)
            .data(imageUrl)
            .size(256)
            .forPixelAccess()
            .scale(Scale.FILL)
            .precision(Precision.INEXACT)
            .build()
        val result = SingletonImageLoader.get(context).execute(request)
        val bitmap = (result as? SuccessResult)?.image
            ?.toImageBitmap()
            ?.asAndroidBitmap()
        loaded = imageUrl to bitmap
    }
    return loaded.second.takeIf { loaded.first == imageUrl && it?.isRecycled == false }
}
