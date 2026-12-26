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

enum class GestureTrigger(
    val displayLabel: String,
) {
    SWIPE_UP("空白处上滑"),
    SWIPE_DOWN("空白处下滑"),
    DOUBLE_TAP("双击空白处"),
    PINCH_OUT("双指张开"),
    HOME_ON_DEFAULT_PAGE("默认主页按 Home 键"),
}

enum class GestureAction(
    val displayLabel: String,
    val requiresAccessibilityService: Boolean,
    val minSdkVersion: Int = 26,
) {
    NONE(displayLabel = "无动作", requiresAccessibilityService = false),
    OPEN_GLOBAL_SEARCH(displayLabel = "打开全局搜索", requiresAccessibilityService = false),
    OPEN_APP_DRAWER(displayLabel = "打开应用抽屉", requiresAccessibilityService = false),
    OPEN_OVERVIEW(displayLabel = "打开桌面概览", requiresAccessibilityService = false),
    EXPAND_NOTIFICATIONS(displayLabel = "展开通知栏", requiresAccessibilityService = true),
    EXPAND_QUICK_SETTINGS(displayLabel = "展开快捷设置", requiresAccessibilityService = true),
    LOCK_SCREEN(displayLabel = "熄屏锁屏", requiresAccessibilityService = true, minSdkVersion = 28),
    OPEN_RECENTS(displayLabel = "打开最近任务", requiresAccessibilityService = true),
    OPEN_POWER_DIALOG(displayLabel = "打开电源菜单", requiresAccessibilityService = true),
    TAKE_SCREENSHOT(displayLabel = "系统截屏", requiresAccessibilityService = true, minSdkVersion = 28),
    ;

    fun isSupportedOnApi(apiLevel: Int): Boolean = apiLevel >= minSdkVersion

    fun isAvailable(useDrawerMode: Boolean, apiLevel: Int): Boolean {
        if (this == OPEN_APP_DRAWER && !useDrawerMode) return false
        return isSupportedOnApi(apiLevel)
    }

    companion object {
        fun fromNameOrNull(name: String?): GestureAction? =
            if (name == null) null else entries.firstOrNull { it.name == name }

        fun availableActions(useDrawerMode: Boolean, apiLevel: Int): List<GestureAction> =
            entries.filter { it.isAvailable(useDrawerMode = useDrawerMode, apiLevel = apiLevel) }
    }
}

