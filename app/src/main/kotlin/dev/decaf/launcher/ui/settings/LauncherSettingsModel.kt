package dev.decaf.launcher.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Immutable
data class LauncherSettings(
    val enableMinusOneFeed: Boolean = true,
    val enableSwipeUpSearch: Boolean = true,
    val showRecentAppsInSearch: Boolean = false,
    val enableSwipeDownNotifications: Boolean = true,
    val enableDoubleTapLock: Boolean = true,
    val enableWidgets: Boolean = true,
    val allowRotation: Boolean = false,
    val useDrawerMode: Boolean = false,
    val hideLabels: Boolean = false,
    val autoAddNewApps: Boolean = true,
    val preferStandardMotion: Boolean = false,
    val weatherEnabled: Boolean = true,
    val weatherCity: String = DEFAULT_WEATHER_CITY,
    val minimalGridPreset: DesktopGridPreset = DesktopGridPreset.GRID_3X5,
    val drawerGridPreset: DesktopGridPreset = DesktopGridPreset.GRID_4X5,
) {
    val activeGridPreset: DesktopGridPreset
        get() = if (useDrawerMode) drawerGridPreset else minimalGridPreset

    val isHideLabelsLocked: Boolean
        get() = activeGridPreset.locksHiddenLabels

    val effectiveHideLabels: Boolean
        get() = isHideLabelsLocked || hideLabels

    fun withActiveGridPreset(preset: DesktopGridPreset): LauncherSettings = if (useDrawerMode) {
        copy(drawerGridPreset = preset)
    } else {
        copy(minimalGridPreset = preset)
    }

    val requiresAccessibilityService: Boolean
        get() = enableSwipeDownNotifications || enableDoubleTapLock

    fun normalized(): LauncherSettings = copy(
        weatherCity = weatherCity.trim().take(MAX_CITY_LENGTH).trim().ifEmpty { DEFAULT_WEATHER_CITY },
    )

    companion object {
        const val DEFAULT_WEATHER_CITY: String = "上海"
        const val MAX_CITY_LENGTH: Int = 64
    }
}

interface SettingsKeyValueStorage {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun getString(key: String, defaultValue: String?): String?
    fun edit(block: Editor.() -> Unit)

    interface Editor {
        fun putBoolean(key: String, value: Boolean)
        fun putString(key: String, value: String)
        fun clear()
    }
}

class SharedPreferencesSettingsStorage(
    private val prefs: SharedPreferences,
) : SettingsKeyValueStorage {
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun getString(key: String, defaultValue: String?): String? =
        prefs.getString(key, defaultValue)

    override fun edit(block: SettingsKeyValueStorage.Editor.() -> Unit) {
        val editor = prefs.edit()
        val wrapper = object : SettingsKeyValueStorage.Editor {
            override fun putBoolean(key: String, value: Boolean) {
                editor.putBoolean(key, value)
            }

            override fun putString(key: String, value: String) {
                editor.putString(key, value)
            }

            override fun clear() {
                editor.clear()
            }
        }
        wrapper.block()
        editor.apply()
    }
}

object LauncherSettingsCodec {
    const val KEY_ENABLE_MINUS_ONE_FEED = "enable_minus_one_feed"
    const val KEY_ENABLE_SWIPE_UP_SEARCH = "enable_swipe_up_search"
    const val KEY_SHOW_RECENT_APPS_IN_SEARCH = "show_recent_apps_in_search"
    const val KEY_ENABLE_SWIPE_DOWN_NOTIFICATIONS = "enable_swipe_down_notifications"
    const val KEY_ENABLE_DOUBLE_TAP_LOCK = "enable_double_tap_lock"
    const val KEY_ENABLE_WIDGETS = "enable_widgets"
    const val KEY_ALLOW_ROTATION = "allow_rotation"
    const val KEY_USE_DRAWER_MODE = "use_drawer_mode"
    const val KEY_HIDE_LABELS = "hide_labels"
    const val KEY_AUTO_ADD_NEW_APPS = "auto_add_new_apps"
    const val KEY_PREFER_STANDARD_MOTION = "prefer_standard_motion"
    const val KEY_WEATHER_ENABLED = "weather_enabled"
    const val KEY_WEATHER_CITY = "weather_city"
    const val KEY_MINIMAL_GRID_PRESET = "minimal_grid_preset"
    const val KEY_DRAWER_GRID_PRESET = "drawer_grid_preset"

