package dev.decaf.launcher.ui.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedResizeMathTest {

    @Test
    fun `clampCardHeight clamps values below note and compact minimums`() {
        assertEquals(
            116f,
            FeedResizeMath.clampCardHeight(heightDp = 60f, minHeightDp = FeedResizeMath.MIN_NOTE_HEIGHT_DP),
            0.001f,
        )
        assertEquals(
            82f,
            FeedResizeMath.clampCardHeight(heightDp = 40f, minHeightDp = FeedResizeMath.MIN_COMPACT_HEIGHT_DP),
            0.001f,
        )
    }

    @Test
    fun `clampCardHeight clamps values above 360dp maximum`() {
        assertEquals(
            360f,
            FeedResizeMath.clampCardHeight(heightDp = 500f, minHeightDp = 116f),
            0.001f,
        )
        assertEquals(
            360f,
            FeedResizeMath.clampCardHeight(heightDp = 360.5f, minHeightDp = 82f),
            0.001f,
        )
    }

    @Test
    fun `clampCardHeight preserves values inside valid range`() {
        assertEquals(
            224.5f,
            FeedResizeMath.clampCardHeight(heightDp = 224.5f, minHeightDp = 116f),
            0.001f,
        )
        assertEquals(
            116f,
            FeedResizeMath.clampCardHeight(heightDp = 116f, minHeightDp = 116f),
            0.001f,
        )
        assertEquals(
            360f,
            FeedResizeMath.clampCardHeight(heightDp = 360f, minHeightDp = 116f),
            0.001f,
        )
    }

    @Test
    fun `clampCardHeight handles non-finite inputs and inverted min safely`() {
        assertEquals(
            116f,
            FeedResizeMath.clampCardHeight(heightDp = Float.NaN, minHeightDp = 116f),
            0.001f,
        )
        assertEquals(
            82f,
            FeedResizeMath.clampCardHeight(heightDp = Float.POSITIVE_INFINITY, minHeightDp = 82f),
            0.001f,
        )
        assertEquals(
            360f,
            FeedResizeMath.clampCardHeight(heightDp = 200f, minHeightDp = 400f, maxHeightDp = 360f),
            0.001f,
        )
    }

    @Test
    fun `isAtBoundary detects min and max boundaries accurately`() {
        assertTrue(FeedResizeMath.isAtBoundary(rawHeightDp = 116f, minHeightDp = 116f))
        assertTrue(FeedResizeMath.isAtBoundary(rawHeightDp = 95f, minHeightDp = 116f))
        assertTrue(FeedResizeMath.isAtBoundary(rawHeightDp = 360f, minHeightDp = 116f))
        assertTrue(FeedResizeMath.isAtBoundary(rawHeightDp = 412f, minHeightDp = 116f))

        assertFalse(FeedResizeMath.isAtBoundary(rawHeightDp = 117f, minHeightDp = 116f))
        assertFalse(FeedResizeMath.isAtBoundary(rawHeightDp = 240f, minHeightDp = 116f))
        assertFalse(FeedResizeMath.isAtBoundary(rawHeightDp = 359.9f, minHeightDp = 116f))
        assertFalse(FeedResizeMath.isAtBoundary(rawHeightDp = Float.NaN, minHeightDp = 116f))
    }

    @Test
    fun `shouldTriggerBoundaryBounce fires only on boundary entry`() {

        assertTrue(
            FeedResizeMath.shouldTriggerBoundaryBounce(
                previousRawHeightDp = 122f,
                newRawHeightDp = 114f,
                minHeightDp = 116f,
            ),
        )

        assertTrue(
            FeedResizeMath.shouldTriggerBoundaryBounce(
                previousRawHeightDp = 352f,
                newRawHeightDp = 364f,
                minHeightDp = 116f,
            ),
        )

        assertFalse(
            FeedResizeMath.shouldTriggerBoundaryBounce(
                previousRawHeightDp = 360f,
                newRawHeightDp = 370f,
                minHeightDp = 116f,
            ),
        )

        assertFalse(
            FeedResizeMath.shouldTriggerBoundaryBounce(
                previousRawHeightDp = 180f,
                newRawHeightDp = 210f,
                minHeightDp = 116f,
            ),
        )
    }

    @Test
    fun `clampHomeWidgetSpan enforces page 0 and page 1+ row limits`() {

        assertEquals(3, FeedResizeMath.clampHomeWidgetSpan(span = 4, minSpan = 1, maxSpan = 3))
        assertEquals(1, FeedResizeMath.clampHomeWidgetSpan(span = 0, minSpan = 1, maxSpan = 3))

        assertEquals(5, FeedResizeMath.clampHomeWidgetSpan(span = 6, minSpan = 2, maxSpan = 5))
        assertEquals(2, FeedResizeMath.clampHomeWidgetSpan(span = 1, minSpan = 2, maxSpan = 5))
    }

    @Test
    fun `canPlaceHomeWidget enforces minRow bounds and sibling widget collisions`() {
        val siblingCells = FeedResizeMath.occupiedCells(row = 2, col = 1, spanX = 2, spanY = 2)

        assertFalse(
            FeedResizeMath.canPlaceHomeWidget(
                row = 1,
                col = 0,
                spanX = 1,
                spanY = 1,
                minRow = 2,
                totalRows = 5,
                totalCols = 3,
                blockedCells = siblingCells,
            ),
        )

        assertFalse(
            FeedResizeMath.canPlaceHomeWidget(
                row = 2,
                col = 0,
                spanX = 2,
                spanY = 1,
                minRow = 2,
                totalRows = 5,
                totalCols = 3,
                blockedCells = siblingCells,
            ),
        )

        assertTrue(
            FeedResizeMath.canPlaceHomeWidget(
                row = 2,
                col = 0,
                spanX = 1,
                spanY = 3,
                minRow = 2,
                totalRows = 5,
                totalCols = 3,
                blockedCells = siblingCells,
            ),
        )
    }

    @Test
    fun `resizeHomeWidgetEdge updates origin and span for left and top edges while keeping opposite edge anchored`() {
        val expandedLeft = FeedResizeMath.resizeHomeWidgetEdge(
            edge = WidgetResizeEdge.LEFT,
            row = 2,
            col = 1,
            spanX = 2,
            spanY = 2,
            stepDelta = -1,
            minSpanX = 2,
            minSpanY = 1,
            minRow = 2,
            totalRows = 5,
            totalCols = 4,
        )
        assertTrue(expandedLeft.applied)
        assertFalse(expandedLeft.hitBoundary)
        assertFalse(expandedLeft.hitCollision)
        assertEquals(0, expandedLeft.col)
        assertEquals(3, expandedLeft.spanX)
        assertEquals(3, expandedLeft.col + expandedLeft.spanX)

        val shrunkLeftToMin = FeedResizeMath.resizeHomeWidgetEdge(
            edge = WidgetResizeEdge.LEFT,
            row = 2,
            col = 0,
            spanX = 3,
            spanY = 2,
            stepDelta = 2,
            minSpanX = 2,
            minSpanY = 1,
            minRow = 2,
            totalRows = 5,
            totalCols = 4,
        )
        assertTrue(shrunkLeftToMin.applied)
        assertTrue(shrunkLeftToMin.hitBoundary)
        assertEquals(1, shrunkLeftToMin.col)
        assertEquals(2, shrunkLeftToMin.spanX)

        val expandedTop = FeedResizeMath.resizeHomeWidgetEdge(
            edge = WidgetResizeEdge.TOP,
            row = 2,
            col = 0,
            spanX = 2,
            spanY = 2,
            stepDelta = -2,
            minSpanX = 1,
            minSpanY = 1,
            minRow = 0,
            totalRows = 5,
            totalCols = 4,
        )
        assertTrue(expandedTop.applied)
        assertFalse(expandedTop.hitBoundary)
        assertEquals(0, expandedTop.row)
        assertEquals(4, expandedTop.spanY)
        assertEquals(4, expandedTop.row + expandedTop.spanY)
    }

    @Test
    fun `resizeHomeWidgetEdge rejects collisions with app or sibling widget cells and respects minRow`() {
        val blockedByApp = setOf(2 to 0)
        val blockedLeft = FeedResizeMath.resizeHomeWidgetEdge(
            edge = WidgetResizeEdge.LEFT,
            row = 2,
            col = 1,
            spanX = 2,
            spanY = 2,
            stepDelta = -1,
            minSpanX = 1,
            minSpanY = 1,
            minRow = 2,
            totalRows = 5,
            totalCols = 4,
            blockedCells = blockedByApp,
        )
        assertFalse(blockedLeft.applied)
        assertTrue(blockedLeft.hitCollision)
        assertEquals(1, blockedLeft.col)
        assertEquals(2, blockedLeft.spanX)

        val blockedTopByMinRow = FeedResizeMath.resizeHomeWidgetEdge(
            edge = WidgetResizeEdge.TOP,
            row = 2,
            col = 1,
            spanX = 2,
            spanY = 2,
            stepDelta = -1,
            minSpanX = 1,
            minSpanY = 1,
            minRow = 2,
            totalRows = 5,
            totalCols = 4,
        )
        assertFalse(blockedTopByMinRow.applied)
        assertTrue(blockedTopByMinRow.hitBoundary)
        assertEquals(2, blockedTopByMinRow.row)
        assertEquals(2, blockedTopByMinRow.spanY)
    }

    @Test
    fun `filterWidgetChoices matches app label, widget label, and description case-insensitively`() {
        val choices = listOf(
            WidgetChoiceUi(
                providerPackage = "com.example.calendar",
                providerClass = "MonthWidget",
                appLabel = "Calendar",
                widgetLabel = "Month View",
                minSpanX = 3,
                minSpanY = 3,
                description = "Upcoming agenda and events",
            ),
            WidgetChoiceUi(
                providerPackage = "com.example.weather",
                providerClass = "ForecastWidget",
                appLabel = "Weather",
                widgetLabel = "Hourly Forecast",
                minSpanX = 2,
                minSpanY = 2,
                description = "Live temperature and rain radar",
            ),
        )

        assertEquals(2, filterWidgetChoices(choices, "   ").size)
        assertEquals(listOf("Month View"), filterWidgetChoices(choices, "calen").map { it.widgetLabel })
        assertEquals(listOf("Hourly Forecast"), filterWidgetChoices(choices, "FORECAST").map { it.widgetLabel })
        assertEquals(listOf("Month View"), filterWidgetChoices(choices, "agenda").map { it.widgetLabel })
        assertTrue(filterWidgetChoices(choices, "nonexistent").isEmpty())
    }
}
