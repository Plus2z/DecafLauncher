package dev.decaf.launcher.core.wallpaper

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctColorEngine
import dev.decaf.launcher.core.theme.HctMood
import dev.decaf.launcher.core.theme.SchemeStyle
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

enum class WallpaperMode(val displayName: String) {
    EDITORIAL_WINDOW("36% 视窗"),
    PORTRAIT_FULL_SCREEN("竖屏全屏"),
    SYSTEM_PASS_THROUGH("跟随系统"),
}

enum class WindowBorderStyle(val displayName: String) {
    EDGE_TO_EDGE("无界地平线"),
    FRAMED_GALLERY("美术馆画框"),
}

enum class WindowAspectPreset(val displayName: String, val ratio: Float?) {
    AUTO_36_PERCENT("36% 自适应", null),
    RATIO_3_2("3:2", 1.5f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_16_10("16:10", 1.6f),
}

enum class ClockStyleId(val displayName: String) {
    HORIZON_PILL("骑缝胶囊"),
    EDITORIAL_SWISS("瑞士分栏"),
    CONDENSED_POSTER("窄幅海报"),
    SHAPE_DIAL("几何表盘"),
    SCULPTURAL_DUO_TONE("雕塑双色"),
    MINIMAL_CORNER("极简角落"),
    NONE("纯享隐藏"),
}

@Immutable
data class WallpaperConfig(
    val mode: WallpaperMode = WallpaperMode.EDITORIAL_WINDOW,
    val borderStyle: WindowBorderStyle = WindowBorderStyle.EDGE_TO_EDGE,
    val aspectPreset: WindowAspectPreset = WindowAspectPreset.AUTO_36_PERCENT,
    val mood: HctMood = HctMood.LIGHT_PAPER,
    val schemeStyle: SchemeStyle = SchemeStyle.TONAL_SPOT,
    val fixed64FrostedMaskEnabled: Boolean = false,
    val secondaryBlurEnabled: Boolean = true,
    val proceduralId: String = "morning_mist",
    val customImagePath: String? = null,
    val selectedSeedArgb: Int = HctColorEngine.DEFAULT_SEED_ARGB,
    val candidateSeeds: List<Int> = listOf(HctColorEngine.DEFAULT_SEED_ARGB),
    val syncToSystemWallpaper: Boolean = true,
    val syncLockScreen: Boolean = false,
    val clockDialShape: ExpressiveIconShape = ExpressiveIconShape.COOKIE_9,
)

@Immutable
data class WallpaperRenderBundle(
    val config: WallpaperConfig = WallpaperConfig(),
    val primaryImage: ImageBitmap? = null,
    val fullBlurImage: ImageBitmap? = null,
    val fixed64BlurImage: ImageBitmap? = null,
    val top36ComplementImage: ImageBitmap? = null,
    val bottomPlateColor: Int = HctColorEngine.FALLBACK_LIGHT_PLATE,
    val isDarkPlate: Boolean = false,
    val isLightStatusBarIcons: Boolean = true,
    val isLightNavBarIcons: Boolean = true,
)

data class CropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

object WallpaperCropMath {

    const val DEFAULT_WINDOW_HEIGHT_RATIO: Float = 0.36f
    const val MAX_DECODE_EDGE_PX: Int = 6144
    const val MAX_CROPPER_ZOOM: Float = 10f
    const val ASPECT_RATIO_TOLERANCE: Float = 0.005f

    fun computeWindowHeight(
        screenWidth: Int,
        screenHeight: Int,
        preset: WindowAspectPreset = WindowAspectPreset.AUTO_36_PERCENT,
    ): Int {
        if (screenWidth <= 0 || screenHeight <= 0) return 0
        val presetRatio = preset.ratio
        if (presetRatio != null && presetRatio > 0f) {
            val h = floor(screenWidth / presetRatio).toInt()
            if (h in 1 until screenHeight) return h
        }
        return floor(screenHeight * DEFAULT_WINDOW_HEIGHT_RATIO).toInt().coerceIn(1, screenHeight)
    }

    fun computeCenterCropRect(
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Int,
        dstHeight: Int,
    ): CropRect {
        if (srcWidth <= 0 || srcHeight <= 0 || dstWidth <= 0 || dstHeight <= 0) {
            return CropRect(0, 0, max(0, srcWidth), max(0, srcHeight))
        }
        val scale = max(
            dstWidth.toFloat() / srcWidth.toFloat(),
            dstHeight.toFloat() / srcHeight.toFloat(),
        )
        val cropW = min(floor(dstWidth / scale).toInt(), srcWidth).coerceAtLeast(1)
        val cropH = min(floor(dstHeight / scale).toInt(), srcHeight).coerceAtLeast(1)
        val x0 = max(0, floor((srcWidth - cropW) / 2f).toInt())
        val y0 = max(0, floor((srcHeight - cropH) / 2f).toInt())
        return CropRect(
            left = x0,
            top = y0,
            right = min(srcWidth, x0 + cropW),
            bottom = min(srcHeight, y0 + cropH),
        )
    }

    fun computeInSampleSize(
        outWidth: Int,
        outHeight: Int,
        reqWidth: Int,
        reqHeight: Int,
        maxEdge: Int = MAX_DECODE_EDGE_PX,
    ): Int {
        if (outWidth <= 0 || outHeight <= 0) return 1
        val safeReqW = max(1, reqWidth)
        val safeReqH = max(1, reqHeight)
        val safeMaxEdge = max(1, maxEdge)
        var inSampleSize = 1

        val halfH = outHeight / 2
        val halfW = outWidth / 2
        while (
            (halfH / inSampleSize > safeReqH && halfW / inSampleSize > safeReqW) ||
            (outWidth / inSampleSize > safeMaxEdge) ||
            (outHeight / inSampleSize > safeMaxEdge)
        ) {
            inSampleSize *= 2
        }
        return inSampleSize
    }
}
