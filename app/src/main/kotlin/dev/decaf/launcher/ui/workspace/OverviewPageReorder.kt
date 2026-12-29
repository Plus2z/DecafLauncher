package dev.decaf.launcher.ui.workspace

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.decaf.launcher.core.theme.DecafCornerTokens
import kotlin.math.abs

internal const val OVERVIEW_CARD_SCALE = 0.60f
internal const val OVERVIEW_CARD_DRAG_SCALE = 0.635f
internal val OVERVIEW_CARD_GAP_DP = 16.dp
internal const val OVERVIEW_SWAP_THRESHOLD_FRACTION = 0.20f
internal const val OVERVIEW_EDGE_ZONE_FRACTION = 0.18f
internal const val OVERVIEW_EDGE_INITIAL_DWELL_MS = 220L
internal const val OVERVIEW_EDGE_REPEAT_DWELL_MS = 520L
internal const val OVERVIEW_SWAP_COOLDOWN_MS = 140L

internal enum class OverviewTapTarget {
    CENTER_CARD,
    LEFT_PEEK_CARD,
    RIGHT_PEEK_CARD,
    OUTSIDE,
}

@Immutable
internal data class OverviewPageDragSession(
    val originPage: Int,
    val currentSlot: Int,
    val pageOrder: List<Int>,
    val initialPointerX: Float,
    val stepReferenceX: Float,
    val pointerX: Float,
    val visualOffsetX: Float,
    val lastSwapDirection: Int = 0,
    val lastDisplacedSlot: Int = -1,
    val swapGeneration: Int = 0,
    val lastSwapTimestampMs: Long = 0L,
) {
    val pageCount: Int get() = pageOrder.size
    val canMoveLeft: Boolean get() = currentSlot > 0
    val canMoveRight: Boolean get() = currentSlot < pageOrder.size - 1
    val hasMoved: Boolean get() = currentSlot != originPage
}

internal object OverviewPageReorderMath {

    fun startSession(
        originPage: Int,
        pageCount: Int,
        pointerX: Float,
        nowMs: Long = 0L,
    ): OverviewPageDragSession? {
        if (pageCount <= 1 || originPage !in 0 until pageCount) return null
        return OverviewPageDragSession(
            originPage = originPage,
            currentSlot = originPage,
            pageOrder = List(pageCount) { it },
            initialPointerX = pointerX,
            stepReferenceX = pointerX,
            pointerX = pointerX,
            visualOffsetX = 0f,
            lastSwapDirection = 0,
            lastDisplacedSlot = -1,
            swapGeneration = 0,
            lastSwapTimestampMs = nowMs,
        )
    }

