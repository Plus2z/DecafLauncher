package dev.decaf.launcher.ui.customizer

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.graphics.shapes.Morph
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.data.workspace.WorkspaceUiState
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.DecafLauncherTheme
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctColorEngine
import dev.decaf.launcher.core.theme.HctMood
import dev.decaf.launcher.core.theme.MorphPolygonShape
import dev.decaf.launcher.core.theme.SchemeStyle
import dev.decaf.launcher.core.theme.toRoundedPolygon
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import dev.decaf.launcher.core.wallpaper.CompositionMetrics
import dev.decaf.launcher.core.wallpaper.NormalizedCropTransform
import dev.decaf.launcher.core.wallpaper.ProceduralWallpapers
import dev.decaf.launcher.core.wallpaper.WallpaperCompositor
import dev.decaf.launcher.core.wallpaper.WallpaperConfig
import dev.decaf.launcher.core.wallpaper.WallpaperCropMath
import dev.decaf.launcher.core.wallpaper.WallpaperMode
import dev.decaf.launcher.core.wallpaper.WallpaperRenderBundle
import dev.decaf.launcher.core.wallpaper.WallpaperRepository
import dev.decaf.launcher.core.wallpaper.WindowAspectPreset
import dev.decaf.launcher.core.wallpaper.WindowBorderStyle
import dev.decaf.launcher.ui.clock.ClockStyleThumbnail
import dev.decaf.launcher.ui.clock.EditorialClockSlot
import dev.decaf.launcher.ui.clock.SupportedDialShapes
import dev.decaf.launcher.ui.wallpaper.WallpaperBackdropLayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class FullScreenEditTarget {
    WALLPAPER,
    CLOCK,
}

