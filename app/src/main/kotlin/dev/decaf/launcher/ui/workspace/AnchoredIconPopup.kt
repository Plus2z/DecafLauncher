package dev.decaf.launcher.ui.workspace

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.AppShortcutItem
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.workspace.WorkspaceCellItem
import dev.decaf.launcher.core.theme.DecafCornerTokens
import kotlin.math.roundToInt

enum class PopupVerticalPlacement {
    ABOVE,
    BELOW,
}

@Immutable
data class AnchoredPopupPosition(
    val offset: IntOffset,
    val placement: PopupVerticalPlacement,
)

fun computeAnchoredPopupPosition(
    anchorBounds: Rect,
    popupWidthPx: Int,
    popupHeightPx: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    topInsetPx: Int,
    bottomInsetPx: Int,
    edgeMarginPx: Int,
    anchorGapPx: Int,
): AnchoredPopupPosition {
    val safePopupW = popupWidthPx.coerceAtLeast(0)
    val safePopupH = popupHeightPx.coerceAtLeast(0)

    val minX = edgeMarginPx
    val maxX = (viewportWidthPx - safePopupW - edgeMarginPx).coerceAtLeast(minX)
    val idealX = (anchorBounds.center.x - safePopupW / 2f).roundToInt()
    val clampedX = idealX.coerceIn(minX, maxX)

    val minY = topInsetPx + edgeMarginPx
    val bottomLimit = (viewportHeightPx - bottomInsetPx - edgeMarginPx).coerceAtLeast(minY)
    val maxY = (bottomLimit - safePopupH).coerceAtLeast(minY)

    val spaceAbove = anchorBounds.top - anchorGapPx - minY
    val spaceBelow = bottomLimit - (anchorBounds.bottom + anchorGapPx)

    val placement = when {
        spaceAbove >= safePopupH -> PopupVerticalPlacement.ABOVE
        spaceBelow >= safePopupH -> PopupVerticalPlacement.BELOW
        spaceAbove >= spaceBelow -> PopupVerticalPlacement.ABOVE
        else -> PopupVerticalPlacement.BELOW
    }

    val rawY = when (placement) {
        PopupVerticalPlacement.ABOVE -> (anchorBounds.top - anchorGapPx - safePopupH).roundToInt()
        PopupVerticalPlacement.BELOW -> (anchorBounds.bottom + anchorGapPx).roundToInt()
    }
    val clampedY = rawY.coerceIn(minY, maxY)

    return AnchoredPopupPosition(
        offset = IntOffset(clampedX, clampedY),
        placement = placement,
    )
}

enum class IconPopupSurface {
    HOME_APP,
    HOME_FOLDER,
    HOTSEAT_APP,
    DRAWER_APP,
}

@Immutable
sealed interface IconPopupTarget {
    val surface: IconPopupSurface
    val appEntryOrNull: AppEntry?

    data class HomeApp(
        val item: WorkspaceCellItem.AppItem,
    ) : IconPopupTarget {
        override val surface: IconPopupSurface get() = IconPopupSurface.HOME_APP
        override val appEntryOrNull: AppEntry get() = item.entry
    }

    data class HomeFolder(
        val item: WorkspaceCellItem.FolderItem,
    ) : IconPopupTarget {
        override val surface: IconPopupSurface get() = IconPopupSurface.HOME_FOLDER
        override val appEntryOrNull: AppEntry? get() = null
    }

    data class HotseatApp(
        val entry: AppEntry,
    ) : IconPopupTarget {
        override val surface: IconPopupSurface get() = IconPopupSurface.HOTSEAT_APP
        override val appEntryOrNull: AppEntry get() = entry
    }

    data class DrawerApp(
        val entry: AppEntry,
    ) : IconPopupTarget {
        override val surface: IconPopupSurface get() = IconPopupSurface.DRAWER_APP
        override val appEntryOrNull: AppEntry get() = entry
    }
}

@Immutable
data class ActiveIconPopup(
    val target: IconPopupTarget,
    val anchorBounds: Rect,
)

enum class IconPopupActionId {
    ADD_TO_HOME,
    PIN_TO_HOTSEAT,
    UNPIN_FROM_HOTSEAT,
    RENAME_FOLDER,
    APP_INFO,
    REMOVE_FROM_HOME,
    UNINSTALL,
}

@Immutable
data class IconPopupAction(
    val id: IconPopupActionId,
    val label: String,
    val isDestructive: Boolean = false,
)

