package dev.decaf.launcher.ui.settings

import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSummariesTest {

    @Test
    fun `buildDesktopLayoutSummary reflects drawer mode and active grid preset`() {
        val defaults = LauncherSettings()
        assertEquals("极简无抽屉 · 3×5", buildDesktopLayoutSummary(defaults))

        val minimal4x7 = defaults.withActiveGridPreset(DesktopGridPreset.GRID_4X7)
        assertEquals("极简无抽屉 · 4×7", buildDesktopLayoutSummary(minimal4x7))

        val drawer = minimal4x7.withUseDrawerMode(true)
        assertEquals("标准抽屉 · 4×5", buildDesktopLayoutSummary(drawer))

        val drawer4x6 = drawer.withActiveGridPreset(DesktopGridPreset.GRID_4X6)
        assertEquals("标准抽屉 · 4×6", buildDesktopLayoutSummary(drawer4x6))
    }

    @Test
    fun `buildGestureSectionSummary formats defaults, api gating, truncation, and empty state`() {
        val defaults = LauncherSettings()
        assertEquals(
            "上滑搜索 · 下滑通知 · 双击锁屏",
            buildGestureSectionSummary(defaults, apiLevel = 34),
        )
        assertEquals(
            "上滑搜索 · 下滑通知",
            buildGestureSectionSummary(defaults, apiLevel = 27),
        )

        val fourGestures = defaults
            .withUseDrawerMode(true)
            .withGestureAction(GestureTrigger.SWIPE_DOWN, GestureAction.OPEN_GLOBAL_SEARCH)
            .withGestureAction(GestureTrigger.PINCH_OUT, GestureAction.EXPAND_QUICK_SETTINGS)
        assertEquals(
            "上滑抽屉 · 下滑搜索 · 双击锁屏 等 4 项",
            buildGestureSectionSummary(fourGestures, apiLevel = 34),
        )

        val allOff = LauncherSettings(
            swipeUpAction = GestureAction.NONE,
            swipeDownAction = GestureAction.NONE,
            doubleTapAction = GestureAction.NONE,
            pinchOutAction = GestureAction.NONE,
            homePressAction = GestureAction.NONE,
        )
        assertEquals(
            "全部手势已关闭",
            buildGestureSectionSummary(allOff, apiLevel = 34),
        )
    }

    @Test
    fun `resolveGestureNeedsAuthBadge and resolveGestureBadgeText respect api level, auth, and missing drawer`() {
        val lockOnly = LauncherSettings(
            swipeUpAction = GestureAction.OPEN_GLOBAL_SEARCH,
            swipeDownAction = GestureAction.NONE,
            doubleTapAction = GestureAction.LOCK_SCREEN,
            pinchOutAction = GestureAction.NONE,
            homePressAction = GestureAction.NONE,
        )
        assertTrue(resolveGestureNeedsAuthBadge(lockOnly, isAccessibilityEnabled = false, apiLevel = 28))
        assertFalse(resolveGestureNeedsAuthBadge(lockOnly, isAccessibilityEnabled = false, apiLevel = 27))
        assertFalse(resolveGestureNeedsAuthBadge(lockOnly, isAccessibilityEnabled = true, apiLevel = 28))

        assertEquals(
            "未授权",
            resolveGestureBadgeText(lockOnly, isAccessibilityEnabled = false, apiLevel = 28),
        )
        assertNull(resolveGestureBadgeText(lockOnly, isAccessibilityEnabled = false, apiLevel = 27))
        assertNull(resolveGestureBadgeText(lockOnly, isAccessibilityEnabled = true, apiLevel = 28))

        val missingDrawer = lockOnly
            .withUseDrawerMode(true)
            .withGestureAction(GestureTrigger.SWIPE_UP, GestureAction.OPEN_GLOBAL_SEARCH)
        assertEquals(
            "缺抽屉入口",
            resolveGestureBadgeText(missingDrawer, isAccessibilityEnabled = false, apiLevel = 34),
        )
        assertEquals(
            "缺抽屉入口",
            resolveGestureBadgeText(missingDrawer, isAccessibilityEnabled = true, apiLevel = 34),
        )
    }

    @Test
    fun `buildFeedAndSearchSummary combines feed, weather, and search recents state`() {
        val defaults = LauncherSettings()
        assertEquals("负一屏已开启 · 上海天气", buildFeedAndSearchSummary(defaults))

        val weatherOff = defaults.copy(weatherEnabled = false)
        assertEquals("负一屏已开启 · 天气已关", buildFeedAndSearchSummary(weatherOff))

        val feedOff = defaults.copy(enableMinusOneFeed = false)
        assertEquals("负一屏已关闭", buildFeedAndSearchSummary(feedOff))

        val withRecents = defaults.copy(
            weatherCity = "杭州",
            showRecentAppsInSearch = true,
        )
        assertEquals(
            "负一屏已开启 · 杭州天气 · 搜索含最近应用",
            buildFeedAndSearchSummary(withRecents),
        )
    }

    @Test
    fun `buildBackupSummary and buildMoreSettingsSummary format counts and preferences`() {
        assertEquals("备份与恢复桌面布局及设置", buildBackupSummary(0))
        assertEquals("已保存 3 份备份 · 切换布局自动备份", buildBackupSummary(3))

        assertEquals("Expressive 动效 · 竖屏锁定", buildMoreSettingsSummary(LauncherSettings()))
        assertEquals(
            "Standard 动效 · 允许旋转",
            buildMoreSettingsSummary(
                LauncherSettings(
                    preferStandardMotion = true,
                    allowRotation = true,
                ),
            ),
        )
    }
}
