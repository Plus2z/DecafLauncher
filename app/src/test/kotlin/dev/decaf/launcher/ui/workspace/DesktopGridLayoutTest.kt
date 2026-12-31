package dev.decaf.launcher.ui.workspace

import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import dev.decaf.launcher.core.data.workspace.HomeItemRecord
import dev.decaf.launcher.core.data.workspace.ItemType
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.data.workspace.WorkspaceReconciler
import dev.decaf.launcher.ui.settings.LauncherSettings
import dev.decaf.launcher.ui.settings.LauncherSettingsCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopGridLayoutTest {

    @Test
    fun `minimal and drawer modes track independent grid presets and 4x7 locks hidden labels without overwriting`() {
        var settings = LauncherSettings(
            useDrawerMode = false,
            hideLabels = false,
            minimalGridPreset = DesktopGridPreset.GRID_4X6,
            drawerGridPreset = DesktopGridPreset.GRID_4X5,
        )
        assertEquals(DesktopGridPreset.GRID_4X6, settings.activeGridPreset)
        assertFalse(settings.isHideLabelsLocked)
        assertFalse(settings.effectiveHideLabels)

        settings = settings.withActiveGridPreset(DesktopGridPreset.GRID_4X7)
        assertEquals(DesktopGridPreset.GRID_4X7, settings.minimalGridPreset)
        assertEquals(DesktopGridPreset.GRID_4X5, settings.drawerGridPreset)
        assertTrue(settings.isHideLabelsLocked)
        assertTrue(settings.effectiveHideLabels)
        assertFalse(settings.hideLabels)

        settings = settings.copy(useDrawerMode = true)
        assertEquals(DesktopGridPreset.GRID_4X5, settings.activeGridPreset)
        assertFalse(settings.isHideLabelsLocked)
        assertFalse(settings.effectiveHideLabels)

        settings = settings.copy(useDrawerMode = false).withActiveGridPreset(DesktopGridPreset.GRID_4X6)
        assertFalse(settings.isHideLabelsLocked)
        assertFalse(settings.effectiveHideLabels)

        val prefs = LauncherPreferences(hideLabels = false)
            .withActiveGridPreset(useDrawerMode = false, preset = DesktopGridPreset.GRID_4X7)
        assertTrue(prefs.isHideLabelsLocked(useDrawerMode = false))
        assertTrue(prefs.effectiveHideLabels(useDrawerMode = false))
        assertFalse(prefs.isHideLabelsLocked(useDrawerMode = true))
        assertFalse(prefs.effectiveHideLabels(useDrawerMode = true))
    }

    @Test
    fun `minRowForPage reserves 3 rows on page 0 for 7-row grids and restores 2 rows below 7`() {
        assertEquals(2, WorkspaceReconciler.minRowForPage(page = 0, rows = 5))
        assertEquals(2, WorkspaceReconciler.minRowForPage(page = 0, rows = 6))
        assertEquals(3, WorkspaceReconciler.minRowForPage(page = 0, rows = 7))
        assertEquals(0, WorkspaceReconciler.minRowForPage(page = 1, rows = 7))

        val keys = (0 until 16).map { ComponentKey("dev.test", "App$it", 0L) }
        val tall = WorkspaceReconciler.reconcile(
            activeAppsOrdered = keys,
            existingItems = emptyList(),
            existingFolderApps = emptyList(),
            columns = 4,
            rows = 7,
        )
        assertTrue(tall.items.filter { it.page == 0 }.all { it.row >= 3 })

        val sample = HomeItemRecord(
            id = "app_0",
            type = ItemType.APP,
            page = 0,
            row = 2,
            col = 0,
            key = keys[0],
        )
        val backToSix = WorkspaceReconciler.reconcile(
            activeAppsOrdered = listOf(keys[0]),
            existingItems = listOf(sample),
            existingFolderApps = emptyList(),
            columns = 4,
            rows = 6,
        )
        assertEquals(2, backToSix.items.single().row)
    }

    @Test
    fun `computeWorkspaceDynamicPaddingDp applies H2 column gap clamping and drawer reservation`() {
        val minimalNoLabel = computeWorkspaceDynamicPaddingDp(
            availWidthDp = 380f,
            columns = 4,
            visualIconDp = 52f,
            hideLabels = true,
            useDrawerMode = false,
            statusBarTopDp = 32f,
            navBarBottomDp = 24f,
        )
        assertEquals(32f + 36f, minimalNoLabel.topPaddingDp.value, 0.01f)
        assertEquals(24f + 28f, minimalNoLabel.bottomPaddingDp.value, 0.01f)

        val minimalWithLabel = computeWorkspaceDynamicPaddingDp(
            availWidthDp = 380f,
            columns = 4,
            visualIconDp = 52f,
            hideLabels = false,
            useDrawerMode = false,
            statusBarTopDp = 32f,
            navBarBottomDp = 24f,
        )
        assertEquals(24f + 22f, minimalWithLabel.bottomPaddingDp.value, 0.01f)

        val tightWithLabel = computeWorkspaceDynamicPaddingDp(
            availWidthDp = 260f,
            columns = 4,
            visualIconDp = 52f,
            hideLabels = false,
            useDrawerMode = false,
            statusBarTopDp = 0f,
            navBarBottomDp = 0f,
        )
        assertEquals(28f, tightWithLabel.topPaddingDp.value, 0.01f)
        assertEquals(18f, tightWithLabel.bottomPaddingDp.value, 0.01f)

        val drawerMode = computeWorkspaceDynamicPaddingDp(
            availWidthDp = 380f,
            columns = 4,
            visualIconDp = 52f,
            hideLabels = false,
            useDrawerMode = true,
            statusBarTopDp = 32f,
            navBarBottomDp = 24f,
        )
        assertEquals(24f + 112f, drawerMode.bottomPaddingDp.value, 0.01f)
    }

    @Test
    fun `resolvePageIndicatorTargetAlpha hides when idle and fades on minus-one scroll`() {
        assertEquals(0f, resolvePageIndicatorTargetAlpha(false, false, false, 0f), 0.001f)
        assertEquals(0.85f, resolvePageIndicatorTargetAlpha(true, false, false, 0f), 0.001f)
        assertEquals(1f, resolvePageIndicatorTargetAlpha(false, true, false, 0f), 0.001f)
        assertEquals(1f, resolvePageIndicatorTargetAlpha(false, false, true, 0f), 0.001f)
        assertEquals(0f, resolvePageIndicatorTargetAlpha(true, false, false, 1f), 0.001f)
        assertEquals(0.255f, resolvePageIndicatorTargetAlpha(true, false, false, 0.5f), 0.01f)
    }

    @Test
    fun `settings codec roundtrips grid presets and defaults gracefully for legacy payloads`() {
        val original = LauncherSettings(
            useDrawerMode = true,
            minimalGridPreset = DesktopGridPreset.GRID_4X6,
            drawerGridPreset = DesktopGridPreset.GRID_4X7,
        )
        val encoded = LauncherSettingsCodec.serialize(original)
        val decoded = LauncherSettingsCodec.deserialize(encoded)
        assertEquals(DesktopGridPreset.GRID_4X6, decoded.minimalGridPreset)
        assertEquals(DesktopGridPreset.GRID_4X7, decoded.drawerGridPreset)

        val legacy = LauncherSettingsCodec.deserialize("use_drawer_mode=true\nhide_labels=false")
        assertEquals(DesktopGridPreset.GRID_3X5, legacy.minimalGridPreset)
        assertEquals(DesktopGridPreset.GRID_4X5, legacy.drawerGridPreset)
    }

    @Test
    fun `computePageZeroContentTopPx and vertical grid metrics separate wallpaper window from page zero icons`() {
        val density = 3f
        val windowH = 1080f
        val horizonContentTop = computePageZeroContentTopPx(
            windowHeightPx = windowH,
            clockStyle = dev.decaf.launcher.core.wallpaper.ClockStyleId.HORIZON_PILL,
            density = density,
        )
        val regularContentTop = computePageZeroContentTopPx(
            windowHeightPx = windowH,
            clockStyle = dev.decaf.launcher.core.wallpaper.ClockStyleId.EDITORIAL_SWISS,
            density = density,
        )
        assertEquals(windowH + 28f * density, horizonContentTop, 0.01f)
        assertEquals(windowH + 12f * density, regularContentTop, 0.01f)

        val page0 = computeWorkspaceVerticalGridMetrics(
            pageIndex = 0,
            rows = 5,
            containerHeightPx = 2400f,
            topPadPx = 180f,
            bottomPadPx = 120f,
            pageZeroContentTopPx = horizonContentTop,
        )
        assertEquals(horizonContentTop, page0.contentTopPx, 0.01f)
        val row2Top = page0.gridOriginTopPx + 2 * page0.cellHeightPx
        assertEquals(horizonContentTop, row2Top, 0.01f)
        assertTrue(row2Top >= windowH)

        val geometry = GridGeometry(
            columns = 3,
            rows = 5,
            leftPx = 48f,
            topPx = page0.gridOriginTopPx,
            cellWidthPx = 300f,
            cellHeightPx = page0.cellHeightPx,
            iconSizeDp = androidx.compose.ui.unit.Dp(56f),
        )
        // Inside wallpaper window -> rejected
        assertEquals(
            null,
            geometry.hitTestSlot(page = 0, pointer = androidx.compose.ui.geometry.Offset(200f, 500f)),
        )
        assertEquals(
            null,
            geometry.hitTestSlot(page = 0, pointer = androidx.compose.ui.geometry.Offset(200f, windowH)),
        )
        // Inside first active row below window -> row 2, col 0
        assertEquals(
            Triple(0, 2, 0),
            geometry.hitTestSlot(page = 0, pointer = androidx.compose.ui.geometry.Offset(200f, row2Top + 20f)),
        )

        // Page 1 ignores pageZeroContentTopPx and uses full height across all rows
        val page1 = computeWorkspaceVerticalGridMetrics(
            pageIndex = 1,
            rows = 5,
            containerHeightPx = 2400f,
            topPadPx = 180f,
            bottomPadPx = 120f,
            pageZeroContentTopPx = horizonContentTop,
        )
        assertEquals(180f, page1.contentTopPx, 0.01f)
        assertEquals(180f, page1.gridOriginTopPx, 0.01f)
        assertEquals((2400f - 180f - 120f) / 5f, page1.cellHeightPx, 0.01f)
    }
}
