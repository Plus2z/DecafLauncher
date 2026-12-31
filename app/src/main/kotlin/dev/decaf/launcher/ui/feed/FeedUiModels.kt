package dev.decaf.launcher.ui.feed

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.runtime.Immutable
import dev.decaf.launcher.core.data.apps.AppEntry

@Immutable
data class WeatherUiState(
    val enabled: Boolean = true,
    val isLoading: Boolean = false,
    val city: String = "上海",
    val temperatureText: String? = null,
    val conditionText: String? = null,
    val hasError: Boolean = false,
    val errorMessage: String? = null,
    val lastUpdatedMs: Long = 0L,
)

@Immutable
data class FeedHeaderUiState(
    val greetingText: String = "你好",
    val isLargeGreeting: Boolean = false,
    val transparentBackground: Boolean = false,
    val weather: WeatherUiState = WeatherUiState(),
    val availableCities: List<String> = DEFAULT_CITIES,
) {
    companion object {
        val DEFAULT_CITIES: List<String> = listOf("北京", "上海", "广州", "深圳", "杭州", "成都")
        const val REGULAR_GREETING_SP = 17f
        const val LARGE_GREETING_SP = 21f
        const val HEADER_HEIGHT_DP = 144f
        const val TRANSPARENT_HEADER_MIN_HEIGHT_DP = 96f
    }
}

@Immutable
data class ContactUiItem(
    val id: String,
    val displayName: String,
    val lookupUri: String? = null,
    val phoneNumber: String? = null,
)

@Immutable
data class WidgetChoiceUi(
    val providerPackage: String,
    val providerClass: String,
    val appLabel: String,
    val widgetLabel: String,
    val minSpanX: Int,
    val minSpanY: Int,
    val minWidthDp: Int = 110,
    val minHeightDp: Int = 110,
    val description: String? = null,
    val previewImage: Int = 0,
    val previewLayout: Int = 0,
    val minResizeWidthDp: Int = 0,
    val minResizeHeightDp: Int = 0,
    val resizeMode: Int = AppWidgetProviderInfo.RESIZE_BOTH,
    val isReconfigurable: Boolean = false,
    val targetCellWidth: Int = 0,
    val targetCellHeight: Int = 0,
    val previewAspectRatio: Float? = null,
)

fun filterWidgetChoices(
    widgets: List<WidgetChoiceUi>,
    query: String,
): List<WidgetChoiceUi> {
    val normalized = query.trim().lowercase()
    if (normalized.isEmpty()) return widgets
    return widgets.filter { choice ->
        choice.appLabel.lowercase().contains(normalized) ||
            choice.widgetLabel.lowercase().contains(normalized) ||
            choice.description?.lowercase()?.contains(normalized) == true
    }
}

enum class WidgetResizeEdge {
    LEFT,
    RIGHT,
    TOP,
    BOTTOM,
}

data class WidgetResizeResult(
    val row: Int,
    val col: Int,
    val spanX: Int,
    val spanY: Int,
    val applied: Boolean,
    val hitBoundary: Boolean,
    val hitCollision: Boolean,
)

@Immutable
sealed interface FeedCardUiModel {
    val id: Long
    val position: Int
    val heightDp: Float
    val minHeightDp: Float

    @Immutable
    data class NoteCard(
        override val id: Long,
        override val position: Int,
        val noteId: Long,
        val content: String,
        val reminderEpochMs: Long? = null,
        val updatedAtMs: Long = 0L,
        override val heightDp: Float = FeedResizeMath.DEFAULT_NOTE_HEIGHT_DP,
        override val minHeightDp: Float = FeedResizeMath.MIN_NOTE_HEIGHT_DP,
    ) : FeedCardUiModel

    @Immutable
    data class FrequentAppsCard(
        override val id: Long,
        override val position: Int,
        val apps: List<AppEntry>,
        val title: String = "常用应用",
        override val heightDp: Float = FeedResizeMath.DEFAULT_GRID_CARD_HEIGHT_DP,
        override val minHeightDp: Float = if (apps.isEmpty()) {
            FeedResizeMath.MIN_COMPACT_HEIGHT_DP
        } else {
            FeedResizeMath.MIN_NOTE_HEIGHT_DP
        },
    ) : FeedCardUiModel

