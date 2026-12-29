package dev.decaf.launcher.core.blur

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object StackBlurEngine {

    const val BLUR_RADIUS: Int = 14
    const val BLUR_ALGO_VERSION: Int = 1
    const val BLUR_FAILURE_BACKOFF_MS: Long = 30_000L
    const val DEFAULT_BLUR_TINT_ALPHA: Int = 242
    const val FALLBACK_DARK_BLEND_COLOR: Int = 0xFF202850.toInt()
    const val MIN_BLUR_WIDTH: Int = 270
    const val MIN_BLUR_HEIGHT: Int = 600
    const val HORIZON_FRACTION: Float = 0.36f
    const val FEATHER_END_FRACTION: Float = 0.52f
    const val BLUR_VISIBILITY_DEADZONE: Float = 0.001f

    internal const val DEFAULT_MUL_FACTOR: Int = 37283
    internal const val DEFAULT_MUL_SHIFT: Int = 23

    fun computeSecondaryBlurAlpha(scrollProgress: Float): Int {
        if (!scrollProgress.isFinite() || scrollProgress <= BLUR_VISIBILITY_DEADZONE) return 0
        return (255f * scrollProgress).roundToInt().coerceIn(0, 255)
    }

    fun blurPixelsInPlace(pixels: IntArray, width: Int, height: Int, radius: Int = BLUR_RADIUS) {
        if (radius < 1 || width < 1 || height < 1 || pixels.size < width * height) return

        val wm = width - 1
        val hm = height - 1
        val wh = width * height
        val div = radius + radius + 1

        val temp = IntArray(wh)

        val vmin = IntArray(max(width, height))
        val stackR = IntArray(div)
        val stackG = IntArray(div)
        val stackB = IntArray(div)

        val useFastDefaultDiv = radius == BLUR_RADIUS
        val lookup = if (useFastDefaultDiv) {
            null
        } else {
            val divSum = (div + 1) shr 1
            val divSumSq = divSum * divSum
            IntArray(256 * divSumSq) { it / divSumSq }
        }

        val r1 = radius + 1
        for (x in 0 until width) {
            vmin[x] = min(x + r1, wm)
        }

        var yw = 0
        var yi = 0

        for (y in 0 until height) {
            var rinsum = 0
            var ginsum = 0
            var binsum = 0
            var routsum = 0
            var goutsum = 0
            var boutsum = 0
            var rsum = 0
            var gsum = 0
            var bsum = 0

            for (i in -radius..radius) {
                val p = pixels[yi + min(wm, max(i, 0))]
                val sIdx = i + radius
                val sr = (p ushr 16) and 0xFF
                val sg = (p ushr 8) and 0xFF
                val sb = p and 0xFF
                stackR[sIdx] = sr
                stackG[sIdx] = sg
                stackB[sIdx] = sb
                val rbs = r1 - abs(i)
                rsum += sr * rbs
                gsum += sg * rbs
                bsum += sb * rbs
                if (i > 0) {
                    rinsum += sr
                    ginsum += sg
                    binsum += sb
                } else {
                    routsum += sr
                    goutsum += sg
                    boutsum += sb
                }
            }
            var stackpointer = radius

            for (x in 0 until width) {
                val outR: Int
                val outG: Int
                val outB: Int
                if (useFastDefaultDiv) {
                    outR = (rsum * DEFAULT_MUL_FACTOR) ushr DEFAULT_MUL_SHIFT
                    outG = (gsum * DEFAULT_MUL_FACTOR) ushr DEFAULT_MUL_SHIFT
                    outB = (bsum * DEFAULT_MUL_FACTOR) ushr DEFAULT_MUL_SHIFT
                } else {
                    val lut = lookup!!
                    outR = lut[rsum]
                    outG = lut[gsum]
                    outB = lut[bsum]
                }
                temp[yi] = (outR shl 16) or (outG shl 8) or outB

                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum

                var stackstart = stackpointer - radius
                if (stackstart < 0) stackstart += div

                routsum -= stackR[stackstart]
                goutsum -= stackG[stackstart]
                boutsum -= stackB[stackstart]

                val p = pixels[yw + vmin[x]]
                val sr = (p ushr 16) and 0xFF
                val sg = (p ushr 8) and 0xFF
                val sb = p and 0xFF

                stackR[stackstart] = sr
                stackG[stackstart] = sg
                stackB[stackstart] = sb

                rinsum += sr
                ginsum += sg
                binsum += sb

                rsum += rinsum
                gsum += ginsum
                bsum += binsum

                stackpointer++
                if (stackpointer == div) stackpointer = 0

                val nxtR = stackR[stackpointer]
                val nxtG = stackG[stackpointer]
                val nxtB = stackB[stackpointer]

                routsum += nxtR
                goutsum += nxtG
                boutsum += nxtB

                rinsum -= nxtR
                ginsum -= nxtG
                binsum -= nxtB

                yi++
            }
            yw += width
        }

        for (y in 0 until height) {
            vmin[y] = min(y + r1, hm) * width
        }

        for (x in 0 until width) {
            var rinsum = 0
            var ginsum = 0
            var binsum = 0
            var routsum = 0
            var goutsum = 0
            var boutsum = 0
            var rsum = 0
            var gsum = 0
            var bsum = 0
            var yp = -radius * width

            for (i in -radius..radius) {
                yi = max(0, yp) + x
                val sIdx = i + radius
                val c = temp[yi]
                val sr = (c ushr 16) and 0xFF
                val sg = (c ushr 8) and 0xFF
                val sb = c and 0xFF
                stackR[sIdx] = sr
                stackG[sIdx] = sg
                stackB[sIdx] = sb
                val rbs = r1 - abs(i)
                rsum += sr * rbs
                gsum += sg * rbs
                bsum += sb * rbs
                if (i > 0) {
                    rinsum += sr
                    ginsum += sg
                    binsum += sb
                } else {
                    routsum += sr
                    goutsum += sg
                    boutsum += sb
                }
                if (i < hm) {
                    yp += width
                }
            }
            yi = x
            var stackpointer = radius
            for (y in 0 until height) {
                val outR: Int
                val outG: Int
                val outB: Int
                if (useFastDefaultDiv) {
                    outR = (rsum * DEFAULT_MUL_FACTOR) ushr DEFAULT_MUL_SHIFT
                    outG = (gsum * DEFAULT_MUL_FACTOR) ushr DEFAULT_MUL_SHIFT
                    outB = (bsum * DEFAULT_MUL_FACTOR) ushr DEFAULT_MUL_SHIFT
                } else {
                    val lut = lookup!!
                    outR = lut[rsum]
                    outG = lut[gsum]
                    outB = lut[bsum]
                }
                pixels[yi] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB

                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum

                var stackstart = stackpointer - radius
                if (stackstart < 0) stackstart += div

                routsum -= stackR[stackstart]
                goutsum -= stackG[stackstart]
                boutsum -= stackB[stackstart]

                val c = temp[x + vmin[y]]
                val sr = (c ushr 16) and 0xFF
                val sg = (c ushr 8) and 0xFF
                val sb = c and 0xFF

                stackR[stackstart] = sr
                stackG[stackstart] = sg
                stackB[stackstart] = sb

                rinsum += sr
                ginsum += sg
                binsum += sb

                rsum += rinsum
                gsum += ginsum
                bsum += binsum

                stackpointer++
                if (stackpointer == div) stackpointer = 0

                val nxtR = stackR[stackpointer]
                val nxtG = stackG[stackpointer]
                val nxtB = stackB[stackpointer]

                routsum += nxtR
                goutsum += nxtG
                boutsum += nxtB

                rinsum -= nxtR
                ginsum -= nxtG
                binsum -= nxtB

                yi += width
            }
        }
    }

    fun generateBlurredBitmap(
        source: Bitmap,
        screenWidth: Int,
        screenHeight: Int,
        tintColor: Int,
        blurAlpha: Int = DEFAULT_BLUR_TINT_ALPHA,
    ): Bitmap {
        val targetW = max(MIN_BLUR_WIDTH, screenWidth / 4)
        val targetH = max(MIN_BLUR_HEIGHT, screenHeight / 4)

        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        val pixels = IntArray(targetW * targetH)
        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (scaled !== source) scaled.recycle()

        blurPixelsInPlace(pixels, targetW, targetH, BLUR_RADIUS)

        val a = blurAlpha.coerceIn(0, 255)
        if (a < 255) {
            val invA = 255 - a
            val tr = ((tintColor ushr 16) and 0xFF) * invA
            val tg = ((tintColor ushr 8) and 0xFF) * invA
            val tb = (tintColor and 0xFF) * invA
            for (i in pixels.indices) {
                val p = pixels[i]
                val r = (((p ushr 16) and 0xFF) * a + tr + 127) / 255
                val g = (((p ushr 8) and 0xFF) * a + tg + 127) / 255
                val b = ((p and 0xFF) * a + tb + 127) / 255
                pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        return Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        }
    }

    fun fixed64MaskAlphaFactor(yFraction: Float): Float = when {
        yFraction.isNaN() || yFraction <= HORIZON_FRACTION -> 0f
        yFraction >= FEATHER_END_FRACTION -> 1f
        else -> {
            val t = (yFraction - HORIZON_FRACTION) / (FEATHER_END_FRACTION - HORIZON_FRACTION)
            t * t * (3f - 2f * t)
        }
    }

    fun buildSplitFrostedBitmaps(fullBlurred: Bitmap): Pair<Bitmap, Bitmap> {
        val w = fullBlurred.width
        val h = fullBlurred.height
        val src = IntArray(w * h)
        fullBlurred.getPixels(src, 0, w, 0, 0, w, h)

        val bottomPixels = IntArray(w * h)
        val topComplementPixels = IntArray(w * h)
        val denom = max(1, h - 1).toFloat()

        for (y in 0 until h) {
            val frac = y.toFloat() / denom
            val mask64 = fixed64MaskAlphaFactor(frac)
            val comp36 = 1f - mask64
            val a64 = (mask64 * 255f).roundToInt().coerceIn(0, 255)
            val a36 = (comp36 * 255f).roundToInt().coerceIn(0, 255)
            val rowOffset = y * w

            when (a64) {
                0 -> {
                    System.arraycopy(src, rowOffset, topComplementPixels, rowOffset, w)
                }
                255 -> {
                    System.arraycopy(src, rowOffset, bottomPixels, rowOffset, w)
                }
                else -> {
                    val alpha64Bits = a64 shl 24
                    val alpha36Bits = a36 shl 24
                    for (x in 0 until w) {
                        val idx = rowOffset + x
                        val rgb = src[idx] and 0x00FFFFFF
                        bottomPixels[idx] = alpha64Bits or rgb
                        topComplementPixels[idx] = alpha36Bits or rgb
                    }
                }
            }
        }

        val fixed64Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(bottomPixels, 0, w, 0, 0, w, h)
        }
        val complement36Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(topComplementPixels, 0, w, 0, 0, w, h)
        }
        return fixed64Bitmap to complement36Bitmap
    }
}
