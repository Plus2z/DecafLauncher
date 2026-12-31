package dev.decaf.launcher.core.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.UserManager
import androidx.core.content.res.ResourcesCompat
import kotlin.math.roundToInt

data class WidgetProviderItem(
    val provider: AppWidgetProviderInfo,
    val appLabel: String,
    val widgetLabel: String,
    val minSpanX: Int,
    val minSpanY: Int,
    val providerPackage: String,
    val providerClass: String,
    val previewImage: Int = 0,
    val previewLayout: Int = 0,
    val minWidthDp: Int = 110,
    val minHeightDp: Int = 110,
    val minResizeWidthDp: Int = 0,
    val minResizeHeightDp: Int = 0,
    val resizeMode: Int = AppWidgetProviderInfo.RESIZE_BOTH,
    val isReconfigurable: Boolean = false,
    val description: String? = null,
    val targetCellWidth: Int = 0,
    val targetCellHeight: Int = 0,
    val previewAspectRatio: Float? = null,
) {
    val componentName: ComponentName
        get() = provider.provider
}

fun loadInstalledWidgets(context: Context): List<WidgetProviderItem> {
    val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull()
        ?: return emptyList()
    val pm = context.packageManager
    val userManager = runCatching { context.getSystemService(UserManager::class.java) }.getOrNull()

    val rawProviders = LinkedHashMap<String, AppWidgetProviderInfo>()
    val profiles = runCatching { userManager?.userProfiles }.getOrNull().orEmpty()
    if (profiles.isNotEmpty()) {
        for (profile in profiles) {
            val list = runCatching {
                manager.getInstalledProvidersForProfile(profile)
            }.getOrDefault(emptyList())
            for (info in list) {
                runCatching {
                    val component = info.provider ?: return@runCatching
                    val key = "${profile.hashCode()}/${component.flattenToShortString()}"
                    rawProviders[key] = info
                }
            }
        }
    } else {
        val list = runCatching { manager.installedProviders }.getOrDefault(emptyList())
        for (info in list) {
            runCatching {
                val component = info.provider ?: return@runCatching
                rawProviders[component.flattenToShortString()] = info
            }
        }
    }

    val density = context.resources.displayMetrics.density.coerceAtLeast(0.5f)
    val items = ArrayList<WidgetProviderItem>(rawProviders.size)
    for (info in rawProviders.values) {
        runCatching {
            val component = info.provider ?: return@runCatching
            val appInfo = pm.getApplicationInfo(component.packageName, 0)
            val appLabel = pm.getApplicationLabel(appInfo).toString().trim()
                .ifEmpty { component.packageName }
            val widgetLabel = runCatching { info.loadLabel(pm)?.trim().orEmpty() }
                .getOrDefault("")
                .ifEmpty { appLabel }

            val minWidthDp = widgetPxToDp(info.minWidth, density)
            val minHeightDp = widgetPxToDp(info.minHeight, density)
            val minResizeWidthDp = widgetPxToDp(info.minResizeWidth, density)
            val minResizeHeightDp = widgetPxToDp(info.minResizeHeight, density)
            val targetCellWidth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                info.targetCellWidth.coerceAtLeast(0)
            } else {
                0
            }
            val targetCellHeight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                info.targetCellHeight.coerceAtLeast(0)
            } else {
                0
            }
            val previewAspectRatio = if (info.previewImage != 0) {
                resolvePreviewImageAspectRatio(context, component.packageName, info.previewImage)
            } else {
                null
            }
            val (spanX, spanY) = resolveWidgetInitialSpans(
                targetCellWidth = targetCellWidth,
                targetCellHeight = targetCellHeight,
                minWidthDp = minWidthDp,
                minHeightDp = minHeightDp,
                previewAspectRatio = previewAspectRatio,
            )
            val previewLayout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                info.previewLayout
            } else {
                0
            }
            val description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { info.loadDescription(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
                    .getOrNull()
            } else {
                null
            }

            items += WidgetProviderItem(
                provider = info,
                appLabel = appLabel,
                widgetLabel = widgetLabel,
                minSpanX = spanX,
                minSpanY = spanY,
                providerPackage = component.packageName,
                providerClass = component.className,
                previewImage = info.previewImage,
                previewLayout = previewLayout,
                minWidthDp = minWidthDp,
                minHeightDp = minHeightDp,
                minResizeWidthDp = minResizeWidthDp,
                minResizeHeightDp = minResizeHeightDp,
                resizeMode = info.resizeMode,
                isReconfigurable = isWidgetReconfigurable(info),
                description = description,
                targetCellWidth = targetCellWidth,
                targetCellHeight = targetCellHeight,
                previewAspectRatio = previewAspectRatio,
            )
        }
    }

    return items.sortedWith(
        compareBy<WidgetProviderItem> { it.appLabel.lowercase() }
            .thenBy { it.widgetLabel.lowercase() },
    )
}

