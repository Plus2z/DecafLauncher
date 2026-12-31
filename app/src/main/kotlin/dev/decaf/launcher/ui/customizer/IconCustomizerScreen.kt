package dev.decaf.launcher.ui.customizer

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.data.workspace.WorkspaceCellItem
import dev.decaf.launcher.core.data.workspace.WorkspaceReconciler
import dev.decaf.launcher.core.data.workspace.WorkspaceUiState
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctColorEngine
import dev.decaf.launcher.core.theme.clipIconMask
import dev.decaf.launcher.core.theme.toComposeShape
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import dev.decaf.launcher.core.wallpaper.WallpaperCropMath
import dev.decaf.launcher.core.wallpaper.WallpaperRenderBundle
import dev.decaf.launcher.ui.clock.EditorialClockSlot
import dev.decaf.launcher.ui.wallpaper.WallpaperBackdropLayer
import dev.decaf.launcher.ui.workspace.AppIconGraphic
import dev.decaf.launcher.ui.workspace.FolderThumbnailGraphic
import dev.decaf.launcher.ui.workspace.computePageZeroContentTopPx
import dev.decaf.launcher.ui.workspace.computeWorkspaceDynamicPaddingDp
import dev.decaf.launcher.ui.workspace.computeWorkspaceVerticalGridMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IconCustomizerScreen(
    renderBundle: WallpaperRenderBundle,
    launcherPreferences: LauncherPreferences,
    workspaceState: WorkspaceUiState,
    appsRepository: LauncherAppsRepository,
    availablePacks: List<Pair<String, String>>,
    selectedPackPackage: String?,
    onSelectPack: (String?) -> Unit,
    onUpdatePreferences: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    useDrawerMode: Boolean = false,
    onUpdateUseDrawerMode: (Boolean) -> Unit = {},
    onBeforeLayoutCommit: (fromCols: Int, fromRows: Int, toCols: Int, toRows: Int, apply: () -> Unit) -> Unit = { _, _, _, _, apply -> apply() },
) {
    val density = LocalDensity.current
    val initialSnapshot = remember(
        renderBundle.config,
        launcherPreferences,
        selectedPackPackage,
        useDrawerMode,
    ) {
        CustomizerSnapshot(
            wallpaperConfig = renderBundle.config,
            launcherPreferences = launcherPreferences,
            iconPackPackage = selectedPackPackage,
            useDrawerMode = useDrawerMode,
        )
    }
    var draftState by remember { mutableStateOf(CustomizerDraftState(initial = initialSnapshot)) }
    val draftPrefs = draftState.draft.launcherPreferences
    val draftPackPackage = draftState.draft.iconPackPackage
    val draftUseDrawerMode = draftState.draft.useDrawerMode
    val draftGridPreset = draftPrefs.activeGridPreset(draftUseDrawerMode)
    val draftHideLabelsLocked = draftPrefs.isHideLabelsLocked(draftUseDrawerMode)
    val draftEffectiveHideLabels = draftPrefs.effectiveHideLabels(draftUseDrawerMode)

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

    val statusTopInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val realStatusTopPx = with(density) { statusTopInsets.getTop(density).toFloat() }

    val pageCount = workspaceState.pages.size.coerceAtLeast(1)
    val previewPagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })

    val surfaceColor = MaterialTheme.colorScheme.surface
    val isSurfaceLight = remember(surfaceColor) {
        !HctColorEngine.isDarkPlate(surfaceColor.toArgb())
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = isSurfaceLight
        controller.isAppearanceLightNavigationBars = isSurfaceLight
    }

    Surface(
        color = surfaceColor,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val backScale = 1f - 0.04f * predictiveBackProgress
                scaleX = backScale
                scaleY = backScale
            },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val deviceW = constraints.maxWidth.coerceAtLeast(360)
            val deviceH = constraints.maxHeight.coerceAtLeast(640)
            val deviceAspect = deviceW.toFloat() / deviceH.toFloat()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    IconButton(onClick = cancelAndRollback) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "取消",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = "图标与网格定制",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Button(
                        onClick = {
                            val result = draftState.commit()
                            val diff = result.diff
                            val committed = result.committedSnapshot
                            val applyCommit = {
                                if (diff.iconPrefsDirty) {
                                    onUpdatePreferences { committed.launcherPreferences }
                                }
                                if (diff.useDrawerModeDirty) {
                                    onUpdateUseDrawerMode(committed.useDrawerMode)
                                }
                                if (diff.iconPackDirty) {
                                    onSelectPack(committed.iconPackPackage)
                                }
                                onDismiss()
                            }
                            if (diff.gridPresetDirty || diff.useDrawerModeDirty) {
                                val fromPreset = initialSnapshot.launcherPreferences.activeGridPreset(
                                    initialSnapshot.useDrawerMode,
                                )
                                val toPreset = committed.launcherPreferences.activeGridPreset(
                                    committed.useDrawerMode,
                                )
                                onBeforeLayoutCommit(
                                    fromPreset.columns,
                                    fromPreset.rows,
                                    toPreset.columns,
                                    toPreset.rows,
                                    applyCommit,
                                )
                            } else {
                                applyCommit()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = if (draftState.hasUnsavedChanges) "保存" else "完成",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                BoxWithConstraints(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                ) {
                    val availW = constraints.maxWidth.toFloat().coerceAtLeast(100f)
                    val availH = constraints.maxHeight.toFloat().coerceAtLeast(120f)
                    var cardH = availH
                    var cardW = cardH * deviceAspect
                    if (cardW > availW) {
                        cardW = availW
                        cardH = cardW / deviceAspect
                    }
                    val cardWidthDp = with(density) { cardW.toDp() }
                    val cardHeightDp = with(density) { cardH.toDp() }
                    val previewScale = (cardH / deviceH.toFloat()).coerceIn(0.18f, 1f)
                    val previewWindowH = WallpaperCropMath.computeWindowHeight(
                        screenWidth = cardW.roundToInt(),
                        screenHeight = cardH.roundToInt(),
                        preset = renderBundle.config.aspectPreset,
                    ).toFloat()
                    val previewStatusTopPx = realStatusTopPx * previewScale
                    val scrollProgressProvider = remember(previewPagerState) {
                        {
                            (previewPagerState.currentPage + previewPagerState.currentPageOffsetFraction)
                                .coerceIn(0f, 1f)
                        }
                    }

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
                        Box(modifier = Modifier.fillMaxSize()) {
                            WallpaperBackdropLayer(
                                bundle = renderBundle,
                                statusBarTopPx = previewStatusTopPx,
                                scrollProgressProvider = scrollProgressProvider,
                                previewScale = previewScale,
                            )

                            EditorialClockSlot(
                                clockStyle = draftPrefs.clockStyle,
                                dialShape = renderBundle.config.clockDialShape,
                                windowHeightPx = previewWindowH,
                                statusBarTopPx = previewStatusTopPx,
                                isLightStatusRegion = renderBundle.isLightStatusBarIcons,
                                isLightBottomRegion = renderBundle.isLightWindowBottomRegion,
                                isScrolling = previewPagerState.isScrollInProgress,
                                scrollProgressProvider = scrollProgressProvider,
                                previewScale = previewScale,
                                clockOffsetX = draftPrefs.clockOffsetX,
                                clockOffsetY = draftPrefs.clockOffsetY,
                                onClickOverride = {},
                            )

                            HorizontalPager(
                                state = previewPagerState,
                                modifier = Modifier.fillMaxSize(),
                            ) { pageIndex ->
                                val pageItems = workspaceState.pages.getOrNull(pageIndex).orEmpty()
                                ScaledWorkspacePreviewPage(
                                    pageIndex = pageIndex,
                                    items = pageItems,
                                    columns = draftGridPreset.columns,
                                    rows = draftGridPreset.rows,
                                    appsRepository = appsRepository,
                                    iconShape = draftPrefs.iconShape,
                                    iconScale = draftPrefs.iconScale,
                                    hideLabels = draftEffectiveHideLabels,
                                    useDrawerMode = draftUseDrawerMode,
                                    isDarkPlate = renderBundle.isDarkPlate,
                                    previewScale = previewScale,
                                    statusBarTopPx = previewStatusTopPx,
                                    windowHeightPx = previewWindowH,
                                    clockStyle = draftPrefs.clockStyle,
                                )
                            }

                            if (pageCount > 1) {
                                val dotColor = if (renderBundle.isDarkPlate) Color.White else Color(0xFF1A1C1E)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 6.dp),
                                ) {
                                    repeat(pageCount.coerceAtMost(12)) { idx ->
                                        val active = idx == previewPagerState.currentPage
                                        Box(
                                            modifier = Modifier
                                                .size(if (active) 5.dp else 4.dp)
                                                .clip(CircleShape)
                                                .background(dotColor.copy(alpha = if (active) 0.9f else 0.3f)),
                                        )
                                    }
                                }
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
                        .weight(0.58f)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                    ) {

                        Text(
                            text = "桌面模式",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (draftUseDrawerMode) {
                                "标准抽屉：显示底部常驻栏；与无抽屉模式独立记忆网格"
                            } else {
                                "极简无抽屉：隐藏底部常驻栏；与抽屉模式独立记忆网格"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            ToggleButton(
                                checked = !draftUseDrawerMode,
                                onCheckedChange = {
                                    draftState = draftState.setUseDrawerMode(false)
                                },
                                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("极简无抽屉", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            ToggleButton(
                                checked = draftUseDrawerMode,
                                onCheckedChange = {
                                    draftState = draftState.setUseDrawerMode(true)
                                },
                                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("标准抽屉", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "桌面图标布局",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            DesktopGridPreset.entries.forEachIndexed { idx, preset ->
                                ToggleButton(
                                    checked = draftGridPreset == preset,
                                    onCheckedChange = {
                                        draftState = draftState.setGridPreset(preset)
                                    },
                                    shapes = when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        DesktopGridPreset.entries.lastIndex ->
                                            ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(preset.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "图标尺寸",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val activeTier = IconScaleTier.fromScale(draftPrefs.iconScale)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            IconScaleTier.entries.forEachIndexed { idx, tier ->
                                ToggleButton(
                                    checked = activeTier == tier,
                                    onCheckedChange = {
                                        draftState = draftState.setIconScale(tier.scale)
                                    },
                                    shapes = when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        IconScaleTier.entries.lastIndex ->
                                            ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(tier.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "图标几何遮罩",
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
                            for (shape in ExpressiveIconShape.entries) {
                                val selected = draftPrefs.iconShape == shape
                                val cornerDp by animateDpAsState(
                                    targetValue = if (selected) DecafCornerTokens.Large else DecafCornerTokens.Medium,
                                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                    label = "iconShapeCardCorner",
                                )
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(cornerDp))
                                        .background(
                                            if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainer
                                            },
                                        )
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                            },
                                            shape = RoundedCornerShape(cornerDp),
                                        )
                                        .clickable {
                                            draftState = draftState.setIconShape(shape)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    if (shape == ExpressiveIconShape.SYSTEM_DEFAULT) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(DecafCornerTokens.Small))
                                                .border(
                                                    width = if (selected) 2.dp else 1.5.dp,
                                                    color = if (selected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outline
                                                    },
                                                    shape = RoundedCornerShape(DecafCornerTokens.Small),
                                                ),
                                        ) {
                                            Icon(
                                                imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.CropFree,
                                                contentDescription = null,
                                                tint = if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    } else {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(shape.toComposeShape())
                                                .background(
                                                    if (selected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                                    },
                                                ),
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = shape.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !draftHideLabelsLocked) {
                                    draftState = draftState.setHideLabels(!draftPrefs.hideLabels)
                                }
                                .padding(vertical = 6.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "隐藏桌面图标文字",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (draftHideLabelsLocked) {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                Text(
                                    text = if (draftHideLabelsLocked) {
                                        "4×7 布局下已锁定隐藏图标文字"
                                    } else {
                                        "无字模式下图标垂直居中，文件夹内仍正常显示名称"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (draftHideLabelsLocked) {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = draftEffectiveHideLabels,
                                enabled = !draftHideLabelsLocked,
                                onCheckedChange = { draftState = draftState.setHideLabels(it) },
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "第三方图标包",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        IconPackGrid(
                            availablePacks = availablePacks,
                            selectedPackPackage = draftPackPackage,
                            onSelectPack = { pkg ->
                                draftState = draftState.selectIconPack(pkg)
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ScaledWorkspacePreviewPage(
    pageIndex: Int,
    items: List<WorkspaceCellItem>,
    columns: Int,
    rows: Int,
    appsRepository: LauncherAppsRepository,
    iconShape: ExpressiveIconShape,
    iconScale: Float,
    hideLabels: Boolean,
    useDrawerMode: Boolean,
    isDarkPlate: Boolean,
    previewScale: Float,
    statusBarTopPx: Float,
    windowHeightPx: Float = 0f,
    clockStyle: ClockStyleId = ClockStyleId.HORIZON_PILL,
) {
    val density = LocalDensity.current
    val labelColor = if (isDarkPlate) Color(0xFFF5F7F8) else Color(0xFF1A1C1E)
    val animatedScale by animateFloatAsState(
        targetValue = iconScale,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "previewIconScale",
    )
    val previewItems = remember(items, pageIndex, columns, rows) {
        val safeCols = columns.coerceAtLeast(1)
        val minRow = WorkspaceReconciler.minRowForPage(pageIndex, rows)
        val occupied = HashSet<Pair<Int, Int>>()
        val kept = ArrayList<Triple<WorkspaceCellItem, Int, Int>>(items.size)
        val overflow = ArrayList<WorkspaceCellItem>()
        for (item in items) {
            if (WorkspaceReconciler.isValidSlot(pageIndex, item.row, item.col, safeCols, rows) &&
                occupied.add(item.row to item.col)
            ) {
                kept += Triple(item, item.row, item.col)
            } else {
                overflow += item
            }
        }
        var cursorR = minRow
        var cursorC = 0
        for (item in overflow) {
            var placed = false
            while (cursorR < rows && !placed) {
                while (cursorC < safeCols && !placed) {
                    if (occupied.add(cursorR to cursorC)) {
                        kept += Triple(item, cursorR, cursorC)
                        placed = true
                    }
                    cursorC++
                }
                if (!placed) {
                    cursorC = 0
                    cursorR++
                }
            }
        }
        kept
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = (16f * previewScale).dp),
    ) {
        val safeCols = columns.coerceAtLeast(1)
        val baseIconDp = if (safeCols >= 4) 52.dp else 56.dp
        val availWidthDp = with(density) { (constraints.maxWidth / previewScale.coerceAtLeast(0.18f)).toDp().value }
        val statusTopDp = with(density) { (statusBarTopPx / previewScale.coerceAtLeast(0.18f)).toDp().value }
        val dynamicPadding = computeWorkspaceDynamicPaddingDp(
            availWidthDp = availWidthDp,
            columns = safeCols,
            visualIconDp = baseIconDp.value * iconScale,
            hideLabels = hideLabels,
            useDrawerMode = useDrawerMode,
            statusBarTopDp = statusTopDp,
            navBarBottomDp = 0f,
        )
        val topPadPx = with(density) { (dynamicPadding.topPaddingDp.value * previewScale).dp.toPx() }
        val bottomPadPx = with(density) { (dynamicPadding.bottomPaddingDp.value * previewScale).dp.toPx() }
        val availWidthPx = constraints.maxWidth.toFloat()
        val pageZeroContentTopPx = computePageZeroContentTopPx(
            windowHeightPx = windowHeightPx,
            clockStyle = clockStyle,
            density = density.density,
            scale = previewScale,
        )
        val verticalMetrics = computeWorkspaceVerticalGridMetrics(
            pageIndex = pageIndex,
            rows = rows,
            containerHeightPx = constraints.maxHeight.toFloat(),
            topPadPx = topPadPx,
            bottomPadPx = bottomPadPx,
            pageZeroContentTopPx = pageZeroContentTopPx,
        )

        val cellWidthPx = availWidthPx / safeCols
        val cellHeightPx = verticalMetrics.cellHeightPx
        val gridOriginTopPx = verticalMetrics.gridOriginTopPx

        val desiredIconDp = baseIconDp * animatedScale * previewScale
        val labelReserveDp = if (hideLabels) (12f * previewScale).dp else (28f * previewScale).dp
        val desiredCellDp = desiredIconDp + labelReserveDp
        val actualCellDp = with(density) { cellHeightPx.toDp() }
        val kFit = min(1f, actualCellDp / desiredCellDp)
        val finalIconDp = (desiredIconDp * kFit).coerceAtLeast(12.dp)

        val cellWidthDp = with(density) { cellWidthPx.toDp() }
        val cellHeightDp = with(density) { cellHeightPx.toDp() }

        for ((item, row, col) in previewItems) {
            key(item.id) {
                val xPx = (col * cellWidthPx).roundToInt()
                val yPx = (gridOriginTopPx + row * cellHeightPx).roundToInt()

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .offset { IntOffset(xPx, yPx) }
                        .size(cellWidthDp, cellHeightDp)
                        .padding(horizontal = (2f * previewScale).dp),
                ) {
                    when (item) {
                        is WorkspaceCellItem.AppItem -> {
                            AppIconGraphic(
                                entry = item.entry,
                                appsRepository = appsRepository,
                                modifier = Modifier
                                    .size(finalIconDp)
                                    .clipIconMask(iconShape),
                            )
                        }
                        is WorkspaceCellItem.FolderItem -> {
                            FolderThumbnailGraphic(
                                apps = item.apps,
                                appsRepository = appsRepository,
                                isDarkPlate = isDarkPlate,
                                modifier = Modifier.size(finalIconDp),
                            )
                        }
                    }
                    if (!hideLabels) {
                        Spacer(modifier = Modifier.height((2f * previewScale).dp))
                        val label = when (item) {
                            is WorkspaceCellItem.AppItem -> item.entry.label
                            is WorkspaceCellItem.FolderItem -> item.title
                        }
                        Text(
                            text = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = (12f * previewScale).coerceAtLeast(6f).sp,
                                lineHeight = (15f * previewScale).coerceAtLeast(8f).sp,
                                letterSpacing = (-0.02).em,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            color = labelColor,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        if (useDrawerMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = (10f * previewScale).dp)
                    .fillMaxWidth()
                    .height((42f * previewScale).dp)
                    .clip(RoundedCornerShape((21f * previewScale).dp))
                    .background(
                        if (isDarkPlate) {
                            Color.White.copy(alpha = 0.14f)
                        } else {
                            Color.Black.copy(alpha = 0.08f)
                        },
                    ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IconPackGrid(
    availablePacks: List<Pair<String, String>>,
    selectedPackPackage: String?,
    onSelectPack: (String?) -> Unit,
) {
    val entries: List<Pair<String?, String>> = remember(availablePacks) {
        listOf<Pair<String?, String>>(null to "系统默认") + availablePacks
    }
    val rows = remember(entries) { entries.chunked(3) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (rowItems in rows) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for ((pkg, label) in rowItems) {
                    val selected = pkg == selectedPackPackage
                    val cornerDp by animateDpAsState(
                        targetValue = if (selected) DecafCornerTokens.LargeIncreased else DecafCornerTokens.Medium,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                        label = "packCardCorner",
                    )
                    val cardShape = RoundedCornerShape(cornerDp)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(cardShape)
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                            )
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                },
                                shape = cardShape,
                            )
                            .clickable { onSelectPack(pkg) }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                    ) {
                        PackIconBadge(packageName = pkg)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                repeat(3 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        if (availablePacks.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(DecafCornerTokens.Medium),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "暂未检测到已安装的兼容第三方图标包，当前已启用系统默认图标。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun PackIconBadge(packageName: String?) {
    val context = LocalContext.current
    val appIconBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = packageName) {
        value = if (packageName == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val drawable = context.packageManager.getApplicationIcon(packageName)
                    val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, canvas.width, canvas.height)
                    drawable.draw(canvas)
                    bmp.asImageBitmap()
                }.getOrNull()
            }
        }
    }

    val bmp = appIconBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(DecafCornerTokens.Medium)),
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Icon(
                imageVector = if (packageName == null) Icons.Rounded.GridView else Icons.Rounded.Apps,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
