package dev.decaf.launcher

import android.app.Application
import android.content.Context
import dev.decaf.launcher.core.backup.LayoutBackupManager
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.db.LauncherDatabase
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.data.workspace.WorkspaceRepository
import dev.decaf.launcher.core.feed.FeedPreferences
import dev.decaf.launcher.core.feed.FeedRepository
import dev.decaf.launcher.core.icons.IconPackManager
import dev.decaf.launcher.core.search.SearchIndexEngine
import dev.decaf.launcher.core.wallpaper.WallpaperRepository
import dev.decaf.launcher.core.widgets.SafeAppWidgetHost
import dev.decaf.launcher.ui.settings.LauncherSettings
import dev.decaf.launcher.ui.settings.LauncherSettingsCodec
import dev.decaf.launcher.ui.settings.LauncherSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

internal object PreferenceSyncCoordinator {
    suspend fun synchronize(
        scope: CoroutineScope,
        awaitSettingsHydrated: suspend () -> Unit,
        awaitWorkspaceHydrated: suspend () -> Unit,
        awaitFeedHydrated: suspend () -> Unit,
        hasPersistedSettings: () -> Boolean,
        hasPersistedWeather: () -> Boolean,
        settingsFlow: StateFlow<LauncherSettings>,
        workspacePrefsFlow: StateFlow<LauncherPreferences>,
        feedPrefsFlow: StateFlow<FeedPreferences>,
        updateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
        updateWorkspaceModeConfig: (useDrawerMode: Boolean, autoAddNewApps: Boolean, widgetsEnabled: Boolean) -> Unit,
        updateWorkspacePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
        updateFeedWeatherConfig: (enabled: Boolean, city: String) -> Unit,
    ) {
        awaitSettingsHydrated()
        awaitWorkspaceHydrated()
        awaitFeedHydrated()

        val initialSettings = settingsFlow.value
        updateWorkspaceModeConfig(
            initialSettings.useDrawerMode,
            initialSettings.autoAddNewApps,
            initialSettings.enableWidgets,
        )

        if (hasPersistedSettings()) {
            val s = settingsFlow.value
            updateWorkspacePrefs { prefs ->
                prefs.copy(
                    hideLabels = s.hideLabels,
                    preferStandardMotion = s.preferStandardMotion,
                    minimalGridPreset = s.minimalGridPreset,
                    drawerGridPreset = s.drawerGridPreset,
                )
            }
        } else {
            val prefs = workspacePrefsFlow.value
            updateSettings { s ->
                s.copy(
                    hideLabels = prefs.hideLabels,
                    preferStandardMotion = prefs.preferStandardMotion,
                    minimalGridPreset = prefs.minimalGridPreset,
                    drawerGridPreset = prefs.drawerGridPreset,
                )
            }
        }

        if (hasPersistedWeather()) {
            val s = settingsFlow.value
            val fp = feedPrefsFlow.value
            if (fp.weatherEnabled != s.weatherEnabled || fp.weatherCity != s.weatherCity) {
                updateFeedWeatherConfig(s.weatherEnabled, s.weatherCity)
            }
        } else {
            val fp = feedPrefsFlow.value
            updateSettings { s ->
                s.copy(
                    weatherEnabled = fp.weatherEnabled,
                    weatherCity = fp.weatherCity,
                )
            }
        }

        scope.launch {
            settingsFlow.drop(1).collect { s ->
                updateWorkspaceModeConfig(
                    s.useDrawerMode,
                    s.autoAddNewApps,
                    s.enableWidgets,
                )
                updateWorkspacePrefs { prefs ->
                    prefs.copy(
                        hideLabels = s.hideLabels,
                        preferStandardMotion = s.preferStandardMotion,
                        minimalGridPreset = s.minimalGridPreset,
                        drawerGridPreset = s.drawerGridPreset,
                    )
                }
                val fp = feedPrefsFlow.value
                if (fp.weatherEnabled != s.weatherEnabled || fp.weatherCity != s.weatherCity) {
                    updateFeedWeatherConfig(s.weatherEnabled, s.weatherCity)
                }
            }
        }

        scope.launch {
            workspacePrefsFlow.drop(1).collect { prefs ->
                updateSettings { s ->
                    s.copy(
                        hideLabels = prefs.hideLabels,
                        preferStandardMotion = prefs.preferStandardMotion,
                        minimalGridPreset = prefs.minimalGridPreset,
                        drawerGridPreset = prefs.drawerGridPreset,
                    )
                }
            }
        }

        scope.launch {
            feedPrefsFlow.drop(1).collect { fp ->
                updateSettings { s ->
                    s.copy(
                        weatherEnabled = fp.weatherEnabled,
                        weatherCity = fp.weatherCity,
                    )
                }
            }
        }
    }
}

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
            database = database,
        )
    }

    val widgetHost: SafeAppWidgetHost by lazy {
        SafeAppWidgetHost(this)
    }

    val settingsStore: LauncherSettingsStore by lazy {
        LauncherSettingsStore(this, appScope)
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

    val layoutBackupManager: LayoutBackupManager by lazy {
        LayoutBackupManager(
            context = this,
            workspaceRepository = workspaceRepository,
            settingsStore = settingsStore,
            wallpaperRepository = wallpaperRepository,
            iconPackManager = iconPackManager,
            feedRepository = feedRepository,
            appsRepository = appsRepository,
            widgetHost = widgetHost,
            scope = appScope,
        )
    }

    override fun onCreate() {
        super.onCreate()
        appScope.launch(Dispatchers.IO) {
            synchronizePreferencesAndSettings()
        }
    }

    private suspend fun synchronizePreferencesAndSettings() {
        val settingsPrefs = getSharedPreferences(LauncherSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
        PreferenceSyncCoordinator.synchronize(
            scope = appScope,
            awaitSettingsHydrated = { settingsStore.awaitHydrated() },
            awaitWorkspaceHydrated = { workspaceRepository.awaitHydrated() },
            awaitFeedHydrated = { feedRepository.awaitHydrated() },
            hasPersistedSettings = {
                settingsPrefs.contains(LauncherSettingsCodec.KEY_HIDE_LABELS) ||
                    settingsPrefs.contains(LauncherSettingsCodec.KEY_PREFER_STANDARD_MOTION) ||
                    settingsPrefs.contains(LauncherSettingsCodec.KEY_MINIMAL_GRID_PRESET) ||
                    settingsPrefs.contains(LauncherSettingsCodec.KEY_DRAWER_GRID_PRESET)
            },
            hasPersistedWeather = {
                settingsPrefs.contains(LauncherSettingsCodec.KEY_WEATHER_ENABLED) ||
                    settingsPrefs.contains(LauncherSettingsCodec.KEY_WEATHER_CITY)
            },
            settingsFlow = settingsStore.settings,
            workspacePrefsFlow = workspaceRepository.launcherPreferences,
            feedPrefsFlow = feedRepository.preferences,
            updateSettings = settingsStore::update,
            updateWorkspaceModeConfig = workspaceRepository::updateModeConfig,
            updateWorkspacePrefs = workspaceRepository::updatePreferences,
            updateFeedWeatherConfig = { enabled, city ->
                feedRepository.updateWeatherConfig(enabled = enabled, city = city)
            },
        )
    }
}
