package dev.decaf.launcher.ui.search

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.graphics.RenderEffect
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.feed.ContactEntry
import dev.decaf.launcher.core.search.ImeSearchAction
import dev.decaf.launcher.core.search.SearchIndexEngine
import dev.decaf.launcher.core.search.SearchKeyboardMode
import dev.decaf.launcher.core.search.SearchMatchResult
import dev.decaf.launcher.core.search.SearchQueryMode
import dev.decaf.launcher.core.search.matchesContactPhone
import dev.decaf.launcher.core.search.resolveImeSearchAction
import dev.decaf.launcher.core.search.sanitizeQueryForKeyboardMode
import dev.decaf.launcher.core.search.sortAppsByPinyin
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.toComposeShape
import dev.decaf.launcher.ui.workspace.AppIconGraphic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlobalSearchOverlay(
    appsRepository: LauncherAppsRepository,
    searchIndexEngine: SearchIndexEngine,
    onAppClick: (AppEntry) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onAppLongClick: ((AppEntry, Rect) -> Unit)? = null,
    iconShape: ExpressiveIconShape = ExpressiveIconShape.SYSTEM_DEFAULT,
    contacts: List<ContactEntry> = emptyList(),
    hasContactsPermission: Boolean = false,
    onContactClick: (ContactEntry) -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    val appsMap by appsRepository.apps.collectAsStateWithLifecycle()
    val indexEntries by searchIndexEngine.indexEntries.collectAsStateWithLifecycle()
    val recentKeys by searchIndexEngine.recentAppKeys.collectAsStateWithLifecycle()
    val keyboardMode by searchIndexEngine.keyboardMode.collectAsStateWithLifecycle()

    LaunchedEffect(appsMap) {
        searchIndexEngine.rebuildIndex(appsMap.values)
        if (appsMap.isNotEmpty()) {
            searchIndexEngine.pruneUninstalledRecentApps(appsMap.keys)
        }
    }

    var query by remember { mutableStateOf("") }
    var isT9KeypadVisible by remember(keyboardMode) {
        mutableStateOf(keyboardMode == SearchKeyboardMode.T9)
    }

    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isVisible = true
    }

    val entryProgress by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "searchOverlayEntry",
    )
    val scrimProgress by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "searchOverlayScrim",
    )

    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 140.dp.toPx() }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }

    val defaultSpatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val slowSpatialIntSpec = MaterialTheme.motionScheme.slowSpatialSpec<IntOffset>()
    val slowEffectsSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()

    fun dismissOverlay() {
        keyboardController?.hide()
        onDismiss()
    }

    fun launchEntry(entry: AppEntry) {
        searchIndexEngine.recordRecentApp(entry.key)
        keyboardController?.hide()
        onAppClick(entry)
        onDismiss()
    }

    fun openContact(contact: ContactEntry) {
        keyboardController?.hide()
        onContactClick(contact)
        onDismiss()
    }

    fun switchKeyboardMode(targetMode: SearchKeyboardMode) {
        query = sanitizeQueryForKeyboardMode(query, targetMode)
        searchIndexEngine.setPreferredKeyboardMode(targetMode)
        if (targetMode == SearchKeyboardMode.T9) {
            isT9KeypadVisible = true
            keyboardController?.hide()
        } else {
            isT9KeypadVisible = false
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(keyboardMode, isVisible) {
        if (isVisible && keyboardMode == SearchKeyboardMode.FULL_KEYBOARD) {
            focusRequester.requestFocus()
            keyboardController?.show()
        } else if (isVisible && keyboardMode == SearchKeyboardMode.T9) {
            keyboardController?.hide()
        }
    }

    PredictiveBackHandler(enabled = true) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress
            }
            predictiveBackProgress = 0f
            dismissOverlay()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    val recentApps = remember(recentKeys, appsMap) {
        recentKeys.mapNotNull { appsMap[it] }
    }
    val allAppsSorted = remember(appsMap) {
        sortAppsByPinyin(appsMap.values)
    }
    val visibleContacts = remember(contacts, hasContactsPermission) {
        if (hasContactsPermission) contacts else emptyList()
    }
    val contactsById = remember(visibleContacts) {
        visibleContacts.associateBy { it.id.toString() }
    }
    val contactIndexEntries = remember(visibleContacts) {
        visibleContacts.map { contact ->
            searchIndexEngine.indexEntry(
                key = ComponentKey("contact", contact.id.toString(), 0L),
                label = contact.displayName,
            )
        }
    }
    val searchResults = remember(query, indexEntries, keyboardMode) {
        if (query.isBlank()) {
            emptyList()
        } else {
            val mode = if (keyboardMode == SearchKeyboardMode.T9) {
                SearchQueryMode.AUTO
            } else {
                SearchQueryMode.TEXT
            }
            searchIndexEngine.search(query = query, entries = indexEntries, mode = mode)
        }
    }
    val contactResults = remember(query, contactIndexEntries, visibleContacts, keyboardMode) {
        if (query.isBlank() || visibleContacts.isEmpty()) {
            emptyList()
        } else {
            val mode = if (keyboardMode == SearchKeyboardMode.T9) {
                SearchQueryMode.AUTO
            } else {
                SearchQueryMode.TEXT
            }
            val indexedHits = searchIndexEngine.search(
                query = query,
                entries = contactIndexEntries,
                mode = mode,
            )
            val hitIds = indexedHits.mapTo(HashSet()) { it.key.className }
            val phoneHits = visibleContacts
                .filter { c ->
                    c.id.toString() !in hitIds &&
                        matchesContactPhone(c.phoneNumber, query)
                }
                .map { c ->
                    SearchMatchResult(
                        key = ComponentKey("contact", c.id.toString(), 0L),
                        label = c.displayName,
                        rank = dev.decaf.launcher.core.search.MatchRank.SUBSTRING,
                        highlightRanges = emptyList(),
                    )
                }
            indexedHits + phoneHits
        }
    }

    val resultsListState = rememberLazyListState()
    val recentGridState = rememberLazyGridState()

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
                        dismissOverlay()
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

    val dragFadeFactor = (1f - (dragOffsetY.value / (dismissThresholdPx * 2.2f))).coerceIn(0.2f, 1f)
    val backFadeFactor = (1f - 0.25f * predictiveBackProgress).coerceIn(0f, 1f)
    val scrimAlpha = (0.76f * scrimProgress * dragFadeFactor * backFadeFactor).coerceIn(0f, 0.85f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ::dismissOverlay,
            ),
    ) {

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha)),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val tintPrimary = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.14f * scrimProgress * dragFadeFactor)
            val tintSurface = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.18f * scrimProgress * dragFadeFactor)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = RenderEffect
                            .createBlurEffect(32f, 32f, Shader.TileMode.CLAMP)
                            .asComposeRenderEffect()
                    }
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(tintPrimary, tintSurface, Color.Transparent),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, dragOffsetY.value.roundToInt()) }
                .graphicsLayer {
                    val entryScale = 0.94f + 0.06f * entryProgress
                    val backScale = 1f - 0.06f * predictiveBackProgress
                    val combinedScale = entryScale * backScale
                    scaleX = combinedScale
                    scaleY = combinedScale
                    alpha = (entryProgress * backFadeFactor).coerceIn(0f, 1f)
                    translationY = (1f - entryProgress) * with(density) { 42.dp.toPx() } +
                        predictiveBackProgress * with(density) { 24.dp.toPx() }
                }
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                .then(
                    if (keyboardMode == SearchKeyboardMode.FULL_KEYBOARD) {
                        Modifier.imePadding()
                    } else {
                        Modifier
                    },
                ),
        ) {

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .draggable(
                        state = headerDraggableState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (dragOffsetY.value >= dismissThresholdPx || velocity > 1400f) {
                                dismissOverlay()
                            } else {
                                scope.launch { dragOffsetY.animateTo(0f, defaultSpatialSpec) }
                            }
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                SearchCapsuleBar(
                    query = query,
                    keyboardMode = keyboardMode,
                    focusRequester = focusRequester,
                    onQueryChange = { query = it },
                    onClearQuery = { query = "" },
                    onModeSelected = ::switchKeyboardMode,
                    onSearchBarClickInT9 = {
                        if (keyboardMode == SearchKeyboardMode.T9) {
                            isT9KeypadVisible = true
                        }
                    },
                    onImeSearchAction = {
                        when (
                            val action = resolveImeSearchAction(
                                query = query,
                                searchResults = searchResults,
                                contactResults = contactResults,
                                appsMap = appsMap,
                                contactsById = contactsById,
                            )
                        ) {
                            is ImeSearchAction.LaunchApp -> launchEntry(action.app)
                            is ImeSearchAction.OpenContact -> openContact(action.contact)
                            is ImeSearchAction.OnlineWebSearch -> launchOnlineWebSearch(context, action.query)
                            ImeSearchAction.None -> Unit
                        }
                    },
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .nestedScroll(pullToDismissNestedScroll),
            ) {
                if (query.isBlank()) {
                    EmptyQueryContent(
                        recentApps = recentApps,
                        recentContacts = visibleContacts,
                        allApps = allAppsSorted,
                        appsRepository = appsRepository,
                        iconShape = iconShape,
                        gridState = recentGridState,
                        onAppClick = ::launchEntry,
                        onAppLongClick = onAppLongClick?.let { callback ->
                            { entry, bounds ->
                                keyboardController?.hide()
                                callback(entry, bounds)
                            }
                        },
                        onContactClick = ::openContact,
                        onClearHistory = { searchIndexEngine.clearRecentApps() },
                    )
                } else {
                    SearchResultsContent(
                        query = query,
                        results = searchResults,
                        contactResults = contactResults,
                        contactsById = contactsById,
                        appsMap = appsMap,
                        appsRepository = appsRepository,
                        iconShape = iconShape,
                        listState = resultsListState,
                        onResultClick = { hit ->
                            val app = hit.app ?: appsMap[hit.key]
                            if (app != null) {
                                launchEntry(app)
                            }
                        },
                        onAppLongClick = onAppLongClick?.let { callback ->
                            { entry, bounds ->
                                keyboardController?.hide()
                                callback(entry, bounds)
                            }
                        },
                        onContactClick = ::openContact,
                        onOnlineSearchClick = {
                            launchOnlineWebSearch(context, query)
                        },
                    )
                }
            }

            AnimatedVisibility(
                visible = keyboardMode == SearchKeyboardMode.T9 && isT9KeypadVisible,
                enter = slideInVertically(animationSpec = slowSpatialIntSpec) { it } +
                    fadeIn(animationSpec = slowEffectsSpec),
                exit = slideOutVertically(animationSpec = slowSpatialIntSpec) { it } +
                    fadeOut(animationSpec = slowEffectsSpec),
            ) {
                T9Keypad(
                    hasQuery = query.isNotEmpty(),
                    onDigitClick = { digit -> query += digit },
                    onBackspaceClick = {
                        if (query.isNotEmpty()) {
                            query = query.dropLast(1)
                        }
                    },
                    onClearClick = { query = "" },
                    onHideOrSwitchClick = { isT9KeypadVisible = false },
                )
            }

            if (keyboardMode == SearchKeyboardMode.T9 && !isT9KeypadVisible) {
                Spacer(modifier = Modifier.navigationBarsPadding())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchCapsuleBar(
    query: String,
    keyboardMode: SearchKeyboardMode,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onModeSelected: (SearchKeyboardMode) -> Unit,
    onSearchBarClickInT9: () -> Unit,
    onImeSearchAction: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "搜索",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )

            Spacer(modifier = Modifier.width(10.dp))

            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = keyboardMode == SearchKeyboardMode.T9,
                        onClick = onSearchBarClickInT9,
                    ),
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = if (keyboardMode == SearchKeyboardMode.T9) {
                            "输入 T9 数字检索应用"
                        } else {
                            "输入应用名或拼音"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    readOnly = keyboardMode == SearchKeyboardMode.T9,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onImeSearchAction() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }

            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClearQuery,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清空",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToggleButton(
                    checked = keyboardMode == SearchKeyboardMode.T9,
                    onCheckedChange = { checked ->
                        if (checked) onModeSelected(SearchKeyboardMode.T9)
                    },
                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = "T9",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                ToggleButton(
                    checked = keyboardMode == SearchKeyboardMode.FULL_KEYBOARD,
                    onCheckedChange = { checked ->
                        if (checked) onModeSelected(SearchKeyboardMode.FULL_KEYBOARD)
                    },
                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = "全键盘",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyQueryContent(
    recentApps: List<AppEntry>,
    recentContacts: List<ContactEntry>,
    allApps: List<AppEntry>,
    appsRepository: LauncherAppsRepository,
    iconShape: ExpressiveIconShape,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onAppClick: (AppEntry) -> Unit,
    onAppLongClick: ((AppEntry, Rect) -> Unit)?,
    onContactClick: (ContactEntry) -> Unit,
    onClearHistory: () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = gridState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (recentApps.isNotEmpty()) {
            item(
                key = "header_recent",
                span = { GridItemSpan(maxLineSpan) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "最近搜索应用",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = onClearHistory,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "清除",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            itemsIndexed(
                items = recentApps,
                key = { _, app -> "recent_${app.key.storageKey}" },
            ) { index, app ->
                StaggeredAppGridItem(
                    entry = app,
                    index = index,
                    appsRepository = appsRepository,
                    iconShape = iconShape,
                    onClick = { onAppClick(app) },
                    onLongClick = onAppLongClick?.let { callback ->
                        { bounds -> callback(app, bounds) }
                    },
                )
            }
        }

        if (recentContacts.isNotEmpty()) {
            item(
                key = "header_recent_contacts",
                span = { GridItemSpan(maxLineSpan) },
            ) {
                Text(
                    text = "最近联系人",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = 4.dp,
                        top = if (recentApps.isNotEmpty()) 10.dp else 2.dp,
                        bottom = 2.dp,
                    ),
                )
            }

            itemsIndexed(
                items = recentContacts.take(8),
                key = { _, contact -> "contact_${contact.id}" },
            ) { index, contact ->
                StaggeredContactGridItem(
                    contact = contact,
                    index = (recentApps.size + index).coerceAtMost(12),
                    onClick = { onContactClick(contact) },
                )
            }
        }

        if (allApps.isNotEmpty()) {
            item(
                key = "header_all_apps",
                span = { GridItemSpan(maxLineSpan) },
            ) {
                Text(
                    text = "全部应用",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = 4.dp,
                        top = if (recentApps.isNotEmpty() || recentContacts.isNotEmpty()) 10.dp else 2.dp,
                        bottom = 2.dp,
                    ),
                )
            }

            itemsIndexed(
                items = allApps,
                key = { _, app -> "all_${app.key.storageKey}" },
            ) { index, app ->
                StaggeredAppGridItem(
                    entry = app,
                    index = (recentApps.size + recentContacts.size.coerceAtMost(8) + index).coerceAtMost(12),
                    appsRepository = appsRepository,
                    iconShape = iconShape,
                    onClick = { onAppClick(app) },
                    onLongClick = onAppLongClick?.let { callback ->
                        { bounds -> callback(app, bounds) }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun StaggeredAppGridItem(
    entry: AppEntry,
    index: Int,
    appsRepository: LauncherAppsRepository,
    iconShape: ExpressiveIconShape,
    onClick: () -> Unit,
    onLongClick: ((Rect) -> Unit)? = null,
) {
    val density = LocalDensity.current
    var itemBounds by remember { mutableStateOf(Rect.Zero) }
    var revealed by remember(entry.key) { mutableStateOf(false) }
    LaunchedEffect(entry.key) {
        delay(index.coerceAtMost(12) * 24L)
        revealed = true
    }

    val itemAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "recentItemAlpha",
    )
    val itemOffsetY by animateFloatAsState(
        targetValue = if (revealed) 0f else with(density) { 18.dp.toPx() },
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "recentItemOffsetY",
    )

    Surface(
        shape = RoundedCornerShape(DecafCornerTokens.Large),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                itemBounds = coords.boundsInRoot()
            }
            .graphicsLayer {
                alpha = itemAlpha
                translationY = itemOffsetY
            }
            .clip(RoundedCornerShape(DecafCornerTokens.Large))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick?.let { callback -> { callback(itemBounds) } },
            ),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
        ) {
            AppIconGraphic(
                entry = entry,
                appsRepository = appsRepository,
                modifier = Modifier
                    .size(48.dp)
                    .clip(iconShape.toComposeShape()),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = entry.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StaggeredContactGridItem(
    contact: ContactEntry,
    index: Int,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    var revealed by remember(contact.id) { mutableStateOf(false) }
    LaunchedEffect(contact.id) {
        delay(index.coerceAtMost(12) * 24L)
        revealed = true
    }

    val itemAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "recentContactAlpha",
    )
    val itemOffsetY by animateFloatAsState(
        targetValue = if (revealed) 0f else with(density) { 18.dp.toPx() },
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "recentContactOffsetY",
    )

    Surface(
        shape = RoundedCornerShape(DecafCornerTokens.Large),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = itemAlpha
                translationY = itemOffsetY
            }
            .clip(RoundedCornerShape(DecafCornerTokens.Large))
            .clickable(onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            ) {
                Text(
                    text = contact.displayName.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = contact.displayName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SearchResultsContent(
    query: String,
    results: List<SearchMatchResult>,
    contactResults: List<SearchMatchResult>,
    contactsById: Map<String, ContactEntry>,
    appsMap: Map<dev.decaf.launcher.core.data.apps.ComponentKey, AppEntry>,
    appsRepository: LauncherAppsRepository,
    iconShape: ExpressiveIconShape,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onResultClick: (SearchMatchResult) -> Unit,
    onAppLongClick: ((AppEntry, Rect) -> Unit)?,
    onContactClick: (ContactEntry) -> Unit,
    onOnlineSearchClick: () -> Unit,
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (results.isEmpty() && contactResults.isEmpty()) {
            item(key = "empty_results") {
                Surface(
                    shape = RoundedCornerShape(DecafCornerTokens.Large),
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.8f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "未找到「$query」匹配的本地应用",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                    )
                }
            }
        } else {
            items(
                items = results,
                key = { it.key.storageKey },
            ) { result ->
                val appEntry = result.app ?: appsMap[result.key]
                if (appEntry != null) {
                    SearchResultRow(
                        result = result,
                        appEntry = appEntry,
                        appsRepository = appsRepository,
                        iconShape = iconShape,
                        onClick = { onResultClick(result) },
                        onLongClick = onAppLongClick?.let { callback ->
                            { bounds -> callback(appEntry, bounds) }
                        },
                    )
                }
            }

            if (contactResults.isNotEmpty()) {
                item(key = "contacts_result_header") {
                    Text(
                        text = "联系人",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
                    )
                }
                items(
                    items = contactResults,
                    key = { "contact_hit_${it.key.className}" },
                ) { hit ->
                    val contact = contactsById[hit.key.className]
                    if (contact != null) {
                        ContactSearchResultRow(
                            result = hit,
                            contact = contact,
                            onClick = { onContactClick(contact) },
                        )
                    }
                }
            }
        }

        item(key = "online_search_action") {
            Spacer(modifier = Modifier.height(4.dp))
            FilledTonalButton(
                onClick = onOnlineSearchClick,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "在线搜索「$query」",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ContactSearchResultRow(
    result: SearchMatchResult,
    contact: ContactEntry,
    onClick: () -> Unit,
) {
    val highlightColor = MaterialTheme.colorScheme.primary
    val annotatedLabel = remember(result.label, result.highlightRanges, highlightColor) {
        buildAnnotatedString {
            append(result.label)
            for (range in result.highlightRanges) {
                val start = range.first.coerceIn(0, result.label.length)
                val endExclusive = (range.last + 1).coerceIn(start, result.label.length)
                if (endExclusive > start) {
                    addStyle(
                        style = SpanStyle(
                            color = highlightColor,
                            fontWeight = FontWeight.Bold,
                        ),
                        start = start,
                        end = endExclusive,
                    )
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(DecafCornerTokens.Large),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DecafCornerTokens.Large))
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            ) {
                Text(
                    text = contact.displayName.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = annotatedLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                contact.phoneNumber?.takeIf { it.isNotBlank() }?.let { phone ->
                    Text(
                        text = phone,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchResultRow(
    result: SearchMatchResult,
    appEntry: AppEntry,
    appsRepository: LauncherAppsRepository,
    iconShape: ExpressiveIconShape,
    onClick: () -> Unit,
    onLongClick: ((Rect) -> Unit)? = null,
) {
    val highlightColor = MaterialTheme.colorScheme.primary
    var itemBounds by remember { mutableStateOf(Rect.Zero) }
    val annotatedLabel = remember(result.label, result.highlightRanges, highlightColor) {
        buildAnnotatedString {
            append(result.label)
            for (range in result.highlightRanges) {
                val start = range.first.coerceIn(0, result.label.length)
                val endExclusive = (range.last + 1).coerceIn(start, result.label.length)
                if (endExclusive > start) {
                    addStyle(
                        style = SpanStyle(
                            color = highlightColor,
                            fontWeight = FontWeight.Bold,
                        ),
                        start = start,
                        end = endExclusive,
                    )
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(DecafCornerTokens.Large),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                itemBounds = coords.boundsInRoot()
            }
            .clip(RoundedCornerShape(DecafCornerTokens.Large))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick?.let { callback -> { callback(itemBounds) } },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            AppIconGraphic(
                entry = appEntry,
                appsRepository = appsRepository,
                modifier = Modifier
                    .size(44.dp)
                    .clip(iconShape.toComposeShape()),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = annotatedLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (result.isWorkOrManagedProfile) {
                    Text(
                        text = "工作资料",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun launchOnlineWebSearch(context: Context, query: String) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return

    val webSearchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
        putExtra(SearchManager.QUERY, trimmed)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launchedWebSearch = runCatching {
        context.startActivity(webSearchIntent)
        true
    }.getOrDefault(false)

    if (launchedWebSearch) return

    val browserSearchIntent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://www.bing.com/search?q=${Uri.encode(trimmed)}"),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launchedBrowserSearch = runCatching {
        context.startActivity(browserSearchIntent)
        true
    }.getOrDefault(false)

    if (launchedBrowserSearch) return

    runCatching {
        val defaultBrowserIntent = Intent.makeMainSelectorActivity(
            Intent.ACTION_MAIN,
            Intent.CATEGORY_APP_BROWSER,
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(defaultBrowserIntent)
    }
}
