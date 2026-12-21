package dev.decaf.launcher.core.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.asImageBitmap
import dev.decaf.launcher.core.blur.StackBlurEngine
import dev.decaf.launcher.core.theme.HctColorEngine
import kotlin.math.roundToInt

data class CompositionMetrics(
    val screenWidth: Int,
    val screenHeight: Int,
    val density: Float,
    val statusBarTopPx: Float,
)

data class FramedWindowRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val cornerRadiusPx: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

data class ComposedRenderResult(
    val bundle: WallpaperRenderBundle,
    val croppedPrimaryBitmap: Bitmap?,
    val fixed64BlurBitmap: Bitmap?,
)

object WallpaperCompositor {

    const val FRAMED_INSET_X_DP: Float = 16f
    const val FRAMED_INSET_TOP_EXTRA_DP: Float = 12f
    const val FRAMED_CORNER_RADIUS_DP: Float = 28f
    const val EDGE_FEATHER_DP: Float = 12f
    const val PORTRAIT_MASK_START_FRACTION: Float = 0.36f
    const val PORTRAIT_MASK_MID_STOP: Float = 0.32f
    const val PORTRAIT_MASK_MID_ALPHA: Float = 0.72f
    const val PORTRAIT_MASK_END_ALPHA: Float = 0.96f

    fun computeFramedWindowRect(
        metrics: CompositionMetrics,
        windowHeight: Float,
    ): FramedWindowRect {
        val safeDensity = metrics.density.coerceAtLeast(0.1f)
        val insetX = FRAMED_INSET_X_DP * safeDensity
        val insetTop = metrics.statusBarTopPx.coerceAtLeast(0f) + FRAMED_INSET_TOP_EXTRA_DP * safeDensity
        val frameW = (metrics.screenWidth.toFloat() - insetX * 2f).coerceAtLeast(1f)
        val frameH = (windowHeight - insetTop).coerceAtLeast(1f)
        val cornerPx = FRAMED_CORNER_RADIUS_DP * safeDensity
        return FramedWindowRect(
            left = insetX,
            top = insetTop,
            width = frameW,
            height = frameH,
            cornerRadiusPx = cornerPx,
        )
    }

    fun computeEdgeFeatherPx(
        density: Float,
        windowHeight: Float,
    ): Float = (EDGE_FEATHER_DP * density.coerceAtLeast(0.1f)).coerceAtMost(windowHeight * 0.2f)

    fun computeTargetCropSize(
        metrics: CompositionMetrics,
        config: WallpaperConfig,
    ): Pair<Int, Int> {
        val w = metrics.screenWidth.coerceAtLeast(1)
        val h = metrics.screenHeight.coerceAtLeast(1)
        return when (config.mode) {
            WallpaperMode.EDITORIAL_WINDOW -> {
                val windowH = WallpaperCropMath.computeWindowHeight(w, h, config.aspectPreset)
                if (config.borderStyle == WindowBorderStyle.FRAMED_GALLERY) {
                    val framed = computeFramedWindowRect(metrics, windowH.toFloat())
                    framed.width.roundToInt().coerceAtLeast(1) to framed.height.roundToInt().coerceAtLeast(1)
                } else {
                    w to windowH.coerceAtLeast(1)
                }
            }
            WallpaperMode.PORTRAIT_FULL_SCREEN,
            WallpaperMode.SYSTEM_PASS_THROUGH -> w to h
        }
    }

    fun cropPrimaryBitmap(
        rawSource: Bitmap,
        config: WallpaperConfig,
        metrics: CompositionMetrics,
    ): Bitmap {
        val (dstW, dstH) = computeTargetCropSize(metrics, config)
        val cropRect = WallpaperCropMath.computeCropRect(
            srcWidth = rawSource.width,
            srcHeight = rawSource.height,
            dstWidth = dstW,
            dstHeight = dstH,
            zoom = config.cropZoom,
            offsetX = config.cropOffsetX,
            offsetY = config.cropOffsetY,
        )
        return Bitmap.createBitmap(
            rawSource,
            cropRect.left,
            cropRect.top,
            cropRect.width,
            cropRect.height,
        )
    }