    fun readFrom(storage: SettingsKeyValueStorage): LauncherSettings {
        val defaults = LauncherSettings()
        return LauncherSettings(
            enableMinusOneFeed = storage.getBoolean(KEY_ENABLE_MINUS_ONE_FEED, defaults.enableMinusOneFeed),
            enableSwipeUpSearch = storage.getBoolean(KEY_ENABLE_SWIPE_UP_SEARCH, defaults.enableSwipeUpSearch),
            showRecentAppsInSearch = storage.getBoolean(
                KEY_SHOW_RECENT_APPS_IN_SEARCH,
                defaults.showRecentAppsInSearch,
            ),
            enableSwipeDownNotifications = storage.getBoolean(
                KEY_ENABLE_SWIPE_DOWN_NOTIFICATIONS,
                defaults.enableSwipeDownNotifications,
            ),
            enableDoubleTapLock = storage.getBoolean(KEY_ENABLE_DOUBLE_TAP_LOCK, defaults.enableDoubleTapLock),
            enableWidgets = storage.getBoolean(KEY_ENABLE_WIDGETS, defaults.enableWidgets),
            allowRotation = storage.getBoolean(KEY_ALLOW_ROTATION, defaults.allowRotation),
            useDrawerMode = storage.getBoolean(KEY_USE_DRAWER_MODE, defaults.useDrawerMode),
            hideLabels = storage.getBoolean(KEY_HIDE_LABELS, defaults.hideLabels),
            autoAddNewApps = storage.getBoolean(KEY_AUTO_ADD_NEW_APPS, defaults.autoAddNewApps),
            preferStandardMotion = storage.getBoolean(KEY_PREFER_STANDARD_MOTION, defaults.preferStandardMotion),
            weatherEnabled = storage.getBoolean(KEY_WEATHER_ENABLED, defaults.weatherEnabled),
            weatherCity = storage.getString(KEY_WEATHER_CITY, defaults.weatherCity)
                ?: defaults.weatherCity,
            minimalGridPreset = DesktopGridPreset.fromNameOrNull(
                storage.getString(KEY_MINIMAL_GRID_PRESET, null),
            ) ?: defaults.minimalGridPreset,
            drawerGridPreset = DesktopGridPreset.fromNameOrNull(
                storage.getString(KEY_DRAWER_GRID_PRESET, null),
            ) ?: defaults.drawerGridPreset,
        ).normalized()
    }

    fun writeTo(storage: SettingsKeyValueStorage, settings: LauncherSettings) {
        val clean = settings.normalized()
        storage.edit {
            putBoolean(KEY_ENABLE_MINUS_ONE_FEED, clean.enableMinusOneFeed)
            putBoolean(KEY_ENABLE_SWIPE_UP_SEARCH, clean.enableSwipeUpSearch)
            putBoolean(KEY_SHOW_RECENT_APPS_IN_SEARCH, clean.showRecentAppsInSearch)
            putBoolean(KEY_ENABLE_SWIPE_DOWN_NOTIFICATIONS, clean.enableSwipeDownNotifications)
            putBoolean(KEY_ENABLE_DOUBLE_TAP_LOCK, clean.enableDoubleTapLock)
            putBoolean(KEY_ENABLE_WIDGETS, clean.enableWidgets)
            putBoolean(KEY_ALLOW_ROTATION, clean.allowRotation)
            putBoolean(KEY_USE_DRAWER_MODE, clean.useDrawerMode)
            putBoolean(KEY_HIDE_LABELS, clean.hideLabels)
            putBoolean(KEY_AUTO_ADD_NEW_APPS, clean.autoAddNewApps)
            putBoolean(KEY_PREFER_STANDARD_MOTION, clean.preferStandardMotion)
            putBoolean(KEY_WEATHER_ENABLED, clean.weatherEnabled)
            putString(KEY_WEATHER_CITY, clean.weatherCity)
            putString(KEY_MINIMAL_GRID_PRESET, clean.minimalGridPreset.name)
            putString(KEY_DRAWER_GRID_PRESET, clean.drawerGridPreset.name)
        }
    }

