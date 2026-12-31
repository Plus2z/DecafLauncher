package dev.decaf.launcher.ui.workspace

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.decaf.launcher.core.accessibility.DecafGestureAccessibilityService
import dev.decaf.launcher.core.backup.LayoutBackupManager
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.db.FeedCardEntity
import dev.decaf.launcher.core.data.db.FeedCardType
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.core.data.workspace.AppUsageMetric
import dev.decaf.launcher.core.data.workspace.DesktopSortApplyOutcome
import dev.decaf.launcher.core.data.workspace.DesktopSortEngine
import dev.decaf.launcher.core.data.workspace.DesktopSortMode
import dev.decaf.launcher.core.data.workspace.IconColorAnalyzer
import dev.decaf.launcher.core.data.workspace.IconColorSignature
import dev.decaf.launcher.core.data.workspace.IconColorSignatureCache
import dev.decaf.launcher.core.data.workspace.ItemType
import dev.decaf.launcher.core.data.workspace.TidyAlignment
import dev.decaf.launcher.core.data.workspace.WidgetBounds
import dev.decaf.launcher.core.data.workspace.WorkspaceCellItem
import dev.decaf.launcher.core.data.workspace.WorkspaceReconciler
import dev.decaf.launcher.core.data.workspace.WorkspaceRepository
import dev.decaf.launcher.core.feed.ContactEntry
import dev.decaf.launcher.core.feed.ContactsHelper
import dev.decaf.launcher.core.feed.FeedCardRules
import dev.decaf.launcher.core.feed.FeedRepository
import dev.decaf.launcher.core.feed.FeedWeatherState
import dev.decaf.launcher.core.feed.NoteReminderScheduler
import dev.decaf.launcher.core.feed.WeatherService
import dev.decaf.launcher.core.icons.IconPackManager
import dev.decaf.launcher.core.search.SearchIndexEngine
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.clipIconMask
import dev.decaf.launcher.core.wallpaper.WallpaperCropMath
import dev.decaf.launcher.core.wallpaper.WallpaperRepository
import dev.decaf.launcher.core.widgets.SafeAppWidgetHost
import dev.decaf.launcher.core.widgets.canResizeHorizontal
import dev.decaf.launcher.core.widgets.canResizeVertical
import dev.decaf.launcher.core.widgets.computeMinResizeSpanX
import dev.decaf.launcher.core.widgets.computeMinResizeSpanY
import dev.decaf.launcher.core.widgets.isWidgetReconfigurable
import dev.decaf.launcher.core.widgets.loadInstalledWidgets
import dev.decaf.launcher.core.widgets.widgetPxToDp
import dev.decaf.launcher.ui.clock.EditorialClockSlot
import dev.decaf.launcher.ui.customizer.CardCustomizerScreen
import dev.decaf.launcher.ui.customizer.IconCustomizerScreen
import dev.decaf.launcher.ui.drawer.HotseatBar
import dev.decaf.launcher.ui.drawer.HotseatDrawerTriggerPlacement
import dev.decaf.launcher.ui.drawer.StandardDrawerOverlay
import dev.decaf.launcher.ui.feed.ContactUiItem
import dev.decaf.launcher.ui.feed.FeedCardUiModel
import dev.decaf.launcher.ui.feed.FeedHeaderUiState
import dev.decaf.launcher.ui.feed.FeedResizeMath
import dev.decaf.launcher.ui.feed.HomeWidgetResizeFrame
import dev.decaf.launcher.ui.feed.MinusOneFeedScreen
import dev.decaf.launcher.ui.feed.WeatherUiState
import dev.decaf.launcher.ui.feed.WidgetChoiceUi
import dev.decaf.launcher.ui.feed.WidgetPickerSheet
import dev.decaf.launcher.ui.folder.ImmersiveFolderOverlay
import dev.decaf.launcher.ui.organizer.BatchOrganizerSession
import dev.decaf.launcher.ui.organizer.BatchOrganizerStateMachine
import dev.decaf.launcher.ui.organizer.BatchOrganizerTray
import dev.decaf.launcher.ui.organizer.OrganizerMenuPanel
import dev.decaf.launcher.ui.search.GlobalSearchOverlay
import dev.decaf.launcher.ui.settings.GestureAction
import dev.decaf.launcher.ui.settings.GestureTrigger
import dev.decaf.launcher.ui.settings.LauncherSettings
import dev.decaf.launcher.ui.settings.LauncherSettingsScreen
import dev.decaf.launcher.ui.settings.LauncherSettingsStore
import dev.decaf.launcher.ui.settings.LayoutBackupScreen
import dev.decaf.launcher.ui.wallpaper.WallpaperBackdropLayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

sealed interface WidgetAddTarget {
    data object MinusOneFeed : WidgetAddTarget
    data class HomeGrid(
        val page: Int,
        val columns: Int,
        val rows: Int,
    ) : WidgetAddTarget
}

data class WidgetPlacedEvent(
    val id: Long,
    val placedPage: Int,
    val requestedPage: Int,
)

internal fun resolvePageIndicatorTargetAlpha(
    isVisible: Boolean,
    isOverviewMode: Boolean,
    isBatchOrganizing: Boolean,
    minusOneProgress: Float,
): Float {
    val baseAlpha = when {
        isOverviewMode || isBatchOrganizing -> 1f
        isVisible -> 0.85f
        else -> 0f
    }
    val minusOneFade = (1f - minusOneProgress.coerceIn(0f, 1f) * 1.4f).coerceIn(0f, 1f)
    return baseAlpha * minusOneFade
}

internal fun resolveGestureAction(
    settings: LauncherSettings,
    trigger: GestureTrigger,
    apiLevel: Int,
): GestureAction = settings.effectiveActionFor(trigger = trigger, apiLevel = apiLevel)

internal fun shouldRunHomePressGesture(
    hasActiveOverlayOrSession: Boolean,
    currentPage: Int,
    targetHomePage: Int,
    currentPageOffsetFraction: Float,
): Boolean = !hasActiveOverlayOrSession &&
    currentPage == targetHomePage &&
    abs(currentPageOffsetFraction) < 0.01f