    fun classifyOverviewTap(
        x: Float,
        y: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        cardScale: Float = OVERVIEW_CARD_SCALE,
    ): OverviewTapTarget {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f || !x.isFinite() || !y.isFinite()) {
            return OverviewTapTarget.OUTSIDE
        }
        val topBound = 0.5f * viewportHeightPx * (1f - cardScale)
        val bottomBound = 0.5f * viewportHeightPx * (1f + cardScale)
        if (y < topBound || y > bottomBound) {
            return OverviewTapTarget.OUTSIDE
        }
        val leftBound = 0.5f * viewportWidthPx * (1f - cardScale)
        val rightBound = 0.5f * viewportWidthPx * (1f + cardScale)
        return when {
            x < leftBound -> OverviewTapTarget.LEFT_PEEK_CARD
            x > rightBound -> OverviewTapTarget.RIGHT_PEEK_CARD
            else -> OverviewTapTarget.CENTER_CARD
        }
    }

    fun computeOverviewPullPerPagePx(
        viewportWidthPx: Float,
        cardScale: Float,
        cardGapPx: Float,
    ): Float = (viewportWidthPx * (1f - cardScale) - cardGapPx).coerceAtLeast(0f)

    fun computeOverviewSlotStridePx(
        viewportWidthPx: Float,
        cardScale: Float,
        cardGapPx: Float,
    ): Float = (viewportWidthPx * cardScale + cardGapPx).coerceAtLeast(1f)

    fun computeNeighborPullTranslationX(
        relativePage: Float,
        viewportWidthPx: Float,
        cardScale: Float,
        cardGapPx: Float,
        overviewProgress: Float,
    ): Float {
        if (!relativePage.isFinite() || viewportWidthPx <= 0f) return 0f
        val pullPerPage = computeOverviewPullPerPagePx(viewportWidthPx, cardScale, cardGapPx)
        return -relativePage * pullPerPage * overviewProgress.coerceIn(0f, 1f)
    }

    fun computeNonDraggedSwapSlideX(
        slotIndex: Int,
        lastDisplacedSlot: Int,
        lastSwapDirection: Int,
        slotStridePx: Float,
        slideProgress: Float,
    ): Float {
        if (lastSwapDirection == 0 || slideProgress <= 0.001f) return 0f
        val multiplier = if (slotIndex == lastDisplacedSlot) 2f else 1f
        return lastSwapDirection * multiplier * slotStridePx * slideProgress
    }

    fun computeVisualDragOffset(
        rawDeltaX: Float,
        canMoveLeft: Boolean,
        canMoveRight: Boolean,
        viewportWidthPx: Float,
    ): Float {
        if (viewportWidthPx <= 0f || !rawDeltaX.isFinite() || rawDeltaX == 0f) return 0f
        val linearLimit = viewportWidthPx * 0.28f
        val maxTravel = viewportWidthPx * 0.36f
        val maxRubberBand = viewportWidthPx * 0.09f
        return if (rawDeltaX < 0f) {
            val absDx = -rawDeltaX
            if (canMoveLeft) {
                val travel = if (absDx <= linearLimit) {
                    absDx
                } else {
                    (linearLimit + (absDx - linearLimit) * 0.35f).coerceAtMost(maxTravel)
                }
                -travel
            } else {
                -(absDx * 0.22f).coerceAtMost(maxRubberBand)
            }
        } else {
            val absDx = rawDeltaX
            if (canMoveRight) {
                val travel = if (absDx <= linearLimit) {
                    absDx
                } else {
                    (linearLimit + (absDx - linearLimit) * 0.35f).coerceAtMost(maxTravel)
                }
                travel
            } else {
                (absDx * 0.22f).coerceAtMost(maxRubberBand)
            }
        }
    }

    fun computeEdgeDirection(
        pointerX: Float,
        viewportWidthPx: Float,
        edgeFraction: Float = OVERVIEW_EDGE_ZONE_FRACTION,
    ): Int {
        if (viewportWidthPx <= 0f || !pointerX.isFinite()) return 0
        return when {
            pointerX <= viewportWidthPx * edgeFraction -> -1
            pointerX >= viewportWidthPx * (1f - edgeFraction) -> 1
            else -> 0
        }
    }

    fun stepSwap(
        session: OverviewPageDragSession,
        direction: Int,
        viewportWidthPx: Float,
        nowMs: Long,
    ): OverviewPageDragSession? {
        val validMove = (direction == -1 && session.canMoveLeft) || (direction == 1 && session.canMoveRight)
        if (!validMove) return null

        val targetSlot = session.currentSlot + direction
        val nextOrder = session.pageOrder.toMutableList()
        val temp = nextOrder[session.currentSlot]
        nextOrder[session.currentSlot] = nextOrder[targetSlot]
        nextOrder[targetSlot] = temp

        val nextCanMoveLeft = targetSlot > 0
        val nextCanMoveRight = targetSlot < nextOrder.size - 1
        val nextVisualOffset = computeVisualDragOffset(
            rawDeltaX = session.pointerX - session.initialPointerX,
            canMoveLeft = nextCanMoveLeft,
            canMoveRight = nextCanMoveRight,
            viewportWidthPx = viewportWidthPx,
        )

        return session.copy(
            currentSlot = targetSlot,
            pageOrder = nextOrder,
            stepReferenceX = session.pointerX,
            visualOffsetX = nextVisualOffset,
            lastSwapDirection = direction,
            lastDisplacedSlot = session.currentSlot,
            swapGeneration = session.swapGeneration + 1,
            lastSwapTimestampMs = nowMs,
        )
    }

    fun updatePointer(
        session: OverviewPageDragSession,
        pointerX: Float,
        viewportWidthPx: Float,
        nowMs: Long,
        swapThresholdFraction: Float = OVERVIEW_SWAP_THRESHOLD_FRACTION,
        minSwapCooldownMs: Long = OVERVIEW_SWAP_COOLDOWN_MS,
    ): Pair<OverviewPageDragSession, Boolean> {
        val visualOffset = computeVisualDragOffset(
            rawDeltaX = pointerX - session.initialPointerX,
            canMoveLeft = session.canMoveLeft,
            canMoveRight = session.canMoveRight,
            viewportWidthPx = viewportWidthPx,
        )
        val updated = session.copy(
            pointerX = pointerX,
            visualOffsetX = visualOffset,
        )
        val stepDelta = pointerX - session.stepReferenceX
        val thresholdPx = viewportWidthPx * swapThresholdFraction
        if (viewportWidthPx > 0f &&
            nowMs - session.lastSwapTimestampMs >= minSwapCooldownMs &&
            abs(stepDelta) >= thresholdPx
        ) {
            val dir = if (stepDelta < 0f) -1 else 1
            val swapped = stepSwap(updated, dir, viewportWidthPx, nowMs)
            if (swapped != null) {
                return swapped to true
            }
        }
        return updated to false
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun OverviewPageReorderStatusPill(
    visible: Boolean,
    currentPage: Int,
    pageCount: Int,
    dragSession: OverviewPageDragSession?,
    modifier: Modifier = Modifier,
) {
    val isDragging = dragSession != null
    val bgColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "overviewStatusBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "overviewStatusContent",
    )

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        ) { -it } + fadeIn(
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        ),
        exit = slideOutVertically(
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        ) { -it } + fadeOut(
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        ),
        modifier = modifier,
    ) {
        val statusText = when {
            dragSession != null && dragSession.hasMoved ->
                "第 ${dragSession.originPage + 1} 页 → 第 ${dragSession.currentSlot + 1} 页"
            dragSession != null ->
                "左右拖动调整顺序 · 第 ${dragSession.currentSlot + 1} / ${dragSession.pageCount} 页"
            pageCount > 1 ->
                "第 ${currentPage + 1} / $pageCount 页 · 长按页面左右拖动排序"
            else ->
                "第 1 / 1 页"
        }

        Surface(
            shape = CircleShape,
            color = bgColor,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                if (isDragging) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun OverviewPageEdgeDropPill(
    visible: Boolean,
    isLeft: Boolean,
    targetPageNumber: Int,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    val pillScale by animateFloatAsState(
        targetValue = if (highlighted) 1.12f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "overviewEdgePillScale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "overviewEdgePillBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "overviewEdgePillContent",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        ) + scaleIn(
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            initialScale = 0.8f,
        ),
        exit = fadeOut(
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        ) + scaleOut(
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            targetScale = 0.8f,
        ),
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(DecafCornerTokens.ExtraLarge),
            color = bgColor,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.graphicsLayer {
                scaleX = pillScale
                scaleY = pillScale
            },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp),
            ) {
                Icon(
                    imageVector = if (isLeft) {
                        Icons.AutoMirrored.Rounded.KeyboardArrowLeft
                    } else {
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight
                    },
                    contentDescription = if (isLeft) "向左移至第 $targetPageNumber 页" else "向右移至第 $targetPageNumber 页",
                    tint = contentColor,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "第 $targetPageNumber 页",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}
