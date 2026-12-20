package dev.decaf.launcher.core.icons

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class IconPackManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager
    private val launcherApps by lazy { appContext.getSystemService(LauncherApps::class.java) }
    private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val packLock = Any()
    private var hydrated = false
    private var hasUserSelectionBeforeHydration = false
    @Volatile
    private var disposed = false
    @Volatile
    private var callbackRegistered = false

    private val _installedPacks = MutableStateFlow<List<IconPackInfo>>(emptyList())
    val installedPacks: StateFlow<List<IconPackInfo>> = _installedPacks.asStateFlow()

    private val _selectedPackPackage = MutableStateFlow<String?>(null)
    val selectedPackPackage: StateFlow<String?> = _selectedPackPackage.asStateFlow()

    private val filterCache = ConcurrentHashMap<String, AppFilterMap>()
    private val resourcesCache = ConcurrentHashMap<String, Resources>()
    private val bitmapCache = LruCache<String, ImageBitmap>(192)

    private val launcherCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            handlePackageRemoved(packageName)
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            handlePackageChanged(packageName)
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            handlePackageChanged(packageName)
        }

        override fun onPackagesAvailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean,
        ) {
            refreshInstalledPacks()
        }

        override fun onPackagesUnavailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean,
        ) {
            for (pkg in packageNames) {
                if (!replacing) {
                    handlePackageRemoved(pkg)
                }
            }
        }
    }

    init {
        scope.launch(ioDispatcher) {
            registerCallbackIfActive()
            val persisted = loadPersistedPack()
            val activePack = synchronized(packLock) {
                hydrated = true
                if (hasUserSelectionBeforeHydration) {
                    _selectedPackPackage.value
                } else {
                    _selectedPackPackage.value = persisted
                    persisted
                }
            }
            _installedPacks.value = discoverInstalledPacks()
            if (activePack != null) {
                if (!isPackageInstalled(activePack)) {
                    handlePackageRemoved(activePack)
                } else {
                    getOrLoadAppFilter(activePack)
                }
            }
        }
    }

    private fun registerCallbackIfActive() {
        if (disposed) return
        val handler = Looper.getMainLooper()?.let(::Handler)
        val registered = runCatching {
            val service = launcherApps ?: return@runCatching false
            if (handler != null) {
                service.registerCallback(launcherCallback, handler)
            } else {
                service.registerCallback(launcherCallback)
            }
            true
        }.getOrDefault(false)
        if (registered) {
            callbackRegistered = true
            if (disposed) {
                callbackRegistered = false
                runCatching { launcherApps?.unregisterCallback(launcherCallback) }
            }
        }
    }

    fun dispose() {
        disposed = true
        if (callbackRegistered) {
            callbackRegistered = false
            runCatching { launcherApps?.unregisterCallback(launcherCallback) }
        }
    }

    fun refreshInstalledPacks() {
        scope.launch(ioDispatcher) {
            val discovered = discoverInstalledPacks()
            _installedPacks.value = discovered
            val active = _selectedPackPackage.value
            if (active != null && !isPackageInstalled(active)) {
                handlePackageRemoved(active)
            }
        }
    }

    fun selectIconPack(packageName: String?) {
        val clean = packageName?.trim()?.ifEmpty { null }
        synchronized(packLock) {
            if (!hydrated) {
                hasUserSelectionBeforeHydration = true
            } else if (_selectedPackPackage.value == clean) {
                return
            }
            _selectedPackPackage.value = clean
        }
        bitmapCache.evictAll()

        scope.launch(ioDispatcher) {
            persistSelectedPack(clean)
            if (clean != null) {
                getOrLoadAppFilter(clean)
            }
        }
    }

    fun handlePackageRemoved(packageName: String) {
        filterCache.remove(packageName)
        resourcesCache.remove(packageName)

        val clearedSelected = synchronized(packLock) {
            if (_selectedPackPackage.value == packageName) {
                _selectedPackPackage.value = null
                true
            } else {
                false
            }
        }
        if (clearedSelected) {
            bitmapCache.evictAll()
        }

        scope.launch(ioDispatcher) {
            if (clearedSelected) {
                persistSelectedPack(null)
            }
            _installedPacks.value = discoverInstalledPacks()
        }
    }

    fun handlePackageChanged(packageName: String) {
        filterCache.remove(packageName)
        resourcesCache.remove(packageName)
        if (_selectedPackPackage.value == packageName) {
            bitmapCache.evictAll()
        }
        scope.launch(Dispatchers.IO) {
            _installedPacks.value = discoverInstalledPacks()
            if (_selectedPackPackage.value == packageName) {
                getOrLoadAppFilter(packageName)
            }
        }
    }

    suspend fun loadThemedIcon(
        componentName: ComponentName,
        targetSizePx: Int = 144,
    ): ImageBitmap? {
        val packPackage = _selectedPackPackage.value ?: return null
        val cacheKey = "$packPackage/${componentName.flattenToString()}/$targetSizePx"
        bitmapCache.get(cacheKey)?.let { return it }

        return withContext(Dispatchers.IO) {
            bitmapCache.get(cacheKey)?.let { return@withContext it }
            val drawable = resolveThemedDrawable(packPackage, componentName) ?: return@withContext null
            val bitmap = try {
                LauncherAppsRepository.renderNormalizedIcon(drawable, targetSizePx)
            } catch (_: Throwable) {
                return@withContext null
            }
            val image = bitmap.asImageBitmap()
            bitmapCache.put(cacheKey, image)
            image
        }
    }

    fun resolveThemedDrawable(componentName: ComponentName): Drawable? {
        val packPackage = _selectedPackPackage.value ?: return null
        return resolveThemedDrawable(packPackage, componentName)
    }

    suspend fun loadPackPreviewIcon(
        packPackage: String,
        targetSizePx: Int = 128,
    ): ImageBitmap? {
        val cacheKey = "__pack_preview__/$packPackage/$targetSizePx"
        bitmapCache.get(cacheKey)?.let { return it }

        return withContext(Dispatchers.IO) {
            bitmapCache.get(cacheKey)?.let { return@withContext it }
            val drawable = try {
                packageManager.getApplicationIcon(packPackage)
            } catch (_: Throwable) {
                return@withContext null
            }
            val bitmap = try {
                LauncherAppsRepository.renderNormalizedIcon(drawable, targetSizePx)
            } catch (_: Throwable) {
                return@withContext null
            }
            val image = bitmap.asImageBitmap()
            bitmapCache.put(cacheKey, image)
            image
        }
    }

    private fun resolveThemedDrawable(
        packPackage: String,
        componentName: ComponentName,
    ): Drawable? {
        return try {
            val filter = getOrLoadAppFilter(packPackage)
            val drawableName = filter.resolveDrawableName(
                packageName = componentName.packageName,
                className = componentName.className,
            ) ?: return null
            val packResources = getOrLoadResources(packPackage) ?: return null
            val resId = packResources.getIdentifier(drawableName, "drawable", packPackage)
            if (resId == 0) return null
            packResources.getDrawable(resId, null)
        } catch (_: Throwable) {
            null
        }
    }

    private fun getOrLoadAppFilter(packPackage: String): AppFilterMap {
        filterCache[packPackage]?.let { return it }
        val parsed = loadAppFilterFromPackage(packPackage)
        filterCache[packPackage] = parsed
        return parsed
    }

    private fun loadAppFilterFromPackage(packPackage: String): AppFilterMap {
        val packResources = getOrLoadResources(packPackage) ?: return AppFilterMap.EMPTY

        try {
            val xmlResId = packResources.getIdentifier("appfilter", "xml", packPackage)
            if (xmlResId != 0) {
                val parser = packResources.getXml(xmlResId)
                try {
                    val map = AppFilterParser.parseXmlPullParser(parser)
                    if (map.componentToDrawable.isNotEmpty() || map.iconBackNames.isNotEmpty()) {
                        return map
                    }
                } finally {
                    parser.close()
                }
            }
        } catch (_: Throwable) {

        }

        for (assetName in ASSET_APPFILTER_CANDIDATES) {
            try {
                packResources.assets.open(assetName).use { stream ->
                    val map = AppFilterParser.parse(stream)
                    if (map.componentToDrawable.isNotEmpty()) return map
                }
            } catch (_: Throwable) {

            }
        }

        try {
            val rawResId = packResources.getIdentifier("appfilter", "raw", packPackage)
            if (rawResId != 0) {
                packResources.openRawResource(rawResId).use { stream ->
                    val map = AppFilterParser.parse(stream)
                    if (map.componentToDrawable.isNotEmpty()) return map
                }
            }
        } catch (_: Throwable) {

        }

        return AppFilterMap.EMPTY
    }

    private fun getOrLoadResources(packPackage: String): Resources? {
        resourcesCache[packPackage]?.let { return it }
        return try {
            val res = packageManager.getResourcesForApplication(packPackage)
            resourcesCache[packPackage] = res
            res
        } catch (_: Throwable) {
            null
        }
    }

    private fun discoverInstalledPacks(): List<IconPackInfo> {
        val discovered = LinkedHashMap<String, IconPackInfo>()
        val selfPackage = context.packageName

        for (action in ICON_PACK_INTENT_ACTIONS) {
            val resolveInfos = try {
                val intent = Intent(action)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.queryIntentActivities(
                        intent,
                        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                }
            } catch (_: Throwable) {
                emptyList()
            }

            for (info in resolveInfos) {
                try {
                    val pkg = info.activityInfo?.packageName ?: continue
                    if (pkg == selfPackage || discovered.containsKey(pkg)) continue
                    val label = info.loadLabel(packageManager)?.toString()?.trim().orEmpty()
                        .ifEmpty { pkg }
                    discovered[pkg] = IconPackInfo(packageName = pkg, label = label)
                } catch (_: Throwable) {

                }
            }
        }

        return discovered.values.sortedBy { it.label.lowercase() }
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun loadPersistedPack(): String? {
        return prefs.getString(KEY_SELECTED_PACK, null)?.trim()?.ifEmpty { null }
    }

    private fun persistSelectedPack(packageName: String?) {
        val editor = prefs.edit()
        if (packageName == null) {
            editor.remove(KEY_SELECTED_PACK)
        } else {
            editor.putString(KEY_SELECTED_PACK, packageName)
        }
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "decaf_icon_pack_prefs"
        private const val KEY_SELECTED_PACK = "selected_icon_pack_package"

        val ICON_PACK_INTENT_ACTIONS: List<String> = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.gau.go.launcherex.theme",
        )

        private val ASSET_APPFILTER_CANDIDATES = listOf(
            "appfilter.xml",
            "theme_appfilter.xml",
        )
    }
}