    @Immutable
    data class ContactsCard(
        override val id: Long,
        override val position: Int,
        val contacts: List<ContactUiItem>,
        val title: String = "常用联系人",
        override val heightDp: Float = FeedResizeMath.DEFAULT_GRID_CARD_HEIGHT_DP,
        override val minHeightDp: Float = FeedResizeMath.MIN_COMPACT_HEIGHT_DP,
    ) : FeedCardUiModel

    @Immutable
    data class WidgetCard(
        override val id: Long,
        override val position: Int,
        val appWidgetId: Int,
        val label: String = "",
        override val heightDp: Float = FeedResizeMath.DEFAULT_WIDGET_HEIGHT_DP,
        override val minHeightDp: Float = FeedResizeMath.MIN_COMPACT_HEIGHT_DP,
    ) : FeedCardUiModel
}

object FeedResizeMath {
    const val MIN_NOTE_HEIGHT_DP = 116f
    const val MIN_COMPACT_HEIGHT_DP = 82f
    const val MAX_CARD_HEIGHT_DP = 360f

    const val DEFAULT_NOTE_HEIGHT_DP = 132f
    const val DEFAULT_GRID_CARD_HEIGHT_DP = 184f
    const val DEFAULT_WIDGET_HEIGHT_DP = 180f

    fun clampCardHeight(
        heightDp: Float,
        minHeightDp: Float,
        maxHeightDp: Float = MAX_CARD_HEIGHT_DP,
    ): Float {
        val effectiveMin = minHeightDp.coerceAtMost(maxHeightDp)
        if (!heightDp.isFinite()) return effectiveMin
        return heightDp.coerceIn(effectiveMin, maxHeightDp)
    }

    fun isAtBoundary(
        rawHeightDp: Float,
        minHeightDp: Float,
        maxHeightDp: Float = MAX_CARD_HEIGHT_DP,
    ): Boolean {
        if (!rawHeightDp.isFinite()) return false
        val effectiveMin = minHeightDp.coerceAtMost(maxHeightDp)
        return rawHeightDp <= effectiveMin || rawHeightDp >= maxHeightDp
    }

    fun shouldTriggerBoundaryBounce(
        previousRawHeightDp: Float,
        newRawHeightDp: Float,
        minHeightDp: Float,
        maxHeightDp: Float = MAX_CARD_HEIGHT_DP,
    ): Boolean {
        if (!previousRawHeightDp.isFinite() || !newRawHeightDp.isFinite()) return false
        val wasAtBoundary = isAtBoundary(previousRawHeightDp, minHeightDp, maxHeightDp)
        val nowAtBoundary = isAtBoundary(newRawHeightDp, minHeightDp, maxHeightDp)
        return !wasAtBoundary && nowAtBoundary
    }

    fun clampHomeWidgetSpan(
        span: Int,
        minSpan: Int,
        maxSpan: Int,
    ): Int {
        val safeMax = maxSpan.coerceAtLeast(1)
        val safeMin = minSpan.coerceIn(1, safeMax)
        return span.coerceIn(safeMin, safeMax)
    }

    fun occupiedCells(row: Int, col: Int, spanX: Int, spanY: Int): Set<Pair<Int, Int>> {
        val safeSpanX = spanX.coerceAtLeast(1)
        val safeSpanY = spanY.coerceAtLeast(1)
        val result = HashSet<Pair<Int, Int>>(safeSpanX * safeSpanY)
        for (r in row until row + safeSpanY) {
            for (c in col until col + safeSpanX) {
                result += r to c
            }
        }
        return result
    }

    fun canPlaceHomeWidget(
        row: Int,
        col: Int,
        spanX: Int,
        spanY: Int,
        minRow: Int,
        totalRows: Int,
        totalCols: Int,
        blockedCells: Set<Pair<Int, Int>> = emptySet(),
    ): Boolean {
        if (spanX < 1 || spanY < 1 || row < minRow || col < 0) return false
        if (row + spanY > totalRows || col + spanX > totalCols) return false
        for (r in row until row + spanY) {
            for (c in col until col + spanX) {
                if ((r to c) in blockedCells) return false
            }
        }
        return true
    }

