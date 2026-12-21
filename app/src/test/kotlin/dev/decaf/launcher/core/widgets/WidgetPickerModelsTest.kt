package dev.decaf.launcher.core.widgets

import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import dev.decaf.launcher.ui.feed.WidgetChoiceUi
import dev.decaf.launcher.ui.feed.formatWidgetChoiceSubtitle
import dev.decaf.launcher.ui.feed.resolveModalSheetLightStatusBars
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPickerModelsTest {

    @Test
    fun `computeMinResizeSpan uses minResize dimensions when smaller than minWidth or minHeight`() {
        assertEquals(
            2,
            computeMinResizeSpanX(minWidthDp = 250, minResizeWidthDp = 110, maxCols = 4),
        )
        assertEquals(
            3,
            computeMinResizeSpanX(minWidthDp = 180, minResizeWidthDp = 250, maxCols = 4),
        )
        assertEquals(
            3,
            computeMinResizeSpanX(minWidthDp = 180, minResizeWidthDp = 0, maxCols = 4),
        )
        assertEquals(
            2,
            computeMinResizeSpanY(minHeightDp = 250, minResizeHeightDp = 110, maxRows = 5),
        )
        assertEquals(
            3,
            computeMinResizeSpanY(minHeightDp = 300, minResizeHeightDp = 250, maxRows = 3),
        )
    }

    @Test
    fun `canResizeHorizontal and canResizeVertical decode resizeMode bitmask accurately`() {
        assertFalse(canResizeHorizontal(AppWidgetProviderInfo.RESIZE_NONE))
        assertFalse(canResizeVertical(AppWidgetProviderInfo.RESIZE_NONE))

        assertTrue(canResizeHorizontal(AppWidgetProviderInfo.RESIZE_HORIZONTAL))
        assertFalse(canResizeVertical(AppWidgetProviderInfo.RESIZE_HORIZONTAL))

        assertFalse(canResizeHorizontal(AppWidgetProviderInfo.RESIZE_VERTICAL))
        assertTrue(canResizeVertical(AppWidgetProviderInfo.RESIZE_VERTICAL))

        assertTrue(canResizeHorizontal(AppWidgetProviderInfo.RESIZE_BOTH))
        assertTrue(canResizeVertical(AppWidgetProviderInfo.RESIZE_BOTH))
    }

    @Test
    fun `isWidgetReconfigurable enforces configure activity, API 28+, and reconfigurable flag`() {
        assertTrue(
            isWidgetReconfigurable(
                hasConfigureActivity = true,
                widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE,
                sdkInt = Build.VERSION_CODES.P,
            ),
        )
        assertFalse(
            isWidgetReconfigurable(
                hasConfigureActivity = false,
                widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE,
                sdkInt = Build.VERSION_CODES.P,
            ),
        )
        assertFalse(
            isWidgetReconfigurable(
                hasConfigureActivity = true,
                widgetFeatures = 0,
                sdkInt = Build.VERSION_CODES.P,
            ),
        )
        assertFalse(
            isWidgetReconfigurable(
                hasConfigureActivity = true,
                widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE,
                sdkInt = Build.VERSION_CODES.O_MR1,
            ),
        )
    }

    @Test
    fun `widgetPxToDp converts pixel dimensions accurately and preserves zero`() {
        assertEquals(240, widgetPxToDp(px = 840, density = 3.5f))
        assertEquals(30, widgetPxToDp(px = 105, density = 3.5f))
        assertEquals(0, widgetPxToDp(px = 0, density = 3.5f))
        assertEquals(0, widgetPxToDp(px = -120, density = 3.5f))
        assertEquals(1, widgetPxToDp(px = 1, density = 3.5f))
    }

    @Test
    fun `formatWidgetChoiceSubtitle prioritizes row limit, description, dp dimensions, then grid span`() {
        val base = WidgetChoiceUi(
            providerPackage = "dev.decaf.test",
            providerClass = "dev.decaf.test.Widget",
            appLabel = "Test",
            widgetLabel = "Sample",
            minSpanX = 4,
            minSpanY = 2,
            minWidthDp = 0,
            minHeightDp = 0,
        )

        assertEquals(
            "需 3 行以内",
            formatWidgetChoiceSubtitle(base, enabled = false, maxRowsAllowed = 3),
        )
        assertEquals(
            "快捷输入",
            formatWidgetChoiceSubtitle(
                base.copy(description = "  快捷输入  ", minWidthDp = 240, minHeightDp = 120),
                enabled = true,
                maxRowsAllowed = 3,
            ),
        )
        assertEquals(
            "240×30 dp",
            formatWidgetChoiceSubtitle(
                base.copy(minWidthDp = 240, minHeightDp = 30, minResizeWidthDp = 180, minResizeHeightDp = 30),
                enabled = true,
                maxRowsAllowed = 3,
            ),
        )
        assertEquals(
            "180×110 dp",
            formatWidgetChoiceSubtitle(
                base.copy(minResizeWidthDp = 180, minResizeHeightDp = 110),
                enabled = true,
                maxRowsAllowed = 3,
            ),
        )
        assertEquals(
            "默认 4×2 格",
            formatWidgetChoiceSubtitle(base, enabled = true, maxRowsAllowed = 3),
        )
    }

    @Test
    fun `resolveModalSheetLightStatusBars switches based on whether sheet covers status bar`() {
        assertTrue(
            resolveModalSheetLightStatusBars(
                sheetOffsetPx = 0f,
                dragHandleTopInWindowPx = 128f,
                statusBarHeightPx = 128f,
                dragHandleTolerancePx = 28f,
                sheetSurfaceIsLight = true,
                backdropStatusBarIsLight = false,
            ),
        )
        assertFalse(
            resolveModalSheetLightStatusBars(
                sheetOffsetPx = 900f,
                dragHandleTopInWindowPx = 900f,
                statusBarHeightPx = 128f,
                dragHandleTolerancePx = 28f,
                sheetSurfaceIsLight = true,
                backdropStatusBarIsLight = false,
            ),
        )
        assertFalse(
            resolveModalSheetLightStatusBars(
                sheetOffsetPx = 0f,
                dragHandleTopInWindowPx = 420f,
                statusBarHeightPx = 128f,
                dragHandleTolerancePx = 28f,
                sheetSurfaceIsLight = true,
                backdropStatusBarIsLight = false,
            ),
        )
        assertTrue(
            resolveModalSheetLightStatusBars(
                sheetOffsetPx = Float.POSITIVE_INFINITY,
                dragHandleTopInWindowPx = Float.POSITIVE_INFINITY,
                statusBarHeightPx = 128f,
                dragHandleTolerancePx = 28f,
                sheetSurfaceIsLight = false,
                backdropStatusBarIsLight = true,
            ),
        )
        assertFalse(
            resolveModalSheetLightStatusBars(
                sheetOffsetPx = 0f,
                dragHandleTopInWindowPx = 0f,
                statusBarHeightPx = 0f,
                dragHandleTolerancePx = 28f,
                sheetSurfaceIsLight = true,
                backdropStatusBarIsLight = false,
            ),
        )
    }
}
