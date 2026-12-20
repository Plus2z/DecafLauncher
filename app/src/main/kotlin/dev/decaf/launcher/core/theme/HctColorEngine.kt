package dev.decaf.launcher.core.theme

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color as ComposeColor
import com.materialkolor.dynamiccolor.DynamicColor
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import com.materialkolor.score.Score
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class HctMood(val displayName: String) {
    FOLLOW_SYSTEM("跟随系统"),
    LIGHT_PAPER("纸感浅色"),
    DARK_INK("深邃墨色"),
    EXPRESSIVE_BOLD("浓郁撞色"),
}

enum class SchemeStyle(val displayName: String) {
    TONAL_SPOT("均衡柔和"),
    VIBRANT("鲜明活力"),
    EXPRESSIVE("表现撞色"),
}

data class ContrastAnalysisResult(
    val isExtremelyLight: Boolean,
    val isExtremelyDark: Boolean,
    val preferLightForeground: Boolean,
)

object HctColorEngine {

    const val DEFAULT_SEED_ARGB: Int = 0xFF4F6F62.toInt()
    const val FALLBACK_LIGHT_PLATE: Int = 0xFFE6EBE8.toInt()
    const val FALLBACK_DARK_PLATE: Int = 0xFF1A221E.toInt()
    const val WCAG_LEGIBILITY_THRESHOLD: Double = 3.0

    private val dynamicColors = MaterialDynamicColors()

    private val R_LUM_LUT = DoubleArray(256) { i -> 0.2126 * linearizeChannel(i / 255.0) }
    private val G_LUM_LUT = DoubleArray(256) { i -> 0.7152 * linearizeChannel(i / 255.0) }
    private val B_LUM_LUT = DoubleArray(256) { i -> 0.0722 * linearizeChannel(i / 255.0) }
    private const val WHITE_CONTRAST_NUMERATOR = 1.05
    private const val BLACK_CONTRAST_DENOMINATOR = 0.05 * WCAG_LEGIBILITY_THRESHOLD

    fun extractSeedColors(
        bitmap: Bitmap,
        emphasizeBottomWindowBand: Boolean = true,
        maxResults: Int = 15,
    ): List<Int> {
        val sampleWidth = min(96, max(1, bitmap.width))
        val sampleHeight = min(96, max(1, bitmap.height))
        val scaled = if (bitmap.width != sampleWidth || bitmap.height != sampleHeight) {
            Bitmap.createScaledBitmap(bitmap, sampleWidth, sampleHeight, true)
        } else {
            bitmap
        }

        val pixels = IntArray(sampleWidth * sampleHeight)
        scaled.getPixels(pixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight)

        val weightedPixels = if (emphasizeBottomWindowBand && sampleHeight >= 4) {
            val bandStartY = (sampleHeight * 0.70f).toInt().coerceIn(0, sampleHeight - 1)
            val extraCount = (sampleHeight - bandStartY) * sampleWidth
            IntArray(pixels.size + extraCount).also { out ->
                System.arraycopy(pixels, 0, out, 0, pixels.size)
                System.arraycopy(pixels, bandStartY * sampleWidth, out, pixels.size, extraCount)
            }
        } else {
            pixels
        }

        if (scaled !== bitmap) {
            scaled.recycle()
        }

        val quantized = QuantizerCelebi.quantize(weightedPixels, 128)
        val scored = Score.score(quantized, maxResults, DEFAULT_SEED_ARGB, true)
        return if (scored.isEmpty()) listOf(DEFAULT_SEED_ARGB) else scored
    }

    fun resolveDarkPolarity(
        seedArgb: Int,
        mood: HctMood,
        isSystemDark: Boolean,
    ): Boolean = when (mood) {
        HctMood.FOLLOW_SYSTEM -> isSystemDark
        HctMood.LIGHT_PAPER -> false
        HctMood.DARK_INK -> true
        HctMood.EXPRESSIVE_BOLD -> isSystemDark
    }

