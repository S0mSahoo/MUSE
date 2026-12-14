package com.music.muse.ui.player

import android.graphics.BlendMode
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * Live, masked blur for full-bleed Motion artwork. Only the lower portion is
 * softened, leaving the upper image crisp while it blends into the player
 * background. This runs on the live video layer rather than a delayed frame
 * capture, so it does not add another TextureView readback cadence.
 */
@RequiresApi(Build.VERSION_CODES.S)
internal fun canvasGradientBlur(
    radius: Float,
    height: Float,
): RenderEffect {
    val mask = LinearGradient(
        0f,
        height * 0.20f,
        0f,
        height * 0.65f,
        Color.TRANSPARENT,
        Color.BLACK,
        Shader.TileMode.CLAMP,
    )
    val maskEffect = AndroidRenderEffect.createShaderEffect(mask)
    val blur = AndroidRenderEffect.createBlurEffect(
        radius,
        radius,
        Shader.TileMode.CLAMP,
    )
    val blurredBand = AndroidRenderEffect.createBlendModeEffect(
        blur,
        maskEffect,
        BlendMode.DST_IN,
    )
    val sharp = AndroidRenderEffect.createOffsetEffect(0f, 0f)
    return AndroidRenderEffect.createBlendModeEffect(
        sharp,
        blurredBand,
        BlendMode.SRC_OVER,
    ).asComposeRenderEffect()
}
