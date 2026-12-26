package dev.decaf.launcher.ui.workspace

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.workspace.WorkspaceCellItem
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.clipIconMask
import dev.decaf.launcher.core.theme.hasMask
import dev.decaf.launcher.core.theme.toComposeShape

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WorkspaceCellView(
    item: WorkspaceCellItem,
    appsRepository: LauncherAppsRepository,
    iconSize: Dp,
    iconShape: ExpressiveIconShape,
    hideLabels: Boolean,
    labelColor: Color,
    labelShadowColor: Color,
    isDarkPlate: Boolean,
    isMergeTarget: Boolean,
    isBeingDragged: Boolean,
    onClick: () -> Unit,
    onLongPress: (anchorBounds: Rect) -> Unit,
    onDragStart: (rootOffset: Offset) -> Unit,
    onDragMove: (dragDelta: Offset) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
    longPressEnabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val hapticFeedback = LocalHapticFeedback.current
    var cellBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var cellCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentLongPressEnabled by rememberUpdatedState(longPressEnabled)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragMove by rememberUpdatedState(onDragMove)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1.0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "iconPressScale",
    )
    val mergeHaloScale by animateFloatAsState(
        targetValue = if (isMergeTarget) 1.14f else 0.92f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "mergeHaloScale",
    )
    val mergeHaloAlpha by animateFloatAsState(
        targetValue = if (isMergeTarget) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "mergeHaloAlpha",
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
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .onGloballyPositioned { coords ->
                cellCoords = coords
                cellBoundsInRoot = coords.boundsInRoot()
            }
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (isBeingDragged) 0.25f else 1f
            }
            .pointerInput(item.id) {
                fun resolveRootOffset(localPos: Offset, fallback: Offset? = null): Offset {
                    val coords = cellCoords
                    return if (coords != null && coords.isAttached) {
                        coords.localToRoot(localPos)
                    } else {
                        fallback ?: (cellBoundsInRoot.topLeft + localPos)
                    }
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentLongPressEnabled) {
                        return@awaitEachGesture
                    }
                    val touchSlop = viewConfiguration.touchSlop
                    var lastLocalPos = down.position
                    val cancelledBeforeLongPress = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: return@withTimeoutOrNull true
                            if (!change.pressed || change.isConsumed) {
                                return@withTimeoutOrNull true
                            }
                            lastLocalPos = change.position
                            if ((change.position - down.position).getDistance() > touchSlop) {
                                return@withTimeoutOrNull true
                            }
                        }
                    }
                    if (cancelledBeforeLongPress == true) {
                        return@awaitEachGesture
                    }

                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    val coords = cellCoords
                    val anchorBounds = if (coords != null && coords.isAttached) {
                        coords.boundsInRoot()
                    } else {
                        cellBoundsInRoot
                    }
                    currentOnLongPress(anchorBounds)

                    val longPressOrigin = lastLocalPos
                    var fallbackPointer = resolveRootOffset(longPressOrigin)
                    var dragStarted = false
                    var dragEnded = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                if (dragStarted) {
                                    dragEnded = true
                                    currentOnDragEnd()
                                }
                                break
                            }
                            change.consume()
                            if (!dragStarted) {
                                if ((change.position - longPressOrigin).getDistance() > touchSlop) {
                                    dragStarted = true
                                    val rootPos = resolveRootOffset(change.position)
                                    fallbackPointer = rootPos
                                    currentOnDragStart(rootPos)
                                }
                            } else {
                                val rootPos = resolveRootOffset(
                                    localPos = change.position,
                                    fallback = fallbackPointer + change.positionChangeIgnoreConsumed(),
                                )
                                fallbackPointer = rootPos
                                currentOnDragMove(rootPos)
                            }
                        }
                    } finally {
                        if (dragStarted && !dragEnded) {
                            currentOnDragEnd()
                        }
                    }
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(iconSize + 10.dp),
        ) {
            if (mergeHaloAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .size(iconSize + 8.dp)
                        .graphicsLayer {
                            scaleX = mergeHaloScale
                            scaleY = mergeHaloScale
                            alpha = mergeHaloAlpha
                        }
                        .clip(RoundedCornerShape(DecafCornerTokens.Large))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                        .border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(DecafCornerTokens.Large),
                        ),
                )
            }

            when (item) {
                is WorkspaceCellItem.AppItem -> {
                    AppIconGraphic(
                        entry = item.entry,
                        appsRepository = appsRepository,
                        modifier = Modifier
                            .size(iconSize)
                            .then(
                                if (iconMaskShape != null) Modifier.clip(iconMaskShape) else Modifier,
                            ),
                    )
                }
                is WorkspaceCellItem.FolderItem -> {
                    FolderThumbnailGraphic(
                        apps = item.apps,
                        appsRepository = appsRepository,
                        isDarkPlate = isDarkPlate,
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
        }

        if (!hideLabels) {
            Spacer(modifier = Modifier.height(2.dp))

            val labelText = when (item) {
                is WorkspaceCellItem.AppItem -> item.entry.label
                is WorkspaceCellItem.FolderItem -> item.title
            }

            Text(
                text = labelText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    letterSpacing = (-0.02).em,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    shadow = Shadow(
                        color = labelShadowColor,
                        offset = Offset(0f, 2f),
                        blurRadius = 6f,
                    ),
                ),
                color = labelColor,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun AppIconGraphic(
    entry: AppEntry,
    appsRepository: LauncherAppsRepository,
    modifier: Modifier = Modifier,
) {
    val iconRevision by appsRepository.iconRevision.collectAsState()
    val cached = appsRepository.getCachedIcon(entry)
    var iconBitmap by remember(entry.key) { mutableStateOf(cached) }
    var loadedRevision by remember(entry.key) {
        mutableLongStateOf(if (cached != null) iconRevision else -1L)
    }

    if (cached != null && (iconBitmap !== cached || loadedRevision != iconRevision)) {
        iconBitmap = cached
        loadedRevision = iconRevision
    }

    LaunchedEffect(entry.key, iconRevision) {
        if (iconBitmap != null && loadedRevision == iconRevision) {
            return@LaunchedEffect
        }
        val retryDelaysMs = longArrayOf(0L, 150L, 450L)
        for (waitMs in retryDelaysMs) {
            if (waitMs > 0L) delay(waitMs)
            val loaded = appsRepository.loadIcon(entry)
            if (loaded != null) {
                iconBitmap = loaded
                loadedRevision = iconRevision
                return@LaunchedEffect
            }
        }
    }

    val bmp = iconBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = entry.label,
            modifier = modifier,
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Text(
                text = entry.label.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun FolderThumbnailGraphic(
    apps: List<AppEntry>,
    appsRepository: LauncherAppsRepository,
    isDarkPlate: Boolean,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isDarkPlate) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    val borderColor = if (isDarkPlate) {
        Color.White.copy(alpha = 0.24f)
    } else {
        Color.Black.copy(alpha = 0.12f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(DecafCornerTokens.Large))
            .background(containerColor)
            .border(1.dp, borderColor, RoundedCornerShape(DecafCornerTokens.Large))
            .padding(6.dp),
    ) {
        val previewApps = apps.take(4)
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            for (r in 0 until 2) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    for (c in 0 until 2) {
                        val idx = r * 2 + c
                        val child = previewApps.getOrNull(idx)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize(),
                        ) {
                            if (child != null) {
                                key(child.key) {
                                    AppIconGraphic(
                                        entry = child,
                                        appsRepository = appsRepository,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(6.dp)),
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
