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
        assertTrue(defaults.enableSwipeUpSearch)
        assertFalse(defaults.showRecentAppsInSearch)
        assertTrue(defaults.enableSwipeDownNotifications)
        assertTrue(defaults.enableDoubleTapLock)
        assertTrue(defaults.enableWidgets)
        assertFalse(defaults.allowRotation)
        assertFalse(defaults.useDrawerMode)
        assertFalse(defaults.hideLabels)
        assertTrue(defaults.autoAddNewApps)
        assertFalse(defaults.preferStandardMotion)
        assertTrue(defaults.weatherEnabled)
        assertEquals("上海", defaults.weatherCity)
        assertTrue(defaults.requiresAccessibilityService)
    }

    @Test
    fun `requiresAccessibilityService reflects notification and double-tap lock toggles`() {
        val base = LauncherSettings()
        assertTrue(base.requiresAccessibilityService)

        val noNotif = base.copy(enableSwipeDownNotifications = false)
        assertTrue(noNotif.requiresAccessibilityService)

        val noLock = base.copy(enableDoubleTapLock = false)
        assertTrue(noLock.requiresAccessibilityService)

        val neither = base.copy(
            enableSwipeDownNotifications = false,
            enableDoubleTapLock = false,
        )
        assertFalse(neither.requiresAccessibilityService)
    }

    @Test
    fun `store toggles persist across reloads and reset cleanly`() {
        val storage = InMemorySettingsStorage()
        val store = LauncherSettingsStore(storage)

        store.setEnableMinusOneFeed(false)
        store.setEnableSwipeUpSearch(false)
        store.setShowRecentAppsInSearch(true)
        store.setEnableSwipeDownNotifications(false)
        store.setEnableDoubleTapLock(false)
        store.setEnableWidgets(false)
        store.setAllowRotation(true)
        store.setUseDrawerMode(true)
        store.setHideLabels(true)
        store.setAutoAddNewApps(false)
        store.setPreferStandardMotion(true)
        store.setWeatherEnabled(false)
        store.setWeatherCity("  杭州  ")

        val expected = LauncherSettings(
            enableMinusOneFeed = false,
            enableSwipeUpSearch = false,
            showRecentAppsInSearch = true,
            enableSwipeDownNotifications = false,
            enableDoubleTapLock = false,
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
            enableSwipeUpSearch = true,
            showRecentAppsInSearch = true,
            enableSwipeDownNotifications = false,
            enableDoubleTapLock = true,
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
    }
}
