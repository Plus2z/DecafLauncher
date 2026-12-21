package dev.decaf.launcher.ui.wallpaper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.decaf.launcher.core.blur.StackBlurEngine
import dev.decaf.launcher.core.wallpaper.CompositionMetrics
import dev.decaf.launcher.core.wallpaper.NormalizedCropTransform
import dev.decaf.launcher.core.wallpaper.WallpaperCompositor
import dev.decaf.launcher.core.wallpaper.WallpaperCropMath
import dev.decaf.launcher.core.wallpaper.WallpaperMode
import dev.decaf.launcher.core.wallpaper.WallpaperRenderBundle
import dev.decaf.launcher.core.wallpaper.WindowBorderStyle
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.roundToInt

@Composable
fun WallpaperBackdropLayer(
    bundle: WallpaperRenderBundle,
    statusBarTopPx: Float,
    scrollProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
    previewScale: Float = 1f,
    liveSourceImage: ImageBitmap? = null,
    liveCropTransformProvider: (() -> NormalizedCropTransform)? = null,
) {
    val clipPath = remember { Path() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val p = scrollProgressProvider().coerceIn(0f, 1f)
        val config = bundle.config
        val plateColor = Color(bundle.bottomPlateColor)
        val effectiveDensity = density * previewScale.coerceIn(0.18f, 1f)
        val metrics = CompositionMetrics(
            screenWidth = w.roundToInt(),
            screenHeight = h.roundToInt(),
            density = effectiveDensity,
            statusBarTopPx = statusBarTopPx,
        )
        val windowH = WallpaperCropMath.computeWindowHeight(
            screenWidth = metrics.screenWidth,
            screenHeight = metrics.screenHeight,
            preset = config.aspectPreset,
        ).toFloat()

        val useLiveSource = liveSourceImage != null && config.mode != WallpaperMode.SYSTEM_PASS_THROUGH
        val liveCrop = if (useLiveSource) {
            liveCropTransformProvider?.invoke()
                ?: NormalizedCropTransform(config.cropZoom, config.cropOffsetX, config.cropOffsetY)
        } else {
            null
        }

        when (config.mode) {
            WallpaperMode.EDITORIAL_WINDOW -> {
                drawRect(color = plateColor)
                val primary = if (useLiveSource) liveSourceImage else bundle.primaryImage
                if (primary != null) {
                    if (config.borderStyle == WindowBorderStyle.FRAMED_GALLERY) {
                        val framed = WallpaperCompositor.computeFramedWindowRect(metrics, windowH)
                        val depthScale = 1f - 0.03f * p
                        val dstW = framed.width.roundToInt().coerceAtLeast(1)
                        val dstH = framed.height.roundToInt().coerceAtLeast(1)

                        scale(
                            scaleX = depthScale,
                            scaleY = depthScale,
                            pivot = Offset(w / 2f, framed.top + framed.height / 2f),
                        ) {
                            clipPath.reset()
                            clipPath.addRoundRect(
                                RoundRect(
                                    rect = Rect(framed.left, framed.top, framed.right, framed.bottom),
                                    cornerRadius = CornerRadius(framed.cornerRadiusPx, framed.cornerRadiusPx),
                                ),
                            )
                            clipPath(clipPath) {
                                if (useLiveSource && liveCrop != null) {
                                    val crop = WallpaperCropMath.computeCropRect(
                                        srcWidth = primary.width,
                                        srcHeight = primary.height,
                                        dstWidth = dstW,
                                        dstHeight = dstH,
                                        zoom = liveCrop.zoom,
                                        offsetX = liveCrop.offsetX,
                                        offsetY = liveCrop.offsetY,
                                    )
                                    drawImage(
                                        image = primary,
                                        srcOffset = IntOffset(crop.left, crop.top),
                                        srcSize = IntSize(crop.width.coerceAtLeast(1), crop.height.coerceAtLeast(1)),
                                        dstOffset = IntOffset(framed.left.roundToInt(), framed.top.roundToInt()),
                                        dstSize = IntSize(dstW, dstH),
                                    )
                                } else {
                                    drawImage(
                                        image = primary,
                                        dstOffset = IntOffset(framed.left.roundToInt(), framed.top.roundToInt()),
                                        dstSize = IntSize(dstW, dstH),
                                    )
                                }
                            }
                        }
                    } else {
                        val dstW = w.roundToInt().coerceAtLeast(1)
                        val dstH = windowH.roundToInt().coerceAtLeast(1)
                        if (useLiveSource && liveCrop != null) {
                            val crop = WallpaperCropMath.computeCropRect(
                                srcWidth = primary.width,
                                srcHeight = primary.height,
                                dstWidth = dstW,
                                dstHeight = dstH,
                                zoom = liveCrop.zoom,
                                offsetX = liveCrop.offsetX,
                                offsetY = liveCrop.offsetY,
                            )
                            drawImage(
                                image = primary,
                                srcOffset = IntOffset(crop.left, crop.top),
                                srcSize = IntSize(crop.width.coerceAtLeast(1), crop.height.coerceAtLeast(1)),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(dstW, dstH),
                            )
                        } else {
                            drawImage(
                                image = primary,
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(dstW, dstH),
                            )
                        }

                        val featherPx = WallpaperCompositor.computeEdgeFeatherPx(effectiveDensity, windowH)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(plateColor.copy(alpha = 0f), plateColor),
                                startY = windowH - featherPx,
                                endY = windowH,
                            ),
                            topLeft = Offset(0f, windowH - featherPx),
                            size = Size(w, featherPx),
                        )
                    }
                }
            }

            WallpaperMode.PORTRAIT_FULL_SCREEN -> {
                val primary = if (useLiveSource) liveSourceImage else bundle.primaryImage
                if (primary != null) {
                    val dstW = w.roundToInt().coerceAtLeast(1)
                    val dstH = h.roundToInt().coerceAtLeast(1)
                    if (useLiveSource && liveCrop != null) {
                        val crop = WallpaperCropMath.computeCropRect(
                            srcWidth = primary.width,
                            srcHeight = primary.height,
                            dstWidth = dstW,
                            dstHeight = dstH,
                            zoom = liveCrop.zoom,
                            offsetX = liveCrop.offsetX,
                            offsetY = liveCrop.offsetY,
                        )
                        drawImage(
                            image = primary,
                            srcOffset = IntOffset(crop.left, crop.top),
                            srcSize = IntSize(crop.width.coerceAtLeast(1), crop.height.coerceAtLeast(1)),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(dstW, dstH),
                        )
                    } else {
                        drawImage(
                            image = primary,
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(dstW, dstH),
                        )
                    }
                } else {
                    drawRect(color = plateColor)
                }

                val maskStart = h * WallpaperCompositor.PORTRAIT_MASK_START_FRACTION
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to plateColor.copy(alpha = 0f),
                        WallpaperCompositor.PORTRAIT_MASK_MID_STOP to plateColor.copy(alpha = WallpaperCompositor.PORTRAIT_MASK_MID_ALPHA),
                        1.0f to plateColor.copy(alpha = WallpaperCompositor.PORTRAIT_MASK_END_ALPHA),
                        startY = maskStart,
                        endY = h,
                    ),
                    topLeft = Offset(0f, maskStart),
                    size = Size(w, h - maskStart),
                )
            }

            WallpaperMode.SYSTEM_PASS_THROUGH -> {
                if (config.fixed64FrostedMaskEnabled) {
                    val maskStart = h * 0.36f
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to plateColor.copy(alpha = 0f),
                            0.35f to plateColor.copy(alpha = 0.55f),
                            1.0f to plateColor.copy(alpha = 0.78f),
                            startY = maskStart,
                            endY = h,
                        ),
                        topLeft = Offset(0f, maskStart),
                        size = Size(w, h - maskStart),
                    )
                }
                if (config.secondaryBlurEnabled && p > StackBlurEngine.BLUR_VISIBILITY_DEADZONE) {
                    drawRect(color = plateColor.copy(alpha = 0.72f * p))
                }
            }
        }

        if (config.mode != WallpaperMode.SYSTEM_PASS_THROUGH) {
            if (config.fixed64FrostedMaskEnabled) {
                val bottom64 = bundle.fixed64BlurImage
                if (bottom64 != null) {
                    drawImage(
                        image = bottom64,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    )
                }
                if (config.secondaryBlurEnabled && p > StackBlurEngine.BLUR_VISIBILITY_DEADZONE) {
                    val top36Comp = bundle.top36ComplementImage
                    if (top36Comp != null) {
                        drawImage(
                            image = top36Comp,
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                            alpha = p,
                        )
                    }
                }
            } else if (config.secondaryBlurEnabled && p > StackBlurEngine.BLUR_VISIBILITY_DEADZONE) {
                val fullBlur = bundle.fullBlurImage
                if (fullBlur != null) {
                    drawImage(
                        image = fullBlur,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                        alpha = p,
                    )
                }
            }
        }
    }
}
