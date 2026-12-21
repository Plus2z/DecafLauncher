package dev.decaf.launcher.ui.customizer

import androidx.compose.runtime.Immutable
import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctMood
import dev.decaf.launcher.core.theme.SchemeStyle
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import dev.decaf.launcher.core.wallpaper.WallpaperConfig
import dev.decaf.launcher.core.wallpaper.WallpaperCropMath
import dev.decaf.launcher.core.wallpaper.WallpaperMode
import dev.decaf.launcher.core.wallpaper.WindowAspectPreset
import dev.decaf.launcher.core.wallpaper.WindowBorderStyle
import kotlin.math.abs

enum class WallpaperSyncTarget(val label: String) {
    DO_NOT_SYNC("不同步"),
    HOME_ONLY("仅主屏"),
    HOME_AND_LOCK("主屏与锁屏"),
}

enum class IconScaleTier(val label: String, val scale: Float) {
    SMALL("小 0.85×", 0.85f),
    STANDARD("标准 1.00×", 1.00f),
    LARGE("大 1.15×", 1.15f),
    ;

    companion object {
        fun fromScale(scale: Float): IconScaleTier = entries.minBy { abs(it.scale - scale) }
    }
}

@Immutable
data class CustomizerSnapshot(
    val wallpaperConfig: WallpaperConfig,
    val launcherPreferences: LauncherPreferences,
    val iconPackPackage: String? = null,
    val syncTarget: WallpaperSyncTarget = when {
        !wallpaperConfig.syncToSystemWallpaper -> WallpaperSyncTarget.DO_NOT_SYNC
        wallpaperConfig.syncLockScreen -> WallpaperSyncTarget.HOME_AND_LOCK
        else -> WallpaperSyncTarget.HOME_ONLY
    },
    val pendingPickedImageUri: String? = null,
    val useDrawerMode: Boolean = false,
)

@Immutable
data class CustomizerDirtyDiff(
    val wallpaperSourceDirty: Boolean,
    val modeDirty: Boolean,
    val borderStyleDirty: Boolean,
    val aspectPresetDirty: Boolean,
    val cropDirty: Boolean,
    val seedColorDirty: Boolean,
    val moodDirty: Boolean,
    val schemeStyleDirty: Boolean,
    val fixed64BlurDirty: Boolean,
    val secondaryBlurDirty: Boolean,
    val syncTargetDirty: Boolean,
    val clockStyleDirty: Boolean,
    val clockDialShapeDirty: Boolean,
    val clockPositionDirty: Boolean = false,
    val iconScaleDirty: Boolean,
    val iconShapeDirty: Boolean,
    val hideLabelsDirty: Boolean,
    val iconPackDirty: Boolean,
    val useDrawerModeDirty: Boolean = false,
    val gridPresetDirty: Boolean = false,
) {
    val iconPrefsDirty: Boolean
        get() = iconScaleDirty || iconShapeDirty || hideLabelsDirty || gridPresetDirty

    val anyWallpaperDirty: Boolean
        get() = wallpaperSourceDirty ||
            modeDirty ||
            borderStyleDirty ||
            aspectPresetDirty ||
            cropDirty ||
            seedColorDirty ||
            moodDirty ||
            schemeStyleDirty ||
            fixed64BlurDirty ||
            secondaryBlurDirty ||
            syncTargetDirty ||
            clockDialShapeDirty

    val anyLauncherPrefsDirty: Boolean
        get() = clockStyleDirty || clockPositionDirty || iconPrefsDirty

    val hasAnyChanges: Boolean
        get() = anyWallpaperDirty || anyLauncherPrefsDirty || iconPackDirty || useDrawerModeDirty
}

@Immutable
data class CustomizerCommitResult(
    val diff: CustomizerDirtyDiff,
    val committedSnapshot: CustomizerSnapshot,
    val nextState: CustomizerDraftState,
)

