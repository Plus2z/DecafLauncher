package dev.decaf.launcher.ui.settings

import android.app.Activity
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.decaf.launcher.core.accessibility.DecafGestureAccessibilityService
import dev.decaf.launcher.core.theme.HctColorEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

internal enum class SettingsDestination(val title: String) {
    HOME("桌面设置"),
    DESKTOP_LAYOUT("桌面模式与布局"),
    GESTURES("桌面手势"),
    FEED_AND_SEARCH("负一屏与搜索"),
    MORE("更多设置"),
}

@Composable
fun LauncherSettingsScreen(
    settingsStore: LauncherSettingsStore,
    onOpenWallpaperCustomizer: () -> Unit = {},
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

@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LauncherSettingsScreen(
    settings: LauncherSettings,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onOpenWallpaperCustomizer: () -> Unit = {},
    onOpenIconCustomizer: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    backupCount: Int = 0,
    onOpenBackupManager: () -> Unit = {},
    onBeforeLayoutSwitch: (fromCols: Int, fromRows: Int, toCols: Int, toRows: Int, apply: () -> Unit) -> Unit = { _, _, _, _, apply -> apply() },
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var destination by remember { mutableStateOf(SettingsDestination.HOME) }
    var isAccessibilityEnabled by remember {
        mutableStateOf(DecafGestureAccessibilityService.isEnabled(context))
    }
    var pendingAccessibilityPromptTitle by remember { mutableStateOf<String?>(null) }
    var editingGestureTrigger by remember { mutableStateOf<GestureTrigger?>(null) }
    var showWeatherCityDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }

    val latestDestination by rememberUpdatedState(destination)
    val latestOnDismiss by rememberUpdatedState(onDismiss)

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
            if (latestDestination != SettingsDestination.HOME) {
                destination = SettingsDestination.HOME
            } else {
                latestOnDismiss()
            }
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

    val isAtRoot = destination == SettingsDestination.HOME
    val spatialOffsetSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effectsAlphaSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Surface(
        color = surfaceColor,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                if (isAtRoot) {
                    val p = predictiveBackProgress.coerceIn(0f, 1f)
                    val scale = 1f - 0.05f * p
                    scaleX = scale
                    scaleY = scale
                    translationX = p * 36.dp.toPx()
                    alpha = (1f - 0.2f * p).coerceIn(0f, 1f)
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)),
        ) {
            SettingsTopBar(
                title = destination.title,
                onBack = {
                    if (destination != SettingsDestination.HOME) {
                        destination = SettingsDestination.HOME
                    } else {
                        onDismiss()
                    }
                },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        if (!isAtRoot) {
                            val p = predictiveBackProgress.coerceIn(0f, 1f)
                            translationX = p * 48.dp.toPx()
                            alpha = (1f - 0.15f * p).coerceIn(0f, 1f)
                        }
                    },
            ) {
                AnimatedContent(
                    targetState = destination,
                    transitionSpec = {
                        val forward = initialState == SettingsDestination.HOME &&
                            targetState != SettingsDestination.HOME
                        if (forward) {
                            (slideInHorizontally(spatialOffsetSpec) { it / 4 } + fadeIn(effectsAlphaSpec)) togetherWith
                                (slideOutHorizontally(spatialOffsetSpec) { -it / 8 } + fadeOut(effectsAlphaSpec))
                        } else {
                            (slideInHorizontally(spatialOffsetSpec) { -it / 8 } + fadeIn(effectsAlphaSpec)) togetherWith
                                (slideOutHorizontally(spatialOffsetSpec) { it / 4 } + fadeOut(effectsAlphaSpec))
                        }
                    },
                    label = "settingsNavigation",
                ) { target ->
                    when (target) {
                        SettingsDestination.HOME -> SettingsHomeContent(
                            settings = settings,
                            isAccessibilityEnabled = isAccessibilityEnabled,
                            backupCount = backupCount,
                            onUpdateSettings = onUpdateSettings,
                            onNavigate = { destination = it },
                            onOpenBackupManager = onOpenBackupManager,
                        )
                        SettingsDestination.DESKTOP_LAYOUT -> DesktopLayoutSettingsSubScreen(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                            onOpenIconCustomizer = onOpenIconCustomizer,
                            onBeforeLayoutSwitch = onBeforeLayoutSwitch,
                        )
                        SettingsDestination.GESTURES -> GestureSettingsSubScreen(
                            settings = settings,
                            isAccessibilityEnabled = isAccessibilityEnabled,
                            onOpenAccessibilitySettings = {
                                DecafGestureAccessibilityService.openSettings(context)
                            },
                            onRestoreSwipeUpDrawer = {
                                onUpdateSettings {
                                    it.withGestureAction(GestureTrigger.SWIPE_UP, GestureAction.OPEN_APP_DRAWER)
                                }
                            },
                            onEditGestureTrigger = { editingGestureTrigger = it },
                        )
                        SettingsDestination.FEED_AND_SEARCH -> FeedAndSearchSettingsSubScreen(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                            onOpenWeatherCityDialog = { showWeatherCityDialog = true },
                        )
                        SettingsDestination.MORE -> MoreSettingsSubScreen(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                            onRequestResetSettings = { showResetConfirmDialog = true },
                        )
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

    if (showResetConfirmDialog) {
        ResetSettingsConfirmDialog(
            onDismiss = { showResetConfirmDialog = false },
            onConfirm = {
                showResetConfirmDialog = false
                onUpdateSettings { LauncherSettings() }
            },
        )
    }
}

@Composable
private fun SettingsHomeContent(
    settings: LauncherSettings,
    isAccessibilityEnabled: Boolean,
    backupCount: Int,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onNavigate: (SettingsDestination) -> Unit,
    onOpenBackupManager: () -> Unit,
) {
    val apiLevel = Build.VERSION.SDK_INT
    val gestureBadge = resolveGestureBadgeText(
        settings = settings,
        isAccessibilityEnabled = isAccessibilityEnabled,
        apiLevel = apiLevel,
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SettingsSectionCard(title = "桌面与布局") {
            SettingsNavigationRow(
                icon = Icons.Rounded.GridView,
                title = "桌面模式与布局",
                subtitle = buildDesktopLayoutSummary(settings),
                onClick = { onNavigate(SettingsDestination.DESKTOP_LAYOUT) },
            )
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
                title = "启用桌面小组件",
                subtitle = "允许在主屏网格与负一屏托管第三方小组件",
                checked = settings.enableWidgets,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(enableWidgets = enabled) }
                },
            )
        }

        SettingsSectionCard(title = "交互与扩展") {
            SettingsNavigationRow(
                icon = Icons.Rounded.TouchApp,
                title = "桌面手势",
                subtitle = buildGestureSectionSummary(settings = settings, apiLevel = apiLevel),
                badgeText = gestureBadge,
                onClick = { onNavigate(SettingsDestination.GESTURES) },
            )
            SettingsRowDivider()
            SettingsNavigationRow(
                icon = Icons.Rounded.Dashboard,
                title = "负一屏与搜索",
                subtitle = buildFeedAndSearchSummary(settings),
                onClick = { onNavigate(SettingsDestination.FEED_AND_SEARCH) },
            )
        }

        SettingsSectionCard(title = "数据与高级") {
            SettingsNavigationRow(
                icon = Icons.Rounded.Backup,
                title = "备份与恢复",
                subtitle = buildBackupSummary(backupCount),
                onClick = onOpenBackupManager,
            )
            SettingsRowDivider()
            SettingsNavigationRow(
                icon = Icons.Rounded.Tune,
                title = "更多设置",
                subtitle = buildMoreSettingsSummary(settings),
                onClick = { onNavigate(SettingsDestination.MORE) },
            )
        }
    }
}
