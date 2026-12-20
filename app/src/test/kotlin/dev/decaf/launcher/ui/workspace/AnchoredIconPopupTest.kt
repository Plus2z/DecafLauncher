package dev.decaf.launcher.ui.workspace

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnchoredIconPopupTest {

    @Test
    fun placesPopupAboveAnchorWhenSpaceAboveIsSufficient() {
        val result = computeAnchoredPopupPosition(
            anchorBounds = Rect(left = 440f, top = 1200f, right = 640f, bottom = 1400f),
            popupWidthPx = 600,
            popupHeightPx = 420,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topInsetPx = 110,
            bottomInsetPx = 120,
            edgeMarginPx = 32,
            anchorGapPx = 20,
        )

        assertEquals(PopupVerticalPlacement.ABOVE, result.placement)
        assertEquals(240, result.offset.x)
        assertEquals(760, result.offset.y)
    }

    @Test
    fun placesPopupBelowAnchorWhenNearTopStatusBar() {
        val result = computeAnchoredPopupPosition(
            anchorBounds = Rect(left = 440f, top = 150f, right = 640f, bottom = 350f),
            popupWidthPx = 600,
            popupHeightPx = 420,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topInsetPx = 110,
            bottomInsetPx = 120,
            edgeMarginPx = 32,
            anchorGapPx = 20,
        )

        assertEquals(PopupVerticalPlacement.BELOW, result.placement)
        assertEquals(240, result.offset.x)
        assertEquals(370, result.offset.y)
    }

    @Test
    fun clampsHorizontallyWithinLeftAndRightEdgeMargins() {
        val leftResult = computeAnchoredPopupPosition(
            anchorBounds = Rect(left = 10f, top = 1000f, right = 180f, bottom = 1200f),
            popupWidthPx = 600,
            popupHeightPx = 300,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topInsetPx = 100,
            bottomInsetPx = 100,
            edgeMarginPx = 32,
            anchorGapPx = 16,
        )
        assertEquals(32, leftResult.offset.x)

        val rightResult = computeAnchoredPopupPosition(
            anchorBounds = Rect(left = 900f, top = 1000f, right = 1070f, bottom = 1200f),
            popupWidthPx = 600,
            popupHeightPx = 300,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topInsetPx = 100,
            bottomInsetPx = 100,
            edgeMarginPx = 32,
            anchorGapPx = 16,
        )
        assertEquals(1080 - 600 - 32, rightResult.offset.x)
    }

    @Test
    fun neverClipsBehindStatusBarOrNavigationBarForOversizedPopup() {
        val topInset = 120
        val bottomInset = 140
        val edgeMargin = 24
        val viewportHeight = 1200
        val popupHeight = 800

        val result = computeAnchoredPopupPosition(
            anchorBounds = Rect(left = 400f, top = 520f, right = 600f, bottom = 680f),
            popupWidthPx = 500,
            popupHeightPx = popupHeight,
            viewportWidthPx = 1080,
            viewportHeightPx = viewportHeight,
            topInsetPx = topInset,
            bottomInsetPx = bottomInset,
            edgeMarginPx = edgeMargin,
            anchorGapPx = 20,
        )

        assertTrue(result.offset.y >= topInset + edgeMargin)
        assertTrue(result.offset.y + popupHeight <= viewportHeight - bottomInset - edgeMargin)
    }

    @Test
    fun placesHotseatPopupAboveDockWithinSafeBounds() {
        val result = computeAnchoredPopupPosition(
            anchorBounds = Rect(left = 440f, top = 2060f, right = 640f, bottom = 2240f),
            popupWidthPx = 600,
            popupHeightPx = 460,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topInsetPx = 110,
            bottomInsetPx = 120,
            edgeMarginPx = 32,
            anchorGapPx = 20,
        )

        assertEquals(PopupVerticalPlacement.ABOVE, result.placement)
        assertEquals(2060 - 20 - 460, result.offset.y)
    }

    @Test
    fun homeAppActionsRespectDrawerModeAndHotseatPinState() {
        val minimalUnpinned = buildPopupActions(
            surface = IconPopupSurface.HOME_APP,
            useDrawerMode = false,
            isPinnedToHotseat = false,
        )
        assertEquals(
            listOf(
                IconPopupActionId.PIN_TO_HOTSEAT,
                IconPopupActionId.APP_INFO,
                IconPopupActionId.UNINSTALL,
            ),
            minimalUnpinned.map { it.id },
        )
        assertTrue(minimalUnpinned.last().isDestructive)
        assertFalse(minimalUnpinned.first().isDestructive)

        val drawerPinned = buildPopupActions(
            surface = IconPopupSurface.HOME_APP,
            useDrawerMode = true,
            isPinnedToHotseat = true,
        )
        assertEquals(
            listOf(
                IconPopupActionId.UNPIN_FROM_HOTSEAT,
                IconPopupActionId.APP_INFO,
                IconPopupActionId.REMOVE_FROM_HOME,
                IconPopupActionId.UNINSTALL,
            ),
            drawerPinned.map { it.id },
        )
    }

    @Test
    fun homeFolderActionsRespectDrawerMode() {
        val minimalFolder = buildPopupActions(
            surface = IconPopupSurface.HOME_FOLDER,
            useDrawerMode = false,
            isPinnedToHotseat = false,
        )
        assertEquals(listOf(IconPopupActionId.RENAME_FOLDER), minimalFolder.map { it.id })

        val drawerFolder = buildPopupActions(
            surface = IconPopupSurface.HOME_FOLDER,
            useDrawerMode = true,
            isPinnedToHotseat = false,
        )
        assertEquals(
            listOf(IconPopupActionId.RENAME_FOLDER, IconPopupActionId.REMOVE_FROM_HOME),
            drawerFolder.map { it.id },
        )
    }

    @Test
    fun hotseatAndDrawerActionsMatchExpectedSurfaceContracts() {
        val hotseatActions = buildPopupActions(
            surface = IconPopupSurface.HOTSEAT_APP,
            useDrawerMode = true,
            isPinnedToHotseat = true,
        )
        assertEquals(
            listOf(
                IconPopupActionId.UNPIN_FROM_HOTSEAT,
                IconPopupActionId.APP_INFO,
                IconPopupActionId.UNINSTALL,
            ),
            hotseatActions.map { it.id },
        )

        val drawerUnpinned = buildPopupActions(
            surface = IconPopupSurface.DRAWER_APP,
            useDrawerMode = true,
            isPinnedToHotseat = false,
        )
        assertEquals(
            listOf(
                IconPopupActionId.ADD_TO_HOME,
                IconPopupActionId.PIN_TO_HOTSEAT,
                IconPopupActionId.APP_INFO,
                IconPopupActionId.UNINSTALL,
            ),
            drawerUnpinned.map { it.id },
        )

        val drawerPinned = buildPopupActions(
            surface = IconPopupSurface.DRAWER_APP,
            useDrawerMode = true,
            isPinnedToHotseat = true,
        )
        assertEquals(
            listOf(
                IconPopupActionId.ADD_TO_HOME,
                IconPopupActionId.UNPIN_FROM_HOTSEAT,
                IconPopupActionId.APP_INFO,
                IconPopupActionId.UNINSTALL,
            ),
            drawerPinned.map { it.id },
        )
    }
}
