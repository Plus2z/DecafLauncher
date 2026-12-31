package dev.decaf.launcher.ui.workspace

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.core.data.workspace.WorkspaceCellItem
import dev.decaf.launcher.core.data.workspace.WorkspaceReconciler
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

enum class TopDropAction {
    APP_INFO,
    REMOVE,
    UNINSTALL,
}

@Immutable
data class WorkspaceDragSession(
    val draggedItemId: String,
    val draggedApp: AppEntry?,
    val draggedFolder: WorkspaceCellItem.FolderItem?,
    val extractedFromFolderId: String? = null,
    val pointerRootOffset: Offset = Offset.Zero,
    val hoveredMergeTargetId: String? = null,
    val hoveredSlot: Triple<Int, Int, Int>? = null,
    val hoveredTopAction: TopDropAction? = null,
)

@Immutable
data class GridGeometry(
    val columns: Int,
    val rows: Int,
    val leftPx: Float,
    val topPx: Float,
    val cellWidthPx: Float,
    val cellHeightPx: Float,
    val iconSizeDp: Dp,
) {
    fun slotCenter(row: Int, col: Int): Offset = Offset(
        x = leftPx + (col + 0.5f) * cellWidthPx,
        y = topPx + (row + 0.5f) * cellHeightPx,
    )

    fun mapRootPointerToGridSpace(
        pointerRootOffset: Offset,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        workspaceScale: Float,
    ): Offset {
        if (workspaceScale <= 0.01f || kotlin.math.abs(workspaceScale - 1f) < 0.001f) {
            return pointerRootOffset
        }
        val centerX = viewportWidthPx * 0.5f
        val centerY = viewportHeightPx * 0.5f
        return Offset(
            x = centerX + (pointerRootOffset.x - centerX) / workspaceScale,
            y = centerY + (pointerRootOffset.y - centerY) / workspaceScale,
        )
    }

    fun hitTestSlot(
        page: Int,
        pointer: Offset,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
    ): Triple<Int, Int, Int>? {
        val col = floor((pointer.x - leftPx) / cellWidthPx).toInt()
        val row = floor((pointer.y - topPx) / cellHeightPx).toInt()
        if (!WorkspaceReconciler.isValidSlot(page, row, col, columns, rows)) return null
        val slot = Triple(page, row, col)
        return if (slot in blockedSlots) null else slot
    }

    fun findMergeTarget(
        page: Int,
        pointer: Offset,
        itemsOnPage: List<WorkspaceCellItem>,
        draggedItemId: String,
    ): String? {
        val thresholdPx = cellWidthPx * 0.40f
        var bestId: String? = null
        var bestDist = Float.MAX_VALUE
        for (item in itemsOnPage) {
            if (item.id == draggedItemId || item.page != page) continue
            val center = slotCenter(item.row, item.col)
            val dist = hypot(pointer.x - center.x, pointer.y - center.y)
            if (dist <= thresholdPx && dist < bestDist) {
                bestDist = dist
                bestId = item.id
            }
        }
        return bestId
    }
}

