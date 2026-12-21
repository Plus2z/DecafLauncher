package dev.decaf.launcher.ui.workspace

import android.content.Intent
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.isHomeIntent
import dev.decaf.launcher.ui.settings.LauncherSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceNavigationRoutingTest {

    @Test
    fun `isHomeIntent matches only ACTION_MAIN with CATEGORY_HOME`() {
        assertTrue(isHomeIntent(action = Intent.ACTION_MAIN, hasHomeCategory = true))
        assertFalse(isHomeIntent(action = Intent.ACTION_MAIN, hasHomeCategory = false))
        assertFalse(isHomeIntent(action = Intent.ACTION_VIEW, hasHomeCategory = true))
        assertFalse(isHomeIntent(action = null, hasHomeCategory = true))
        assertFalse(isHomeIntent(null))
    }

    @Test
    fun `resolveDesktopSwipeUpAction prefers Drawer Mode over swipe-up search`() {
        val drawerWithDefaultSearch = LauncherSettings(
            useDrawerMode = true,
            enableSwipeUpSearch = true,
        )
        assertEquals(
            DesktopSwipeUpAction.OPEN_DRAWER,
            resolveDesktopSwipeUpAction(drawerWithDefaultSearch),
        )

        val drawerWithoutSearch = LauncherSettings(
            useDrawerMode = true,
            enableSwipeUpSearch = false,
        )
        assertEquals(
            DesktopSwipeUpAction.OPEN_DRAWER,
            resolveDesktopSwipeUpAction(drawerWithoutSearch),
        )

        val defaultNoDrawer = LauncherSettings(
            useDrawerMode = false,
            enableSwipeUpSearch = true,
        )
        assertEquals(
            DesktopSwipeUpAction.OPEN_SEARCH,
            resolveDesktopSwipeUpAction(defaultNoDrawer),
        )

        val neitherEnabled = LauncherSettings(
            useDrawerMode = false,
            enableSwipeUpSearch = false,
        )
        assertEquals(
            DesktopSwipeUpAction.NONE,
            resolveDesktopSwipeUpAction(neitherEnabled),
        )
    }

    @Test
    fun `isSlotOccupiedByWidget skips widget spans while allowing non-widget cells`() {
        val widget = HomeWidgetEntity(
            appWidgetId = 101,
            page = 0,
            row = 2,
            col = 1,
            spanX = 2,
            spanY = 2,
            providerPackage = "dev.decaf.widget",
            providerClass = "dev.decaf.widget.ClockProvider",
        )
        val widgets = listOf(widget)

        assertTrue(isSlotOccupiedByWidget(0, row = 2, col = 1, columns = 4, rows = 5, widgets = widgets))
        assertTrue(isSlotOccupiedByWidget(0, row = 3, col = 2, columns = 4, rows = 5, widgets = widgets))

        assertFalse(isSlotOccupiedByWidget(0, row = 2, col = 0, columns = 4, rows = 5, widgets = widgets))
        assertFalse(isSlotOccupiedByWidget(0, row = 4, col = 1, columns = 4, rows = 5, widgets = widgets))
        assertFalse(isSlotOccupiedByWidget(0, row = 2, col = 1, columns = 4, rows = 5, widgets = emptyList()))
    }

    @Test
    fun `classifyVerticalSwipe respects touch slop, vertical angle, and swipe threshold`() {
        val touchSlop = 16f
        val swipeThreshold = 72f

        assertEquals(
            VerticalSwipeDecision.UNDECIDED,
            classifyVerticalSwipe(dx = 4f, dy = -10f, touchSlop = touchSlop, swipeThresholdPx = swipeThreshold),
        )

        assertEquals(
            VerticalSwipeDecision.ABORT_NON_VERTICAL,
            classifyVerticalSwipe(dx = 30f, dy = -5f, touchSlop = touchSlop, swipeThresholdPx = swipeThreshold),
        )

        assertEquals(
            VerticalSwipeDecision.ABORT_NON_VERTICAL,
            classifyVerticalSwipe(dx = 20f, dy = -30f, touchSlop = touchSlop, swipeThresholdPx = swipeThreshold),
        )

        assertEquals(
            VerticalSwipeDecision.CONSUME_VERTICAL,
            classifyVerticalSwipe(dx = 5f, dy = -30f, touchSlop = touchSlop, swipeThresholdPx = swipeThreshold),
        )

        assertEquals(
            VerticalSwipeDecision.TRIGGER_UP,
            classifyVerticalSwipe(dx = 10f, dy = -80f, touchSlop = touchSlop, swipeThresholdPx = swipeThreshold),
        )

        assertEquals(
            VerticalSwipeDecision.TRIGGER_DOWN,
            classifyVerticalSwipe(dx = -8f, dy = 80f, touchSlop = touchSlop, swipeThresholdPx = swipeThreshold),
        )
    }

    @Test
    fun `isPinchInTriggered requires sufficient initial span, inward delta, and ratio threshold`() {
        val minInitial = 120f
        val minDelta = 60f

        assertFalse(
            isPinchInTriggered(
                initialSpanPx = 90f,
                currentSpanPx = 20f,
                minInitialSpanPx = minInitial,
                minDeltaPx = minDelta,
            ),
        )

        assertFalse(
            isPinchInTriggered(
                initialSpanPx = 200f,
                currentSpanPx = 240f,
                minInitialSpanPx = minInitial,
                minDeltaPx = minDelta,
            ),
        )

        assertFalse(
            isPinchInTriggered(
                initialSpanPx = 200f,
                currentSpanPx = 170f,
                minInitialSpanPx = minInitial,
                minDeltaPx = minDelta,
            ),
        )

        assertTrue(
            isPinchInTriggered(
                initialSpanPx = 300f,
                currentSpanPx = 210f,
                minInitialSpanPx = minInitial,
                minDeltaPx = minDelta,
            ),
        )
    }
}