internal fun resolveStuckPagerTargetPage(
    currentPage: Int,
    currentPageOffsetFraction: Float,
    pageCount: Int,
    snapThreshold: Float = 0.35f,
    settledEpsilon: Float = 0.005f,
): Int? {
    if (pageCount <= 0 || !currentPageOffsetFraction.isFinite()) return null
    if (abs(currentPageOffsetFraction) <= settledEpsilon) return null
    val maxPage = (pageCount - 1).coerceAtLeast(0)
    return when {
        currentPageOffsetFraction <= -snapThreshold -> (currentPage - 1).coerceIn(0, maxPage)
        currentPageOffsetFraction >= snapThreshold -> (currentPage + 1).coerceIn(0, maxPage)
        else -> currentPage.coerceIn(0, maxPage)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LauncherScreen(
    wallpaperRepository: WallpaperRepository,
    appsRepository: LauncherAppsRepository,
    workspaceRepository: WorkspaceRepository,
    iconPackManager: IconPackManager,
    searchIndexEngine: SearchIndexEngine,
    feedRepository: FeedRepository,
    widgetHost: SafeAppWidgetHost,
    settingsStore: LauncherSettingsStore,
    hasContactsPermission: Boolean,
    onRequestContactsPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestAddWidget: (WidgetChoiceUi, WidgetAddTarget) -> Unit,
    onRequestReconfigureWidget: (Int) -> Unit = {},
    widgetPlacedEvent: WidgetPlacedEvent? = null,
    homeResetSignal: Long = 0L,
    layoutBackupManager: LayoutBackupManager? = null,
) {
    val bundle by wallpaperRepository.renderBundle.collectAsStateWithLifecycle()
    val workspace by workspaceRepository.workspaceState.collectAsStateWithLifecycle()
    val prefs by workspaceRepository.launcherPreferences.collectAsStateWithLifecycle()
    val settings by settingsStore.settings.collectAsStateWithLifecycle()
    val appsByKey by appsRepository.apps.collectAsStateWithLifecycle()
    val installedPacks by iconPackManager.installedPacks.collectAsStateWithLifecycle()
    val selectedPackPackage by iconPackManager.selectedPackPackage.collectAsStateWithLifecycle()

    val feedPrefs by feedRepository.preferences.collectAsStateWithLifecycle()
    val weatherState by feedRepository.weatherState.collectAsStateWithLifecycle()
    val feedContacts by feedRepository.contacts.collectAsStateWithLifecycle()
    val feedCardEntities by feedRepository.cards.collectAsStateWithLifecycle()
    val notesById by feedRepository.notesById.collectAsStateWithLifecycle()
    val topFrequentApps by feedRepository.topFrequentApps.collectAsStateWithLifecycle()
    val homeWidgets by feedRepository.homeWidgets.collectAsStateWithLifecycle()
    val hotseatKeys by workspaceRepository.hotseatKeys.collectAsStateWithLifecycle()

    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var tidySnackbarJob by remember { mutableStateOf<Job?>(null) }

    val activeGridPreset = settings.activeGridPreset
    val effectiveHideLabels = settings.effectiveHideLabels
    LaunchedEffect(activeGridPreset) {
        workspaceRepository.updateGridColumns(
            columns = activeGridPreset.columns,
            rows = activeGridPreset.rows,
        )
    }

    val statusTopInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val navBottomInsets = WindowInsets.navigationBars
    val statusTopPxInt = statusTopInsets.getTop(density)
    val navBottomPxInt = navBottomInsets.getBottom(density)
    val statusTopPx = statusTopPxInt.toFloat()
    val statusTopDp = with(density) { statusTopPx.toDp() }
    val navBottomDp = with(density) { navBottomPxInt.toDp() }
    val systemGesturesBottomPx = with(density) { WindowInsets.systemGestures.getBottom(density).toFloat() }

    var isOverviewMode by remember { mutableStateOf(false) }
    var showOrganizerMenu by remember { mutableStateOf(false) }
    var isApplyingSort by remember { mutableStateOf(false) }
    var organizerMenuHeightPx by remember { mutableIntStateOf(0) }
    var pageDragSession by remember { mutableStateOf<OverviewPageDragSession?>(null) }
    var committedPageOrder by remember { mutableStateOf<List<Int>?>(null) }
    var isCommittingPageReorder by remember { mutableStateOf(false) }
    var settlingPageSlot by remember { mutableStateOf<Int?>(null) }
    val draggedCardOffsetX = remember { Animatable(0f) }
    val nonDraggedSlideAnimatable = remember { Animatable(0f) }
    var nonDraggedSlideJob by remember { mutableStateOf<Job?>(null) }
    var lastSlideDirection by remember { mutableIntStateOf(0) }
    var lastDisplacedSlot by remember { mutableIntStateOf(-1) }
    val hapticFeedback = LocalHapticFeedback.current
    val activePageOrder = pageDragSession?.pageOrder ?: committedPageOrder
    val defaultSpatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val iconColorCache = remember { IconColorSignatureCache() }
    var cardCustomizerInitialTab by remember { mutableStateOf<Int?>(null) }
    var showIconCustomizer by remember { mutableStateOf(false) }
    var showGlobalSearch by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showBackupManager by remember { mutableStateOf(false) }
    val emptyBackupsFlow = remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<dev.decaf.launcher.core.backup.LayoutBackupMetadata>()) }
    val backupsList by (layoutBackupManager?.backups ?: emptyBackupsFlow).collectAsStateWithLifecycle()

    LaunchedEffect(isOverviewMode) {
        if (!isOverviewMode) {
            showOrganizerMenu = false
            pageDragSession = null
            settlingPageSlot = null
            nonDraggedSlideJob?.cancel()
            nonDraggedSlideJob = null
            lastSlideDirection = 0
            lastDisplacedSlot = -1
            draggedCardOffsetX.snapTo(0f)
            nonDraggedSlideAnimatable.snapTo(0f)
        }
    }

    val isFullscreenOverlayOpen =
        cardCustomizerInitialTab != null || showIconCustomizer || showSettings || showBackupManager || showGlobalSearch
    SideEffect {
        if (isFullscreenOverlayOpen) return@SideEffect
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = bundle.isLightStatusBarIcons
        controller.isAppearanceLightNavigationBars = bundle.isLightNavBarIcons
    }
    var showStandardDrawer by remember { mutableStateOf(false) }
    var widgetPickerTarget by remember { mutableStateOf<WidgetAddTarget?>(null) }
    var resizingWidget by remember { mutableStateOf<HomeWidgetEntity?>(null) }
    var availableWidgets by remember { mutableStateOf<List<WidgetChoiceUi>>(emptyList()) }
    var batchSession by remember { mutableStateOf<BatchOrganizerSession?>(null) }
    var activeFolderState by remember { mutableStateOf<Pair<String, Offset>?>(null) }
    var dragSession by remember { mutableStateOf<WorkspaceDragSession?>(null) }
    var activeGridGeometry by remember { mutableStateOf<GridGeometry?>(null) }
    var activeIconPopup by remember { mutableStateOf<ActiveIconPopup?>(null) }
    var renamingFolder by remember { mutableStateOf<WorkspaceCellItem.FolderItem?>(null) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var batchTrayHeightPx by remember { mutableIntStateOf(0) }
    var appliedInitialDefaultHome by remember { mutableStateOf(false) }

    LaunchedEffect(settings.useDrawerMode) {
        if (!settings.useDrawerMode) {
            showStandardDrawer = false
        }
    }

    LaunchedEffect(widgetPickerTarget) {
        if (widgetPickerTarget != null) {
            availableWidgets = withContext(Dispatchers.IO) {
                loadInstalledWidgets(context).map { item ->
                    WidgetChoiceUi(
                        providerPackage = item.providerPackage,
                        providerClass = item.providerClass,
                        appLabel = item.appLabel,
                        widgetLabel = item.widgetLabel,
                        minSpanX = item.minSpanX,
                        minSpanY = item.minSpanY,
                        minWidthDp = item.minWidthDp,
                        minHeightDp = item.minHeightDp,
                        description = item.description,
                        previewImage = item.previewImage,
                        previewLayout = item.previewLayout,
                        minResizeWidthDp = item.minResizeWidthDp,
                        minResizeHeightDp = item.minResizeHeightDp,
                        resizeMode = item.resizeMode,
                        isReconfigurable = item.isReconfigurable,
                        targetCellWidth = item.targetCellWidth,
                        targetCellHeight = item.targetCellHeight,
                        previewAspectRatio = item.previewAspectRatio,
                    )
                }
            }
        }
    }

    val isBatchOrganizing = batchSession?.isActive == true
    val isDragging = dragSession != null
    val displayedWorkspace = remember(batchSession, workspace) {
        val session = batchSession
        if (session != null && session.isActive) {
            workspaceRepository.buildUiStateFromRecords(session.items, session.folderApps)
        } else {
            workspace
        }
    }

    val blockedWidgetSlots = remember(
        homeWidgets,
        settings.enableWidgets,
        displayedWorkspace.columns,
        displayedWorkspace.rows,
    ) {
        if (!settings.enableWidgets) {
            emptySet()
        } else {
            val bounds = homeWidgets.map { hw ->
                WidgetBounds(
                    appWidgetId = hw.appWidgetId,
                    page = hw.page,
                    row = hw.row,
                    col = hw.col,
                    spanX = hw.spanX,
                    spanY = hw.spanY,
                )
            }
            WorkspaceReconciler.occupiedWidgetSlots(
                widgets = bounds,
                columns = displayedWorkspace.columns,
                rows = displayedWorkspace.rows,
            )
        }
    }

    val hasMinusOne = settings.enableMinusOneFeed
    val homePagerIndex = if (hasMinusOne) 1 else 0
    val widgetMaxPage = if (settings.enableWidgets) homeWidgets.maxOfOrNull { it.page } ?: 0 else 0
    val baseWorkspacePageCount = maxOf(displayedWorkspace.pages.size, widgetMaxPage + 1, 1)
    val extraTrailingPage = if (isDragging || isBatchOrganizing) 1 else 0
    val workspacePageCount = baseWorkspacePageCount + extraTrailingPage
    val totalPagerPages = workspacePageCount + (if (hasMinusOne) 1 else 0)
    val defaultHomeWorkspacePage = prefs.defaultHomePage.coerceIn(0, (workspacePageCount - 1).coerceAtLeast(0))
    val defaultHomePagerIndex = homePagerIndex + defaultHomeWorkspacePage
    val pagerState = rememberPagerState(initialPage = homePagerIndex, pageCount = { totalPagerPages })
    val pagerFlingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapPositionalThreshold = 0.35f,
        snapAnimationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
    )

    LaunchedEffect(prefs.defaultHomePage, workspacePageCount, totalPagerPages) {
        if (!appliedInitialDefaultHome && prefs.defaultHomePage > 0 && defaultHomePagerIndex < totalPagerPages) {
            appliedInitialDefaultHome = true
            pagerState.scrollToPage(defaultHomePagerIndex)
        }
    }

    var handledWidgetPlacedEventId by remember { mutableLongStateOf(0L) }
    LaunchedEffect(widgetPlacedEvent, totalPagerPages, homePagerIndex) {
        val event = widgetPlacedEvent ?: return@LaunchedEffect
        if (event.id <= handledWidgetPlacedEventId) return@LaunchedEffect
        val targetPagerIndex = homePagerIndex + event.placedPage
        if (targetPagerIndex < totalPagerPages) {
            handledWidgetPlacedEventId = event.id
            if (pagerState.currentPage != targetPagerIndex) {
                pagerState.animateScrollToPage(targetPagerIndex)
            }
            if (event.placedPage != event.requestedPage) {
                snackbarHostState.showSnackbar(
                    "当前页空间不足，小组件已放置到第 ${event.placedPage + 1} 页",
                )
            }
        }
    }

    val openAccessibilityPromptSnackbar: (String) -> Unit = { featureLabel ->
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "${featureLabel}需在无障碍设置中授权启用",
                actionLabel = "去开启",
                withDismissAction = true,
            )
            if (result == SnackbarResult.ActionPerformed) {
                DecafGestureAccessibilityService.openSettings(context)
            }
        }
    }

    val dispatchGestureAction: (GestureTrigger) -> Unit = { trigger ->
        when (val action = resolveGestureAction(settings, trigger, Build.VERSION.SDK_INT)) {
            GestureAction.NONE -> Unit
            GestureAction.OPEN_GLOBAL_SEARCH -> showGlobalSearch = true
            GestureAction.OPEN_APP_DRAWER -> {
                if (settings.useDrawerMode) {
                    showStandardDrawer = true
                }
            }
            GestureAction.OPEN_OVERVIEW -> isOverviewMode = true
            GestureAction.EXPAND_NOTIFICATIONS -> {
                if (!DecafGestureAccessibilityService.performExpandNotifications()) {
                    openAccessibilityPromptSnackbar(action.displayLabel)
                }
            }
            GestureAction.EXPAND_QUICK_SETTINGS -> {
                if (!DecafGestureAccessibilityService.performExpandQuickSettings()) {
                    openAccessibilityPromptSnackbar(action.displayLabel)
                }
            }
            GestureAction.LOCK_SCREEN -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    !DecafGestureAccessibilityService.performLockScreen()
                ) {
                    openAccessibilityPromptSnackbar(action.displayLabel)
                }
            }
            GestureAction.OPEN_RECENTS -> {
                if (!DecafGestureAccessibilityService.performRecents()) {
                    openAccessibilityPromptSnackbar(action.displayLabel)
                }
            }
            GestureAction.OPEN_POWER_DIALOG -> {
                if (!DecafGestureAccessibilityService.performPowerDialog()) {
                    openAccessibilityPromptSnackbar(action.displayLabel)
                }
            }
            GestureAction.TAKE_SCREENSHOT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    !DecafGestureAccessibilityService.performTakeScreenshot()
                ) {
                    openAccessibilityPromptSnackbar(action.displayLabel)
                }
            }
        }
    }

    var handledHomeResetSignal by remember { mutableLongStateOf(0L) }
    LaunchedEffect(homeResetSignal) {
        if (homeResetSignal > handledHomeResetSignal) {
            handledHomeResetSignal = homeResetSignal
            val targetHome = (homePagerIndex + prefs.defaultHomePage)
                .coerceIn(homePagerIndex, (totalPagerPages - 1).coerceAtLeast(homePagerIndex))
            val hasActiveOverlayOrSession = isOverviewMode ||
                pageDragSession != null ||
                showOrganizerMenu ||
                cardCustomizerInitialTab != null ||
                showIconCustomizer ||
                showGlobalSearch ||
                showSettings ||
                showBackupManager ||
                showStandardDrawer ||
                widgetPickerTarget != null ||
                resizingWidget != null ||
                batchSession != null ||
                activeFolderState != null ||
                dragSession != null ||
                activeIconPopup != null ||
                renamingFolder != null
            if (shouldRunHomePressGesture(
                    hasActiveOverlayOrSession = hasActiveOverlayOrSession,
                    currentPage = pagerState.currentPage,
                    targetHomePage = targetHome,
                    currentPageOffsetFraction = pagerState.currentPageOffsetFraction,
                )
            ) {
                dispatchGestureAction(GestureTrigger.HOME_ON_DEFAULT_PAGE)
            } else {
                showOrganizerMenu = false
                pageDragSession = null
                settlingPageSlot = null
                isOverviewMode = false
                cardCustomizerInitialTab = null
                showIconCustomizer = false
                showGlobalSearch = false
                showSettings = false
                showBackupManager = false
                showStandardDrawer = false
                widgetPickerTarget = null
                resizingWidget = null
                batchSession = null
                activeFolderState = null
                dragSession = null
                activeIconPopup = null
                renamingFolder = null
                predictiveBackProgress = 0f
                draggedCardOffsetX.snapTo(0f)
                if (pagerState.currentPage != targetHome || pagerState.currentPageOffsetFraction != 0f) {
                    pagerState.animateScrollToPage(targetHome)
                }
            }
        }
    }

    LaunchedEffect(totalPagerPages, isDragging, isBatchOrganizing) {
        if (!isDragging && !isBatchOrganizing && pagerState.currentPage >= totalPagerPages) {
            pagerState.scrollToPage((totalPagerPages - 1).coerceAtLeast(0))
        }
    }

    var lastHasMinusOne by remember { mutableStateOf(hasMinusOne) }
    LaunchedEffect(hasMinusOne, totalPagerPages) {
        if (lastHasMinusOne != hasMinusOne) {
            val targetPage = if (hasMinusOne) {
                (pagerState.currentPage + 1).coerceAtMost(totalPagerPages - 1)
            } else {
                (pagerState.currentPage - 1).coerceAtLeast(0)
            }
            lastHasMinusOne = hasMinusOne
            pagerState.scrollToPage(targetPage)
        }
    }

    val isOnMinusOneFeed = hasMinusOne && pagerState.currentPage == 0
    val isSettledOnMinusOneFeed = hasMinusOne && pagerState.settledPage == 0 && !pagerState.isScrollInProgress
    val pagerUserScrollEnabled = dragSession == null &&
        activeFolderState == null &&
        activeIconPopup == null &&
        resizingWidget == null &&
        pageDragSession == null &&
        !isCommittingPageReorder

    LaunchedEffect(pagerState, totalPagerPages, pagerUserScrollEnabled) {
        snapshotFlow {
            Triple(
                pagerState.isScrollInProgress,
                pagerState.currentPage,
                pagerState.currentPageOffsetFraction,
            )
        }.collectLatest { (scrolling, page, offset) ->
            if (!pagerUserScrollEnabled) {
                val interruptedTarget = resolveStuckPagerTargetPage(
                    currentPage = page,
                    currentPageOffsetFraction = offset,
                    pageCount = totalPagerPages,
                )
                if (interruptedTarget != null) {
                    pagerState.scrollToPage(interruptedTarget)
                }
                return@collectLatest
            }
            if (!scrolling) {
                val target = resolveStuckPagerTargetPage(
                    currentPage = page,
                    currentPageOffsetFraction = offset,
                    pageCount = totalPagerPages,
                ) ?: return@collectLatest
                delay(48L)
                if (pagerState.isScrollInProgress) return@collectLatest
                val confirmedTarget = resolveStuckPagerTargetPage(
                    currentPage = pagerState.currentPage,
                    currentPageOffsetFraction = pagerState.currentPageOffsetFraction,
                    pageCount = totalPagerPages,
                ) ?: return@collectLatest
                try {
                    pagerState.animateScrollToPage(confirmedTarget)
                } catch (_: CancellationException) {
                    return@collectLatest
                }
                if (!pagerState.isScrollInProgress && abs(pagerState.currentPageOffsetFraction) > 0.005f) {
                    pagerState.scrollToPage(confirmedTarget)
                }
            }
        }
    }
    val currentWorkspacePage = (pagerState.currentPage - homePagerIndex).coerceIn(0, workspacePageCount - 1)
    var indicatorVisible by remember { mutableStateOf(false) }
    var hasObservedInitialPage by remember { mutableStateOf(false) }

    LaunchedEffect(currentWorkspacePage) {
        if (!hasObservedInitialPage) {
            hasObservedInitialPage = true
        } else {
            indicatorVisible = true
        }
    }

    LaunchedEffect(
        pagerState.isScrollInProgress,
        currentWorkspacePage,
        isOverviewMode,
        isBatchOrganizing,
        indicatorVisible,
    ) {
        when {
            isOverviewMode || isBatchOrganizing || pagerState.isScrollInProgress -> {
                indicatorVisible = true
            }
            indicatorVisible -> {
                delay(1100L)
                indicatorVisible = false
            }
        }
    }

    LaunchedEffect(isOverviewMode, isBatchOrganizing, isOnMinusOneFeed, pagerState.isScrollInProgress) {
        if ((isOverviewMode || isBatchOrganizing) && isOnMinusOneFeed && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(homePagerIndex)
        }
    }

    val launchAppAndRecord: (AppEntry) -> Unit = { entry ->
        feedRepository.recordAppLaunch(entry.key)
        appsRepository.launchApp(entry)
    }

    val showTransientMessage: (String) -> Unit = { message ->
        tidySnackbarJob?.cancel()
        snackbarHostState.currentSnackbarData?.dismiss()
        tidySnackbarJob = scope.launch {
            val dismissJob = launch {
                delay(1800L)
                val current = snackbarHostState.currentSnackbarData
                if (current?.visuals?.message == message) {
                    current.dismiss()
                }
            }
            try {
                snackbarHostState.showSnackbar(message = message)
            } finally {
                dismissJob.cancel()
            }
        }
    }

    val isWorkspaceIdleForGesture = !isOverviewMode &&
        !showOrganizerMenu &&
        !isBatchOrganizing &&
        dragSession == null &&
        activeFolderState == null &&
        activeIconPopup == null &&
        cardCustomizerInitialTab == null &&
        !showIconCustomizer &&
        !showGlobalSearch &&
        !showSettings &&
        !showBackupManager &&
        !showStandardDrawer &&
        widgetPickerTarget == null &&
        resizingWidget == null &&
        renamingFolder == null

    val hasOverlayOrSecondary = activeFolderState != null ||
        pageDragSession != null ||
        showOrganizerMenu ||
        isOverviewMode ||
        currentWorkspacePage != defaultHomeWorkspacePage

    PredictiveBackHandler(enabled = hasOverlayOrSecondary) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress
            }
            predictiveBackProgress = 0f
            when {
                activeFolderState != null -> activeFolderState = null
                pageDragSession != null -> {
                    val cancelled = pageDragSession
                    pageDragSession = null
                    settlingPageSlot = null
                    scope.launch {
                        if (cancelled != null && cancelled.hasMoved) {
                            pagerState.scrollToPage(homePagerIndex + cancelled.originPage)
                        }
                        draggedCardOffsetX.animateTo(0f, defaultSpatialSpec)
                    }
                }
                showOrganizerMenu -> showOrganizerMenu = false
                isOverviewMode -> isOverviewMode = false
                currentWorkspacePage != defaultHomeWorkspacePage -> scope.launch {
                    pagerState.animateScrollToPage(defaultHomePagerIndex)
                }
            }
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    val secondaryBlurProgressProvider = remember(pagerState, homePagerIndex) {
        {
            ((pagerState.currentPage + pagerState.currentPageOffsetFraction) - homePagerIndex)
                .coerceIn(0f, 1f)
        }
    }

    val clockRecessionProgressProvider = remember(pagerState, homePagerIndex) {
        {
            abs((pagerState.currentPage + pagerState.currentPageOffsetFraction) - homePagerIndex)
                .coerceIn(0f, 1f)
        }
    }

    val minusOneScrimProgressProvider = remember(pagerState, homePagerIndex, hasMinusOne) {
        {
            if (!hasMinusOne) {
                0f
            } else {
                (homePagerIndex - (pagerState.currentPage + pagerState.currentPageOffsetFraction))
                    .coerceIn(0f, 1f)
            }
        }
    }

    val iconDragScale by animateFloatAsState(
        targetValue = if (dragSession != null) 0.80f else 1.0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "iconDragScale",
    )
    val iconDragCornerDp by animateDpAsState(
        targetValue = if (dragSession != null) DecafCornerTokens.ExtraLarge else 0.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "iconDragCorner",
    )
    val overviewProgress by animateFloatAsState(
        targetValue = if (isOverviewMode) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "overviewProgress",
    )
    val overviewCornerDp by animateDpAsState(
        targetValue = if (isOverviewMode) DecafCornerTokens.ExtraLarge else 0.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "overviewCorner",
    )
    val overviewCardShape = remember(overviewCornerDp) { RoundedCornerShape(overviewCornerDp) }

    val feedHeaderState = remember(feedPrefs, weatherState) {
        val weatherUi = when (val w = weatherState) {
            FeedWeatherState.Disabled -> WeatherUiState(
                enabled = false,
                city = feedPrefs.weatherCity,
            )
            FeedWeatherState.Loading -> WeatherUiState(
                enabled = feedPrefs.weatherEnabled,
                isLoading = true,
                city = feedPrefs.weatherCity,
            )
            is FeedWeatherState.Ready -> WeatherUiState(
                enabled = feedPrefs.weatherEnabled,
                isLoading = false,
                city = w.snapshot.cityName,
                temperatureText = "${w.snapshot.temperatureCelsius.roundToInt()}°",
                conditionText = w.snapshot.description,
                lastUpdatedMs = w.snapshot.updatedAtMs,
            )
            is FeedWeatherState.Error -> WeatherUiState(
                enabled = feedPrefs.weatherEnabled,
                isLoading = false,
                city = feedPrefs.weatherCity,
                hasError = true,
                errorMessage = w.message,
            )
        }
        FeedHeaderUiState(
            greetingText = feedPrefs.greetingText,
            isLargeGreeting = feedPrefs.largeGreeting,
            transparentBackground = feedPrefs.transparentHeaderBackground,
            weather = weatherUi,
            availableCities = WeatherService.DEFAULT_CITY_PRESETS.map { it.name },
        )
    }

    val feedUiMapped = remember(feedCardEntities, notesById, topFrequentApps, feedContacts, context) {
        buildFeedUiMapping(
            entities = feedCardEntities,
            notesById = notesById,
            topFrequentApps = topFrequentApps,
            contacts = feedContacts,
            resolveWidgetLabel = { widgetId ->
                widgetHost.getProviderInfo(widgetId)?.loadLabel(context.packageManager).orEmpty()
            },
            resolveWidgetMinHeightDp = { widgetId ->
                val info = widgetHost.getProviderInfo(widgetId)
                FeedCardRules.minHeightFor(
                    cardType = FeedCardType.APP_WIDGET,
                    providerMinHeightDp = info?.let { widgetPxToDp(it.minHeight, density.density) },
                    providerMinResizeHeightDp = info?.let { widgetPxToDp(it.minResizeHeight, density.density) },
                )
            },
        )
    }

    LaunchedEffect(settings.useDrawerMode, appsByKey.isNotEmpty()) {
        if (settings.useDrawerMode && appsByKey.isNotEmpty()) {
            workspaceRepository.ensureHotseatInitialized(topFrequentApps.map { it.key })
        }
    }

    val hotseatSlots = remember(hotseatKeys, appsByKey) {
        hotseatKeys.map { key -> key?.let { appsByKey[it] } }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (activeFolderState == null &&
                    pageDragSession == null &&
                    !showOrganizerMenu &&
                    !isBatchOrganizing &&
                    cardCustomizerInitialTab == null &&
                    !showIconCustomizer &&
                    !showGlobalSearch &&
                    !showSettings &&
                    !showBackupManager &&
                    !showStandardDrawer &&
                    resizingWidget == null &&
                    (isOverviewMode || currentWorkspacePage > 0)
                ) {
                    val backScale = 1f - 0.04f * predictiveBackProgress
                    scaleX = backScale
                    scaleY = backScale
                }
            },
    ) {
        val screenWidthPx = constraints.maxWidth
        val screenHeightPx = constraints.maxHeight
        LaunchedEffect(screenWidthPx, screenHeightPx, statusTopPx, density.density) {
            wallpaperRepository.updateViewportMetrics(
                widthPx = screenWidthPx,
                heightPx = screenHeightPx,
                statusBarTop = statusTopPx,
                density = density.density,
            )
        }

        val topDropLimitPx = statusTopPx + with(density) { 84.dp.toPx() }
        val edgeZonePx = with(density) { 40.dp.toPx() }

        val latestDragSession by rememberUpdatedState(dragSession)
        val latestWorkspacePage by rememberUpdatedState(currentWorkspacePage)
        val latestWorkspacePageCount by rememberUpdatedState(workspacePageCount)
        val latestBasePageCount by rememberUpdatedState(baseWorkspacePageCount)
        val latestDisplayedPages by rememberUpdatedState(displayedWorkspace.pages)
        val latestGridGeometry by rememberUpdatedState(activeGridGeometry)
        val latestBlockedSlots by rememberUpdatedState(blockedWidgetSlots)
        val latestWorkspaceScale by rememberUpdatedState(iconDragScale)
        val latestUseDrawerMode by rememberUpdatedState(settings.useDrawerMode)
        val latestPageDragSession by rememberUpdatedState(pageDragSession)
        val latestIsCommittingPageReorder by rememberUpdatedState(isCommittingPageReorder)
        val latestShowOrganizerMenu by rememberUpdatedState(showOrganizerMenu)
        val latestPagerScrolling by rememberUpdatedState(pagerState.isScrollInProgress)
        val latestIsOnMinusOneFeed by rememberUpdatedState(isOnMinusOneFeed)

        fun computeUpdatedDragSession(
            session: WorkspaceDragSession,
            rootPos: Offset,
            targetPage: Int,
        ): WorkspaceDragSession {
            val topAction = computeTopDropAction(
                pointer = rootPos,
                screenWidthPx = screenWidthPx.toFloat(),
                topDropLimitPx = topDropLimitPx,
                canUninstallOrInfo = session.draggedApp != null,
                allowRemove = latestUseDrawerMode,
            )
            val geometry = latestGridGeometry
            val gridPointer = geometry?.mapRootPointerToGridSpace(
                pointerRootOffset = rootPos,
                viewportWidthPx = screenWidthPx.toFloat(),
                viewportHeightPx = screenHeightPx.toFloat(),
                workspaceScale = latestWorkspaceScale,
            ) ?: rootPos

            val excludeMergeId = session.extractedFromFolderId ?: session.draggedItemId
            val mergeId = if (topAction == null && session.draggedApp != null && geometry != null) {
                geometry.findMergeTarget(
                    page = targetPage,
                    pointer = gridPointer,
                    itemsOnPage = latestDisplayedPages.getOrNull(targetPage).orEmpty(),
                    draggedItemId = excludeMergeId,
                )
            } else {
                null
            }
            val slot = if (topAction == null && mergeId == null) {
                geometry?.hitTestSlot(
                    page = targetPage,
                    pointer = gridPointer,
                    blockedSlots = latestBlockedSlots,
                )
            } else {
                null
            }
            return session.copy(
                pointerRootOffset = rootPos,
                hoveredTopAction = topAction,
                hoveredMergeTargetId = mergeId,
                hoveredSlot = slot,
            )
        }

        val dragEdgeDirection = remember(
            dragSession?.pointerRootOffset,
            dragSession?.hoveredTopAction,
            screenWidthPx,
        ) {
            val active = dragSession
            if (active == null || active.hoveredTopAction != null) {
                0
            } else {
                val x = active.pointerRootOffset.x
                when {
                    x <= edgeZonePx -> -1
                    x >= screenWidthPx - edgeZonePx -> +1
                    else -> 0
                }
            }
        }

        LaunchedEffect(dragEdgeDirection, isDragging) {
            if (isDragging && dragEdgeDirection != 0) {
                delay(450L)
                while (true) {
                    val active = latestDragSession ?: break
                    val nextWsPage = (latestWorkspacePage + dragEdgeDirection)
                        .coerceIn(0, latestWorkspacePageCount - 1)
                    if (nextWsPage != latestWorkspacePage) {
                        pagerState.animateScrollToPage(homePagerIndex + nextWsPage)
                        val refreshed = latestDragSession
                        if (refreshed != null) {
                            dragSession = computeUpdatedDragSession(
                                session = refreshed,
                                rootPos = refreshed.pointerRootOffset,
                                targetPage = nextWsPage,
                            )
                        }
                    } else if (active.hoveredSlot?.first != latestWorkspacePage) {
                        dragSession = computeUpdatedDragSession(
                            session = active,
                            rootPos = active.pointerRootOffset,
                            targetPage = latestWorkspacePage,
                        )
                    }
                    delay(650L)
                }
            }
        }

        val windowHeightPx = remember(screenWidthPx, screenHeightPx, bundle.config.aspectPreset) {
            WallpaperCropMath.computeWindowHeight(
                screenWidthPx,
                screenHeightPx,
                bundle.config.aspectPreset,
            ).toFloat()
        }
        val pageZeroContentTopPx = remember(windowHeightPx, prefs.clockStyle, density.density) {
            computePageZeroContentTopPx(
                windowHeightPx = windowHeightPx,
                clockStyle = prefs.clockStyle,
                density = density.density,
            )
        }

        WallpaperBackdropLayer(
            bundle = bundle,
            statusBarTopPx = statusTopPx,
            scrollProgressProvider = secondaryBlurProgressProvider,
        )

        if (hasMinusOne) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = minusOneScrimProgressProvider() * 0.56f
                    }
                    .background(Color.Black),
            )
        }

        if (!isOverviewMode && dragSession == null) {
            EditorialClockSlot(
                clockStyle = prefs.clockStyle,
                dialShape = bundle.config.clockDialShape,
                windowHeightPx = windowHeightPx,
                statusBarTopPx = statusTopPx,
                isLightStatusRegion = bundle.isLightStatusBarIcons,
                isLightBottomRegion = bundle.isLightWindowBottomRegion,
                isScrolling = pagerState.isScrollInProgress,
                scrollProgressProvider = clockRecessionProgressProvider,
                clockOffsetX = prefs.clockOffsetX,
                clockOffsetY = prefs.clockOffsetY,
            )
        }

        val isPageDragging = pageDragSession != null
        val pageDragEdgeDirection = remember(pageDragSession?.pointerX, screenWidthPx) {
            val active = pageDragSession ?: return@remember 0
            OverviewPageReorderMath.computeEdgeDirection(
                pointerX = active.pointerX,
                viewportWidthPx = screenWidthPx.toFloat(),
            )
        }

        val applyLivePageSwap: (OverviewPageDragSession) -> Unit = { swapped ->
            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            pageDragSession = swapped
            lastSlideDirection = swapped.lastSwapDirection
            lastDisplacedSlot = swapped.lastDisplacedSlot
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                pagerState.scrollToPage(homePagerIndex + swapped.currentSlot)
            }
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                draggedCardOffsetX.snapTo(swapped.visualOffsetX)
            }
            nonDraggedSlideJob?.cancel()
            nonDraggedSlideJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    nonDraggedSlideAnimatable.snapTo(1f)
                    nonDraggedSlideAnimatable.animateTo(0f, defaultSpatialSpec)
                } finally {
                    lastSlideDirection = 0
                    lastDisplacedSlot = -1
                }
            }
        }

        val finishPageDrag: (Boolean) -> Unit = { commit ->
            val session = latestPageDragSession
            if (session != null) {
                pageDragSession = null
                if (!commit && session.hasMoved) {
                    settlingPageSlot = session.originPage
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        pagerState.scrollToPage(homePagerIndex + session.originPage)
                    }
                } else {
                    settlingPageSlot = session.currentSlot
                }
                scope.launch {
                    try {
                        draggedCardOffsetX.animateTo(0f, defaultSpatialSpec)
                    } finally {
                        if (pageDragSession == null) {
                            settlingPageSlot = null
                        }
                    }
                }
                if (commit && session.hasMoved) {
                    committedPageOrder = session.pageOrder
                    isCommittingPageReorder = true
                    scope.launch {
                        try {
                            val beforeState = workspaceRepository.workspaceState.value
                            val result = workspaceRepository.reorderWorkspacePage(
                                fromPage = session.originPage,
                                toPage = session.currentSlot,
                                totalPages = session.pageCount,
                            )
                            if (result.changed) {
                                withTimeoutOrNull(300L) {
                                    workspaceRepository.workspaceState.first { it != beforeState }
                                }
                                val targetPagerPage = homePagerIndex + result.targetActivePage
                                if (pagerState.currentPage != targetPagerPage) {
                                    pagerState.scrollToPage(targetPagerPage)
                                }
                                showTransientMessage("已将页面移至第 ${result.targetActivePage + 1} 页")
                            }
                        } finally {
                            committedPageOrder = null
                            isCommittingPageReorder = false
                        }
                    }
                }
            }
        }

        LaunchedEffect(pageDragEdgeDirection, isPageDragging) {
            if (isPageDragging && pageDragEdgeDirection != 0) {
                val initial = latestPageDragSession ?: return@LaunchedEffect
                val elapsed = SystemClock.uptimeMillis() - initial.lastSwapTimestampMs
                val requiredWait = if (initial.swapGeneration == 0) {
                    OVERVIEW_EDGE_INITIAL_DWELL_MS
                } else {
                    OVERVIEW_EDGE_REPEAT_DWELL_MS
                }
                delay((requiredWait - elapsed).coerceAtLeast(0L))
                while (true) {
                    val cur = latestPageDragSession ?: break
                    val curDir = OverviewPageReorderMath.computeEdgeDirection(
                        pointerX = cur.pointerX,
                        viewportWidthPx = screenWidthPx.toFloat(),
                    )
                    if (curDir != pageDragEdgeDirection) break
                    val now = SystemClock.uptimeMillis()
                    val swapped = OverviewPageReorderMath.stepSwap(
                        session = cur,
                        direction = curDir,
                        viewportWidthPx = screenWidthPx.toFloat(),
                        nowMs = now,
                    ) ?: break
                    applyLivePageSwap(swapped)
                    delay(OVERVIEW_EDGE_REPEAT_DWELL_MS)
                }
            }
        }

        val cardGapPx = with(density) { OVERVIEW_CARD_GAP_DP.toPx() }
        val slotStridePx = OverviewPageReorderMath.computeOverviewSlotStridePx(
            viewportWidthPx = screenWidthPx.toFloat(),
            cardScale = OVERVIEW_CARD_SCALE,
            cardGapPx = cardGapPx,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = iconDragScale
                    scaleY = iconDragScale
                }
                .then(
                    if (iconDragCornerDp > 0.dp) {
                        Modifier
                            .clip(RoundedCornerShape(iconDragCornerDp))
                            .border(
                                1.dp,
                                Color.White.copy(alpha = 0.18f),
                                RoundedCornerShape(iconDragCornerDp),
                            )
                    } else {
                        Modifier
                    },
                )
                .pointerInput(isOverviewMode, screenWidthPx, screenHeightPx) {
                    if (!isOverviewMode) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        if (latestIsCommittingPageReorder) return@awaitEachGesture
                        val wasScrollingAtDown = latestPagerScrolling
                        val touchSlop = viewConfiguration.touchSlop
                        val tapTarget = OverviewPageReorderMath.classifyOverviewTap(
                            x = down.position.x,
                            y = down.position.y,
                            viewportWidthPx = screenWidthPx.toFloat(),
                            viewportHeightPx = screenHeightPx.toFloat(),
                        )
                        var lastPos = down.position
                        var movedBeyondSlop = false
                        var releasedBeforeTimeout = false
                        var multiTouch = false

                        val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount > 1) {
                                    multiTouch = true
                                    return@withTimeoutOrNull false
                                }
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: return@withTimeoutOrNull false
                                lastPos = change.position
                                if (!change.pressed) {
                                    releasedBeforeTimeout = true
                                    if (latestShowOrganizerMenu ||
                                        (!wasScrollingAtDown && tapTarget != OverviewTapTarget.OUTSIDE)
                                    ) {
                                        change.consume()
                                    }
                                    return@withTimeoutOrNull false
                                }
                                if ((change.position - down.position).getDistance() > touchSlop) {
                                    movedBeyondSlop = true
                                    return@withTimeoutOrNull false
                                }
                            }
                        } == null

                        if (multiTouch || movedBeyondSlop) return@awaitEachGesture

                        if (releasedBeforeTimeout) {
                            if (wasScrollingAtDown) return@awaitEachGesture
                            if (latestShowOrganizerMenu) {
                                showOrganizerMenu = false
                            } else {
                                when (tapTarget) {
                                    OverviewTapTarget.CENTER_CARD -> isOverviewMode = false
                                    OverviewTapTarget.LEFT_PEEK_CARD -> {
                                        if (latestWorkspacePage > 0) {
                                            val target = homePagerIndex + latestWorkspacePage - 1
                                            scope.launch { pagerState.animateScrollToPage(target) }
                                        }
                                    }
                                    OverviewTapTarget.RIGHT_PEEK_CARD -> {
                                        if (latestWorkspacePage < latestBasePageCount - 1) {
                                            val target = homePagerIndex + latestWorkspacePage + 1
                                            scope.launch { pagerState.animateScrollToPage(target) }
                                        }
                                    }
                                    OverviewTapTarget.OUTSIDE -> Unit
                                }
                            }
                            return@awaitEachGesture
                        }

                        if (!timedOut) return@awaitEachGesture
                        if (tapTarget != OverviewTapTarget.CENTER_CARD ||
                            latestShowOrganizerMenu ||
                            latestPagerScrolling ||
                            latestIsOnMinusOneFeed
                        ) {
                            return@awaitEachGesture
                        }

                        if (latestBasePageCount <= 1) {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            showTransientMessage("当前仅 1 页，暂无可调整的页面")
                            while (true) {
                                val ev = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                ch.consume()
                                if (!ch.pressed) break
                            }
                            return@awaitEachGesture
                        }

                        val started = OverviewPageReorderMath.startSession(
                            originPage = latestWorkspacePage,
                            pageCount = latestBasePageCount,
                            pointerX = lastPos.x,
                            nowMs = SystemClock.uptimeMillis(),
                        ) ?: return@awaitEachGesture

                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        pageDragSession = started
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            draggedCardOffsetX.snapTo(0f)
                        }
                        var completedNormally = false
                        try {
                            while (true) {
                                val ev = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                ch.consume()
                                if (!ch.pressed) {
                                    completedNormally = true
                                    finishPageDrag(true)
                                    break
                                }
                                val cur = latestPageDragSession ?: break
                                val (nextSession, didSwap) = OverviewPageReorderMath.updatePointer(
                                    session = cur,
                                    pointerX = ch.position.x,
                                    viewportWidthPx = screenWidthPx.toFloat(),
                                    nowMs = SystemClock.uptimeMillis(),
                                )
                                if (didSwap) {
                                    applyLivePageSwap(nextSession)
                                } else {
                                    pageDragSession = nextSession
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        draggedCardOffsetX.snapTo(nextSession.visualOffsetX)
                                    }
                                }
                            }
                        } finally {
                            if (!completedNormally && latestPageDragSession != null) {
                                finishPageDrag(false)
                            }
                        }
                    }
                },
        ) {
            val gridAvailWidthDp = (with(density) { screenWidthPx.toDp().value } - 32f).coerceAtLeast(100f)
            val baseIconDp = if (displayedWorkspace.columns >= 4) 52f else 56f
            val dynamicPadding = computeWorkspaceDynamicPaddingDp(
                availWidthDp = gridAvailWidthDp,
                columns = displayedWorkspace.columns,
                visualIconDp = baseIconDp * prefs.iconScale,
                hideLabels = effectiveHideLabels,
                useDrawerMode = settings.useDrawerMode,
                statusBarTopDp = statusTopDp.value,
                navBarBottomDp = navBottomDp.value,
            )

            HorizontalPager(
                state = pagerState,
                flingBehavior = pagerFlingBehavior,
                key = { pagerIndex ->
                    if (hasMinusOne && pagerIndex == 0) {
                        "minus_one"
                    } else {
                        "ws_${pagerIndex - homePagerIndex}"
                    }
                },
                userScrollEnabled = pagerUserScrollEnabled,
                beyondViewportPageCount = when {
                    isDragging -> maxOf(workspacePageCount, 4)
                    isOverviewMode -> 2
                    else -> 1
                },
                modifier = Modifier.fillMaxSize(),
            ) { pagerIndex ->
                if (hasMinusOne && pagerIndex == 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = (1f - overviewProgress * 2f).coerceIn(0f, 1f)
                            },
                    ) {
                        MinusOneFeedScreen(
                            headerState = feedHeaderState,
                            cards = feedUiMapped.cards,
                            appsRepository = appsRepository,
                            hasContactsPermission = hasContactsPermission,
                            renderWidgetHost = { appWidgetId, _, onLongPress ->
                                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                    PooledAppWidgetHostView(
                                        appWidgetId = appWidgetId,
                                        widgetHost = widgetHost,
                                        widthDp = maxWidth,
                                        heightDp = maxHeight,
                                        onLongPress = onLongPress,
                                    )
                                }
                            },
                            onSaveHeaderConfig = { greeting, isLarge, transparentBackground, weatherEnabled, city ->
                                feedRepository.updateGreeting(
                                    text = greeting,
                                    largeGreeting = isLarge,
                                    transparentHeaderBackground = transparentBackground,
                                )
                                feedRepository.updateWeatherConfig(weatherEnabled, city)
                            },
                            onRetryWeather = {
                                feedRepository.refreshWeather(enforceMinLoadingDelay = true)
                            },
                            onRefreshWeather = {
                                feedRepository.refreshWeather(enforceMinLoadingDelay = true)
                            },
                            onSaveNote = { noteUiId, content, reminderEpochMs ->
                                if (reminderEpochMs != null &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !NoteReminderScheduler.hasNotificationPermission(context)
                                ) {
                                    onRequestNotificationPermission()
                                }
                                val targetNoteId = noteUiId?.let { feedUiMapped.noteIdByUiId[it] }
                                scope.launch {
                                    feedRepository.saveNote(
                                        noteId = targetNoteId,
                                        content = content,
                                        reminderEpochMs = reminderEpochMs,
                                    )
                                }
                            },
                            onAddFrequentAppsCard = {
                                scope.launch {
                                    feedRepository.addNonNoteCard(FeedCardType.FREQUENT_APPS)
                                }
                            },
                            onAddContactsCard = {
                                scope.launch {
                                    feedRepository.addNonNoteCard(FeedCardType.CONTACTS)
                                }
                            },
                            onOpenWidgetPicker = {
                                if (settings.enableWidgets) {
                                    widgetPickerTarget = WidgetAddTarget.MinusOneFeed
                                } else {
                                    scope.launch {
                                        val res = snackbarHostState.showSnackbar(
                                            message = "桌面小组件已在设置中关闭",
                                            actionLabel = "打开设置",
                                            withDismissAction = true,
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            showSettings = true
                                        }
                                    }
                                }
                            },
                            onAppClick = launchAppAndRecord,
                            onContactClick = { contactUi ->
                                val match = feedContacts.firstOrNull {
                                    it.id.toString() == contactUi.id
                                } ?: ContactEntry(
                                    id = contactUi.id.toLongOrNull() ?: 0L,
                                    displayName = contactUi.displayName,
                                    lookupUri = contactUi.lookupUri.orEmpty(),
                                    phoneNumber = contactUi.phoneNumber,
                                )
                                ContactsHelper.openContactOrDial(context, match)
                            },
                            onRequestContactsPermission = onRequestContactsPermission,
                            onDeleteCard = { cardUiId ->
                                val entityId = feedUiMapped.cardByUiId[cardUiId]?.id ?: return@MinusOneFeedScreen
                                scope.launch { feedRepository.deleteCard(entityId) }
                            },
                            onMoveCardUp = { cardUiId ->
                                val entityId = feedUiMapped.cardByUiId[cardUiId]?.id ?: return@MinusOneFeedScreen
                                scope.launch { feedRepository.moveCardByDelta(entityId, -1) }
                            },
                            onMoveCardDown = { cardUiId ->
                                val entityId = feedUiMapped.cardByUiId[cardUiId]?.id ?: return@MinusOneFeedScreen
                                scope.launch { feedRepository.moveCardByDelta(entityId, +1) }
                            },
                            onCommitCardHeight = { cardUiId, finalHeightDp ->
                                val entityId = feedUiMapped.cardByUiId[cardUiId]?.id ?: return@MinusOneFeedScreen
                                val hostWidthDp = (configuration.screenWidthDp - 32).coerceAtLeast(180)
                                scope.launch {
                                    feedRepository.resizeCard(
                                        cardId = entityId,
                                        newHeightDp = finalHeightDp,
                                        hostWidthDp = hostWidthDp,
                                    )
                                }
                            },
                            iconShape = prefs.iconShape,
                            canAddNonNoteCard = FeedCardRules.canAddCard(
                                feedCardEntities,
                                FeedCardType.FREQUENT_APPS,
                            ),
                            onDismissFeed = if (isSettledOnMinusOneFeed) {
                                { scope.launch { pagerState.animateScrollToPage(homePagerIndex) } }
                            } else {
                                null
                            },
                        )
                    }
                } else {
                    val slotIndex = pagerIndex - homePagerIndex
                    val sourcePageIndex = activePageOrder?.getOrNull(slotIndex) ?: slotIndex
                    val pageItems = displayedWorkspace.pages.getOrNull(sourcePageIndex).orEmpty()
                    val pageWidgets = remember(homeWidgets, sourcePageIndex, settings.enableWidgets) {
                        if (settings.enableWidgets) {
                            homeWidgets.filter { it.page == sourcePageIndex }
                        } else {
                            emptyList()
                        }
                    }
                    val isDraggedCard = pageDragSession?.currentSlot == slotIndex
                    val isSettlingCard = settlingPageSlot == slotIndex
                    val cardLiftScale by animateFloatAsState(
                        targetValue = if (isDraggedCard) OVERVIEW_CARD_DRAG_SCALE / OVERVIEW_CARD_SCALE else 1f,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                        label = "overviewCardLift",
                    )
                    val outlineColor by animateColorAsState(
                        targetValue = if (isDraggedCard) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.White.copy(alpha = 0.22f)
                        },
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "overviewCardBorder",
                    )
                    val outlineWidth by animateDpAsState(
                        targetValue = if (isDraggedCard) 2.5.dp else 1.dp,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                        label = "overviewCardBorderWidth",
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (isDraggedCard || isSettlingCard) 10f else 0f)
                            .graphicsLayer {
                                val backFactor = if (isOverviewMode && !showOrganizerMenu && pageDragSession == null) {
                                    1f - 0.05f * predictiveBackProgress
                                } else {
                                    1f
                                }
                                val baseScale = 1f - (1f - OVERVIEW_CARD_SCALE * backFactor) * overviewProgress
                                val finalScale = baseScale * cardLiftScale
                                scaleX = finalScale
                                scaleY = finalScale

                                val relativePage = (pagerIndex - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                                val pullX = OverviewPageReorderMath.computeNeighborPullTranslationX(
                                    relativePage = relativePage,
                                    viewportWidthPx = screenWidthPx.toFloat(),
                                    cardScale = OVERVIEW_CARD_SCALE,
                                    cardGapPx = cardGapPx,
                                    overviewProgress = overviewProgress,
                                )
                                val dragX = if (isDraggedCard || isSettlingCard) {
                                    draggedCardOffsetX.value
                                } else if (overviewProgress > 0.5f) {
                                    OverviewPageReorderMath.computeNonDraggedSwapSlideX(
                                        slotIndex = slotIndex,
                                        lastDisplacedSlot = lastDisplacedSlot,
                                        lastSwapDirection = lastSlideDirection,
                                        slotStridePx = slotStridePx,
                                        slideProgress = nonDraggedSlideAnimatable.value,
                                    )
                                } else {
                                    0f
                                }
                                translationX = pullX + dragX
                            }
                            .then(
                                if (overviewCornerDp > 0.dp) {
                                    Modifier
                                        .clip(overviewCardShape)
                                        .background(Color.White.copy(alpha = if (bundle.isDarkPlate) 0.05f else 0.10f))
                                        .border(outlineWidth, outlineColor, overviewCardShape)
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        WorkspaceGridPage(
                            pageIndex = sourcePageIndex,
                            items = pageItems,
                            columns = displayedWorkspace.columns,
                            rows = displayedWorkspace.rows,
                            appsRepository = appsRepository,
                            iconShape = prefs.iconShape,
                            iconScale = prefs.iconScale,
                            hideLabels = effectiveHideLabels,
                            isDarkPlate = bundle.isDarkPlate,
                            topReservedDp = dynamicPadding.topPaddingDp,
                            bottomReservedDp = if (isBatchOrganizing) {
                                with(density) { batchTrayHeightPx.toDp() }.coerceAtLeast(navBottomDp + 208.dp) + 28.dp
                            } else {
                                dynamicPadding.bottomPaddingDp
                            },
                            dragSession = dragSession,
                            itemLongPressEnabled = !isBatchOrganizing && !isOverviewMode,
                            systemGesturesBottomPx = systemGesturesBottomPx,
                            homeWidgets = pageWidgets,
                            pageZeroContentTopPx = pageZeroContentTopPx,
                            renderHomeWidget = { widget, widthDp, heightDp ->
                                PooledAppWidgetHostView(
                                    appWidgetId = widget.appWidgetId,
                                    widgetHost = widgetHost,
                                    widthDp = widthDp,
                                    heightDp = heightDp,
                                    onLongPress = if (isOverviewMode) {
                                        null
                                    } else {
                                        {
                                            if (!isBatchOrganizing && dragSession == null) {
                                                isOverviewMode = false
                                                resizingWidget = widget
                                            }
                                        }
                                    },
                                )
                            },
                            onGeometryReady = { geometry ->
                                if (sourcePageIndex == currentWorkspacePage) {
                                    activeGridGeometry = geometry
                                }
                            },
                            onAppClick = { appItem ->
                                val session = batchSession
                                if (session != null && session.isActive) {
                                    batchSession = BatchOrganizerStateMachine.collectFromWorkspace(
                                        session = session,
                                        appKey = appItem.entry.key,
                                        label = appItem.entry.label,
                                    )
                                } else if (isOverviewMode) {
                                    isOverviewMode = false
                                } else {
                                    launchAppAndRecord(appItem.entry)
                                }
                            },
                            onFolderClick = { folderItem ->
                                if (isOverviewMode) {
                                    isOverviewMode = false
                                } else {
                                    val center = activeGridGeometry?.slotCenter(folderItem.row, folderItem.col)
                                        ?: Offset(screenWidthPx / 2f, screenHeightPx / 2f)
                                    activeFolderState = folderItem.id to center
                                }
                            },
                            onItemLongPress = { item, anchorBounds ->
                                if (isBatchOrganizing || isOverviewMode) return@WorkspaceGridPage
                                val target = when (item) {
                                    is WorkspaceCellItem.AppItem -> IconPopupTarget.HomeApp(item)
                                    is WorkspaceCellItem.FolderItem -> IconPopupTarget.HomeFolder(item)
                                }
                                activeIconPopup = ActiveIconPopup(
                                    target = target,
                                    anchorBounds = anchorBounds,
                                )
                            },
                            onItemDragStart = { item, rootOffset ->
                                if (isBatchOrganizing) return@WorkspaceGridPage
                                activeIconPopup = null
                                isOverviewMode = false
                                dragSession = WorkspaceDragSession(
                                    draggedItemId = item.id,
                                    draggedApp = (item as? WorkspaceCellItem.AppItem)?.entry,
                                    draggedFolder = item as? WorkspaceCellItem.FolderItem,
                                    pointerRootOffset = rootOffset,
                                )
                            },
                            onItemDragMove = { rootPos ->
                                val session = latestDragSession ?: return@WorkspaceGridPage
                                dragSession = computeUpdatedDragSession(
                                    session = session,
                                    rootPos = rootPos,
                                    targetPage = latestWorkspacePage,
                                )
                            },
                            onItemDragEnd = {
                                val session = latestDragSession
                                val dropPage = latestWorkspacePage
                                dragSession = null
                                if (session != null) {
                                    finalizeDragDrop(
                                        session = session,
                                        fallbackPage = dropPage,
                                        appsRepository = appsRepository,
                                        workspaceRepository = workspaceRepository,
                                    )
                                }
                            },
                            onBlankTap = {
                                if (isOverviewMode) {
                                    isOverviewMode = false
                                }
                            },
                            onBlankLongPress = {
                                if (!isOverviewMode && dragSession == null && !isBatchOrganizing && activeIconPopup == null) {
                                    isOverviewMode = true
                                }
                            },
                            onBlankDoubleTap = {
                                if (isOverviewMode) {
                                    isOverviewMode = false
                                } else if (isWorkspaceIdleForGesture) {
                                    dispatchGestureAction(GestureTrigger.DOUBLE_TAP)
                                }
                            },
                            onBlankSwipeUp = {
                                if (isWorkspaceIdleForGesture) {
                                    dispatchGestureAction(GestureTrigger.SWIPE_UP)
                                }
                            },
                            onBlankSwipeDown = {
                                if (isWorkspaceIdleForGesture) {
                                    dispatchGestureAction(GestureTrigger.SWIPE_DOWN)
                                }
                            },
                            onBlankPinchIn = {
                                if (isWorkspaceIdleForGesture) {
                                    isOverviewMode = true
                                }
                            },
                            onBlankPinchOut = {
                                if (isWorkspaceIdleForGesture) {
                                    dispatchGestureAction(GestureTrigger.PINCH_OUT)
                                }
                            },
                        )
                        if (isOverviewMode) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        awaitEachGesture {
                                            awaitFirstDown(requireUnconsumed = false)
                                        }
                                    },
                            )
                        }
                    }
                }
            }
        }

        if (dragSession == null &&
            !isSettledOnMinusOneFeed &&
            (workspacePageCount > 1 || hasMinusOne || isOverviewMode || isBatchOrganizing)
        ) {
            val activeDotColor = if (bundle.isDarkPlate) Color.White else Color(0xFF1A1C1E)
            val inactiveDotColor = activeDotColor.copy(alpha = 0.45f)
            val indicatorBottomPadding = when {
                isBatchOrganizing -> {
                    with(density) { batchTrayHeightPx.toDp() }.coerceAtLeast(navBottomDp + 208.dp) + 10.dp
                }
                isOverviewMode && showOrganizerMenu -> {
                    navBottomDp + 96.dp + with(density) { organizerMenuHeightPx.toDp() }.coerceAtLeast(180.dp) + 10.dp
                }
                isOverviewMode -> navBottomDp + 94.dp
                settings.useDrawerMode -> navBottomDp + 96.dp
                else -> navBottomDp + 11.dp
            }
            val indicatorTargetBaseAlpha = resolvePageIndicatorTargetAlpha(
                isVisible = indicatorVisible,
                isOverviewMode = isOverviewMode,
                isBatchOrganizing = isBatchOrganizing,
                minusOneProgress = 0f,
            )
            val indicatorBaseAlpha by animateFloatAsState(
                targetValue = indicatorTargetBaseAlpha,
                animationSpec = if (indicatorTargetBaseAlpha > 0f) {
                    MaterialTheme.motionScheme.fastEffectsSpec()
                } else {
                    MaterialTheme.motionScheme.slowEffectsSpec()
                },
                label = "pageIndicatorAlpha",
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = indicatorBottomPadding)
                    .graphicsLayer {
                        val fade = (1f - minusOneScrimProgressProvider().coerceIn(0f, 1f) * 1.4f)
                            .coerceIn(0f, 1f)
                        alpha = (indicatorBaseAlpha * fade).coerceIn(0f, 1f)
                    },
            ) {
                if (hasMinusOne && !isOverviewMode && !isBatchOrganizing) {
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(inactiveDotColor),
                    )
                }
                repeat(workspacePageCount.coerceAtMost(21)) { idx ->
                    val isSelected = idx == currentWorkspacePage
                    val isDefaultHome = idx == defaultHomeWorkspacePage && workspacePageCount > 1
                    Box(
                        modifier = Modifier
                            .width(if (isDefaultHome) (if (isSelected) 14.dp else 10.dp) else (if (isSelected) 9.dp else 7.dp))
                            .height(if (isSelected) 9.dp else 7.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) activeDotColor else inactiveDotColor),
                    )
                }
            }
        }

        if (settings.useDrawerMode && !isOverviewMode && !isBatchOrganizing && !isSettledOnMinusOneFeed) {
            val swipeUpThresholdPx = with(density) { 28.dp.toPx() }
            HotseatBar(
                slots = hotseatSlots,
                appsRepository = appsRepository,
                onAppClick = launchAppAndRecord,
                onAppLongClick = { entry, anchorBounds ->
                    activeIconPopup = ActiveIconPopup(
                        target = IconPopupTarget.HotseatApp(entry),
                        anchorBounds = anchorBounds,
                    )
                },
                onOpenDrawer = { showStandardDrawer = true },
                drawerTriggerPlacement = HotseatDrawerTriggerPlacement.CENTER,
                iconShape = prefs.iconShape,
                hideLabels = effectiveHideLabels,
                isDarkPlate = bundle.isDarkPlate,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        val fade = (1f - minusOneScrimProgressProvider().coerceIn(0f, 1f) * 1.4f)
                            .coerceIn(0f, 1f)
                        alpha = fade
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val start = down.position
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val dy = change.position.y - start.y
                                val dx = change.position.x - start.x
                                if (dy < -swipeUpThresholdPx && abs(dy) > abs(dx) * 1.4f) {
                                    change.consume()
                                    showStandardDrawer = true
                                    break
                                }
                            }
                        }
                    },
            )
        }

        AnimatedVisibility(
            visible = dragSession != null && (dragSession?.draggedApp != null || settings.useDrawerMode),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = statusTopDp + 12.dp, start = 20.dp, end = 20.dp),
        ) {
            val hoveredAction = dragSession?.hoveredTopAction
            val hasAppPayload = dragSession?.draggedApp != null
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (hasAppPayload) {
                    TopDropPill(
                        icon = Icons.Rounded.Info,
                        label = "应用信息",
                        highlighted = hoveredAction == TopDropAction.APP_INFO,
                        isDestructive = false,
                        modifier = Modifier.weight(1f),
                    )
                    if (settings.useDrawerMode) {
                        TopDropPill(
                            icon = Icons.Rounded.Close,
                            label = "移除",
                            highlighted = hoveredAction == TopDropAction.REMOVE,
                            isDestructive = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TopDropPill(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "卸载",
                        highlighted = hoveredAction == TopDropAction.UNINSTALL,
                        isDestructive = true,
                        modifier = Modifier.weight(1f),
                    )
                } else if (settings.useDrawerMode) {
                    TopDropPill(
                        icon = Icons.Rounded.Close,
                        label = "从主屏移除",
                        highlighted = hoveredAction == TopDropAction.REMOVE,
                        isDestructive = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        OverviewPageReorderStatusPill(
            visible = isOverviewMode && !showOrganizerMenu,
            currentPage = currentWorkspacePage,
            pageCount = baseWorkspacePageCount,
            dragSession = pageDragSession,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = statusTopDp + 16.dp, start = 16.dp, end = 16.dp),
        )

        OverviewPageEdgeDropPill(
            visible = pageDragSession?.canMoveLeft == true,
            isLeft = true,
            targetPageNumber = pageDragSession?.currentSlot ?: 1,
            highlighted = pageDragEdgeDirection == -1 ||
                (pageDragSession?.visualOffsetX ?: 0f) <= -screenWidthPx * 0.12f,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 10.dp),
        )

        OverviewPageEdgeDropPill(
            visible = pageDragSession?.canMoveRight == true,
            isLeft = false,
            targetPageNumber = (pageDragSession?.currentSlot ?: 0) + 2,
            highlighted = pageDragEdgeDirection == 1 ||
                (pageDragSession?.visualOffsetX ?: 0f) >= screenWidthPx * 0.12f,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp),
        )

        val toolbarDragAlpha by animateFloatAsState(
            targetValue = if (pageDragSession != null) 0.32f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "toolbarDragAlpha",
        )

        AnimatedVisibility(
            visible = isOverviewMode,
            enter = slideInVertically(
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            ) { it } + fadeIn(
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            ),
            exit = slideOutVertically(
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            ) { it } + fadeOut(
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            ),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBottomDp + 16.dp, start = 12.dp, end = 12.dp)
                .graphicsLayer { alpha = toolbarDragAlpha },
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 8.dp,
                shadowElevation = 10.dp,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    OverviewToolbarItem(
                        icon = Icons.Rounded.Wallpaper,
                        label = "壁纸",
                        onClick = {
                            showOrganizerMenu = false
                            cardCustomizerInitialTab = 1
                        },
                    )
                    OverviewToolbarItem(
                        icon = Icons.Rounded.Widgets,
                        label = "小组件",
                        onClick = {
                            showOrganizerMenu = false
                            if (settings.enableWidgets) {
                                isOverviewMode = false
                                widgetPickerTarget = WidgetAddTarget.HomeGrid(
                                    page = currentWorkspacePage,
                                    columns = displayedWorkspace.columns,
                                    rows = displayedWorkspace.rows,
                                )
                            } else {
                                scope.launch {
                                    val res = snackbarHostState.showSnackbar(
                                        message = "桌面小组件已在设置中关闭",
                                        actionLabel = "打开设置",
                                        withDismissAction = true,
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        isOverviewMode = false
                                        showSettings = true
                                    }
                                }
                            }
                        },
                    )
                    OverviewToolbarItem(
                        icon = Icons.Rounded.Apps,
                        label = "整理",
                        selected = showOrganizerMenu,
                        onClick = { showOrganizerMenu = !showOrganizerMenu },
                    )
                    OverviewToolbarItem(
                        icon = Icons.Rounded.AutoFixHigh,
                        label = "对齐",
                        onClick = {
                            showOrganizerMenu = false
                            val pageToTidy = currentWorkspacePage
                            scope.launch {
                                val result = workspaceRepository.tidyWorkspacePageToggle(pageToTidy)
                                val message = when {
                                    result.changed && result.alignment == TidyAlignment.BOTTOM ->
                                        "已将第 ${pageToTidy + 1} 页图标对齐到底部"
                                    result.changed && result.alignment == TidyAlignment.TOP ->
                                        "已将第 ${pageToTidy + 1} 页图标对齐到顶部"
                                    else ->
                                        "第 ${pageToTidy + 1} 页已保持紧凑"
                                }
                                showTransientMessage(message)
                            }
                        },
                    )
                    OverviewToolbarItem(
                        icon = Icons.Rounded.Palette,
                        label = "外观",
                        onClick = {
                            showOrganizerMenu = false
                            showIconCustomizer = true
                        },
                    )
                    OverviewToolbarItem(
                        icon = Icons.Rounded.Settings,
                        label = "设置",
                        onClick = {
                            showOrganizerMenu = false
                            isOverviewMode = false
                            showSettings = true
                        },
                    )
                }
            }
        }

        OrganizerMenuPanel(
            visible = isOverviewMode && showOrganizerMenu,
            currentSortMode = prefs.sortMode,
            isSorting = isApplyingSort,
            onSelectSortMode = { targetMode ->
                if (isApplyingSort) return@OrganizerMenuPanel
                scope.launch {
                    isApplyingSort = true
                    try {
                        val (records, folderRecords) = workspaceRepository.getSnapshotRecords()
                        val secondaryKeys = DesktopSortEngine.extractSecondaryAppKeys(
                            items = records,
                            folderApps = folderRecords,
                            homePage = 0,
                        )
                        if (targetMode != DesktopSortMode.CUSTOM && secondaryKeys.isEmpty()) {
                            showTransientMessage("当前仅首页有应用，副屏暂无可排序图标")
                            return@launch
                        }
                        if (prefs.sortMode == DesktopSortMode.CUSTOM && targetMode != DesktopSortMode.CUSTOM) {
                            layoutBackupManager?.createAutoBackupBeforeSort(targetMode)
                        }
                        val statsList = feedRepository.getAllLaunchStatsOnce()
                        val usageMetrics = HashMap<ComponentKey, AppUsageMetric>(statsList.size)
                        for (stat in statsList) {
                            val key = ComponentKey(stat.packageName, stat.className, stat.userSerial)
                            usageMetrics[key] = AppUsageMetric(
                                launchCount = stat.launchCount,
                                lastLaunchedMs = stat.lastLaunchedMs,
                            )
                        }
                        val colorSignatures = if (targetMode == DesktopSortMode.ICON_COLOR) {
                            val iconRevision = appsRepository.iconRevision.value
                            val iconPackTag = appsRepository.currentIconPackTag()
                            withContext(Dispatchers.Default) {
                                val map = HashMap<ComponentKey, IconColorSignature>(secondaryKeys.size)
                                for (key in secondaryKeys) {
                                    val entry = appsByKey[key] ?: continue
                                    val cacheKey = "$iconPackTag/${key.storageKey}"
                                    map[key] = iconColorCache.getOrCompute(iconRevision, cacheKey) {
                                        val bmp = appsRepository.loadIconBitmapForColorAnalysis(entry)
                                        if (bmp != null) {
                                            runCatching { IconColorAnalyzer.analyzeBitmap(bmp) }
                                                .getOrElse { IconColorAnalyzer.analyzePixels(IntArray(0), 0, 0) }
                                        } else {
                                            IconColorAnalyzer.analyzePixels(IntArray(0), 0, 0)
                                        }
                                    }
                                }
                                map
                            }
                        } else {
                            emptyMap()
                        }
                        val outcome = workspaceRepository.applyDesktopSortMode(
                            targetMode = targetMode,
                            usageMetrics = usageMetrics,
                            colorSignatures = colorSignatures,
                        )
                        showTransientMessage(formatSortOutcomeMessage(outcome))
                    } finally {
                        isApplyingSort = false
                    }
                }
            },
            onOpenBatchOrganizer = {
                scope.launch {
                    val (records, folderRecords) = workspaceRepository.getSnapshotRecords()
                    showOrganizerMenu = false
                    isOverviewMode = false
                    batchSession = BatchOrganizerStateMachine.enter(
                        items = records,
                        folderApps = folderRecords,
                        columns = workspace.columns,
                        rows = workspace.rows,
                        blockedSlots = blockedWidgetSlots,
                    )
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBottomDp + 96.dp, start = 16.dp, end = 16.dp)
                .onSizeChanged { organizerMenuHeightPx = it.height }
                .graphicsLayer {
                    if (showOrganizerMenu) {
                        val p = predictiveBackProgress.coerceIn(0f, 1f)
                        translationY = p * 28.dp.toPx()
                        val s = 1f - 0.03f * p
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.15f * p
                    }
                },
        )

        val folderOpen = activeFolderState
        if (folderOpen != null) {
            ImmersiveFolderOverlay(
                folders = displayedWorkspace.folders,
                initialFolderId = folderOpen.first,
                originScreenPos = folderOpen.second,
                appsRepository = appsRepository,
                iconShape = prefs.iconShape,
                onDismiss = { activeFolderState = null },
                onAppClick = { entry ->
                    val session = batchSession
                    if (session != null && session.isActive) {
                        val nextSession = BatchOrganizerStateMachine.collectFromWorkspace(
                            session = session,
                            appKey = entry.key,
                            label = entry.label,
                        )
                        batchSession = nextSession
                        if (nextSession.items.none { it.id == folderOpen.first && it.type == ItemType.FOLDER }) {
                            activeFolderState = null
                        }
                    } else {
                        activeFolderState = null
                        launchAppAndRecord(entry)
                    }
                },
                onRenameFolder = { id, newTitle ->
                    val session = batchSession
                    if (session != null && session.isActive) {
                        val cleanTitle = newTitle.trim().ifEmpty { "文件夹" }
                        batchSession = session.copy(
                            items = session.items.map { item ->
                                if (item.id == id) item.copy(folderTitle = cleanTitle) else item
                            },
                        )
                    } else {
                        workspaceRepository.renameFolder(id, newTitle)
                    }
                },
                onExtractToWorkspace = { folderId, app, rootOffset ->
                    if (isBatchOrganizing) return@ImmersiveFolderOverlay
                    val initialDrag = WorkspaceDragSession(
                        draggedItemId = "extract_${app.key.storageKey}",
                        draggedApp = app,
                        draggedFolder = null,
                        extractedFromFolderId = folderId,
                        pointerRootOffset = rootOffset,
                    )
                    dragSession = computeUpdatedDragSession(
                        session = initialDrag,
                        rootPos = rootOffset,
                        targetPage = latestWorkspacePage,
                    )
                },
                onExtractDragMove = { rootPos ->
                    val session = latestDragSession ?: return@ImmersiveFolderOverlay
                    dragSession = computeUpdatedDragSession(
                        session = session,
                        rootPos = rootPos,
                        targetPage = latestWorkspacePage,
                    )
                },
                onExtractDragEnd = {
                    val session = latestDragSession
                    val dropPage = latestWorkspacePage
                    dragSession = null
                    activeFolderState = null
                    if (session != null) {
                        finalizeDragDrop(
                            session = session,
                            fallbackPage = dropPage,
                            appsRepository = appsRepository,
                            workspaceRepository = workspaceRepository,
                        )
                    }
                },
            )
        }

        val activeDrag = dragSession
        if (activeDrag != null) {
            val iconSizePx = with(density) { 56.dp.toPx() }
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (activeDrag.pointerRootOffset.x - iconSizePx / 2f).roundToInt(),
                            (activeDrag.pointerRootOffset.y - iconSizePx / 2f).roundToInt(),
                        )
                    }
                    .graphicsLayer {
                        scaleX = 1.12f
                        scaleY = 1.12f
                        alpha = 0.92f
                    },
            ) {
                if (activeDrag.draggedApp != null) {
                    AppIconGraphic(
                        entry = activeDrag.draggedApp,
                        appsRepository = appsRepository,
                        modifier = Modifier
                            .size(56.dp)
                            .clipIconMask(prefs.iconShape),
                    )
                } else if (activeDrag.draggedFolder != null) {
                    FolderThumbnailGraphic(
                        apps = activeDrag.draggedFolder.apps,
                        appsRepository = appsRepository,
                        isDarkPlate = bundle.isDarkPlate,
                        modifier = Modifier.size(56.dp),
                    )
                }
            }
        }

        BatchOrganizerTray(
            visible = isBatchOrganizing,
            trayItems = batchSession?.trayItems.orEmpty(),
            hasUncommittedChanges = batchSession?.hasUncommittedChanges == true,
            appsByKey = appsByKey,
            appsRepository = appsRepository,
            iconShape = prefs.iconShape,
            onReleaseItem = { key ->
                val session = batchSession ?: return@BatchOrganizerTray
                val openFolderId = activeFolderState?.first
                batchSession = if (openFolderId != null) {
                    BatchOrganizerStateMachine.releaseToFolder(
                        session = session,
                        appKey = key,
                        targetFolderId = openFolderId,
                    )
                } else {
                    BatchOrganizerStateMachine.releaseToSlot(
                        session = session,
                        appKey = key,
                        targetPage = currentWorkspacePage,
                    )
                }
            },
            onReleaseAll = {
                val session = batchSession ?: return@BatchOrganizerTray
                if (session.trayItems.isNotEmpty()) {
                    activeFolderState = null
                    batchSession = BatchOrganizerStateMachine.releaseAllToPage(
                        session = session,
                        targetPage = currentWorkspacePage,
                    )
                }
            },
            onCreateFolder = {
                val session = batchSession ?: return@BatchOrganizerTray
                if (session.canCreateFolder) {
                    activeFolderState = null
                    batchSession = BatchOrganizerStateMachine.packTrayIntoNewFolder(
                        session = session,
                        targetPage = currentWorkspacePage,
                    )
                }
            },
            onCancel = {
                batchSession?.let { BatchOrganizerStateMachine.cancel(it) }
                batchSession = null
                activeFolderState = null
            },
            onFinish = {
                val session = batchSession
                batchSession = null
                activeFolderState = null
                if (session != null) {
                    val exitResult = BatchOrganizerStateMachine.exitSafely(session)
                    workspaceRepository.applyBatchOrganizerResult(
                        items = exitResult.items,
                        folderApps = exitResult.folderApps,
                    )
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { batchTrayHeightPx = it.height },
        )

        PredictiveBackHandler(enabled = activeFolderState != null && isBatchOrganizing) { progressFlow ->
            try {
                progressFlow.collect { event ->
                    predictiveBackProgress = event.progress
                }
                predictiveBackProgress = 0f
                activeFolderState = null
            } catch (_: CancellationException) {
                predictiveBackProgress = 0f
            }
        }

        StandardDrawerOverlay(
            visible = settings.useDrawerMode && showStandardDrawer,
            appsRepository = appsRepository,
            searchIndexEngine = searchIndexEngine,
            onAppClick = { entry ->
                showStandardDrawer = false
                launchAppAndRecord(entry)
            },
            onDismiss = {
                activeIconPopup = null
                showStandardDrawer = false
            },
            onAppLongClick = { entry, anchorBounds ->
                activeIconPopup = ActiveIconPopup(
                    target = IconPopupTarget.DrawerApp(entry),
                    anchorBounds = anchorBounds,
                )
            },
            iconShape = prefs.iconShape,
            iconScale = prefs.iconScale,
            columns = displayedWorkspace.columns.coerceIn(3, 5),
        )

        val widgetToResize = resizingWidget
        if (widgetToResize != null) {
            val minRow = WorkspaceReconciler.minRowForPage(widgetToResize.page, displayedWorkspace.rows)
            val maxRowsAllowed = (displayedWorkspace.rows - minRow).coerceAtLeast(1)
            val providerInfo = remember(widgetToResize.appWidgetId) {
                widgetHost.getProviderInfo(widgetToResize.appWidgetId)
            }
            val providerMinSpanX = remember(providerInfo, displayedWorkspace.columns) {
                if (providerInfo != null) {
                    computeMinResizeSpanX(providerInfo, displayedWorkspace.columns, density.density)
                } else {
                    1
                }
            }
            val providerMinSpanY = remember(providerInfo, displayedWorkspace.rows) {
                if (providerInfo != null) {
                    computeMinResizeSpanY(providerInfo, displayedWorkspace.rows, density.density)
                } else {
                    1
                }
            }
            val allowResizeHorizontal = remember(providerInfo) {
                providerInfo?.let { canResizeHorizontal(it.resizeMode) } ?: true
            }
            val allowResizeVertical = remember(providerInfo) {
                providerInfo?.let { canResizeVertical(it.resizeMode) } ?: true
            }
            val canReconfigure = remember(providerInfo) {
                providerInfo != null && isWidgetReconfigurable(providerInfo)
            }
            val siblingCellsByPage = remember(homeWidgets, widgetToResize.appWidgetId) {
                homeWidgets
                    .filter { it.appWidgetId != widgetToResize.appWidgetId }
                    .groupBy { it.page }
                    .mapValues { (_, list) ->
                        val cells = HashSet<Pair<Int, Int>>()
                        list.forEach { hw ->
                            cells.addAll(FeedResizeMath.occupiedCells(hw.row, hw.col, hw.spanX, hw.spanY))
                        }
                        cells
                    }
            }
            val appCellsByPage = remember(displayedWorkspace.pages) {
                buildMap<Int, Set<Pair<Int, Int>>> {
                    displayedWorkspace.pages.forEachIndexed { pageIdx, items ->
                        if (items.isNotEmpty()) {
                            put(pageIdx, items.mapTo(HashSet(items.size)) { it.row to it.col })
                        }
                    }
                }
            }
            HomeWidgetResizeFrame(
                appWidgetId = widgetToResize.appWidgetId,
                currentSpanX = widgetToResize.spanX,
                currentSpanY = widgetToResize.spanY,
                minSpanX = providerMinSpanX,
                minSpanY = providerMinSpanY,
                maxColsAllowed = displayedWorkspace.columns,
                maxRowsAllowed = maxRowsAllowed,
                canResizeHorizontal = allowResizeHorizontal,
                canResizeVertical = allowResizeVertical,
                currentPage = widgetToResize.page,
                totalPages = maxOf(displayedWorkspace.pages.size, widgetMaxPage + 1, 1),
                currentRow = widgetToResize.row,
                currentCol = widgetToResize.col,
                totalRows = displayedWorkspace.rows,
                minRowForPage = { pageIdx -> WorkspaceReconciler.minRowForPage(pageIdx, displayedWorkspace.rows) },
                siblingWidgetCellsByPage = siblingCellsByPage,
                appCellsByPage = appCellsByPage,
                onReconfigureWidget = if (canReconfigure) {
                    {
                        val targetId = widgetToResize.appWidgetId
                        resizingWidget = null
                        onRequestReconfigureWidget(targetId)
                    }
                } else {
                    null
                },
                onSpanPreview = { spanX, spanY ->
                    val geom = activeGridGeometry
                    if (geom != null) {
                        val wDp = with(density) { (geom.cellWidthPx * spanX).toDp().value }
                        val hDp = with(density) { (geom.cellHeightPx * spanY).toDp().value }
                        widgetHost.updateWidgetSizeSafe(
                            widgetId = widgetToResize.appWidgetId,
                            widthDp = wDp,
                            heightDp = hDp,
                            force = false,
                        )
                    }
                },
                onConfirmResize = { newSpanX, newSpanY ->
                    val maxColStart = (displayedWorkspace.columns - newSpanX).coerceAtLeast(0)
                    val maxRowStart = (displayedWorkspace.rows - newSpanY).coerceAtLeast(minRow)
                    val newCol = widgetToResize.col.coerceIn(0, maxColStart)
                    val newRow = widgetToResize.row.coerceIn(minRow, maxRowStart)
                    resizingWidget = null
                    scope.launch {
                        feedRepository.updateHomeWidgetPlacement(
                            appWidgetId = widgetToResize.appWidgetId,
                            page = widgetToResize.page,
                            row = newRow,
                            col = newCol,
                            spanX = newSpanX,
                            spanY = newSpanY,
                        )
                        workspaceRepository.reconcileNow()
                    }
                },
                onConfirmPlacement = { newPage, newRow, newCol, newSpanX, newSpanY ->
                    resizingWidget = null
                    scope.launch {
                        feedRepository.updateHomeWidgetPlacement(
                            appWidgetId = widgetToResize.appWidgetId,
                            page = newPage,
                            row = newRow,
                            col = newCol,
                            spanX = newSpanX,
                            spanY = newSpanY,
                        )
                        val geom = activeGridGeometry
                        if (geom != null) {
                            val wDp = with(density) { (geom.cellWidthPx * newSpanX).toDp().value }
                            val hDp = with(density) { (geom.cellHeightPx * newSpanY).toDp().value }
                            widgetHost.updateWidgetSizeSafe(
                                widgetId = widgetToResize.appWidgetId,
                                widthDp = wDp,
                                heightDp = hDp,
                                force = true,
                            )
                        }
                        workspaceRepository.reconcileNow()
                    }
                },
                onDeleteWidget = {
                    resizingWidget = null
                    scope.launch {
                        feedRepository.removeHomeWidget(widgetToResize.appWidgetId)
                        workspaceRepository.reconcileNow()
                    }
                },
                onDismiss = { resizingWidget = null },
            )
        }

        val initialCardTab = cardCustomizerInitialTab
        if (initialCardTab != null) {
            CardCustomizerScreen(
                renderBundle = bundle,
                launcherPreferences = prefs,
                wallpaperRepository = wallpaperRepository,
                onUpdatePreferences = workspaceRepository::updatePreferences,
                onDismiss = { cardCustomizerInitialTab = null },
                initialCardIndex = initialCardTab,
                workspaceState = workspace,
                appsRepository = appsRepository,
                useDrawerMode = settings.useDrawerMode,
            )
        }

        if (showIconCustomizer) {
            IconCustomizerScreen(
                renderBundle = bundle,
                launcherPreferences = prefs,
                workspaceState = workspace,
                appsRepository = appsRepository,
                availablePacks = installedPacks.map { it.packageName to it.label },
                selectedPackPackage = selectedPackPackage,
                onSelectPack = { pkg -> iconPackManager.selectIconPack(pkg) },
                onUpdatePreferences = workspaceRepository::updatePreferences,
                onDismiss = { showIconCustomizer = false },
                useDrawerMode = settings.useDrawerMode,
                onUpdateUseDrawerMode = { enabled ->
                    settingsStore.update { it.withUseDrawerMode(enabled) }
                },
                onBeforeLayoutCommit = { fromCols, fromRows, toCols, toRows, apply ->
                    val manager = layoutBackupManager
                    if (manager == null) {
                        apply()
                    } else {
                        scope.launch {
                            manager.createAutoBackupBeforeGridSwitch(fromCols, fromRows, toCols, toRows)
                            apply()
                        }
                    }
                },
            )
        }

        if (showSettings) {
            LauncherSettingsScreen(
                settingsStore = settingsStore,
                backupCount = backupsList.size,
                onOpenWallpaperCustomizer = {
                    showSettings = false
                    cardCustomizerInitialTab = 1
                },
                onOpenIconCustomizer = {
                    showSettings = false
                    showIconCustomizer = true
                },
                onOpenBackupManager = {
                    if (layoutBackupManager != null) {
                        showSettings = false
                        showBackupManager = true
                    }
                },
                onBeforeLayoutSwitch = { fromCols, fromRows, toCols, toRows, apply ->
                    val manager = layoutBackupManager
                    if (manager == null) {
                        apply()
                    } else {
                        scope.launch {
                            manager.createAutoBackupBeforeGridSwitch(fromCols, fromRows, toCols, toRows)
                            apply()
                        }
                    }
                },
                onDismiss = { showSettings = false },
            )
        }

        if (showBackupManager && layoutBackupManager != null) {
            val allItems = workspace.pages.flatten()
            LayoutBackupScreen(
                backupManager = layoutBackupManager,
                currentColumns = workspace.columns,
                currentRows = workspace.rows,
                currentPageCount = workspace.pages.size.coerceAtLeast(1),
                currentItemCount = allItems.size,
                currentFolderCount = workspace.folders.size,
                currentUseDrawerMode = settings.useDrawerMode,
                onDismiss = {
                    showBackupManager = false
                    showSettings = true
                },
            )
        }

        if (showGlobalSearch) {
            GlobalSearchOverlay(
                appsRepository = appsRepository,
                searchIndexEngine = searchIndexEngine,
                onAppClick = { entry ->
                    launchAppAndRecord(entry)
                },
                onDismiss = {
                    activeIconPopup = null
                    showGlobalSearch = false
                },
                onAppLongClick = { entry, anchorBounds ->
                    activeIconPopup = ActiveIconPopup(
                        target = IconPopupTarget.DrawerApp(entry),
                        anchorBounds = anchorBounds,
                    )
                },
                iconShape = prefs.iconShape,
                showRecentApps = settings.showRecentAppsInSearch,
                contacts = feedContacts,
                hasContactsPermission = hasContactsPermission,
                onContactClick = { contact ->
                    ContactsHelper.openContactOrDial(context, contact)
                },
            )
        }

        val activePickerTarget = widgetPickerTarget
        if (activePickerTarget != null) {
            WidgetPickerSheet(
                widgets = availableWidgets,
                title = when (activePickerTarget) {
                    WidgetAddTarget.MinusOneFeed -> "添加到负一屏"
                    is WidgetAddTarget.HomeGrid -> "添加到第 ${activePickerTarget.page + 1} 页"
                },
                maxRowsAllowed = when (activePickerTarget) {
                    WidgetAddTarget.MinusOneFeed -> null
                    is WidgetAddTarget.HomeGrid -> {
                        val minRow = WorkspaceReconciler.minRowForPage(activePickerTarget.page, activePickerTarget.rows)
                        (activePickerTarget.rows - minRow).coerceAtLeast(1)
                    }
                },
                onSelectWidget = { choice ->
                    widgetPickerTarget = null
                    onRequestAddWidget(choice, activePickerTarget)
                },
                onDismiss = { widgetPickerTarget = null },
                backdropStatusBarIsLight = when (activePickerTarget) {
                    WidgetAddTarget.MinusOneFeed -> false
                    is WidgetAddTarget.HomeGrid -> bundle.isLightStatusBarIcons
                },
            )
        }

        val currentPopup = activeIconPopup
        BackHandler(enabled = currentPopup != null) {
            activeIconPopup = null
        }
        if (currentPopup != null) {
            val popupAppEntry = currentPopup.target.appEntryOrNull
            val isPinnedToHotseat = popupAppEntry != null && hotseatKeys.any { it == popupAppEntry.key }
            AnchoredIconPopupOverlay(
                popup = currentPopup,
                appsRepository = appsRepository,
                useDrawerMode = settings.useDrawerMode,
                isPinnedToHotseat = isPinnedToHotseat,
                viewportWidthPx = screenWidthPx,
                viewportHeightPx = screenHeightPx,
                topInsetPx = statusTopPxInt,
                bottomInsetPx = navBottomPxInt,
                onShortcutClick = { shortcut ->
                    activeIconPopup = null
                    if (currentPopup.target is IconPopupTarget.DrawerApp) {
                        showStandardDrawer = false
                        showGlobalSearch = false
                    }
                    appsRepository.launchShortcut(shortcut)
                },
                onActionClick = { actionId ->
                    activeIconPopup = null
                    when (val target = currentPopup.target) {
                        is IconPopupTarget.HomeApp -> {
                            when (actionId) {
                                IconPopupActionId.PIN_TO_HOTSEAT -> workspaceRepository.pinToHotseat(target.item.entry.key)
                                IconPopupActionId.UNPIN_FROM_HOTSEAT -> workspaceRepository.unpinFromHotseat(target.item.entry.key)
                                IconPopupActionId.APP_INFO -> appsRepository.openAppInfo(target.item.entry)
                                IconPopupActionId.REMOVE_FROM_HOME -> workspaceRepository.removeHomeItem(target.item.id)
                                IconPopupActionId.UNINSTALL -> appsRepository.requestUninstall(target.item.entry)
                                else -> Unit
                            }
                        }
                        is IconPopupTarget.HomeFolder -> {
                            when (actionId) {
                                IconPopupActionId.RENAME_FOLDER -> renamingFolder = target.item
                                IconPopupActionId.REMOVE_FROM_HOME -> workspaceRepository.removeHomeItem(target.item.id)
                                else -> Unit
                            }
                        }
                        is IconPopupTarget.HotseatApp -> {
                            when (actionId) {
                                IconPopupActionId.UNPIN_FROM_HOTSEAT -> workspaceRepository.unpinFromHotseat(target.entry.key)
                                IconPopupActionId.APP_INFO -> appsRepository.openAppInfo(target.entry)
                                IconPopupActionId.UNINSTALL -> appsRepository.requestUninstall(target.entry)
                                else -> Unit
                            }
                        }
                        is IconPopupTarget.DrawerApp -> {
                            when (actionId) {
                                IconPopupActionId.ADD_TO_HOME -> {
                                    workspaceRepository.addAppToHome(target.entry.key, currentWorkspacePage)
                                    showStandardDrawer = false
                                    showGlobalSearch = false
                                }
                                IconPopupActionId.PIN_TO_HOTSEAT -> workspaceRepository.pinToHotseat(target.entry.key)
                                IconPopupActionId.UNPIN_FROM_HOTSEAT -> workspaceRepository.unpinFromHotseat(target.entry.key)
                                IconPopupActionId.APP_INFO -> appsRepository.openAppInfo(target.entry)
                                IconPopupActionId.UNINSTALL -> appsRepository.requestUninstall(target.entry)
                                else -> Unit
                            }
                        }
                    }
                },
                onDismiss = { activeIconPopup = null },
            )
        }

        val folderToRename = renamingFolder
        if (folderToRename != null) {
            FolderRenameDialog(
                currentTitle = folderToRename.title,
                onConfirm = { newTitle ->
                    workspaceRepository.renameFolder(folderToRename.id, newTitle)
                    renamingFolder = null
                },
                onDismiss = { renamingFolder = null },
            )
        }

        val snackbarBottomPadding = when {
            isBatchOrganizing -> {
                with(density) { batchTrayHeightPx.toDp() }.coerceAtLeast(navBottomDp + 208.dp) + 16.dp
            }
            isOverviewMode && showOrganizerMenu -> {
                navBottomDp + 96.dp + with(density) { organizerMenuHeightPx.toDp() }.coerceAtLeast(180.dp) + 16.dp
            }
            isOverviewMode -> navBottomDp + 108.dp
            settings.useDrawerMode && !isSettledOnMinusOneFeed -> navBottomDp + 108.dp
            else -> navBottomDp + 24.dp
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = snackbarBottomPadding),
        )
    }
}