fun buildPopupActions(
    target: IconPopupTarget,
    useDrawerMode: Boolean,
    isPinnedToHotseat: Boolean,
): List<IconPopupAction> = buildPopupActions(
    surface = target.surface,
    useDrawerMode = useDrawerMode,
    isPinnedToHotseat = isPinnedToHotseat,
)

fun buildPopupActions(
    surface: IconPopupSurface,
    useDrawerMode: Boolean,
    isPinnedToHotseat: Boolean,
): List<IconPopupAction> {
    return when (surface) {
        IconPopupSurface.HOME_APP -> buildList {
            add(
                if (isPinnedToHotseat) {
                    IconPopupAction(IconPopupActionId.UNPIN_FROM_HOTSEAT, "取消底栏固定")
                } else {
                    IconPopupAction(IconPopupActionId.PIN_TO_HOTSEAT, "固定到底栏")
                },
            )
            add(IconPopupAction(IconPopupActionId.APP_INFO, "应用信息"))
            if (useDrawerMode) {
                add(IconPopupAction(IconPopupActionId.REMOVE_FROM_HOME, "从主屏移除"))
            }
            add(IconPopupAction(IconPopupActionId.UNINSTALL, "卸载", isDestructive = true))
        }
        IconPopupSurface.HOME_FOLDER -> buildList {
            add(IconPopupAction(IconPopupActionId.RENAME_FOLDER, "重命名文件夹"))
            if (useDrawerMode) {
                add(IconPopupAction(IconPopupActionId.REMOVE_FROM_HOME, "从主屏移除"))
            }
        }
        IconPopupSurface.HOTSEAT_APP -> listOf(
            IconPopupAction(IconPopupActionId.UNPIN_FROM_HOTSEAT, "从底栏移除"),
            IconPopupAction(IconPopupActionId.APP_INFO, "应用信息"),
            IconPopupAction(IconPopupActionId.UNINSTALL, "卸载", isDestructive = true),
        )
        IconPopupSurface.DRAWER_APP -> listOf(
            IconPopupAction(IconPopupActionId.ADD_TO_HOME, "添加到桌面"),
            if (isPinnedToHotseat) {
                IconPopupAction(IconPopupActionId.UNPIN_FROM_HOTSEAT, "取消底栏固定")
            } else {
                IconPopupAction(IconPopupActionId.PIN_TO_HOTSEAT, "固定到底栏")
            },
            IconPopupAction(IconPopupActionId.APP_INFO, "应用信息"),
            IconPopupAction(IconPopupActionId.UNINSTALL, "卸载", isDestructive = true),
        )
    }
}

