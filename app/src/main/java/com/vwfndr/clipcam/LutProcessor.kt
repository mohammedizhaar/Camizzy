package com.vwfndr.clipcam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.asComposeRenderEffect
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.floor

data class CubeLut(
    val size: Int,
    val values: FloatArray,
    val domainMin: FloatArray,
    val domainMax: FloatArray
) {
    fun atlasBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(size * size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size * size)
        for (b in 0 until size) {
            for (g in 0 until size) {
                for (r in 0 until size) {
                    val index = ((b * size + g) * size + r) * 3
                    val red = (values[index].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                    val green = (values[index + 1].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                    val blue = (values[index + 2].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                    pixels[g * size * size + b * size + r] =
                        (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
                }
            }
        }
        bitmap.setPixels(pixels, 0, size * size, 0, 0, size * size, size)
        return bitmap
    }

    fun transform(red: Float, green: Float, blue: Float): Triple<Float, Float, Float> {
        val r = ((red - domainMin[0]) / (domainMax[0] - domainMin[0])).coerceIn(0f, 1f) * (size - 1)
        val g = ((green - domainMin[1]) / (domainMax[1] - domainMin[1])).coerceIn(0f, 1f) * (size - 1)
        val b = ((blue - domainMin[2]) / (domainMax[2] - domainMin[2])).coerceIn(0f, 1f) * (size - 1)
        val r0 = floor(r).toInt()
        val g0 = floor(g).toInt()
        val b0 = floor(b).toInt()
        val r1 = minOf(r0 + 1, size - 1)
        val g1 = minOf(g0 + 1, size - 1)
        val b1 = minOf(b0 + 1, size - 1)
        val rf = r - r0
        val gf = g - g0
        val bf = b - b0
        fun value(rr: Int, gg: Int, bb: Int, channel: Int): Float =
            values[((bb * size + gg) * size + rr) * 3 + channel]
        fun channel(c: Int): Float {
            val c00 = value(r0, g0, b0, c) * (1f - rf) + value(r1, g0, b0, c) * rf
            val c10 = value(r0, g1, b0, c) * (1f - rf) + value(r1, g1, b0, c) * rf
            val c01 = value(r0, g0, b1, c) * (1f - rf) + value(r1, g0, b1, c) * rf
            val c11 = value(r0, g1, b1, c) * (1f - rf) + value(r1, g1, b1, c) * rf
            val low = c00 * (1f - gf) + c10 * gf
            val high = c01 * (1f - gf) + c11 * gf
            return low * (1f - bf) + high * bf
        }
        return Triple(channel(0), channel(1), channel(2))
    }

    fun apply(bitmap: Bitmap): Bitmap {
        val output = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap
            else bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val width = output.width
        val row = IntArray(width)
        for (y in 0 until output.height) {
            output.getPixels(row, 0, width, 0, y, width, 1)
            for (x in row.indices) {
                val color = row[x]
                val result = transform(
                    ((color ushr 16) and 0xFF) / 255f,
                    ((color ushr 8) and 0xFF) / 255f,
                    (color and 0xFF) / 255f
                )
                row[x] = (color and -0x1000000) or
                    ((result.first.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 16) or
                    ((result.second.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 8) or
                    (result.third.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            }
            output.setPixels(row, 0, width, 0, y, width, 1)
        }
        return output
    }
}

object LutProcessor {
    private val cache = mutableMapOf<String, CubeLut>()

    @Synchronized
    fun load(context: Context, filter: FilmFilter): CubeLut? {
        val asset = filter.lutAsset ?: return null
        return cache[asset] ?: parse(context, asset).also { cache[asset] = it }
    }

    private fun parse(context: Context, asset: String): CubeLut {
        var size = 0
        val min = floatArrayOf(0f, 0f, 0f)
        val max = floatArrayOf(1f, 1f, 1f)
        val values = ArrayList<Float>(33 * 33 * 33 * 3)
        context.assets.open("luts/$asset").bufferedReader().use { reader ->
            reader.forEachLine { raw ->
                val line = raw.substringBefore("#").trim()
                if (line.isEmpty()) return@forEachLine
                val parts = line.split(Regex("\\s+"))
                when (parts[0].uppercase()) {
                    "TITLE" -> Unit
                    "LUT_3D_SIZE" -> size = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    "DOMAIN_MIN" -> for (i in 0..2) min[i] = parts.getOrNull(i + 1)?.toFloatOrNull() ?: min[i]
                    "DOMAIN_MAX" -> for (i in 0..2) max[i] = parts.getOrNull(i + 1)?.toFloatOrNull() ?: max[i]
                    else -> if (parts.size >= 3) {
                        val r = parts[0].toFloatOrNull()
                        val g = parts[1].toFloatOrNull()
                        val b = parts[2].toFloatOrNull()
                        if (r != null && g != null && b != null) {
                            values.add(r); values.add(g); values.add(b)
                        }
                    }
                }
            }
        }
        require(size >= 2 && values.size == size * size * size * 3) {
            "Invalid 3D LUT $asset: size=$size values=${values.size}"
        }
        return CubeLut(size, values.toFloatArray(), min, max)
    }

    @RequiresApi(33)
    fun createRenderEffect(context: Context, filter: FilmFilter): RenderEffect? {
        val lut = load(context, filter) ?: return null
        val shader = RuntimeShader(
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
        shader.setInputShader("lut", BitmapShader(atlas, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        shader.setFloatUniform("lutSize", lut.size.toFloat())
        shader.setFloatUniform("domainMin", lut.domainMin[0], lut.domainMin[1], lut.domainMin[2])
        shader.setFloatUniform("domainMax", lut.domainMax[0], lut.domainMax[1], lut.domainMax[2])
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }
}
