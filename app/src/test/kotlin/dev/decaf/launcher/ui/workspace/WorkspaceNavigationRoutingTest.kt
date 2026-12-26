package dev.decaf.launcher.ui.workspace

import android.content.Intent
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.isHomeIntent
import dev.decaf.launcher.ui.settings.GestureAction
import dev.decaf.launcher.ui.settings.GestureTrigger
import dev.decaf.launcher.ui.settings.LauncherSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun `resolveGestureAction allows Global Search in Drawer Mode and gates drawer and API 28 actions`() {
        val drawerSettings = LauncherSettings(
            useDrawerMode = true,
            swipeUpAction = GestureAction.OPEN_APP_DRAWER,
            swipeDownAction = GestureAction.OPEN_GLOBAL_SEARCH,
            doubleTapAction = GestureAction.LOCK_SCREEN,
            pinchOutAction = GestureAction.TAKE_SCREENSHOT,
            homePressAction = GestureAction.OPEN_GLOBAL_SEARCH,
        )
        assertEquals(
            GestureAction.OPEN_APP_DRAWER,
            resolveGestureAction(drawerSettings, GestureTrigger.SWIPE_UP, apiLevel = 28),
        )
        assertEquals(
            GestureAction.OPEN_GLOBAL_SEARCH,
            resolveGestureAction(drawerSettings, GestureTrigger.SWIPE_DOWN, apiLevel = 28),
        )
        assertEquals(
            GestureAction.OPEN_GLOBAL_SEARCH,
            resolveGestureAction(drawerSettings, GestureTrigger.HOME_ON_DEFAULT_PAGE, apiLevel = 28),
        )
        assertEquals(
            GestureAction.LOCK_SCREEN,
            resolveGestureAction(drawerSettings, GestureTrigger.DOUBLE_TAP, apiLevel = 28),
        )
        assertEquals(
            GestureAction.TAKE_SCREENSHOT,
            resolveGestureAction(drawerSettings, GestureTrigger.PINCH_OUT, apiLevel = 28),
        )

        assertEquals(
            GestureAction.NONE,
            resolveGestureAction(drawerSettings, GestureTrigger.DOUBLE_TAP, apiLevel = 26),
        )
        assertEquals(
            GestureAction.NONE,
            resolveGestureAction(drawerSettings, GestureTrigger.PINCH_OUT, apiLevel = 27),
        )

        val minimalWithStaleDrawer = LauncherSettings(
            useDrawerMode = false,
            swipeUpAction = GestureAction.OPEN_APP_DRAWER,
        )
        assertEquals(
            GestureAction.NONE,
            resolveGestureAction(minimalWithStaleDrawer, GestureTrigger.SWIPE_UP, apiLevel = 34),
        )
    }

    @Test
    fun `shouldRunHomePressGesture only triggers when idle on default home page`() {
        assertTrue(
            shouldRunHomePressGesture(
                hasActiveOverlayOrSession = false,
                currentPage = 1,
                targetHomePage = 1,
                currentPageOffsetFraction = 0f,
            ),
        )
        assertFalse(
            shouldRunHomePressGesture(
                hasActiveOverlayOrSession = true,
                currentPage = 1,
                targetHomePage = 1,
                currentPageOffsetFraction = 0f,
            ),
        )
        assertFalse(
            shouldRunHomePressGesture(
                hasActiveOverlayOrSession = false,
                currentPage = 2,
                targetHomePage = 1,
                currentPageOffsetFraction = 0f,
            ),
        )
        assertFalse(
            shouldRunHomePressGesture(
                hasActiveOverlayOrSession = false,
                currentPage = 1,
                targetHomePage = 1,
                currentPageOffsetFraction = 0.25f,
            ),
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

    @Test
    fun `isPinchOutTriggered requires sufficient initial span, outward delta, and ratio without false-triggering pinch-in`() {
        val minInitial = 120f
        val minDelta = 60f

        assertFalse(
            isPinchOutTriggered(
                initialSpanPx = 90f,
                currentSpanPx = 200f,
                minInitialSpanPx = minInitial,
                minDeltaPx = minDelta,
            ),
        )

        assertFalse(
            isPinchOutTriggered(
                initialSpanPx = 300f,
                currentSpanPx = 210f,
                minInitialSpanPx = minInitial,
                minDeltaPx = minDelta,
            ),
        )

        assertFalse(
            isPinchOutTriggered(
                initialSpanPx = 200f,
                currentSpanPx = 240f,
                minInitialSpanPx = minInitial,
                minDeltaPx = minDelta,
            ),
        )

        assertTrue(
            isPinchOutTriggered(
                initialSpanPx = 200f,
                currentSpanPx = 270f,
                minInitialSpanPx = minInitial,
                minDeltaPx = minDelta,
            ),
        )
        assertFalse(
            isPinchInTriggered(
                initialSpanPx = 200f,
                currentSpanPx = 270f,
                minInitialSpanPx = minInitial,
                minDeltaPx = minDelta,
            ),
        )
    }

    @Test
    fun `resolveStuckPagerTargetPage snaps stuck offsets cleanly and ignores settled or invalid states`() {
        assertNull(resolveStuckPagerTargetPage(currentPage = 1, currentPageOffsetFraction = 0f, pageCount = 3))
        assertNull(resolveStuckPagerTargetPage(currentPage = 1, currentPageOffsetFraction = 0.004f, pageCount = 3))
        assertNull(resolveStuckPagerTargetPage(currentPage = 1, currentPageOffsetFraction = -0.004f, pageCount = 3))
        assertNull(resolveStuckPagerTargetPage(currentPage = 0, currentPageOffsetFraction = Float.NaN, pageCount = 3))
        assertNull(resolveStuckPagerTargetPage(currentPage = 0, currentPageOffsetFraction = -0.5f, pageCount = 0))

        // Mid-drag left toward minus-one feed (page 0) from home (page 1)
        assertEquals(0, resolveStuckPagerTargetPage(currentPage = 1, currentPageOffsetFraction = -0.45f, pageCount = 3))
        assertEquals(0, resolveStuckPagerTargetPage(currentPage = 1, currentPageOffsetFraction = -0.35f, pageCount = 3))
        assertEquals(1, resolveStuckPagerTargetPage(currentPage = 1, currentPageOffsetFraction = -0.25f, pageCount = 3))

        // Mid-drag right toward secondary page (page 2) from home (page 1)
        assertEquals(2, resolveStuckPagerTargetPage(currentPage = 1, currentPageOffsetFraction = 0.45f, pageCount = 3))
        assertEquals(1, resolveStuckPagerTargetPage(currentPage = 1, currentPageOffsetFraction = 0.25f, pageCount = 3))

        // Clamping at bounds
        assertEquals(0, resolveStuckPagerTargetPage(currentPage = 0, currentPageOffsetFraction = -0.6f, pageCount = 3))
        assertEquals(2, resolveStuckPagerTargetPage(currentPage = 2, currentPageOffsetFraction = 0.6f, pageCount = 3))
    }
}