@Immutable
data class LauncherSettings(
    val enableMinusOneFeed: Boolean = true,
    val swipeUpAction: GestureAction = GestureAction.OPEN_GLOBAL_SEARCH,
    val swipeDownAction: GestureAction = GestureAction.EXPAND_NOTIFICATIONS,
    val doubleTapAction: GestureAction = GestureAction.LOCK_SCREEN,
    val pinchOutAction: GestureAction = GestureAction.NONE,
    val homePressAction: GestureAction = GestureAction.NONE,
    val showRecentAppsInSearch: Boolean = false,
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

    fun actionFor(trigger: GestureTrigger): GestureAction = when (trigger) {
        GestureTrigger.SWIPE_UP -> swipeUpAction
        GestureTrigger.SWIPE_DOWN -> swipeDownAction
        GestureTrigger.DOUBLE_TAP -> doubleTapAction
        GestureTrigger.PINCH_OUT -> pinchOutAction
        GestureTrigger.HOME_ON_DEFAULT_PAGE -> homePressAction
    }

    fun effectiveActionFor(
        trigger: GestureTrigger,
        apiLevel: Int = Int.MAX_VALUE,
    ): GestureAction {
        val bound = actionFor(trigger)
        return if (bound.isAvailable(useDrawerMode = useDrawerMode, apiLevel = apiLevel)) {
            bound
        } else {
            GestureAction.NONE
        }
    }

    fun withGestureAction(trigger: GestureTrigger, action: GestureAction): LauncherSettings = when (trigger) {
        GestureTrigger.SWIPE_UP -> copy(swipeUpAction = action)
        GestureTrigger.SWIPE_DOWN -> copy(swipeDownAction = action)
        GestureTrigger.DOUBLE_TAP -> copy(doubleTapAction = action)
        GestureTrigger.PINCH_OUT -> copy(pinchOutAction = action)
        GestureTrigger.HOME_ON_DEFAULT_PAGE -> copy(homePressAction = action)
    }

    fun withUseDrawerMode(useDrawer: Boolean): LauncherSettings {
        if (useDrawer) {
            return if (hasAppDrawerBinding) {
                copy(useDrawerMode = true)
            } else {
                copy(
                    useDrawerMode = true,
                    swipeUpAction = GestureAction.OPEN_APP_DRAWER,
                )
            }
        }
        return copy(
            useDrawerMode = false,
            swipeUpAction = if (swipeUpAction == GestureAction.OPEN_APP_DRAWER) {
                GestureAction.OPEN_GLOBAL_SEARCH
            } else {
                swipeUpAction
            },
            swipeDownAction = if (swipeDownAction == GestureAction.OPEN_APP_DRAWER) {
                GestureAction.NONE
            } else {
                swipeDownAction
            },
            doubleTapAction = if (doubleTapAction == GestureAction.OPEN_APP_DRAWER) {
                GestureAction.NONE
            } else {
                doubleTapAction
            },
            pinchOutAction = if (pinchOutAction == GestureAction.OPEN_APP_DRAWER) {
                GestureAction.NONE
            } else {
                pinchOutAction
            },
            homePressAction = if (homePressAction == GestureAction.OPEN_APP_DRAWER) {
                GestureAction.NONE
            } else {
                homePressAction
            },
        )
    }

    val hasAppDrawerBinding: Boolean
        get() = GestureTrigger.entries.any { actionFor(it) == GestureAction.OPEN_APP_DRAWER }

    val isMissingDrawerTrigger: Boolean
        get() = useDrawerMode && !hasAppDrawerBinding

    val requiresAccessibilityService: Boolean
        get() = GestureTrigger.entries.any { actionFor(it).requiresAccessibilityService }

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
    const val KEY_GESTURE_SWIPE_UP = "gesture_swipe_up"
    const val KEY_GESTURE_SWIPE_DOWN = "gesture_swipe_down"
    const val KEY_GESTURE_DOUBLE_TAP = "gesture_double_tap"
    const val KEY_GESTURE_PINCH_OUT = "gesture_pinch_out"
    const val KEY_GESTURE_HOME_PRESS = "gesture_home_press"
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
        val useDrawerMode = storage.getBoolean(KEY_USE_DRAWER_MODE, defaults.useDrawerMode)
        val swipeUpAction = GestureAction.fromNameOrNull(storage.getString(KEY_GESTURE_SWIPE_UP, null))
            ?: migrateLegacySwipeUp(
                useDrawerMode = useDrawerMode,
                legacySwipeUpSearch = storage.getBoolean(KEY_ENABLE_SWIPE_UP_SEARCH, true),
            )
        val swipeDownAction = GestureAction.fromNameOrNull(storage.getString(KEY_GESTURE_SWIPE_DOWN, null))
            ?: migrateLegacySwipeDown(
                legacySwipeDownNotifications = storage.getBoolean(KEY_ENABLE_SWIPE_DOWN_NOTIFICATIONS, true),
            )
        val doubleTapAction = GestureAction.fromNameOrNull(storage.getString(KEY_GESTURE_DOUBLE_TAP, null))
            ?: migrateLegacyDoubleTap(
                legacyDoubleTapLock = storage.getBoolean(KEY_ENABLE_DOUBLE_TAP_LOCK, true),
            )
        val pinchOutAction = GestureAction.fromNameOrNull(storage.getString(KEY_GESTURE_PINCH_OUT, null))
            ?: defaults.pinchOutAction
        val homePressAction = GestureAction.fromNameOrNull(storage.getString(KEY_GESTURE_HOME_PRESS, null))
            ?: defaults.homePressAction
        return LauncherSettings(
            enableMinusOneFeed = storage.getBoolean(KEY_ENABLE_MINUS_ONE_FEED, defaults.enableMinusOneFeed),
            swipeUpAction = swipeUpAction,
            swipeDownAction = swipeDownAction,
            doubleTapAction = doubleTapAction,
            pinchOutAction = pinchOutAction,
            homePressAction = homePressAction,
            showRecentAppsInSearch = storage.getBoolean(
                KEY_SHOW_RECENT_APPS_IN_SEARCH,
                defaults.showRecentAppsInSearch,
            ),
            enableWidgets = storage.getBoolean(KEY_ENABLE_WIDGETS, defaults.enableWidgets),
            allowRotation = storage.getBoolean(KEY_ALLOW_ROTATION, defaults.allowRotation),
            useDrawerMode = useDrawerMode,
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
            putString(KEY_GESTURE_SWIPE_UP, clean.swipeUpAction.name)
            putString(KEY_GESTURE_SWIPE_DOWN, clean.swipeDownAction.name)
            putString(KEY_GESTURE_DOUBLE_TAP, clean.doubleTapAction.name)
            putString(KEY_GESTURE_PINCH_OUT, clean.pinchOutAction.name)
            putString(KEY_GESTURE_HOME_PRESS, clean.homePressAction.name)
            putBoolean(KEY_SHOW_RECENT_APPS_IN_SEARCH, clean.showRecentAppsInSearch)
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
            KEY_GESTURE_SWIPE_UP to clean.swipeUpAction.name,
            KEY_GESTURE_SWIPE_DOWN to clean.swipeDownAction.name,
            KEY_GESTURE_DOUBLE_TAP to clean.doubleTapAction.name,
            KEY_GESTURE_PINCH_OUT to clean.pinchOutAction.name,
            KEY_GESTURE_HOME_PRESS to clean.homePressAction.name,
            KEY_SHOW_RECENT_APPS_IN_SEARCH to clean.showRecentAppsInSearch.toString(),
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
        val useDrawerMode = map[KEY_USE_DRAWER_MODE]?.toBooleanStrictOrNull()
            ?: defaults.useDrawerMode
        val swipeUpAction = GestureAction.fromNameOrNull(map[KEY_GESTURE_SWIPE_UP])
            ?: migrateLegacySwipeUp(
                useDrawerMode = useDrawerMode,
                legacySwipeUpSearch = map[KEY_ENABLE_SWIPE_UP_SEARCH]?.toBooleanStrictOrNull() ?: true,
            )
        val swipeDownAction = GestureAction.fromNameOrNull(map[KEY_GESTURE_SWIPE_DOWN])
            ?: migrateLegacySwipeDown(
                legacySwipeDownNotifications = map[KEY_ENABLE_SWIPE_DOWN_NOTIFICATIONS]?.toBooleanStrictOrNull() ?: true,
            )
        val doubleTapAction = GestureAction.fromNameOrNull(map[KEY_GESTURE_DOUBLE_TAP])
            ?: migrateLegacyDoubleTap(
                legacyDoubleTapLock = map[KEY_ENABLE_DOUBLE_TAP_LOCK]?.toBooleanStrictOrNull() ?: true,
            )
        val pinchOutAction = GestureAction.fromNameOrNull(map[KEY_GESTURE_PINCH_OUT])
            ?: defaults.pinchOutAction
        val homePressAction = GestureAction.fromNameOrNull(map[KEY_GESTURE_HOME_PRESS])
            ?: defaults.homePressAction
        return LauncherSettings(
            enableMinusOneFeed = map[KEY_ENABLE_MINUS_ONE_FEED]?.toBooleanStrictOrNull()
                ?: defaults.enableMinusOneFeed,
            swipeUpAction = swipeUpAction,
            swipeDownAction = swipeDownAction,
            doubleTapAction = doubleTapAction,
            pinchOutAction = pinchOutAction,
            homePressAction = homePressAction,
            showRecentAppsInSearch = map[KEY_SHOW_RECENT_APPS_IN_SEARCH]?.toBooleanStrictOrNull()
                ?: defaults.showRecentAppsInSearch,
            enableWidgets = map[KEY_ENABLE_WIDGETS]?.toBooleanStrictOrNull()
                ?: defaults.enableWidgets,
            allowRotation = map[KEY_ALLOW_ROTATION]?.toBooleanStrictOrNull()
                ?: defaults.allowRotation,
            useDrawerMode = useDrawerMode,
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

    private fun migrateLegacySwipeUp(
        useDrawerMode: Boolean,
        legacySwipeUpSearch: Boolean,
    ): GestureAction = when {
        useDrawerMode -> GestureAction.OPEN_APP_DRAWER
        legacySwipeUpSearch -> GestureAction.OPEN_GLOBAL_SEARCH
        else -> GestureAction.NONE
    }

    private fun migrateLegacySwipeDown(legacySwipeDownNotifications: Boolean): GestureAction =
        if (legacySwipeDownNotifications) GestureAction.EXPAND_NOTIFICATIONS else GestureAction.NONE

    private fun migrateLegacyDoubleTap(legacyDoubleTapLock: Boolean): GestureAction =
        if (legacyDoubleTapLock) GestureAction.LOCK_SCREEN else GestureAction.NONE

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
    fun setGestureAction(trigger: GestureTrigger, action: GestureAction) =
        update { it.withGestureAction(trigger, action) }
    fun setShowRecentAppsInSearch(show: Boolean) = update { it.copy(showRecentAppsInSearch = show) }
    fun setEnableWidgets(enabled: Boolean) = update { it.copy(enableWidgets = enabled) }
    fun setAllowRotation(allow: Boolean) = update { it.copy(allowRotation = allow) }
    fun setUseDrawerMode(useDrawer: Boolean) = update { it.withUseDrawerMode(useDrawer) }
    fun setHideLabels(hide: Boolean) = update { it.copy(hideLabels = hide) }
    fun setAutoAddNewApps(autoAdd: Boolean) = update { it.copy(autoAddNewApps = autoAdd) }
    fun setPreferStandardMotion(preferStandard: Boolean) =
        update { it.copy(preferStandardMotion = preferStandard) }
    fun setWeatherEnabled(enabled: Boolean) = update { it.copy(weatherEnabled = enabled) }
    fun setWeatherCity(city: String) = update { it.copy(weatherCity = city) }

    fun resetToDefaults() {
        replaceAll(LauncherSettings())
    }

    fun replaceAll(next: LauncherSettings) {
        val clean = next.normalized()
        synchronized(stateLock) {
            if (!hydrated) {
                pendingReset = false
                pendingTransforms.clear()
                pendingTransforms.add { clean }
                _settings.value = clean
                return
            }
            _settings.value = clean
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