private data class FeedUiMapping(
    val cards: List<FeedCardUiModel>,
    val cardByUiId: Map<Long, FeedCardEntity>,
    val noteIdByUiId: Map<Long, String>,
)

private fun buildFeedUiMapping(
    entities: List<FeedCardEntity>,
    notesById: Map<String, dev.decaf.launcher.core.data.db.NoteEntity>,
    topFrequentApps: List<AppEntry>,
    contacts: List<ContactEntry>,
    resolveWidgetLabel: (Int) -> String,
    resolveWidgetMinHeightDp: (Int) -> Float,
): FeedUiMapping {
    val cardByUiId = LinkedHashMap<Long, FeedCardEntity>(entities.size)
    val noteIdByUiId = LinkedHashMap<Long, String>()
    val uiCards = ArrayList<FeedCardUiModel>(entities.size)

    for (entity in entities) {
        val cardUiId = allocateUniqueLongId(entity.id, cardByUiId.keys)
        when (entity.cardType) {
            FeedCardType.NOTE.name -> {
                val noteIdStr = entity.noteId ?: continue
                val note = notesById[noteIdStr] ?: continue
                val noteUiId = allocateUniqueLongId(note.id, noteIdByUiId.keys)
                noteIdByUiId[noteUiId] = note.id
                cardByUiId[cardUiId] = entity
                uiCards += FeedCardUiModel.NoteCard(
                    id = cardUiId,
                    position = entity.position,
                    noteId = noteUiId,
                    content = note.content,
                    reminderEpochMs = note.reminderEpochMs,
                    updatedAtMs = note.updatedAtMs,
                    heightDp = entity.heightDp,
                )
            }
            FeedCardType.FREQUENT_APPS.name -> {
                cardByUiId[cardUiId] = entity
                uiCards += FeedCardUiModel.FrequentAppsCard(
                    id = cardUiId,
                    position = entity.position,
                    apps = topFrequentApps,
                    heightDp = entity.heightDp,
                )
            }
            FeedCardType.CONTACTS.name -> {
                cardByUiId[cardUiId] = entity
                uiCards += FeedCardUiModel.ContactsCard(
                    id = cardUiId,
                    position = entity.position,
                    contacts = contacts.map { c ->
                        ContactUiItem(
                            id = c.id.toString(),
                            displayName = c.displayName,
                            lookupUri = c.lookupUri,
                            phoneNumber = c.phoneNumber,
                        )
                    },
                    heightDp = entity.heightDp,
                )
            }
            FeedCardType.APP_WIDGET.name -> {
                val widgetId = entity.appWidgetId ?: continue
                cardByUiId[cardUiId] = entity
                uiCards += FeedCardUiModel.WidgetCard(
                    id = cardUiId,
                    position = entity.position,
                    appWidgetId = widgetId,
                    label = resolveWidgetLabel(widgetId),
                    heightDp = entity.heightDp,
                    minHeightDp = resolveWidgetMinHeightDp(widgetId),
                )
            }
        }
    }

    return FeedUiMapping(
        cards = uiCards,
        cardByUiId = cardByUiId,
        noteIdByUiId = noteIdByUiId,
    )
}

