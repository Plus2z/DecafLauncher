package dev.decaf.launcher.ui.clock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.AlarmClock
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class ClockPlacementResult(
    val xPx: Int,
    val yPx: Int,
    val snappedCenterX: Boolean,
    val snappedHorizonY: Boolean,
)

object ClockPositionMath {

    fun clampNormalizedOffset(value: Float): Float =
        if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f

    fun computeDefaultOriginPx(
        clockStyle: ClockStyleId,
        containerWidthPx: Float,
        clockWidthPx: Float,
        clockHeightPx: Float,
        windowHeightPx: Float,
        statusBarTopPx: Float,
        densityPx: Float,
        scale: Float,
    ): Pair<Float, Float> {
        val safeDensity = densityPx.coerceAtLeast(0.5f)
        val safeScale = scale.coerceIn(0.18f, 1.5f)
        val availableH = (windowHeightPx - statusBarTopPx).coerceAtLeast(1f)
        val dpToPx = safeDensity * safeScale
        return when (clockStyle) {
            ClockStyleId.HORIZON_PILL -> {
                val x = (containerWidthPx - clockWidthPx) * 0.5f
                val y = (windowHeightPx - clockHeightPx * 0.5f)
                    .coerceAtLeast(statusBarTopPx + 12f * dpToPx)
                x to y
            }
            ClockStyleId.EDITORIAL_SWISS -> {
                val x = 24f * dpToPx
                val y = statusBarTopPx + 24f * dpToPx
                x to y
            }
            ClockStyleId.CONDENSED_POSTER -> {
                val x = 24f * dpToPx
                val y = statusBarTopPx + ((availableH - clockHeightPx) * 0.42f).coerceAtLeast(0f)
                x to y
            }
            ClockStyleId.SHAPE_DIAL -> {
                val x = (containerWidthPx - clockWidthPx) * 0.5f
                val y = statusBarTopPx + ((availableH - clockHeightPx) * 0.45f).coerceAtLeast(0f)
                x to y
            }
            ClockStyleId.SCULPTURAL_DUO_TONE -> {
                val x = 24f * dpToPx
                val y = statusBarTopPx + 18f * dpToPx
                x to y
            }
            ClockStyleId.MINIMAL_CORNER -> {
                val x = 20f * dpToPx
                val y = (windowHeightPx - clockHeightPx - 14f * dpToPx)
                    .coerceAtLeast(statusBarTopPx + 12f * dpToPx)
                x to y
            }
            ClockStyleId.NONE -> 0f to 0f
        }
    }

    fun computeWindowMaxBottomPx(
        clockStyle: ClockStyleId,
        windowHeightPx: Float,
        clockHeightPx: Float,
        containerHeightPx: Float,
        windowBottomMarginPx: Float,
        minBottomMarginPx: Float,
    ): Float {
        val screenLimit = (containerHeightPx - minBottomMarginPx).coerceAtLeast(0f)
        if (windowHeightPx <= 0f) return screenLimit
        val styleLimit = if (clockStyle == ClockStyleId.HORIZON_PILL) {
            windowHeightPx + clockHeightPx * 0.5f
        } else {
            (windowHeightPx - windowBottomMarginPx).coerceAtLeast(0f)
        }
        return styleLimit.coerceAtMost(screenLimit)
    }

    fun computeClampedPlacement(
        containerWidthPx: Float,
        containerHeightPx: Float,
        clockWidthPx: Float,
        clockHeightPx: Float,
        defaultXPx: Float,
        defaultYPx: Float,
        offsetX: Float,
        offsetY: Float,
        minXMarginPx: Float,
        minTopPx: Float,
        minBottomMarginPx: Float,
        snapHorizonYPx: Float? = null,
        snapThresholdPx: Float = 0f,
        maxBottomPx: Float? = null,
    ): ClockPlacementResult {
        val safeW = containerWidthPx.coerceAtLeast(1f)
        val safeH = containerHeightPx.coerceAtLeast(1f)
        val safeClockW = clockWidthPx.coerceAtLeast(0f)
        val safeClockH = clockHeightPx.coerceAtLeast(0f)
        val safeOffsetX = clampNormalizedOffset(offsetX)
        val safeOffsetY = clampNormalizedOffset(offsetY)
        val safeMinX = minXMarginPx.coerceAtLeast(0f)
        val safeMinTop = minTopPx.coerceAtLeast(0f)
        val safeMinBottom = minBottomMarginPx.coerceAtLeast(0f)
        val maxX = (safeW - safeClockW - safeMinX).coerceAtLeast(safeMinX)
        val effectiveMaxBottom = maxBottomPx?.takeIf { it.isFinite() } ?: (safeH - safeMinBottom)
        val maxY = (effectiveMaxBottom - safeClockH).coerceAtLeast(safeMinTop)

        var x = (defaultXPx + safeOffsetX * safeW).coerceIn(safeMinX, maxX)
        var y = (defaultYPx + safeOffsetY * safeH).coerceIn(safeMinTop, maxY)
        var snappedCenterX = false
        var snappedHorizonY = false

        if (snapThresholdPx > 0f) {
            val centerTargetX = (safeW - safeClockW) * 0.5f
            if (abs((x + safeClockW * 0.5f) - safeW * 0.5f) <= snapThresholdPx) {
                x = centerTargetX.coerceIn(safeMinX, maxX)
                snappedCenterX = true
            }
            if (snapHorizonYPx != null && abs((y + safeClockH * 0.5f) - snapHorizonYPx) <= snapThresholdPx) {
                y = (snapHorizonYPx - safeClockH * 0.5f).coerceIn(safeMinTop, maxY)
                snappedHorizonY = true
            }
        }

        return ClockPlacementResult(
            xPx = x.roundToInt(),
            yPx = y.roundToInt(),
            snappedCenterX = snappedCenterX,
            snappedHorizonY = snappedHorizonY,
        )
    }

