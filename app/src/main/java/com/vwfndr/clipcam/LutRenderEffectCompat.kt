package com.vwfndr.clipcam

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * Isolates Android 12/13 graphics APIs from the camera activity's bytecode.
 * Devices below API 31 receive no platform render effect.
 */
object LutRenderEffectCompat {
    fun create(context: Context, filter: FilmFilter): ComposeRenderEffect? {
        return when {
            Build.VERSION.SDK_INT >= 33 -> Api33.create(context, filter)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> Api31.create(filter)
            else -> null
        }
    }

    @androidx.annotation.RequiresApi(31)
    private object Api31 {
        fun create(filter: FilmFilter): ComposeRenderEffect {
            val m = filter.matrix4x4
            val matrix = android.graphics.ColorMatrix(floatArrayOf(
                m[0], m[1], m[2], m[3], 0f,
                m[4], m[5], m[6], m[7], 0f,
                m[8], m[9], m[10], m[11], 0f,
                m[12], m[13], m[14], m[15], 0f
            ))
            return android.graphics.RenderEffect.createColorFilterEffect(
                android.graphics.ColorMatrixColorFilter(matrix)
            ).asComposeRenderEffect()
        }
    }

    @androidx.annotation.RequiresApi(33)
    private object Api33 {
        fun create(context: Context, filter: FilmFilter): ComposeRenderEffect? {
            val lut = LutProcessor.load(context, filter) ?: return null
            val shader = android.graphics.RuntimeShader(
                """
                uniform shader content;
                uniform shader lut;
                uniform float lutSize;
                uniform float3 domainMin;
                uniform float3 domainMax;
                half4 main(float2 coord) {
                    half4 src = content.eval(coord);
                    float3 rgb = clamp((float3(src.r, src.g, src.b) - domainMin) /
                        max(domainMax - domainMin, float3(0.000001)), 0.0, 1.0);
                    float blue = rgb.b * (lutSize - 1.0);
                    float z0 = floor(blue);
                    float z1 = min(z0 + 1.0, lutSize - 1.0);
                    float x0 = z0 * lutSize + rgb.r * (lutSize - 1.0) + 0.5;
                    float x1 = z1 * lutSize + rgb.r * (lutSize - 1.0) + 0.5;
                    float y = rgb.g * (lutSize - 1.0) + 0.5;
                    half3 c0 = lut.eval(float2(x0, y)).rgb;
                    half3 c1 = lut.eval(float2(x1, y)).rgb;
                    return half4(mix(c0, c1, fract(blue)), src.a);
                }
                """.trimIndent()
            )
            val atlas = lut.atlasBitmap()
            shader.setInputShader(
                "lut",
                android.graphics.BitmapShader(
                    atlas,
                    android.graphics.Shader.TileMode.CLAMP,
                    android.graphics.Shader.TileMode.CLAMP
                )
            )
            shader.setFloatUniform("lutSize", lut.size.toFloat())
            shader.setFloatUniform("domainMin", lut.domainMin[0], lut.domainMin[1], lut.domainMin[2])
            shader.setFloatUniform("domainMax", lut.domainMax[0], lut.domainMax[1], lut.domainMax[2])
            val effect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
            atlas.recycle()
            return effect.asComposeRenderEffect()
        }
    }
}
