package dev.decaf.launcher

import android.app.Application
import android.content.Context
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.db.LauncherDatabase
import dev.decaf.launcher.core.data.workspace.WorkspaceRepository
import dev.decaf.launcher.core.feed.FeedRepository
import dev.decaf.launcher.core.icons.IconPackManager
import dev.decaf.launcher.core.search.SearchIndexEngine
import dev.decaf.launcher.core.wallpaper.WallpaperRepository
import dev.decaf.launcher.core.widgets.SafeAppWidgetHost
import dev.decaf.launcher.ui.settings.LauncherSettingsCodec
import dev.decaf.launcher.ui.settings.LauncherSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class DecafLauncherApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val database: LauncherDatabase by lazy {
        LauncherDatabase.getInstance(this)
    }

    val wallpaperRepository: WallpaperRepository by lazy {
        WallpaperRepository(this, appScope)
    }

    val iconPackManager: IconPackManager by lazy {
        IconPackManager(this, appScope)
    }

    val appsRepository: LauncherAppsRepository by lazy {
        LauncherAppsRepository(this, appScope, iconPackManager)
    }

    val searchIndexEngine: SearchIndexEngine by lazy {
        SearchIndexEngine(this).also { engine ->
            engine.observeApps(appsRepository.apps, appScope)
        }
    }

    val workspaceRepository: WorkspaceRepository by lazy {
        WorkspaceRepository(
            context = this,
            dao = database.launcherDao(),
            appsRepository = appsRepository,
            scope = appScope,
            homeWidgetDao = database.homeWidgetDao(),
        )
    }

    val widgetHost: SafeAppWidgetHost by lazy {
        SafeAppWidgetHost(this)
    }

    val settingsStore: LauncherSettingsStore by lazy {
        LauncherSettingsStore(this)
    }

    val feedRepository: FeedRepository by lazy {
        FeedRepository(
            context = this,
            noteDao = database.noteDao(),
            feedCardDao = database.feedCardDao(),
            appLaunchStatDao = database.appLaunchStatDao(),
            homeWidgetDao = database.homeWidgetDao(),
            widgetHost = widgetHost,
            appsRepository = appsRepository,
            scope = appScope,
        )
    }

    override fun onCreate() {
        super.onCreate()
        synchronizePreferencesAndSettings()
    }

    private fun synchronizePreferencesAndSettings() {
        val settingsPrefs = getSharedPreferences(LauncherSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
        val initialSettings = settingsStore.settings.value
        workspaceRepository.updateModeConfig(
            useDrawerMode = initialSettings.useDrawerMode,
            autoAddNewApps = initialSettings.autoAddNewApps,
            widgetsEnabled = initialSettings.enableWidgets,
        )

        val hasPersistedSettings = settingsPrefs.contains(LauncherSettingsCodec.KEY_HIDE_LABELS) ||
            settingsPrefs.contains(LauncherSettingsCodec.KEY_PREFER_STANDARD_MOTION)

        if (hasPersistedSettings) {
            val s = settingsStore.settings.value
            workspaceRepository.updatePreferences { prefs ->
                prefs.copy(
                    hideLabels = s.hideLabels,
                    preferStandardMotion = s.preferStandardMotion,
                )
            }
        } else {
            val prefs = workspaceRepository.launcherPreferences.value
            settingsStore.update { s ->
                s.copy(
                    hideLabels = prefs.hideLabels,
                    preferStandardMotion = prefs.preferStandardMotion,
                )
            }
        }

        val hasPersistedWeather = settingsPrefs.contains(LauncherSettingsCodec.KEY_WEATHER_ENABLED) ||
            settingsPrefs.contains(LauncherSettingsCodec.KEY_WEATHER_CITY)
        if (hasPersistedWeather) {
            val s = settingsStore.settings.value
            val fp = feedRepository.preferences.value
            if (fp.weatherEnabled != s.weatherEnabled || fp.weatherCity != s.weatherCity) {
                feedRepository.updateWeatherConfig(
                    enabled = s.weatherEnabled,
                    city = s.weatherCity,
                )
            }
        } else {
            val fp = feedRepository.preferences.value
            settingsStore.update { s ->
                s.copy(
                    weatherEnabled = fp.weatherEnabled,
                    weatherCity = fp.weatherCity,
                )
            }
        }

        appScope.launch {
            settingsStore.settings.drop(1).collect { s ->
                workspaceRepository.updateModeConfig(
                    useDrawerMode = s.useDrawerMode,
                    autoAddNewApps = s.autoAddNewApps,
                    widgetsEnabled = s.enableWidgets,
                )
                workspaceRepository.updatePreferences { prefs ->
                    prefs.copy(
                        hideLabels = s.hideLabels,
                        preferStandardMotion = s.preferStandardMotion,
                    )
                }
                val fp = feedRepository.preferences.value
                if (fp.weatherEnabled != s.weatherEnabled || fp.weatherCity != s.weatherCity) {
                    feedRepository.updateWeatherConfig(
                        enabled = s.weatherEnabled,
                        city = s.weatherCity,
                    )
                }
            }
        }

        appScope.launch {
            workspaceRepository.launcherPreferences.drop(1).collect { prefs ->
                settingsStore.update { s ->
                    s.copy(
                        hideLabels = prefs.hideLabels,
                        preferStandardMotion = prefs.preferStandardMotion,
                    )
                }
            }
        }

        appScope.launch {
            feedRepository.preferences.drop(1).collect { fp ->
                settingsStore.update { s ->
                    s.copy(
                        weatherEnabled = fp.weatherEnabled,
                        weatherCity = fp.weatherCity,
                    )
                }
            }
        }
    }
}