    fun computeBottomPlateColor(
        seedArgb: Int,
        mood: HctMood,
        isSystemDark: Boolean = false,
    ): Int {
        val hct = Hct.fromInt(seedArgb)
        val useDark = resolveDarkPolarity(seedArgb, mood, isSystemDark)
        val targetChroma: Double
        val targetTone: Double
        when (mood) {
            HctMood.FOLLOW_SYSTEM -> {
                if (useDark) {
                    targetChroma = hct.chroma.coerceIn(8.0, 24.0)
                    targetTone = hct.tone.coerceIn(10.0, 18.0)
                } else {
                    targetChroma = hct.chroma.coerceIn(8.0, 26.0)
                    targetTone = hct.tone.coerceIn(90.0, 96.0)
                }
            }
            HctMood.LIGHT_PAPER -> {
                targetChroma = hct.chroma.coerceIn(8.0, 26.0)
                targetTone = hct.tone.coerceIn(90.0, 96.0)
            }
            HctMood.DARK_INK -> {
                targetChroma = hct.chroma.coerceIn(8.0, 24.0)
                targetTone = hct.tone.coerceIn(10.0, 18.0)
            }
            HctMood.EXPRESSIVE_BOLD -> {
                targetChroma = hct.chroma.coerceIn(32.0, 54.0)
                targetTone = if (useDark) {
                    hct.tone.coerceIn(24.0, 38.0)
                } else {
                    hct.tone.coerceIn(78.0, 86.0)
                }
            }
        }
        return Hct.from(hct.hue, targetChroma, targetTone).toInt()
    }

    fun isDarkPlate(plateArgb: Int): Boolean {
        val hct = Hct.fromInt(plateArgb)
        return hct.tone < 60.0
    }

    fun buildExpressiveColorScheme(
        seedArgb: Int,
        mood: HctMood,
        style: SchemeStyle,
        isSystemDark: Boolean,
    ): ColorScheme {
        val useDarkScheme = resolveDarkPolarity(seedArgb, mood, isSystemDark)
        val sourceHct = Hct.fromInt(seedArgb)
        val scheme: DynamicScheme = when (style) {
            SchemeStyle.TONAL_SPOT -> SchemeTonalSpot(sourceHct, useDarkScheme, 0.0)
            SchemeStyle.VIBRANT -> SchemeVibrant(sourceHct, useDarkScheme, 0.0)
            SchemeStyle.EXPRESSIVE -> SchemeExpressive(sourceHct, useDarkScheme, 0.0)
        }

        fun c(token: DynamicColor): ComposeColor = ComposeColor(token.getArgb(scheme))

        return if (useDarkScheme) {
            darkColorScheme(
                primary = c(dynamicColors.primary),
                onPrimary = c(dynamicColors.onPrimary),
                primaryContainer = c(dynamicColors.primaryContainer),
                onPrimaryContainer = c(dynamicColors.onPrimaryContainer),
                secondary = c(dynamicColors.secondary),
                onSecondary = c(dynamicColors.onSecondary),
                secondaryContainer = c(dynamicColors.secondaryContainer),
                onSecondaryContainer = c(dynamicColors.onSecondaryContainer),
                tertiary = c(dynamicColors.tertiary),
                onTertiary = c(dynamicColors.onTertiary),
                tertiaryContainer = c(dynamicColors.tertiaryContainer),
                onTertiaryContainer = c(dynamicColors.onTertiaryContainer),
                background = c(dynamicColors.background),
                onBackground = c(dynamicColors.onBackground),
                surface = c(dynamicColors.surface),
                onSurface = c(dynamicColors.onSurface),
                surfaceVariant = c(dynamicColors.surfaceVariant),
                onSurfaceVariant = c(dynamicColors.onSurfaceVariant),
                surfaceContainerLowest = c(dynamicColors.surfaceContainerLowest),
                surfaceContainerLow = c(dynamicColors.surfaceContainerLow),
                surfaceContainer = c(dynamicColors.surfaceContainer),
                surfaceContainerHigh = c(dynamicColors.surfaceContainerHigh),
                surfaceContainerHighest = c(dynamicColors.surfaceContainerHighest),
                outline = c(dynamicColors.outline),
                outlineVariant = c(dynamicColors.outlineVariant),
                error = c(dynamicColors.error),
                onError = c(dynamicColors.onError),
            )
        } else {
            lightColorScheme(
                primary = c(dynamicColors.primary),
                onPrimary = c(dynamicColors.onPrimary),
                primaryContainer = c(dynamicColors.primaryContainer),
                onPrimaryContainer = c(dynamicColors.onPrimaryContainer),
                secondary = c(dynamicColors.secondary),
                onSecondary = c(dynamicColors.onSecondary),
                secondaryContainer = c(dynamicColors.secondaryContainer),
                onSecondaryContainer = c(dynamicColors.onSecondaryContainer),
                tertiary = c(dynamicColors.tertiary),
                onTertiary = c(dynamicColors.onTertiary),
                tertiaryContainer = c(dynamicColors.tertiaryContainer),
                onTertiaryContainer = c(dynamicColors.onTertiaryContainer),
                background = c(dynamicColors.background),
                onBackground = c(dynamicColors.onBackground),
                surface = c(dynamicColors.surface),
                onSurface = c(dynamicColors.onSurface),
                surfaceVariant = c(dynamicColors.surfaceVariant),
                onSurfaceVariant = c(dynamicColors.onSurfaceVariant),
                surfaceContainerLowest = c(dynamicColors.surfaceContainerLowest),
                surfaceContainerLow = c(dynamicColors.surfaceContainerLow),
                surfaceContainer = c(dynamicColors.surfaceContainer),
                surfaceContainerHigh = c(dynamicColors.surfaceContainerHigh),
                surfaceContainerHighest = c(dynamicColors.surfaceContainerHighest),
                outline = c(dynamicColors.outline),
                outlineVariant = c(dynamicColors.outlineVariant),
                error = c(dynamicColors.error),
                onError = c(dynamicColors.onError),
            )
        }
    }

