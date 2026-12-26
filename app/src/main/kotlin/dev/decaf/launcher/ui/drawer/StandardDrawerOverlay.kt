package dev.decaf.launcher.ui.drawer

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.search.SearchIndexEngine
import dev.decaf.launcher.core.search.SearchIndexEntry
import dev.decaf.launcher.core.search.SearchQueryMode
import dev.decaf.launcher.core.search.sortAppsByPinyin
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.hasMask
import dev.decaf.launcher.core.theme.toComposeShape
import dev.decaf.launcher.ui.workspace.AppIconGraphic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class DrawerProfileTab(val label: String) {
    PERSONAL("个人"),
    WORK("工作"),
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StandardDrawerOverlay(
    visible: Boolean,
    appsRepository: LauncherAppsRepository,
    searchIndexEngine: SearchIndexEngine,
    onAppClick: (AppEntry) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onAppLongClick: ((AppEntry, Rect) -> Unit)? = null,
    iconShape: ExpressiveIconShape = ExpressiveIconShape.SYSTEM_DEFAULT,
    iconScale: Float = 1.0f,
    columns: Int = 4,
) {
    val appsMap by appsRepository.apps.collectAsStateWithLifecycle()
    val indexEntries by searchIndexEngine.indexEntries.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(appsMap) {
        searchIndexEngine.rebuildIndex(appsMap.values)
    }

    val allApps = remember(appsMap) {
        sortAppsByPinyin(appsMap.values)
    }
    val hasWorkProfileApps = remember(allApps) {
        allApps.any { it.isWorkOrManagedProfile }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf(DrawerProfileTab.PERSONAL) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val defaultSpatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    LaunchedEffect(hasWorkProfileApps) {
        if (!hasWorkProfileApps && selectedTab == DrawerProfileTab.WORK) {
            selectedTab = DrawerProfileTab.PERSONAL
        }
    }

    LaunchedEffect(visible) {
        if (!visible) {
            predictiveBackProgress = 0f
            dragOffsetY.snapTo(0f)
            searchQuery = ""
        }
    }

    val dismissDrawer: () -> Unit = {
        keyboardController?.hide()
        onDismiss()
    }

    PredictiveBackHandler(enabled = visible) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress
            }
            predictiveBackProgress = 0f
            dismissDrawer()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    val filteredApps = remember(allApps, indexEntries, appsMap, hasWorkProfileApps, selectedTab, searchQuery) {
        filterStandardDrawerApps(
            allApps = allApps,
            indexEntries = indexEntries,
            appsMap = appsMap,
            hasWorkProfileApps = hasWorkProfileApps,
            selectedTab = selectedTab,
            searchQuery = searchQuery,
            searchIndexEngine = searchIndexEngine,
        )
    }

    val pullToDismissNestedScroll = remember(dismissThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && dragOffsetY.value > 0f) {
                    val deltaDrag = available.y * 0.65f
                    val next = (dragOffsetY.value + deltaDrag).coerceAtLeast(0f)
                    val consumedY = (next - dragOffsetY.value) / 0.65f
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { dragOffsetY.snapTo(next) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    val next = (dragOffsetY.value + available.y * 0.65f).coerceAtLeast(0f)
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { dragOffsetY.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragOffsetY.value > 0f) {
                    if (dragOffsetY.value >= dismissThresholdPx || available.y > 1400f) {
                        dismissDrawer()
                    } else {
                        dragOffsetY.animateTo(0f, defaultSpatialSpec)
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val headerDraggableState = rememberDraggableState { delta ->
        val next = (dragOffsetY.value + delta * 0.65f).coerceAtLeast(0f)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { dragOffsetY.snapTo(next) }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>(),
            initialOffsetY = { it },
        ) + fadeIn(
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        ),
        exit = slideOutVertically(
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>(),
            targetOffsetY = { it },
        ) + fadeOut(
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        ),
        modifier = modifier.fillMaxSize(),
    ) {
        val sheetShape = RoundedCornerShape(
            topStart = DecafCornerTokens.ExtraLarge,
            topEnd = DecafCornerTokens.ExtraLarge,
        )
        val scrimAlpha = (0.42f * (1f - predictiveBackProgress * 0.5f)).coerceIn(0f, 0.5f)
        val dragFadeFactor = (1f - (dragOffsetY.value / (dismissThresholdPx * 2.4f))).coerceIn(0.35f, 1f)
        val backFadeFactor = (1f - 0.2f * predictiveBackProgress).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha)),
        ) {
            Surface(
                shape = sheetShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 6.dp,
                shadowElevation = 16.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                    .padding(top = 8.dp)
                    .offset { IntOffset(0, dragOffsetY.value.roundToInt()) }
                    .graphicsLayer {
                        val p = predictiveBackProgress.coerceIn(0f, 1f)
                        val scale = 1f - 0.05f * p
                        scaleX = scale
                        scaleY = scale
                        translationY = p * 56.dp.toPx()
                        alpha = dragFadeFactor * backFadeFactor
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(pullToDismissNestedScroll),
                ) {

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .draggable(
                                state = headerDraggableState,
                                orientation = Orientation.Vertical,
                                onDragStopped = { velocity ->
                                    if (dragOffsetY.value >= dismissThresholdPx || velocity > 1400f) {
                                        dismissDrawer()
                                    } else {
                                        scope.launch {
                                            dragOffsetY.animateTo(0f, defaultSpatialSpec)
                                        }
                                    }
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        DrawerSearchCapsule(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            onClear = { searchQuery = "" },
                            onSubmit = {
                                filteredApps.firstOrNull()?.let { firstApp ->
                                    keyboardController?.hide()
                                    onAppClick(firstApp)
                                }
                            },
                        )

                        if (hasWorkProfileApps) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                DrawerProfileTab.entries.forEachIndexed { idx, tab ->
                                    ToggleButton(
                                        checked = selectedTab == tab,
                                        onCheckedChange = { selectedTab = tab },
                                        shapes = when (idx) {
                                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                            else -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val gridState = rememberLazyGridState()
                    LaunchedEffect(gridState.isScrollInProgress) {
                        if (gridState.isScrollInProgress) {
                            keyboardController?.hide()
                        }
                    }

                    if (filteredApps.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .imePadding()
                                .padding(24.dp),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Apps,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp),
                                )
                                Text(
                                    text = if (searchQuery.isBlank()) "暂无可用应用" else "未找到匹配的应用",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        val safeColumns = columns.coerceIn(3, 5)
                        val scaledIconSize = (54f * iconScale.coerceIn(0.85f, 1.15f)).dp

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(safeColumns),
                            state = gridState,
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 24.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .imePadding(),
                        ) {
                            items(
                                items = filteredApps,
                                key = { it.key.storageKey },
                            ) { entry ->
                                DrawerAppGridItem(
                                    entry = entry,
                                    appsRepository = appsRepository,
                                    iconSize = scaledIconSize,
                                    iconShape = iconShape,
                                    onClick = {
                                        keyboardController?.hide()
                                        onAppClick(entry)
                                    },
                                    onLongClick = onAppLongClick?.let { callback ->
                                        { bounds ->
                                            keyboardController?.hide()
                                            callback(entry, bounds)
                                        }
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

@Composable
private fun DrawerSearchCapsule(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                shape = CircleShape,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.weight(1f),
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "搜索应用",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清除搜索",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun DrawerAppGridItem(
    entry: AppEntry,
    appsRepository: LauncherAppsRepository,
    iconSize: androidx.compose.ui.unit.Dp,
    iconShape: ExpressiveIconShape,
    onClick: () -> Unit,
    onLongClick: ((Rect) -> Unit)?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var itemBounds by remember { mutableStateOf(Rect.Zero) }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1.0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "drawerIconPressScale",
    )

    val iconMaskShape = remember(iconShape, isPressed) {
        if (isPressed && iconShape == ExpressiveIconShape.CIRCLE) {
            RoundedCornerShape(DecafCornerTokens.Medium)
        } else if (iconShape.hasMask) {
            iconShape.toComposeShape()
        } else {
            null
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                itemBounds = coords.boundsInRoot()
            }
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick?.let { callback -> { callback(itemBounds) } },
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        AppIconGraphic(
            entry = entry,
            appsRepository = appsRepository,
            modifier = Modifier
                .size(iconSize)
                .then(
                    if (iconMaskShape != null) Modifier.clip(iconMaskShape) else Modifier,
                ),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = entry.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal fun filterStandardDrawerApps(
    allApps: List<AppEntry>,
    indexEntries: List<SearchIndexEntry>,
    appsMap: Map<ComponentKey, AppEntry>,
    hasWorkProfileApps: Boolean,
    selectedTab: DrawerProfileTab,
    searchQuery: String,
    searchIndexEngine: SearchIndexEngine,
): List<AppEntry> {
    val profileFiltered = if (!hasWorkProfileApps) {
        allApps
    } else {
        when (selectedTab) {
            DrawerProfileTab.PERSONAL -> allApps.filterNot { it.isWorkOrManagedProfile }
            DrawerProfileTab.WORK -> allApps.filter { it.isWorkOrManagedProfile }
        }
    }
    val trimmed = searchQuery.trim()
    if (trimmed.isEmpty()) {
        return profileFiltered
    }
    val baseIndex = if (indexEntries.isNotEmpty()) {
        indexEntries
    } else {
        searchIndexEngine.buildIndex(profileFiltered)
    }
    val profileIndex = if (!hasWorkProfileApps) {
        baseIndex
    } else {
        when (selectedTab) {
            DrawerProfileTab.PERSONAL -> baseIndex.filterNot { it.isWorkOrManagedProfile }
            DrawerProfileTab.WORK -> baseIndex.filter { it.isWorkOrManagedProfile }
        }
    }
    return searchIndexEngine.search(
        query = trimmed,
        entries = profileIndex,
        mode = SearchQueryMode.TEXT,
    ).mapNotNull { hit ->
        hit.app ?: appsMap[hit.key]
    }
}