    fun composeFullScreenBitmap(
        primaryCropped: Bitmap,
        config: WallpaperConfig,
        plateColor: Int,
        metrics: CompositionMetrics,
        fixed64Overlay: Bitmap? = null,
    ): Bitmap {
        val screenWidth = metrics.screenWidth.coerceAtLeast(1)
        val screenHeight = metrics.screenHeight.coerceAtLeast(1)
        val out = Bitmap.createBitmap(screenWidth, screenHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val opaquePlate = plateColor or (0xFF shl 24)
        val plateRgb = plateColor and 0x00FFFFFF

        when (config.mode) {
            WallpaperMode.EDITORIAL_WINDOW -> {
                canvas.drawColor(opaquePlate)
                val windowH = WallpaperCropMath.computeWindowHeight(
                    screenWidth = screenWidth,
                    screenHeight = screenHeight,
                    preset = config.aspectPreset,
                ).toFloat()
                if (config.borderStyle == WindowBorderStyle.FRAMED_GALLERY) {
                    val framed = computeFramedWindowRect(metrics, windowH)
                    val clipPath = Path().apply {
                        addRoundRect(
                            RectF(framed.left, framed.top, framed.right, framed.bottom),
                            framed.cornerRadiusPx,
                            framed.cornerRadiusPx,
                            Path.Direction.CW,
                        )
                    }
                    canvas.save()
                    canvas.clipPath(clipPath)
                    canvas.drawBitmap(
                        primaryCropped,
                        Rect(0, 0, primaryCropped.width, primaryCropped.height),
                        RectF(framed.left, framed.top, framed.right, framed.bottom),
                        bitmapPaint,
                    )
                    canvas.restore()
                } else {
                    canvas.drawBitmap(
                        primaryCropped,
                        Rect(0, 0, primaryCropped.width, primaryCropped.height),
                        Rect(0, 0, screenWidth, windowH.roundToInt().coerceAtLeast(1)),
                        bitmapPaint,
                    )
                    val featherPx = computeEdgeFeatherPx(metrics.density, windowH)
                    if (featherPx > 0.5f) {
                        val featherPaint = Paint().apply {
                            shader = LinearGradient(
                                0f,
                                windowH - featherPx,
                                0f,
                                windowH,
                                plateRgb,
                                opaquePlate,
                                Shader.TileMode.CLAMP,
                            )
                        }
                        canvas.drawRect(
                            0f,
                            windowH - featherPx,
                            screenWidth.toFloat(),
                            windowH,
                            featherPaint,
                        )
                    }
                }
            }

            WallpaperMode.PORTRAIT_FULL_SCREEN,
            WallpaperMode.SYSTEM_PASS_THROUGH -> {
                canvas.drawBitmap(
                    primaryCropped,
                    Rect(0, 0, primaryCropped.width, primaryCropped.height),
                    Rect(0, 0, screenWidth, screenHeight),
                    bitmapPaint,
                )
                val maskStart = screenHeight * PORTRAIT_MASK_START_FRACTION
                val midAlphaByte = (PORTRAIT_MASK_MID_ALPHA * 255f).roundToInt().coerceIn(0, 255)
                val endAlphaByte = (PORTRAIT_MASK_END_ALPHA * 255f).roundToInt().coerceIn(0, 255)
                val gradientPaint = Paint().apply {
                    shader = LinearGradient(
                        0f,
                        maskStart,
                        0f,
                        screenHeight.toFloat(),
                        intArrayOf(
                            plateRgb,
                            (midAlphaByte shl 24) or plateRgb,
                            (endAlphaByte shl 24) or plateRgb,
                        ),
                        floatArrayOf(0f, PORTRAIT_MASK_MID_STOP, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(
                    0f,
                    maskStart,
                    screenWidth.toFloat(),
                    screenHeight.toFloat(),
                    gradientPaint,
                )
            }
        }

        if (fixed64Overlay != null && config.fixed64FrostedMaskEnabled) {
            canvas.drawBitmap(
                fixed64Overlay,
                Rect(0, 0, fixed64Overlay.width, fixed64Overlay.height),
                Rect(0, 0, screenWidth, screenHeight),
                bitmapPaint,
            )
        }

        return out
    }

    fun buildRenderBundle(
        rawSource: Bitmap?,
        config: WallpaperConfig,
        metrics: CompositionMetrics,
        isSystemDark: Boolean,
        buildBlur: Boolean,
        onBlurError: ((Throwable) -> Unit)? = null,
    ): ComposedRenderResult {
        val plateColor = HctColorEngine.computeBottomPlateColor(
            seedArgb = config.selectedSeedArgb,
            mood = config.mood,
            isSystemDark = isSystemDark,
        )
        val isDarkPlate = HctColorEngine.isDarkPlate(plateColor)

        if (config.mode == WallpaperMode.SYSTEM_PASS_THROUGH || rawSource == null) {
            return ComposedRenderResult(
                bundle = WallpaperRenderBundle(
                    config = config,
                    primaryImage = null,
                    fullBlurImage = null,
                    fixed64BlurImage = null,
                    top36ComplementImage = null,
                    bottomPlateColor = plateColor,
                    isDarkPlate = isDarkPlate,
                    isLightStatusBarIcons = !isDarkPlate,
                    isLightNavBarIcons = !isDarkPlate,
                    isLightWindowBottomRegion = !isDarkPlate,
                ),
                croppedPrimaryBitmap = null,
                fixed64BlurBitmap = null,
            )
        }

        val croppedPrimary = cropPrimaryBitmap(rawSource, config, metrics)

        val topContrast = HctColorEngine.analyzeRegionContrast(
            croppedPrimary,
            startFraction = 0f,
            endFraction = if (config.mode == WallpaperMode.EDITORIAL_WINDOW) 0.25f else 0.08f,
        )
        val windowBottomContrast = HctColorEngine.analyzeRegionContrast(
            croppedPrimary,
            startFraction = if (config.mode == WallpaperMode.EDITORIAL_WINDOW) 0.70f else 0.24f,
            endFraction = if (config.mode == WallpaperMode.EDITORIAL_WINDOW) 1.0f else 0.36f,
        )
        val bottomContrast = HctColorEngine.evaluatePixelArrayContrast(intArrayOf(plateColor))

        var fullBlurBmp: Bitmap? = null
        var fixed64Bmp: Bitmap? = null
        var top36Bmp: Bitmap? = null

        if (buildBlur && (config.secondaryBlurEnabled || config.fixed64FrostedMaskEnabled)) {
            runCatching {
                val compositedForBlur = composeFullScreenBitmap(
                    primaryCropped = croppedPrimary,
                    config = config,
                    plateColor = plateColor,
                    metrics = metrics,
                )
                val generatedBlur = StackBlurEngine.generateBlurredBitmap(
                    source = compositedForBlur,
                    screenWidth = metrics.screenWidth,
                    screenHeight = metrics.screenHeight,
                    tintColor = plateColor,
                )
                compositedForBlur.recycle()

                fullBlurBmp = generatedBlur
                if (config.fixed64FrostedMaskEnabled) {
                    val (bottom64, comp36) = StackBlurEngine.buildSplitFrostedBitmaps(generatedBlur)
                    fixed64Bmp = bottom64
                    top36Bmp = comp36
                }
            }.onFailure { err ->
                onBlurError?.invoke(err)
            }
        }

        val bundle = WallpaperRenderBundle(
            config = config,
            primaryImage = croppedPrimary.asImageBitmap(),
            fullBlurImage = fullBlurBmp?.asImageBitmap(),
            fixed64BlurImage = fixed64Bmp?.asImageBitmap(),
            top36ComplementImage = top36Bmp?.asImageBitmap(),
            bottomPlateColor = plateColor,
            isDarkPlate = isDarkPlate,
            isLightStatusBarIcons = !topContrast.preferLightForeground,
            isLightNavBarIcons = !bottomContrast.preferLightForeground,
            isLightWindowBottomRegion = !windowBottomContrast.preferLightForeground,
        )
        return ComposedRenderResult(
            bundle = bundle,
            croppedPrimaryBitmap = croppedPrimary,
            fixed64BlurBitmap = fixed64Bmp,
        )
    }
}
