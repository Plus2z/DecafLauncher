package dev.decaf.launcher.core.data.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.decaf.launcher.core.icons.IconPackManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

class LauncherAppsRepository(
    private val context: Context,
    private val scope: CoroutineScope,
    private var iconPackManager: IconPackManager? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val launcherApps by lazy { appContext.getSystemService(LauncherApps::class.java) }
    private val userManager by lazy { appContext.getSystemService(UserManager::class.java) }
    private val packageManager by lazy { appContext.packageManager }
    @Volatile
    private var disposed = false
    @Volatile
    private var callbackRegistered = false

    private val _apps = kotlinx.coroutines.flow.MutableStateFlow<Map<ComponentKey, AppEntry>>(emptyMap())
    val apps: StateFlow<Map<ComponentKey, AppEntry>> = _apps

    private val iconCoordinator = IconLoadCoordinator<String, ImageBitmap>(maxEntries = 320)
    val iconRevision: StateFlow<Long> = iconCoordinator.revision

    private val infoCache = HashMap<ComponentKey, LauncherActivityInfo>()
    private var iconPackObserverJob: Job? = null

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            iconPackManager?.handlePackageRemoved(packageName)
            refreshApps(invalidateIconsAfterRefresh = true)
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            iconPackManager?.handlePackageChanged(packageName)
            refreshApps(invalidateIconsAfterRefresh = true)
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            iconPackManager?.handlePackageChanged(packageName)
            refreshApps(invalidateIconsAfterRefresh = true)
        }

        override fun onPackagesAvailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean,
        ) {
            iconPackManager?.refreshInstalledPacks()
            refreshApps(invalidateIconsAfterRefresh = true)
        }

        override fun onPackagesUnavailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean,
        ) {
            if (!replacing) {
                for (pkg in packageNames) {
                    iconPackManager?.handlePackageRemoved(pkg)
                }
            }
            refreshApps(invalidateIconsAfterRefresh = true)
        }

        override fun onShortcutsChanged(
            packageName: String,
            shortcuts: MutableList<android.content.pm.ShortcutInfo>,
            user: UserHandle,
        ) {

        }
    }

    init {
        observeSelectedIconPack(iconPackManager)
        scope.launch(ioDispatcher) {
            registerCallbackIfActive()
        }
        refreshApps()
    }

    private fun registerCallbackIfActive() {
        if (disposed) return
        val handler = Looper.getMainLooper()?.let(::Handler)
        val registered = runCatching {
            if (handler != null) {
                launcherApps.registerCallback(callback, handler)
            } else {
                launcherApps.registerCallback(callback)
            }
            true
        }.getOrDefault(false)
        if (registered) {
            callbackRegistered = true
            if (disposed) {
                callbackRegistered = false
                runCatching { launcherApps.unregisterCallback(callback) }
            }
        }
    }

    fun setIconPackManager(manager: IconPackManager?) {
        if (iconPackManager === manager) return
        iconPackManager = manager
        observeSelectedIconPack(manager)
        clearIconCache()
    }

    fun clearIconCache() {
        iconCoordinator.invalidate()
    }

    private fun cacheKeyFor(
        entry: AppEntry,
        selectedPack: String? = iconPackManager?.selectedPackPackage?.value,
    ): String = "${selectedPack.orEmpty()}/${entry.key.storageKey}"

    fun getCachedIcon(entry: AppEntry): ImageBitmap? {
        return iconCoordinator.getCached(cacheKeyFor(entry))
    }

    private fun observeSelectedIconPack(manager: IconPackManager?) {
        iconPackObserverJob?.cancel()
        iconPackObserverJob = if (manager != null) {
            scope.launch {
                manager.selectedPackPackage
                    .drop(1)
                    .collect {
                        clearIconCache()
                    }
            }
        } else {
            null
        }
    }

    fun dispose() {
        disposed = true
        iconPackObserverJob?.cancel()
        iconPackObserverJob = null
        if (callbackRegistered) {
            callbackRegistered = false
            runCatching { launcherApps.unregisterCallback(callback) }
        }
    }

    fun refreshApps(invalidateIconsAfterRefresh: Boolean = false) {
        scope.launch(ioDispatcher) {
            val loaded = queryAllUserApps()
            _apps.value = loaded
            if (invalidateIconsAfterRefresh) {
                clearIconCache()
            } else {
                iconCoordinator.notifyDataReady()
            }
        }
    }

    private fun queryAllUserApps(): Map<ComponentKey, AppEntry> {
        val result = LinkedHashMap<ComponentKey, AppEntry>()
        val newInfoMap = HashMap<ComponentKey, LauncherActivityInfo>()
        val profiles = runCatching { userManager.userProfiles }.getOrDefault(listOf(Process.myUserHandle()))
        val myHandle = Process.myUserHandle()
        val selfPackage = context.packageName

        for (user in profiles) {
            val serial = runCatching { userManager.getSerialNumberForUser(user) }.getOrDefault(0L)
            val activities = runCatching {
                launcherApps.getActivityList(null, user)
            }.getOrDefault(emptyList())

            for (info in activities) {
                runCatching {
                    val component = info.componentName
                    if (component.packageName == selfPackage) return@runCatching
                    val key = ComponentKey(
                        packageName = component.packageName,
                        className = component.className,
                        userSerial = serial,
                    )
                    val label = info.label?.toString()?.trim().orEmpty()
                        .ifEmpty { component.packageName }
                    newInfoMap[key] = info
                    result[key] = AppEntry(
                        key = key,
                        label = label,
                        userHandle = user,
                        isWorkOrManagedProfile = user != myHandle,
                    )
                }
            }
        }

        synchronized(infoCache) {
            infoCache.clear()
            infoCache.putAll(newInfoMap)
        }
        return result
    }

    suspend fun loadIcon(entry: AppEntry): ImageBitmap? {
        val selectedPack = iconPackManager?.selectedPackPackage?.value
        val cacheKey = cacheKeyFor(entry, selectedPack)
        return iconCoordinator.getOrLoad(
            key = cacheKey,
            scope = scope,
            dispatcher = Dispatchers.IO,
        ) {
            loadIconInternal(entry, selectedPack)
        }
    }

    private suspend fun loadIconInternal(
        entry: AppEntry,
        selectedPack: String?,
    ): ImageBitmap? {
        if (selectedPack != null) {
            val themed = iconPackManager?.loadThemedIcon(
                componentName = entry.key.toComponentName(),
                targetSizePx = 144,
            )
            if (themed != null) {
                return themed
            }
        }

        fun renderDrawable(raw: Drawable?): ImageBitmap? {
            if (raw == null) return null
            return runCatching { renderNormalizedIcon(raw, targetSizePx = 144).asImageBitmap() }.getOrNull()
        }

        fun badgeIfNeeded(drawable: Drawable): Drawable {
            return if (entry.isWorkOrManagedProfile) {
                runCatching { packageManager.getUserBadgedIcon(drawable, entry.userHandle) }.getOrDefault(drawable)
            } else {
                drawable
            }
        }

        val cachedInfo = synchronized(infoCache) { infoCache[entry.key] }

        return firstNonNullFromTiers(
            listOf(
                { renderDrawable(cachedInfo?.getBadgedIcon(0)) },
                { cachedInfo?.let { renderDrawable(badgeIfNeeded(it.getIcon(0))) } },
                {
                    val fresh = launcherApps.getActivityList(entry.key.packageName, entry.userHandle)
                        .firstOrNull { it.componentName.className == entry.key.className }
                    if (fresh != null) {
                        synchronized(infoCache) {
                            infoCache[entry.key] = fresh
                        }
                        val drawable = runCatching { fresh.getBadgedIcon(0) }.getOrNull()
                            ?: badgeIfNeeded(fresh.getIcon(0))
                        renderDrawable(drawable)
                    } else {
                        null
                    }
                },
                { renderDrawable(badgeIfNeeded(packageManager.getActivityIcon(entry.key.toComponentName()))) },
                { renderDrawable(badgeIfNeeded(packageManager.getApplicationIcon(entry.key.packageName))) },
                { renderDrawable(packageManager.defaultActivityIcon) },
            ),
        )
    }

    fun launchApp(entry: AppEntry, sourceBounds: Rect? = null): Boolean {
        return runCatching {
            launcherApps.startMainActivity(
                entry.key.toComponentName(),
                entry.userHandle,
                sourceBounds,
                null,
            )
            true
        }.getOrElse {
            runCatching {
                val fallback = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = entry.key.toComponentName()
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        }
    }

    fun openAppInfo(entry: AppEntry) {
        runCatching {
            launcherApps.startAppDetailsActivity(
                entry.key.toComponentName(),
                entry.userHandle,
                null,
                null,
            )
        }.onFailure {
            runCatching {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", entry.key.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }

    fun requestUninstall(entry: AppEntry) {
        runCatching {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.fromParts("package", entry.key.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun queryShortcuts(entry: AppEntry): List<AppShortcutItem> {
        if (!launcherApps.hasShortcutHostPermission()) return emptyList()
        return runCatching {
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(entry.key.packageName)
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
                )
            }
            launcherApps.getShortcuts(query, entry.userHandle).orEmpty()
                .take(4)
                .map { s ->
                    AppShortcutItem(
                        id = s.id,
                        shortLabel = (s.shortLabel ?: s.id).toString(),
                        longLabel = (s.longLabel ?: s.shortLabel ?: s.id).toString(),
                        packageName = s.`package`,
                        userHandle = entry.userHandle,
                    )
                }
        }.getOrDefault(emptyList())
    }

    fun launchShortcut(item: AppShortcutItem) {
        runCatching {
            launcherApps.startShortcut(
                item.packageName,
                item.id,
                null,
                null,
                item.userHandle,
            )
        }
    }

    companion object {

        fun renderNormalizedIcon(drawable: Drawable, targetSizePx: Int): Bitmap {
            val safeDrawable = runCatching { drawable.constantState?.newDrawable()?.mutate() }.getOrNull()
                ?: runCatching { drawable.mutate() }.getOrDefault(drawable)
            val raw = Bitmap.createBitmap(targetSizePx, targetSizePx, Bitmap.Config.ARGB_8888)
            val rawCanvas = Canvas(raw)
            safeDrawable.setBounds(0, 0, targetSizePx, targetSizePx)
            safeDrawable.draw(rawCanvas)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && safeDrawable is AdaptiveIconDrawable) {
                return raw
            }

            val pixels = IntArray(targetSizePx * targetSizePx)
            raw.getPixels(pixels, 0, targetSizePx, 0, 0, targetSizePx, targetSizePx)
            var minX = targetSizePx
            var minY = targetSizePx
            var maxX = -1
            var maxY = -1
            for (y in 0 until targetSizePx) {
                val offset = y * targetSizePx
                for (x in 0 until targetSizePx) {
                    val alpha = (pixels[offset + x] ushr 24) and 0xFF
                    if (alpha > 20) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            if (maxX <= minX || maxY <= minY) return raw

            val contentW = maxX - minX + 1
            val contentH = maxY - minY + 1
            val footprintRatio = max(contentW, contentH).toFloat() / targetSizePx.toFloat()
            if (footprintRatio in 0.78f..0.92f) return raw

            val desiredExtent = targetSizePx * 0.84f
            val scale = desiredExtent / max(contentW, contentH).toFloat()
            val outW = (contentW * scale).toInt().coerceAtLeast(1)
            val outH = (contentH * scale).toInt().coerceAtLeast(1)
            val dstLeft = (targetSizePx - outW) / 2
            val dstTop = (targetSizePx - outH) / 2

            val normalized = Bitmap.createBitmap(targetSizePx, targetSizePx, Bitmap.Config.ARGB_8888)
            val outCanvas = Canvas(normalized)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            outCanvas.drawBitmap(
                raw,
                Rect(minX, minY, min(targetSizePx, maxX + 1), min(targetSizePx, maxY + 1)),
                Rect(dstLeft, dstTop, dstLeft + outW, dstTop + outH),
                paint,
            )
            raw.recycle()
            return normalized
        }
    }
}