private fun allocateUniqueLongId(raw: String, used: Set<Long>): Long {
    var candidate = -3750763034362895579L
    for (ch in raw) {
        candidate = candidate xor ch.code.toLong()
        candidate *= 1099511628211L
    }
    while (candidate in used) {
        candidate += 1L
    }
    return candidate
}

@Composable
private fun PooledAppWidgetHostView(
    appWidgetId: Int,
    widgetHost: SafeAppWidgetHost,
    widthDp: Dp,
    heightDp: Dp,
    onLongPress: (() -> Unit)?,
) {
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    LaunchedEffect(appWidgetId, widthDp, heightDp) {
        widgetHost.updateWidgetSizeSafe(
            widgetId = appWidgetId,
            widthDp = widthDp.value,
            heightDp = heightDp.value,
            force = false,
        )
    }

    key(appWidgetId) {
        AndroidView(
            factory = { ctx ->
                TouchInterceptWidgetFrame(ctx).apply {
                    onLongPressListener = if (onLongPress != null) {
                        { currentOnLongPress?.invoke() }
                    } else {
                        null
                    }
                    attachHostedWidgetView(this, widgetHost.getOrCreateView(appWidgetId))
                }
            },
            update = { frame ->
                frame.onLongPressListener = if (onLongPress != null) {
                    { currentOnLongPress?.invoke() }
                } else {
                    null
                }
                attachHostedWidgetView(frame, widgetHost.getOrCreateView(appWidgetId))
            },
            onRelease = { frame ->
                frame.onLongPressListener = null
                frame.removeAllViews()
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun attachHostedWidgetView(
    container: FrameLayout,
    hostedView: android.appwidget.AppWidgetHostView?,
) {
    if (hostedView == null) {
        if (container.childCount > 0) container.removeAllViews()
        return
    }
    if (container.childCount == 1 && container.getChildAt(0) === hostedView) {
        return
    }
    (hostedView.parent as? ViewGroup)?.removeView(hostedView)
    container.removeAllViews()
    container.addView(
        hostedView,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ),
    )
}

private class TouchInterceptWidgetFrame @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    var onLongPressListener: (() -> Unit)? = null
        set(value) {
            field = value
            if (value == null) {
                cancelPendingLongPress()
            }
        }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val longPressTimeoutMs = resolveWidgetLongPressTimeoutMs(
        ViewConfiguration.getLongPressTimeout().toLong(),
    )
    private val stateMachine = WidgetLongPressStateMachine(touchSlop)
    private var dispatchingSyntheticCancel = false

    private val longPressRunnable = Runnable {
        if (stateMachine.onTimeout(isAttachedToWindow, onLongPressListener != null)) {
            val now = SystemClock.uptimeMillis()
            val cancelEvent = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            dispatchingSyntheticCancel = true
            try {
                super.dispatchTouchEvent(cancelEvent)
            } finally {
                dispatchingSyntheticCancel = false
                cancelEvent.recycle()
            }
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onLongPressListener?.invoke()
        }
    }

    private fun cancelPendingLongPress() {
        removeCallbacks(longPressRunnable)
        stateMachine.reset()
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && stateMachine.onMultiTouchOrDisallow()) {
            removeCallbacks(longPressRunnable)
        }
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (dispatchingSyntheticCancel) {
            return super.dispatchTouchEvent(ev)
        }
        if (ev.pointerCount > 1 || ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            if (stateMachine.onMultiTouchOrDisallow()) {
                removeCallbacks(longPressRunnable)
            }
        }
        return when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(longPressRunnable)
                if (stateMachine.onDown(ev.x, ev.y, onLongPressListener != null)) {
                    postDelayed(longPressRunnable, longPressTimeoutMs)
                }
                val handled = super.dispatchTouchEvent(ev)
                if (stateMachine.onDownDispatchResult(handled)) {
                    removeCallbacks(longPressRunnable)
                }
                handled
            }
            MotionEvent.ACTION_MOVE -> when (stateMachine.onMove(ev.x, ev.y)) {
                WidgetLongPressMoveOutcome.CONSUME_TRIGGERED -> true
                WidgetLongPressMoveOutcome.CANCEL_TIMER -> {
                    removeCallbacks(longPressRunnable)
                    super.dispatchTouchEvent(ev)
                }
                WidgetLongPressMoveOutcome.PASS_THROUGH -> super.dispatchTouchEvent(ev)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                if (stateMachine.onUpOrCancel()) {
                    true
                } else {
                    super.dispatchTouchEvent(ev)
                }
            }
            else -> super.dispatchTouchEvent(ev)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (onLongPressListener != null) {
            return when (event.actionMasked) {
                MotionEvent.ACTION_DOWN,
                MotionEvent.ACTION_MOVE,
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL,
                -> true
                else -> super.onTouchEvent(event)
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            cancelPendingLongPress()
        }
    }

    override fun onDetachedFromWindow() {
        cancelPendingLongPress()
        super.onDetachedFromWindow()
    }
}

internal fun formatSortOutcomeMessage(outcome: DesktopSortApplyOutcome): String = when {
    outcome.mode == DesktopSortMode.CUSTOM && outcome.restoredCustomBackup ->
        "已恢复自定义排序（首页保持不变）"
    outcome.mode == DesktopSortMode.CUSTOM ->
        "当前已为自定义排序"
    outcome.secondaryAppCount == 0 ->
        "当前仅首页有应用，副屏暂无可排序图标"
    outcome.mode == DesktopSortMode.USAGE_FREQUENCY ->
        "已按使用频次排序（首页保持不变）"
    outcome.mode == DesktopSortMode.ICON_COLOR && outcome.overflowFolderCount > 0 ->
        "已按图标颜色排序，共 ${outcome.colorPageCount} 个色系，${outcome.overflowFolderCount} 个超页色系已自动建文件夹"
    else ->
        "已按图标颜色排序，共 ${outcome.colorPageCount} 个色系（首页保持不变）"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OverviewToolbarItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) DecafCornerTokens.Small else DecafCornerTokens.ExtraLarge,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "toolbarButtonCorner",
    )
    val bgColor = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        isPressed -> MaterialTheme.colorScheme.secondaryContainer
        else -> Color.Transparent
    }
    val iconTint = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val labelTint = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = labelTint,
            maxLines = 1,
        )
    }
}

