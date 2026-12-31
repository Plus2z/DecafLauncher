package dev.decaf.launcher.ui.feed

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isNotEmpty
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.HctColorEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

internal fun formatWidgetChoiceSubtitle(
    choice: WidgetChoiceUi,
    enabled: Boolean,
    maxRowsAllowed: Int?,
): String {
    if (!enabled && maxRowsAllowed != null) {
        return "需 $maxRowsAllowed 行以内"
    }
    choice.description?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    if (choice.minWidthDp > 0 && choice.minHeightDp > 0) {
        return "${choice.minWidthDp}×${choice.minHeightDp} dp"
    }
    if (choice.minResizeWidthDp > 0 && choice.minResizeHeightDp > 0) {
        return "${choice.minResizeWidthDp}×${choice.minResizeHeightDp} dp"
    }
    return "默认 ${choice.minSpanX}×${choice.minSpanY} 格"
}

internal fun resolveWidgetPreviewAspectRatio(choice: WidgetChoiceUi): Float {
    choice.previewAspectRatio?.takeIf { it.isFinite() && it > 0.1f }?.let {
        return it.coerceIn(0.55f, 3.2f)
    }
    if (choice.minSpanX > 0 && choice.minSpanY > 0) {
        return (choice.minSpanX.toFloat() / choice.minSpanY.toFloat()).coerceIn(0.55f, 3.2f)
    }
    if (choice.minWidthDp > 0 && choice.minHeightDp > 0) {
        return (choice.minWidthDp.toFloat() / choice.minHeightDp.toFloat()).coerceIn(0.55f, 3.2f)
    }
    return 1f
}