@Composable
fun WorkspaceGridPage(
    pageIndex: Int,
    items: List<WorkspaceCellItem>,
    columns: Int,
    rows: Int,
    appsRepository: LauncherAppsRepository,
    iconShape: ExpressiveIconShape,
    iconScale: Float,
    hideLabels: Boolean,
    isDarkPlate: Boolean,
    topReservedDp: Dp,
    bottomReservedDp: Dp,
    dragSession: WorkspaceDragSession?,
    onGeometryReady: (GridGeometry) -> Unit,
    onAppClick: (WorkspaceCellItem.AppItem) -> Unit,
    onFolderClick: (WorkspaceCellItem.FolderItem) -> Unit,
    onItemLongPress: (WorkspaceCellItem, Rect) -> Unit,
    onItemDragStart: (WorkspaceCellItem, Offset) -> Unit,
    onItemDragMove: (Offset) -> Unit,
    onItemDragEnd: () -> Unit,
    onBlankLongPress: () -> Unit,
    onBlankDoubleTap: () -> Unit,
    modifier: Modifier = Modifier,
    itemLongPressEnabled: Boolean = true,
    systemGesturesBottomPx: Float = 0f,
    onBlankTap: () -> Unit = {},
    onBlankSwipeUp: () -> Unit = {},
    onBlankSwipeDown: () -> Unit = {},
    onBlankPinchIn: () -> Unit = {},
    onBlankPinchOut: () -> Unit = {},
    homeWidgets: List<HomeWidgetEntity> = emptyList(),
    renderHomeWidget: (@Composable (HomeWidgetEntity, Dp, Dp) -> Unit)? = null,
    pageZeroContentTopPx: Float = 0f,
) {
    val density = LocalDensity.current
    val labelColor = if (isDarkPlate) Color(0xFFF5F7F8) else Color(0xFF1A1C1E)
    val labelShadowColor = if (isDarkPlate) Color(0x66000000) else Color(0x22FFFFFF)
    val currentWidgets by rememberUpdatedState(homeWidgets)
    val currentColumns by rememberUpdatedState(columns)
    val currentRows by rememberUpdatedState(rows)
    val currentSystemGesturesBottomPx by rememberUpdatedState(systemGesturesBottomPx)
    val currentOnBlankTap by rememberUpdatedState(onBlankTap)
    val currentOnBlankLongPress by rememberUpdatedState(onBlankLongPress)
    val currentOnBlankDoubleTap by rememberUpdatedState(onBlankDoubleTap)
    val currentOnBlankSwipeUp by rememberUpdatedState(onBlankSwipeUp)
    val currentOnBlankSwipeDown by rememberUpdatedState(onBlankSwipeDown)
    val currentOnBlankPinchIn by rememberUpdatedState(onBlankPinchIn)
    val currentOnBlankPinchOut by rememberUpdatedState(onBlankPinchOut)
    val metricsHolder = remember { LocalGridMetricsHolder() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .pointerInput(pageIndex) {
                detectTapGestures(
                    onTap = { currentOnBlankTap() },
                    onDoubleTap = { currentOnBlankDoubleTap() },
                    onLongPress = { currentOnBlankLongPress() },
                )
            }
            .pointerInput(pageIndex) {
                val swipeThresholdPx = with(density) { 36.dp.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startPos = down.position

                    if (startPos.y >= size.height - currentSystemGesturesBottomPx) {
                        return@awaitEachGesture
                    }
                    val hitCol = floor(startPos.x / metricsHolder.cellWidthPx).toInt()
                    val hitRow = floor((startPos.y - metricsHolder.topPadPx) / metricsHolder.cellHeightPx).toInt()
                    val validSlot = startPos.y >= metricsHolder.contentTopPx &&
                        WorkspaceReconciler.isValidSlot(
                            pageIndex,
                            hitRow,
                            hitCol,
                            currentColumns,
                            currentRows,
                        )
                    val startedOnWidget = validSlot && isSlotOccupiedByWidget(
                        pageIndex = pageIndex,
                        row = hitRow,
                        col = hitCol,
                        columns = currentColumns,
                        rows = currentRows,
                        widgets = currentWidgets,
                    )
                    if (startedOnWidget) {
                        return@awaitEachGesture
                    }

                    val touchSlop = viewConfiguration.touchSlop
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } > 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed || change.isConsumed) break

                        val dx = change.position.x - startPos.x
                        val dy = change.position.y - startPos.y
                        when (classifyVerticalSwipe(dx, dy, touchSlop, swipeThresholdPx)) {
                            VerticalSwipeDecision.UNDECIDED -> Unit
                            VerticalSwipeDecision.CONSUME_VERTICAL -> change.consume()
                            VerticalSwipeDecision.TRIGGER_UP -> {
                                change.consume()
                                currentOnBlankSwipeUp()
                                break
                            }
                            VerticalSwipeDecision.TRIGGER_DOWN -> {
                                change.consume()
                                currentOnBlankSwipeDown()
                                break
                            }
                            VerticalSwipeDecision.ABORT_NON_VERTICAL -> break
                        }
                    }
                }
            }
            .pointerInput(pageIndex) {
                val minInitialSpanPx = with(density) { 48.dp.toPx() }
                val minDeltaPx = with(density) { 36.dp.toPx() }
                fun isPointOnWidget(position: Offset): Boolean {
                    if (position.y < metricsHolder.contentTopPx) return false
                    val hitCol = floor(position.x / metricsHolder.cellWidthPx).toInt()
                    val hitRow = floor((position.y - metricsHolder.topPadPx) / metricsHolder.cellHeightPx).toInt()
                    if (!WorkspaceReconciler.isValidSlot(pageIndex, hitRow, hitCol, currentColumns, currentRows)) {
                        return false
                    }
                    return isSlotOccupiedByWidget(
                        pageIndex = pageIndex,
                        row = hitRow,
                        col = hitCol,
                        columns = currentColumns,
                        rows = currentRows,
                        widgets = currentWidgets,
                    )
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (isPointOnWidget(down.position)) {
                        return@awaitEachGesture
                    }
                    var initialSpan: Float? = null
                    var triggered = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            if (pressed.any { it.isConsumed }) break
                            val p0 = pressed[0].position
                            val p1 = pressed[1].position
                            val span = hypot(p0.x - p1.x, p0.y - p1.y)
                            if (initialSpan == null) {
                                if (isPointOnWidget(p0) || isPointOnWidget(p1)) break
                                initialSpan = span
                            } else if (!triggered) {
                                when {
                                    isPinchInTriggered(
                                        initialSpanPx = initialSpan,
                                        currentSpanPx = span,
                                        minInitialSpanPx = minInitialSpanPx,
                                        minDeltaPx = minDeltaPx,
                                    ) -> {
                                        triggered = true
                                        pressed.forEach { it.consume() }
                                        currentOnBlankPinchIn()
                                        break
                                    }
                                    isPinchOutTriggered(
                                        initialSpanPx = initialSpan,
                                        currentSpanPx = span,
                                        minInitialSpanPx = minInitialSpanPx,
                                        minDeltaPx = minDeltaPx,
                                    ) -> {
                                        triggered = true
                                        pressed.forEach { it.consume() }
                                        currentOnBlankPinchOut()
                                        break
                                    }
                                }
                            }
                        } else if (initialSpan != null) {
                            break
                        }
                    }
                }
            },
    ) {
        val horizPadPx = with(density) { 16.dp.toPx() }
        val topPadPx = with(density) { topReservedDp.toPx() }
        val bottomPadPx = with(density) { bottomReservedDp.toPx() }

        val availWidthPx = constraints.maxWidth.toFloat()
        val verticalMetrics = computeWorkspaceVerticalGridMetrics(
            pageIndex = pageIndex,
            rows = rows,
            containerHeightPx = constraints.maxHeight.toFloat(),
            topPadPx = topPadPx,
            bottomPadPx = bottomPadPx,
            pageZeroContentTopPx = pageZeroContentTopPx,
        )

        val cellWidthPx = availWidthPx / columns
        val cellHeightPx = verticalMetrics.cellHeightPx
        val gridOriginTopPx = verticalMetrics.gridOriginTopPx
        metricsHolder.topPadPx = gridOriginTopPx
        metricsHolder.contentTopPx = verticalMetrics.contentTopPx
        metricsHolder.cellWidthPx = cellWidthPx.coerceAtLeast(1f)
        metricsHolder.cellHeightPx = cellHeightPx.coerceAtLeast(1f)

        val baseIconDp = if (columns >= 4) 52.dp else 56.dp
        val desiredIconDp = baseIconDp * iconScale
        val labelReserveDp = if (hideLabels) 12.dp else 28.dp
        val desiredCellDp = desiredIconDp + labelReserveDp
        val actualCellDp = with(density) { cellHeightPx.toDp() }
        val kFit = min(1f, actualCellDp / desiredCellDp)
        val finalIconDp = (desiredIconDp * kFit).coerceAtLeast(36.dp)

        val geometry = GridGeometry(
            columns = columns,
            rows = rows,
            leftPx = horizPadPx,
            topPx = gridOriginTopPx,
            cellWidthPx = cellWidthPx,
            cellHeightPx = cellHeightPx,
            iconSizeDp = finalIconDp,
        )
        val lastReportedGeometry = remember { mutableStateOf<GridGeometry?>(null) }
        val currentOnGeometryReady by rememberUpdatedState(onGeometryReady)
        SideEffect {
            if (lastReportedGeometry.value != geometry) {
                lastReportedGeometry.value = geometry
                currentOnGeometryReady(geometry)
            }
        }

        val cellWidthDp = with(density) { cellWidthPx.toDp() }
        val cellHeightDp = with(density) { cellHeightPx.toDp() }

        for (item in items) {
            if (!WorkspaceReconciler.isValidSlot(pageIndex, item.row, item.col, columns, rows)) continue

            key(item.id) {
                val xPx = (item.col * cellWidthPx).roundToInt()
                val yPx = (gridOriginTopPx + item.row * cellHeightPx).roundToInt()

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset { IntOffset(xPx, yPx) }
                        .size(cellWidthDp, cellHeightDp),
                ) {
                    WorkspaceCellView(
                        item = item,
                        appsRepository = appsRepository,
                        iconSize = finalIconDp,
                        iconShape = iconShape,
                        hideLabels = hideLabels,
                        labelColor = labelColor,
                        labelShadowColor = labelShadowColor,
                        isDarkPlate = isDarkPlate,
                        isMergeTarget = dragSession?.hoveredMergeTargetId == item.id,
                        isBeingDragged = dragSession?.draggedItemId == item.id,
                        onClick = {
                            when (item) {
                                is WorkspaceCellItem.AppItem -> onAppClick(item)
                                is WorkspaceCellItem.FolderItem -> onFolderClick(item)
                            }
                        },
                        onLongPress = { anchorBounds ->
                            onItemLongPress(item, anchorBounds)
                        },
                        onDragStart = { rootOffset ->
                            onItemDragStart(item, rootOffset)
                        },
                        onDragMove = onItemDragMove,
                        onDragEnd = onItemDragEnd,
                        longPressEnabled = itemLongPressEnabled,
                    )
                }
            }
        }

        if (renderHomeWidget != null && homeWidgets.isNotEmpty()) {
            val minRow = WorkspaceReconciler.minRowForPage(pageIndex, rows)
            for (widget in homeWidgets) {
                key(widget.appWidgetId) {
                    val clampedCol = widget.col.coerceIn(0, (columns - 1).coerceAtLeast(0))
                    val clampedRow = widget.row.coerceIn(minRow, (rows - 1).coerceAtLeast(minRow))
                    val clampedSpanX = widget.spanX.coerceIn(1, (columns - clampedCol).coerceAtLeast(1))
                    val clampedSpanY = widget.spanY.coerceIn(1, (rows - clampedRow).coerceAtLeast(1))

                    val widgetWidthDp = cellWidthDp * clampedSpanX
                    val widgetHeightDp = cellHeightDp * clampedSpanY
                    val xPx = (clampedCol * cellWidthPx).roundToInt()
                    val yPx = (gridOriginTopPx + clampedRow * cellHeightPx).roundToInt()

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(xPx, yPx) }
                            .size(widgetWidthDp, widgetHeightDp)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(DecafCornerTokens.Large)),
                    ) {
                        renderHomeWidget(
                            widget,
                            (widgetWidthDp - 4.dp).coerceAtLeast(40.dp),
                            (widgetHeightDp - 4.dp).coerceAtLeast(40.dp),
                        )
                    }
                }
            }
        }
    }
}