@Composable
private fun TopDropPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    isDestructive: Boolean,
    modifier: Modifier = Modifier,
) {
    val bgColor = when {
        highlighted && isDestructive -> MaterialTheme.colorScheme.errorContainer
        highlighted -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
    }
    val contentColor = when {
        highlighted && isDestructive -> MaterialTheme.colorScheme.onErrorContainer
        highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = CircleShape,
        color = bgColor,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = modifier.height(48.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = contentColor)
        }
    }
}

private fun computeTopDropAction(
    pointer: Offset,
    screenWidthPx: Float,
    topDropLimitPx: Float,
    canUninstallOrInfo: Boolean,
    allowRemove: Boolean = false,
): TopDropAction? {
    if (pointer.y > topDropLimitPx) return null
    return when {
        allowRemove && canUninstallOrInfo -> {
            when {
                pointer.x < screenWidthPx / 3f -> TopDropAction.APP_INFO
                pointer.x < screenWidthPx * 2f / 3f -> TopDropAction.REMOVE
                else -> TopDropAction.UNINSTALL
            }
        }
        allowRemove && !canUninstallOrInfo -> TopDropAction.REMOVE
        canUninstallOrInfo -> {
            if (pointer.x < screenWidthPx * 0.5f) {
                TopDropAction.APP_INFO
            } else {
                TopDropAction.UNINSTALL
            }
        }
        else -> null
    }
}