    fun serialize(settings: LauncherSettings): String {
        val clean = settings.normalized()
        val entries = listOf(
            KEY_ENABLE_MINUS_ONE_FEED to clean.enableMinusOneFeed.toString(),
            KEY_ENABLE_SWIPE_UP_SEARCH to clean.enableSwipeUpSearch.toString(),
            KEY_SHOW_RECENT_APPS_IN_SEARCH to clean.showRecentAppsInSearch.toString(),
            KEY_ENABLE_SWIPE_DOWN_NOTIFICATIONS to clean.enableSwipeDownNotifications.toString(),
            KEY_ENABLE_DOUBLE_TAP_LOCK to clean.enableDoubleTapLock.toString(),
            KEY_ENABLE_WIDGETS to clean.enableWidgets.toString(),
            KEY_ALLOW_ROTATION to clean.allowRotation.toString(),
            KEY_USE_DRAWER_MODE to clean.useDrawerMode.toString(),
            KEY_HIDE_LABELS to clean.hideLabels.toString(),
            KEY_AUTO_ADD_NEW_APPS to clean.autoAddNewApps.toString(),
            KEY_PREFER_STANDARD_MOTION to clean.preferStandardMotion.toString(),
            KEY_WEATHER_ENABLED to clean.weatherEnabled.toString(),
            KEY_WEATHER_CITY to escapeValue(clean.weatherCity),
            KEY_MINIMAL_GRID_PRESET to clean.minimalGridPreset.name,
            KEY_DRAWER_GRID_PRESET to clean.drawerGridPreset.name,
        )
        return entries.joinToString(separator = "\n") { (k, v) -> "$k=$v" }
    }

    fun deserialize(raw: String): LauncherSettings {
        val defaults = LauncherSettings()
        if (raw.isBlank()) return defaults
        val map = HashMap<String, String>()
        for (line in raw.lineSequence()) {
            val idx = line.indexOf('=')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim()
            val value = line.substring(idx + 1)
            map[key] = value
        }
        return LauncherSettings(
            enableMinusOneFeed = map[KEY_ENABLE_MINUS_ONE_FEED]?.toBooleanStrictOrNull()
                ?: defaults.enableMinusOneFeed,
            enableSwipeUpSearch = map[KEY_ENABLE_SWIPE_UP_SEARCH]?.toBooleanStrictOrNull()
                ?: defaults.enableSwipeUpSearch,
            showRecentAppsInSearch = map[KEY_SHOW_RECENT_APPS_IN_SEARCH]?.toBooleanStrictOrNull()
                ?: defaults.showRecentAppsInSearch,
            enableSwipeDownNotifications = map[KEY_ENABLE_SWIPE_DOWN_NOTIFICATIONS]?.toBooleanStrictOrNull()
                ?: defaults.enableSwipeDownNotifications,
            enableDoubleTapLock = map[KEY_ENABLE_DOUBLE_TAP_LOCK]?.toBooleanStrictOrNull()
                ?: defaults.enableDoubleTapLock,
            enableWidgets = map[KEY_ENABLE_WIDGETS]?.toBooleanStrictOrNull()
                ?: defaults.enableWidgets,
            allowRotation = map[KEY_ALLOW_ROTATION]?.toBooleanStrictOrNull()
                ?: defaults.allowRotation,
            useDrawerMode = map[KEY_USE_DRAWER_MODE]?.toBooleanStrictOrNull()
                ?: defaults.useDrawerMode,
            hideLabels = map[KEY_HIDE_LABELS]?.toBooleanStrictOrNull()
                ?: defaults.hideLabels,
            autoAddNewApps = map[KEY_AUTO_ADD_NEW_APPS]?.toBooleanStrictOrNull()
                ?: defaults.autoAddNewApps,
            preferStandardMotion = map[KEY_PREFER_STANDARD_MOTION]?.toBooleanStrictOrNull()
                ?: defaults.preferStandardMotion,
            weatherEnabled = map[KEY_WEATHER_ENABLED]?.toBooleanStrictOrNull()
                ?: defaults.weatherEnabled,
            weatherCity = map[KEY_WEATHER_CITY]?.let(::unescapeValue)
                ?: defaults.weatherCity,
            minimalGridPreset = DesktopGridPreset.fromNameOrNull(map[KEY_MINIMAL_GRID_PRESET])
                ?: defaults.minimalGridPreset,
            drawerGridPreset = DesktopGridPreset.fromNameOrNull(map[KEY_DRAWER_GRID_PRESET])
                ?: defaults.drawerGridPreset,
        ).normalized()
    }

    private fun escapeValue(value: String): String =
        value.replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\r", "\\r")

    private fun unescapeValue(value: String): String {
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> {
                        sb.append('\\')
                        i += 2
                        continue
                    }
                    'n' -> {
                        sb.append('\n')
                        i += 2
                        continue
                    }
                    'r' -> {
                        sb.append('\r')
                        i += 2
                        continue
                    }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }
}