private class LocalGridMetricsHolder {
    var topPadPx: Float = 0f
    var contentTopPx: Float = 0f
    var cellWidthPx: Float = 1f
    var cellHeightPx: Float = 1f
}

@Immutable
internal data class WorkspaceVerticalGridMetrics(
    val contentTopPx: Float,
    val gridOriginTopPx: Float,
    val cellHeightPx: Float,
)

internal fun computeWorkspaceVerticalGridMetrics(
    pageIndex: Int,
    rows: Int,
    containerHeightPx: Float,
    topPadPx: Float,
    bottomPadPx: Float,
    pageZeroContentTopPx: Float = 0f,
): WorkspaceVerticalGridMetrics {
    val safeRows = rows.coerceAtLeast(1)
    if (pageIndex == 0 && pageZeroContentTopPx > 0f) {
        val minRow = WorkspaceReconciler.minRowForPage(0, safeRows)
        val visibleRows = (safeRows - minRow).coerceAtLeast(1)
        val contentTop = maxOf(topPadPx, pageZeroContentTopPx)
        val availH = (containerHeightPx - contentTop - bottomPadPx).coerceAtLeast(100f)
        val cellH = availH / visibleRows
        return WorkspaceVerticalGridMetrics(
            contentTopPx = contentTop,
            gridOriginTopPx = contentTop - minRow * cellH,
            cellHeightPx = cellH,
        )
    }
    val availH = (containerHeightPx - topPadPx - bottomPadPx).coerceAtLeast(100f)
    val cellH = availH / safeRows
    return WorkspaceVerticalGridMetrics(
        contentTopPx = topPadPx,
        gridOriginTopPx = topPadPx,
        cellHeightPx = cellH,
    )
}