private fun resolvePreviewImageAspectRatio(
    context: Context,
    packageName: String,
    previewImageResId: Int,
): Float? = runCatching {
    val resources = context.packageManager.getResourcesForApplication(packageName)
    val drawable = ResourcesCompat.getDrawable(resources, previewImageResId, null)
        ?: context.packageManager.getDrawable(packageName, previewImageResId, null)
        ?: return@runCatching null
    val w = drawable.intrinsicWidth
    val h = drawable.intrinsicHeight
    if (w > 0 && h > 0) {
        (w.toFloat() / h.toFloat()).takeIf { it.isFinite() && it > 0.1f }
    } else {
        null
    }
}.getOrNull()

fun widgetPxToDp(px: Int, density: Float): Int {
    if (px <= 0) return 0
    val safeDensity = density.coerceAtLeast(0.5f)
    return (px / safeDensity).roundToInt().coerceAtLeast(1)
}

fun dpToWidgetSpan(dp: Int, maxSpan: Int = 5): Int {
    val safeMax = maxSpan.coerceAtLeast(1)
    if (dp <= 0) return 1
    return ((dp + 80) / 70).coerceIn(1, safeMax)
}

fun resolveWidgetInitialSpans(
    targetCellWidth: Int,
    targetCellHeight: Int,
    minWidthDp: Int,
    minHeightDp: Int,
    previewAspectRatio: Float? = null,
    maxSpan: Int = 5,
): Pair<Int, Int> {
    val safeMax = maxSpan.coerceAtLeast(1)
    val spanX = if (targetCellWidth > 0) {
        targetCellWidth.coerceIn(1, safeMax)
    } else {
        dpToWidgetSpan(minWidthDp, safeMax)
    }
    var spanY = if (targetCellHeight > 0) {
        targetCellHeight.coerceIn(1, safeMax)
    } else {
        dpToWidgetSpan(minHeightDp, safeMax)
    }
    if (targetCellHeight <= 0 &&
        spanY == 1 &&
        spanX >= 2 &&
        previewAspectRatio != null &&
        previewAspectRatio.isFinite() &&
        previewAspectRatio in 0.25f..1.25f
    ) {
        spanY = (spanX / previewAspectRatio).roundToInt().coerceIn(2, safeMax)
    }
    return spanX to spanY
}

fun computeMinResizeSpanX(
    minWidthDp: Int,
    minResizeWidthDp: Int,
    maxCols: Int,
): Int {
    val safeMax = maxCols.coerceAtLeast(1)
    val effectiveDp = when {
        minResizeWidthDp > 0 && minWidthDp > 0 -> minOf(minWidthDp, minResizeWidthDp)
        minResizeWidthDp > 0 -> minResizeWidthDp
        minWidthDp > 0 -> minWidthDp
        else -> 0
    }
    if (effectiveDp <= 0) return 1
    return dpToWidgetSpan(effectiveDp, safeMax)
}

fun computeMinResizeSpanY(
    minHeightDp: Int,
    minResizeHeightDp: Int,
    maxRows: Int,
): Int {
    val safeMax = maxRows.coerceAtLeast(1)
    val effectiveDp = when {
        minResizeHeightDp > 0 && minHeightDp > 0 -> minOf(minHeightDp, minResizeHeightDp)
        minResizeHeightDp > 0 -> minResizeHeightDp
        minHeightDp > 0 -> minHeightDp
        else -> 0
    }
    if (effectiveDp <= 0) return 1
    return dpToWidgetSpan(effectiveDp, safeMax)
}

fun computeMinResizeSpanX(
    info: AppWidgetProviderInfo,
    maxCols: Int,
    density: Float = 1f,
): Int = computeMinResizeSpanX(
    minWidthDp = widgetPxToDp(info.minWidth, density),
    minResizeWidthDp = widgetPxToDp(info.minResizeWidth, density),
    maxCols = maxCols,
)

fun computeMinResizeSpanY(
    info: AppWidgetProviderInfo,
    maxRows: Int,
    density: Float = 1f,
): Int = computeMinResizeSpanY(
    minHeightDp = widgetPxToDp(info.minHeight, density),
    minResizeHeightDp = widgetPxToDp(info.minResizeHeight, density),
    maxRows = maxRows,
)

fun canResizeHorizontal(resizeMode: Int): Boolean =
    (resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0

fun canResizeVertical(resizeMode: Int): Boolean =
    (resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0

fun isWidgetReconfigurable(
    hasConfigureActivity: Boolean,
    widgetFeatures: Int,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Boolean {
    if (!hasConfigureActivity) return false
    if (sdkInt < Build.VERSION_CODES.P) return false
    return (widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) != 0
}

fun isWidgetReconfigurable(info: AppWidgetProviderInfo): Boolean {
    if (info.configure == null) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    return (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) != 0
}
