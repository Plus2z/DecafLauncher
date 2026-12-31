package dev.decaf.launcher.ui.feed

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.MorphPolygonShape
import dev.decaf.launcher.core.theme.clipIconMask
import dev.decaf.launcher.ui.workspace.AppIconGraphic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val EditDeleteRed = Color(0xFFF44336)
private const val WEATHER_MIN_LOADING_MS = 800L

private data class NoteEditorSession(
    val noteId: Long? = null,
    val initialContent: String = "",
    val initialReminderEpochMs: Long? = null,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun MinusOneFeedScreen(
    headerState: FeedHeaderUiState,
    cards: List<FeedCardUiModel>,
    appsRepository: LauncherAppsRepository,
    hasContactsPermission: Boolean,
    renderWidgetHost: @Composable (appWidgetId: Int, heightDp: Float, onLongPress: (() -> Unit)?) -> Unit,
    onSaveHeaderConfig: (
        greetingText: String,
        isLargeGreeting: Boolean,
        transparentBackground: Boolean,
        weatherEnabled: Boolean,
        city: String,
    ) -> Unit,
    onRetryWeather: () -> Unit,
    onSaveNote: (noteId: Long?, content: String, reminderEpochMs: Long?) -> Unit,
    onAddFrequentAppsCard: () -> Unit,
    onAddContactsCard: () -> Unit,
    onOpenWidgetPicker: () -> Unit,
    onAppClick: (AppEntry) -> Unit,
    onContactClick: (ContactUiItem) -> Unit,
    onRequestContactsPermission: () -> Unit,
    onDeleteCard: (cardId: Long) -> Unit,
    onMoveCardUp: (cardId: Long) -> Unit,
    onMoveCardDown: (cardId: Long) -> Unit,
    onCommitCardHeight: (cardId: Long, finalHeightDp: Float) -> Unit,
    modifier: Modifier = Modifier,
    iconShape: ExpressiveIconShape = ExpressiveIconShape.SYSTEM_DEFAULT,
    canAddNonNoteCard: Boolean = true,
    onRefreshWeather: (() -> Unit)? = null,
    onDismissFeed: (() -> Unit)? = null,
) {
    var editingCardId by remember { mutableStateOf<Long?>(null) }
    var isFabMenuOpen by remember { mutableStateOf(false) }
    var showHeaderConfigDialog by remember { mutableStateOf(false) }
    var noteEditorSession by remember { mutableStateOf<NoteEditorSession?>(null) }

    LaunchedEffect(cards) {
        if (editingCardId != null && cards.none { it.id == editingCardId }) {
            editingCardId = null
        }
    }

    val handleInternalBack = isFabMenuOpen || editingCardId != null || onDismissFeed != null
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = handleInternalBack) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress
            }
            predictiveBackProgress = 0f
            when {
                isFabMenuOpen -> isFabMenuOpen = false
                editingCardId != null -> editingCardId = null
                else -> onDismissFeed?.invoke()
            }
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    val topInset = WindowInsets.statusBars.union(WindowInsets.displayCutout)
        .asPaddingValues()
        .calculateTopPadding()
    val bottomNavPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val scrimSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val fabMenuAlpha by animateFloatAsState(
        targetValue = if (isFabMenuOpen) 0.50f else 0f,
        animationSpec = scrimSpec,
        label = "fabMenuScrimAlpha",
    )
    val spatialFloatSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val fabRotation by animateFloatAsState(
        targetValue = if (isFabMenuOpen) 45f else 0f,
        animationSpec = spatialFloatSpec,
        label = "fabIconRotation",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val scale = 1f - predictiveBackProgress * 0.04f
                scaleX = scale
                scaleY = scale
            },
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + 12.dp,
                bottom = bottomNavPadding + 96.dp,
            ),
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = editingCardId != null,
                    onClick = { editingCardId = null },
                ),
        ) {
            item(key = "feed_header_card") {
                FeedWelcomeHeaderCard(
                    headerState = headerState,
                    onLongPress = {
                        editingCardId = null
                        showHeaderConfigDialog = true
                    },
                    onRefreshOrRetryWeather = {
                        if (headerState.weather.hasError) {
                            onRetryWeather()
                        } else {
                            (onRefreshWeather ?: onRetryWeather).invoke()
                        }
                    },
                )
            }

            itemsIndexed(
                items = cards,
                key = { _, card -> card.id },
            ) { index, card ->
                FeedEditableCardWrapper(
                    card = card,
                    isEditing = editingCardId == card.id,
                    canMoveUp = index > 0,
                    canMoveDown = index < cards.lastIndex,
                    onEnterEditMode = { editingCardId = card.id },
                    onExitEditMode = { editingCardId = null },
                    onDeleteCard = {
                        editingCardId = null
                        onDeleteCard(card.id)
                    },
                    onMoveUp = { onMoveCardUp(card.id) },
                    onMoveDown = { onMoveCardDown(card.id) },
                    onCommitHeight = { finalHeightDp ->
                        onCommitCardHeight(card.id, finalHeightDp)
                    },
                    onCardTap = {
                        when (card) {
                            is FeedCardUiModel.NoteCard -> {
                                noteEditorSession = NoteEditorSession(
                                    noteId = card.noteId,
                                    initialContent = card.content,
                                    initialReminderEpochMs = card.reminderEpochMs,
                                )
                            }
                            else -> Unit
                        }
                    },
                ) {
                    when (card) {
                        is FeedCardUiModel.NoteCard -> {
                            NoteCardContent(card = card)
                        }
                        is FeedCardUiModel.FrequentAppsCard -> {
                            FrequentAppsCardContent(
                                card = card,
                                appsRepository = appsRepository,
                                iconShape = iconShape,
                                interactionEnabled = editingCardId != card.id,
                                onAppClick = onAppClick,
                            )
                        }
                        is FeedCardUiModel.ContactsCard -> {
                            ContactsCardContent(
                                card = card,
                                hasContactsPermission = hasContactsPermission,
                                interactionEnabled = editingCardId != card.id,
                                onContactClick = onContactClick,
                                onRequestContactsPermission = onRequestContactsPermission,
                            )
                        }
                        is FeedCardUiModel.WidgetCard -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                renderWidgetHost(
                                    card.appWidgetId,
                                    card.heightDp,
                                    if (editingCardId == card.id) null else ({ editingCardId = card.id }),
                                )
                                if (editingCardId == card.id) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { editingCardId = null },
                                            ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isFabMenuOpen || fabMenuAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = fabMenuAlpha))
                    .then(
                        if (isFabMenuOpen) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { isFabMenuOpen = false },
                            )
                        } else {
                            Modifier
                        },
                    ),
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 16.dp),
        ) {
            AnimatedVisibility(
                visible = isFabMenuOpen,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec<Float>()) +
                    expandVertically(
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>(),
                        expandFrom = Alignment.Bottom,
                    ) +
                    scaleIn(
                        animationSpec = spatialFloatSpec,
                        initialScale = 0.85f,
                    ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec<Float>()) +
                    shrinkVertically(
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntSize>(),
                        shrinkTowards = Alignment.Bottom,
                    ) +
                    scaleOut(
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>(),
                        targetScale = 0.85f,
                    ),
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FabMenuPillItem(
                        label = "新建便签",
                        icon = Icons.Rounded.Edit,
                        enabled = true,
                        onClick = {
                            isFabMenuOpen = false
                            noteEditorSession = NoteEditorSession()
                        },
                    )
                    FabMenuPillItem(
                        label = "常用应用",
                        icon = Icons.Rounded.Apps,
                        enabled = canAddNonNoteCard,
                        onClick = {
                            isFabMenuOpen = false
                            onAddFrequentAppsCard()
                        },
                    )
                    FabMenuPillItem(
                        label = "常用联系人",
                        icon = Icons.Rounded.Contacts,
                        enabled = canAddNonNoteCard,
                        onClick = {
                            isFabMenuOpen = false
                            onAddContactsCard()
                        },
                    )
                    FabMenuPillItem(
                        label = "系统小组件",
                        icon = Icons.Rounded.Widgets,
                        enabled = canAddNonNoteCard,
                        onClick = {
                            isFabMenuOpen = false
                            onOpenWidgetPicker()
                        },
                    )
                }
            }

            FloatingActionButton(
                onClick = {
                    editingCardId = null
                    isFabMenuOpen = !isFabMenuOpen
                },
                shape = if (isFabMenuOpen) CircleShape else RoundedCornerShape(DecafCornerTokens.Large),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = if (isFabMenuOpen) "关闭添加菜单" else "添加卡片",
                    modifier = Modifier.graphicsLayer {
                        rotationZ = fabRotation
                    },
                )
            }
        }
    }

    if (showHeaderConfigDialog) {
        HeaderConfigDialog(
            initialHeader = headerState,
            onDismiss = { showHeaderConfigDialog = false },
            onSave = { greeting, isLarge, transparentBackground, weatherEnabled, city ->
                showHeaderConfigDialog = false
                onSaveHeaderConfig(greeting, isLarge, transparentBackground, weatherEnabled, city)
            },
        )
    }

    noteEditorSession?.let { session ->
        NoteEditorDialog(
            session = session,
            onDismiss = { noteEditorSession = null },
            onConfirmSave = { content, reminderEpochMs ->
                noteEditorSession = null
                onSaveNote(session.noteId, content, reminderEpochMs)
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FeedWelcomeHeaderCard(
    headerState: FeedHeaderUiState,
    onLongPress: () -> Unit,
    onRefreshOrRetryWeather: () -> Unit,
) {
    val weather = headerState.weather
    val isTransparent = headerState.transparentBackground
    val hapticFeedback = LocalHapticFeedback.current
    var minLoadingWindowActive by remember { mutableStateOf(false) }
    var manualPulseKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(weather.isLoading, manualPulseKey) {
        if (weather.isLoading || manualPulseKey > 0) {
            minLoadingWindowActive = true
            delay(WEATHER_MIN_LOADING_MS)
            minLoadingWindowActive = false
        }
    }
    val showWeatherLoading = weather.enabled && (weather.isLoading || minLoadingWindowActive)

    val greetingFontSize = if (headerState.isLargeGreeting) {
        FeedHeaderUiState.LARGE_GREETING_SP.sp
    } else {
        FeedHeaderUiState.REGULAR_GREETING_SP.sp
    }

    val textShadow = if (isTransparent) {
        Shadow(
            color = Color.Black.copy(alpha = 0.45f),
            offset = Offset(0f, 1.5f),
            blurRadius = 6f,
        )
    } else {
        null
    }
    val greetingColor = if (isTransparent) Color.White else MaterialTheme.colorScheme.onSurface
    val secondaryColor = if (isTransparent) {
        Color.White.copy(alpha = 0.86f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val accentIconColor = if (isTransparent) Color.White else MaterialTheme.colorScheme.primary
    val errorColor = if (isTransparent) Color(0xFFFFB4AB) else MaterialTheme.colorScheme.error

    val headerModifier = if (isTransparent) {
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = FeedHeaderUiState.TRANSPARENT_HEADER_MIN_HEIGHT_DP.dp)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                },
            )
    } else {
        Modifier
            .fillMaxWidth()
            .height(FeedHeaderUiState.HEADER_HEIGHT_DP.dp)
            .clip(RoundedCornerShape(DecafCornerTokens.Large))
            .combinedClickable(
                onClick = {},
                onLongClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                },
            )
    }

    Surface(
        shape = RoundedCornerShape(DecafCornerTokens.Large),
        color = if (isTransparent) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = if (isTransparent) 0.dp else 1.dp,
        modifier = headerModifier,
    ) {
        Column(
            verticalArrangement = if (isTransparent) {
                Arrangement.spacedBy(10.dp)
            } else {
                Arrangement.SpaceBetween
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isTransparent) {
                        Modifier.padding(horizontal = 4.dp, vertical = 12.dp)
                    } else {
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp, vertical = 18.dp)
                    },
                ),
        ) {
            Text(
                text = headerState.greetingText.ifBlank { "你好" },
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = greetingFontSize,
                    lineHeight = (greetingFontSize.value + 7f).sp,
                    fontWeight = FontWeight.SemiBold,
                    shadow = textShadow,
                ),
                color = greetingColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                when {
                    !weather.enabled -> {
                        Text(
                            text = "天气显示已关闭 · 长按配置",
                            style = MaterialTheme.typography.bodySmall.copy(shadow = textShadow),
                            color = secondaryColor,
                        )
                    }
                    showWeatherLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MorphLoadingBadge(tint = accentIconColor)
                            Text(
                                text = "正在获取 ${weather.city} 天气…",
                                style = MaterialTheme.typography.bodyMedium.copy(shadow = textShadow),
                                color = secondaryColor,
                            )
                        }
                    }
                    weather.hasError -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(DecafCornerTokens.Small))
                                .clickable {
                                    manualPulseKey += 1
                                    onRefreshOrRetryWeather()
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "重试天气",
                                tint = errorColor,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = weather.errorMessage ?: "天气加载失败，点击重试",
                                style = MaterialTheme.typography.bodyMedium.copy(shadow = textShadow),
                                color = errorColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = null,
                                tint = accentIconColor,
                                modifier = Modifier.size(18.dp),
                            )
                            val tempPart = weather.temperatureText ?: "--°"
                            val condPart = weather.conditionText?.let { " · $it" } ?: ""
                            Text(
                                text = "${weather.city} · $tempPart$condPart",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    shadow = textShadow,
                                ),
                                color = secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = {
                                manualPulseKey += 1
                                onRefreshOrRetryWeather()
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新天气",
                                tint = secondaryColor,
                                modifier = Modifier.size(16.dp),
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
private fun MorphLoadingBadge(
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    val transition = rememberInfiniteTransition(label = "weatherMorphLoading")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "weatherMorphProgress",
    )
    val morph = remember {
        Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided)
    }
    Box(
        modifier = Modifier
            .size(16.dp)
            .clip(MorphPolygonShape(morph = morph, progress = progress))
            .background(tint),
    )
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FeedEditableCardWrapper(
    card: FeedCardUiModel,
    isEditing: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEnterEditMode: () -> Unit,
    onExitEditMode: () -> Unit,
    onDeleteCard: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onCommitHeight: (Float) -> Unit,
    onCardTap: () -> Unit,
    content: @Composable () -> Unit,
) {
    val cardShape = RoundedCornerShape(DecafCornerTokens.Large)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val hapticFeedback = LocalHapticFeedback.current
    val bounceSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    var displayHeightDp by remember(card.id, card.heightDp, card.minHeightDp) {
        mutableFloatStateOf(
            FeedResizeMath.clampCardHeight(card.heightDp, card.minHeightDp),
        )
    }
    val handleBounceScale = remember(card.id) { Animatable(1f) }

    val isBorderlessWidget = card is FeedCardUiModel.WidgetCard
    val interactionModifier = when {
        isBorderlessWidget && !isEditing -> Modifier
        isBorderlessWidget -> Modifier.clickable(onClick = onExitEditMode)
        else -> Modifier.combinedClickable(
            onClick = {
                if (isEditing) {
                    onExitEditMode()
                } else {
                    onCardTap()
                }
            },
            onLongClick = {
                if (!isEditing) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    onEnterEditMode()
                }
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (isEditing) 8.dp else 0.dp,
                bottom = if (isEditing) 24.dp else 0.dp,
            ),
    ) {
        val baseModifier = Modifier
            .fillMaxWidth()
            .height(displayHeightDp.dp)
            .then(
                if (isEditing) {
                    Modifier
                        .shadow(elevation = 4.dp, shape = cardShape)
                        .border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = cardShape,
                        )
                } else {
                    Modifier
                },
            )
            .clip(cardShape)
            .then(interactionModifier)

        Surface(
            shape = cardShape,
            color = if (isBorderlessWidget && !isEditing) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            tonalElevation = when {
                isEditing -> 4.dp
                isBorderlessWidget -> 0.dp
                else -> 1.dp
            },
            modifier = baseModifier,
        ) {
            content()
        }

        if (isEditing) {

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 10.dp, top = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = "上移卡片",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = "下移卡片",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 0.dp, end = 0.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDeleteCard)
                    .padding(8.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .shadow(elevation = 3.dp, shape = CircleShape)
                        .clip(CircleShape)
                        .background(EditDeleteRed),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "删除卡片",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(64.dp)
                    .pointerInput(card.id, card.minHeightDp) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            var rawHeightDp = displayHeightDp
                            var lastY = down.position.y
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    val committed = FeedResizeMath.clampCardHeight(
                                        heightDp = rawHeightDp,
                                        minHeightDp = card.minHeightDp,
                                    )
                                    displayHeightDp = committed
                                    onCommitHeight(committed)
                                    break
                                }
                                val deltaYPx = change.position.y - lastY
                                lastY = change.position.y
                                change.consume()
                                val deltaDp = with(density) { deltaYPx.toDp().value }
                                val previousRaw = rawHeightDp
                                val nextRaw = previousRaw + deltaDp
                                val clamped = FeedResizeMath.clampCardHeight(
                                    heightDp = nextRaw,
                                    minHeightDp = card.minHeightDp,
                                )
                                rawHeightDp = if (FeedResizeMath.isAtBoundary(nextRaw, card.minHeightDp)) {
                                    clamped
                                } else {
                                    nextRaw
                                }
                                displayHeightDp = clamped
                                if (
                                    FeedResizeMath.shouldTriggerBoundaryBounce(
                                        previousRawHeightDp = previousRaw,
                                        newRawHeightDp = nextRaw,
                                        minHeightDp = card.minHeightDp,
                                    )
                                ) {
                                    scope.launch {
                                        handleBounceScale.animateTo(1.5f, bounceSpec)
                                        handleBounceScale.animateTo(1.0f, bounceSpec)
                                    }
                                }
                            }
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer {
                            scaleX = handleBounceScale.value
                            scaleY = handleBounceScale.value
                        }
                        .shadow(elevation = 2.dp, shape = CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun NoteCardContent(card: FeedCardUiModel.NoteCard) {
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "便签",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = card.content,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                overflow = TextOverflow.Ellipsis,
            )
        }

        card.reminderEpochMs?.let { reminderMs ->
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(DecafCornerTokens.Small))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = formatReminderTime(reminderMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun FrequentAppsCardContent(
    card: FeedCardUiModel.FrequentAppsCard,
    appsRepository: LauncherAppsRepository,
    iconShape: ExpressiveIconShape,
    interactionEnabled: Boolean,
    onAppClick: (AppEntry) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Text(
            text = card.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(10.dp))

        if (card.apps.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                Text(
                    text = "暂无常用应用记录",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val rows = remember(card.apps) { card.apps.chunked(5) }
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rows.forEach { rowApps ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (col in 0 until 5) {
                            val app = rowApps.getOrNull(col)
                            if (app != null) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(DecafCornerTokens.Small))
                                        .clickable(enabled = interactionEnabled) {
                                            onAppClick(app)
                                        }
                                        .padding(vertical = 4.dp),
                                ) {
                                    AppIconGraphic(
                                        entry = app,
                                        appsRepository = appsRepository,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clipIconMask(iconShape),
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactsCardContent(
    card: FeedCardUiModel.ContactsCard,
    hasContactsPermission: Boolean,
    interactionEnabled: Boolean,
    onContactClick: (ContactUiItem) -> Unit,
    onRequestContactsPermission: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Text(
            text = card.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(10.dp))

        when {
            !hasContactsPermission -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(enabled = interactionEnabled, onClick = onRequestContactsPermission)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "需要联系人权限，点击启用",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            card.contacts.isEmpty() -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text(
                        text = "暂无常用联系人",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                val rows = remember(card.contacts) { card.contacts.chunked(5) }
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rows.forEach { rowContacts ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            for (col in 0 until 5) {
                                val contact = rowContacts.getOrNull(col)
                                if (contact != null) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(DecafCornerTokens.Small))
                                            .clickable(enabled = interactionEnabled) {
                                                onContactClick(contact)
                                            }
                                            .padding(vertical = 4.dp),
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
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = contact.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FabMenuPillItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        shadowElevation = 3.dp,
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.5f)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeaderConfigDialog(
    initialHeader: FeedHeaderUiState,
    onDismiss: () -> Unit,
    onSave: (
        greetingText: String,
        isLargeGreeting: Boolean,
        transparentBackground: Boolean,
        weatherEnabled: Boolean,
        city: String,
    ) -> Unit,
) {
    var greetingText by remember(initialHeader) { mutableStateOf(initialHeader.greetingText) }
    var isLargeGreeting by remember(initialHeader) { mutableStateOf(initialHeader.isLargeGreeting) }
    var transparentBackground by remember(initialHeader) { mutableStateOf(initialHeader.transparentBackground) }
    var weatherEnabled by remember(initialHeader) { mutableStateOf(initialHeader.weather.enabled) }
    var city by remember(initialHeader) { mutableStateOf(initialHeader.weather.city) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "问候语与天气配置",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = greetingText,
                    onValueChange = { greetingText = it },
                    label = { Text("顶部问候语") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "问候语字号",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        ToggleButton(
                            checked = !isLargeGreeting,
                            onCheckedChange = { if (it) isLargeGreeting = false },
                            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("常规 17sp")
                        }
                        ToggleButton(
                            checked = isLargeGreeting,
                            onCheckedChange = { if (it) isLargeGreeting = true },
                            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("大号 21sp")
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                    ) {
                        Text(
                            text = "透明背景",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "移除卡片底色，文字自动高对比显示",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = transparentBackground,
                        onCheckedChange = { transparentBackground = it },
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "显示天气简报",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = weatherEnabled,
                        onCheckedChange = { weatherEnabled = it },
                    )
                }

                if (weatherEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "城市选择",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            initialHeader.availableCities.forEach { preset ->
                                FilterChip(
                                    selected = city == preset,
                                    onClick = { city = preset },
                                    label = { Text(preset) },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = city,
                            onValueChange = { city = it },
                            label = { Text("当前城市") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        greetingText.trim().ifEmpty { "你好" },
                        isLargeGreeting,
                        transparentBackground,
                        weatherEnabled,
                        city.trim().ifEmpty { "上海" },
                    )
                },
            ) {
                Text("保存")
            }
        },
    )
}

@Composable
private fun NoteEditorDialog(
    session: NoteEditorSession,
    onDismiss: () -> Unit,
    onConfirmSave: (content: String, reminderEpochMs: Long?) -> Unit,
) {
    var content by remember(session) { mutableStateOf(session.initialContent) }
    var draftReminderEpochMs by remember(session) { mutableStateOf(session.initialReminderEpochMs) }
    var showReminderPresets by remember(session) { mutableStateOf(false) }

    val hasContent = content.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (session.noteId == null) "新建便签" else "编辑便签",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("便签内容") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )

                Surface(
                    shape = RoundedCornerShape(DecafCornerTokens.Medium),
                    color = if (draftReminderEpochMs != null) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (hasContent) 1.0f else 0.5f)
                        .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                        .clickable(enabled = hasContent) {
                            showReminderPresets = !showReminderPresets
                        },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (draftReminderEpochMs != null) {
                                    Icons.Rounded.NotificationsActive
                                } else {
                                    Icons.Rounded.Notifications
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = draftReminderEpochMs?.let { "提醒：${formatReminderTime(it)}" }
                                    ?: "添加提醒",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        if (draftReminderEpochMs != null && hasContent) {
                            IconButton(
                                onClick = { draftReminderEpochMs = null },
                                modifier = Modifier.size(24.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清除提醒",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                if (showReminderPresets && hasContent) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                draftReminderEpochMs = System.currentTimeMillis() + 3_600_000L
                                showReminderPresets = false
                            },
                            label = { Text("1 小时后") },
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                draftReminderEpochMs = nextHourTargetMillis(hour = 20)
                                showReminderPresets = false
                            },
                            label = { Text("今晚 20:00") },
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                draftReminderEpochMs = nextHourTargetMillis(hour = 9)
                                showReminderPresets = false
                            },
                            label = { Text("明早 09:00") },
                        )
                    }
                }
            }
        },
        dismissButton = {
            if (hasContent) {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (hasContent) {
                        onConfirmSave(content.trim(), draftReminderEpochMs)
                    } else {

                        onDismiss()
                    }
                },
            ) {
                if (hasContent) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("完成")
                } else {
                    Text("取消")
                }
            }
        },
    )
}

private fun formatReminderTime(epochMs: Long): String {
    val formatter = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault())
    return formatter.format(Date(epochMs))
}

private fun nextHourTargetMillis(hour: Int): Long {
    val now = System.currentTimeMillis()
    val calendar = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= now) {
            add(Calendar.DAY_OF_YEAR, 1)
        }
    }
    return calendar.timeInMillis
}
