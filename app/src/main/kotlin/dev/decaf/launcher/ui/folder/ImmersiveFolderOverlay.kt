package dev.decaf.launcher.ui.folder

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.workspace.WorkspaceCellItem
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.toComposeShape
import dev.decaf.launcher.ui.workspace.AppIconGraphic
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ImmersiveFolderOverlay(
    folders: List<WorkspaceCellItem.FolderItem>,
    initialFolderId: String,
    originScreenPos: Offset,
    appsRepository: LauncherAppsRepository,
    iconShape: ExpressiveIconShape,
    onDismiss: () -> Unit,
    onAppClick: (AppEntry) -> Unit,
    onRenameFolder: (folderId: String, newTitle: String) -> Unit,
    onExtractToWorkspace: (folderId: String, app: AppEntry, rootPointerOffset: Offset) -> Unit,
    onExtractDragMove: (dragDelta: Offset) -> Unit,
    onExtractDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (folders.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val initialIndex = remember(initialFolderId, folders) {
        folders.indexOfFirst { it.id == initialFolderId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { folders.size })
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var isOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { isOpen = true }

    val openProgress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "folderOpenScale",
    )
    val scrimAlpha by animateFloatAsState(
        targetValue = if (isOpen) 0.30f else 0f,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "folderScrim",
    )

    val dragOffsetY = remember { Animatable(0f) }
    val dismissDistancePx = with(density) { 180.dp.toPx() }
    var isEditingTitle by remember { mutableStateOf(false) }
    var folderBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var isVisualHiddenForExtraction by remember { mutableStateOf(false) }

    val defaultSpatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = if (isVisualHiddenForExtraction) 0f else 1f
            }
            .background(
                Color.Black.copy(
                    alpha = (scrimAlpha * (1f - (dragOffsetY.value / (dismissDistancePx * 2f)).coerceIn(0f, 1f)))
                        .coerceIn(0f, 0.30f),
                ),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            contentPadding = PaddingValues(horizontal = 24.dp),
            pageSpacing = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, dragOffsetY.value.roundToInt()) }
                .graphicsLayer {
                    val scale = 0.72f + 0.28f * openProgress
                    scaleX = scale
                    scaleY = scale
                    alpha = openProgress.coerceIn(0f, 1f)
                },
        ) { pageIdx ->
            val folder = folders.getOrNull(pageIdx) ?: return@HorizontalPager
            val gridState = rememberLazyGridState()
            var draftTitle by remember(folder.id, folder.title) { mutableStateOf(folder.title) }

            val canPullDown = !isEditingTitle &&
                gridState.firstVisibleItemIndex == 0 &&
                gridState.firstVisibleItemScrollOffset == 0

            val draggableState = rememberDraggableState { delta ->
                if (canPullDown && (dragOffsetY.value > 0f || delta > 0f)) {
                    scope.launch {
                        dragOffsetY.snapTo((dragOffsetY.value + delta).coerceAtLeast(0f))
                    }
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = RoundedCornerShape(DecafCornerTokens.ExtraLarge),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                    tonalElevation = 8.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 420.dp)
                        .onGloballyPositioned { coords ->
                            if (pageIdx == pagerState.currentPage) {
                                folderBoundsInRoot = coords.boundsInRoot()
                            }
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {  },
                        )
                        .draggable(
                            state = draggableState,
                            orientation = Orientation.Vertical,
                            enabled = canPullDown,
                            onDragStopped = { velocity ->
                                val progress = dragOffsetY.value / dismissDistancePx
                                if (velocity > 1000f || progress >= 0.35f) {
                                    onDismiss()
                                } else {
                                    scope.launch {
                                        dragOffsetY.animateTo(0f, animationSpec = defaultSpatialSpec)
                                    }
                                }
                            },
                        ),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                    ) {

                        if (isEditingTitle && pageIdx == pagerState.currentPage) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp),
                            ) {
                                BasicTextField(
                                    value = draftTitle,
                                    onValueChange = { draftTitle = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.headlineSmall.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            isEditingTitle = false
                                            onRenameFolder(folder.id, draftTitle)
                                        },
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        isEditingTitle = false
                                        onRenameFolder(folder.id, draftTitle)
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "完成重命名",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = folder.title,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                                    .clickable { isEditingTitle = true }
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            state = gridState,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            items(
                                items = folder.apps,
                                key = { it.key.storageKey },
                            ) { entry ->
                                var itemRootRect by remember { mutableStateOf(Rect.Zero) }
                                var itemCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                var extracted by remember { mutableStateOf(false) }

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .onGloballyPositioned { coords ->
                                            itemCoords = coords
                                            itemRootRect = coords.boundsInRoot()
                                        }
                                        .clickable { onAppClick(entry) }
                                        .pointerInput(folder.id, entry.key) {
                                            var dragPointer = Offset.Zero
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { localOffset ->
                                                    extracted = false
                                                    val coords = itemCoords
                                                    dragPointer = if (coords != null && coords.isAttached) {
                                                        coords.localToRoot(localOffset)
                                                    } else {
                                                        itemRootRect.topLeft + localOffset
                                                    }
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    val coords = itemCoords
                                                    dragPointer = if (coords != null && coords.isAttached) {
                                                        coords.localToRoot(change.position)
                                                    } else {
                                                        dragPointer + dragAmount
                                                    }
                                                    if (!extracted &&
                                                        folderBoundsInRoot != Rect.Zero &&
                                                        !folderBoundsInRoot.contains(dragPointer)
                                                    ) {
                                                        extracted = true
                                                        isVisualHiddenForExtraction = true
                                                        onExtractToWorkspace(folder.id, entry, dragPointer)
                                                    } else if (extracted) {
                                                        onExtractDragMove(dragPointer)
                                                    }
                                                },
                                                onDragEnd = {
                                                    if (extracted) onExtractDragEnd()
                                                },
                                                onDragCancel = {
                                                    if (extracted) onExtractDragEnd()
                                                },
                                            )
                                        }
                                        .padding(4.dp),
                                ) {
                                    AppIconGraphic(
                                        entry = entry,
                                        appsRepository = appsRepository,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(iconShape.toComposeShape()),
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))

                                    Text(
                                        text = entry.label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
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