    fun analyzeRegionContrast(
        bitmap: Bitmap,
        startFraction: Float,
        endFraction: Float,
    ): ContrastAnalysisResult {
        val w = min(64, max(1, bitmap.width))
        val h = min(96, max(1, bitmap.height))
        val scaled = if (bitmap.width != w || bitmap.height != h) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }
        val yStart = (h * startFraction.coerceIn(0f, 1f)).roundToInt().coerceIn(0, h - 1)
        val yEnd = (h * endFraction.coerceIn(0f, 1f)).roundToInt().coerceIn(yStart + 1, h)
        val rowCount = yEnd - yStart
        val pixels = IntArray(w * rowCount)
        scaled.getPixels(pixels, 0, w, 0, yStart, w, rowCount)
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        return evaluatePixelArrayContrast(pixels)
    }

    fun evaluatePixelArrayContrast(pixels: IntArray): ContrastAnalysisResult {
        if (pixels.isEmpty()) {
            return ContrastAnalysisResult(
                isExtremelyLight = false,
                isExtremelyDark = false,
                preferLightForeground = true,
            )
        }
        var whiteLegible = 0
        var blackLegible = 0

        for (argb in pixels) {
            val lum = R_LUM_LUT[(argb ushr 16) and 0xFF] +
                G_LUM_LUT[(argb ushr 8) and 0xFF] +
                B_LUM_LUT[argb and 0xFF]
            val lumWithOffset = lum + 0.05
            if (lumWithOffset * WCAG_LEGIBILITY_THRESHOLD <= WHITE_CONTRAST_NUMERATOR) {
                whiteLegible++
            }
            if (lumWithOffset >= BLACK_CONTRAST_DENOMINATOR) {
                blackLegible++
            }
        }

        val total = pixels.size
        val whiteIllegible = total - whiteLegible
        val blackIllegible = total - blackLegible
        val whiteUnreadable = whiteLegible <= whiteIllegible
        val blackUnreadable = blackLegible <= blackIllegible

        return ContrastAnalysisResult(
            isExtremelyLight = whiteUnreadable,
            isExtremelyDark = blackUnreadable,
            preferLightForeground = !whiteUnreadable,
        )
    }

    fun wcagContrast(foregroundArgb: Int, backgroundArgb: Int): Double {
        val l1 = relativeLuminance(foregroundArgb)
        val l2 = relativeLuminance(backgroundArgb)
        val bright = max(l1, l2)
        val dark = min(l1, l2)
        return (bright + 0.05) / (dark + 0.05)
    }

    fun relativeLuminance(argb: Int): Double =
        R_LUM_LUT[(argb ushr 16) and 0xFF] +
            G_LUM_LUT[(argb ushr 8) and 0xFF] +
            B_LUM_LUT[argb and 0xFF]

    private fun linearizeChannel(channel: Double): Double =
        if (channel <= 0.03928) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
}