internal fun resolveModalSheetLightStatusBars(
    sheetOffsetPx: Float,
    dragHandleTopInWindowPx: Float,
    statusBarHeightPx: Float,
    dragHandleTolerancePx: Float,
    sheetSurfaceIsLight: Boolean,
    backdropStatusBarIsLight: Boolean,
): Boolean {
    if (statusBarHeightPx <= 0f) return backdropStatusBarIsLight
    val offsetCovers = sheetOffsetPx.isFinite() && sheetOffsetPx <= statusBarHeightPx * 0.5f
    val handleCovers = dragHandleTopInWindowPx.isFinite() &&
        dragHandleTopInWindowPx <= statusBarHeightPx + dragHandleTolerancePx
    val sheetCoversStatusBar = offsetCovers && handleCovers
    return if (sheetCoversStatusBar) sheetSurfaceIsLight else backdropStatusBarIsLight
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WidgetPickerSheet(
    widgets: List<WidgetChoiceUi>,
    onSelectWidget: (WidgetChoiceUi) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "添加系统小组件",
    maxRowsAllowed: Int? = null,
    backdropStatusBarIsLight: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var searchQuery by remember { mutableStateOf("") }
    val filteredWidgets = remember(widgets, searchQuery) {
        filterWidgetChoices(widgets, searchQuery)
    }
    val grouped = remember(filteredWidgets) {
        filteredWidgets
            .sortedWith(compareBy<WidgetChoiceUi>({ it.appLabel.lowercase() }, { it.widgetLabel.lowercase() }))
            .groupBy { it.appLabel.ifBlank { it.providerPackage } }
    }
    val appIconCache = remember { HashMap<String, ImageBitmap>() }
    val containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    val sheetSurfaceIsLight = remember(containerColor) {
        !HctColorEngine.isDarkPlate(containerColor.toArgb())
    }
    val density = LocalDensity.current
    val statusBarHeightPx = WindowInsets.statusBars.getTop(density).toFloat()
    val dragHandleTolerancePx = with(density) { 8.dp.toPx() }
    var dragHandleTopInWindowPx by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    val sheetOffsetPx by remember(sheetState) {
        derivedStateOf {
            runCatching { sheetState.requireOffset() }.getOrElse { Float.POSITIVE_INFINITY }
        }
    }
    val isLightStatusBars = resolveModalSheetLightStatusBars(
        sheetOffsetPx = sheetOffsetPx,
        dragHandleTopInWindowPx = dragHandleTopInWindowPx,
        statusBarHeightPx = statusBarHeightPx,
        dragHandleTolerancePx = dragHandleTolerancePx,
        sheetSurfaceIsLight = sheetSurfaceIsLight,
        backdropStatusBarIsLight = backdropStatusBarIsLight,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(
            topStart = DecafCornerTokens.ExtraLarge,
            topEnd = DecafCornerTokens.ExtraLarge,
        ),
        containerColor = containerColor,
        dragHandle = {
            Box(
                modifier = Modifier.onGloballyPositioned { coords ->
                    dragHandleTopInWindowPx = coords.positionInWindow().y
                },
            ) {
                BottomSheetDefaults.DragHandle()
            }
        },
        properties = ModalBottomSheetProperties(
            isAppearanceLightStatusBars = isLightStatusBars,
            isAppearanceLightNavigationBars = sheetSurfaceIsLight,
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (maxRowsAllowed != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "当前页面可用高度上限：$maxRowsAllowed 行",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "搜索应用或小组件名称",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "搜索小组件",
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清空搜索",
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(DecafCornerTokens.Large),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (widgets.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 40.dp),
                ) {
                    Text(
                        text = "暂无可用的系统小组件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (grouped.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 40.dp),
                ) {
                    Text(
                        text = "未找到匹配“${searchQuery.trim()}”的小组件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { searchQuery = "" }) {
                        Text("清除搜索")
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 24.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    grouped.forEach { (appName, choices) ->
                        val headerPackage = choices.firstOrNull()?.providerPackage.orEmpty()
                        item(
                            key = "header_${headerPackage}_$appName",
                            span = { GridItemSpan(2) },
                        ) {
                            WidgetAppGroupHeader(
                                appName = appName,
                                packageName = headerPackage,
                                appIconCache = appIconCache,
                            )
                        }
                        items(
                            items = choices,
                            key = { "${it.providerPackage}/${it.providerClass}" },
                        ) { choice ->
                            val exceedsRowLimit = maxRowsAllowed != null && choice.minSpanY > maxRowsAllowed
                            WidgetChoiceCard(
                                choice = choice,
                                enabled = !exceedsRowLimit,
                                maxRowsAllowed = maxRowsAllowed,
                                appIconCache = appIconCache,
                                onClick = { onSelectWidget(choice) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetAppGroupHeader(
    appName: String,
    packageName: String,
    appIconCache: MutableMap<String, ImageBitmap>,
) {
    val appIcon by rememberAppIconBitmap(packageName = packageName, cache = appIconCache)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
    ) {
        if (appIcon != null) {
            Image(
                bitmap = appIcon!!,
                contentDescription = appName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp)),
            )
        } else {
            AppMonogramBadge(
                label = appName,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = appName,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WidgetChoiceCard(
    choice: WidgetChoiceUi,
    enabled: Boolean,
    maxRowsAllowed: Int?,
    appIconCache: MutableMap<String, ImageBitmap>,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "widgetChoiceScale",
    )

    Surface(
        shape = RoundedCornerShape(DecafCornerTokens.Large),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(DecafCornerTokens.Large))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                WidgetChoicePreviewContent(
                    choice = choice,
                    appIconCache = appIconCache,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(DecafCornerTokens.Small))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${choice.minSpanX}×${choice.minSpanY}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = choice.widgetLabel,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(2.dp))

            val subtitle = formatWidgetChoiceSubtitle(
                choice = choice,
                enabled = enabled,
                maxRowsAllowed = maxRowsAllowed,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WidgetChoicePreviewContent(
    choice: WidgetChoiceUi,
    appIconCache: MutableMap<String, ImageBitmap>,
    modifier: Modifier = Modifier,
) {
    val canTryPreviewLayout = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && choice.previewLayout != 0
    var previewLayoutFailed by remember(choice.providerPackage, choice.previewLayout) {
        mutableStateOf(false)
    }

    if (canTryPreviewLayout && !previewLayoutFailed) {
        val density = LocalDensity.current
        val targetWidthDp = maxOf(choice.minWidthDp, choice.minSpanX * 74).coerceAtLeast(74)
        val targetHeightDp = maxOf(choice.minHeightDp, choice.minSpanY * 86).coerceAtLeast(74)
        val targetWidthPx = with(density) { targetWidthDp.dp.roundToPx() }
        val targetHeightPx = with(density) { targetHeightDp.dp.roundToPx() }
        AndroidView(
            factory = { ctx ->
                NonInteractivePreviewContainer(
                    context = ctx,
                    targetWidthPx = targetWidthPx,
                    targetHeightPx = targetHeightPx,
                ).apply {
                    clipChildren = true
                    clipToPadding = true
                    val inflated = runCatching {
                        RemoteViews(choice.providerPackage, choice.previewLayout).apply(ctx, this)
                    }.getOrNull()
                    if (inflated != null) {
                        addView(
                            inflated,
                            FrameLayout.LayoutParams(
                                targetWidthPx,
                                targetHeightPx,
                                Gravity.CENTER,
                            ),
                        )
                    } else {
                        previewLayoutFailed = true
                    }
                }
            },
            update = { container ->
                container.updateTargetSize(targetWidthPx, targetHeightPx)
            },
            modifier = modifier,
        )
        return
    }

    val previewBitmap by rememberWidgetPreviewImageBitmap(
        packageName = choice.providerPackage,
        previewImageResId = choice.previewImage,
    )
    if (previewBitmap != null) {
        Image(
            bitmap = previewBitmap!!,
            contentDescription = choice.widgetLabel,
            contentScale = ContentScale.Fit,
            modifier = modifier,
        )
        return
    }

    val appIcon by rememberAppIconBitmap(
        packageName = choice.providerPackage,
        cache = appIconCache,
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        if (appIcon != null) {
            Image(
                bitmap = appIcon!!,
                contentDescription = choice.appLabel,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(DecafCornerTokens.Small)),
            )
        } else {
            AppMonogramBadge(
                label = choice.appLabel.ifBlank { choice.widgetLabel },
                modifier = Modifier.size(44.dp),
            )
        }
    }
}

@Composable
private fun AppMonogramBadge(
    label: String,
    modifier: Modifier = Modifier,
) {
    val letter = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
    ) {
        Text(
            text = letter,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
        )
    }
}

@Composable
private fun rememberAppIconBitmap(
    packageName: String,
    cache: MutableMap<String, ImageBitmap>,
): androidx.compose.runtime.State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(
        initialValue = cache[packageName],
        key1 = packageName,
    ) {
        if (packageName.isBlank()) {
            value = null
            return@produceState
        }
        cache[packageName]?.let { cached ->
            value = cached
            return@produceState
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                drawableToBoundedBitmap(drawable, maxSizePx = 128).asImageBitmap()
            }.getOrNull()
        }
        if (loaded != null) {
            cache[packageName] = loaded
        }
        value = loaded
    }
}

@Composable
private fun rememberWidgetPreviewImageBitmap(
    packageName: String,
    previewImageResId: Int,
): androidx.compose.runtime.State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(
        initialValue = null,
        key1 = packageName,
        key2 = previewImageResId,
    ) {
        if (packageName.isBlank() || previewImageResId == 0) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val resources = context.packageManager.getResourcesForApplication(packageName)
                val drawable = ResourcesCompat.getDrawable(resources, previewImageResId, null)
                    ?: context.packageManager.getDrawable(packageName, previewImageResId, null)
                    ?: return@runCatching null
                drawableToBoundedBitmap(drawable, maxSizePx = 360).asImageBitmap()
            }.getOrNull()
        }
    }
}

private fun drawableToBoundedBitmap(
    drawable: Drawable,
    maxSizePx: Int,
): Bitmap {
    val intrinsicW = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxSizePx
    val intrinsicH = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxSizePx
    val longest = max(intrinsicW, intrinsicH)
    val scale = if (longest > maxSizePx) maxSizePx.toFloat() / longest.toFloat() else 1f
    val width = (intrinsicW * scale).roundToInt().coerceIn(1, maxSizePx)
    val height = (intrinsicH * scale).roundToInt().coerceIn(1, maxSizePx)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, width, height)
    drawable.draw(canvas)
    return bitmap
}

private class NonInteractivePreviewContainer @JvmOverloads constructor(
    context: Context,
    private var targetWidthPx: Int = 1,
    private var targetHeightPx: Int = 1,
) : FrameLayout(context) {

    fun updateTargetSize(widthPx: Int, heightPx: Int) {
        val safeW = widthPx.coerceAtLeast(1)
        val safeH = heightPx.coerceAtLeast(1)
        if (safeW != targetWidthPx || safeH != targetHeightPx) {
            targetWidthPx = safeW
            targetHeightPx = safeH
            requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availW = MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(1)
        val availH = MeasureSpec.getSize(heightMeasureSpec).coerceAtLeast(1)
        val child = if (isNotEmpty()) getChildAt(0) else null
        if (child != null) {
            val safeTargetW = targetWidthPx.coerceAtLeast(1)
            val safeTargetH = targetHeightPx.coerceAtLeast(1)
            child.measure(
                MeasureSpec.makeMeasureSpec(safeTargetW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(safeTargetH, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(availW, availH)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val child = if (isNotEmpty()) getChildAt(0) else return
        val containerW = (right - left).coerceAtLeast(1)
        val containerH = (bottom - top).coerceAtLeast(1)
        val childW = child.measuredWidth.coerceAtLeast(1)
        val childH = child.measuredHeight.coerceAtLeast(1)
        val childLeft = (containerW - childW) / 2
        val childTop = (containerH - childH) / 2
        child.layout(childLeft, childTop, childLeft + childW, childTop + childH)
        val fitScale = minOf(
            containerW.toFloat() / childW.toFloat(),
            containerH.toFloat() / childH.toFloat(),
            1f,
        )
        child.pivotX = childW * 0.5f
        child.pivotY = childH * 0.5f
        child.scaleX = fitScale
        child.scaleY = fitScale
    }

    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
}
