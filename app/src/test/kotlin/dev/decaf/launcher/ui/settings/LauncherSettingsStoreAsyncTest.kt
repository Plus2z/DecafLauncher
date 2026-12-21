package dev.decaf.launcher.ui.settings

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LauncherSettingsStoreAsyncTest {

    private class RecordingSettingsStorage(
        initial: Map<String, Any> = emptyMap(),
    ) : SettingsKeyValueStorage {
        private val map = LinkedHashMap<String, Any>(initial)
        var readCount: Int = 0
            private set
        var writeCount: Int = 0
            private set

        override fun getBoolean(key: String, defaultValue: Boolean): Boolean {
            readCount++
            return (map[key] as? Boolean) ?: defaultValue
        }

        override fun getString(key: String, defaultValue: String?): String? {
            readCount++
            return (map[key] as? String) ?: defaultValue
        }

        override fun edit(block: SettingsKeyValueStorage.Editor.() -> Unit) {
            writeCount++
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
    fun `async store starts with defaults without touching storage until io dispatcher runs`() = runTest {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val storage = RecordingSettingsStorage(
            mapOf(
                LauncherSettingsCodec.KEY_HIDE_LABELS to true,
                LauncherSettingsCodec.KEY_USE_DRAWER_MODE to true,
                LauncherSettingsCodec.KEY_WEATHER_CITY to "北京",
            ),
        )

        val store = LauncherSettingsStore(
            storage = storage,
            scope = backgroundScope,
            ioDispatcher = ioDispatcher,
        )

        assertEquals(0, storage.readCount)
        assertEquals(LauncherSettings(), store.settings.value)

        advanceUntilIdle()
        store.awaitHydrated()

        assertTrue(storage.readCount > 0)
        assertEquals(0, storage.writeCount)
        assertTrue(store.settings.value.hideLabels)
        assertTrue(store.settings.value.useDrawerMode)
        assertEquals("北京", store.settings.value.weatherCity)
    }

    @Test
    fun `user edits before hydration completes are preserved and merged with persisted values`() = runTest {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val storage = RecordingSettingsStorage(
            mapOf(
                LauncherSettingsCodec.KEY_WEATHER_CITY to "成都",
                LauncherSettingsCodec.KEY_PREFER_STANDARD_MOTION to true,
                LauncherSettingsCodec.KEY_HIDE_LABELS to false,
            ),
        )

        val store = LauncherSettingsStore(
            storage = storage,
            scope = backgroundScope,
            ioDispatcher = ioDispatcher,
        )

        store.setHideLabels(true)
        assertTrue(store.settings.value.hideLabels)
        assertEquals(0, storage.writeCount)

        advanceUntilIdle()
        store.awaitHydrated()

        assertTrue(store.settings.value.hideLabels)
        assertTrue(store.settings.value.preferStandardMotion)
        assertEquals("成都", store.settings.value.weatherCity)
        assertEquals(1, storage.writeCount)

        val reloaded = LauncherSettingsStore(storage)
        assertEquals(store.settings.value, reloaded.settings.value)
    }

    @Test
    fun `reset before hydration overrides persisted values cleanly`() = runTest {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val storage = RecordingSettingsStorage(
            mapOf(
                LauncherSettingsCodec.KEY_WEATHER_CITY to "广州",
                LauncherSettingsCodec.KEY_HIDE_LABELS to true,
            ),
        )

        val store = LauncherSettingsStore(
            storage = storage,
            scope = backgroundScope,
            ioDispatcher = ioDispatcher,
        )

        store.resetToDefaults()
        store.setWeatherCity("深圳")

        advanceUntilIdle()
        store.awaitHydrated()

        assertFalse(store.settings.value.hideLabels)
        assertEquals("深圳", store.settings.value.weatherCity)
        assertEquals(1, storage.writeCount)
    }
}
