package dev.decaf.launcher.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import dev.decaf.launcher.core.theme.DecafCornerTokens

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DesktopLayoutSettingsSubScreen(
    settings: LauncherSettings,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onOpenIconCustomizer: () -> Unit,
    onBeforeLayoutSwitch: (fromCols: Int, fromRows: Int, toCols: Int, toRows: Int, apply: () -> Unit) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SettingsSectionCard(title = "桌面模式") {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = "两种模式独立记忆网格与布局，切换前自动备份当前桌面",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    DesktopModePreviewCard(
                        title = "极简无抽屉",
                        subtitle = "全部应用平铺桌面，无底部常驻栏",
                        isDrawerPreview = false,
                        selected = !settings.useDrawerMode,
                        onClick = {
                            if (!settings.useDrawerMode) return@DesktopModePreviewCard
                            val fromPreset = settings.activeGridPreset
                            val toPreset = settings.minimalGridPreset
                            onBeforeLayoutSwitch(
                                fromPreset.columns,
                                fromPreset.rows,
                                toPreset.columns,
                                toPreset.rows,
                            ) {
                                onUpdateSettings { it.withUseDrawerMode(false) }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    DesktopModePreviewCard(
                        title = "标准抽屉",
                        subtitle = "底部常驻栏配合独立应用抽屉",
                        isDrawerPreview = true,
                        selected = settings.useDrawerMode,
                        onClick = {
                            if (settings.useDrawerMode) return@DesktopModePreviewCard
                            val fromPreset = settings.activeGridPreset
                            val toPreset = settings.drawerGridPreset
                            onBeforeLayoutSwitch(
                                fromPreset.columns,
                                fromPreset.rows,
                                toPreset.columns,
                                toPreset.rows,
                            ) {
                                onUpdateSettings { it.withUseDrawerMode(true) }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        SettingsSectionCard(title = "桌面网格") {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    text = "桌面图标布局",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (settings.isHideLabelsLocked) {
                        "当前模式使用 ${settings.activeGridPreset.label} 网格（4×7 下自动隐藏图标文字）"
                    } else {
                        "当前模式使用 ${settings.activeGridPreset.label} 网格；切换桌面模式时自动恢复对应布局"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    DesktopGridPreset.entries.forEachIndexed { idx, preset ->
                        ToggleButton(
                            checked = settings.activeGridPreset == preset,
                            onCheckedChange = {
                                val currentPreset = settings.activeGridPreset
                                if (currentPreset == preset) return@ToggleButton
                                onBeforeLayoutSwitch(
                                    currentPreset.columns,
                                    currentPreset.rows,
                                    preset.columns,
                                    preset.rows,
                                ) {
                                    onUpdateSettings { it.withActiveGridPreset(preset) }
                                }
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
            }
        }

        SettingsSectionCard(title = "应用排布与外观") {
            if (settings.useDrawerMode) {
                SettingsSwitchRow(
                    title = "新装应用自动添加到桌面",
                    subtitle = "安装新应用后自动补录至桌面末页空位",
                    checked = settings.autoAddNewApps,
                    onCheckedChange = { autoAdd ->
                        onUpdateSettings { it.copy(autoAddNewApps = autoAdd) }
                    },
                )
            } else {
                SettingsInfoBanner(
                    text = "极简无抽屉模式下所有新装应用会自动展示在桌面，切换至「标准抽屉」后可按需关闭自动添加。",
                )
            }
            SettingsRowDivider()
            SettingsNavigationRow(
                icon = Icons.Rounded.Palette,
                title = "外观与图标定制",
                subtitle = "实时预览图标尺寸倍率、几何遮罩与第三方图标包",
                onClick = onOpenIconCustomizer,
            )
        }
    }
}

@Composable
private fun DesktopModePreviewCard(
    title: String,
    subtitle: String,
    isDrawerPreview: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(DecafCornerTokens.Large)
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    }
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f)
    }
    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier
            .clip(shape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = shape,
            )
            .clickable(onClick = onClick),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(8.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                            ),
                    )
                    val cols = if (isDrawerPreview) 4 else 3
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        repeat(cols) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                            )
                        }
                    }
                    if (isDrawerPreview) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                        )
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            repeat(3) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                )
                            }
                        }
                    }
                }
                if (selected) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun GestureSettingsSubScreen(
    settings: LauncherSettings,
    isAccessibilityEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onRestoreSwipeUpDrawer: () -> Unit,
    onEditGestureTrigger: (GestureTrigger) -> Unit,
) {
    val apiLevel = Build.VERSION.SDK_INT
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SettingsSectionCard(title = "无障碍服务") {
            AccessibilityPermissionRow(
                isEnabled = isAccessibilityEnabled,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            )
        }

        SettingsSectionCard(title = "触发动作") {
            if (settings.isMissingDrawerTrigger) {
                MissingDrawerTriggerHint(
                    onRestoreSwipeUpDrawer = onRestoreSwipeUpDrawer,
                )
                SettingsRowDivider()
            }
            GestureTrigger.entries.forEachIndexed { index, trigger ->
                if (index > 0) {
                    SettingsRowDivider()
                }
                val effectiveAction = settings.effectiveActionFor(trigger = trigger, apiLevel = apiLevel)
                val needsAuth = effectiveAction.requiresAccessibilityService && !isAccessibilityEnabled
                GestureBindingRow(
                    title = trigger.displayLabel,
                    actionLabel = effectiveAction.displayLabel,
                    needsAccessibilityAuth = needsAuth,
                    onClick = { onEditGestureTrigger(trigger) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FeedAndSearchSettingsSubScreen(
    settings: LauncherSettings,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onOpenWeatherCityDialog: () -> Unit,
) {
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SettingsSectionCard(title = "负一屏信息流") {
            SettingsSwitchRow(
                title = "启用负一屏",
                subtitle = "主页向右滑进入卡片信息流",
                checked = settings.enableMinusOneFeed,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(enableMinusOneFeed = enabled) }
                },
            )
            AnimatedVisibility(
                visible = settings.enableMinusOneFeed,
                enter = fadeIn(effectsSpec) + expandVertically(spatialSpec),
                exit = fadeOut(effectsSpec) + shrinkVertically(spatialSpec),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsRowDivider()
                    SettingsSwitchRow(
                        title = "天气数据源",
                        subtitle = "在负一屏头部展示实时天气与简报，也可在负一屏长按头部调整",
                        checked = settings.weatherEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(weatherEnabled = enabled) }
                        },
                    )
                    SettingsRowDivider()
                    SettingsNavigationRow(
                        icon = Icons.Rounded.WbSunny,
                        title = "天气城市",
                        subtitle = if (settings.weatherEnabled) {
                            "当前城市：${settings.weatherCity}"
                        } else {
                            "当前城市：${settings.weatherCity}（天气卡片已关闭）"
                        },
                        enabled = settings.weatherEnabled,
                        onClick = onOpenWeatherCityDialog,
                    )
                }
            }
        }

        SettingsSectionCard(title = "全局搜索") {
            SettingsSwitchRow(
                title = "搜索空白页显示最近应用",
                subtitle = "打开全局搜索时在空白页顶部展示最近启动的应用快捷行",
                checked = settings.showRecentAppsInSearch,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(showRecentAppsInSearch = enabled) }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MoreSettingsSubScreen(
    settings: LauncherSettings,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onRequestResetSettings: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SettingsSectionCard(title = "动效与显示") {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    text = "动效风格",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (settings.preferStandardMotion) {
                        "Standard 克制：高阻尼平稳落位，减少弹性幅度和动态刺激"
                    } else {
                        "Expressive 默认：Material 3 物理欠阻尼弹簧，轻盈灵动"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ToggleButton(
                        checked = !settings.preferStandardMotion,
                        onCheckedChange = {
                            onUpdateSettings { it.copy(preferStandardMotion = false) }
                        },
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Expressive", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    ToggleButton(
                        checked = settings.preferStandardMotion,
                        onCheckedChange = {
                            onUpdateSettings { it.copy(preferStandardMotion = true) }
                        },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Standard", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            SettingsRowDivider()
            SettingsSwitchRow(
                title = "允许桌面旋转",
                subtitle = "随设备方向或折叠态自动切换横竖屏布局",
                checked = settings.allowRotation,
                onCheckedChange = { allow ->
                    onUpdateSettings { it.copy(allowRotation = allow) }
                },
            )
        }

        SettingsSectionCard(title = "重置") {
            SettingsNavigationRow(
                icon = Icons.Rounded.SettingsBackupRestore,
                title = "恢复默认桌面设置",
                subtitle = "重置手势、布局模式、负一屏与偏好，保留已保存的布局备份",
                isDestructive = true,
                onClick = onRequestResetSettings,
            )
        }
    }
}
