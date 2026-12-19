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
            val appLabel = pm.getApplicationLabel(appInfo)?.toString()?.trim().orEmpty()
                .ifEmpty { component.packageName }
            val widgetLabel = runCatching { info.loadLabel(pm)?.trim().orEmpty() }
                .getOrDefault("")
                .ifEmpty { appLabel }

            val spanX = computeMinSpanX(info)
            val spanY = computeMinSpanY(info)

            items += WidgetProviderItem(
                provider = info,
                appLabel = appLabel,
                widgetLabel = widgetLabel,
                minSpanX = spanX,
                minSpanY = spanY,
                providerPackage = component.packageName,
                providerClass = component.className,
            )
        }
    }

    return items.sortedWith(
        compareBy<WidgetProviderItem> { it.appLabel.lowercase() }
            .thenBy { it.widgetLabel.lowercase() },
    )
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