internal fun computePageZeroContentTopPx(
    windowHeightPx: Float,
    clockStyle: ClockStyleId,
    density: Float,
    scale: Float = 1f,
): Float {
    if (windowHeightPx <= 0f) return 0f
    val clearanceDp = if (clockStyle == ClockStyleId.HORIZON_PILL) 28f else 12f
    return windowHeightPx + clearanceDp * density.coerceAtLeast(0.5f) * scale.coerceIn(0.18f, 1.5f)
}

internal enum class VerticalSwipeDecision {
    UNDECIDED,
    CONSUME_VERTICAL,
    TRIGGER_UP,
    TRIGGER_DOWN,
    ABORT_NON_VERTICAL,
}

@Immutable
data class WorkspaceVerticalPadding(
    val topPaddingDp: Dp,
    val bottomPaddingDp: Dp,
)

internal fun computeWorkspaceDynamicPaddingDp(
    availWidthDp: Float,
    columns: Int,
    visualIconDp: Float,
    hideLabels: Boolean,
    useDrawerMode: Boolean,
    statusBarTopDp: Float,
    navBarBottomDp: Float,
    drawerHotseatReserveDp: Float = 112f,
): WorkspaceVerticalPadding {
    val safeCols = columns.coerceAtLeast(1)
    val cellWidthDp = availWidthDp.coerceAtLeast(0f) / safeCols
    val horizontalGapDp = (cellWidthDp - visualIconDp).coerceAtLeast(0f)
    val dynamicTopDp = (horizontalGapDp * 1.1f).coerceIn(28f, 36f)
    val topDp = statusBarTopDp.coerceAtLeast(0f) + dynamicTopDp
    val bottomDp = if (useDrawerMode) {
        navBarBottomDp.coerceAtLeast(0f) + drawerHotseatReserveDp
    } else {
        val dynamicBottomDp = if (hideLabels) {
            (horizontalGapDp * 0.75f).coerceIn(24f, 28f)
        } else {
            (horizontalGapDp * 0.65f).coerceIn(18f, 22f)
        }
        navBarBottomDp.coerceAtLeast(0f) + dynamicBottomDp
    }
    return WorkspaceVerticalPadding(
        topPaddingDp = topDp.dp,
        bottomPaddingDp = bottomDp.dp,
    )
}

