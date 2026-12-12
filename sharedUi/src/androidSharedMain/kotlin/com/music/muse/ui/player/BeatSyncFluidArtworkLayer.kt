package com.music.muse.ui.player

import android.graphics.Bitmap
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.BlurredEdgeTreatment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.size.Scale
import com.music.muse.playback.FluidRhythmEngine
import com.music.muse.playback.FluidRhythmFeed
import com.music.muse.ui.graphics.forPixelAccess
import com.music.muse.ui.graphics.toImageBitmap
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val FLOW_DIM = 0.70f
private const val RHYTHM_STRENGTH = 0.85f
private const val SPEED_BOOST = 1.8f
private const val DILATION = 0.16f
private const val DISPLACEMENT = 0.065f
private const val LOBE_SCALE = 0.5f
private const val RHYTHM_BRIGHTNESS = 0.14f
private const val RHYTHM_CONTRAST = 0.32f
private const val RHYTHM_SATURATION = 0.28f
private const val RHYTHM_HIGHLIGHTS = 0.12f
private const val TOP_ROTATION = 1.2
private const val BOTTOM_ROTATION = 0.67
private const val CONTAINER_ROTATION = -0.6
private const val ROTATION_DENOMINATOR = 0.034
private const val SHAPE_GAIN = 1.5f
private const val COLOR_GAIN = 0.5f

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

    // The frame clock is intentionally 30 Hz. The rhythm envelope comes from
    // passive post-DSP telemetry, never from Automix's beat grid.
    LaunchedEffect(isPlaying) {
        var lastNanos = System.nanoTime()
        while (isPlaying || FluidRhythmEngine.currentRhythmValue > 0.005f) {
            delay(33L)
            val now = System.nanoTime()
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.1f)
            lastNanos = now
            val current = latestSample
            val dueAt = current?.let { it.sampledAtNanos + it.leadTimeMs * 1_000_000L } ?: Long.MAX_VALUE
            val fresh = current != null && now >= dueAt && now - current.sampledAtNanos < 5_500_000_000L
            val level = FluidRhythmEngine.tick(
                dtSeconds = dt,
                low = if (fresh) current!!.low else 0f,
                mid = if (fresh) current!!.mid else 0f,
                isPlaying = isPlaying && fresh,
            )
            rhythm = level
            animationClock += dt * (
                1.0 + SPEED_BOOST * level * RHYTHM_STRENGTH * SHAPE_GAIN
            )
            frameToken = now
        }
        if (!isPlaying) {
            rhythm = 0f
            FluidRhythmEngine.reset()
        }
    }

    Canvas(
        modifier
            .fillMaxSize()
            // The reference renders a small fluid field and heavily blurs it so
            // only artwork colour and movement remain behind the controls.
            .blur(39.7.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded),
    ) {
        // Reading this token invalidates only this drawing layer at ~30 Hz.
        @Suppress("UNUSED_VARIABLE")
        val frame = frameToken
        drawIntoCanvas { canvas ->
            renderer.draw(
                canvas = canvas.nativeCanvas,
                width = size.width,
                height = size.height,
                bitmap = artwork,
                rhythm = rhythm.coerceIn(0f, 1f),
                seconds = animationClock,
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class FluidArtworkRenderer {
    private val shader = RuntimeShader(
        """
        uniform shader curArt;
        uniform shader prevArt;
        uniform float2 curSize;
        uniform float2 prevSize;
        uniform float2 viewSize;
        uniform float3 angles;
        uniform float3 motion;
        uniform float3 lobes;
        uniform float morph;
        uniform float dim;
        uniform float2 tone;
        uniform float2 light;

        float2 rotateAt(float2 p, float2 c, float a) {
            float co = cos(a), s = sin(a);
            p -= c;
            return float2(co * p.x + s * p.y, -s * p.x + co * p.y) + c;
        }
        float2 crop(float2 dims, float2 p, int q) {
            float2 sourceSize = q > 0 ? max(float2(1.0), floor(dims * 0.5)) : dims;
            float2 offset = q == 2 ? floor(dims * 0.5) : float2(0.0);
            p = (p - 0.5) * (min(sourceSize.x, sourceSize.y) / sourceSize) + 0.5;
            return clamp(offset + p * sourceSize, offset + 0.5, offset + sourceSize - 0.5);
        }
        half3 sampleArtwork(float2 p, int q) {
            half3 c = curArt.eval(crop(curSize, p, q)).rgb;
            if (morph < 0.999) c = mix(prevArt.eval(crop(prevSize, p, q)).rgb, c, half(morph));
            half l = dot(c, half3(0.213, 0.715, 0.072));
            return clamp(half3(l) + (c - half3(l)) * half(2.0), 0.0, 1.0);
        }
        bool inside(float2 p) {
            return all(greaterThanEqual(p, float2(0.0))) &&
                   all(lessThan(p, float2(1.0)));
        }
        half4 main(float2 coord) {
            float side = max(viewSize.x, viewSize.y);
            float2 uv = (coord - (viewSize - side) * 0.5) / side;
            float2 field = (uv - 0.5) / (1.0 + motion.x) + 0.5 + motion.yz;
            half3 c = sampleArtwork(field, 0);
            float2 p = rotateAt(field, float2(0.5), angles.z);
            if (inside(p)) {
                float2 top = rotateAt(p - motion.yz * 0.6, float2(0.25), angles.x) / 0.5;
                top = (top - 0.5) / (1.0 + lobes.x + lobes.z) + 0.5;
                if (inside(top)) c = sampleArtwork(top, 1);
                float2 bottom = (rotateAt(p + motion.yz * 0.6, float2(0.75), angles.y) - 0.5) / 0.5;
                bottom = (bottom - 0.5) / (1.0 + lobes.y - lobes.z) + 0.5;
                if (inside(bottom)) c = sampleArtwork(bottom, 2);
            }
            if (tone.x > 0.0) c += half(tone.x) * c * (1.0 - c) * (2.0 * c - 1.0);
            if (tone.y > 0.0) {
                half l = dot(c, half3(0.213, 0.715, 0.072));
                c = clamp(half3(l) + (c - half3(l)) * half(1.0 + tone.y), 0.0, 1.0);
            }
            c *= half(dim);
            half l = dot(c, half3(0.213, 0.715, 0.072));
            c += c * (1.0 - c) * (half(light.x) + half(light.y) * smoothstep(0.02, 0.65, l));
            return half4(c, 1.0);
        }
        """.trimIndent()
    )
    private val paint = Paint().apply { shader = this@FluidArtworkRenderer.shader }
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
        val artShader = bitmapShader ?: return
        shader.setInputShader("curArt", artShader)
        shader.setInputShader("prevArt", artShader)
        shader.setFloatUniform("curSize", bitmap.width.toFloat(), bitmap.height.toFloat())
        shader.setFloatUniform("prevSize", bitmap.width.toFloat(), bitmap.height.toFloat())
        shader.setFloatUniform("viewSize", width, height)

        val r = rhythm * RHYTHM_STRENGTH * SHAPE_GAIN
        val push = DISPLACEMENT * r
        val top = turn(seconds, TOP_ROTATION, 0)
        val bottom = turn(seconds, BOTTOM_ROTATION, 1)
        val container = turn(seconds, CONTAINER_ROTATION, 2)
        shader.setFloatUniform("angles", top, bottom, container)
        shader.setFloatUniform(
            "motion",
            DILATION * r,
            push * cos(container),
            push * sin(container),
        )
        val lobe = LOBE_SCALE * r
        val glow = rhythm * RHYTHM_STRENGTH * COLOR_GAIN
        shader.setFloatUniform("lobes", lobe, lobe, lobe * sin(top - bottom))
        shader.setFloatUniform("morph", 1f)
        shader.setFloatUniform("dim", FLOW_DIM)
        shader.setFloatUniform("tone", RHYTHM_CONTRAST * glow, RHYTHM_SATURATION * glow)
        shader.setFloatUniform("light", RHYTHM_BRIGHTNESS * glow, RHYTHM_HIGHLIGHTS * glow)
        canvas.drawRect(0f, 0f, width, height, paint)
    }

    private fun turn(clock: Double, rate: Double, index: Int): Float {
        val phase = index * 0.173
        return ((clock * rate / ROTATION_DENOMINATOR / 360.0 + phase) % 1.0 * 2.0 * PI).toFloat()
    }
}

/** Load a small software artwork copy for AGSL; keyed to the selected cover. */
@Composable
internal fun rememberFluidArtworkBitmap(imageUrl: String?): Bitmap? {
    val context = LocalPlatformContext.current
    var loaded by remember(imageUrl) { mutableStateOf<Pair<String?, Bitmap?>>(imageUrl to null) }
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