private fun iconForPopupAction(id: IconPopupActionId): ImageVector {
    return when (id) {
        IconPopupActionId.ADD_TO_HOME -> Icons.Rounded.Apps
        IconPopupActionId.PIN_TO_HOTSEAT -> Icons.Rounded.PushPin
        IconPopupActionId.UNPIN_FROM_HOTSEAT -> Icons.Rounded.Close
        IconPopupActionId.RENAME_FOLDER -> Icons.Rounded.Edit
        IconPopupActionId.APP_INFO -> Icons.Rounded.Info
        IconPopupActionId.REMOVE_FROM_HOME -> Icons.Rounded.Close
        IconPopupActionId.UNINSTALL -> Icons.Rounded.DeleteOutline
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AnchoredIconPopupOverlay(
    popup: ActiveIconPopup,
    appsRepository: LauncherAppsRepository,
    useDrawerMode: Boolean,
    isPinnedToHotseat: Boolean,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    topInsetPx: Int,
    bottomInsetPx: Int,
    onShortcutClick: (AppShortcutItem) -> Unit,
    onActionClick: (IconPopupActionId) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val edgeMarginPx = with(density) { 12.dp.roundToPx() }
    val anchorGapPx = with(density) { 8.dp.roundToPx() }
    val shortcutsRevision by appsRepository.shortcutsRevision.collectAsState()

    val appEntry = popup.target.appEntryOrNull
    var shortcuts by remember(appEntry?.key, shortcutsRevision) {
        mutableStateOf<List<AppShortcutItem>>(emptyList())
    }

    LaunchedEffect(appEntry?.key, shortcutsRevision) {
        shortcuts = if (appEntry != null && appsRepository.hasShortcutHostPermission()) {
            appsRepository.loadShortcuts(appEntry)
        } else {
            emptyList()
        }
    }

    val actions = remember(popup.target, useDrawerMode, isPinnedToHotseat) {
        buildPopupActions(
            target = popup.target,
            useDrawerMode = useDrawerMode,
            isPinnedToHotseat = isPinnedToHotseat,
        )
    }

    var popupSize by remember { mutableStateOf(IntSize.Zero) }
    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(popup) {
        isVisible = true
    }

    val revealScale by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0.86f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "anchoredPopupScale",
    )
    val revealAlpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "anchoredPopupAlpha",
    )

    val position = remember(
        popup.anchorBounds,
        popupSize,
        viewportWidthPx,
        viewportHeightPx,
        topInsetPx,
        bottomInsetPx,
        edgeMarginPx,
        anchorGapPx,
    ) {
        val estimatedWidthPx = if (popupSize.width > 0) {
            popupSize.width
        } else {
            with(density) { 236.dp.roundToPx() }
        }
        val estimatedHeightPx = if (popupSize.height > 0) {
            popupSize.height
        } else {
            with(density) { 180.dp.roundToPx() }
        }
        computeAnchoredPopupPosition(
            anchorBounds = popup.anchorBounds,
            popupWidthPx = estimatedWidthPx,
            popupHeightPx = estimatedHeightPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            topInsetPx = topInsetPx,
            bottomInsetPx = bottomInsetPx,
            edgeMarginPx = edgeMarginPx,
            anchorGapPx = anchorGapPx,
        )
    }

    val transformOriginY = if (position.placement == PopupVerticalPlacement.ABOVE) 1f else 0f
    val transformOriginX = if (popupSize.width > 0) {
        ((popup.anchorBounds.center.x - position.offset.x) / popupSize.width.toFloat()).coerceIn(0.15f, 0.85f)
    } else {
        0.5f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(popup) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onDismiss()
                }
            },
    ) {
        Surface(
            shape = RoundedCornerShape(DecafCornerTokens.ExtraLarge),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .offset { position.offset }
                .width(236.dp)
                .onSizeChanged { popupSize = it }
                .graphicsLayer {
                    scaleX = revealScale
                    scaleY = revealScale
                    alpha = if (popupSize.width > 0) revealAlpha else 0f
                    transformOrigin = TransformOrigin(transformOriginX, transformOriginY)
                }
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(DecafCornerTokens.ExtraLarge),
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                if (shortcuts.isNotEmpty()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        for (shortcut in shortcuts) {
                            ShortcutPopupRow(
                                shortcut = shortcut,
                                appsRepository = appsRepository,
                                onClick = { onShortcutClick(shortcut) },
                            )
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    for (action in actions) {
                        PopupActionRow(
                            icon = iconForPopupAction(action.id),
                            label = action.label,
                            isDestructive = action.isDestructive,
                            onClick = { onActionClick(action.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutPopupRow(
    shortcut: AppShortcutItem,
    appsRepository: LauncherAppsRepository,
    onClick: () -> Unit,
) {
    val iconRevision by appsRepository.shortcutIconRevision.collectAsState()
    val cached = appsRepository.getCachedShortcutIcon(shortcut)
    var iconBitmap by remember(shortcut.packageName, shortcut.id, shortcut.userHandle) {
        mutableStateOf(cached)
    }
    var loadedRevision by remember(shortcut.packageName, shortcut.id, shortcut.userHandle) {
        mutableLongStateOf(if (cached != null) iconRevision else -1L)
    }

    if (cached != null && (iconBitmap !== cached || loadedRevision != iconRevision)) {
        iconBitmap = cached
        loadedRevision = iconRevision
    }

    LaunchedEffect(shortcut.packageName, shortcut.id, shortcut.userHandle, iconRevision) {
        if (iconBitmap != null && loadedRevision == iconRevision) {
            return@LaunchedEffect
        }
        val loaded = appsRepository.loadShortcutIcon(shortcut)
        if (loaded != null) {
            iconBitmap = loaded
            loadedRevision = iconRevision
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DecafCornerTokens.Medium))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        val bmp = iconBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = shortcut.shortLabel,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape),
            )
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Text(
            text = shortcut.shortLabel.ifBlank { shortcut.longLabel },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PopupActionRow(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DecafCornerTokens.Medium))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(28.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun FolderRenameDialog(
    currentTitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftTitle by remember(currentTitle) { mutableStateOf(currentTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重命名文件夹") },
        text = {
            OutlinedTextField(
                value = draftTitle,
                onValueChange = { draftTitle = it },
                singleLine = true,
                placeholder = { Text("文件夹") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(draftTitle) },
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