@Immutable
data class CustomizerDraftState(
    val initial: CustomizerSnapshot,
    val draft: CustomizerSnapshot = initial,
) {
    val dirtyDiff: CustomizerDirtyDiff
        get() = computeDirtyDiff(initial, draft)

    val hasUnsavedChanges: Boolean
        get() = dirtyDiff.hasAnyChanges

    fun updateWallpaper(transform: (WallpaperConfig) -> WallpaperConfig): CustomizerDraftState {
        val nextConfig = transform(draft.wallpaperConfig)
        return copy(draft = draft.copy(wallpaperConfig = nextConfig))
    }

    fun selectProceduralPreset(
        presetId: String,
        extractedSeeds: List<Int>? = null,
    ): CustomizerDraftState {
        val seeds = extractedSeeds?.takeIf { it.isNotEmpty() } ?: draft.wallpaperConfig.candidateSeeds
        val selectedSeed = if (extractedSeeds != null && extractedSeeds.isNotEmpty()) {
            extractedSeeds.first()
        } else {
            draft.wallpaperConfig.selectedSeedArgb
        }
        return copy(
            draft = draft.copy(
                pendingPickedImageUri = null,
                wallpaperConfig = draft.wallpaperConfig.copy(
                    proceduralId = presetId,
                    customImagePath = null,
                    candidateSeeds = seeds,
                    selectedSeedArgb = selectedSeed,
                    cropZoom = 1f,
                    cropOffsetX = 0f,
                    cropOffsetY = 0f,
                ),
            ),
        )
    }

    fun stagePickedImage(
        uriString: String,
        extractedSeeds: List<Int>? = null,
    ): CustomizerDraftState {
        val seeds = extractedSeeds?.takeIf { it.isNotEmpty() } ?: draft.wallpaperConfig.candidateSeeds
        val selectedSeed = if (extractedSeeds != null && extractedSeeds.isNotEmpty()) {
            extractedSeeds.first()
        } else {
            draft.wallpaperConfig.selectedSeedArgb
        }
        return copy(
            draft = draft.copy(
                pendingPickedImageUri = uriString,
                wallpaperConfig = draft.wallpaperConfig.copy(
                    candidateSeeds = seeds,
                    selectedSeedArgb = selectedSeed,
                    cropZoom = 1f,
                    cropOffsetX = 0f,
                    cropOffsetY = 0f,
                ),
            ),
        )
    }

    fun setWallpaperMode(mode: WallpaperMode): CustomizerDraftState =
        updateWallpaper {
            val clamped = WallpaperCropMath.clampCropTransform(it.cropZoom, it.cropOffsetX, it.cropOffsetY)
            it.copy(
                mode = mode,
                cropZoom = clamped.zoom,
                cropOffsetX = clamped.offsetX,
                cropOffsetY = clamped.offsetY,
            )
        }

    fun setBorderStyle(borderStyle: WindowBorderStyle): CustomizerDraftState =
        updateWallpaper { it.copy(borderStyle = borderStyle) }

    fun setAspectPreset(aspectPreset: WindowAspectPreset): CustomizerDraftState =
        updateWallpaper {
            val clamped = WallpaperCropMath.clampCropTransform(it.cropZoom, it.cropOffsetX, it.cropOffsetY)
            it.copy(
                aspectPreset = aspectPreset,
                cropZoom = clamped.zoom,
                cropOffsetX = clamped.offsetX,
                cropOffsetY = clamped.offsetY,
            )
        }

    fun setCropTransform(
        zoom: Float,
        offsetX: Float,
        offsetY: Float,
    ): CustomizerDraftState = updateWallpaper {
        val clamped = WallpaperCropMath.clampCropTransform(zoom, offsetX, offsetY)
        it.copy(
            cropZoom = clamped.zoom,
            cropOffsetX = clamped.offsetX,
            cropOffsetY = clamped.offsetY,
        )
    }

    fun resetCrop(): CustomizerDraftState = updateWallpaper {
        it.copy(
            cropZoom = 1f,
            cropOffsetX = 0f,
            cropOffsetY = 0f,
        )
    }

    fun updateExtractedSeeds(seeds: List<Int>): CustomizerDraftState {
        if (seeds.isEmpty()) return this
        return updateWallpaper {
            it.copy(
                candidateSeeds = seeds,
                selectedSeedArgb = seeds.first(),
            )
        }
    }

    fun selectSeedColor(seedArgb: Int): CustomizerDraftState =
        updateWallpaper { it.copy(selectedSeedArgb = seedArgb) }

    fun setMood(mood: HctMood): CustomizerDraftState =
        updateWallpaper { it.copy(mood = mood) }

    fun setSchemeStyle(schemeStyle: SchemeStyle): CustomizerDraftState =
        updateWallpaper { it.copy(schemeStyle = schemeStyle) }

    fun setFixed64FrostedMask(enabled: Boolean): CustomizerDraftState =
        updateWallpaper { it.copy(fixed64FrostedMaskEnabled = enabled) }

    fun setSecondaryBlur(enabled: Boolean): CustomizerDraftState =
        updateWallpaper { it.copy(secondaryBlurEnabled = enabled) }

    fun setClockDialShape(shape: ExpressiveIconShape): CustomizerDraftState =
        updateWallpaper { it.copy(clockDialShape = shape) }

    fun setSyncTarget(target: WallpaperSyncTarget): CustomizerDraftState {
        val syncSystem = target != WallpaperSyncTarget.DO_NOT_SYNC
        val syncLock = target == WallpaperSyncTarget.HOME_AND_LOCK
        return copy(
            draft = draft.copy(
                syncTarget = target,
                wallpaperConfig = draft.wallpaperConfig.copy(
                    syncToSystemWallpaper = syncSystem,
                    syncLockScreen = syncLock,
                ),
            ),
        )
    }

    fun updatePreferences(transform: (LauncherPreferences) -> LauncherPreferences): CustomizerDraftState {
        val nextPrefs = transform(draft.launcherPreferences)
        return copy(draft = draft.copy(launcherPreferences = nextPrefs))
    }

    fun setClockStyle(style: ClockStyleId): CustomizerDraftState =
        updatePreferences { prefs ->
            if (prefs.clockStyle != style) {
                prefs.copy(
                    clockStyle = style,
                    clockOffsetX = 0f,
                    clockOffsetY = 0f,
                )
            } else {
                prefs
            }
        }

    fun setClockOffset(offsetX: Float, offsetY: Float): CustomizerDraftState =
        updatePreferences { prefs ->
            val safeX = if (offsetX.isFinite()) offsetX.coerceIn(-1f, 1f) else 0f
            val safeY = if (offsetY.isFinite()) offsetY.coerceIn(-1f, 1f) else 0f
            prefs.copy(
                clockOffsetX = safeX,
                clockOffsetY = safeY,
            )
        }

    fun resetClockOffset(): CustomizerDraftState =
        updatePreferences { prefs ->
            prefs.copy(clockOffsetX = 0f, clockOffsetY = 0f)
        }

    fun setIconScale(scale: Float): CustomizerDraftState =
        updatePreferences { it.copy(iconScale = scale.coerceIn(0.8f, 1.2f)) }

    fun setIconShape(shape: ExpressiveIconShape): CustomizerDraftState =
        updatePreferences { it.copy(iconShape = shape) }

    fun setHideLabels(hide: Boolean): CustomizerDraftState =
        updatePreferences { it.copy(hideLabels = hide) }

    fun setUseDrawerMode(useDrawerMode: Boolean): CustomizerDraftState =
        copy(draft = draft.copy(useDrawerMode = useDrawerMode))

    fun setGridPreset(preset: DesktopGridPreset): CustomizerDraftState =
        updatePreferences { it.withActiveGridPreset(draft.useDrawerMode, preset) }

    fun selectIconPack(packageName: String?): CustomizerDraftState =
        copy(draft = draft.copy(iconPackPackage = packageName))

    fun rollback(): CustomizerDraftState = copy(draft = initial)

    fun commit(): CustomizerCommitResult {
        val diff = computeDirtyDiff(initial, draft)
        val committed = draft.copy(pendingPickedImageUri = null)
        return CustomizerCommitResult(
            diff = diff,
            committedSnapshot = draft,
            nextState = CustomizerDraftState(initial = committed, draft = committed),
        )
    }

    companion object {
        fun computeDirtyDiff(
            initial: CustomizerSnapshot,
            draft: CustomizerSnapshot,
        ): CustomizerDirtyDiff {
            val w0 = initial.wallpaperConfig
            val w1 = draft.wallpaperConfig
            val p0 = initial.launcherPreferences
            val p1 = draft.launcherPreferences

            val sourceDirty = draft.pendingPickedImageUri != initial.pendingPickedImageUri ||
                w1.customImagePath != w0.customImagePath ||
                (w1.customImagePath == null && draft.pendingPickedImageUri == null && w1.proceduralId != w0.proceduralId)

            return CustomizerDirtyDiff(
                wallpaperSourceDirty = sourceDirty,
                modeDirty = w1.mode != w0.mode,
                borderStyleDirty = w1.borderStyle != w0.borderStyle,
                aspectPresetDirty = w1.aspectPreset != w0.aspectPreset,
                cropDirty = abs(w1.cropZoom - w0.cropZoom) > 0.001f ||
                    abs(w1.cropOffsetX - w0.cropOffsetX) > 0.001f ||
                    abs(w1.cropOffsetY - w0.cropOffsetY) > 0.001f,
                seedColorDirty = w1.selectedSeedArgb != w0.selectedSeedArgb,
                moodDirty = w1.mood != w0.mood,
                schemeStyleDirty = w1.schemeStyle != w0.schemeStyle,
                fixed64BlurDirty = w1.fixed64FrostedMaskEnabled != w0.fixed64FrostedMaskEnabled,
                secondaryBlurDirty = w1.secondaryBlurEnabled != w0.secondaryBlurEnabled,
                syncTargetDirty = draft.syncTarget != initial.syncTarget ||
                    w1.syncToSystemWallpaper != w0.syncToSystemWallpaper ||
                    w1.syncLockScreen != w0.syncLockScreen,
                clockStyleDirty = p1.clockStyle != p0.clockStyle,
                clockDialShapeDirty = w1.clockDialShape != w0.clockDialShape,
                clockPositionDirty = abs(p1.clockOffsetX - p0.clockOffsetX) > 0.001f ||
                    abs(p1.clockOffsetY - p0.clockOffsetY) > 0.001f,
                iconScaleDirty = abs(p1.iconScale - p0.iconScale) > 0.001f,
                iconShapeDirty = p1.iconShape != p0.iconShape,
                hideLabelsDirty = p1.hideLabels != p0.hideLabels,
                iconPackDirty = draft.iconPackPackage != initial.iconPackPackage,
                useDrawerModeDirty = draft.useDrawerMode != initial.useDrawerMode,
                gridPresetDirty = p1.minimalGridPreset != p0.minimalGridPreset ||
                    p1.drawerGridPreset != p0.drawerGridPreset,
            )
        }
    }
}

object SwatchPagination {
    const val PAGE_SIZE: Int = 5

    fun pageCount(totalCount: Int, pageSize: Int = PAGE_SIZE): Int {
        if (totalCount <= 0 || pageSize <= 0) return 1
        return (totalCount + pageSize - 1) / pageSize
    }

    fun clampPage(page: Int, totalCount: Int, pageSize: Int = PAGE_SIZE): Int {
        val count = pageCount(totalCount, pageSize)
        return page.coerceIn(0, count - 1)
    }

    fun slice(seeds: List<Int>, page: Int, pageSize: Int = PAGE_SIZE): List<Int> {
        if (seeds.isEmpty() || pageSize <= 0) return emptyList()
        val safePage = clampPage(page, seeds.size, pageSize)
        val from = safePage * pageSize
        val to = minOf(seeds.size, from + pageSize)
        return seeds.subList(from, to)
    }

    fun nextPage(currentPage: Int, totalCount: Int, pageSize: Int = PAGE_SIZE): Int {
        val count = pageCount(totalCount, pageSize)
        return if (count <= 1) 0 else (currentPage + 1) % count
    }
}