private fun finalizeDragDrop(
    session: WorkspaceDragSession,
    fallbackPage: Int,
    appsRepository: LauncherAppsRepository,
    workspaceRepository: WorkspaceRepository,
) {
    val topAction = session.hoveredTopAction
    if (topAction != null) {
        when (topAction) {
            TopDropAction.APP_INFO -> session.draggedApp?.let(appsRepository::openAppInfo)
            TopDropAction.REMOVE -> {
                val fromFolderId = session.extractedFromFolderId
                if (fromFolderId != null && session.draggedApp != null) {
                    workspaceRepository.removeAppFromFolder(fromFolderId, session.draggedApp.key)
                } else {
                    workspaceRepository.removeHomeItem(session.draggedItemId)
                }
            }
            TopDropAction.UNINSTALL -> session.draggedApp?.let(appsRepository::requestUninstall)
        }
        return
    }

    val fromFolderId = session.extractedFromFolderId
    if (fromFolderId != null && session.draggedApp != null) {
        val mergeTarget = session.hoveredMergeTargetId
        if (mergeTarget != null && mergeTarget != fromFolderId) {
            workspaceRepository.extractAndMerge(
                sourceFolderId = fromFolderId,
                appKey = session.draggedApp.key,
                targetItemId = mergeTarget,
            )
            return
        }
        val slot = session.hoveredSlot
        workspaceRepository.extractFromFolder(
            folderId = fromFolderId,
            appKey = session.draggedApp.key,
            targetPage = slot?.first ?: fallbackPage,
            targetRow = slot?.second,
            targetCol = slot?.third,
        )
        return
    }

    val mergeTarget = session.hoveredMergeTargetId
    if (mergeTarget != null) {
        workspaceRepository.mergeIntoFolder(session.draggedItemId, mergeTarget)
        return
    }

    val slot = session.hoveredSlot
    if (slot != null) {
        workspaceRepository.moveItem(
            itemId = session.draggedItemId,
            targetPage = slot.first,
            targetRow = slot.second,
            targetCol = slot.third,
        )
    }
}
