package dev.decaf.launcher.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherSettingsModelTest {

    private class InMemorySettingsStorage : SettingsKeyValueStorage {
        private val map = LinkedHashMap<String, Any>()

        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            (map[key] as? Boolean) ?: defaultValue

        override fun getString(key: String, defaultValue: String?): String? =
            (map[key] as? String) ?: defaultValue

        override fun edit(block: SettingsKeyValueStorage.Editor.() -> Unit) {
            val pending = LinkedHashMap<String, Any>()
            var clearRequested = false
            val editor = object : SettingsKeyValueStorage.Editor {
                override fun putBoolean(key: String, value: Boolean) {
                    pending[key] = value
                }

                override fun putString(key: String, value: String) {
                    pending[key] = value
                }

                override fun clear() {
                    clearRequested = true
                    pending.clear()
                }
            }
            editor.block()
            if (clearRequested) {
                map.clear()
            }
            map.putAll(pending)
        }
    }

    @Test
    fun `defaults match specification`() {
        val defaults = LauncherSettings()
        assertTrue(defaults.enableMinusOneFeed)
        assertEquals(GestureAction.OPEN_GLOBAL_SEARCH, defaults.swipeUpAction)
        assertEquals(GestureAction.EXPAND_NOTIFICATIONS, defaults.swipeDownAction)
        assertEquals(GestureAction.LOCK_SCREEN, defaults.doubleTapAction)
        assertEquals(GestureAction.NONE, defaults.pinchOutAction)
        assertEquals(GestureAction.NONE, defaults.homePressAction)
        assertFalse(defaults.showRecentAppsInSearch)
        assertTrue(defaults.enableWidgets)
        assertFalse(defaults.allowRotation)
        assertFalse(defaults.useDrawerMode)
        assertFalse(defaults.hideLabels)
        assertTrue(defaults.autoAddNewApps)
        assertFalse(defaults.preferStandardMotion)
        assertTrue(defaults.weatherEnabled)
        assertEquals("上海", defaults.weatherCity)
        assertTrue(defaults.requiresAccessibilityService)
        assertFalse(defaults.isMissingDrawerTrigger)
    }

    @Test
    fun `requiresAccessibilityService reflects any accessibility-backed gesture binding`() {
        val base = LauncherSettings()
        assertTrue(base.requiresAccessibilityService)

        val noNotif = base.copy(swipeDownAction = GestureAction.NONE)
        assertTrue(noNotif.requiresAccessibilityService)

        val noLock = base.copy(doubleTapAction = GestureAction.NONE)
        assertTrue(noLock.requiresAccessibilityService)

        val noAccessibility = base.copy(
            swipeDownAction = GestureAction.OPEN_GLOBAL_SEARCH,
            doubleTapAction = GestureAction.OPEN_OVERVIEW,
            pinchOutAction = GestureAction.NONE,
            homePressAction = GestureAction.NONE,
        )
        assertFalse(noAccessibility.requiresAccessibilityService)

        val withQuickSettings = noAccessibility.withGestureAction(
            GestureTrigger.PINCH_OUT,
            GestureAction.EXPAND_QUICK_SETTINGS,
        )
        assertTrue(withQuickSettings.requiresAccessibilityService)

        val withRecentsOnHome = noAccessibility.withGestureAction(
            GestureTrigger.HOME_ON_DEFAULT_PAGE,
            GestureAction.OPEN_RECENTS,
        )
        assertTrue(withRecentsOnHome.requiresAccessibilityService)

        val withPowerDialog = noAccessibility.withGestureAction(
            GestureTrigger.SWIPE_UP,
            GestureAction.OPEN_POWER_DIALOG,
        )
        assertTrue(withPowerDialog.requiresAccessibilityService)

        val withScreenshot = noAccessibility.withGestureAction(
            GestureTrigger.DOUBLE_TAP,
            GestureAction.TAKE_SCREENSHOT,
        )
        assertTrue(withScreenshot.requiresAccessibilityService)
    }

    @Test
    fun `gesture actions respect drawer mode and api level constraints`() {
        val api26Minimal = GestureAction.availableActions(useDrawerMode = false, apiLevel = 26)
        assertFalse(GestureAction.OPEN_APP_DRAWER in api26Minimal)
        assertFalse(GestureAction.LOCK_SCREEN in api26Minimal)
        assertFalse(GestureAction.TAKE_SCREENSHOT in api26Minimal)
        assertTrue(GestureAction.EXPAND_NOTIFICATIONS in api26Minimal)
        assertTrue(GestureAction.EXPAND_QUICK_SETTINGS in api26Minimal)
        assertTrue(GestureAction.OPEN_RECENTS in api26Minimal)
        assertTrue(GestureAction.OPEN_POWER_DIALOG in api26Minimal)

        val api28Drawer = GestureAction.availableActions(useDrawerMode = true, apiLevel = 28)
        assertTrue(GestureAction.OPEN_APP_DRAWER in api28Drawer)
        assertTrue(GestureAction.LOCK_SCREEN in api28Drawer)
        assertTrue(GestureAction.TAKE_SCREENSHOT in api28Drawer)
        assertTrue(GestureAction.OPEN_GLOBAL_SEARCH in api28Drawer)
    }

    @Test
    fun `withUseDrawerMode defaults swipe-up to app drawer and tracks missing drawer trigger`() {
        val minimal = LauncherSettings()
        val drawer = minimal.withUseDrawerMode(true)
        assertTrue(drawer.useDrawerMode)
        assertEquals(GestureAction.OPEN_APP_DRAWER, drawer.swipeUpAction)
        assertFalse(drawer.isMissingDrawerTrigger)

        val reboundWithoutDrawer = drawer.withGestureAction(
            GestureTrigger.SWIPE_UP,
            GestureAction.OPEN_GLOBAL_SEARCH,
        )
        assertTrue(reboundWithoutDrawer.isMissingDrawerTrigger)

        val drawerOnPinchOut = reboundWithoutDrawer.withGestureAction(
            GestureTrigger.PINCH_OUT,
            GestureAction.OPEN_APP_DRAWER,
        )
        assertFalse(drawerOnPinchOut.isMissingDrawerTrigger)

        val backToMinimal = drawerOnPinchOut.withUseDrawerMode(false)
        assertFalse(backToMinimal.useDrawerMode)
        assertEquals(GestureAction.OPEN_GLOBAL_SEARCH, backToMinimal.swipeUpAction)
        assertEquals(GestureAction.NONE, backToMinimal.pinchOutAction)
        assertFalse(backToMinimal.isMissingDrawerTrigger)
    }

    @Test
    fun `store toggles persist across reloads and reset cleanly`() {
        val storage = InMemorySettingsStorage()
        val store = LauncherSettingsStore(storage)

        store.setEnableMinusOneFeed(false)
        store.setUseDrawerMode(true)
        store.setGestureAction(GestureTrigger.SWIPE_UP, GestureAction.OPEN_APP_DRAWER)
        store.setGestureAction(GestureTrigger.SWIPE_DOWN, GestureAction.OPEN_GLOBAL_SEARCH)
        store.setGestureAction(GestureTrigger.DOUBLE_TAP, GestureAction.TAKE_SCREENSHOT)
        store.setGestureAction(GestureTrigger.PINCH_OUT, GestureAction.EXPAND_QUICK_SETTINGS)
        store.setGestureAction(GestureTrigger.HOME_ON_DEFAULT_PAGE, GestureAction.OPEN_RECENTS)
        store.setShowRecentAppsInSearch(true)
        store.setEnableWidgets(false)
        store.setAllowRotation(true)
        store.setHideLabels(true)
        store.setAutoAddNewApps(false)
        store.setPreferStandardMotion(true)
        store.setWeatherEnabled(false)
        store.setWeatherCity("  杭州  ")

        val expected = LauncherSettings(
            enableMinusOneFeed = false,
            swipeUpAction = GestureAction.OPEN_APP_DRAWER,
            swipeDownAction = GestureAction.OPEN_GLOBAL_SEARCH,
            doubleTapAction = GestureAction.TAKE_SCREENSHOT,
            pinchOutAction = GestureAction.EXPAND_QUICK_SETTINGS,
            homePressAction = GestureAction.OPEN_RECENTS,
            showRecentAppsInSearch = true,
            enableWidgets = false,
            allowRotation = true,
            useDrawerMode = true,
            hideLabels = true,
            autoAddNewApps = false,
            preferStandardMotion = true,
            weatherEnabled = false,
            weatherCity = "杭州",
        )
        assertEquals(expected, store.settings.value)

        val reloaded = LauncherSettingsStore(storage)
        assertEquals(expected, reloaded.settings.value)

        reloaded.setWeatherCity("   ")
        assertEquals(LauncherSettings.DEFAULT_WEATHER_CITY, reloaded.settings.value.weatherCity)

        reloaded.resetToDefaults()
        assertEquals(LauncherSettings(), reloaded.settings.value)
        assertEquals(LauncherSettings(), LauncherSettingsStore(storage).settings.value)
    }

    @Test
    fun `codec serialize and deserialize round-trip preserves all fields and special characters`() {
        val custom = LauncherSettings(
            enableMinusOneFeed = false,
            swipeUpAction = GestureAction.OPEN_APP_DRAWER,
            swipeDownAction = GestureAction.OPEN_GLOBAL_SEARCH,
            doubleTapAction = GestureAction.OPEN_POWER_DIALOG,
            pinchOutAction = GestureAction.TAKE_SCREENSHOT,
            homePressAction = GestureAction.OPEN_OVERVIEW,
            showRecentAppsInSearch = true,
            enableWidgets = false,
            allowRotation = true,
            useDrawerMode = true,
            hideLabels = true,
            autoAddNewApps = false,
            preferStandardMotion = true,
            weatherEnabled = false,
            weatherCity = "圣保罗=City\\Test",
        )

        val serialized = LauncherSettingsCodec.serialize(custom)
        val restored = LauncherSettingsCodec.deserialize(serialized)
        assertEquals(custom, restored)
    }

    @Test
    fun `codec migrates legacy boolean keys in deserialize and readFrom losslessly`() {
        val legacyMinimal = """
            use_drawer_mode=false
            enable_swipe_up_search=false
            enable_swipe_down_notifications=true
            enable_double_tap_lock=false
        """.trimIndent()
        val migratedMinimal = LauncherSettingsCodec.deserialize(legacyMinimal)
        assertFalse(migratedMinimal.useDrawerMode)
        assertEquals(GestureAction.NONE, migratedMinimal.swipeUpAction)
        assertEquals(GestureAction.EXPAND_NOTIFICATIONS, migratedMinimal.swipeDownAction)
        assertEquals(GestureAction.NONE, migratedMinimal.doubleTapAction)
        assertEquals(GestureAction.NONE, migratedMinimal.pinchOutAction)
        assertEquals(GestureAction.NONE, migratedMinimal.homePressAction)

        val legacyDrawer = """
            use_drawer_mode=true
            enable_swipe_up_search=false
            enable_swipe_down_notifications=false
            enable_double_tap_lock=true
        """.trimIndent()
        val migratedDrawer = LauncherSettingsCodec.deserialize(legacyDrawer)
        assertTrue(migratedDrawer.useDrawerMode)
        assertEquals(GestureAction.OPEN_APP_DRAWER, migratedDrawer.swipeUpAction)
        assertEquals(GestureAction.NONE, migratedDrawer.swipeDownAction)
        assertEquals(GestureAction.LOCK_SCREEN, migratedDrawer.doubleTapAction)
        assertEquals(GestureAction.NONE, migratedDrawer.pinchOutAction)
        assertEquals(GestureAction.NONE, migratedDrawer.homePressAction)

        val storage = InMemorySettingsStorage()
        storage.edit {
            putBoolean(LauncherSettingsCodec.KEY_USE_DRAWER_MODE, true)
            putBoolean(LauncherSettingsCodec.KEY_ENABLE_SWIPE_UP_SEARCH, true)
            putBoolean(LauncherSettingsCodec.KEY_ENABLE_SWIPE_DOWN_NOTIFICATIONS, false)
            putBoolean(LauncherSettingsCodec.KEY_ENABLE_DOUBLE_TAP_LOCK, true)
        }
        val fromStorage = LauncherSettingsCodec.readFrom(storage)
        assertTrue(fromStorage.useDrawerMode)
        assertEquals(GestureAction.OPEN_APP_DRAWER, fromStorage.swipeUpAction)
        assertEquals(GestureAction.NONE, fromStorage.swipeDownAction)
        assertEquals(GestureAction.LOCK_SCREEN, fromStorage.doubleTapAction)
        assertEquals(GestureAction.NONE, fromStorage.pinchOutAction)
        assertEquals(GestureAction.NONE, fromStorage.homePressAction)
    }

    @Test
    fun `codec prefers explicit new gesture keys over legacy booleans`() {
        val mixed = """
            use_drawer_mode=true
            enable_swipe_up_search=true
            enable_swipe_down_notifications=true
            enable_double_tap_lock=true
            gesture_swipe_up=NONE
            gesture_swipe_down=OPEN_GLOBAL_SEARCH
            gesture_double_tap=EXPAND_QUICK_SETTINGS
            gesture_pinch_out=OPEN_APP_DRAWER
            gesture_home_press=OPEN_RECENTS
        """.trimIndent()
        val decoded = LauncherSettingsCodec.deserialize(mixed)
        assertEquals(GestureAction.NONE, decoded.swipeUpAction)
        assertEquals(GestureAction.OPEN_GLOBAL_SEARCH, decoded.swipeDownAction)
        assertEquals(GestureAction.EXPAND_QUICK_SETTINGS, decoded.doubleTapAction)
        assertEquals(GestureAction.OPEN_APP_DRAWER, decoded.pinchOutAction)
        assertEquals(GestureAction.OPEN_RECENTS, decoded.homePressAction)
    }

    @Test
    fun `codec deserialize handles blank and malformed lines gracefully`() {
        assertEquals(LauncherSettings(), LauncherSettingsCodec.deserialize(""))

        val partial = """
            not_a_pair
            =missing_key
            use_drawer_mode=true
            allow_rotation=not_a_bool
            weather_city=成都
        """.trimIndent()

        val decoded = LauncherSettingsCodec.deserialize(partial)
        assertTrue(decoded.useDrawerMode)
        assertFalse(decoded.allowRotation)
        assertEquals("成都", decoded.weatherCity)
        assertTrue(decoded.enableMinusOneFeed)
        assertEquals(GestureAction.OPEN_APP_DRAWER, decoded.swipeUpAction)
    }
}
