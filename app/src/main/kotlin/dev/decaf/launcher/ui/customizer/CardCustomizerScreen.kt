package dev.decaf.launcher.ui.customizer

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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CardCustomizerScreen(
    renderBundle: WallpaperRenderBundle,
    launcherPreferences: LauncherPreferences,
    wallpaperRepository: WallpaperRepository,
    onUpdatePreferences: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialCardIndex: Int = 0,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val isSystemDark = isSystemInDarkTheme()

    val initialSnapshot = remember(renderBundle.config, launcherPreferences) {
        CustomizerSnapshot(
            wallpaperConfig = renderBundle.config,
            launcherPreferences = launcherPreferences,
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
            cancelAndRollback()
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

    var previewBundle by remember { mutableStateOf(renderBundle) }
    var cachedSourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isCropGestureActive by remember { mutableStateOf(false) }
    var cropSeedRevision by remember { mutableIntStateOf(0) }

    val statusTopInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val realStatusTopPx = with(density) { statusTopInsets.getTop(density).toFloat() }

    val pagerState = rememberPagerState(
        initialPage = initialCardIndex.coerceIn(0, 2),
        pageCount = { 3 },
    )

    DecafLauncherTheme(
        colorScheme = previewColorScheme,
        preferStandardMotion = draftPrefs.preferStandardMotion,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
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

                val previewRenderW = 540
                val previewRenderH = (previewRenderW / deviceAspectRatio).roundToInt().coerceIn(640, 1400)
                val previewRenderScale = previewRenderH.toFloat() / deviceHeightPx.toFloat()
                val previewMetrics = remember(
                    previewRenderW,
                    previewRenderH,
                    density.density,
                    realStatusTopPx,
                    previewRenderScale,
                ) {
                    CompositionMetrics(
                        screenWidth = previewRenderW,
                        screenHeight = previewRenderH,
                        density = density.density * previewRenderScale,
                        statusBarTopPx = realStatusTopPx * previewRenderScale,
                    )
                }

                LaunchedEffect(
                    draft.pendingPickedImageUri,
                    draftConfig.customImagePath,
                    draftConfig.proceduralId,
                    draftConfig.mode == WallpaperMode.SYSTEM_PASS_THROUGH,
                    previewRenderW,
                    previewRenderH,
                ) {
                    if (draftConfig.mode == WallpaperMode.SYSTEM_PASS_THROUGH) {
                        cachedSourceBitmap = null
                    } else {
                        cachedSourceBitmap = withContext(Dispatchers.IO) {
                            loadPreviewSourceBitmap(
                                context = context,
                                config = draftConfig,
                                pendingUriString = draft.pendingPickedImageUri,
                                previewW = previewRenderW,
                                previewH = previewRenderH,
                            )
                        }
                    }
                }

                LaunchedEffect(
                    cachedSourceBitmap,
                    draftConfig.mode,
                    draftConfig.borderStyle,
                    draftConfig.aspectPreset,
                    draftConfig.cropZoom,
                    draftConfig.cropOffsetX,
                    draftConfig.cropOffsetY,
                    draftConfig.selectedSeedArgb,
                    draftConfig.mood,
                    isSystemDark,
                    isCropGestureActive,
                    previewMetrics,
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

                    if (isCropGestureActive && draftConfig.mode != WallpaperMode.SYSTEM_PASS_THROUGH) {
                        val source = cachedSourceBitmap ?: return@LaunchedEffect
                        val fastResult = withContext(Dispatchers.Default) {
                            WallpaperCompositor.buildRenderBundle(
                                rawSource = source,
                                config = draftConfig,
                                metrics = previewMetrics,
                                isSystemDark = isSystemDark,
                                buildBlur = false,
                            )
                        }
                        previewBundle = fastResult.bundle.copy(
                            fullBlurImage = previewBundle.fullBlurImage,
                            fixed64BlurImage = previewBundle.fixed64BlurImage,
                            top36ComplementImage = previewBundle.top36ComplementImage,
                        )
                    }
                }

                LaunchedEffect(
                    cachedSourceBitmap,
                    draftConfig,
                    isSystemDark,
                    isCropGestureActive,
                    previewMetrics,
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
                            metrics = previewMetrics,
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
                        val cropped = WallpaperCompositor.cropPrimaryBitmap(source, activeConfig, previewMetrics)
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

                val collapsedSheetPx = deviceHeightPx * 0.36f
                val expandedSheetPx = deviceHeightPx * 0.52f
                val sheetRangePx = (expandedSheetPx - collapsedSheetPx).coerceAtLeast(1f)
                val sheetExpansion = remember { Animatable(0f) }
                val currentSheetHeightPx = collapsedSheetPx + sheetRangePx * sheetExpansion.value
                val currentSheetHeightDp = with(density) { currentSheetHeightPx.toDp() }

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

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(bottom = currentSheetHeightDp),
                ) {

                    CustomizerTopBar(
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

                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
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
                        val canCropPreview = draftConfig.mode != WallpaperMode.SYSTEM_PASS_THROUGH &&
                            !previewSecondaryPage &&
                            cachedSourceBitmap != null
                        val latestDraftState by rememberUpdatedState(draftState)
                        val latestSourceBitmap by rememberUpdatedState(cachedSourceBitmap)

                        Box(contentAlignment = Alignment.Center) {
                            Surface(
                                shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
                                tonalElevation = 6.dp,
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .size(cardWidthDp, cardHeightDp)
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
                                    ),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(
                                            canCropPreview,
                                            cardW,
                                            cardH,
                                            previewWindowHeightPx,
                                            previewStatusTopPx,
                                            previewScale,
                                            draftConfig.mode,
                                            draftConfig.borderStyle,
                                        ) {
                                            if (!canCropPreview) return@pointerInput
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
                                                                val src = latestSourceBitmap
                                                                if (src != null && (zoomChange != 1f || panChange != Offset.Zero)) {
                                                                    val cfg = latestDraftState.draft.wallpaperConfig
                                                                    val next = WallpaperCropMath.applyViewportGesture(
                                                                        currentZoom = cfg.cropZoom,
                                                                        currentOffsetX = cfg.cropOffsetX,
                                                                        currentOffsetY = cfg.cropOffsetY,
                                                                        srcWidth = src.width,
                                                                        srcHeight = src.height,
                                                                        viewportWidth = viewportSize.first,
                                                                        viewportHeight = viewportSize.second,
                                                                        panDeltaX = panChange.x,
                                                                        panDeltaY = panChange.y,
                                                                        zoomChange = zoomChange,
                                                                    )
                                                                    draftState = latestDraftState.setCropTransform(
                                                                        zoom = next.zoom,
                                                                        offsetX = next.offsetX,
                                                                        offsetY = next.offsetY,
                                                                    )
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
                                                        cropSeedRevision++
                                                    }
                                                }
                                            }
                                        },
                                ) {
                                    WallpaperBackdropLayer(
                                        bundle = previewBundle,
                                        statusBarTopPx = previewStatusTopPx,
                                        scrollProgressProvider = { previewScrollProgress },
                                        previewScale = previewScale,
                                    )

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
                                        onClickOverride = {
                                            scope.launch { pagerState.animateScrollToPage(0) }
                                        },
                                    )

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
                            }

                            if (draftConfig.mode != WallpaperMode.SYSTEM_PASS_THROUGH && draftConfig.hasCustomCrop) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                                    tonalElevation = 4.dp,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            draftState = draftState.resetCrop()
                                            cropSeedRevision++
                                        },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "重置构图",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "重置构图",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                                tonalElevation = 4.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .clip(CircleShape)
                                    .clickable { previewSecondaryPage = !previewSecondaryPage },
                            ) {
                                Text(
                                    text = if (previewSecondaryPage) "副屏模糊预览" else "主页预览",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(
                        topStart = DecafCornerTokens.ExtraLarge,
                        topEnd = DecafCornerTokens.ExtraLarge,
                    ),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 8.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(currentSheetHeightDp)
                        .nestedScroll(sheetNestedScroll),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                    ) {

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .pointerInput(sheetRangePx) {
                                    detectVerticalDragGestures(
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            val next = (sheetExpansion.value - dragAmount / sheetRangePx)
                                                .coerceIn(0f, 1f)
                                            scope.launch { sheetExpansion.snapTo(next) }
                                        },
                                        onDragEnd = { snapSheet() },
                                        onDragCancel = { snapSheet() },
                                    )
                                },
                        ) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            SheetCardTabs(
                                selectedIndex = pagerState.currentPage,
                                onSelectTab = { idx ->
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                },
                            )
                        }

                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            pageSpacing = 12.dp,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                        ) { page ->
                            Surface(
                                shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                when (page) {
                                    0 -> ClockStylesCardContent(
                                        selectedStyle = draftPrefs.clockStyle,
                                        selectedDialShape = draftConfig.clockDialShape,
                                        onSelectStyle = { style ->
                                            draftState = draftState.setClockStyle(style)
                                        },
                                        onSelectDialShape = { shape ->
                                            draftState = draftState.setClockDialShape(shape)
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
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CustomizerTopBar(
    syncTarget: WallpaperSyncTarget,
    hasChanges: Boolean,
    onSelectSyncTarget: (WallpaperSyncTarget) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        IconButton(onClick = onCancel) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "取消",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false),
        ) {
            WallpaperSyncTarget.entries.forEachIndexed { idx, target ->
                ToggleButton(
                    checked = syncTarget == target,
                    onCheckedChange = { onSelectSyncTarget(target) },
                    shapes = when (idx) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        WallpaperSyncTarget.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = target.label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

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
private fun SheetCardTabs(
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
) {
    val tabs = listOf(
        Triple(0, "时钟", Icons.Rounded.Schedule),
        Triple(1, "壁纸构图", Icons.Rounded.Wallpaper),
        Triple(2, "配色与模糊", Icons.Rounded.Palette),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((index, label, icon) in tabs) {
            val selected = index == selectedIndex
            val tint = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onSelectTab(index) }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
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
    onSelectStyle: (ClockStyleId) -> Unit,
    onSelectDialShape: (ExpressiveIconShape) -> Unit,
) {
    val rows = remember { ClockStyleId.entries.chunked(3) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = "原创可变字体时钟家族",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (rowItems in rows) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                                        MaterialTheme.colorScheme.surfaceContainerLow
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
                                .padding(8.dp),
                        ) {
                            ClockStyleThumbnail(
                                style = style,
                                dialShape = selectedDialShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = style.displayName,
                                style = MaterialTheme.typography.labelMedium.copy(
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
            Column(modifier = Modifier.padding(top = 14.dp)) {
                Text(
                    text = "表盘几何轮廓（液态形变）",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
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
                                    .size(42.dp)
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
                                        modifier = Modifier.size(18.dp),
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "壁纸来源与构图",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onPickPhoto) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (hasPendingPickedPhoto || config.customImagePath != null) "更换相册图" else "从相册选图")
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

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
                    modifier = Modifier.weight(1f),
                ) {
                    Text(mode.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        if (config.mode == WallpaperMode.EDITORIAL_WINDOW) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                modifier = Modifier.fillMaxWidth(),
            ) {
                WindowBorderStyle.entries.forEachIndexed { idx, border ->
                    ToggleButton(
                        checked = config.borderStyle == border,
                        onCheckedChange = { onSelectBorder(border) },
                        shapes = if (idx == 0) {
                            ButtonGroupDefaults.connectedLeadingButtonShapes()
                        } else {
                            ButtonGroupDefaults.connectedTrailingButtonShapes()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(border.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                for (preset in WindowAspectPreset.entries) {
                    ToggleButton(
                        checked = config.aspectPreset == preset,
                        onCheckedChange = { onSelectAspect(preset) },
                    ) {
                        Text(preset.displayName, maxLines = 1)
                    }
                }
            }
        } else if (config.mode == WallpaperMode.PORTRAIT_FULL_SCREEN) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "顶部 36% 清晰透出摄影主体，底部 64% 平滑叠加壁纸取色渐变遮罩",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "透出系统动态或第三方壁纸，底部与副屏遮罩自动适配半透明 Tonal Scrim",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "内置程序化渐变壁纸",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
            for (preset in ProceduralWallpapers.presets) {
                val selected = !hasPendingPickedPhoto &&
                    config.customImagePath == null &&
                    config.proceduralId == preset.id
                val cornerRadius by animateDpAsState(
                    targetValue = if (selected) DecafCornerTokens.LargeIncreased else DecafCornerTokens.Medium,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "presetCorner",
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(DecafCornerTokens.Large))
                        .clickable { onSelectPreset(preset.id) }
                        .padding(4.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(64.dp)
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
                            ),
                    ) {
                        if (selected) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(MorphPolygonShape(morph, 1f))
                                    .background(MaterialTheme.colorScheme.primary),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已选中",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = preset.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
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
            .padding(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "HCT 萃取种子色（每组 5 色）",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (totalPages > 1) {
                TextButton(
                    onClick = onCycleSwatchPage,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("换一组 ${swatchPage + 1}/$totalPages")
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                            .size(36.dp)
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

        Spacer(modifier = Modifier.height(10.dp))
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
                    modifier = Modifier.weight(1f),
                ) {
                    Text(style.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(8.dp))

        CustomizerSwitchRow(
            title = "底部固定 64% 毛玻璃渐变遮罩",
            subtitle = "任意壁纸源与构图模式下独立生效，平滑羽化至底部磨砂",
            checked = config.fixed64FrostedMaskEnabled,
            onCheckedChange = onToggleFixed64Blur,
        )
        CustomizerSwitchRow(
            title = "副屏全屏动态模糊背景",
            subtitle = "手指向左滑入副屏时按进度无缝补齐全屏毛玻璃",
            checked = config.secondaryBlurEnabled,
            onCheckedChange = onToggleSecondaryBlur,
        )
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
            .padding(vertical = 6.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