private val CARD_TITLES = listOf("时钟部件", "壁纸库", "桌面配色")

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CardCustomizerScreen(
    renderBundle: WallpaperRenderBundle,
    launcherPreferences: LauncherPreferences,
    wallpaperRepository: WallpaperRepository,
    onUpdatePreferences: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialCardIndex: Int = 1,
    workspaceState: WorkspaceUiState = WorkspaceUiState(),
    appsRepository: LauncherAppsRepository? = null,
    useDrawerMode: Boolean = false,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isSystemDark = isSystemInDarkTheme()

    val initialSnapshot = remember(renderBundle.config, launcherPreferences, useDrawerMode) {
        CustomizerSnapshot(
            wallpaperConfig = renderBundle.config,
            launcherPreferences = launcherPreferences,
            useDrawerMode = useDrawerMode,
        )
    }
    var draftState by remember { mutableStateOf(CustomizerDraftState(initial = initialSnapshot)) }
    val draft = draftState.draft
    val draftConfig = draft.wallpaperConfig
    val draftPrefs = draft.launcherPreferences

    var previewSecondaryPage by remember { mutableStateOf(false) }
    val previewScrollProgress by animateFloatAsState(
        targetValue = if (previewSecondaryPage) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "previewScrollProgress",
    )

    var swatchPage by remember { mutableIntStateOf(0) }
    LaunchedEffect(draftConfig.candidateSeeds) {
        swatchPage = SwatchPagination.clampPage(swatchPage, draftConfig.candidateSeeds.size)
    }

    var isFullScreenEdit by remember { mutableStateOf(false) }
    var fullScreenEditTarget by remember { mutableStateOf(FullScreenEditTarget.WALLPAPER) }
    LaunchedEffect(draftPrefs.clockStyle) {
        if (draftPrefs.clockStyle == ClockStyleId.NONE && fullScreenEditTarget == FullScreenEditTarget.CLOCK) {
            fullScreenEditTarget = FullScreenEditTarget.WALLPAPER
        }
    }
    val fullScreenProgress by animateFloatAsState(
        targetValue = if (isFullScreenEdit) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "fullScreenEditProgress",
    )

    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    val cancelAndRollback: () -> Unit = {
        draftState = draftState.rollback()
        onDismiss()
    }

    PredictiveBackHandler(enabled = true) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress
            }
            predictiveBackProgress = 0f
            if (isFullScreenEdit) {
                isFullScreenEdit = false
            } else {
                cancelAndRollback()
            }
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val baseConfig = draftConfig.copy(
                    cropZoom = 1f,
                    cropOffsetX = 0f,
                    cropOffsetY = 0f,
                )
                val seeds = withContext(Dispatchers.IO) {
                    extractSeedsFromUri(
                        context = context,
                        uri = uri,
                        config = baseConfig,
                        density = density.density,
                    )
                }
                draftState = draftState.stagePickedImage(uri.toString(), seeds)
                swatchPage = 0
                previewSecondaryPage = false
                fullScreenEditTarget = FullScreenEditTarget.WALLPAPER
                isFullScreenEdit = true
            }
        }
    }

    val previewColorScheme = remember(
        draftConfig.selectedSeedArgb,
        draftConfig.mood,
        draftConfig.schemeStyle,
        isSystemDark,
    ) {
        HctColorEngine.buildExpressiveColorScheme(
            seedArgb = draftConfig.selectedSeedArgb,
            mood = draftConfig.mood,
            style = draftConfig.schemeStyle,
            isSystemDark = isSystemDark,
        )
    }

    val galleryBackdropColor = remember(previewColorScheme.primaryContainer) {
        lerp(Color(0xFF121418), previewColorScheme.primaryContainer, 0.16f)
    }

    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }

    var previewBundle by remember { mutableStateOf(renderBundle) }
    var cachedSourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val cachedSourceImageBitmap: ImageBitmap? = remember(cachedSourceBitmap) {
        cachedSourceBitmap?.asImageBitmap()
    }
    var isCropGestureActive by remember { mutableStateOf(false) }
    var cropSeedRevision by remember { mutableIntStateOf(0) }
    var liveCropTransform by remember {
        mutableStateOf(
            NormalizedCropTransform(
                zoom = draftConfig.cropZoom,
                offsetX = draftConfig.cropOffsetX,
                offsetY = draftConfig.cropOffsetY,
            ),
        )
    }
    LaunchedEffect(
        draftConfig.cropZoom,
        draftConfig.cropOffsetX,
        draftConfig.cropOffsetY,
        isCropGestureActive,
    ) {
        if (!isCropGestureActive) {
            liveCropTransform = NormalizedCropTransform(
                zoom = draftConfig.cropZoom,
                offsetX = draftConfig.cropOffsetX,
                offsetY = draftConfig.cropOffsetY,
            )
        }
    }

    var isClockDragActive by remember { mutableStateOf(false) }
    var liveClockOffset by remember {
        mutableStateOf(draftPrefs.clockOffsetX to draftPrefs.clockOffsetY)
    }
    LaunchedEffect(draftPrefs.clockOffsetX, draftPrefs.clockOffsetY, isClockDragActive) {
        if (!isClockDragActive) {
            liveClockOffset = draftPrefs.clockOffsetX to draftPrefs.clockOffsetY
        }
    }

    val statusTopInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val navBottomInsets = WindowInsets.navigationBars
    val realStatusTopPx = with(density) { statusTopInsets.getTop(density).toFloat() }
    val realNavBottomPx = with(density) { navBottomInsets.getBottom(density).toFloat() }

    val pagerState = rememberPagerState(
        initialPage = initialCardIndex.coerceIn(0, 2),
        pageCount = { 3 },
    )

    val activeGridPreset = draftPrefs.activeGridPreset(useDrawerMode)
    val activeHideLabels = draftPrefs.effectiveHideLabels(useDrawerMode)

    DecafLauncherTheme(
        colorScheme = previewColorScheme,
        preferStandardMotion = draftPrefs.preferStandardMotion,
    ) {
        Surface(
            color = galleryBackdropColor,
            modifier = modifier
                .fillMaxSize()
                .graphicsLayer {
                    val backScale = 1f - 0.04f * predictiveBackProgress
                    scaleX = backScale
                    scaleY = backScale
                },
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val deviceWidthPx = constraints.maxWidth.coerceAtLeast(360)
                val deviceHeightPx = constraints.maxHeight.coerceAtLeast(640)
                val deviceAspectRatio = deviceWidthPx.toFloat() / deviceHeightPx.toFloat()

                val previewDecodeW = deviceWidthPx.coerceIn(540, 1080)
                val previewDecodeH = (previewDecodeW / deviceAspectRatio).roundToInt().coerceIn(800, 2200)

                val analysisRenderW = 540
                val analysisRenderH = (analysisRenderW / deviceAspectRatio).roundToInt().coerceIn(640, 1400)
                val analysisRenderScale = analysisRenderH.toFloat() / deviceHeightPx.toFloat()
                val analysisMetrics = remember(
                    analysisRenderW,
                    analysisRenderH,
                    density.density,
                    realStatusTopPx,
                    analysisRenderScale,
                ) {
                    CompositionMetrics(
                        screenWidth = analysisRenderW,
                        screenHeight = analysisRenderH,
                        density = density.density * analysisRenderScale,
                        statusBarTopPx = realStatusTopPx * analysisRenderScale,
                    )
                }

                LaunchedEffect(
                    draft.pendingPickedImageUri,
                    draftConfig.customImagePath,
                    draftConfig.proceduralId,
                    draftConfig.mode == WallpaperMode.SYSTEM_PASS_THROUGH,
                    previewDecodeW,
                    previewDecodeH,
                ) {
                    if (draftConfig.mode == WallpaperMode.SYSTEM_PASS_THROUGH) {
                        cachedSourceBitmap = null
                    } else {
                        cachedSourceBitmap = withContext(Dispatchers.IO) {
                            loadPreviewSourceBitmap(
                                context = context,
                                config = draftConfig,
                                pendingUriString = draft.pendingPickedImageUri,
                                previewW = previewDecodeW,
                                previewH = previewDecodeH,
                            )
                        }
                    }
                }

                LaunchedEffect(
                    draftConfig.selectedSeedArgb,
                    draftConfig.mood,
                    isSystemDark,
                ) {
                    val immediatePlate = HctColorEngine.computeBottomPlateColor(
                        seedArgb = draftConfig.selectedSeedArgb,
                        mood = draftConfig.mood,
                        isSystemDark = isSystemDark,
                    )
                    val immediateDark = HctColorEngine.isDarkPlate(immediatePlate)
                    previewBundle = previewBundle.copy(
                        config = draftConfig,
                        bottomPlateColor = immediatePlate,
                        isDarkPlate = immediateDark,
                    )
                }

                LaunchedEffect(
                    cachedSourceBitmap,
                    draftConfig,
                    isSystemDark,
                    isCropGestureActive,
                    analysisMetrics,
                ) {
                    if (isCropGestureActive) return@LaunchedEffect
                    val source = cachedSourceBitmap
                    if (draftConfig.mode != WallpaperMode.SYSTEM_PASS_THROUGH && source == null) {
                        return@LaunchedEffect
                    }
                    val rebuilt = withContext(Dispatchers.Default) {
                        WallpaperCompositor.buildRenderBundle(
                            rawSource = source,
                            config = draftConfig,
                            metrics = analysisMetrics,
                            isSystemDark = isSystemDark,
                            buildBlur = true,
                        ).bundle
                    }
                    previewBundle = rebuilt
                }

                LaunchedEffect(cropSeedRevision) {
                    if (cropSeedRevision <= 0) return@LaunchedEffect
                    val source = cachedSourceBitmap ?: return@LaunchedEffect
                    val activeConfig = draftState.draft.wallpaperConfig
                    if (activeConfig.mode == WallpaperMode.SYSTEM_PASS_THROUGH) return@LaunchedEffect
                    val seeds = withContext(Dispatchers.Default) {
                        val cropped = WallpaperCompositor.cropPrimaryBitmap(source, activeConfig, analysisMetrics)
                        val extracted = HctColorEngine.extractSeedColors(
                            cropped,
                            emphasizeBottomWindowBand = activeConfig.mode == WallpaperMode.EDITORIAL_WINDOW,
                        )
                        if (cropped !== source) {
                            cropped.recycle()
                        }
                        extracted
                    }
                    draftState = draftState.updateExtractedSeeds(seeds)
                    swatchPage = 0
                }

                val collapsedCardPx = deviceHeightPx * 0.32f
                val expandedCardPx = deviceHeightPx * 0.48f
                val sheetRangePx = (expandedCardPx - collapsedCardPx).coerceAtLeast(1f)
                val sheetExpansion = remember { Animatable(0f) }
                val baseCardHeightPx = collapsedCardPx + sheetRangePx * sheetExpansion.value
                val currentCardHeightDp = with(density) {
                    (baseCardHeightPx * (1f - fullScreenProgress)).toDp()
                }
                val bottomDockReservedDp = with(density) {
                    ((baseCardHeightPx + realNavBottomPx + with(density) { 46.dp.toPx() }) * (1f - fullScreenProgress)).toDp()
                }
                val cardYieldScale = 1f - 0.12f * sheetExpansion.value * (1f - fullScreenProgress)

                val spatialSnapSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
                fun snapSheet(velocityY: Float = 0f) {
                    scope.launch {
                        val target = when {
                            velocityY < -500f -> 1f
                            velocityY > 500f -> 0f
                            sheetExpansion.value >= 0.5f -> 1f
                            else -> 0f
                        }
                        sheetExpansion.animateTo(target, animationSpec = spatialSnapSpec)
                    }
                }

                val sheetNestedScroll = remember(sheetRangePx) {
                    object : NestedScrollConnection {
                        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                            val deltaY = available.y
                            if (deltaY < 0f && sheetExpansion.value < 1f) {
                                val maxConsume = -(1f - sheetExpansion.value) * sheetRangePx
                                val consumed = max(deltaY, maxConsume)
                                val next = (sheetExpansion.value - consumed / sheetRangePx).coerceIn(0f, 1f)
                                scope.launch { sheetExpansion.snapTo(next) }
                                return Offset(0f, consumed)
                            }
                            return Offset.Zero
                        }

                        override fun onPostScroll(
                            consumed: Offset,
                            available: Offset,
                            source: NestedScrollSource,
                        ): Offset {
                            val deltaY = available.y
                            if (deltaY > 0f && sheetExpansion.value > 0f) {
                                val maxConsume = sheetExpansion.value * sheetRangePx
                                val consumedY = min(deltaY, maxConsume)
                                val next = (sheetExpansion.value - consumedY / sheetRangePx).coerceIn(0f, 1f)
                                scope.launch { sheetExpansion.snapTo(next) }
                                return Offset(0f, consumedY)
                            }
                            return Offset.Zero
                        }

                        override suspend fun onPreFling(available: Velocity): Velocity {
                            if (sheetExpansion.value > 0f && sheetExpansion.value < 1f) {
                                snapSheet(available.y)
                                return available
                            }
                            return Velocity.Zero
                        }

                        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                            if (sheetExpansion.value > 0f && sheetExpansion.value < 1f) {
                                snapSheet(available.y)
                            }
                            return Velocity.Zero
                        }
                    }
                }

                val hasClock = draftPrefs.clockStyle != ClockStyleId.NONE
                val isClockEditActive = hasClock && (
                    (isFullScreenEdit && fullScreenEditTarget == FullScreenEditTarget.CLOCK) ||
                        (!isFullScreenEdit && pagerState.currentPage == 0)
                    )
                val isWallpaperEditActive =
                    draftConfig.mode != WallpaperMode.SYSTEM_PASS_THROUGH &&
                        !previewSecondaryPage &&
                        cachedSourceImageBitmap != null &&
                        (
                            (isFullScreenEdit && fullScreenEditTarget == FullScreenEditTarget.WALLPAPER) ||
                                (!isFullScreenEdit && pagerState.currentPage != 0)
                            )

                val latestDraftState by rememberUpdatedState(draftState)
                val latestSourceImage by rememberUpdatedState(cachedSourceImageBitmap)
                val latestLiveCrop by rememberUpdatedState(liveCropTransform)

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .then(
                            if (isFullScreenEdit) {
                                Modifier.navigationBarsPadding()
                            } else {
                                Modifier.padding(bottom = bottomDockReservedDp)
                            },
                        ),
                ) {
                    if (isFullScreenEdit) {
                        FullScreenEditTopBar(
                            target = fullScreenEditTarget,
                            hasClock = hasClock,
                            canReset = if (fullScreenEditTarget == FullScreenEditTarget.CLOCK) {
                                abs(draftPrefs.clockOffsetX) > 0.001f || abs(draftPrefs.clockOffsetY) > 0.001f
                            } else {
                                draftConfig.hasCustomCrop
                            },
                            onSelectTarget = { target ->
                                fullScreenEditTarget = target
                                if (target == FullScreenEditTarget.WALLPAPER) {
                                    previewSecondaryPage = false
                                }
                            },
                            onReset = {
                                if (fullScreenEditTarget == FullScreenEditTarget.CLOCK) {
                                    liveClockOffset = 0f to 0f
                                    draftState = draftState.resetClockOffset()
                                } else {
                                    liveCropTransform = NormalizedCropTransform(1f, 0f, 0f)
                                    draftState = draftState.resetCrop()
                                    cropSeedRevision++
                                }
                            },
                            onDone = { isFullScreenEdit = false },
                        )
                    } else {
                        CustomizerTopBar(
                            title = CARD_TITLES.getOrElse(pagerState.currentPage) { "壁纸库" },
                            syncTarget = draft.syncTarget,
                            hasChanges = draftState.hasUnsavedChanges,
                            onSelectSyncTarget = { target ->
                                draftState = draftState.setSyncTarget(target)
                            },
                            onCancel = cancelAndRollback,
                            onSave = {
                                val result = draftState.commit()
                                val diff = result.diff
                                val committed = result.committedSnapshot
                                scope.launch {
                                    if (committed.pendingPickedImageUri != null) {
                                        wallpaperRepository.importPickedImageAndApplyConfig(
                                            uri = Uri.parse(committed.pendingPickedImageUri),
                                            targetConfig = committed.wallpaperConfig,
                                        )
                                    } else if (diff.anyWallpaperDirty) {
                                        wallpaperRepository.updateConfig { committed.wallpaperConfig }
                                    }
                                    if (diff.anyLauncherPrefsDirty) {
                                        onUpdatePreferences { committed.launcherPreferences }
                                    }
                                    onDismiss()
                                }
                            },
                        )
                    }

                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (isFullScreenEdit) 12.dp else 20.dp,
                                vertical = if (isFullScreenEdit) 6.dp else 8.dp,
                            ),
                    ) {
                        val availW = constraints.maxWidth.toFloat().coerceAtLeast(100f)
                        val availH = constraints.maxHeight.toFloat().coerceAtLeast(120f)
                        var cardH = availH
                        var cardW = cardH * deviceAspectRatio
                        if (cardW > availW) {
                            cardW = availW
                            cardH = cardW / deviceAspectRatio
                        }
                        val cardWidthDp = with(density) { cardW.toDp() }
                        val cardHeightDp = with(density) { cardH.toDp() }
                        val previewScale = (cardH / deviceHeightPx.toFloat()).coerceIn(0.18f, 1f)
                        val previewWindowHeightPx = remember(cardW, cardH, draftConfig.aspectPreset) {
                            WallpaperCropMath.computeWindowHeight(
                                screenWidth = cardW.roundToInt(),
                                screenHeight = cardH.roundToInt(),
                                preset = draftConfig.aspectPreset,
                            ).toFloat()
                        }
                        val previewStatusTopPx = realStatusTopPx * previewScale

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.graphicsLayer {
                                scaleX = cardYieldScale
                                scaleY = cardYieldScale
                            },
                        ) {
                            Surface(
                                shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
                                tonalElevation = 6.dp,
                                shadowElevation = 14.dp,
                                modifier = Modifier
                                    .size(cardWidthDp, cardHeightDp)
                                    .border(
                                        width = 1.dp,
                                        color = Color.White.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
                                    ),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(
                                            isWallpaperEditActive,
                                            cardW,
                                            cardH,
                                            previewWindowHeightPx,
                                            previewStatusTopPx,
                                            previewScale,
                                            draftConfig.mode,
                                            draftConfig.borderStyle,
                                        ) {
                                            if (!isWallpaperEditActive) return@pointerInput
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                val activeMode = latestDraftState.draft.wallpaperConfig.mode
                                                if (activeMode == WallpaperMode.EDITORIAL_WINDOW &&
                                                    down.position.y > previewWindowHeightPx
                                                ) {
                                                    return@awaitEachGesture
                                                }
                                                var zoomAccum = 1f
                                                var panAccum = Offset.Zero
                                                var pastTouchSlop = false
                                                val touchSlop = viewConfiguration.touchSlop
                                                var gestureModified = false

                                                val viewportSize = if (activeMode == WallpaperMode.EDITORIAL_WINDOW) {
                                                    if (latestDraftState.draft.wallpaperConfig.borderStyle == WindowBorderStyle.FRAMED_GALLERY) {
                                                        val framed = WallpaperCompositor.computeFramedWindowRect(
                                                            metrics = CompositionMetrics(
                                                                screenWidth = cardW.roundToInt(),
                                                                screenHeight = cardH.roundToInt(),
                                                                density = density.density * previewScale,
                                                                statusBarTopPx = previewStatusTopPx,
                                                            ),
                                                            windowHeight = previewWindowHeightPx,
                                                        )
                                                        framed.width to framed.height
                                                    } else {
                                                        cardW to previewWindowHeightPx
                                                    }
                                                } else {
                                                    cardW to cardH
                                                }

                                                try {
                                                    do {
                                                        val event = awaitPointerEvent()
                                                        val canceled = event.changes.any { it.isConsumed }
                                                        if (!canceled) {
                                                            val zoomChange = event.calculateZoom()
                                                            val panChange = event.calculatePan()
                                                            if (!pastTouchSlop) {
                                                                zoomAccum *= zoomChange
                                                                panAccum += panChange
                                                                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                                                val zoomMotion = abs(1f - zoomAccum) * centroidSize
                                                                val panMotion = panAccum.getDistance()
                                                                if (zoomMotion > touchSlop || panMotion > touchSlop) {
                                                                    pastTouchSlop = true
                                                                    isCropGestureActive = true
                                                                }
                                                            }
                                                            if (pastTouchSlop) {
                                                                val src = latestSourceImage
                                                                if (src != null && (zoomChange != 1f || panChange != Offset.Zero)) {
                                                                    val cur = latestLiveCrop
                                                                    val next = WallpaperCropMath.applyViewportGesture(
                                                                        currentZoom = cur.zoom,
                                                                        currentOffsetX = cur.offsetX,
                                                                        currentOffsetY = cur.offsetY,
                                                                        srcWidth = src.width,
                                                                        srcHeight = src.height,
                                                                        viewportWidth = viewportSize.first,
                                                                        viewportHeight = viewportSize.second,
                                                                        panDeltaX = panChange.x,
                                                                        panDeltaY = panChange.y,
                                                                        zoomChange = zoomChange,
                                                                    )
                                                                    liveCropTransform = next
                                                                    gestureModified = true
                                                                }
                                                                event.changes.forEach { change ->
                                                                    if (change.positionChanged()) {
                                                                        change.consume()
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    } while (!canceled && event.changes.any { it.pressed })
                                                } finally {
                                                    if (isCropGestureActive) {
                                                        isCropGestureActive = false
                                                    }
                                                    if (gestureModified) {
                                                        val finalCrop = latestLiveCrop
                                                        draftState = latestDraftState.setCropTransform(
                                                            zoom = finalCrop.zoom,
                                                            offsetX = finalCrop.offsetX,
                                                            offsetY = finalCrop.offsetY,
                                                        )
                                                        cropSeedRevision++
                                                    }
                                                }
                                            }
                                        },
                                ) {
                                    WallpaperBackdropLayer(
                                        bundle = previewBundle.copy(config = draftConfig),
                                        statusBarTopPx = previewStatusTopPx,
                                        scrollProgressProvider = { previewScrollProgress },
                                        previewScale = previewScale,
                                        liveSourceImage = if (!previewSecondaryPage) cachedSourceImageBitmap else null,
                                        liveCropTransformProvider = { liveCropTransform },
                                    )

                                    if (isCropGestureActive) {
                                        RuleOfThirdsOverlay(
                                            mode = draftConfig.mode,
                                            borderStyle = draftConfig.borderStyle,
                                            windowHeightPx = previewWindowHeightPx,
                                            statusBarTopPx = previewStatusTopPx,
                                            previewScale = previewScale,
                                        )
                                    }

                                    if (appsRepository != null) {
                                        ScaledWorkspacePreviewPage(
                                            pageIndex = 0,
                                            items = workspaceState.pages.getOrNull(0).orEmpty(),
                                            columns = activeGridPreset.columns,
                                            rows = activeGridPreset.rows,
                                            appsRepository = appsRepository,
                                            iconShape = draftPrefs.iconShape,
                                            iconScale = draftPrefs.iconScale,
                                            hideLabels = activeHideLabels,
                                            useDrawerMode = useDrawerMode,
                                            isDarkPlate = previewBundle.isDarkPlate,
                                            previewScale = previewScale,
                                            statusBarTopPx = previewStatusTopPx,
                                            windowHeightPx = previewWindowHeightPx,
                                            clockStyle = draftPrefs.clockStyle,
                                        )
                                    } else {
                                        PreviewDesktopIconsOverlay(
                                            iconShape = draftPrefs.iconShape,
                                            isDarkPlate = previewBundle.isDarkPlate,
                                            scale = previewScale,
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .fillMaxHeight(0.56f),
                                        )
                                    }

                                    EditorialClockSlot(
                                        clockStyle = draftPrefs.clockStyle,
                                        dialShape = draftConfig.clockDialShape,
                                        windowHeightPx = previewWindowHeightPx,
                                        statusBarTopPx = previewStatusTopPx,
                                        isLightStatusRegion = previewBundle.isLightStatusBarIcons,
                                        isLightBottomRegion = previewBundle.isLightWindowBottomRegion,
                                        isScrolling = false,
                                        scrollProgressProvider = { previewScrollProgress },
                                        previewScale = previewScale,
                                        clockOffsetX = draftPrefs.clockOffsetX,
                                        clockOffsetY = draftPrefs.clockOffsetY,
                                        liveOffsetProvider = { liveClockOffset },
                                        showDragOutline = isClockEditActive,
                                        draggable = isClockEditActive,
                                        onDragOffsetChanged = { ox, oy, _, _ ->
                                            isClockDragActive = true
                                            liveClockOffset = ox to oy
                                        },
                                        onDragEnd = { ox, oy ->
                                            isClockDragActive = false
                                            liveClockOffset = ox to oy
                                            draftState = latestDraftState.setClockOffset(ox, oy)
                                        },
                                        onClickOverride = {
                                            if (isFullScreenEdit) {
                                                fullScreenEditTarget = FullScreenEditTarget.CLOCK
                                            } else {
                                                scope.launch { pagerState.animateScrollToPage(0) }
                                            }
                                        },
                                    )
                                }
                            }

                            if (!isFullScreenEdit) {
                                PreviewPillButton(
                                    label = "全屏精调",
                                    icon = Icons.Rounded.OpenInFull,
                                    onClick = {
                                        fullScreenEditTarget = if (pagerState.currentPage == 0 && hasClock) {
                                            FullScreenEditTarget.CLOCK
                                        } else {
                                            FullScreenEditTarget.WALLPAPER
                                        }
                                        isFullScreenEdit = true
                                    },
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(8.dp),
                                )

                                PreviewPillButton(
                                    label = if (previewSecondaryPage) "副屏模糊" else "主页预览",
                                    onClick = { previewSecondaryPage = !previewSecondaryPage },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = isFullScreenEdit) {
                        FullScreenQuickControlsBar(
                            target = fullScreenEditTarget,
                            config = draftConfig,
                            onSelectBorder = { border ->
                                draftState = draftState.setBorderStyle(border)
                            },
                            onSelectAspect = { aspect ->
                                draftState = draftState.setAspectPreset(aspect)
                                cropSeedRevision++
                            },
                            onAlignClock = { alignX ->
                                val nextX = when (alignX) {
                                    -1 -> -0.35f
                                    1 -> 0.35f
                                    else -> 0f
                                }
                                liveClockOffset = nextX to liveClockOffset.second
                                draftState = draftState.setClockOffset(nextX, liveClockOffset.second)
                            },
                            onResetClock = {
                                liveClockOffset = 0f to 0f
                                draftState = draftState.resetClockOffset()
                            },
                        )
                    }
                }

                if (fullScreenProgress < 0.99f) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .graphicsLayer {
                                alpha = (1f - fullScreenProgress * 1.4f).coerceIn(0f, 1f)
                                translationY = fullScreenProgress * 120f
                            },
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            pageSpacing = 12.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(currentCardHeightDp)
                                .nestedScroll(sheetNestedScroll),
                        ) { page ->
                            val title = CARD_TITLES.getOrElse(page) { "壁纸库" }
                            val showResetAction = when (page) {
                                0 -> abs(draftPrefs.clockOffsetX) > 0.001f || abs(draftPrefs.clockOffsetY) > 0.001f
                                1 -> draftConfig.mode != WallpaperMode.SYSTEM_PASS_THROUGH && draftConfig.hasCustomCrop
                                else -> false
                            }
                            val resetLabel = if (page == 0) "重置位置" else "重置构图"
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = DecafCornerTokens.ExtraLarge,
                                    topEnd = DecafCornerTokens.ExtraLarge,
                                    bottomStart = DecafCornerTokens.Large,
                                    bottomEnd = DecafCornerTokens.Large,
                                ),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 8.dp,
                                shadowElevation = 12.dp,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    CardHeaderBar(
                                        title = title,
                                        resetLabel = if (showResetAction) resetLabel else null,
                                        onReset = {
                                            if (page == 0) {
                                                liveClockOffset = 0f to 0f
                                                draftState = draftState.resetClockOffset()
                                            } else if (page == 1) {
                                                liveCropTransform = NormalizedCropTransform(1f, 0f, 0f)
                                                draftState = draftState.resetCrop()
                                                cropSeedRevision++
                                            }
                                        },
                                        onVerticalDrag = { dragAmount ->
                                            val next = (sheetExpansion.value - dragAmount / sheetRangePx)
                                                .coerceIn(0f, 1f)
                                            scope.launch { sheetExpansion.snapTo(next) }
                                        },
                                        onDragFinish = { snapSheet() },
                                        sheetRangePx = sheetRangePx,
                                    )

                                    when (page) {
                                        0 -> ClockStylesCardContent(
                                            selectedStyle = draftPrefs.clockStyle,
                                            selectedDialShape = draftConfig.clockDialShape,
                                            hasCustomOffset = abs(draftPrefs.clockOffsetX) > 0.001f ||
                                                abs(draftPrefs.clockOffsetY) > 0.001f,
                                            onSelectStyle = { style ->
                                                draftState = draftState.setClockStyle(style)
                                                liveClockOffset = draftState.draft.launcherPreferences.clockOffsetX to
                                                    draftState.draft.launcherPreferences.clockOffsetY
                                            },
                                            onSelectDialShape = { shape ->
                                                draftState = draftState.setClockDialShape(shape)
                                            },
                                            onAlignClock = { alignX ->
                                                val nextX = when (alignX) {
                                                    -1 -> -0.35f
                                                    1 -> 0.35f
                                                    else -> 0f
                                                }
                                                liveClockOffset = nextX to liveClockOffset.second
                                                draftState = draftState.setClockOffset(nextX, liveClockOffset.second)
                                            },
                                            onResetPosition = {
                                                liveClockOffset = 0f to 0f
                                                draftState = draftState.resetClockOffset()
                                            },
                                        )
                                        1 -> WallpaperCompositionCardContent(
                                            config = draftConfig,
                                            hasPendingPickedPhoto = draft.pendingPickedImageUri != null,
                                            onPickPhoto = {
                                                photoPicker.launch(
                                                    PickVisualMediaRequest(
                                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                                    ),
                                                )
                                            },
                                            onSelectPreset = { presetId ->
                                                scope.launch {
                                                    val seeds = withContext(Dispatchers.Default) {
                                                        val bmp = ProceduralWallpapers.render(presetId, 240, 320)
                                                        val extracted = HctColorEngine.extractSeedColors(
                                                            bmp,
                                                            emphasizeBottomWindowBand = draftConfig.mode == WallpaperMode.EDITORIAL_WINDOW,
                                                        )
                                                        bmp.recycle()
                                                        extracted
                                                    }
                                                    liveCropTransform = NormalizedCropTransform(1f, 0f, 0f)
                                                    draftState = draftState.selectProceduralPreset(presetId, seeds)
                                                    swatchPage = 0
                                                }
                                            },
                                            onSelectMode = { mode ->
                                                draftState = draftState.setWallpaperMode(mode)
                                                if (mode != WallpaperMode.SYSTEM_PASS_THROUGH) {
                                                    cropSeedRevision++
                                                }
                                            },
                                            onSelectBorder = { border ->
                                                draftState = draftState.setBorderStyle(border)
                                            },
                                            onSelectAspect = { aspect ->
                                                draftState = draftState.setAspectPreset(aspect)
                                                cropSeedRevision++
                                            },
                                        )
                                        else -> ColorAndBlurCardContent(
                                            config = draftConfig,
                                            swatchPage = swatchPage,
                                            onCycleSwatchPage = {
                                                swatchPage = SwatchPagination.nextPage(
                                                    swatchPage,
                                                    draftConfig.candidateSeeds.size,
                                                )
                                            },
                                            onSelectSeed = { seed ->
                                                draftState = draftState.selectSeedColor(seed)
                                            },
                                            onSelectMood = { mood ->
                                                draftState = draftState.setMood(mood)
                                            },
                                            onSelectSchemeStyle = { style ->
                                                draftState = draftState.setSchemeStyle(style)
                                            },
                                            onToggleFixed64Blur = { enabled ->
                                                draftState = draftState.setFixed64FrostedMask(enabled)
                                            },
                                            onToggleSecondaryBlur = { enabled ->
                                                draftState = draftState.setSecondaryBlur(enabled)
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        BottomCardIndicatorStrip(
                            selectedIndex = pagerState.currentPage,
                            onSelectTab = { idx ->
                                scope.launch { pagerState.animateScrollToPage(idx) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Surface(
        shape = CircleShape,
        color = Color(0xCC1B1E23),
        tonalElevation = 4.dp,
        modifier = modifier
            .clip(CircleShape)
            .border(0.75.dp, Color.White.copy(alpha = 0.2f), CircleShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RuleOfThirdsOverlay(
    mode: WallpaperMode,
    borderStyle: WindowBorderStyle,
    windowHeightPx: Float,
    statusBarTopPx: Float,
    previewScale: Float,
) {
    val density = LocalDensity.current
    Canvas(modifier = Modifier.fillMaxSize()) {
        val left: Float
        val top: Float
        val right: Float
        val bottom: Float
        if (mode == WallpaperMode.EDITORIAL_WINDOW) {
            if (borderStyle == WindowBorderStyle.FRAMED_GALLERY) {
                val framed = WallpaperCompositor.computeFramedWindowRect(
                    metrics = CompositionMetrics(
                        screenWidth = size.width.roundToInt(),
                        screenHeight = size.height.roundToInt(),
                        density = density.density * previewScale,
                        statusBarTopPx = statusBarTopPx,
                    ),
                    windowHeight = windowHeightPx,
                )
                left = framed.left
                top = framed.top
                right = framed.right
                bottom = framed.bottom
            } else {
                left = 0f
                top = 0f
                right = size.width
                bottom = windowHeightPx.coerceIn(1f, size.height)
            }
        } else {
            left = 0f
            top = 0f
            right = size.width
            bottom = size.height
        }
        val regionW = right - left
        val regionH = bottom - top
        val lineColor = Color.White.copy(alpha = 0.42f)
        val stroke = 1.dp.toPx()
        for (i in 1..2) {
            val x = left + regionW * (i / 3f)
            val y = top + regionH * (i / 3f)
            drawLine(lineColor, Offset(x, top), Offset(x, bottom), strokeWidth = stroke)
            drawLine(lineColor, Offset(left, y), Offset(right, y), strokeWidth = stroke)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FullScreenEditTopBar(
    target: FullScreenEditTarget,
    hasClock: Boolean,
    canReset: Boolean,
    onSelectTarget: (FullScreenEditTarget) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 8.dp),
    ) {
        IconButton(onClick = onDone) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "完成精调",
                tint = Color.White,
            )
        }

        if (hasClock) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToggleButton(
                    checked = target == FullScreenEditTarget.WALLPAPER,
                    onCheckedChange = { onSelectTarget(FullScreenEditTarget.WALLPAPER) },
                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("调壁纸", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                ToggleButton(
                    checked = target == FullScreenEditTarget.CLOCK,
                    onCheckedChange = { onSelectTarget(FullScreenEditTarget.CLOCK) },
                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("调时钟", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        } else {
            Text(
                text = "壁纸精调",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
        }

        TextButton(
            onClick = onReset,
            enabled = canReset,
        ) {
            Text(
                text = "重置",
                style = MaterialTheme.typography.labelLarge,
                color = if (canReset) Color.White else Color.White.copy(alpha = 0.35f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FullScreenQuickControlsBar(
    target: FullScreenEditTarget,
    config: WallpaperConfig,
    onSelectBorder: (WindowBorderStyle) -> Unit,
    onSelectAspect: (WindowAspectPreset) -> Unit,
    onAlignClock: (Int) -> Unit,
    onResetClock: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = Color(0xCC1E2228),
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape),
    ) {
        if (target == FullScreenEditTarget.WALLPAPER && config.mode == WallpaperMode.EDITORIAL_WINDOW) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                for (border in WindowBorderStyle.entries) {
                    val selected = config.borderStyle == border
                    QuickPillChip(
                        label = if (border == WindowBorderStyle.EDGE_TO_EDGE) "无界" else "画框",
                        selected = selected,
                        onClick = { onSelectBorder(border) },
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(Color.White.copy(alpha = 0.2f)),
                )
                for (preset in WindowAspectPreset.entries) {
                    QuickPillChip(
                        label = preset.displayName,
                        selected = config.aspectPreset == preset,
                        onClick = { onSelectAspect(preset) },
                    )
                }
            }
        } else if (target == FullScreenEditTarget.CLOCK) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                QuickPillChip(label = "居左", selected = false, onClick = { onAlignClock(-1) })
                QuickPillChip(label = "居中", selected = false, onClick = { onAlignClock(0) })
                QuickPillChip(label = "居右", selected = false, onClick = { onAlignClock(1) })
                QuickPillChip(label = "恢复默认", selected = false, onClick = onResetClock)
            }
        } else {
            Text(
                text = "双指缩放、单指拖动构图",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun QuickPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.1f),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CustomizerTopBar(
    title: String,
    syncTarget: WallpaperSyncTarget,
    hasChanges: Boolean,
    onSelectSyncTarget: (WallpaperSyncTarget) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    var syncMenuExpanded by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 8.dp),
    ) {
        IconButton(onClick = onCancel) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "取消",
                tint = Color.White,
            )
        }

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
        )

        Box {
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { syncMenuExpanded = true },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = "同步目标",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = syncTarget.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
            DropdownMenu(
                expanded = syncMenuExpanded,
                onDismissRequest = { syncMenuExpanded = false },
            ) {
                for (target in WallpaperSyncTarget.entries) {
                    DropdownMenuItem(
                        text = { Text(target.label) },
                        trailingIcon = {
                            if (syncTarget == target) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        onClick = {
                            onSelectSyncTarget(target)
                            syncMenuExpanded = false
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Button(
            onClick = onSave,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = if (hasChanges) "保存" else "完成",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CardHeaderBar(
    title: String,
    resetLabel: String?,
    onReset: () -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onDragFinish: () -> Unit,
    sheetRangePx: Float,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .pointerInput(sheetRangePx) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        onVerticalDrag(dragAmount)
                    },
                    onDragEnd = onDragFinish,
                    onDragCancel = onDragFinish,
                )
            }
            .padding(horizontal = 16.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 2.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
            if (resetLabel != null) {
                Text(
                    text = resetLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onReset)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun BottomCardIndicatorStrip(
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
) {
    val tabs = listOf(
        Triple(0, "时钟", Icons.Rounded.Schedule),
        Triple(1, "壁纸", Icons.Rounded.Wallpaper),
        Triple(2, "配色", Icons.Rounded.Palette),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(40.dp)
            .padding(horizontal = 16.dp),
    ) {
        for ((index, label, icon) in tabs) {
            val selected = index == selectedIndex
            val tint = if (selected) Color.White else Color.White.copy(alpha = 0.55f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { onSelectTab(index) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = tint,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ClockStylesCardContent(
    selectedStyle: ClockStyleId,
    selectedDialShape: ExpressiveIconShape,
    hasCustomOffset: Boolean,
    onSelectStyle: (ClockStyleId) -> Unit,
    onSelectDialShape: (ExpressiveIconShape) -> Unit,
    onAlignClock: (Int) -> Unit,
    onResetPosition: () -> Unit,
) {
    val rows = remember { ClockStyleId.entries.chunked(3) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        if (selectedStyle != ClockStyleId.NONE) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
            ) {
                Text(
                    text = "可拖动预览时钟",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                CompactTextChip(label = "左", onClick = { onAlignClock(-1) })
                CompactTextChip(label = "中", onClick = { onAlignClock(0) })
                CompactTextChip(label = "右", onClick = { onAlignClock(1) })
                if (hasCustomOffset) {
                    CompactTextChip(label = "默认", onClick = onResetPosition)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (rowItems in rows) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    for (style in rowItems) {
                        val isSelected = style == selectedStyle
                        val cornerDp by animateDpAsState(
                            targetValue = if (isSelected) DecafCornerTokens.ExtraLarge else DecafCornerTokens.Medium,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "clockCardCorner",
                        )
                        val cardShape = RoundedCornerShape(cornerDp)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(cardShape)
                                .background(
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                )
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                    },
                                    shape = cardShape,
                                )
                                .clickable { onSelectStyle(style) }
                                .padding(6.dp),
                        ) {
                            ClockStyleThumbnail(
                                style = style,
                                dialShape = selectedDialShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = style.displayName,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        AnimatedVisibility(visible = selectedStyle == ClockStyleId.SHAPE_DIAL) {
            Column(modifier = Modifier.padding(top = 12.dp)) {
                Text(
                    text = "表盘几何轮廓",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    for (dial in SupportedDialShapes) {
                        val dialSelected = dial == selectedDialShape
                        val dialShapeCompose = remember(dial) {
                            val poly = dial.toRoundedPolygon()
                            MorphPolygonShape(Morph(poly, poly), 0f)
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                                .clickable { onSelectDialShape(dial) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(dialShapeCompose)
                                    .background(
                                        if (dialSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                    ),
                            ) {
                                if (dialSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = dial.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactTextChip(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WallpaperCompositionCardContent(
    config: WallpaperConfig,
    hasPendingPickedPhoto: Boolean,
    onPickPhoto: () -> Unit,
    onSelectPreset: (String) -> Unit,
    onSelectMode: (WallpaperMode) -> Unit,
    onSelectBorder: (WindowBorderStyle) -> Unit,
    onSelectAspect: (WindowAspectPreset) -> Unit,
) {
    val presetItems: List<String?> = remember {
        listOf<String?>(null) + ProceduralWallpapers.presets.map { it.id }
    }
    val gridRows = remember(presetItems) { presetItems.chunked(3) }
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            modifier = Modifier.fillMaxWidth(),
        ) {
            WallpaperMode.entries.forEachIndexed { idx, mode ->
                ToggleButton(
                    checked = config.mode == mode,
                    onCheckedChange = { onSelectMode(mode) },
                    shapes = when (idx) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        WallpaperMode.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(mode.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        if (config.mode == WallpaperMode.EDITORIAL_WINDOW) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                for (border in WindowBorderStyle.entries) {
                    ToggleButton(
                        checked = config.borderStyle == border,
                        onCheckedChange = { onSelectBorder(border) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Text(
                            text = if (border == WindowBorderStyle.EDGE_TO_EDGE) "无界" else "画框",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                for (preset in WindowAspectPreset.entries) {
                    ToggleButton(
                        checked = config.aspectPreset == preset,
                        onCheckedChange = { onSelectAspect(preset) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Text(
                            text = preset.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else if (config.mode == WallpaperMode.PORTRAIT_FULL_SCREEN) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "顶部清晰透出主体，底部平滑叠加壁纸取色渐变遮罩",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "透出系统动态或第三方壁纸，遮罩自动适配 Tonal Scrim",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in gridRows) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    for (itemId in row) {
                        if (itemId == null) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                    .border(
                                        width = if (hasPendingPickedPhoto || config.customImagePath != null) 2.dp else 1.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(DecafCornerTokens.Medium),
                                    )
                                    .clickable(onClick = onPickPhoto)
                                    .padding(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = "相册选图",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (hasPendingPickedPhoto || config.customImagePath != null) "更换图片" else "相册选图",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            val preset = ProceduralWallpapers.findById(itemId)
                            val selected = !hasPendingPickedPhoto &&
                                config.customImagePath == null &&
                                config.proceduralId == preset.id
                            val cornerRadius by animateDpAsState(
                                targetValue = if (selected) DecafCornerTokens.LargeIncreased else DecafCornerTokens.Medium,
                                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                label = "presetCorner",
                            )
                            Box(
                                contentAlignment = Alignment.BottomStart,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(cornerRadius))
                                    .background(Brush.verticalGradient(preset.colors.map { Color(it) }))
                                    .then(
                                        if (selected) {
                                            Modifier.border(
                                                2.5.dp,
                                                MaterialTheme.colorScheme.primary,
                                                RoundedCornerShape(cornerRadius),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { onSelectPreset(preset.id) },
                            ) {
                                if (selected) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(22.dp)
                                            .clip(MorphPolygonShape(morph, 1f))
                                            .background(MaterialTheme.colorScheme.primary),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "已选中",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = preset.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)),
                                            ),
                                        )
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                    repeat(3 - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColorAndBlurCardContent(
    config: WallpaperConfig,
    swatchPage: Int,
    onCycleSwatchPage: () -> Unit,
    onSelectSeed: (Int) -> Unit,
    onSelectMood: (HctMood) -> Unit,
    onSelectSchemeStyle: (SchemeStyle) -> Unit,
    onToggleFixed64Blur: (Boolean) -> Unit,
    onToggleSecondaryBlur: (Boolean) -> Unit,
) {
    val totalPages = SwatchPagination.pageCount(config.candidateSeeds.size)
    val pageSeeds = remember(config.candidateSeeds, swatchPage) {
        SwatchPagination.slice(config.candidateSeeds, swatchPage)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        CustomizerSwitchRow(
            title = "副屏全屏动态模糊背景",
            subtitle = "左滑副屏时按进度补齐全屏毛玻璃",
            checked = config.secondaryBlurEnabled,
            onCheckedChange = onToggleSecondaryBlur,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        CustomizerSwitchRow(
            title = "底部固定 64% 毛玻璃渐变遮罩",
            subtitle = "任意壁纸源下平滑羽化至底部磨砂",
            checked = config.fixed64FrostedMaskEnabled,
            onCheckedChange = onToggleFixed64Blur,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
            for (seed in pageSeeds) {
                val isSelected = seed == config.selectedSeedArgb
                val morphProgress by animateFloatAsState(
                    targetValue = if (isSelected) 1f else 0f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "swatchMorph",
                )
                val shape = remember(morphProgress) { MorphPolygonShape(morph, morphProgress) }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clickable { onSelectSeed(seed) },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(shape)
                            .background(Color(seed)),
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color.White),
                            )
                        }
                    }
                }
            }
        }

        if (totalPages > 1) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(
                    onClick = onCycleSwatchPage,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("更多颜色 ${swatchPage + 1}/$totalPages")
                }
            }
        } else {
            Spacer(modifier = Modifier.height(6.dp))
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HctMood.entries.forEachIndexed { idx, mood ->
                ToggleButton(
                    checked = config.mood == mood,
                    onCheckedChange = { onSelectMood(mood) },
                    shapes = when (idx) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        HctMood.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = mood.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SchemeStyle.entries.forEachIndexed { idx, style ->
                ToggleButton(
                    checked = config.schemeStyle == style,
                    onCheckedChange = { onSelectSchemeStyle(style) },
                    shapes = when (idx) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        SchemeStyle.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = style.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomizerSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 5.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PreviewDesktopIconsOverlay(
    iconShape: ExpressiveIconShape,
    isDarkPlate: Boolean,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    val labelColor = if (isDarkPlate) Color.White else Color(0xFF1A1C1E)
    val shapeCompose = remember(iconShape) {
        val poly = iconShape.toRoundedPolygon()
        MorphPolygonShape(Morph(poly, poly), 0f)
    }
    val sampleColors = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
    )

    Column(
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier.padding(horizontal = (14f * scale).dp, vertical = (10f * scale).dp),
    ) {
        repeat(2) { rowIdx ->
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth(),
            ) {
                repeat(3) { colIdx ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size((44f * scale).dp)
                                .clip(shapeCompose)
                                .background(sampleColors[(rowIdx + colIdx) % sampleColors.size]),
                        )
                        Spacer(modifier = Modifier.height((3f * scale).dp))
                        Box(
                            modifier = Modifier
                                .width((28f * scale).dp)
                                .height((4f * scale).dp.coerceAtLeast(2.dp))
                                .clip(CircleShape)
                                .background(labelColor.copy(alpha = 0.45f)),
                        )
                    }
                }
            }
        }
    }
}

private fun extractSeedsFromUri(
    context: Context,
    uri: Uri,
    config: WallpaperConfig,
    density: Float,
): List<Int>? {
    val decoded = decodePreviewBitmapFromUri(context, uri, 540, 1200) ?: return null
    val metrics = CompositionMetrics(
        screenWidth = 540,
        screenHeight = 1200,
        density = density.coerceAtLeast(1f) * 0.5f,
        statusBarTopPx = 0f,
    )
    val cropped = WallpaperCompositor.cropPrimaryBitmap(decoded, config, metrics)
    val seeds = HctColorEngine.extractSeedColors(
        cropped,
        emphasizeBottomWindowBand = config.mode == WallpaperMode.EDITORIAL_WINDOW,
    )
    if (cropped !== decoded) {
        cropped.recycle()
    }
    decoded.recycle()
    return seeds
}

private fun decodePreviewBitmapFromUri(
    context: Context,
    uri: Uri,
    reqW: Int,
    reqH: Int,
): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = WallpaperCropMath.computeInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, opts)
    }
}.getOrNull()

private fun loadPreviewSourceBitmap(
    context: Context,
    config: WallpaperConfig,
    pendingUriString: String?,
    previewW: Int,
    previewH: Int,
): Bitmap? = when {
    !pendingUriString.isNullOrBlank() ->
        decodePreviewBitmapFromUri(context, Uri.parse(pendingUriString), previewW, previewH)
    !config.customImagePath.isNullOrBlank() && File(config.customImagePath).exists() ->
        runCatching {
            val opts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(config.customImagePath, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = WallpaperCropMath.computeInSampleSize(
                    opts.outWidth,
                    opts.outHeight,
                    previewW,
                    previewH,
                )
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(config.customImagePath, decodeOpts)
        }.getOrNull()
    else -> ProceduralWallpapers.render(config.proceduralId, previewW, previewH)
}