    fun resizeHomeWidgetEdge(
        edge: WidgetResizeEdge,
        row: Int,
        col: Int,
        spanX: Int,
        spanY: Int,
        stepDelta: Int,
        minSpanX: Int,
        minSpanY: Int,
        minRow: Int,
        totalRows: Int,
        totalCols: Int,
        blockedCells: Set<Pair<Int, Int>> = emptySet(),
    ): WidgetResizeResult {
        if (stepDelta == 0) {
            return WidgetResizeResult(
                row = row,
                col = col,
                spanX = spanX,
                spanY = spanY,
                applied = false,
                hitBoundary = false,
                hitCollision = false,
            )
        }
        val safeTotalCols = totalCols.coerceAtLeast(1)
        val safeTotalRows = totalRows.coerceAtLeast(1)
        val safeMinRow = minRow.coerceIn(0, safeTotalRows - 1)
        val safeMinX = minSpanX.coerceIn(1, safeTotalCols)
        val safeMinY = minSpanY.coerceIn(1, (safeTotalRows - safeMinRow).coerceAtLeast(1))

        var candidateRow = row
        var candidateCol = col
        var candidateSpanX = spanX
        var candidateSpanY = spanY
        var hitBoundary = false

        when (edge) {
            WidgetResizeEdge.LEFT -> {
                val rightEdge = col + spanX
                val rawSpanX = spanX - stepDelta
                val maxSpanX = rightEdge.coerceAtLeast(safeMinX)
                candidateSpanX = rawSpanX.coerceIn(safeMinX, maxSpanX)
                candidateCol = rightEdge - candidateSpanX
                hitBoundary = rawSpanX < safeMinX || rawSpanX > maxSpanX
            }
            WidgetResizeEdge.RIGHT -> {
                val rawSpanX = spanX + stepDelta
                val maxSpanX = (safeTotalCols - col).coerceAtLeast(safeMinX)
                candidateSpanX = rawSpanX.coerceIn(safeMinX, maxSpanX)
                hitBoundary = rawSpanX < safeMinX || rawSpanX > maxSpanX
            }
            WidgetResizeEdge.TOP -> {
                val bottomEdge = row + spanY
                val rawSpanY = spanY - stepDelta
                val maxSpanY = (bottomEdge - safeMinRow).coerceAtLeast(safeMinY)
                candidateSpanY = rawSpanY.coerceIn(safeMinY, maxSpanY)
                candidateRow = bottomEdge - candidateSpanY
                hitBoundary = rawSpanY < safeMinY || rawSpanY > maxSpanY
            }
            WidgetResizeEdge.BOTTOM -> {
                val rawSpanY = spanY + stepDelta
                val maxSpanY = (safeTotalRows - row).coerceAtLeast(safeMinY)
                candidateSpanY = rawSpanY.coerceIn(safeMinY, maxSpanY)
                hitBoundary = rawSpanY < safeMinY || rawSpanY > maxSpanY
            }
        }

        val changed = candidateRow != row ||
            candidateCol != col ||
            candidateSpanX != spanX ||
            candidateSpanY != spanY

        val fits = canPlaceHomeWidget(
            row = candidateRow,
            col = candidateCol,
            spanX = candidateSpanX,
            spanY = candidateSpanY,
            minRow = safeMinRow,
            totalRows = safeTotalRows,
            totalCols = safeTotalCols,
            blockedCells = blockedCells,
        )

        if (!fits) {
            return WidgetResizeResult(
                row = row,
                col = col,
                spanX = spanX,
                spanY = spanY,
                applied = false,
                hitBoundary = hitBoundary,
                hitCollision = true,
            )
        }

        return WidgetResizeResult(
            row = candidateRow,
            col = candidateCol,
            spanX = candidateSpanX,
            spanY = candidateSpanY,
            applied = changed,
            hitBoundary = hitBoundary,
            hitCollision = false,
        )
    }
}
