package dev.decaf.launcher.core.widgets

import android.appwidget.AppWidgetProviderInfo
import android.os.Build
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
}
