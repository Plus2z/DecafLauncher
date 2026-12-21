package dev.decaf.launcher.ui.feed

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.decaf.launcher.core.theme.DecafCornerTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeWidgetResizeFrame(
    appWidgetId: Int,
    currentSpanX: Int,
    currentSpanY: Int,
    minSpanX: Int = 1,
    minSpanY: Int = 1,
    maxColsAllowed: Int,
    maxRowsAllowed: Int,
    onConfirmResize: (spanX: Int, spanY: Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onSpanPreview: ((spanX: Int, spanY: Int) -> Unit)? = null,
    onDeleteWidget: (() -> Unit)? = null,
    onReconfigureWidget: (() -> Unit)? = null,
    canResizeHorizontal: Boolean = true,
    canResizeVertical: Boolean = true,
    currentPage: Int = 0,
    totalPages: Int = 1,
    currentRow: Int = 0,
    currentCol: Int = 0,
    totalRows: Int = maxRowsAllowed,
    minRowForPage: (Int) -> Int = { if (it == 0) 2 else 0 },
    siblingWidgetCellsByPage: Map<Int, Set<Pair<Int, Int>>> = emptyMap(),
    appCellsByPage: Map<Int, Set<Pair<Int, Int>>> = emptyMap(),
    onConfirmPlacement: ((page: Int, row: Int, col: Int, spanX: Int, spanY: Int) -> Unit)? = null,
) {
    val safeMaxCols = maxColsAllowed.coerceAtLeast(1)
    val safeTotalRows = totalRows.coerceAtLeast(1)
    val initialMinRow = minRowForPage(currentPage.coerceAtLeast(0))
        .coerceIn(0, (safeTotalRows - 1).coerceAtLeast(0))
    val initialMaxRows = (safeTotalRows - initialMinRow).coerceAtLeast(1)

    val safeMinX = minSpanX.coerceIn(1, safeMaxCols)
    val safeMinY = minSpanY.coerceIn(1, safeTotalRows)

    var page by remember(appWidgetId, currentPage) {
        mutableIntStateOf(currentPage.coerceAtLeast(0))
    }
    val activeMinRow = minRowForPage(page).coerceIn(0, (safeTotalRows - 1).coerceAtLeast(0))
    val activeMaxRowsAllowed = (safeTotalRows - activeMinRow).coerceAtLeast(1)

    var spanX by remember(appWidgetId, currentSpanX, safeMaxCols) {
        mutableIntStateOf(FeedResizeMath.clampHomeWidgetSpan(currentSpanX, safeMinX, safeMaxCols))
    }
    var spanY by remember(appWidgetId, currentSpanY, initialMaxRows) {
        mutableIntStateOf(
            FeedResizeMath.clampHomeWidgetSpan(
                currentSpanY,
                safeMinY.coerceAtMost(initialMaxRows),
                initialMaxRows,
            ),
        )
    }
    var row by remember(appWidgetId, currentRow, initialMinRow, safeTotalRows) {
        mutableIntStateOf(currentRow.coerceIn(initialMinRow, (safeTotalRows - spanY).coerceAtLeast(initialMinRow)))
    }
    var col by remember(appWidgetId, currentCol, safeMaxCols) {
        mutableIntStateOf(currentCol.coerceIn(0, (safeMaxCols - spanX).coerceAtLeast(0)))
    }
    var collisionHint by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(collisionHint) {
        if (collisionHint != null) {
            delay(1600L)
            collisionHint = null
        }
    }

    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = true) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress
            }
            predictiveBackProgress = 0f
            onDismiss()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    val spatialDpSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
    val spatialFloatSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val fastSpatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val scrimEffectsSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()

    val scrimAlpha by animateFloatAsState(
        targetValue = 0.52f * (1f - predictiveBackProgress * 0.5f),
        animationSpec = scrimEffectsSpec,
        label = "widgetResizeScrimAlpha",
    )

    val scope = rememberCoroutineScope()
    val entranceScale = remember(appWidgetId) { Animatable(0.92f) }
    val leftHandleBounce = remember { Animatable(1f) }
    val rightHandleBounce = remember { Animatable(1f) }
    val topHandleBounce = remember { Animatable(1f) }
    val bottomHandleBounce = remember { Animatable(1f) }

    fun blockedCellsOn(targetPage: Int): Set<Pair<Int, Int>> {
        val widgetCells = siblingWidgetCellsByPage[targetPage].orEmpty()
        val appCells = appCellsByPage[targetPage].orEmpty()
        if (widgetCells.isEmpty()) return appCells
        if (appCells.isEmpty()) return widgetCells
        return widgetCells + appCells
    }

    fun collisionMessageFor(
        targetPage: Int,
        targetRow: Int,
        targetCol: Int,
        targetSpanX: Int,
        targetSpanY: Int,
    ): String {
        val candidateCells = FeedResizeMath.occupiedCells(targetRow, targetCol, targetSpanX, targetSpanY)
        val hitsApp = appCellsByPage[targetPage].orEmpty().any { it in candidateCells }
        val hitsWidget = siblingWidgetCellsByPage[targetPage].orEmpty().any { it in candidateCells }
        return when {
            hitsApp && hitsWidget -> "与同页应用图标和小组件位置冲突"
            hitsApp -> "与同页已有应用图标位置冲突"
            else -> "与同页已有小组件位置冲突"
        }
    }

    fun updatePlacement(
        nextPage: Int = page,
        nextRow: Int = row,
        nextCol: Int = col,
        nextSpanX: Int = spanX,
        nextSpanY: Int = spanY,
    ): Boolean {
        val pageMinRow = minRowForPage(nextPage).coerceIn(0, (safeTotalRows - 1).coerceAtLeast(0))
        val pageMaxSpanY = (safeTotalRows - pageMinRow).coerceAtLeast(1)
        val clampedX = FeedResizeMath.clampHomeWidgetSpan(nextSpanX, safeMinX, safeMaxCols)
        val clampedY = FeedResizeMath.clampHomeWidgetSpan(
            nextSpanY,
            safeMinY.coerceAtMost(pageMaxSpanY),
            pageMaxSpanY,
        )
        val clampedCol = nextCol.coerceIn(0, (safeMaxCols - clampedX).coerceAtLeast(0))
        val clampedRow = nextRow.coerceIn(pageMinRow, (safeTotalRows - clampedY).coerceAtLeast(pageMinRow))
        val blocked = blockedCellsOn(nextPage)
        val fits = FeedResizeMath.canPlaceHomeWidget(
            row = clampedRow,
            col = clampedCol,
            spanX = clampedX,
            spanY = clampedY,
            minRow = pageMinRow,
            totalRows = safeTotalRows,
            totalCols = safeMaxCols,
            blockedCells = blocked,
        )
        if (!fits) {
            collisionHint = collisionMessageFor(nextPage, clampedRow, clampedCol, clampedX, clampedY)
            return false
        }
        val spanChanged = clampedX != spanX || clampedY != spanY
        page = nextPage
        row = clampedRow
        col = clampedCol
        spanX = clampedX
        spanY = clampedY
        if (spanChanged) {
            onSpanPreview?.invoke(clampedX, clampedY)
        }
        return true
    }

    fun applyEdgeResize(
        edge: WidgetResizeEdge,
        stepDelta: Int,
        handleBounce: Animatable<Float, *>,
    ) {
        val pageMinRow = minRowForPage(page).coerceIn(0, (safeTotalRows - 1).coerceAtLeast(0))
        val pageMaxSpanY = (safeTotalRows - pageMinRow).coerceAtLeast(1)
        val result = FeedResizeMath.resizeHomeWidgetEdge(
            edge = edge,
            row = row,
            col = col,
            spanX = spanX,
            spanY = spanY,
            stepDelta = stepDelta,
            minSpanX = safeMinX,
            minSpanY = safeMinY.coerceAtMost(pageMaxSpanY),
            minRow = pageMinRow,
            totalRows = safeTotalRows,
            totalCols = safeMaxCols,
            blockedCells = blockedCellsOn(page),
        )
        if (result.applied) {
            val spanChanged = result.spanX != spanX || result.spanY != spanY
            row = result.row
            col = result.col
            spanX = result.spanX
            spanY = result.spanY
            if (spanChanged) {
                onSpanPreview?.invoke(result.spanX, result.spanY)
            }
        }
        if (result.hitCollision) {
            val probeRow = when (edge) {
                WidgetResizeEdge.TOP -> (row + stepDelta).coerceAtLeast(pageMinRow)
                else -> row
            }
            val probeCol = when (edge) {
                WidgetResizeEdge.LEFT -> (col + stepDelta).coerceAtLeast(0)
                else -> col
            }
            val probeSpanX = when (edge) {
                WidgetResizeEdge.LEFT -> (spanX - stepDelta).coerceAtLeast(safeMinX)
                WidgetResizeEdge.RIGHT -> (spanX + stepDelta).coerceAtLeast(safeMinX)
                else -> spanX
            }
            val probeSpanY = when (edge) {
                WidgetResizeEdge.TOP -> (spanY - stepDelta).coerceAtLeast(safeMinY)
                WidgetResizeEdge.BOTTOM -> (spanY + stepDelta).coerceAtLeast(safeMinY)
                else -> spanY
            }
            collisionHint = collisionMessageFor(page, probeRow, probeCol, probeSpanX, probeSpanY)
        }
        if (result.hitCollision || result.hitBoundary || !result.applied) {
            scope.launch {
                handleBounce.animateTo(1.5f, fastSpatialSpec)
                handleBounce.animateTo(1f, fastSpatialSpec)
            }
        }
    }

    fun switchToPage(targetPage: Int) {
        val safeTarget = targetPage.coerceAtLeast(0)
        if (safeTarget == page) return
        val pageMinRow = minRowForPage(safeTarget).coerceIn(0, (safeTotalRows - 1).coerceAtLeast(0))
        val pageMaxSpanY = (safeTotalRows - pageMinRow).coerceAtLeast(1)
        val candidateSpanX = spanX.coerceIn(safeMinX, safeMaxCols)
        val candidateSpanY = spanY.coerceIn(safeMinY.coerceAtMost(pageMaxSpanY), pageMaxSpanY)
        val blocked = blockedCellsOn(safeTarget)
        val preferredRow = row.coerceIn(pageMinRow, (safeTotalRows - candidateSpanY).coerceAtLeast(pageMinRow))
        val preferredCol = col.coerceIn(0, (safeMaxCols - candidateSpanX).coerceAtLeast(0))

        if (FeedResizeMath.canPlaceHomeWidget(
                row = preferredRow,
                col = preferredCol,
                spanX = candidateSpanX,
                spanY = candidateSpanY,
                minRow = pageMinRow,
                totalRows = safeTotalRows,
                totalCols = safeMaxCols,
                blockedCells = blocked,
            )
        ) {
            updatePlacement(safeTarget, preferredRow, preferredCol, candidateSpanX, candidateSpanY)
            return
        }

        val maxStartRow = (safeTotalRows - candidateSpanY).coerceAtLeast(pageMinRow)
        val maxStartCol = (safeMaxCols - candidateSpanX).coerceAtLeast(0)
        for (r in pageMinRow..maxStartRow) {
            for (c in 0..maxStartCol) {
                if (FeedResizeMath.canPlaceHomeWidget(
                        row = r,
                        col = c,
                        spanX = candidateSpanX,
                        spanY = candidateSpanY,
                        minRow = pageMinRow,
                        totalRows = safeTotalRows,
                        totalCols = safeMaxCols,
                        blockedCells = blocked,
                    )
                ) {
                    updatePlacement(safeTarget, r, c, candidateSpanX, candidateSpanY)
                    return
                }
            }
        }
        collisionHint = "第 ${safeTarget + 1} 页暂无足够空间"
    }

    fun updateSpan(nextX: Int, nextY: Int) {
        updatePlacement(nextSpanX = nextX, nextSpanY = nextY)
    }

    LaunchedEffect(appWidgetId) {
        onSpanPreview?.invoke(spanX, spanY)
        entranceScale.animateTo(1f, spatialFloatSpec)
    }

    val siblingCellsOnCurrentPage = siblingWidgetCellsByPage[page].orEmpty()
    val appCellsOnCurrentPage = appCellsByPage[page].orEmpty()
    val maxPageSelectorIndex = maxOf(totalPages, page + 1)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .graphicsLayer {
                    val backScale = entranceScale.value * (1f - predictiveBackProgress * 0.06f)
                    scaleX = backScale
                    scaleY = backScale
                },
        ) {

            Surface(
                shape = RoundedCornerShape(DecafCornerTokens.ExtraLarge),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 3.dp,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "第 ${page + 1} 页 · 位置 (${row + 1}, ${col + 1}) · 尺寸 ${spanX}×${spanY}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = collisionHint ?: "拖动框体移动位置 · 拖动边点调整尺寸 ($safeMinX–$safeMaxCols 列 · $safeMinY–$activeMaxRowsAllowed 行)",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (collisionHint != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 20.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                val cellWidthDp = ((maxWidth - 48.dp) / safeMaxCols).coerceIn(44.dp, 88.dp)
                val cellHeightDp = ((maxHeight - 48.dp) / activeMaxRowsAllowed).coerceIn(44.dp, 88.dp)
                val density = LocalDensity.current
                val cellWidthPx = with(density) { cellWidthDp.toPx() }
                val cellHeightPx = with(density) { cellHeightDp.toPx() }

                val animatedWidth by animateDpAsState(
                    targetValue = cellWidthDp * spanX,
                    animationSpec = spatialDpSpec,
                    label = "resizeFrameWidth",
                )
                val animatedHeight by animateDpAsState(
                    targetValue = cellHeightDp * spanY,
                    animationSpec = spatialDpSpec,
                    label = "resizeFrameHeight",
                )
                val animatedOffsetX by animateDpAsState(
                    targetValue = cellWidthDp * col,
                    animationSpec = spatialDpSpec,
                    label = "resizeFrameOffsetX",
                )
                val animatedOffsetY by animateDpAsState(
                    targetValue = cellHeightDp * (row - activeMinRow).coerceAtLeast(0),
                    animationSpec = spatialDpSpec,
                    label = "resizeFrameOffsetY",
                )

                val totalGridWidthDp = cellWidthDp * safeMaxCols
                val totalGridHeightDp = cellHeightDp * activeMaxRowsAllowed

                Box(
                    modifier = Modifier.size(width = totalGridWidthDp, height = totalGridHeightDp),
                ) {

                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        for (relRow in 0 until activeMaxRowsAllowed) {
                            val absRow = activeMinRow + relRow
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                for (c in 0 until safeMaxCols) {
                                    val cell = absRow to c
                                    val isBlockedBySibling = cell in siblingCellsOnCurrentPage
                                    val isBlockedByApp = cell in appCellsOnCurrentPage
                                    Box(
                                        modifier = Modifier
                                            .size(width = cellWidthDp - 2.dp, height = cellHeightDp - 2.dp)
                                            .clip(RoundedCornerShape(DecafCornerTokens.Small))
                                            .background(
                                                when {
                                                    isBlockedBySibling -> MaterialTheme.colorScheme.error.copy(alpha = 0.28f)
                                                    isBlockedByApp -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f)
                                                    else -> Color.White.copy(alpha = 0.08f)
                                                },
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = when {
                                                    isBlockedBySibling -> MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                                                    isBlockedByApp -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
                                                    else -> Color.White.copy(alpha = 0.14f)
                                                },
                                                shape = RoundedCornerShape(DecafCornerTokens.Small),
                                            ),
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset(x = animatedOffsetX - 16.dp, y = animatedOffsetY - 16.dp)
                            .size(
                                width = animatedWidth + 32.dp,
                                height = animatedHeight + 32.dp,
                            ),
                    ) {
                        var moveAccumX by remember(appWidgetId) { mutableFloatStateOf(0f) }
                        var moveAccumY by remember(appWidgetId) { mutableFloatStateOf(0f) }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(width = animatedWidth, height = animatedHeight)
                                .shadow(elevation = 6.dp, shape = RoundedCornerShape(DecafCornerTokens.Large))
                                .clip(RoundedCornerShape(DecafCornerTokens.Large))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.86f))
                                .border(
                                    width = 3.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(DecafCornerTokens.Large),
                                )
                                .pointerInput(appWidgetId, page, cellWidthPx, cellHeightPx) {
                                    detectDragGestures(
                                        onDragStart = {
                                            moveAccumX = 0f
                                            moveAccumY = 0f
                                        },
                                        onDragEnd = {
                                            moveAccumX = 0f
                                            moveAccumY = 0f
                                        },
                                        onDragCancel = {
                                            moveAccumX = 0f
                                            moveAccumY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            moveAccumX += dragAmount.x
                                            moveAccumY += dragAmount.y
                                            val colStep = (moveAccumX / cellWidthPx).roundToInt()
                                            val rowStep = (moveAccumY / cellHeightPx).roundToInt()
                                            if (colStep != 0 || rowStep != 0) {
                                                val moved = updatePlacement(
                                                    nextPage = page,
                                                    nextRow = row + rowStep,
                                                    nextCol = col + colStep,
                                                )
                                                if (moved) {
                                                    moveAccumX -= colStep * cellWidthPx
                                                    moveAccumY -= rowStep * cellHeightPx
                                                } else {
                                                    moveAccumX = 0f
                                                    moveAccumY = 0f
                                                }
                                            }
                                        },
                                    )
                                },
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenWith,
                                    contentDescription = "拖动移动位置",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${spanX} × ${spanY}",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }

                        if (canResizeHorizontal) {
                            var accumulatedLeftDragX by remember(appWidgetId) { mutableFloatStateOf(0f) }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .size(48.dp)
                                    .pointerInput(appWidgetId, page, safeMinX, safeMaxCols, cellWidthPx) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { accumulatedLeftDragX = 0f },
                                            onDragEnd = { accumulatedLeftDragX = 0f },
                                            onDragCancel = { accumulatedLeftDragX = 0f },
                                            onHorizontalDrag = { change, dragAmount ->
                                                change.consume()
                                                accumulatedLeftDragX += dragAmount
                                                val stepDelta = (accumulatedLeftDragX / cellWidthPx).roundToInt()
                                                if (stepDelta != 0) {
                                                    applyEdgeResize(
                                                        edge = WidgetResizeEdge.LEFT,
                                                        stepDelta = stepDelta,
                                                        handleBounce = leftHandleBounce,
                                                    )
                                                    accumulatedLeftDragX -= stepDelta * cellWidthPx
                                                }
                                            },
                                        )
                                    },
                            ) {
                                ResizeEdgeHandleDot(scale = leftHandleBounce.value)
                            }

                            var accumulatedDragX by remember(appWidgetId) { mutableFloatStateOf(0f) }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .size(48.dp)
                                    .pointerInput(appWidgetId, page, safeMinX, safeMaxCols, cellWidthPx) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { accumulatedDragX = 0f },
                                            onDragEnd = { accumulatedDragX = 0f },
                                            onDragCancel = { accumulatedDragX = 0f },
                                            onHorizontalDrag = { change, dragAmount ->
                                                change.consume()
                                                accumulatedDragX += dragAmount
                                                val stepDelta = (accumulatedDragX / cellWidthPx).roundToInt()
                                                if (stepDelta != 0) {
                                                    applyEdgeResize(
                                                        edge = WidgetResizeEdge.RIGHT,
                                                        stepDelta = stepDelta,
                                                        handleBounce = rightHandleBounce,
                                                    )
                                                    accumulatedDragX -= stepDelta * cellWidthPx
                                                }
                                            },
                                        )
                                    },
                            ) {
                                ResizeEdgeHandleDot(scale = rightHandleBounce.value)
                            }
                        }

                        if (canResizeVertical) {
                            var accumulatedTopDragY by remember(appWidgetId) { mutableFloatStateOf(0f) }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .size(48.dp)
                                    .pointerInput(appWidgetId, page, safeMinY, activeMaxRowsAllowed, cellHeightPx) {
                                        detectVerticalDragGestures(
                                            onDragStart = { accumulatedTopDragY = 0f },
                                            onDragEnd = { accumulatedTopDragY = 0f },
                                            onDragCancel = { accumulatedTopDragY = 0f },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                accumulatedTopDragY += dragAmount
                                                val stepDelta = (accumulatedTopDragY / cellHeightPx).roundToInt()
                                                if (stepDelta != 0) {
                                                    applyEdgeResize(
                                                        edge = WidgetResizeEdge.TOP,
                                                        stepDelta = stepDelta,
                                                        handleBounce = topHandleBounce,
                                                    )
                                                    accumulatedTopDragY -= stepDelta * cellHeightPx
                                                }
                                            },
                                        )
                                    },
                            ) {
                                ResizeEdgeHandleDot(scale = topHandleBounce.value)
                            }

                            var accumulatedDragY by remember(appWidgetId) { mutableFloatStateOf(0f) }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .size(48.dp)
                                    .pointerInput(appWidgetId, page, safeMinY, activeMaxRowsAllowed, cellHeightPx) {
                                        detectVerticalDragGestures(
                                            onDragStart = { accumulatedDragY = 0f },
                                            onDragEnd = { accumulatedDragY = 0f },
                                            onDragCancel = { accumulatedDragY = 0f },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                accumulatedDragY += dragAmount
                                                val stepDelta = (accumulatedDragY / cellHeightPx).roundToInt()
                                                if (stepDelta != 0) {
                                                    applyEdgeResize(
                                                        edge = WidgetResizeEdge.BOTTOM,
                                                        stepDelta = stepDelta,
                                                        handleBounce = bottomHandleBounce,
                                                    )
                                                    accumulatedDragY -= stepDelta * cellHeightPx
                                                }
                                            },
                                        )
                                    },
                            ) {
                                ResizeEdgeHandleDot(scale = bottomHandleBounce.value)
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(DecafCornerTokens.ExtraLarge),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {

                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        FilledTonalIconButton(
                            onClick = { switchToPage(page - 1) },
                            enabled = page > 0,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "移至上一页",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "所在页面：第 ${page + 1} 页",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        FilledTonalIconButton(
                            onClick = { switchToPage(page + 1) },
                            enabled = page < maxPageSelectorIndex,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "移至下一页",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (canResizeHorizontal || canResizeVertical) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (canResizeHorizontal) {
                                SpanStepperControl(
                                    label = "列宽",
                                    value = spanX,
                                    min = safeMinX,
                                    max = (safeMaxCols - col).coerceAtLeast(safeMinX),
                                    onDecrement = { updateSpan(spanX - 1, spanY) },
                                    onIncrement = { updateSpan(spanX + 1, spanY) },
                                )
                            }
                            if (canResizeVertical) {
                                SpanStepperControl(
                                    label = "行高",
                                    value = spanY,
                                    min = safeMinY.coerceAtMost(activeMaxRowsAllowed),
                                    max = (safeTotalRows - row).coerceAtLeast(safeMinY.coerceAtMost(activeMaxRowsAllowed)),
                                    onDecrement = { updateSpan(spanX, spanY - 1) },
                                    onIncrement = { updateSpan(spanX, spanY + 1) },
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (onDeleteWidget != null) {
                            FilledTonalIconButton(
                                onClick = onDeleteWidget,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "移除小组件",
                                )
                            }
                        }

                        if (onReconfigureWidget != null) {
                            FilledTonalIconButton(
                                onClick = onReconfigureWidget,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "重新配置小组件",
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        TextButton(onClick = onDismiss) {
                            Text("取消")
                        }

                        Button(
                            onClick = {
                                if (onConfirmPlacement != null) {
                                    onConfirmPlacement(page, row, col, spanX, spanY)
                                } else {
                                    onConfirmResize(spanX, spanY)
                                }
                            },
                            shape = RoundedCornerShape(DecafCornerTokens.Large),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("完成")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SpanStepperControl(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilledTonalIconButton(
            onClick = onDecrement,
            enabled = value > min,
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = "减小$label",
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = "$value",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        FilledTonalIconButton(
            onClick = onIncrement,
            enabled = value < max,
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "增大$label",
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ResizeEdgeHandleDot(scale: Float) {
    Box(
        modifier = Modifier
            .size(16.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
    )
}
