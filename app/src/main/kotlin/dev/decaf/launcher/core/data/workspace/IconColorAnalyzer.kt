package dev.decaf.launcher.core.data.workspace

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.materialkolor.hct.Hct
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class IconColorGroup(
    val displayName: String,
    val hueStartDeg: Float,
    val isChromatic: Boolean,
) {
    RED("红色系", 325f, true),
    ORANGE("橙色系", 16f, true),
    YELLOW("黄色系", 44f, true),
    GREEN("绿色系", 72f, true),
    BLUE("蓝色系", 166f, true),
    PURPLE("紫色系", 252f, true),
    LIGHT_NEUTRAL("浅色系", 0f, false),
    DARK_NEUTRAL("深色系", 0f, false),
}

@Immutable
data class IconColorSignature(
    val group: IconColorGroup,
    val primaryHue: Float,
    val unwrappedGroupHue: Float,
    val saturation: Float,
    val tone: Float,
    val dominantArgb: Int,
)

object IconColorAnalyzer {

    const val SAMPLE_SIZE: Int = 36

    private const val HUE_BIN_COUNT = 72
    private const val HUE_BIN_DEG = 360f / HUE_BIN_COUNT
    private const val MIN_ALPHA = 128
    private const val OUTER_RADIUS_FACTOR = 0.46f
    private const val INNER_RADIUS_FACTOR = 0.35f
    private const val INNER_SPATIAL_WEIGHT = 1.5f
    private const val OUTER_SPATIAL_WEIGHT = 1.0f
    private const val CHROMATIC_MIN_SATURATION = 0.18f
    private const val CHROMATIC_MIN_VALUE = 0.16f
    private const val WHITE_HIGH_VALUE = 0.94f
    private const val WHITE_LOW_SATURATION = 0.10f
    private const val CHROMATIC_MIN_HCT_CHROMA = 14.0
    private const val CHROMATIC_RATIO_THRESHOLD = 0.22f
    private const val CHROMATIC_RATIO_RELAXED = 0.15f
    private const val CHROMATIC_PEAK_SAT_RELAXED = 0.48f
    private const val LIGHT_NEUTRAL_TONE_THRESHOLD = 55.0

    private val FALLBACK_SIGNATURE = IconColorSignature(
        group = IconColorGroup.DARK_NEUTRAL,
        primaryHue = 0f,
        unwrappedGroupHue = 0f,
        saturation = 0f,
        tone = 0f,
        dominantArgb = 0xFF000000.toInt(),
    )

    fun classifyHue(hueDeg: Float): IconColorGroup {
        val h = normalizeHue(hueDeg)
        return when {
            h >= 325f || h < 16f -> IconColorGroup.RED
            h < 44f -> IconColorGroup.ORANGE
            h < 72f -> IconColorGroup.YELLOW
            h < 166f -> IconColorGroup.GREEN
            h < 252f -> IconColorGroup.BLUE
            else -> IconColorGroup.PURPLE
        }
    }

    fun unwrapGroupHue(hueDeg: Float, group: IconColorGroup): Float {
        if (!group.isChromatic) return 0f
        return normalizeHue(hueDeg - group.hueStartDeg)
    }

    fun analyzeBitmap(bitmap: Bitmap): IconColorSignature {
        if (bitmap.width <= 0 || bitmap.height <= 0 || bitmap.isRecycled) {
            return FALLBACK_SIGNATURE
        }
        val sampleWidth = min(SAMPLE_SIZE, max(1, bitmap.width))
        val sampleHeight = min(SAMPLE_SIZE, max(1, bitmap.height))
        val scaled = if (bitmap.width != sampleWidth || bitmap.height != sampleHeight) {
            Bitmap.createScaledBitmap(bitmap, sampleWidth, sampleHeight, true)
        } else {
            bitmap
        }
        val pixels = IntArray(sampleWidth * sampleHeight)
        return try {
            scaled.getPixels(pixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight)
            analyzePixels(pixels, sampleWidth, sampleHeight)
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
        }
    }

    fun analyzePixels(
        pixels: IntArray,
        width: Int,
        height: Int,
    ): IconColorSignature {
        if (width <= 0 || height <= 0 || pixels.size < width * height) {
            return FALLBACK_SIGNATURE
        }

        val result = scanPixels(pixels, width, height, applyCircularMask = true)
        return result ?: scanPixels(pixels, width, height, applyCircularMask = false) ?: FALLBACK_SIGNATURE
    }

