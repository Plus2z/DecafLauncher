package dev.decaf.launcher.core.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.UserManager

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

            val spanX = computeMinSpanX(info)
            val spanY = computeMinSpanY(info)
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
                minWidthDp = info.minWidth,
                minHeightDp = info.minHeight,
                minResizeWidthDp = info.minResizeWidth,
                minResizeHeightDp = info.minResizeHeight,
                resizeMode = info.resizeMode,
                isReconfigurable = isWidgetReconfigurable(info),
                description = description,
            )
        }
    }

    return items.sortedWith(
        compareBy<WidgetProviderItem> { it.appLabel.lowercase() }
            .thenBy { it.widgetLabel.lowercase() },
    )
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
    return ((effectiveDp + 30) / 70).coerceIn(1, safeMax)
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
    return ((effectiveDp + 30) / 70).coerceIn(1, safeMax)
}

fun computeMinResizeSpanX(info: AppWidgetProviderInfo, maxCols: Int): Int =
    computeMinResizeSpanX(
        minWidthDp = info.minWidth,
        minResizeWidthDp = info.minResizeWidth,
        maxCols = maxCols,
    )

fun computeMinResizeSpanY(info: AppWidgetProviderInfo, maxRows: Int): Int =
    computeMinResizeSpanY(
        minHeightDp = info.minHeight,
        minResizeHeightDp = info.minResizeHeight,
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

private fun computeMinSpanX(info: AppWidgetProviderInfo): Int {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0) {
        return info.targetCellWidth.coerceIn(1, 5)
    }
    return ((info.minWidth + 30) / 70).coerceIn(1, 5)
}

private fun computeMinSpanY(info: AppWidgetProviderInfo): Int {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellHeight > 0) {
        return info.targetCellHeight.coerceIn(1, 5)
    }
    return ((info.minHeight + 30) / 70).coerceIn(1, 5)
}
