package dev.decaf.launcher.ui.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctColorEngine
import dev.decaf.launcher.core.theme.HctMood
import dev.decaf.launcher.core.theme.MorphPolygonShape
import dev.decaf.launcher.core.theme.SchemeStyle
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import dev.decaf.launcher.core.wallpaper.ProceduralWallpapers
import dev.decaf.launcher.core.wallpaper.WallpaperConfig
import dev.decaf.launcher.core.wallpaper.WallpaperMode
import dev.decaf.launcher.core.wallpaper.WallpaperRepository
import dev.decaf.launcher.core.wallpaper.WindowAspectPreset
import dev.decaf.launcher.core.wallpaper.WindowBorderStyle
import dev.decaf.launcher.ui.feed.resolveModalSheetLightStatusBars
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WallpaperQuickSheet(
    wallpaperConfig: WallpaperConfig,
    launcherPrefs: LauncherPreferences,
    wallpaperRepository: WallpaperRepository,
    onUpdatePreferences: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    onDismiss: () -> Unit,
    backdropStatusBarIsLight: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val scope = rememberCoroutineScope()
    val containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    val sheetSurfaceIsLight = remember(containerColor) {
        !HctColorEngine.isDarkPlate(containerColor.toArgb())
    }
    val density = LocalDensity.current
    val statusBarHeightPx = WindowInsets.statusBars.getTop(density).toFloat()
    val dragHandleTolerancePx = with(density) { 8.dp.toPx() }
    var dragHandleTopInWindowPx by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    val sheetOffsetPx by remember(sheetState) {
        derivedStateOf {
            runCatching { sheetState.requireOffset() }.getOrElse { Float.POSITIVE_INFINITY }
        }
    }
    val isLightStatusBars = resolveModalSheetLightStatusBars(
        sheetOffsetPx = sheetOffsetPx,
        dragHandleTopInWindowPx = dragHandleTopInWindowPx,
        statusBarHeightPx = statusBarHeightPx,
        dragHandleTolerancePx = dragHandleTolerancePx,
        sheetSurfaceIsLight = sheetSurfaceIsLight,
        backdropStatusBarIsLight = backdropStatusBarIsLight,
    )

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                wallpaperRepository.importPickedImage(uri)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(
            topStart = DecafCornerTokens.ExtraLarge,
            topEnd = DecafCornerTokens.ExtraLarge,
        ),
        containerColor = containerColor,
        dragHandle = {
            Box(
                modifier = Modifier.onGloballyPositioned { coords ->
                    dragHandleTopInWindowPx = coords.positionInWindow().y
                },
            ) {
                BottomSheetDefaults.DragHandle()
            }
        },
        properties = ModalBottomSheetProperties(
            isAppearanceLightStatusBars = isLightStatusBars,
            isAppearanceLightNavigationBars = sheetSurfaceIsLight,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "视窗壁纸与桌面样式",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "壁纸来源",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("从相册选图")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                for (preset in ProceduralWallpapers.presets) {
                    val selected = wallpaperConfig.customImagePath == null &&
                        wallpaperConfig.proceduralId == preset.id
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(DecafCornerTokens.Large))
                            .clickable { wallpaperRepository.selectProceduralPreset(preset.id) }
                            .padding(4.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                                .background(
                                    Brush.verticalGradient(
                                        preset.colors.map { Color(it) },
                                    ),
                                )
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            2.5.dp,
                                            MaterialTheme.colorScheme.primary,
                                            RoundedCornerShape(DecafCornerTokens.Medium),
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已选中",
                                    tint = Color.White,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = preset.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            SectionTitle("构图模式")
            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                modifier = Modifier.fillMaxWidth(),
            ) {
                WallpaperMode.entries.forEachIndexed { idx, mode ->
                    ToggleButton(
                        checked = wallpaperConfig.mode == mode,
                        onCheckedChange = {
                            wallpaperRepository.updateConfig { it.copy(mode = mode) }
                        },
                        shapes = when (idx) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            WallpaperMode.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(mode.displayName, maxLines = 1)
                    }
                }
            }

            if (wallpaperConfig.mode == WallpaperMode.EDITORIAL_WINDOW) {
                Spacer(modifier = Modifier.height(12.dp))
                SectionTitle("视窗边界与画幅")
                Row(
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    WindowBorderStyle.entries.forEachIndexed { idx, border ->
                        ToggleButton(
                            checked = wallpaperConfig.borderStyle == border,
                            onCheckedChange = {
                                wallpaperRepository.updateConfig { it.copy(borderStyle = border) }
                            },
                            shapes = if (idx == 0) {
                                ButtonGroupDefaults.connectedLeadingButtonShapes()
                            } else {
                                ButtonGroupDefaults.connectedTrailingButtonShapes()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(border.displayName, maxLines = 1)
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
                            checked = wallpaperConfig.aspectPreset == preset,
                            onCheckedChange = {
                                wallpaperRepository.updateConfig { it.copy(aspectPreset = preset) }
                            },
                        ) {
                            Text(preset.displayName, maxLines = 1)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            SectionTitle("壁纸取色与底板情绪")
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
            ) {
                val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
                for (seed in wallpaperConfig.candidateSeeds.take(5)) {
                    val isSelected = seed == wallpaperConfig.selectedSeedArgb
                    val morphProgress by animateFloatAsState(
                        targetValue = if (isSelected) 1f else 0f,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                        label = "swatchMorph",
                    )
                    val swatchShape = remember(morphProgress) {
                        MorphPolygonShape(morph, morphProgress)
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clickable {
                                wallpaperRepository.updateConfig { it.copy(selectedSeedArgb = seed) }
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(swatchShape)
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

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                modifier = Modifier.fillMaxWidth(),
            ) {
                HctMood.entries.forEachIndexed { idx, mood ->
                    ToggleButton(
                        checked = wallpaperConfig.mood == mood,
                        onCheckedChange = {
                            wallpaperRepository.updateConfig { it.copy(mood = mood) }
                        },
                        shapes = when (idx) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            HctMood.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(mood.displayName, maxLines = 1)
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
                        checked = wallpaperConfig.schemeStyle == style,
                        onCheckedChange = {
                            wallpaperRepository.updateConfig { it.copy(schemeStyle = style) }
                        },
                        shapes = when (idx) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            SchemeStyle.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(style.displayName, maxLines = 1)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            SwitchRow(
                title = "底部固定 64% 毛玻璃渐变遮罩",
                subtitle = "任意壁纸与构图模式下均固定生效",
                checked = wallpaperConfig.fixed64FrostedMaskEnabled,
                onCheckedChange = { checked ->
                    wallpaperRepository.updateConfig { it.copy(fixed64FrostedMaskEnabled = checked) }
                },
            )
            SwitchRow(
                title = "副屏全屏动态模糊背景",
                subtitle = "左滑至副屏时平滑补齐全屏毛玻璃",
                checked = wallpaperConfig.secondaryBlurEnabled,
                onCheckedChange = { checked ->
                    wallpaperRepository.updateConfig { it.copy(secondaryBlurEnabled = checked) }
                },
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            SectionTitle("顶部时钟样式")
            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ClockStyleId.entries.forEachIndexed { idx, style ->
                    ToggleButton(
                        checked = launcherPrefs.clockStyle == style,
                        onCheckedChange = {
                            onUpdatePreferences { it.copy(clockStyle = style) }
                        },
                        shapes = when (idx) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            ClockStyleId.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(style.displayName, maxLines = 1)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            SectionTitle("图标几何遮罩")
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                for (shape in ExpressiveIconShape.entries) {
                    ToggleButton(
                        checked = launcherPrefs.iconShape == shape,
                        onCheckedChange = {
                            onUpdatePreferences { it.copy(iconShape = shape) }
                        },
                    ) {
                        Text(shape.label, maxLines = 1)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            SwitchRow(
                title = "隐藏桌面图标文字",
                subtitle = "保持网格行高不跳动；文件夹内部仍正常显示",
                checked = launcherPrefs.hideLabels,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(hideLabels = checked) }
                },
            )
            SwitchRow(
                title = "克制阻尼动效（Standard Motion）",
                subtitle = "关闭则使用默认 Material 3 Expressive 弹性物理",
                checked = launcherPrefs.preferStandardMotion,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(preferStandardMotion = checked) }
                },
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun SwitchRow(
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
            .padding(vertical = 8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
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
