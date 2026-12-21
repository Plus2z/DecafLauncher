package dev.decaf.launcher

import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.feed.FeedPreferences
import dev.decaf.launcher.ui.settings.LauncherSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PreferenceSyncCoordinatorTest {

    @Test
    fun `awaits hydration before syncing and never overwrites persisted settings with defaults`() = runTest(UnconfinedTestDispatcher()) {
        val settingsHydrated = CompletableDeferred<Unit>()
        val workspaceHydrated = CompletableDeferred<Unit>()
        val feedHydrated = CompletableDeferred<Unit>()

        val settingsFlow = MutableStateFlow(LauncherSettings())
        val workspacePrefsFlow = MutableStateFlow(LauncherPreferences())
        val feedPrefsFlow = MutableStateFlow(FeedPreferences())

        val modeConfigUpdates = ArrayList<Triple<Boolean, Boolean, Boolean>>()
        val weatherUpdates = ArrayList<Pair<Boolean, String>>()

        val syncJob = launch {
            PreferenceSyncCoordinator.synchronize(
                scope = backgroundScope,
                awaitSettingsHydrated = { settingsHydrated.await() },
                awaitWorkspaceHydrated = { workspaceHydrated.await() },
                awaitFeedHydrated = { feedHydrated.await() },
                hasPersistedSettings = { true },
                hasPersistedWeather = { true },
                settingsFlow = settingsFlow,
                workspacePrefsFlow = workspacePrefsFlow,
                feedPrefsFlow = feedPrefsFlow,
                updateSettings = { transform ->
                    settingsFlow.value = transform(settingsFlow.value).normalized()
                },
                updateWorkspaceModeConfig = { drawer, autoAdd, widgets ->
                    modeConfigUpdates.add(Triple(drawer, autoAdd, widgets))
                },
                updateWorkspacePrefs = { transform ->
                    workspacePrefsFlow.value = transform(workspacePrefsFlow.value)
                },
                updateFeedWeatherConfig = { enabled, city ->
                    weatherUpdates.add(enabled to city)
                    feedPrefsFlow.value = feedPrefsFlow.value.copy(
                        weatherEnabled = enabled,
                        weatherCity = city,
                    )
                },
            )
        }

        advanceUntilIdle()
        assertTrue(modeConfigUpdates.isEmpty())
        assertTrue(weatherUpdates.isEmpty())

        settingsFlow.value = LauncherSettings(
            useDrawerMode = true,
            autoAddNewApps = false,
            enableWidgets = false,
            hideLabels = true,
            preferStandardMotion = true,
            weatherEnabled = false,
            weatherCity = "杭州",
            minimalGridPreset = DesktopGridPreset.GRID_4X6,
            drawerGridPreset = DesktopGridPreset.GRID_4X7,
        )
        workspacePrefsFlow.value = LauncherPreferences(
            hideLabels = false,
            preferStandardMotion = false,
        )
        feedPrefsFlow.value = FeedPreferences(
            weatherEnabled = false,
            weatherCity = "杭州",
        )

        settingsHydrated.complete(Unit)
        workspaceHydrated.complete(Unit)
        feedHydrated.complete(Unit)

        syncJob.join()
        advanceUntilIdle()

        assertEquals(listOf(Triple(true, false, false)), modeConfigUpdates)
        assertTrue(workspacePrefsFlow.value.hideLabels)
        assertTrue(workspacePrefsFlow.value.preferStandardMotion)
        assertEquals(DesktopGridPreset.GRID_4X6, workspacePrefsFlow.value.minimalGridPreset)
        assertEquals(DesktopGridPreset.GRID_4X7, workspacePrefsFlow.value.drawerGridPreset)
        assertTrue(weatherUpdates.isEmpty())
        assertFalse(settingsFlow.value.weatherEnabled)
        assertEquals("杭州", settingsFlow.value.weatherCity)

        workspacePrefsFlow.value = workspacePrefsFlow.value.copy(
            hideLabels = false,
            minimalGridPreset = DesktopGridPreset.GRID_4X5,
        )
        advanceUntilIdle()
        assertFalse(settingsFlow.value.hideLabels)
        assertEquals(DesktopGridPreset.GRID_4X5, settingsFlow.value.minimalGridPreset)

        feedPrefsFlow.value = feedPrefsFlow.value.copy(weatherEnabled = true, weatherCity = "南京")
        advanceUntilIdle()
        assertTrue(settingsFlow.value.weatherEnabled)
        assertEquals("南京", settingsFlow.value.weatherCity)

        settingsFlow.value = settingsFlow.value.copy(preferStandardMotion = false, weatherCity = "苏州")
        advanceUntilIdle()
        assertFalse(workspacePrefsFlow.value.preferStandardMotion)
        assertEquals("苏州", feedPrefsFlow.value.weatherCity)
    }

    @Test
    fun `migrates workspace and feed preferences into settings when settings keys are absent`() = runTest {
        val settingsFlow = MutableStateFlow(LauncherSettings())
        val workspacePrefsFlow = MutableStateFlow(
            LauncherPreferences(
                hideLabels = true,
                preferStandardMotion = true,
            ),
        )
        val feedPrefsFlow = MutableStateFlow(
            FeedPreferences(
                weatherEnabled = false,
                weatherCity = "厦门",
            ),
        )

        PreferenceSyncCoordinator.synchronize(
            scope = backgroundScope,
            awaitSettingsHydrated = {},
            awaitWorkspaceHydrated = {},
            awaitFeedHydrated = {},
            hasPersistedSettings = { false },
            hasPersistedWeather = { false },
            settingsFlow = settingsFlow,
            workspacePrefsFlow = workspacePrefsFlow,
            feedPrefsFlow = feedPrefsFlow,
            updateSettings = { transform ->
                settingsFlow.value = transform(settingsFlow.value).normalized()
            },
            updateWorkspaceModeConfig = { _, _, _ -> },
            updateWorkspacePrefs = { transform ->
                workspacePrefsFlow.value = transform(workspacePrefsFlow.value)
            },
            updateFeedWeatherConfig = { enabled, city ->
                feedPrefsFlow.value = feedPrefsFlow.value.copy(
                    weatherEnabled = enabled,
                    weatherCity = city,
                )
            },
        )
        advanceUntilIdle()

        assertTrue(settingsFlow.value.hideLabels)
        assertTrue(settingsFlow.value.preferStandardMotion)
        assertFalse(settingsFlow.value.weatherEnabled)
        assertEquals("厦门", settingsFlow.value.weatherCity)
    }
}
