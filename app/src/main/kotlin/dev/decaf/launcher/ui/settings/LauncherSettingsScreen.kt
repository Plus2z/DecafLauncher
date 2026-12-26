package dev.decaf.launcher.ui.settings

import android.app.Activity
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.decaf.launcher.core.accessibility.DecafGestureAccessibilityService
import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.HctColorEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

private val PRESET_WEATHER_CITIES = listOf("上海", "北京", "广州", "深圳", "杭州", "成都")

@Composable
fun LauncherSettingsScreen(
    settingsStore: LauncherSettingsStore,
    onOpenWallpaperCustomizer: () -> Unit,
    onOpenIconCustomizer: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    backupCount: Int = 0,
    onOpenBackupManager: () -> Unit = {},
    onBeforeLayoutSwitch: (fromCols: Int, fromRows: Int, toCols: Int, toRows: Int, apply: () -> Unit) -> Unit = { _, _, _, _, apply -> apply() },
) {
    val settings by settingsStore.settings.collectAsStateWithLifecycle()
    LauncherSettingsScreen(
        settings = settings,
        onUpdateSettings = settingsStore::update,
        onOpenWallpaperCustomizer = onOpenWallpaperCustomizer,
        onOpenIconCustomizer = onOpenIconCustomizer,
        onDismiss = onDismiss,
        modifier = modifier,
        backupCount = backupCount,
        onOpenBackupManager = onOpenBackupManager,
        onBeforeLayoutSwitch = onBeforeLayoutSwitch,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun LauncherSettingsScreen(
    settings: LauncherSettings,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onOpenWallpaperCustomizer: () -> Unit,
    onOpenIconCustomizer: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    backupCount: Int = 0,
    onOpenBackupManager: () -> Unit = {},
    onBeforeLayoutSwitch: (fromCols: Int, fromRows: Int, toCols: Int, toRows: Int, apply: () -> Unit) -> Unit = { _, _, _, _, apply -> apply() },
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isAccessibilityEnabled by remember {
        mutableStateOf(DecafGestureAccessibilityService.isEnabled(context))
    }
    var pendingAccessibilityPromptTitle by remember { mutableStateOf<String?>(null) }
    var editingGestureTrigger by remember { mutableStateOf<GestureTrigger?>(null) }
    var showWeatherCityDialog by remember { mutableStateOf(false) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAccessibilityEnabled = DecafGestureAccessibilityService.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    PredictiveBackHandler(enabled = true) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress
            }
            predictiveBackProgress = 0f
            onDismiss()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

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
                val p = predictiveBackProgress.coerceIn(0f, 1f)
                val scale = 1f - 0.05f * p
                scaleX = scale
                scaleY = scale
                translationX = p * 36.dp.toPx()
                alpha = (1f - 0.2f * p).coerceIn(0f, 1f)
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)),
        ) {

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "桌面设置",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {

                SettingsSectionCard(title = "常规交互") {
                    SettingsSwitchRow(
                        title = "启用负一屏",
                        subtitle = "主页向右滑进入卡片信息流",
                        checked = settings.enableMinusOneFeed,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(enableMinusOneFeed = enabled) }
                        },
                    )
                    SettingsRowDivider()
                    SettingsSwitchRow(
                        title = "搜索空白页显示最近应用",
                        subtitle = "打开全局搜索时在空白页顶部展示最近启动的应用快捷行",
                        checked = settings.showRecentAppsInSearch,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(showRecentAppsInSearch = enabled) }
                        },
                    )
                    SettingsRowDivider()
                    SettingsSwitchRow(
                        title = "启用桌面小组件",
                        subtitle = "允许在主屏网格与负一屏托管第三方小组件",
                        checked = settings.enableWidgets,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(enableWidgets = enabled) }
                        },
                    )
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

                SettingsSectionCard(title = "桌面手势") {
                    if (settings.isMissingDrawerTrigger) {
                        MissingDrawerTriggerHint(
                            onRestoreSwipeUpDrawer = {
                                onUpdateSettings {
                                    it.withGestureAction(GestureTrigger.SWIPE_UP, GestureAction.OPEN_APP_DRAWER)
                                }
                            },
                        )
                        SettingsRowDivider()
                    }
                    val apiLevel = Build.VERSION.SDK_INT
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
                            onClick = { editingGestureTrigger = trigger },
                        )
                    }
                }

                SettingsSectionCard(title = "外观与布局") {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(
                            text = "桌面布局模式",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (settings.useDrawerMode) {
                                "标准抽屉：显示底部常驻栏与独立上滑应用抽屉（独立记忆网格）"
                            } else {
                                "极简无抽屉：无底部常驻栏，全部应用平铺桌面各页（独立记忆网格）"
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
                                checked = !settings.useDrawerMode,
                                onCheckedChange = {
                                    if (!settings.useDrawerMode) return@ToggleButton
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
                                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("极简无抽屉", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            ToggleButton(
                                checked = settings.useDrawerMode,
                                onCheckedChange = {
                                    if (settings.useDrawerMode) return@ToggleButton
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
                                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("标准抽屉", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    SettingsRowDivider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(
                            text = "桌面图标布局",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "当前模式使用 ${settings.activeGridPreset.label} 网格；切换抽屉模式时自动恢复对应布局",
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

                    SettingsRowDivider()
                    SettingsSwitchRow(
                        title = "隐藏桌面图标文字",
                        subtitle = if (settings.isHideLabelsLocked) {
                            "4×7 布局下已锁定隐藏图标文字"
                        } else {
                            "隐藏图标名称并在单元格内垂直居中"
                        },
                        checked = settings.effectiveHideLabels,
                        enabled = !settings.isHideLabelsLocked,
                        badgeText = if (settings.isHideLabelsLocked) "已锁定" else null,
                        onCheckedChange = { hide ->
                            onUpdateSettings { it.copy(hideLabels = hide) }
                        },
                    )
                    SettingsRowDivider()
                    SettingsSwitchRow(
                        title = "新装应用自动添加到桌面",
                        subtitle = if (settings.useDrawerMode) {
                            "安装新应用后自动补录至桌面末页空位"
                        } else {
                            "极简无抽屉模式下全部应用默认显示在桌面；切换至「标准抽屉」后可按需关闭"
                        },
                        checked = if (settings.useDrawerMode) settings.autoAddNewApps else true,
                        enabled = settings.useDrawerMode,
                        onCheckedChange = { autoAdd ->
                            onUpdateSettings { it.copy(autoAddNewApps = autoAdd) }
                        },
                    )
                    SettingsRowDivider()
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
                    SettingsNavigationRow(
                        icon = Icons.Rounded.Wallpaper,
                        title = "壁纸与视窗定制",
                        subtitle = "视窗构图、内置时钟样式与 HCT 动态色盘",
                        onClick = onOpenWallpaperCustomizer,
                    )
                    SettingsRowDivider()
                    SettingsNavigationRow(
                        icon = Icons.Rounded.Palette,
                        title = "图标与遮罩定制",
                        subtitle = "图标尺寸倍率、几何遮罩形状与第三方图标包",
                        onClick = onOpenIconCustomizer,
                    )
                }

                SettingsSectionCard(title = "权限与数据") {
                    SettingsNavigationRow(
                        icon = Icons.Rounded.Backup,
                        title = "桌面布局与配置备份",
                        subtitle = if (backupCount > 0) {
                            "已保存 $backupCount 份备份 · 切换布局前自动备份"
                        } else {
                            "备份与恢复桌面布局及设置，切换布局前自动备份"
                        },
                        onClick = onOpenBackupManager,
                    )
                    SettingsRowDivider()
                    AccessibilityPermissionRow(
                        isEnabled = isAccessibilityEnabled,
                        onOpenAccessibilitySettings = {
                            DecafGestureAccessibilityService.openSettings(context)
                        },
                    )
                    SettingsRowDivider()
                    SettingsSwitchRow(
                        title = "天气数据源",
                        subtitle = "在负一屏与桌面卡片流中展示实时天气与简报",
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
                        onClick = { showWeatherCityDialog = true },
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 16.dp),
                ) {
                    TextButton(
                        onClick = {
                            onUpdateSettings { LauncherSettings() }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SettingsBackupRestore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("恢复默认桌面设置")
                    }
                }
            }
        }
    }

    editingGestureTrigger?.let { trigger ->
        val apiLevel = Build.VERSION.SDK_INT
        val availableActions = remember(settings.useDrawerMode, apiLevel) {
            GestureAction.availableActions(
                useDrawerMode = settings.useDrawerMode,
                apiLevel = apiLevel,
            )
        }
        GestureActionPickerDialog(
            trigger = trigger,
            selectedAction = settings.effectiveActionFor(trigger = trigger, apiLevel = apiLevel),
            availableActions = availableActions,
            isAccessibilityEnabled = isAccessibilityEnabled,
            onDismiss = { editingGestureTrigger = null },
            onSelectAction = { selectedAction ->
                onUpdateSettings { it.withGestureAction(trigger, selectedAction) }
                editingGestureTrigger = null
                if (selectedAction.requiresAccessibilityService && !isAccessibilityEnabled) {
                    pendingAccessibilityPromptTitle = "${trigger.displayLabel} · ${selectedAction.displayLabel}"
                }
            },
        )
    }

    pendingAccessibilityPromptTitle?.let { featureTitle ->
        AlertDialog(
            onDismissRequest = { pendingAccessibilityPromptTitle = null },
            title = { Text("开启可选无障碍手势服务") },
            text = {
                Text(
                    "「$featureTitle」需要系统无障碍全局动作权限才能生效。" +
                        "该服务仅用于执行锁屏、展开通知栏与快捷设置、最近任务、电源菜单及截屏等系统动作，不读取屏幕文字与任何个人数据；" +
                        "若暂不开启，桌面其余功能仍可正常使用。",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingAccessibilityPromptTitle = null
                        DecafGestureAccessibilityService.openSettings(context)
                    },
                ) {
                    Text("前往系统设置")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAccessibilityPromptTitle = null }) {
                    Text("暂不开启")
                }
            },
        )
    }

    if (showWeatherCityDialog) {
        WeatherCityPickerDialog(
            currentCity = settings.weatherCity,
            onDismiss = { showWeatherCityDialog = false },
            onConfirmCity = { city ->
                onUpdateSettings { it.copy(weatherCity = city) }
                showWeatherCityDialog = false
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
        Surface(
            shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
                ),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content,
            )
        }
    }
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f),
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    badgeText: String? = null,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    },
                )
                if (badgeText != null) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                },
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AccessibilityPermissionRow(
    isEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenAccessibilitySettings)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                .background(
                    if (isEnabled) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                ),
        ) {
            Icon(
                imageVector = Icons.Rounded.Accessibility,
                contentDescription = null,
                tint = if (isEnabled) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "无障碍手势权限",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val statusContainerColor = if (isEnabled) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                }
                val statusTextColor = if (isEnabled) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(statusContainerColor)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    if (isEnabled) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = statusTextColor,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    Text(
                        text = if (isEnabled) "已授权" else "未开启",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusTextColor,
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "仅用于锁屏、通知栏、快捷设置、最近任务、电源菜单与截屏等手势，绝不检索屏幕内容，点击前往系统设置",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeatherCityPickerDialog(
    currentCity: String,
    onDismiss: () -> Unit,
    onConfirmCity: (String) -> Unit,
) {
    var cityInput by remember(currentCity) { mutableStateOf(currentCity) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置天气城市") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = cityInput,
                    onValueChange = { cityInput = it.take(LauncherSettings.MAX_CITY_LENGTH) },
                    label = { Text("城市名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PRESET_WEATHER_CITIES.forEach { preset ->
                        FilterChip(
                            selected = cityInput.trim() == preset,
                            onClick = { cityInput = preset },
                            label = { Text(preset) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sanitized = cityInput.trim().ifEmpty { LauncherSettings.DEFAULT_WEATHER_CITY }
                    onConfirmCity(sanitized)
                },
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun GestureBindingRow(
    title: String,
    actionLabel: String,
    needsAccessibilityAuth: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (needsAccessibilityAuth) {
                    Text(
                        text = "未授权",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (needsAccessibilityAuth) {
                    "$actionLabel（需开启无障碍手势服务）"
                } else {
                    actionLabel
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MissingDrawerTriggerHint(
    onRestoreSwipeUpDrawer: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(DecafCornerTokens.Medium),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = "当前标准抽屉模式未绑定「打开应用抽屉」手势，建议至少保留一个触发入口。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            TextButton(onClick = onRestoreSwipeUpDrawer) {
                Text("将空白处上滑设为打开应用抽屉")
            }
        }
    }
}

@Composable
private fun GestureActionPickerDialog(
    trigger: GestureTrigger,
    selectedAction: GestureAction,
    availableActions: List<GestureAction>,
    isAccessibilityEnabled: Boolean,
    onDismiss: () -> Unit,
    onSelectAction: (GestureAction) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(trigger.displayLabel) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                availableActions.forEach { action ->
                    val showAuthTag = action.requiresAccessibilityService && !isAccessibilityEnabled
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                            .clickable { onSelectAction(action) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                    ) {
                        RadioButton(
                            selected = action == selectedAction,
                            onClick = { onSelectAction(action) },
                        )
                        Text(
                            text = action.displayLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (showAuthTag) {
                            Text(
                                text = "未授权",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        },
    )
}
