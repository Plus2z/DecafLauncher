package dev.decaf.launcher.core.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import dev.decaf.launcher.core.blur.StackBlurEngine
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctColorEngine
import dev.decaf.launcher.core.theme.HctMood
import dev.decaf.launcher.core.theme.SchemeStyle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class WallpaperRepository(
    private val context: Context,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val wallpaperDir by lazy { File(appContext.filesDir, "wallpapers") }
    private val mutex = Mutex()
    private val configLock = Any()
    private var hydrated = false
    private val pendingConfigTransforms = ArrayList<(WallpaperConfig) -> WallpaperConfig>()

    private val _renderBundle = MutableStateFlow(WallpaperRenderBundle())
    val renderBundle: StateFlow<WallpaperRenderBundle> = _renderBundle.asStateFlow()

    @Volatile
    private var viewportWidth: Int = 1080
    @Volatile
    private var viewportHeight: Int = 2400
    @Volatile
    private var statusBarTopPx: Float = resolveDefaultStatusBarHeightPx(context)
    @Volatile
    private var displayDensity: Float = context.resources.displayMetrics.density.coerceAtLeast(1f)
    @Volatile
    private var isSystemDark: Boolean = isSystemDarkFromContext(context)
    @Volatile
    private var lastBlurFailureElapsedMs: Long = 0L

    init {
        scope.launch(ioDispatcher) {
            val loadedConfig = loadConfig()
            val (initialConfig, shouldPersist) = synchronized(configLock) {
                var merged = loadedConfig
                for (transform in pendingConfigTransforms) {
                    merged = transform(merged)
                }
                val dirty = pendingConfigTransforms.isNotEmpty()
                pendingConfigTransforms.clear()
                hydrated = true
                merged to dirty
            }
            if (shouldPersist) {
                saveConfig(initialConfig)
            }
            val initialPlate = HctColorEngine.computeBottomPlateColor(
                seedArgb = initialConfig.selectedSeedArgb,
                mood = initialConfig.mood,
                isSystemDark = isSystemDark,
            )
            val initialDarkPlate = HctColorEngine.isDarkPlate(initialPlate)
            _renderBundle.value = _renderBundle.value.copy(
                config = initialConfig,
                bottomPlateColor = initialPlate,
                isDarkPlate = initialDarkPlate,
                isLightStatusBarIcons = !initialDarkPlate,
                isLightNavBarIcons = !initialDarkPlate,
                isLightWindowBottomRegion = !initialDarkPlate,
            )
            rebuildRenderBundle(initialConfig, forceRebuildBlur = false)
        }
    }

    private fun ensureWallpaperDir(): File = wallpaperDir.apply {
        if (!exists()) mkdirs()
    }

    fun updateViewportSize(widthPx: Int, heightPx: Int) {
        updateViewportMetrics(widthPx, heightPx, statusBarTopPx, displayDensity)
    }

    fun updateViewportMetrics(
        widthPx: Int,
        heightPx: Int,
        statusBarTop: Float,
        density: Float,
    ) {
        if (widthPx <= 0 || heightPx <= 0) return
        val safeStatusTop = statusBarTop.coerceAtLeast(0f)
        val safeDensity = density.coerceAtLeast(0.5f)
        if (
            widthPx == viewportWidth &&
            heightPx == viewportHeight &&
            kotlin.math.abs(safeStatusTop - statusBarTopPx) < 0.5f &&
            kotlin.math.abs(safeDensity - displayDensity) < 0.01f
        ) {
            return
        }
        viewportWidth = widthPx
        viewportHeight = heightPx
        statusBarTopPx = safeStatusTop
        displayDensity = safeDensity
        if (!synchronized(configLock) { hydrated }) return
        scope.launch(ioDispatcher) {
            rebuildRenderBundle(_renderBundle.value.config, forceRebuildBlur = false)
        }
    }

    fun updateSystemDarkMode(dark: Boolean) {
        if (isSystemDark == dark) return
        isSystemDark = dark
        if (!synchronized(configLock) { hydrated }) return
        val config = _renderBundle.value.config
        if (config.mood == HctMood.FOLLOW_SYSTEM || config.mood == HctMood.EXPRESSIVE_BOLD) {
            scope.launch(ioDispatcher) {
                rebuildRenderBundle(config, forceRebuildBlur = true)
            }
        }
    }

    private fun currentCompositionMetrics(): CompositionMetrics = CompositionMetrics(
        screenWidth = viewportWidth.coerceAtLeast(360),
        screenHeight = viewportHeight.coerceAtLeast(640),
        density = displayDensity,
        statusBarTopPx = statusBarTopPx,
    )

    fun selectProceduralPreset(presetId: String) {
        lastBlurFailureElapsedMs = 0L
        scope.launch(Dispatchers.IO) {
            val current = _renderBundle.value.config.copy(
                proceduralId = presetId,
                customImagePath = null,
                cropZoom = 1f,
                cropOffsetX = 0f,
                cropOffsetY = 0f,
            )
            val source = loadOrGenerateSourceBitmap(current, viewportWidth, viewportHeight)
            val seeds = extractCroppedSeeds(source, current)
            val updated = current.copy(
                candidateSeeds = seeds,
                selectedSeedArgb = seeds.first(),
            )
            saveConfig(updated)
            rebuildRenderBundle(updated, forceRebuildBlur = true, preloadedSource = source)
            maybeSyncSystemWallpaper(updated)
        }
    }

    suspend fun importPickedImage(uri: Uri): Boolean = withContext(ioDispatcher) {
        lastBlurFailureElapsedMs = 0L
        val decoded = decodeSafeUri(uri, viewportWidth, viewportHeight) ?: return@withContext false
        val targetFile = File(ensureWallpaperDir(), "custom_source_v1.png")
        val saved = writeLosslessImage(decoded, targetFile)
        if (!saved) {
            decoded.recycle()
            return@withContext false
        }

        val current = _renderBundle.value.config.copy(
            customImagePath = targetFile.absolutePath,
            cropZoom = 1f,
            cropOffsetX = 0f,
            cropOffsetY = 0f,
        )
        val seeds = extractCroppedSeeds(decoded, current)
        val updated = current.copy(
            candidateSeeds = seeds,
            selectedSeedArgb = seeds.first(),
        )
        saveConfig(updated)
        rebuildRenderBundle(updated, forceRebuildBlur = true, preloadedSource = decoded)
        maybeSyncSystemWallpaper(updated)
        true
    }

    suspend fun importPickedImageAndApplyConfig(
        uri: Uri,
        targetConfig: WallpaperConfig,
    ): Boolean = withContext(ioDispatcher) {
        lastBlurFailureElapsedMs = 0L
        val decoded = decodeSafeUri(uri, viewportWidth, viewportHeight) ?: return@withContext false
        val targetFile = File(ensureWallpaperDir(), "custom_source_v1.png")
        val saved = writeLosslessImage(decoded, targetFile)
        if (!saved) {
            decoded.recycle()
            return@withContext false
        }

        val clamped = WallpaperCropMath.clampCropTransform(
            targetConfig.cropZoom,
            targetConfig.cropOffsetX,
            targetConfig.cropOffsetY,
        )
        val normalizedTarget = targetConfig.copy(
            cropZoom = clamped.zoom,
            cropOffsetX = clamped.offsetX,
            cropOffsetY = clamped.offsetY,
        )
        val seeds = normalizedTarget.candidateSeeds.takeIf { it.isNotEmpty() }
            ?: extractCroppedSeeds(decoded, normalizedTarget)
        val selectedSeed = if (normalizedTarget.selectedSeedArgb in seeds) {
            normalizedTarget.selectedSeedArgb
        } else {
            seeds.firstOrNull() ?: HctColorEngine.DEFAULT_SEED_ARGB
        }

        val finalConfig = normalizedTarget.copy(
            customImagePath = targetFile.absolutePath,
            candidateSeeds = seeds,
            selectedSeedArgb = selectedSeed,
        )
        saveConfig(finalConfig)
        rebuildRenderBundle(finalConfig, forceRebuildBlur = true, preloadedSource = decoded)
        maybeSyncSystemWallpaper(finalConfig)
        true
    }

    private fun extractCroppedSeeds(source: Bitmap?, config: WallpaperConfig): List<Int> {
        if (source == null) return listOf(HctColorEngine.DEFAULT_SEED_ARGB)
        val cropped = WallpaperCompositor.cropPrimaryBitmap(source, config, currentCompositionMetrics())
        val seeds = HctColorEngine.extractSeedColors(
            cropped,
            emphasizeBottomWindowBand = config.mode == WallpaperMode.EDITORIAL_WINDOW,
        )
        if (cropped !== source) {
            cropped.recycle()
        }
        return seeds
    }

    private fun writeLosslessImage(bitmap: Bitmap, targetFile: File): Boolean = runCatching {
        FileOutputStream(targetFile).use { out ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
            } else {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
        true
    }.getOrDefault(false)

    fun updateConfig(transform: (WallpaperConfig) -> WallpaperConfig) {
        val updated = synchronized(configLock) {
            if (!hydrated) {
                pendingConfigTransforms.add(transform)
                val optimistic = transform(_renderBundle.value.config)
                if (optimistic != _renderBundle.value.config) {
                    _renderBundle.value = _renderBundle.value.copy(config = optimistic)
                }
                return
            }
            val next = transform(_renderBundle.value.config)
            if (next == _renderBundle.value.config) return
            next
        }
        lastBlurFailureElapsedMs = 0L
        scope.launch(ioDispatcher) {
            saveConfig(updated)
            rebuildRenderBundle(updated, forceRebuildBlur = true)
            maybeSyncSystemWallpaper(updated)
        }
    }

    suspend fun applyRestoredConfig(config: WallpaperConfig) = withContext(ioDispatcher) {
        val clamped = WallpaperCropMath.clampCropTransform(
            config.cropZoom,
            config.cropOffsetX,
            config.cropOffsetY,
        )
        val validCustomPath = config.customImagePath
            ?.takeIf { it.isNotBlank() && File(it).exists() }
        val clean = config.copy(
            customImagePath = validCustomPath,
            cropZoom = clamped.zoom,
            cropOffsetX = clamped.offsetX,
            cropOffsetY = clamped.offsetY,
        )
        synchronized(configLock) {
            pendingConfigTransforms.clear()
            hydrated = true
        }
        lastBlurFailureElapsedMs = 0L
        saveConfig(clean)
        rebuildRenderBundle(clean, forceRebuildBlur = true)
        maybeSyncSystemWallpaper(clean)
    }

    private suspend fun rebuildRenderBundle(
        config: WallpaperConfig,
        forceRebuildBlur: Boolean,
        preloadedSource: Bitmap? = null,
    ) {
        mutex.withLock {
            val metrics = currentCompositionMetrics()

            if (config.mode == WallpaperMode.SYSTEM_PASS_THROUGH) {
                preloadedSource?.recycle()
                val result = WallpaperCompositor.buildRenderBundle(
                    rawSource = null,
                    config = config,
                    metrics = metrics,
                    isSystemDark = isSystemDark,
                    buildBlur = false,
                )
                _renderBundle.value = result.bundle
                return
            }

            val rawSource = preloadedSource ?: loadOrGenerateSourceBitmap(
                config,
                metrics.screenWidth,
                metrics.screenHeight,
            )
            if (rawSource == null) {
                val plateColor = HctColorEngine.computeBottomPlateColor(
                    seedArgb = config.selectedSeedArgb,
                    mood = config.mood,
                    isSystemDark = isSystemDark,
                )
                val isDarkPlate = HctColorEngine.isDarkPlate(plateColor)
                _renderBundle.value = _renderBundle.value.copy(
                    config = config,
                    bottomPlateColor = plateColor,
                    isDarkPlate = isDarkPlate,
                )
                return
            }

            val shouldBuildBlur = (config.secondaryBlurEnabled || config.fixed64FrostedMaskEnabled) &&
                canAttemptBlurGeneration(forceRebuildBlur)

            val result = WallpaperCompositor.buildRenderBundle(
                rawSource = rawSource,
                config = config,
                metrics = metrics,
                isSystemDark = isSystemDark,
                buildBlur = shouldBuildBlur,
                onBlurError = { lastBlurFailureElapsedMs = SystemClock.elapsedRealtime() },
            )
            if (rawSource !== result.croppedPrimaryBitmap) {
                rawSource.recycle()
            }

            _renderBundle.value = result.bundle
        }
    }

    private fun canAttemptBlurGeneration(force: Boolean): Boolean {
        if (force || lastBlurFailureElapsedMs == 0L) return true
        val elapsed = SystemClock.elapsedRealtime() - lastBlurFailureElapsedMs
        return elapsed >= StackBlurEngine.BLUR_FAILURE_BACKOFF_MS
    }

    private fun loadOrGenerateSourceBitmap(
        config: WallpaperConfig,
        targetW: Int,
        targetH: Int,
    ): Bitmap? {
        val customPath = config.customImagePath
        if (!customPath.isNullOrBlank()) {
            val file = File(customPath)
            if (file.exists()) {
                val decoded = decodeSafeFile(file, targetW, targetH)
                if (decoded != null) return decoded
            }
        }
        return ProceduralWallpapers.render(
            id = config.proceduralId,
            width = targetW.coerceAtMost(1080),
            height = targetH.coerceAtMost(2400),
        )
    }

    private fun imageBitmapToAndroidBitmap(image: ImageBitmap): Bitmap {
        val bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(image.width * image.height)
        image.readPixels(pixels)
        bitmap.setPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        return bitmap
    }

    private fun maybeSyncSystemWallpaper(config: WallpaperConfig) {
        if (!config.syncToSystemWallpaper || config.mode == WallpaperMode.SYSTEM_PASS_THROUGH) return
        val bundle = _renderBundle.value
        val primary = bundle.primaryImage ?: return
        runCatching {
            val metrics = currentCompositionMetrics()
            val primaryBitmap = imageBitmapToAndroidBitmap(primary)
            val fixed64Bitmap = if (config.fixed64FrostedMaskEnabled) {
                bundle.fixed64BlurImage?.let { imageBitmapToAndroidBitmap(it) }
            } else {
                null
            }

            val full = WallpaperCompositor.composeFullScreenBitmap(
                primaryCropped = primaryBitmap,
                config = config,
                plateColor = bundle.bottomPlateColor,
                metrics = metrics,
                fixed64Overlay = fixed64Bitmap,
            )
            primaryBitmap.recycle()
            fixed64Bitmap?.recycle()
            val wm = WallpaperManager.getInstance(context)
            val flags = if (config.syncLockScreen) {
                WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
            } else {
                WallpaperManager.FLAG_SYSTEM
            }
            wm.setBitmap(full, null, true, flags)
            full.recycle()
        }
    }

    private fun decodeSafeUri(uri: Uri, reqW: Int, reqH: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = WallpaperCropMath.computeInSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                reqW,
                reqH,
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }.getOrNull()

    private fun decodeSafeFile(file: File, reqW: Int, reqH: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = WallpaperCropMath.computeInSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                reqW,
                reqH,
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    }.getOrNull()

    private fun saveConfig(config: WallpaperConfig) {
        val json = JSONObject().apply {
            put("mode", config.mode.name)
            put("borderStyle", config.borderStyle.name)
            put("aspectPreset", config.aspectPreset.name)
            put("mood", config.mood.name)
            put("schemeStyle", config.schemeStyle.name)
            put("fixed64FrostedMaskEnabled", config.fixed64FrostedMaskEnabled)
            put("secondaryBlurEnabled", config.secondaryBlurEnabled)
            put("proceduralId", config.proceduralId)
            put("customImagePath", config.customImagePath ?: "")
            put("selectedSeedArgb", config.selectedSeedArgb)
            put("candidateSeeds", JSONArray(config.candidateSeeds))
            put("syncToSystemWallpaper", config.syncToSystemWallpaper)
            put("syncLockScreen", config.syncLockScreen)
            put("clockDialShape", config.clockDialShape.name)
            put("cropZoom", config.cropZoom.toDouble())
            put("cropOffsetX", config.cropOffsetX.toDouble())
            put("cropOffsetY", config.cropOffsetY.toDouble())
        }
        prefs.edit().putString(KEY_WALLPAPER_CONFIG, json.toString()).apply()
    }

    private fun loadConfig(): WallpaperConfig {
        val raw = prefs.getString(KEY_WALLPAPER_CONFIG, null) ?: return WallpaperConfig()
        return runCatching {
            val json = JSONObject(raw)
            val seedsJson = json.optJSONArray("candidateSeeds")
            val seeds = if (seedsJson != null && seedsJson.length() > 0) {
                List(seedsJson.length()) { idx -> seedsJson.getInt(idx) }
            } else {
                listOf(HctColorEngine.DEFAULT_SEED_ARGB)
            }
            val clampedCrop = WallpaperCropMath.clampCropTransform(
                zoom = json.optDouble("cropZoom", 1.0).toFloat(),
                offsetX = json.optDouble("cropOffsetX", 0.0).toFloat(),
                offsetY = json.optDouble("cropOffsetY", 0.0).toFloat(),
            )
            WallpaperConfig(
                mode = enumValueOrDefault(json.optString("mode"), WallpaperMode.EDITORIAL_WINDOW),
                borderStyle = enumValueOrDefault(json.optString("borderStyle"), WindowBorderStyle.EDGE_TO_EDGE),
                aspectPreset = enumValueOrDefault(json.optString("aspectPreset"), WindowAspectPreset.AUTO_36_PERCENT),
                mood = enumValueOrDefault(json.optString("mood"), HctMood.LIGHT_PAPER),
                schemeStyle = enumValueOrDefault(json.optString("schemeStyle"), SchemeStyle.TONAL_SPOT),
                fixed64FrostedMaskEnabled = json.optBoolean("fixed64FrostedMaskEnabled", false),
                secondaryBlurEnabled = json.optBoolean("secondaryBlurEnabled", true),
                proceduralId = json.optString("proceduralId", "morning_mist"),
                customImagePath = json.optString("customImagePath").takeIf { it.isNotBlank() },
                selectedSeedArgb = json.optInt("selectedSeedArgb", HctColorEngine.DEFAULT_SEED_ARGB),
                candidateSeeds = seeds,
                syncToSystemWallpaper = json.optBoolean("syncToSystemWallpaper", true),
                syncLockScreen = json.optBoolean("syncLockScreen", false),
                clockDialShape = enumValueOrDefault(
                    json.optString("clockDialShape"),
                    ExpressiveIconShape.COOKIE_9,
                ),
                cropZoom = clampedCrop.zoom,
                cropOffsetX = clampedCrop.offsetX,
                cropOffsetY = clampedCrop.offsetY,
            )
        }.getOrDefault(WallpaperConfig())
    }

    private inline fun <reified T : Enum<T>> enumValueOrDefault(name: String, default: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(default)

    companion object {
        private const val PREFS_NAME = "decaf_wallpaper_prefs"
        private const val KEY_WALLPAPER_CONFIG = "wallpaper_config_v1"

        private fun isSystemDarkFromContext(context: Context): Boolean =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        private fun resolveDefaultStatusBarHeightPx(context: Context): Float {
            val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            return if (resId > 0) context.resources.getDimensionPixelSize(resId).toFloat() else 0f
        }
    }
}
