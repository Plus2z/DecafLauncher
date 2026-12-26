package dev.decaf.launcher.ui.settings

internal fun buildDesktopLayoutSummary(settings: LauncherSettings): String {
    val modeLabel = if (settings.useDrawerMode) "标准抽屉" else "极简无抽屉"
    return "$modeLabel · ${settings.activeGridPreset.label}"
}

internal fun buildGestureSectionSummary(
    settings: LauncherSettings,
    apiLevel: Int,
): String {
    val activeLabels = GestureTrigger.entries.mapNotNull { trigger ->
        val action = settings.effectiveActionFor(trigger = trigger, apiLevel = apiLevel)
        if (action == GestureAction.NONE) {
            null
        } else {
            "${trigger.shortLabel}${action.shortLabel}"
        }
    }
    if (activeLabels.isEmpty()) {
        return "全部手势已关闭"
    }
    val preview = activeLabels.take(3).joinToString(" · ")
    return if (activeLabels.size > 3) {
        "$preview 等 ${activeLabels.size} 项"
    } else {
        preview
    }
}

internal fun resolveGestureNeedsAuthBadge(
    settings: LauncherSettings,
    isAccessibilityEnabled: Boolean,
    apiLevel: Int,
): Boolean {
    if (isAccessibilityEnabled) return false
    return GestureTrigger.entries.any { trigger ->
        settings.effectiveActionFor(trigger = trigger, apiLevel = apiLevel).requiresAccessibilityService
    }
}

internal fun resolveGestureBadgeText(
    settings: LauncherSettings,
    isAccessibilityEnabled: Boolean,
    apiLevel: Int,
): String? = when {
    settings.isMissingDrawerTrigger -> "缺抽屉入口"
    resolveGestureNeedsAuthBadge(settings, isAccessibilityEnabled, apiLevel) -> "未授权"
    else -> null
}

internal fun buildFeedAndSearchSummary(settings: LauncherSettings): String {
    val feedPart = when {
        !settings.enableMinusOneFeed -> "负一屏已关闭"
        settings.weatherEnabled -> "负一屏已开启 · ${settings.weatherCity}天气"
        else -> "负一屏已开启 · 天气已关"
    }
    return if (settings.showRecentAppsInSearch) {
        "$feedPart · 搜索含最近应用"
    } else {
        feedPart
    }
}

internal fun buildBackupSummary(backupCount: Int): String = if (backupCount > 0) {
    "已保存 $backupCount 份备份 · 切换布局自动备份"
} else {
    "备份与恢复桌面布局及设置"
}

internal fun buildMoreSettingsSummary(settings: LauncherSettings): String {
    val motionLabel = if (settings.preferStandardMotion) "Standard 动效" else "Expressive 动效"
    val rotationLabel = if (settings.allowRotation) "允许旋转" else "竖屏锁定"
    return "$motionLabel · $rotationLabel"
}

private val GestureTrigger.shortLabel: String
    get() = when (this) {
        GestureTrigger.SWIPE_UP -> "上滑"
        GestureTrigger.SWIPE_DOWN -> "下滑"
        GestureTrigger.DOUBLE_TAP -> "双击"
        GestureTrigger.PINCH_OUT -> "张开"
        GestureTrigger.HOME_ON_DEFAULT_PAGE -> "主页键"
    }

private val GestureAction.shortLabel: String
    get() = when (this) {
        GestureAction.NONE -> ""
        GestureAction.OPEN_GLOBAL_SEARCH -> "搜索"
        GestureAction.OPEN_APP_DRAWER -> "抽屉"
        GestureAction.OPEN_OVERVIEW -> "概览"
        GestureAction.EXPAND_NOTIFICATIONS -> "通知"
        GestureAction.EXPAND_QUICK_SETTINGS -> "快捷设置"
        GestureAction.LOCK_SCREEN -> "锁屏"
        GestureAction.OPEN_RECENTS -> "最近任务"
        GestureAction.OPEN_POWER_DIALOG -> "电源"
        GestureAction.TAKE_SCREENSHOT -> "截屏"
    }
