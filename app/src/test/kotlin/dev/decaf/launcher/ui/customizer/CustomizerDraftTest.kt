package dev.decaf.launcher.ui.customizer

import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctMood
import dev.decaf.launcher.core.theme.SchemeStyle
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import dev.decaf.launcher.core.wallpaper.WallpaperConfig
import dev.decaf.launcher.core.wallpaper.WallpaperMode
import dev.decaf.launcher.core.wallpaper.WindowAspectPreset
import dev.decaf.launcher.core.wallpaper.WindowBorderStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomizerDraftTest {

    private fun baseSnapshot(): CustomizerSnapshot = CustomizerSnapshot(
        wallpaperConfig = WallpaperConfig(
            mode = WallpaperMode.EDITORIAL_WINDOW,
            borderStyle = WindowBorderStyle.EDGE_TO_EDGE,
            aspectPreset = WindowAspectPreset.AUTO_36_PERCENT,
            mood = HctMood.LIGHT_PAPER,
            schemeStyle = SchemeStyle.TONAL_SPOT,
            fixed64FrostedMaskEnabled = false,
            secondaryBlurEnabled = true,
            proceduralId = "morning_mist",
            customImagePath = null,
            selectedSeedArgb = 0xFF4F6F62.toInt(),
            candidateSeeds = listOf(0xFF4F6F62.toInt(), 0xFF8C4A32.toInt(), 0xFF234257.toInt()),
            syncToSystemWallpaper = true,
            clockDialShape = ExpressiveIconShape.COOKIE_9,
        ),
        launcherPreferences = LauncherPreferences(
            hideLabels = false,
            preferStandardMotion = false,
            clockStyle = ClockStyleId.HORIZON_PILL,
            iconShape = ExpressiveIconShape.CIRCLE,
            iconScale = 1.0f,
        ),
        iconPackPackage = null,
    )

    @Test
    fun `initial draft has no dirty flags`() {
        val state = CustomizerDraftState(initial = baseSnapshot())
        assertFalse(state.hasUnsavedChanges)
        val diff = state.dirtyDiff
        assertFalse(diff.hasAnyChanges)
        assertFalse(diff.anyWallpaperDirty)
        assertFalse(diff.anyLauncherPrefsDirty)
        assertFalse(diff.iconPackDirty)
    }

    @Test
    fun `each wallpaper and blur and clock field sets its exact dirty flag`() {
        var state = CustomizerDraftState(initial = baseSnapshot())

        state = state.selectProceduralPreset("terracotta_dune", listOf(0xFFD99A6C.toInt()))
        assertTrue(state.dirtyDiff.wallpaperSourceDirty)
        assertTrue(state.dirtyDiff.seedColorDirty)
        assertTrue(state.dirtyDiff.anyWallpaperDirty)
        assertFalse(state.dirtyDiff.anyLauncherPrefsDirty)

        state = state.setWallpaperMode(WallpaperMode.PORTRAIT_FULL_SCREEN)
        assertTrue(state.dirtyDiff.modeDirty)

        state = state.setBorderStyle(WindowBorderStyle.FRAMED_GALLERY)
        assertTrue(state.dirtyDiff.borderStyleDirty)

        state = state.setAspectPreset(WindowAspectPreset.RATIO_3_2)
        assertTrue(state.dirtyDiff.aspectPresetDirty)

        state = state.setMood(HctMood.DARK_INK)
        assertTrue(state.dirtyDiff.moodDirty)

        state = state.setSchemeStyle(SchemeStyle.VIBRANT)
        assertTrue(state.dirtyDiff.schemeStyleDirty)

        state = state.setFixed64FrostedMask(true)
        assertTrue(state.dirtyDiff.fixed64BlurDirty)

        state = state.setSecondaryBlur(false)
        assertTrue(state.dirtyDiff.secondaryBlurDirty)

        state = state.setSyncTarget(WallpaperSyncTarget.HOME_ONLY)
        assertFalse(state.dirtyDiff.syncTargetDirty)
        assertTrue(state.draft.wallpaperConfig.syncToSystemWallpaper)
        assertFalse(state.draft.wallpaperConfig.syncLockScreen)

        state = state.setSyncTarget(WallpaperSyncTarget.HOME_AND_LOCK)
        assertTrue(state.dirtyDiff.syncTargetDirty)
        assertTrue(state.draft.wallpaperConfig.syncToSystemWallpaper)
        assertTrue(state.draft.wallpaperConfig.syncLockScreen)

        state = state.setClockStyle(ClockStyleId.SHAPE_DIAL)
        assertTrue(state.dirtyDiff.clockStyleDirty)
        assertTrue(state.dirtyDiff.anyLauncherPrefsDirty)

        state = state.setClockDialShape(ExpressiveIconShape.CLOVER_4)
        assertTrue(state.dirtyDiff.clockDialShapeDirty)
    }

    @Test
    fun `icon prefs and third party pack dirty flags track accurately`() {
        var state = CustomizerDraftState(initial = baseSnapshot())

        state = state.setIconScale(1.15f)
        assertTrue(state.dirtyDiff.iconScaleDirty)
        assertTrue(state.dirtyDiff.iconPrefsDirty)
        assertTrue(state.dirtyDiff.anyLauncherPrefsDirty)
        assertFalse(state.dirtyDiff.anyWallpaperDirty)

        state = state.setIconShape(ExpressiveIconShape.SOFT_BURST)
        assertTrue(state.dirtyDiff.iconShapeDirty)

        state = state.setHideLabels(true)
        assertTrue(state.dirtyDiff.hideLabelsDirty)

        state = state.setGridPreset(DesktopGridPreset.GRID_4X6)
        assertTrue(state.dirtyDiff.gridPresetDirty)
        assertEquals(DesktopGridPreset.GRID_4X6, state.draft.launcherPreferences.minimalGridPreset)
        assertEquals(DesktopGridPreset.GRID_4X5, state.draft.launcherPreferences.drawerGridPreset)

        state = state.setUseDrawerMode(true)
        assertTrue(state.dirtyDiff.useDrawerModeDirty)
        state = state.setGridPreset(DesktopGridPreset.GRID_4X7)
        assertEquals(DesktopGridPreset.GRID_4X7, state.draft.launcherPreferences.drawerGridPreset)
        assertEquals(DesktopGridPreset.GRID_4X6, state.draft.launcherPreferences.minimalGridPreset)

        state = state.selectIconPack("com.example.minimal.icons")
        assertTrue(state.dirtyDiff.iconPackDirty)
        assertTrue(state.hasUnsavedChanges)
    }

    @Test
    fun `reverting single edit clears dirty flag`() {
        val state = CustomizerDraftState(initial = baseSnapshot())
            .setClockStyle(ClockStyleId.SCULPTURAL_DUO_TONE)
            .setClockStyle(ClockStyleId.HORIZON_PILL)

        assertFalse(state.dirtyDiff.clockStyleDirty)
        assertFalse(state.hasUnsavedChanges)
    }

    @Test
    fun `rollback discards all uncommitted changes including picked image URI`() {
        val initial = baseSnapshot()
        val edited = CustomizerDraftState(initial = initial)
            .stagePickedImage("content://media/external/images/media/42", listOf(0xFF123456.toInt()))
            .setWallpaperMode(WallpaperMode.SYSTEM_PASS_THROUGH)
            .setMood(HctMood.EXPRESSIVE_BOLD)
            .setFixed64FrostedMask(true)
            .setClockStyle(ClockStyleId.CONDENSED_POSTER)
            .setClockDialShape(ExpressiveIconShape.SOFT_BURST)
            .setIconScale(0.85f)
            .selectIconPack("dev.example.pack")

        assertTrue(edited.hasUnsavedChanges)
        val rolledBack = edited.rollback()

        assertFalse(rolledBack.hasUnsavedChanges)
        assertNull(rolledBack.draft.pendingPickedImageUri)
        assertEquals(initial, rolledBack.draft)
    }

    @Test
    fun `commit returns accurate diff and resets baseline for next transaction`() {
        val initial = baseSnapshot()
        val edited = CustomizerDraftState(initial = initial)
            .setClockStyle(ClockStyleId.MINIMAL_CORNER)
            .setFixed64FrostedMask(true)
            .selectIconPack("org.example.icons")

        val result = edited.commit()
        assertTrue(result.diff.clockStyleDirty)
        assertTrue(result.diff.fixed64BlurDirty)
        assertTrue(result.diff.iconPackDirty)
        assertFalse(result.diff.modeDirty)
        assertFalse(result.diff.iconScaleDirty)

        assertFalse(result.nextState.hasUnsavedChanges)
        assertEquals(ClockStyleId.MINIMAL_CORNER, result.nextState.initial.launcherPreferences.clockStyle)
        assertTrue(result.nextState.initial.wallpaperConfig.fixed64FrostedMaskEnabled)
        assertEquals("org.example.icons", result.nextState.initial.iconPackPackage)
    }

    @Test
    fun `swatch pagination slices groups of 5 and wraps cleanly`() {
        val seeds = (1..13).toList()
        assertEquals(3, SwatchPagination.pageCount(seeds.size))
        assertEquals(listOf(1, 2, 3, 4, 5), SwatchPagination.slice(seeds, 0))
        assertEquals(listOf(6, 7, 8, 9, 10), SwatchPagination.slice(seeds, 1))
        assertEquals(listOf(11, 12, 13), SwatchPagination.slice(seeds, 2))
        assertEquals(1, SwatchPagination.nextPage(0, seeds.size))
        assertEquals(2, SwatchPagination.nextPage(1, seeds.size))
        assertEquals(0, SwatchPagination.nextPage(2, seeds.size))
    }

    @Test
    fun `icon scale tier maps nearest tier accurately`() {
        assertEquals(IconScaleTier.SMALL, IconScaleTier.fromScale(0.85f))
        assertEquals(IconScaleTier.STANDARD, IconScaleTier.fromScale(1.00f))
        assertEquals(IconScaleTier.LARGE, IconScaleTier.fromScale(1.15f))
    }

    @Test
    fun `do not sync target disables system wallpaper sync and restores cleanly in snapshot`() {
        var state = CustomizerDraftState(initial = baseSnapshot())
        state = state.setSyncTarget(WallpaperSyncTarget.DO_NOT_SYNC)
        assertTrue(state.dirtyDiff.syncTargetDirty)
        assertTrue(state.dirtyDiff.anyWallpaperDirty)
        assertFalse(state.draft.wallpaperConfig.syncToSystemWallpaper)
        assertFalse(state.draft.wallpaperConfig.syncLockScreen)
        assertEquals(WallpaperSyncTarget.DO_NOT_SYNC, state.draft.syncTarget)

        val reopenedSnapshot = CustomizerSnapshot(
            wallpaperConfig = state.draft.wallpaperConfig,
            launcherPreferences = state.draft.launcherPreferences,
        )
        assertEquals(WallpaperSyncTarget.DO_NOT_SYNC, reopenedSnapshot.syncTarget)
    }

    @Test
    fun `crop transforms track cropDirty and reset on photo or preset switch`() {
        var state = CustomizerDraftState(initial = baseSnapshot())
        assertFalse(state.dirtyDiff.cropDirty)

        state = state.setCropTransform(zoom = 2.4f, offsetX = 0.35f, offsetY = -0.25f)
        assertTrue(state.dirtyDiff.cropDirty)
        assertTrue(state.dirtyDiff.anyWallpaperDirty)
        assertTrue(state.draft.wallpaperConfig.hasCustomCrop)

        state = state.resetCrop()
        assertFalse(state.dirtyDiff.cropDirty)
        assertFalse(state.draft.wallpaperConfig.hasCustomCrop)

        state = state.setCropTransform(zoom = 3f, offsetX = 0.5f, offsetY = 0.5f)
        state = state.stagePickedImage("content://media/external/images/media/99")
        assertEquals(1f, state.draft.wallpaperConfig.cropZoom, 0.001f)
        assertEquals(0f, state.draft.wallpaperConfig.cropOffsetX, 0.001f)
        assertEquals(0f, state.draft.wallpaperConfig.cropOffsetY, 0.001f)
    }

    @Test
    fun `clock offset tracks dirty flag rolls back and resets when switching clock style`() {
        var state = CustomizerDraftState(initial = baseSnapshot())
        assertFalse(state.dirtyDiff.clockPositionDirty)

        state = state.setClockOffset(offsetX = 0.25f, offsetY = -0.15f)
        assertTrue(state.dirtyDiff.clockPositionDirty)
        assertTrue(state.dirtyDiff.anyLauncherPrefsDirty)
        assertEquals(0.25f, state.draft.launcherPreferences.clockOffsetX, 0.001f)
        assertEquals(-0.15f, state.draft.launcherPreferences.clockOffsetY, 0.001f)

        state = state.setClockStyle(ClockStyleId.HORIZON_PILL)
        assertEquals(0.25f, state.draft.launcherPreferences.clockOffsetX, 0.001f)
        assertEquals(-0.15f, state.draft.launcherPreferences.clockOffsetY, 0.001f)

        state = state.setClockStyle(ClockStyleId.EDITORIAL_SWISS)
        assertTrue(state.dirtyDiff.clockStyleDirty)
        assertFalse(state.dirtyDiff.clockPositionDirty)
        assertEquals(0f, state.draft.launcherPreferences.clockOffsetX, 0.001f)
        assertEquals(0f, state.draft.launcherPreferences.clockOffsetY, 0.001f)

        state = state.setClockOffset(offsetX = Float.NaN, offsetY = 5f)
        assertEquals(0f, state.draft.launcherPreferences.clockOffsetX, 0.001f)
        assertEquals(1f, state.draft.launcherPreferences.clockOffsetY, 0.001f)

        state = state.resetClockOffset()
        assertEquals(0f, state.draft.launcherPreferences.clockOffsetX, 0.001f)
        assertEquals(0f, state.draft.launcherPreferences.clockOffsetY, 0.001f)

        state = state.setClockOffset(offsetX = -0.3f, offsetY = 0.2f).rollback()
        assertFalse(state.dirtyDiff.clockPositionDirty)
        assertEquals(0f, state.draft.launcherPreferences.clockOffsetX, 0.001f)
        assertEquals(0f, state.draft.launcherPreferences.clockOffsetY, 0.001f)
    }
}
