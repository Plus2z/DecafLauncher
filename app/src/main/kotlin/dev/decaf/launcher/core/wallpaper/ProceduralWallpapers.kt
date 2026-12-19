package dev.decaf.launcher.core.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader

data class ProceduralPreset(
    val id: String,
    val title: String,
    val colors: IntArray,
    val accentColor: Int,
    val isGeometric: Boolean = false,
)

object ProceduralWallpapers {

    val presets: List<ProceduralPreset> = listOf(
        ProceduralPreset(
            id = "morning_mist",
            title = "晨雾山岚",
            colors = intArrayOf(0xFFDCE6E0.toInt(), 0xFF9EB5A8.toInt(), 0xFF4F6F62.toInt()),
            accentColor = 0xFFEFF4F0.toInt(),
        ),
        ProceduralPreset(
            id = "terracotta_dune",
            title = "赤陶沙丘",
            colors = intArrayOf(0xFFF3DFC8.toInt(), 0xFFD99A6C.toInt(), 0xFF8C4A32.toInt()),
            accentColor = 0xFFFBEAD6.toInt(),
        ),
        ProceduralPreset(
            id = "nordic_fjord",
            title = "极地峡湾",
            colors = intArrayOf(0xFFD5E3EC.toInt(), 0xFF6B93AD.toInt(), 0xFF234257.toInt()),
            accentColor = 0xFFEAF3F8.toInt(),
        ),
        ProceduralPreset(
            id = "bauhaus_studio",
            title = "几何画室",
            colors = intArrayOf(0xFFF2ECE1.toInt(), 0xFFE0B45A.toInt(), 0xFF335C81.toInt()),
            accentColor = 0xFFC75B39.toInt(),
            isGeometric = true,
        ),
        ProceduralPreset(
            id = "twilight_bloom",
            title = "暮色微薰",
            colors = intArrayOf(0xFFDFD5EE.toInt(), 0xFF8C72B8.toInt(), 0xFF2D2352.toInt()),
            accentColor = 0xFFF5D0D8.toInt(),
        ),
        ProceduralPreset(
            id = "espresso_velvet",
            title = "深烘丝绒",
            colors = intArrayOf(0xFF3E2D26.toInt(), 0xFF6A4D3E.toInt(), 0xFF1F1613.toInt()),
            accentColor = 0xFFDAB997.toInt(),
        ),
    )

    fun findById(id: String): ProceduralPreset =
        presets.firstOrNull { it.id == id } ?: presets.first()

    fun render(id: String, width: Int, height: Int): Bitmap {
        val w = width.coerceIn(128, 1440)
        val h = height.coerceIn(128, 2560)
        val preset = findById(id)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                w * 0.35f,
                h.toFloat(),
                preset.colors,
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        if (preset.isGeometric) {
            drawGeometricComposition(canvas, w.toFloat(), h.toFloat(), preset)
        } else {
            drawOrganicGlow(canvas, w.toFloat(), h.toFloat(), preset)
        }

        applySubtleDitherGrain(bitmap)
        return bitmap
    }

    private fun drawOrganicGlow(canvas: Canvas, w: Float, h: Float, preset: ProceduralPreset) {
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = RadialGradient(
                w * 0.72f,
                h * 0.30f,
                w * 0.85f,
                intArrayOf(
                    (preset.accentColor and 0x00FFFFFF) or (0x88 shl 24),
                    preset.accentColor and 0x00FFFFFF,
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        val ridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = (preset.colors.last() and 0x00FFFFFF) or (0x44 shl 24)
        }
        canvas.drawCircle(w * 0.2f, h * 0.85f, w * 0.65f, ridgePaint)
    }

    private fun drawGeometricComposition(canvas: Canvas, w: Float, h: Float, preset: ProceduralPreset) {
        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = preset.accentColor
        }
        canvas.drawCircle(w * 0.72f, h * 0.38f, w * 0.24f, circlePaint)

        val archPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = preset.colors[2]
        }
        canvas.drawRoundRect(
            w * 0.12f,
            h * 0.42f,
            w * 0.52f,
            h * 0.92f,
            w * 0.20f,
            w * 0.20f,
            archPaint,
        )

        val warmBlockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = (preset.colors[1] and 0x00FFFFFF) or (0xCC shl 24)
        }
        canvas.drawCircle(w * 0.28f, h * 0.24f, w * 0.14f, warmBlockPaint)
    }

    private fun applySubtleDitherGrain(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        var state = 0x9E3779B9.toInt()
        for (i in pixels.indices) {
            state = state * 1664525 + 1013904223
            val delta = ((state ushr 29) and 0x03) - 1
            val c = pixels[i]
            val r = (((c ushr 16) and 0xFF) + delta).coerceIn(0, 255)
            val g = (((c ushr 8) and 0xFF) + delta).coerceIn(0, 255)
            val b = ((c and 0xFF) + delta).coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }
}
