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
import androidx.compose.ui.unit.dp
import dev.decaf.launcher.core.blur.StackBlurEngine
import dev.decaf.launcher.core.wallpaper.WallpaperCropMath
import dev.decaf.launcher.core.wallpaper.WallpaperMode
import dev.decaf.launcher.core.wallpaper.WallpaperRenderBundle
import dev.decaf.launcher.core.wallpaper.WindowBorderStyle
import kotlin.math.roundToInt

@Composable
fun WallpaperBackdropLayer(
    bundle: WallpaperRenderBundle,
    statusBarTopPx: Float,
    scrollProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val clipPath = remember { Path() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val p = scrollProgressProvider().coerceIn(0f, 1f)
        val config = bundle.config
        val plateColor = Color(bundle.bottomPlateColor)
        val windowH = WallpaperCropMath.computeWindowHeight(
            screenWidth = w.roundToInt(),
            screenHeight = h.roundToInt(),
            preset = config.aspectPreset,
        ).toFloat()

        when (config.mode) {
            WallpaperMode.EDITORIAL_WINDOW -> {
                drawRect(color = plateColor)
                val primary = bundle.primaryImage
                if (primary != null) {
                    if (config.borderStyle == WindowBorderStyle.FRAMED_GALLERY) {
                        val insetX = 16.dp.toPx()
                        val insetTop = statusBarTopPx + 12.dp.toPx()
                        val frameW = (w - insetX * 2f).coerceAtLeast(1f)
                        val frameH = (windowH - insetTop).coerceAtLeast(1f)
                        val cornerPx = 28.dp.toPx()
                        val depthScale = 1f - 0.03f * p

                        scale(
                            scaleX = depthScale,
                            scaleY = depthScale,
                            pivot = Offset(w / 2f, insetTop + frameH / 2f),
                        ) {
                            clipPath.reset()
                            clipPath.addRoundRect(
                                RoundRect(
                                    rect = Rect(insetX, insetTop, insetX + frameW, insetTop + frameH),
                                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                                ),
                            )
                            clipPath(clipPath) {
                                drawImage(
                                    image = primary,
                                    dstOffset = IntOffset(insetX.roundToInt(), insetTop.roundToInt()),
                                    dstSize = IntSize(frameW.roundToInt(), frameH.roundToInt()),
                                )
                            }
                        }
                    } else {
                        drawImage(
                            image = primary,
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(w.roundToInt(), windowH.roundToInt()),
                        )

                        val featherPx = 12.dp.toPx().coerceAtMost(windowH * 0.2f)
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
                val primary = bundle.primaryImage
                if (primary != null) {
                    drawImage(
                        image = primary,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    )
                } else {
                    drawRect(color = plateColor)
                }

                val maskStart = h * 0.36f
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to plateColor.copy(alpha = 0f),
                        0.32f to plateColor.copy(alpha = 0.72f),
                        1.0f to plateColor.copy(alpha = 0.96f),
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