class LauncherSettingsStore private constructor(
    private val storageProvider: () -> SettingsKeyValueStorage,
    private val scope: CoroutineScope?,
    private val ioDispatcher: CoroutineDispatcher,
) {
    constructor(storage: SettingsKeyValueStorage) : this(
        storageProvider = { storage },
        scope = null,
        ioDispatcher = Dispatchers.IO,
    )

    constructor(
        storage: SettingsKeyValueStorage,
        scope: CoroutineScope,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        storageProvider = { storage },
        scope = scope,
        ioDispatcher = ioDispatcher,
    )

    constructor(
        context: Context,
        scope: CoroutineScope,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        storageProvider = {
            SharedPreferencesSettingsStorage(
                context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
            )
        },
        scope = scope,
        ioDispatcher = ioDispatcher,
    )

    private val resolvedStorage: SettingsKeyValueStorage by lazy(storageProvider)
    private val stateLock = Any()
    private val persistMutex = Mutex()
    private val hydrationDeferred = CompletableDeferred<Unit>()
    private var hydrated = false
    private var pendingReset = false
    private val pendingTransforms = ArrayList<(LauncherSettings) -> LauncherSettings>()

    private val _settings = MutableStateFlow(LauncherSettings())
    val settings: StateFlow<LauncherSettings> = _settings.asStateFlow()

    init {
        if (scope == null) {
            _settings.value = LauncherSettingsCodec.readFrom(resolvedStorage)
            hydrated = true
            hydrationDeferred.complete(Unit)
        } else {
            scope.launch(ioDispatcher) {
                hydrateFromStorage()
            }
        }
    }

    suspend fun awaitHydrated() {
        hydrationDeferred.await()
    }

    private suspend fun hydrateFromStorage() {
        val loaded = LauncherSettingsCodec.readFrom(resolvedStorage)
        val shouldPersist = synchronized(stateLock) {
            var merged = if (pendingReset) LauncherSettings() else loaded
            for (transform in pendingTransforms) {
                merged = transform(merged).normalized()
            }
            val dirty = pendingReset || pendingTransforms.isNotEmpty()
            pendingReset = false
            pendingTransforms.clear()
            hydrated = true
            _settings.value = merged
            dirty
        }
        if (shouldPersist) {
            persistMutex.withLock {
                LauncherSettingsCodec.writeTo(resolvedStorage, _settings.value)
            }
        }
        hydrationDeferred.complete(Unit)
    }

    fun update(transform: (LauncherSettings) -> LauncherSettings) {
        synchronized(stateLock) {
            if (!hydrated) {
                pendingTransforms.add(transform)
                _settings.value = transform(_settings.value).normalized()
                return
            }
            val next = transform(_settings.value).normalized()
            if (next == _settings.value) return
            _settings.value = next
        }
        schedulePersist()
    }

    fun setEnableMinusOneFeed(enabled: Boolean) = update { it.copy(enableMinusOneFeed = enabled) }
    fun setEnableSwipeUpSearch(enabled: Boolean) = update { it.copy(enableSwipeUpSearch = enabled) }
    fun setShowRecentAppsInSearch(show: Boolean) = update { it.copy(showRecentAppsInSearch = show) }
    fun setEnableSwipeDownNotifications(enabled: Boolean) =
        update { it.copy(enableSwipeDownNotifications = enabled) }
    fun setEnableDoubleTapLock(enabled: Boolean) = update { it.copy(enableDoubleTapLock = enabled) }
    fun setEnableWidgets(enabled: Boolean) = update { it.copy(enableWidgets = enabled) }
    fun setAllowRotation(allow: Boolean) = update { it.copy(allowRotation = allow) }
    fun setUseDrawerMode(useDrawer: Boolean) = update { it.copy(useDrawerMode = useDrawer) }
    fun setHideLabels(hide: Boolean) = update { it.copy(hideLabels = hide) }
    fun setAutoAddNewApps(autoAdd: Boolean) = update { it.copy(autoAddNewApps = autoAdd) }
    fun setPreferStandardMotion(preferStandard: Boolean) =
        update { it.copy(preferStandardMotion = preferStandard) }
    fun setWeatherEnabled(enabled: Boolean) = update { it.copy(weatherEnabled = enabled) }
    fun setWeatherCity(city: String) = update { it.copy(weatherCity = city) }

    fun resetToDefaults() {
        synchronized(stateLock) {
            val defaults = LauncherSettings()
            if (!hydrated) {
                pendingReset = true
                pendingTransforms.clear()
                _settings.value = defaults
                return
            }
            _settings.value = defaults
        }
        schedulePersist()
    }

    private fun schedulePersist() {
        val coroutineScope = scope
        if (coroutineScope == null) {
            LauncherSettingsCodec.writeTo(resolvedStorage, _settings.value)
        } else {
            coroutineScope.launch(ioDispatcher) {
                persistMutex.withLock {
                    LauncherSettingsCodec.writeTo(resolvedStorage, _settings.value)
                }
            }
        }
    }

    companion object {
        const val PREFS_NAME = "decaf_launcher_settings"
    }
}
