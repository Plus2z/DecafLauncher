package dev.decaf.launcher.core.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.graphics.asImageBitmap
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
            val plateColor = HctColorEngine.computeBottomPlateColor(
                initialConfig.selectedSeedArgb,
                initialConfig.mood,
            )
            _renderBundle.value = _renderBundle.value.copy(
                config = initialConfig,
                bottomPlateColor = plateColor,
                isDarkPlate = HctColorEngine.isDarkPlate(plateColor),
            )
            rebuildRenderBundle(initialConfig, forceRebuildBlur = false)
        }
    }

    private fun ensureWallpaperDir(): File = wallpaperDir.apply {
        if (!exists()) mkdirs()
    }

    fun updateViewportSize(widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        if (widthPx == viewportWidth && heightPx == viewportHeight) return
        viewportWidth = widthPx
        viewportHeight = heightPx
        if (!synchronized(configLock) { hydrated }) return
        scope.launch(ioDispatcher) {
            rebuildRenderBundle(_renderBundle.value.config, forceRebuildBlur = false)
        }
    }

    fun selectProceduralPreset(presetId: String) {
        lastBlurFailureElapsedMs = 0L
        scope.launch(Dispatchers.IO) {
            val current = _renderBundle.value.config.copy(
                proceduralId = presetId,
                customImagePath = null,
            )
            val source = loadOrGenerateSourceBitmap(current, viewportWidth, viewportHeight)
            val seeds = source?.let {
                HctColorEngine.extractSeedColors(
                    it,
                    emphasizeBottomWindowBand = current.mode == WallpaperMode.EDITORIAL_WINDOW,
                )
            } ?: listOf(HctColorEngine.DEFAULT_SEED_ARGB)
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
        )
        val seeds = HctColorEngine.extractSeedColors(
            decoded,
            emphasizeBottomWindowBand = current.mode == WallpaperMode.EDITORIAL_WINDOW,
        )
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

        val seeds = targetConfig.candidateSeeds.takeIf { it.isNotEmpty() }
            ?: HctColorEngine.extractSeedColors(
                decoded,
                emphasizeBottomWindowBand = targetConfig.mode == WallpaperMode.EDITORIAL_WINDOW,
            )
        val selectedSeed = if (targetConfig.selectedSeedArgb in seeds) {
            targetConfig.selectedSeedArgb
        } else {
            seeds.firstOrNull() ?: HctColorEngine.DEFAULT_SEED_ARGB
        }

        val finalConfig = targetConfig.copy(
            customImagePath = targetFile.absolutePath,
            candidateSeeds = seeds,
            selectedSeedArgb = selectedSeed,
        )
        saveConfig(finalConfig)
        rebuildRenderBundle(finalConfig, forceRebuildBlur = true, preloadedSource = decoded)
        maybeSyncSystemWallpaper(finalConfig)
        true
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

    private suspend fun rebuildRenderBundle(
        config: WallpaperConfig,
        forceRebuildBlur: Boolean,
        preloadedSource: Bitmap? = null,
    ) = mutex.withLock {
        val w = viewportWidth.coerceAtLeast(360)
        val h = viewportHeight.coerceAtLeast(640)

        val plateColor = HctColorEngine.computeBottomPlateColor(
            config.selectedSeedArgb,
            config.mood,
        )
        val isDarkPlate = HctColorEngine.isDarkPlate(plateColor)

        if (config.mode == WallpaperMode.SYSTEM_PASS_THROUGH) {
            preloadedSource?.recycle()
            _renderBundle.value = WallpaperRenderBundle(
                config = config,
                primaryImage = null,
                fullBlurImage = null,
                fixed64BlurImage = null,
                top36ComplementImage = null,
                bottomPlateColor = plateColor,
                isDarkPlate = isDarkPlate,
                isLightStatusBarIcons = !isDarkPlate,
                isLightNavBarIcons = !isDarkPlate,
            )
            return
        }

        val rawSource = preloadedSource ?: loadOrGenerateSourceBitmap(config, w, h)
        if (rawSource == null) {
            _renderBundle.value = _renderBundle.value.copy(
                config = config,
                bottomPlateColor = plateColor,
                isDarkPlate = isDarkPlate,
            )
            return
        }

        val targetCropH = when (config.mode) {
            WallpaperMode.EDITORIAL_WINDOW ->
                WallpaperCropMath.computeWindowHeight(w, h, config.aspectPreset)
            WallpaperMode.PORTRAIT_FULL_SCREEN -> h
            WallpaperMode.SYSTEM_PASS_THROUGH -> h
        }
        val cropRect = WallpaperCropMath.computeCenterCropRect(
            rawSource.width,
            rawSource.height,
            w,
            targetCropH,
        )
        val croppedPrimary = Bitmap.createBitmap(
            rawSource,
            cropRect.left,
            cropRect.top,
            cropRect.width,
            cropRect.height,
        )
        if (rawSource !== croppedPrimary) {
            rawSource.recycle()
        }

        val topContrast = HctColorEngine.analyzeRegionContrast(
            croppedPrimary,
            startFraction = 0f,
            endFraction = if (config.mode == WallpaperMode.EDITORIAL_WINDOW) 0.25f else 0.08f,
        )
        val bottomContrast = if (config.mode == WallpaperMode.EDITORIAL_WINDOW) {
            HctColorEngine.evaluatePixelArrayContrast(intArrayOf(plateColor))
        } else {

            HctColorEngine.evaluatePixelArrayContrast(intArrayOf(plateColor))
        }

        var fullBlurBmp: Bitmap? = null
        var fixed64Bmp: Bitmap? = null
        var top36Bmp: Bitmap? = null

        val shouldBuildBlur = (config.secondaryBlurEnabled || config.fixed64FrostedMaskEnabled) &&
            canAttemptBlurGeneration(forceRebuildBlur)

        if (shouldBuildBlur) {
            runCatching {
                val compositedForBlur = buildFullScreenComposition(
                    primaryCropped = croppedPrimary,
                    mode = config.mode,
                    plateColor = plateColor,
                    screenWidth = w,
                    screenHeight = h,
                    windowHeight = targetCropH,
                )
                val generatedBlur = StackBlurEngine.generateBlurredBitmap(
                    source = compositedForBlur,
                    screenWidth = w,
                    screenHeight = h,
                    tintColor = plateColor,
                )
                compositedForBlur.recycle()

                fullBlurBmp = generatedBlur
                if (config.fixed64FrostedMaskEnabled) {
                    val (bottom64, comp36) = StackBlurEngine.buildSplitFrostedBitmaps(generatedBlur)
                    fixed64Bmp = bottom64
                    top36Bmp = comp36
                }
            }.onFailure {
                lastBlurFailureElapsedMs = SystemClock.elapsedRealtime()
            }
        }

        _renderBundle.value = WallpaperRenderBundle(
            config = config,
            primaryImage = croppedPrimary.asImageBitmap(),
            fullBlurImage = fullBlurBmp?.asImageBitmap(),
            fixed64BlurImage = fixed64Bmp?.asImageBitmap(),
            top36ComplementImage = top36Bmp?.asImageBitmap(),
            bottomPlateColor = plateColor,
            isDarkPlate = isDarkPlate,
            isLightStatusBarIcons = !topContrast.preferLightForeground,
            isLightNavBarIcons = !bottomContrast.preferLightForeground,
        )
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

    private fun buildFullScreenComposition(
        primaryCropped: Bitmap,
        mode: WallpaperMode,
        plateColor: Int,
        screenWidth: Int,
        screenHeight: Int,
        windowHeight: Int,
    ): Bitmap {
        val out = Bitmap.createBitmap(screenWidth, screenHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        when (mode) {
            WallpaperMode.EDITORIAL_WINDOW -> {
                canvas.drawColor(plateColor or (0xFF shl 24))
                canvas.drawBitmap(
                    primaryCropped,
                    Rect(0, 0, primaryCropped.width, primaryCropped.height),
                    Rect(0, 0, screenWidth, windowHeight),
                    paint,
                )
            }
            WallpaperMode.PORTRAIT_FULL_SCREEN,
            WallpaperMode.SYSTEM_PASS_THROUGH -> {
                canvas.drawBitmap(
                    primaryCropped,
                    Rect(0, 0, primaryCropped.width, primaryCropped.height),
                    Rect(0, 0, screenWidth, screenHeight),
                    paint,
                )
                val transparentTint = plateColor and 0x00FFFFFF
                val opaqueTint = plateColor or (0xFF shl 24)
                val gradientPaint = Paint().apply {
                    shader = LinearGradient(
                        0f,
                        screenHeight * 0.36f,
                        0f,
                        screenHeight * 0.72f,
                        transparentTint,
                        opaqueTint,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(
                    0f,
                    screenHeight * 0.36f,
                    screenWidth.toFloat(),
                    screenHeight.toFloat(),
                    gradientPaint,
                )
            }
        }
        return out
    }

    private fun maybeSyncSystemWallpaper(config: WallpaperConfig) {
        if (!config.syncToSystemWallpaper || config.mode == WallpaperMode.SYSTEM_PASS_THROUGH) return
        val bundle = _renderBundle.value
        val primary = bundle.primaryImage ?: return
        runCatching {
            val w = viewportWidth.coerceAtLeast(360)
            val h = viewportHeight.coerceAtLeast(640)
            val windowH = if (config.mode == WallpaperMode.EDITORIAL_WINDOW) {
                WallpaperCropMath.computeWindowHeight(w, h, config.aspectPreset)
            } else {
                h
            }
            val androidBitmap = Bitmap.createBitmap(primary.width, primary.height, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(primary.width * primary.height)
            primary.readPixels(pixels)
            androidBitmap.setPixels(pixels, 0, primary.width, 0, 0, primary.width, primary.height)

            val full = buildFullScreenComposition(
                primaryCropped = androidBitmap,
                mode = config.mode,
                plateColor = bundle.bottomPlateColor,
                screenWidth = w,
                screenHeight = h,
                windowHeight = windowH,
            )
            androidBitmap.recycle()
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
            )
        }.getOrDefault(WallpaperConfig())
    }

    private inline fun <reified T : Enum<T>> enumValueOrDefault(name: String, default: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(default)

    companion object {
        private const val PREFS_NAME = "decaf_wallpaper_prefs"
        private const val KEY_WALLPAPER_CONFIG = "wallpaper_config_v1"
    }
}