internal fun isSlotOccupiedByWidget(
    pageIndex: Int,
    row: Int,
    col: Int,
    columns: Int,
    rows: Int,
    widgets: List<HomeWidgetEntity>,
): Boolean {
    if (widgets.isEmpty()) return false
    val minRow = WorkspaceReconciler.minRowForPage(pageIndex, rows)
    return widgets.any { widget ->
        val clampedCol = widget.col.coerceIn(0, (columns - 1).coerceAtLeast(0))
        val clampedRow = widget.row.coerceIn(minRow, (rows - 1).coerceAtLeast(minRow))
        val clampedSpanX = widget.spanX.coerceIn(1, (columns - clampedCol).coerceAtLeast(1))
        val clampedSpanY = widget.spanY.coerceIn(1, (rows - clampedRow).coerceAtLeast(1))
        row in clampedRow until (clampedRow + clampedSpanY) &&
            col in clampedCol until (clampedCol + clampedSpanX)
    }
}

internal fun classifyVerticalSwipe(
    dx: Float,
    dy: Float,
    touchSlop: Float,
    swipeThresholdPx: Float,
): VerticalSwipeDecision {
    val dist = hypot(dx, dy)
    if (dist <= touchSlop) {
        return VerticalSwipeDecision.UNDECIDED
    }
    if (abs(dy) <= abs(dx) * 1.732f) {
        return VerticalSwipeDecision.ABORT_NON_VERTICAL
    }
    return when {
        dy < 0f && -dy >= swipeThresholdPx -> VerticalSwipeDecision.TRIGGER_UP
        dy > 0f && dy >= swipeThresholdPx -> VerticalSwipeDecision.TRIGGER_DOWN
        else -> VerticalSwipeDecision.CONSUME_VERTICAL
    }
}

internal fun isPinchInTriggered(
    initialSpanPx: Float,
    currentSpanPx: Float,
    minInitialSpanPx: Float,
    pinchRatioThreshold: Float = 0.78f,
    minDeltaPx: Float = 36f,
): Boolean {
    if (initialSpanPx < minInitialSpanPx) return false
    val spanDelta = initialSpanPx - currentSpanPx
    return spanDelta >= minDeltaPx && (currentSpanPx / initialSpanPx) <= pinchRatioThreshold
}

internal fun isPinchOutTriggered(
    initialSpanPx: Float,
    currentSpanPx: Float,
    minInitialSpanPx: Float,
    pinchOutRatioThreshold: Float = 1.28f,
    minDeltaPx: Float = 36f,
): Boolean {
    if (initialSpanPx < minInitialSpanPx) return false
    val spanDelta = currentSpanPx - initialSpanPx
    return spanDelta >= minDeltaPx && (currentSpanPx / initialSpanPx) >= pinchOutRatioThreshold
}
