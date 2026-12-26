package dev.decaf.launcher.ui.drawer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.hasMask
import dev.decaf.launcher.core.theme.toComposeShape
import dev.decaf.launcher.ui.workspace.AppIconGraphic

const val HOTSEAT_SLOT_COUNT: Int = 5

enum class HotseatDrawerTriggerPlacement {
    NONE,
    CENTER,
    END,
}

sealed interface HotseatSlot {
    data class App(val entry: AppEntry?) : HotseatSlot
    data object DrawerTrigger : HotseatSlot
}

fun resolveHotseatSlots(
    slots: List<AppEntry?>,
    triggerPlacement: HotseatDrawerTriggerPlacement,
): List<HotseatSlot> {
    return when (triggerPlacement) {
        HotseatDrawerTriggerPlacement.NONE -> {
            List(HOTSEAT_SLOT_COUNT) { index -> HotseatSlot.App(slots.getOrNull(index)) }
        }
        HotseatDrawerTriggerPlacement.CENTER -> {
            val nonNullFallback = if (slots.size >= HOTSEAT_SLOT_COUNT && slots[2] == null) {
                listOf(slots[0], slots[1], slots[3], slots[4])
            } else {
                listOf(slots.getOrNull(0), slots.getOrNull(1), slots.getOrNull(2), slots.getOrNull(3))
            }
            listOf(
                HotseatSlot.App(nonNullFallback[0]),
                HotseatSlot.App(nonNullFallback[1]),
                HotseatSlot.DrawerTrigger,
                HotseatSlot.App(nonNullFallback[2]),
                HotseatSlot.App(nonNullFallback[3]),
            )
        }
        HotseatDrawerTriggerPlacement.END -> {
            listOf(
                HotseatSlot.App(slots.getOrNull(0)),
                HotseatSlot.App(slots.getOrNull(1)),
                HotseatSlot.App(slots.getOrNull(2)),
                HotseatSlot.App(slots.getOrNull(3)),
                HotseatSlot.DrawerTrigger,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HotseatBar(
    slots: List<AppEntry?>,
    appsRepository: LauncherAppsRepository,
    onAppClick: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
    onAppLongClick: ((AppEntry, Rect) -> Unit)? = null,
    onOpenDrawer: (() -> Unit)? = null,
    drawerTriggerPlacement: HotseatDrawerTriggerPlacement = HotseatDrawerTriggerPlacement.NONE,
    iconSize: Dp = 56.dp,
    iconShape: ExpressiveIconShape = ExpressiveIconShape.SYSTEM_DEFAULT,
    hideLabels: Boolean = true,
    isDarkPlate: Boolean = false,
    showContainerPill: Boolean = true,
) {
    val effectivePlacement = if (onOpenDrawer != null) {
        drawerTriggerPlacement
    } else {
        HotseatDrawerTriggerPlacement.NONE
    }
    val resolvedSlots = remember(slots, effectivePlacement) {
        resolveHotseatSlots(slots, effectivePlacement)
    }

    val labelColor = if (isDarkPlate) Color.White else Color(0xFF1A1C1E)
    val labelShadowColor = if (isDarkPlate) {
        Color.Black.copy(alpha = 0.50f)
    } else {
        Color.White.copy(alpha = 0.65f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val dockContent: @Composable () -> Unit = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                resolvedSlots.forEachIndexed { index, slot ->
                    val slotKey = when (slot) {
                        is HotseatSlot.App -> slot.entry?.key?.storageKey?.let { "app_$it" } ?: "empty_$index"
                        HotseatSlot.DrawerTrigger -> "drawer_trigger"
                    }
                    key(slotKey) {
                        when (slot) {
                            is HotseatSlot.App -> {
                                val entry = slot.entry
                                if (entry != null) {
                                    HotseatAppItem(
                                        entry = entry,
                                        appsRepository = appsRepository,
                                        iconSize = iconSize,
                                        iconShape = iconShape,
                                        hideLabels = hideLabels,
                                        labelColor = labelColor,
                                        labelShadowColor = labelShadowColor,
                                        onClick = { onAppClick(entry) },
                                        onLongClick = onAppLongClick?.let { callback ->
                                            { bounds -> callback(entry, bounds) }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                            HotseatSlot.DrawerTrigger -> {
                                HotseatDrawerTriggerButton(
                                    iconSize = iconSize,
                                    hideLabels = hideLabels,
                                    labelColor = labelColor,
                                    labelShadowColor = labelShadowColor,
                                    onClick = { onOpenDrawer?.invoke() },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showContainerPill) {
            val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
            val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
            Surface(
                shape = RoundedCornerShape(DecafCornerTokens.ExtraLarge),
                color = containerColor,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(DecafCornerTokens.ExtraLarge),
                    ),
            ) {
                dockContent()
            }
        } else {
            dockContent()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun HotseatAppItem(
    entry: AppEntry,
    appsRepository: LauncherAppsRepository,
    iconSize: Dp,
    iconShape: ExpressiveIconShape,
    hideLabels: Boolean,
    labelColor: Color,
    labelShadowColor: Color,
    onClick: () -> Unit,
    onLongClick: ((Rect) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var itemBounds by remember { mutableStateOf(Rect.Zero) }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1.0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "hotseatIconPressScale",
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
            .padding(vertical = 2.dp),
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
        if (!hideLabels) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = entry.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun HotseatDrawerTriggerButton(
    iconSize: Dp,
    hideLabels: Boolean,
    labelColor: Color,
    labelShadowColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1.0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "hotseatDrawerTriggerScale",
    )
    val triggerShape = if (isPressed) {
        RoundedCornerShape(DecafCornerTokens.Medium)
    } else {
        CircleShape
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(iconSize)
                .clip(triggerShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = "全部应用",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(iconSize * 0.48f),
            )
        }
        if (!hideLabels) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "全部应用",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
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
