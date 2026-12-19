package dev.decaf.launcher.ui.clock

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctColorEngine

val SupportedDialShapes: List<ExpressiveIconShape> = listOf(
    ExpressiveIconShape.COOKIE_9,
    ExpressiveIconShape.CLOVER_4,
    ExpressiveIconShape.SOFT_BURST,
    ExpressiveIconShape.CIRCLE,
)

fun normalizeDialShape(shape: ExpressiveIconShape): ExpressiveIconShape =
    if (shape in SupportedDialShapes) shape else ExpressiveIconShape.COOKIE_9

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun ExpressiveIconShape.toDialPolygon(): RoundedPolygon = when (normalizeDialShape(this)) {
    ExpressiveIconShape.CIRCLE -> MaterialShapes.Circle
    ExpressiveIconShape.COOKIE_9 -> MaterialShapes.Cookie9Sided
    ExpressiveIconShape.CLOVER_4 -> MaterialShapes.Clover4Leaf
    ExpressiveIconShape.SOFT_BURST -> MaterialShapes.SoftBurst
    else -> MaterialShapes.Cookie9Sided
}

@Composable
fun rememberVariableClockFontFamily(
    weight: Int,
    width: Float = 100f,
    opticalSizeSp: Float = 36f,
    grade: Int = 0,
    roundness: Float = 0f,
): FontFamily {
    val safeWeight = weight.coerceIn(100, 1000)
    val safeWidth = width.coerceIn(25f, 151f)
    val safeOpsz = opticalSizeSp.coerceIn(8f, 144f)
    val safeGrade = grade.coerceIn(-200, 150)
    val safeRound = roundness.coerceIn(0f, 100f)

    return remember(safeWeight, safeWidth, safeOpsz, safeGrade, safeRound) {
        FontFamily(
            Font(
                familyName = DeviceFontFamilyName("sans-serif"),
                weight = FontWeight(safeWeight),
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(safeWeight),
                    FontVariation.width(safeWidth),
                    FontVariation.opticalSizing(safeOpsz.sp),
                    FontVariation.grade(safeGrade),
                    FontVariation.Setting("ROND", safeRound),
                ),
            ),
        )
    }
}

fun resolveSculpturalAccentColor(
    colorScheme: ColorScheme,
    isLightRegion: Boolean,
): Color {
    val refBg = if (isLightRegion) android.graphics.Color.WHITE else android.graphics.Color.BLACK
    val candidates = listOf(
        colorScheme.primary,
        colorScheme.primaryContainer,
        colorScheme.tertiary,
        colorScheme.onPrimaryContainer,
    )
    return candidates.firstOrNull { candidate ->
        HctColorEngine.wcagContrast(candidate.toArgb(), refBg) >= HctColorEngine.WCAG_LEGIBILITY_THRESHOLD
    } ?: if (isLightRegion) colorScheme.onPrimaryContainer else colorScheme.primaryContainer
}