    fun computeNormalizedOffsetFromPosition(
        finalXPx: Float,
        finalYPx: Float,
        defaultXPx: Float,
        defaultYPx: Float,
        containerWidthPx: Float,
        containerHeightPx: Float,
    ): Pair<Float, Float> {
        val safeW = containerWidthPx.coerceAtLeast(1f)
        val safeH = containerHeightPx.coerceAtLeast(1f)
        val normX = clampNormalizedOffset((finalXPx - defaultXPx) / safeW)
        val normY = clampNormalizedOffset((finalYPx - defaultYPx) / safeH)
        return normX to normY
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditorialClockSlot(
    clockStyle: ClockStyleId,
    windowHeightPx: Float,
    statusBarTopPx: Float,
    isLightStatusRegion: Boolean,
    isScrolling: Boolean,
    scrollProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
    isLightBottomRegion: Boolean = isLightStatusRegion,
    dialShape: ExpressiveIconShape = ExpressiveIconShape.COOKIE_9,
    previewScale: Float = 1f,
    clockOffsetX: Float = 0f,
    clockOffsetY: Float = 0f,
    liveOffsetProvider: (() -> Pair<Float, Float>)? = null,
    showDragOutline: Boolean = false,
    draggable: Boolean = false,
    onDragOffsetChanged: ((offsetX: Float, offsetY: Float, snappedCenterX: Boolean, snappedHorizonY: Boolean) -> Unit)? = null,
    onDragEnd: ((offsetX: Float, offsetY: Float) -> Unit)? = null,
    timeOverride: LocalDateTime? = null,
    onClickOverride: (() -> Unit)? = null,
) {
    if (clockStyle == ClockStyleId.NONE || windowHeightPx <= 0f) return

    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val isInspection = LocalInspectionMode.current
    val scale = previewScale.coerceIn(0.18f, 1.5f)

    var now by remember(timeOverride) { mutableStateOf(timeOverride ?: LocalDateTime.now()) }
    var pendingTickRefresh by remember { mutableStateOf(false) }

    if (timeOverride == null && !isInspection) {
        DisposableEffect(context) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (isScrolling) {
                        pendingTickRefresh = true
                    } else {
                        now = LocalDateTime.now()
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            runCatching { context.registerReceiver(receiver, filter) }
            onDispose {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }

    LaunchedEffect(isScrolling, pendingTickRefresh, timeOverride) {
        if (timeOverride == null && !isScrolling && pendingTickRefresh) {
            now = LocalDateTime.now()
            pendingTickRefresh = false
        }
    }

    var minutePulseEpoch by remember { mutableIntStateOf(0) }
    LaunchedEffect(now.minute) {
        minutePulseEpoch++
    }
    val settleScale by animateFloatAsState(
        targetValue = if (minutePulseEpoch >= 0) 1.0f else 0.985f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "clockSettle",
    )

    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("M月d日", Locale.CHINA) }
    val fullDateFormatter = remember { DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.CHINA) }
    val weekFormatter = remember { DateTimeFormatter.ofPattern("EEEE", Locale.CHINA) }

    val timeStr = remember(now) { now.format(timeFormatter) }
    val dateStr = remember(now) { now.format(dateFormatter) }
    val fullDateStr = remember(now) { now.format(fullDateFormatter) }
    val weekStr = remember(now) { now.format(weekFormatter) }

    val hours = remember(timeStr) { timeStr.substringBefore(":") }
    val minutes = remember(timeStr) { timeStr.substringAfter(":") }

    val openSystemClock = remember(context, onClickOverride) {
        {
            if (onClickOverride != null) {
                onClickOverride()
            } else {
                val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                } else {
                    Toast.makeText(context, "未找到时钟应用", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val fgColor = if (isLightStatusRegion) Color(0xFF1A1C1E) else Color.White
    val shadowColor = if (isLightStatusRegion) Color(0x30FFFFFF) else Color(0x55000000)
    val gradComp = if (isLightStatusRegion) 30 else 0
    val bottomFgColor = if (isLightBottomRegion) Color(0xFF1A1C1E) else Color.White
    val bottomShadowColor = if (isLightBottomRegion) Color(0x30FFFFFF) else Color(0x55000000)
    val bottomGradComp = if (isLightBottomRegion) 30 else 0

    val guideColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
    val latestOffsetX by rememberUpdatedState(clockOffsetX)
    val latestOffsetY by rememberUpdatedState(clockOffsetY)
    val latestLiveOffsetProvider by rememberUpdatedState(liveOffsetProvider)
    val latestOnDragOffsetChanged by rememberUpdatedState(onDragOffsetChanged)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestWindowHeightPx by rememberUpdatedState(windowHeightPx)
    val latestStatusBarTopPx by rememberUpdatedState(statusBarTopPx)
    val latestClockStyle by rememberUpdatedState(clockStyle)

    var isDraggingClock by remember { mutableStateOf(false) }
    var snappedCenterXGuide by remember { mutableStateOf(false) }
    var snappedHorizonYGuide by remember { mutableStateOf(false) }
    val measuredClockSizeRef = remember(clockStyle) { intArrayOf(0, 0) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }
    var dragLastNormX by remember { mutableFloatStateOf(0f) }
    var dragLastNormY by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = scrollProgressProvider().coerceIn(0f, 1f)
                val recession = (1f - 0.04f * p) * settleScale
                scaleX = recession
                scaleY = recession
                alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
            },
    ) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val minXMarginPx = with(density) { (8f * scale).dp.toPx() }
        val minTopPx = statusBarTopPx + with(density) { (4f * scale).dp.toPx() }
        val minBottomMarginPx = with(density) { (16f * scale).dp.toPx() }
        val windowBottomMarginPx = with(density) { (8f * scale).dp.toPx() }
        val snapThresholdPx = with(density) { (10f * scale).dp.toPx() }

        if (isDraggingClock && (snappedCenterXGuide || snappedHorizonYGuide)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                if (snappedCenterXGuide) {
                    drawLine(
                        color = guideColor.copy(alpha = 0.85f),
                        start = Offset(size.width * 0.5f, 0f),
                        end = Offset(size.width * 0.5f, size.height),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = dash,
                    )
                }
                if (snappedHorizonYGuide) {
                    drawLine(
                        color = guideColor.copy(alpha = 0.85f),
                        start = Offset(0f, windowHeightPx),
                        end = Offset(size.width, windowHeightPx),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = dash,
                    )
                }
            }
        }

        val clockBoxModifier = Modifier
            .layout { measurable, childConstraints ->
                val looseConstraints = childConstraints.copy(minWidth = 0, minHeight = 0)
                val placeable = measurable.measure(looseConstraints)
                val cw = placeable.width.toFloat()
                val ch = placeable.height.toFloat()
                measuredClockSizeRef[0] = placeable.width
                measuredClockSizeRef[1] = placeable.height
                val (offX, offY) = latestLiveOffsetProvider?.invoke()
                    ?: (latestOffsetX to latestOffsetY)
                val (defaultX, defaultY) = ClockPositionMath.computeDefaultOriginPx(
                    clockStyle = clockStyle,
                    containerWidthPx = containerW,
                    clockWidthPx = cw,
                    clockHeightPx = ch,
                    windowHeightPx = windowHeightPx,
                    statusBarTopPx = statusBarTopPx,
                    densityPx = density.density,
                    scale = scale,
                )
                val maxBottomPx = ClockPositionMath.computeWindowMaxBottomPx(
                    clockStyle = clockStyle,
                    windowHeightPx = windowHeightPx,
                    clockHeightPx = ch,
                    containerHeightPx = containerH,
                    windowBottomMarginPx = windowBottomMarginPx,
                    minBottomMarginPx = minBottomMarginPx,
                )
                val placement = ClockPositionMath.computeClampedPlacement(
                    containerWidthPx = containerW,
                    containerHeightPx = containerH,
                    clockWidthPx = cw,
                    clockHeightPx = ch,
                    defaultXPx = defaultX,
                    defaultYPx = defaultY,
                    offsetX = offX,
                    offsetY = offY,
                    minXMarginPx = minXMarginPx,
                    minTopPx = minTopPx,
                    minBottomMarginPx = minBottomMarginPx,
                    snapHorizonYPx = null,
                    snapThresholdPx = 0f,
                    maxBottomPx = maxBottomPx,
                )
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(placement.xPx, placement.yPx)
                }
            }
            .then(
                if (draggable) {
                    Modifier.pointerInput(clockStyle, containerW, containerH, scale) {
                        detectDragGestures(
                            onDragStart = {
                                val cw = measuredClockSizeRef[0].toFloat()
                                val ch = measuredClockSizeRef[1].toFloat()
                                val (curOffX, curOffY) = latestLiveOffsetProvider?.invoke()
                                    ?: (latestOffsetX to latestOffsetY)
                                val (defX, defY) = ClockPositionMath.computeDefaultOriginPx(
                                    clockStyle = latestClockStyle,
                                    containerWidthPx = containerW,
                                    clockWidthPx = cw,
                                    clockHeightPx = ch,
                                    windowHeightPx = latestWindowHeightPx,
                                    statusBarTopPx = latestStatusBarTopPx,
                                    densityPx = density.density,
                                    scale = scale,
                                )
                                val maxBottomPx = ClockPositionMath.computeWindowMaxBottomPx(
                                    clockStyle = latestClockStyle,
                                    windowHeightPx = latestWindowHeightPx,
                                    clockHeightPx = ch,
                                    containerHeightPx = containerH,
                                    windowBottomMarginPx = windowBottomMarginPx,
                                    minBottomMarginPx = minBottomMarginPx,
                                )
                                val startPlacement = ClockPositionMath.computeClampedPlacement(
                                    containerWidthPx = containerW,
                                    containerHeightPx = containerH,
                                    clockWidthPx = cw,
                                    clockHeightPx = ch,
                                    defaultXPx = defX,
                                    defaultYPx = defY,
                                    offsetX = curOffX,
                                    offsetY = curOffY,
                                    minXMarginPx = minXMarginPx,
                                    minTopPx = minTopPx,
                                    minBottomMarginPx = minBottomMarginPx,
                                    maxBottomPx = maxBottomPx,
                                )
                                dragAccumX = startPlacement.xPx.toFloat()
                                dragAccumY = startPlacement.yPx.toFloat()
                                dragLastNormX = curOffX
                                dragLastNormY = curOffY
                                isDraggingClock = true
                                snappedCenterXGuide = false
                                snappedHorizonYGuide = false
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val cw = measuredClockSizeRef[0].toFloat()
                                val ch = measuredClockSizeRef[1].toFloat()
                                val maxBottomPx = ClockPositionMath.computeWindowMaxBottomPx(
                                    clockStyle = latestClockStyle,
                                    windowHeightPx = latestWindowHeightPx,
                                    clockHeightPx = ch,
                                    containerHeightPx = containerH,
                                    windowBottomMarginPx = windowBottomMarginPx,
                                    minBottomMarginPx = minBottomMarginPx,
                                )
                                val maxX = (containerW - cw - minXMarginPx).coerceAtLeast(minXMarginPx)
                                val maxY = (maxBottomPx - ch).coerceAtLeast(minTopPx)
                                dragAccumX = (dragAccumX + dragAmount.x).coerceIn(minXMarginPx, maxX)
                                dragAccumY = (dragAccumY + dragAmount.y).coerceIn(minTopPx, maxY)
                                val (defX, defY) = ClockPositionMath.computeDefaultOriginPx(
                                    clockStyle = latestClockStyle,
                                    containerWidthPx = containerW,
                                    clockWidthPx = cw,
                                    clockHeightPx = ch,
                                    windowHeightPx = latestWindowHeightPx,
                                    statusBarTopPx = latestStatusBarTopPx,
                                    densityPx = density.density,
                                    scale = scale,
                                )
                                val snapped = ClockPositionMath.computeClampedPlacement(
                                    containerWidthPx = containerW,
                                    containerHeightPx = containerH,
                                    clockWidthPx = cw,
                                    clockHeightPx = ch,
                                    defaultXPx = dragAccumX,
                                    defaultYPx = dragAccumY,
                                    offsetX = 0f,
                                    offsetY = 0f,
                                    minXMarginPx = minXMarginPx,
                                    minTopPx = minTopPx,
                                    minBottomMarginPx = minBottomMarginPx,
                                    snapHorizonYPx = if (latestClockStyle == ClockStyleId.HORIZON_PILL) latestWindowHeightPx else null,
                                    snapThresholdPx = snapThresholdPx,
                                    maxBottomPx = maxBottomPx,
                                )
                                val becameSnapped =
                                    (snapped.snappedCenterX && !snappedCenterXGuide) ||
                                        (snapped.snappedHorizonY && !snappedHorizonYGuide)
                                if (becameSnapped) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                snappedCenterXGuide = snapped.snappedCenterX
                                snappedHorizonYGuide = snapped.snappedHorizonY
                                val (nx, ny) = ClockPositionMath.computeNormalizedOffsetFromPosition(
                                    finalXPx = snapped.xPx.toFloat(),
                                    finalYPx = snapped.yPx.toFloat(),
                                    defaultXPx = defX,
                                    defaultYPx = defY,
                                    containerWidthPx = containerW,
                                    containerHeightPx = containerH,
                                )
                                dragLastNormX = nx
                                dragLastNormY = ny
                                latestOnDragOffsetChanged?.invoke(
                                    nx,
                                    ny,
                                    snapped.snappedCenterX,
                                    snapped.snappedHorizonY,
                                )
                            },
                            onDragEnd = {
                                isDraggingClock = false
                                snappedCenterXGuide = false
                                snappedHorizonYGuide = false
                                latestOnDragEnd?.invoke(dragLastNormX, dragLastNormY)
                            },
                            onDragCancel = {
                                isDraggingClock = false
                                snappedCenterXGuide = false
                                snappedHorizonYGuide = false
                                latestOnDragEnd?.invoke(dragLastNormX, dragLastNormY)
                            },
                        )
                    }
                } else {
                    Modifier
                },
            )

        Box(modifier = clockBoxModifier) {
            if (showDragOutline || isDraggingClock) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val pad = 4.dp.toPx()
                    drawRoundRect(
                        color = outlineColor,
                        topLeft = Offset(-pad, -pad),
                        size = androidx.compose.ui.geometry.Size(size.width + pad * 2f, size.height + pad * 2f),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                        style = Stroke(
                            width = if (isDraggingClock) 2.dp.toPx() else 1.25.dp.toPx(),
                            pathEffect = if (isDraggingClock) null else PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                        ),
                    )
                }
            }

            when (clockStyle) {
                ClockStyleId.HORIZON_PILL -> {
                    HorizonPillClock(
                        timeStr = timeStr,
                        dateStr = dateStr,
                        weekStr = weekStr,
                        scale = scale,
                        onClick = openSystemClock,
                    )
                }

                ClockStyleId.EDITORIAL_SWISS -> {
                    EditorialSwissClock(
                        hours = hours,
                        minutes = minutes,
                        dateStr = dateStr,
                        weekStr = weekStr,
                        fgColor = fgColor,
                        shadowColor = shadowColor,
                        grade = gradComp,
                        scale = scale,
                        minuteKey = now.minute,
                        onClick = openSystemClock,
                    )
                }

                ClockStyleId.CONDENSED_POSTER -> {
                    CondensedPosterClock(
                        hours = hours,
                        minutes = minutes,
                        dateStr = dateStr,
                        weekStr = weekStr,
                        fgColor = fgColor,
                        shadowColor = shadowColor,
                        grade = gradComp,
                        scale = scale,
                        onClick = openSystemClock,
                    )
                }

                ClockStyleId.SHAPE_DIAL -> {
                    ShapeDialClock(
                        hour = now.hour,
                        minute = now.minute,
                        dateStr = dateStr,
                        weekStr = weekStr,
                        dialShape = dialShape,
                        isScrolling = isScrolling,
                        scale = scale,
                        onClick = openSystemClock,
                    )
                }

                ClockStyleId.SCULPTURAL_DUO_TONE -> {
                    SculpturalDuoToneClock(
                        hours = hours,
                        minutes = minutes,
                        dateStr = dateStr,
                        weekStr = weekStr,
                        isLightStatusRegion = isLightStatusRegion,
                        fgColor = fgColor,
                        shadowColor = shadowColor,
                        grade = gradComp,
                        scale = scale,
                        onClick = openSystemClock,
                    )
                }

                ClockStyleId.MINIMAL_CORNER -> {
                    MinimalCornerClock(
                        timeStr = timeStr,
                        shortDateStr = dateStr,
                        fullDateStr = fullDateStr,
                        fgColor = bottomFgColor,
                        shadowColor = bottomShadowColor,
                        grade = bottomGradComp,
                        scale = scale,
                        onTimeClick = openSystemClock,
                    )
                }

                ClockStyleId.NONE -> Unit
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HorizonPillClock(
    timeStr: String,
    dateStr: String,
    weekStr: String,
    scale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillHeightDp = (64f * scale).dp

    val timeFont = rememberVariableClockFontFamily(
        weight = 650,
        width = 100f,
        opticalSizeSp = 30f,
        roundness = 100f,
    )

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
        tonalElevation = (6f * scale).dp,
        shadowElevation = (8f * scale).dp,
        modifier = modifier
            .height(pillHeightDp)
            .clip(CircleShape)
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = (24f * scale).dp),
        ) {
            Text(
                text = timeStr,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontFamily = timeFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (30f * scale).sp,
                    lineHeight = (36f * scale).sp,
                    letterSpacing = (-0.5f * scale).sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.width((16f * scale).dp))
            VerticalDivider(
                modifier = Modifier.height((28f * scale).dp),
                thickness = (1f * scale).dp.coerceAtLeast(0.5.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Spacer(modifier = Modifier.width((16f * scale).dp))
            Column(verticalArrangement = Arrangement.Center) {
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = (13f * scale).sp,
                        lineHeight = (16f * scale).sp,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = weekStr,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = (11f * scale).sp,
                        lineHeight = (14f * scale).sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditorialSwissClock(
    hours: String,
    minutes: String,
    dateStr: String,
    weekStr: String,
    fgColor: Color,
    shadowColor: Color,
    grade: Int,
    scale: Float,
    minuteKey: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val minutePulse = remember { Animatable(1f) }
    val pulseSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(minuteKey) {
        minutePulse.snapTo(1.06f)
        minutePulse.animateTo(1f, animationSpec = pulseSpec)
    }

    val hourFont = rememberVariableClockFontFamily(
        weight = 700,
        opticalSizeSp = 45f,
        grade = grade,
    )
    val minuteFont = rememberVariableClockFontFamily(
        weight = 300,
        opticalSizeSp = 45f,
        grade = grade,
    )

    Column(
        modifier = modifier
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
    ) {
        Row {
            Text(
                text = hours,
                style = MaterialTheme.typography.displayMedium.copy(
                    fontFamily = hourFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = (45f * scale).sp,
                    lineHeight = (52f * scale).sp,
                    shadow = Shadow(
                        color = shadowColor,
                        offset = Offset(0f, 2f * scale),
                        blurRadius = (6f * scale).coerceAtLeast(1f),
                    ),
                ),
                color = fgColor,
                modifier = Modifier.alignByBaseline(),
            )
            Text(
                text = ":$minutes",
                style = MaterialTheme.typography.displayMedium.copy(
                    fontFamily = minuteFont,
                    fontWeight = FontWeight.Light,
                    fontSize = (45f * scale).sp,
                    lineHeight = (52f * scale).sp,
                    shadow = Shadow(
                        color = shadowColor,
                        offset = Offset(0f, 2f * scale),
                        blurRadius = (6f * scale).coerceAtLeast(1f),
                    ),
                ),
                color = fgColor.copy(alpha = 0.88f),
                modifier = Modifier
                    .alignByBaseline()
                    .graphicsLayer {
                        scaleX = minutePulse.value
                        scaleY = minutePulse.value
                    },
            )
        }
        Spacer(modifier = Modifier.height((8f * scale).dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f))
                .padding(horizontal = (12f * scale).dp, vertical = (4f * scale).dp),
        ) {
            Text(
                text = "$dateStr · $weekStr",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (12f * scale).sp,
                    lineHeight = (16f * scale).sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CondensedPosterClock(
    hours: String,
    minutes: String,
    dateStr: String,
    weekStr: String,
    fgColor: Color,
    shadowColor: Color,
    grade: Int,
    scale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val posterFont = rememberVariableClockFontFamily(
        weight = 750,
        width = 68f,
        opticalSizeSp = 57f,
        grade = grade,
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy((-8f * scale).dp)) {
            Text(
                text = hours,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFamily = posterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = (54f * scale).sp,
                    lineHeight = (54f * scale).sp,
                    letterSpacing = (-1.5f * scale).sp,
                    shadow = Shadow(
                        color = shadowColor,
                        offset = Offset(0f, 2f * scale),
                        blurRadius = (6f * scale).coerceAtLeast(1f),
                    ),
                ),
                color = fgColor,
                maxLines = 1,
            )
            Text(
                text = minutes,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFamily = posterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = (54f * scale).sp,
                    lineHeight = (54f * scale).sp,
                    letterSpacing = (-1.5f * scale).sp,
                    shadow = Shadow(
                        color = shadowColor,
                        offset = Offset(0f, 2f * scale),
                        blurRadius = (6f * scale).coerceAtLeast(1f),
                    ),
                ),
                color = fgColor.copy(alpha = 0.86f),
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.width((14f * scale).dp))
        Box(
            modifier = Modifier
                .width((3f * scale).dp.coerceAtLeast(1.5.dp))
                .height((84f * scale).dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(modifier = Modifier.width((10f * scale).dp))
        Column(verticalArrangement = Arrangement.spacedBy((4f * scale).dp)) {
            Text(
                text = dateStr,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = (14f * scale).sp,
                    lineHeight = (18f * scale).sp,
                    shadow = Shadow(
                        color = shadowColor,
                        offset = Offset(0f, 1f * scale),
                        blurRadius = (4f * scale).coerceAtLeast(1f),
                    ),
                ),
                color = fgColor,
                maxLines = 1,
            )
            Text(
                text = weekStr,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = (12f * scale).sp,
                    lineHeight = (16f * scale).sp,
                    shadow = Shadow(
                        color = shadowColor,
                        offset = Offset(0f, 1f * scale),
                        blurRadius = (4f * scale).coerceAtLeast(1f),
                    ),
                ),
                color = fgColor.copy(alpha = 0.85f),
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeDialClock(
    hour: Int,
    minute: Int,
    dateStr: String,
    weekStr: String,
    dialShape: ExpressiveIconShape,
    isScrolling: Boolean,
    scale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val normalizedShape = normalizeDialShape(dialShape)

    var prevShape by remember { mutableStateOf(normalizedShape) }
    var activeShape by remember { mutableStateOf(normalizedShape) }
    val morphProgress = remember { Animatable(1f) }
    val dialMorphSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    LaunchedEffect(normalizedShape) {
        if (normalizedShape != activeShape) {
            prevShape = activeShape
            activeShape = normalizedShape
            morphProgress.snapTo(0f)
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = dialMorphSpec,
            )
        }
    }

    val morph = remember(prevShape, activeShape) {
        Morph(prevShape.toDialPolygon(), activeShape.toDialPolygon())
    }
    val dialPath = remember { Path() }
    val scaleMatrix = remember { Matrix() }

    val dialSizeDp = (128f * scale).dp

    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f)
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val hourHandColor = MaterialTheme.colorScheme.onSurface
    val minuteHandColor = MaterialTheme.colorScheme.primary
    val hubColor = MaterialTheme.colorScheme.tertiary
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
    ) {
        Canvas(modifier = Modifier.size(dialSizeDp)) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val radius = minOf(w, h) * 0.5f

            dialPath.reset()
            morph.toPath(morphProgress.value.coerceIn(0f, 1f), dialPath)
            scaleMatrix.reset()
            scaleMatrix.scale(w, h)
            dialPath.transform(scaleMatrix)

            drawPath(path = dialPath, color = surfaceColor)
            if (!isScrolling) {
                drawPath(
                    path = dialPath,
                    color = borderColor,
                    style = Stroke(width = (1.5f * scale).dp.toPx()),
                )
            }

            for (i in 0 until 4) {
                val angle = i * (PI / 2.0) - PI / 2.0
                val dotDist = radius * 0.72f
                drawCircle(
                    color = tickColor,
                    radius = (2.2f * scale).dp.toPx(),
                    center = Offset(
                        cx + (cos(angle) * dotDist).toFloat(),
                        cy + (sin(angle) * dotDist).toFloat(),
                    ),
                )
            }

            val hourAngle = ((hour % 12) + minute / 60f) * (PI / 6.0) - PI / 2.0
            val minuteAngle = minute * (PI / 30.0) - PI / 2.0

            drawLine(
                color = hourHandColor,
                start = Offset(cx, cy),
                end = Offset(
                    cx + (cos(hourAngle) * radius * 0.44f).toFloat(),
                    cy + (sin(hourAngle) * radius * 0.44f).toFloat(),
                ),
                strokeWidth = (4.5f * scale).dp.toPx(),
                cap = StrokeCap.Round,
            )

            drawLine(
                color = minuteHandColor,
                start = Offset(cx, cy),
                end = Offset(
                    cx + (cos(minuteAngle) * radius * 0.64f).toFloat(),
                    cy + (sin(minuteAngle) * radius * 0.64f).toFloat(),
                ),
                strokeWidth = (3.0f * scale).dp.toPx(),
                cap = StrokeCap.Round,
            )

            drawCircle(
                color = hubColor,
                radius = (4.5f * scale).dp.toPx(),
                center = Offset(cx, cy),
            )
        }

        Spacer(modifier = Modifier.height((6f * scale).dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
                .padding(horizontal = (10f * scale).dp, vertical = (3f * scale).dp),
        ) {
            Text(
                text = "$dateStr · $weekStr",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (11f * scale).sp,
                    lineHeight = (14f * scale).sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SculpturalDuoToneClock(
    hours: String,
    minutes: String,
    dateStr: String,
    weekStr: String,
    isLightStatusRegion: Boolean,
    fgColor: Color,
    shadowColor: Color,
    grade: Int,
    scale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accentColor = resolveSculpturalAccentColor(MaterialTheme.colorScheme, isLightStatusRegion)

    val hourFont = rememberVariableClockFontFamily(
        weight = 800,
        opticalSizeSp = 56f,
        roundness = 100f,
    )
    val minuteFont = rememberVariableClockFontFamily(
        weight = 300,
        opticalSizeSp = 54f,
        grade = grade,
        roundness = 0f,
    )

    Column(
        modifier = modifier
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((14f * scale).dp),
        ) {
            Text(
                text = hours,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFamily = hourFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (56f * scale).sp,
                    lineHeight = (56f * scale).sp,
                    letterSpacing = (-1f * scale).sp,
                    shadow = Shadow(
                        color = shadowColor,
                        offset = Offset(0f, 2f * scale),
                        blurRadius = (6f * scale).coerceAtLeast(1f),
                    ),
                ),
                color = accentColor,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f))
                    .padding(horizontal = (10f * scale).dp, vertical = (4f * scale).dp),
            ) {
                Text(
                    text = "$dateStr · $weekStr",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (11f * scale).sp,
                        lineHeight = (14f * scale).sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = minutes,
            style = MaterialTheme.typography.displayLarge.copy(
                fontFamily = minuteFont,
                fontWeight = FontWeight.Light,
                fontSize = (54f * scale).sp,
                lineHeight = (54f * scale).sp,
                letterSpacing = (-1f * scale).sp,
                shadow = Shadow(
                    color = shadowColor,
                    offset = Offset(0f, 2f * scale),
                    blurRadius = (6f * scale).coerceAtLeast(1f),
                ),
            ),
            color = fgColor,
            maxLines = 1,
            modifier = Modifier
                .offset(y = (-8f * scale).dp)
                .padding(start = (28f * scale).dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MinimalCornerClock(
    timeStr: String,
    shortDateStr: String,
    fullDateStr: String,
    fgColor: Color,
    shadowColor: Color,
    grade: Int,
    scale: Float,
    onTimeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showFullDate by remember { mutableStateOf(false) }

    val timeFont = rememberVariableClockFontFamily(
        weight = 600,
        opticalSizeSp = 24f,
        grade = grade,
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        Text(
            text = timeStr,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = timeFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = (24f * scale).sp,
                lineHeight = (28f * scale).sp,
                shadow = Shadow(
                    color = shadowColor,
                    offset = Offset(0f, 2f * scale),
                    blurRadius = (5f * scale).coerceAtLeast(1f),
                ),
            ),
            color = fgColor,
            maxLines = 1,
            modifier = Modifier.pointerInput(onTimeClick) {
                detectTapGestures(onTap = { onTimeClick() })
            },
        )
        Spacer(modifier = Modifier.width((8f * scale).dp))
        Box(
            modifier = Modifier
                .size((4f * scale).dp.coerceAtLeast(2.dp))
                .clip(CircleShape)
                .background(fgColor.copy(alpha = 0.72f)),
        )
        Spacer(modifier = Modifier.width((8f * scale).dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { showFullDate = !showFullDate },
                )
                .padding(horizontal = (10f * scale).dp, vertical = (4f * scale).dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(
                    visible = !showFullDate,
                    enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                        expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                        shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()),
                ) {
                    Text(
                        text = shortDateStr,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = (12f * scale).sp,
                            lineHeight = (16f * scale).sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
                AnimatedVisibility(
                    visible = showFullDate,
                    enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                        expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                        shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()),
                ) {
                    Text(
                        text = fullDateStr,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = (12f * scale).sp,
                            lineHeight = (16f * scale).sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ClockStyleThumbnail(
    style: ClockStyleId,
    dialShape: ExpressiveIconShape,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f))
            .padding(6.dp),
    ) {
        when (style) {
            ClockStyleId.HORIZON_PILL -> {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "10:24",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        VerticalDivider(modifier = Modifier.height(14.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "12日",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            ClockStyleId.EDITORIAL_SWISS -> {
                Column(horizontalAlignment = Alignment.Start) {
                    Row {
                        Text(
                            text = "10",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = ":24",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Light),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = "周五",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
            ClockStyleId.CONDENSED_POSTER -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(verticalArrangement = Arrangement.spacedBy((-4).dp)) {
                        Text(
                            text = "10",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.8).sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "24",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.8).sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(28.dp)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
            ClockStyleId.SHAPE_DIAL -> {
                val poly = remember(dialShape) { dialShape.toDialPolygon() }
                val morph = remember(poly) { Morph(poly, poly) }
                val path = remember { Path() }
                val matrix = remember { Matrix() }
                val dialBg = MaterialTheme.colorScheme.primaryContainer
                val handColor = MaterialTheme.colorScheme.onPrimaryContainer
                val hubColor = MaterialTheme.colorScheme.tertiary
                Canvas(modifier = Modifier.size(38.dp)) {
                    path.reset()
                    morph.toPath(0f, path)
                    matrix.reset()
                    matrix.scale(size.width, size.height)
                    path.transform(matrix)
                    drawPath(path, dialBg)
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    drawLine(
                        color = handColor,
                        start = Offset(cx, cy),
                        end = Offset(cx - size.width * 0.16f, cy - size.height * 0.14f),
                        strokeWidth = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = handColor,
                        start = Offset(cx, cy),
                        end = Offset(cx + size.width * 0.22f, cy - size.height * 0.22f),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(color = hubColor, radius = 2.4.dp.toPx(), center = Offset(cx, cy))
                }
            }
            ClockStyleId.SCULPTURAL_DUO_TONE -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "10",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "24",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Light),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.offset(x = 8.dp, y = (-4).dp),
                    )
                }
            }
            ClockStyleId.MINIMAL_CORNER -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = "10:24 · 12日",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.align(Alignment.BottomStart),
                    )
                }
            }
            ClockStyleId.NONE -> {
                Text(
                    text = "纯享",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