    private fun scanPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        applyCircularMask: Boolean,
    ): IconColorSignature? {
        val cx = (width - 1) / 2f
        val cy = (height - 1) / 2f
        val maxDim = max(width, height).toFloat()
        val outerRadius = maxDim * OUTER_RADIUS_FACTOR
        val innerRadius = maxDim * INNER_RADIUS_FACTOR

        val hueBins = FloatArray(HUE_BIN_COUNT)
        val binWeightSum = FloatArray(HUE_BIN_COUNT)
        val binSatSum = FloatArray(HUE_BIN_COUNT)
        val binRSum = FloatArray(HUE_BIN_COUNT)
        val binGSum = FloatArray(HUE_BIN_COUNT)
        val binBSum = FloatArray(HUE_BIN_COUNT)

        var totalOpaqueWeight = 0f
        var chromaticWeight = 0f
        var achromaticWeight = 0f
        var achromaticRSum = 0f
        var achromaticGSum = 0f
        var achromaticBSum = 0f
        var allRSum = 0f
        var allGSum = 0f
        var allBSum = 0f

        for (y in 0 until height) {
            val rowOffset = y * width
            val dy = y - cy
            for (x in 0 until width) {
                val argb = pixels[rowOffset + x]
                val alpha = (argb ushr 24) and 0xFF
                if (alpha < MIN_ALPHA) continue

                val rDist = hypot(x - cx, dy)
                if (applyCircularMask && rDist > outerRadius) continue

                val spatialWeight = if (rDist <= innerRadius) INNER_SPATIAL_WEIGHT else OUTER_SPATIAL_WEIGHT
                val r8 = (argb ushr 16) and 0xFF
                val g8 = (argb ushr 8) and 0xFF
                val b8 = argb and 0xFF

                totalOpaqueWeight += spatialWeight
                allRSum += r8 * spatialWeight
                allGSum += g8 * spatialWeight
                allBSum += b8 * spatialWeight

                val rNorm = r8 / 255f
                val gNorm = g8 / 255f
                val bNorm = b8 / 255f
                val maxC = max(rNorm, max(gNorm, bNorm))
                val minC = min(rNorm, min(gNorm, bNorm))
                val delta = maxC - minC
                val sat = if (maxC > 0f) delta / maxC else 0f
                val value = maxC

                val isChromaticPixel = sat >= CHROMATIC_MIN_SATURATION &&
                    value >= CHROMATIC_MIN_VALUE &&
                    !(value > WHITE_HIGH_VALUE && sat < WHITE_LOW_SATURATION)

                if (isChromaticPixel && delta > 0f) {
                    val hue = computeHueDeg(rNorm, gNorm, bNorm, maxC, delta)
                    val bin = ((hue / HUE_BIN_DEG).toInt() % HUE_BIN_COUNT + HUE_BIN_COUNT) % HUE_BIN_COUNT
                    val chromaVote = spatialWeight * (0.35f + 0.65f * sat)
                    chromaticWeight += spatialWeight
                    hueBins[bin] += chromaVote
                    binWeightSum[bin] += chromaVote
                    binSatSum[bin] += sat * chromaVote
                    binRSum[bin] += r8 * chromaVote
                    binGSum[bin] += g8 * chromaVote
                    binBSum[bin] += b8 * chromaVote
                } else {
                    achromaticWeight += spatialWeight
                    achromaticRSum += r8 * spatialWeight
                    achromaticGSum += g8 * spatialWeight
                    achromaticBSum += b8 * spatialWeight
                }
            }
        }

        if (totalOpaqueWeight <= 0f) return null

        val smoothed = FloatArray(HUE_BIN_COUNT)
        var peakBin = 0
        var peakSmoothed = -1f
        for (i in 0 until HUE_BIN_COUNT) {
            val prev = hueBins[(i + HUE_BIN_COUNT - 1) % HUE_BIN_COUNT]
            val curr = hueBins[i]
            val next = hueBins[(i + 1) % HUE_BIN_COUNT]
            val score = 0.25f * prev + 0.50f * curr + 0.25f * next
            smoothed[i] = score
            if (score > peakSmoothed) {
                peakSmoothed = score
                peakBin = i
            }
        }

        var peakWeight = 0f
        var peakSatSum = 0f
        var peakRSum = 0f
        var peakGSum = 0f
        var peakBSum = 0f
        var sinSum = 0.0
        var cosSum = 0.0

        for (offset in -1..1) {
            val bin = (peakBin + offset + HUE_BIN_COUNT) % HUE_BIN_COUNT
            val w = binWeightSum[bin]
            if (w <= 0f) continue
            peakWeight += w
            peakSatSum += binSatSum[bin]
            peakRSum += binRSum[bin]
            peakGSum += binGSum[bin]
            peakBSum += binBSum[bin]
            val centerRad = ((bin + 0.5f) * HUE_BIN_DEG) * (PI / 180.0)
            sinSum += sin(centerRad) * w
            cosSum += cos(centerRad) * w
        }

        val chromaticRatio = chromaticWeight / totalOpaqueWeight
        if (peakWeight > 0f) {
            val peakSat = (peakSatSum / peakWeight).coerceIn(0f, 1f)
            val peakArgb = packOpaqueArgb(
                r = (peakRSum / peakWeight).roundToInt(),
                g = (peakGSum / peakWeight).roundToInt(),
                b = (peakBSum / peakWeight).roundToInt(),
            )
            val peakHct = Hct.fromInt(peakArgb)
            val isChromaticIcon = peakHct.chroma >= CHROMATIC_MIN_HCT_CHROMA && (
                chromaticRatio >= CHROMATIC_RATIO_THRESHOLD ||
                    (chromaticRatio >= CHROMATIC_RATIO_RELAXED && peakSat >= CHROMATIC_PEAK_SAT_RELAXED)
                )
            if (isChromaticIcon) {
                val peakHue = normalizeHue((atan2(sinSum, cosSum) * (180.0 / PI)).toFloat())
                val group = classifyHue(peakHue)
                return IconColorSignature(
                    group = group,
                    primaryHue = peakHue,
                    unwrappedGroupHue = unwrapGroupHue(peakHue, group),
                    saturation = peakSat,
                    tone = peakHct.tone.toFloat(),
                    dominantArgb = peakArgb,
                )
            }
        }

        val neutralArgb = if (achromaticWeight > 0f) {
            packOpaqueArgb(
                r = (achromaticRSum / achromaticWeight).roundToInt(),
                g = (achromaticGSum / achromaticWeight).roundToInt(),
                b = (achromaticBSum / achromaticWeight).roundToInt(),
            )
        } else {
            packOpaqueArgb(
                r = (allRSum / totalOpaqueWeight).roundToInt(),
                g = (allGSum / totalOpaqueWeight).roundToInt(),
                b = (allBSum / totalOpaqueWeight).roundToInt(),
            )
        }
        val neutralHct = Hct.fromInt(neutralArgb)
        val neutralGroup = if (neutralHct.tone >= LIGHT_NEUTRAL_TONE_THRESHOLD) {
            IconColorGroup.LIGHT_NEUTRAL
        } else {
            IconColorGroup.DARK_NEUTRAL
        }
        return IconColorSignature(
            group = neutralGroup,
            primaryHue = 0f,
            unwrappedGroupHue = 0f,
            saturation = 0f,
            tone = neutralHct.tone.toFloat(),
            dominantArgb = neutralArgb,
        )
    }

    private fun computeHueDeg(
        r: Float,
        g: Float,
        b: Float,
        maxC: Float,
        delta: Float,
    ): Float {
        val raw = when (maxC) {
            r -> ((g - b) / delta) % 6f
            g -> ((b - r) / delta) + 2f
            else -> ((r - g) / delta) + 4f
        }
        return normalizeHue(raw * 60f)
    }

    private fun normalizeHue(hueDeg: Float): Float {
        val mod = hueDeg % 360f
        return if (mod < 0f) mod + 360f else mod
    }

    private fun packOpaqueArgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or
            (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or
            b.coerceIn(0, 255)
}

class IconColorSignatureCache {
    @Volatile
    private var lastRevision: Long = Long.MIN_VALUE
    private val cache = ConcurrentHashMap<String, IconColorSignature>()

    @Synchronized
    private fun ensureRevision(revision: Long) {
        if (revision != lastRevision) {
            cache.clear()
            lastRevision = revision
        }
    }

    suspend fun getOrCompute(
        revision: Long,
        cacheKey: String,
        compute: suspend () -> IconColorSignature,
    ): IconColorSignature {
        ensureRevision(revision)
        cache[cacheKey]?.let { return it }
        val computed = compute()
        if (revision == lastRevision) {
            cache[cacheKey] = computed
        }
        return computed
    }

    fun clear() {
        cache.clear()
        lastRevision = Long.MIN_VALUE
    }
}
