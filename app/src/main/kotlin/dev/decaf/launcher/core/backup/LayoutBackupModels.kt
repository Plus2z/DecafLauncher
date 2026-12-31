package dev.decaf.launcher.core.backup

import androidx.compose.runtime.Immutable
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.db.FeedCardEntity
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.core.data.db.NoteEntity
import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import dev.decaf.launcher.core.data.workspace.DesktopSortMode
import dev.decaf.launcher.core.data.workspace.FolderAppRecord
import dev.decaf.launcher.core.data.workspace.HomeItemRecord
import dev.decaf.launcher.core.data.workspace.HotseatSlotManager
import dev.decaf.launcher.core.data.workspace.ItemType
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.data.workspace.parseComponentStorageKey
import dev.decaf.launcher.core.feed.FeedPreferences
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctColorEngine
import dev.decaf.launcher.core.theme.HctMood
import dev.decaf.launcher.core.theme.SchemeStyle
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import dev.decaf.launcher.core.wallpaper.WallpaperConfig
import dev.decaf.launcher.core.wallpaper.WallpaperCropMath
import dev.decaf.launcher.core.wallpaper.WallpaperMode
import dev.decaf.launcher.core.wallpaper.WindowAspectPreset
import dev.decaf.launcher.core.wallpaper.WindowBorderStyle
import dev.decaf.launcher.ui.settings.GestureAction
import dev.decaf.launcher.ui.settings.LauncherSettings

@Immutable
data class LayoutBackupMetadata(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val isAuto: Boolean,
    val columns: Int,
    val rows: Int,
    val pageCount: Int,
    val itemCount: Int,
    val folderCount: Int,
    val useDrawerMode: Boolean,
)

data class LayoutBackupPayload(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val name: String = "",
    val createdAtMs: Long = 0L,
    val isAuto: Boolean = false,
    val settings: LauncherSettings = LauncherSettings(),
    val workspacePrefs: LauncherPreferences = LauncherPreferences(),
    val hotseatKeys: List<ComponentKey?> = List(HotseatSlotManager.APP_SLOT_COUNT) { null },
    val homeItems: List<HomeItemRecord> = emptyList(),
    val folderApps: List<FolderAppRecord> = emptyList(),
    val layoutSnapshots: Map<String, Pair<List<HomeItemRecord>, List<FolderAppRecord>>> = emptyMap(),
    val homeWidgets: List<HomeWidgetEntity> = emptyList(),
    val wallpaperConfig: WallpaperConfig = WallpaperConfig(),
    val iconPackPackage: String? = null,
    val feedPreferences: FeedPreferences = FeedPreferences(),
    val feedCards: List<FeedCardEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
) {
    companion object {
        const val FORMAT: String = "decaf_launcher_layout_backup"
        const val VERSION: Int = 1
        const val MAX_AUTO_BACKUPS: Int = 8
    }
}

data class RemappedBackupEntries(
    val items: List<HomeItemRecord>,
    val folderApps: List<FolderAppRecord>,
    val hotseatKeys: List<ComponentKey?>,
)

object LayoutBackupCodec {

    fun encode(payload: LayoutBackupPayload): String {
        val root = LayoutBackupJson.objOf(
            "format" to LayoutBackupJson.str(payload.format),
            "version" to LayoutBackupJson.num(payload.version),
            "name" to LayoutBackupJson.str(payload.name),
            "createdAtMs" to LayoutBackupJson.num(payload.createdAtMs),
            "isAuto" to LayoutBackupJson.bool(payload.isAuto),
            "settings" to encodeSettings(payload.settings),
            "workspacePrefs" to encodeWorkspacePrefs(payload.workspacePrefs),
            "hotseatKeys" to JsonNode.Arr(
                List(HotseatSlotManager.APP_SLOT_COUNT) { idx ->
                    LayoutBackupJson.strOrNull(payload.hotseatKeys.getOrNull(idx)?.storageKey)
                },
            ),
            "homeItems" to JsonNode.Arr(payload.homeItems.map(::encodeHomeItem)),
            "folderApps" to JsonNode.Arr(payload.folderApps.map(::encodeFolderApp)),
            "layoutSnapshots" to encodeLayoutSnapshots(payload.layoutSnapshots),
            "homeWidgets" to JsonNode.Arr(payload.homeWidgets.map(::encodeHomeWidget)),
            "wallpaperConfig" to encodeWallpaperConfig(payload.wallpaperConfig),
            "iconPackPackage" to LayoutBackupJson.strOrNull(payload.iconPackPackage),
            "feedPreferences" to encodeFeedPreferences(payload.feedPreferences),
            "feedCards" to JsonNode.Arr(payload.feedCards.map(::encodeFeedCard)),
            "notes" to JsonNode.Arr(payload.notes.map(::encodeNote)),
        )
        return LayoutBackupJson.stringify(root)
    }

    fun decode(rawJson: String): LayoutBackupPayload? {
        val root = LayoutBackupJson.parse(rawJson) as? JsonNode.Obj ?: return null
        val format = root.str("format") ?: return null
        if (format != LayoutBackupPayload.FORMAT) return null
        val version = root.int("version", default = -1)
        if (version !in 1..LayoutBackupPayload.VERSION) return null

        val settings = root.obj("settings")?.let(::decodeSettings) ?: LauncherSettings()
        val workspacePrefs = root.obj("workspacePrefs")?.let(::decodeWorkspacePrefs) ?: LauncherPreferences()
        val hotseatArr = root.arr("hotseatKeys")
        val hotseatKeys = List(HotseatSlotManager.APP_SLOT_COUNT) { idx ->
            val rawKey = (hotseatArr?.items?.getOrNull(idx) as? JsonNode.Str)?.value
            rawKey?.takeIf { it.isNotBlank() }?.let(::parseComponentStorageKey)
        }
        val homeItems = root.arr("homeItems")?.items?.mapNotNull(::decodeHomeItem).orEmpty()
        val folderApps = root.arr("folderApps")?.items?.mapNotNull(::decodeFolderApp).orEmpty()
        val layoutSnapshots = root.obj("layoutSnapshots")?.let(::decodeLayoutSnapshots).orEmpty()
        val homeWidgets = root.arr("homeWidgets")?.items?.mapNotNull(::decodeHomeWidget).orEmpty()
        val wallpaperConfig = root.obj("wallpaperConfig")?.let(::decodeWallpaperConfig) ?: WallpaperConfig()
        val iconPackPackage = root.strOrNull("iconPackPackage")?.trim()?.ifEmpty { null }
        val feedPreferences = root.obj("feedPreferences")?.let(::decodeFeedPreferences) ?: FeedPreferences()
        val feedCards = root.arr("feedCards")?.items?.mapNotNull(::decodeFeedCard).orEmpty()
        val notes = root.arr("notes")?.items?.mapNotNull(::decodeNote).orEmpty()

        return LayoutBackupPayload(
            format = format,
            version = version,
            name = root.str("name")?.trim().orEmpty(),
            createdAtMs = root.long("createdAtMs", 0L),
            isAuto = root.bool("isAuto", false),
            settings = settings,
            workspacePrefs = workspacePrefs,
            hotseatKeys = hotseatKeys,
            homeItems = homeItems,
            folderApps = folderApps,
            layoutSnapshots = layoutSnapshots,
            homeWidgets = homeWidgets,
            wallpaperConfig = wallpaperConfig,
            iconPackPackage = iconPackPackage,
            feedPreferences = feedPreferences,
            feedCards = feedCards,
            notes = notes,
        )
    }

    fun buildMetadata(id: String, payload: LayoutBackupPayload): LayoutBackupMetadata {
        val preset = payload.settings.activeGridPreset
        val maxItemPage = payload.homeItems.maxOfOrNull { it.page } ?: 0
        val maxWidgetPage = if (payload.settings.enableWidgets) {
            payload.homeWidgets.maxOfOrNull { it.page } ?: 0
        } else {
            0
        }
        val pageCount = maxOf(maxItemPage, maxWidgetPage, 0) + 1
        val folderCount = payload.homeItems.count { it.type == ItemType.FOLDER }
        val displayName = payload.name.ifBlank {
            "${preset.columns}×${preset.rows} 布局备份"
        }
        return LayoutBackupMetadata(
            id = id,
            name = displayName,
            createdAtMs = payload.createdAtMs,
            isAuto = payload.isAuto,
            columns = preset.columns,
            rows = preset.rows,
            pageCount = pageCount,
            itemCount = payload.homeItems.size,
            folderCount = folderCount,
            useDrawerMode = payload.settings.useDrawerMode,
        )
    }

    fun remapUserSerials(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        hotseatKeys: List<ComponentKey?>,
        activeAppKeys: Set<ComponentKey>,
        primaryUserSerial: Long,
    ): RemappedBackupEntries {
        fun remapKey(key: ComponentKey): ComponentKey {
            if (key in activeAppKeys) return key
            val primaryCandidate = ComponentKey(key.packageName, key.className, primaryUserSerial)
            return if (primaryCandidate in activeAppKeys) primaryCandidate else key
        }

        val remappedItems = items.map { item ->
            if (item.type == ItemType.APP && item.key != null) {
                val mapped = remapKey(item.key)
                if (mapped == item.key) {
                    item
                } else {
                    item.copy(id = "app_${mapped.storageKey}", key = mapped)
                }
            } else {
                item
            }
        }
        val remappedFolderApps = folderApps.map { fa ->
            val mapped = remapKey(fa.key)
            if (mapped == fa.key) fa else fa.copy(key = mapped)
        }
        val remappedHotseat = hotseatKeys.map { key -> key?.let(::remapKey) }
        return RemappedBackupEntries(
            items = remappedItems,
            folderApps = remappedFolderApps,
            hotseatKeys = remappedHotseat,
        )
    }

    fun selectAutoBackupsToPrune(
        entries: List<LayoutBackupMetadata>,
        maxAutoBackups: Int = LayoutBackupPayload.MAX_AUTO_BACKUPS,
    ): List<String> {
        val safeMax = maxAutoBackups.coerceAtLeast(0)
        val autoSortedNewestFirst = entries
            .filter { it.isAuto }
            .sortedWith(compareByDescending<LayoutBackupMetadata> { it.createdAtMs }.thenByDescending { it.id })
        if (autoSortedNewestFirst.size <= safeMax) return emptyList()
        return autoSortedNewestFirst.drop(safeMax).map { it.id }
    }

    private fun encodeSettings(s: LauncherSettings): JsonNode.Obj = LayoutBackupJson.objOf(
        "enableMinusOneFeed" to LayoutBackupJson.bool(s.enableMinusOneFeed),
        "swipeUpAction" to LayoutBackupJson.str(s.swipeUpAction.name),
        "swipeDownAction" to LayoutBackupJson.str(s.swipeDownAction.name),
        "doubleTapAction" to LayoutBackupJson.str(s.doubleTapAction.name),
        "pinchOutAction" to LayoutBackupJson.str(s.pinchOutAction.name),
        "homePressAction" to LayoutBackupJson.str(s.homePressAction.name),
        "showRecentAppsInSearch" to LayoutBackupJson.bool(s.showRecentAppsInSearch),
        "enableWidgets" to LayoutBackupJson.bool(s.enableWidgets),
        "allowRotation" to LayoutBackupJson.bool(s.allowRotation),
        "useDrawerMode" to LayoutBackupJson.bool(s.useDrawerMode),
        "hideLabels" to LayoutBackupJson.bool(s.hideLabels),
        "autoAddNewApps" to LayoutBackupJson.bool(s.autoAddNewApps),
        "preferStandardMotion" to LayoutBackupJson.bool(s.preferStandardMotion),
        "weatherEnabled" to LayoutBackupJson.bool(s.weatherEnabled),
        "weatherCity" to LayoutBackupJson.str(s.weatherCity),
        "minimalGridPreset" to LayoutBackupJson.str(s.minimalGridPreset.name),
        "drawerGridPreset" to LayoutBackupJson.str(s.drawerGridPreset.name),
    )

    private fun decodeSettings(obj: JsonNode.Obj): LauncherSettings {
        val d = LauncherSettings()
        return LauncherSettings(
            enableMinusOneFeed = obj.bool("enableMinusOneFeed", d.enableMinusOneFeed),
            swipeUpAction = GestureAction.fromNameOrNull(obj.str("swipeUpAction")) ?: d.swipeUpAction,
            swipeDownAction = GestureAction.fromNameOrNull(obj.str("swipeDownAction")) ?: d.swipeDownAction,
            doubleTapAction = GestureAction.fromNameOrNull(obj.str("doubleTapAction")) ?: d.doubleTapAction,
            pinchOutAction = GestureAction.fromNameOrNull(obj.str("pinchOutAction")) ?: d.pinchOutAction,
            homePressAction = GestureAction.fromNameOrNull(obj.str("homePressAction")) ?: d.homePressAction,
            showRecentAppsInSearch = obj.bool("showRecentAppsInSearch", d.showRecentAppsInSearch),
            enableWidgets = obj.bool("enableWidgets", d.enableWidgets),
            allowRotation = obj.bool("allowRotation", d.allowRotation),
            useDrawerMode = obj.bool("useDrawerMode", d.useDrawerMode),
            hideLabels = obj.bool("hideLabels", d.hideLabels),
            autoAddNewApps = obj.bool("autoAddNewApps", d.autoAddNewApps),
            preferStandardMotion = obj.bool("preferStandardMotion", d.preferStandardMotion),
            weatherEnabled = obj.bool("weatherEnabled", d.weatherEnabled),
            weatherCity = obj.str("weatherCity") ?: d.weatherCity,
            minimalGridPreset = DesktopGridPreset.fromNameOrNull(obj.str("minimalGridPreset")) ?: d.minimalGridPreset,
            drawerGridPreset = DesktopGridPreset.fromNameOrNull(obj.str("drawerGridPreset")) ?: d.drawerGridPreset,
        ).normalized()
    }

    private fun encodeWorkspacePrefs(p: LauncherPreferences): JsonNode.Obj = LayoutBackupJson.objOf(
        "hideLabels" to LayoutBackupJson.bool(p.hideLabels),
        "preferStandardMotion" to LayoutBackupJson.bool(p.preferStandardMotion),
        "clockStyle" to LayoutBackupJson.str(p.clockStyle.name),
        "iconShape" to LayoutBackupJson.str(p.iconShape.name),
        "iconScale" to LayoutBackupJson.num(p.iconScale),
        "defaultHomePage" to LayoutBackupJson.num(p.defaultHomePage),
        "minimalGridPreset" to LayoutBackupJson.str(p.minimalGridPreset.name),
        "drawerGridPreset" to LayoutBackupJson.str(p.drawerGridPreset.name),
        "clockOffsetX" to LayoutBackupJson.num(p.clockOffsetX),
        "clockOffsetY" to LayoutBackupJson.num(p.clockOffsetY),
        "sortMode" to LayoutBackupJson.str(p.sortMode.name),
    )

    private fun decodeWorkspacePrefs(obj: JsonNode.Obj): LauncherPreferences {
        val d = LauncherPreferences()
        return LauncherPreferences(
            hideLabels = obj.bool("hideLabels", d.hideLabels),
            preferStandardMotion = obj.bool("preferStandardMotion", d.preferStandardMotion),
            clockStyle = enumOrDefault(obj.str("clockStyle"), d.clockStyle),
            iconShape = enumOrDefault(obj.str("iconShape"), d.iconShape),
            iconScale = obj.float("iconScale", d.iconScale).coerceIn(0.8f, 1.2f),
            defaultHomePage = obj.int("defaultHomePage", d.defaultHomePage).coerceAtLeast(0),
            minimalGridPreset = DesktopGridPreset.fromNameOrNull(obj.str("minimalGridPreset")) ?: d.minimalGridPreset,
            drawerGridPreset = DesktopGridPreset.fromNameOrNull(obj.str("drawerGridPreset")) ?: d.drawerGridPreset,
            clockOffsetX = obj.float("clockOffsetX", d.clockOffsetX).coerceIn(-1f, 1f),
            clockOffsetY = obj.float("clockOffsetY", d.clockOffsetY).coerceIn(-1f, 1f),
            sortMode = DesktopSortMode.fromNameOrNull(obj.str("sortMode")) ?: d.sortMode,
        )
    }

    private fun encodeHomeItem(item: HomeItemRecord): JsonNode.Obj = LayoutBackupJson.objOf(
        "id" to LayoutBackupJson.str(item.id),
        "type" to LayoutBackupJson.str(item.type.name),
        "page" to LayoutBackupJson.num(item.page),
        "row" to LayoutBackupJson.num(item.row),
        "col" to LayoutBackupJson.num(item.col),
        "key" to LayoutBackupJson.strOrNull(item.key?.storageKey),
        "folderTitle" to LayoutBackupJson.str(item.folderTitle),
        "sortOrder" to LayoutBackupJson.num(item.sortOrder),
    )

    private fun decodeHomeItem(node: JsonNode): HomeItemRecord? {
        val obj = node as? JsonNode.Obj ?: return null
        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val type = if (obj.str("type") == ItemType.FOLDER.name) ItemType.FOLDER else ItemType.APP
        val page = obj.int("page", -1)
        val row = obj.int("row", -1)
        val col = obj.int("col", -1)
        if (page < 0 || row < 0 || col < 0) return null
        val key = obj.strOrNull("key")?.takeIf { it.isNotBlank() }?.let(::parseComponentStorageKey)
        if (type == ItemType.APP && key == null) return null
        return HomeItemRecord(
            id = id,
            type = type,
            page = page,
            row = row,
            col = col,
            key = key,
            folderTitle = obj.str("folderTitle").orEmpty(),
            sortOrder = obj.int("sortOrder", 0),
        )
    }

    private fun encodeFolderApp(fa: FolderAppRecord): JsonNode.Obj = LayoutBackupJson.objOf(
        "folderId" to LayoutBackupJson.str(fa.folderId),
        "key" to LayoutBackupJson.str(fa.key.storageKey),
        "position" to LayoutBackupJson.num(fa.position),
    )

    private fun decodeFolderApp(node: JsonNode): FolderAppRecord? {
        val obj = node as? JsonNode.Obj ?: return null
        val folderId = obj.str("folderId")?.takeIf { it.isNotBlank() } ?: return null
        val key = obj.str("key")?.let(::parseComponentStorageKey) ?: return null
        val pos = obj.int("position", 0).coerceAtLeast(0)
        return FolderAppRecord(folderId = folderId, key = key, position = pos)
    }

    private fun encodeLayoutSnapshots(
        snapshots: Map<String, Pair<List<HomeItemRecord>, List<FolderAppRecord>>>,
    ): JsonNode.Obj {
        val fields = LinkedHashMap<String, JsonNode>(snapshots.size)
        for ((profile, pair) in snapshots) {
            fields[profile] = LayoutBackupJson.objOf(
                "homeItems" to JsonNode.Arr(pair.first.map(::encodeHomeItem)),
                "folderApps" to JsonNode.Arr(pair.second.map(::encodeFolderApp)),
            )
        }
        return JsonNode.Obj(fields)
    }

    private fun decodeLayoutSnapshots(
        obj: JsonNode.Obj,
    ): Map<String, Pair<List<HomeItemRecord>, List<FolderAppRecord>>> {
        val result = LinkedHashMap<String, Pair<List<HomeItemRecord>, List<FolderAppRecord>>>(obj.fields.size)
        for ((profile, value) in obj.fields) {
            val snapObj = value as? JsonNode.Obj ?: continue
            val items = snapObj.arr("homeItems")?.items?.mapNotNull(::decodeHomeItem).orEmpty()
            val folderApps = snapObj.arr("folderApps")?.items?.mapNotNull(::decodeFolderApp).orEmpty()
            result[profile] = items to folderApps
        }
        return result
    }

    private fun encodeHomeWidget(hw: HomeWidgetEntity): JsonNode.Obj = LayoutBackupJson.objOf(
        "appWidgetId" to LayoutBackupJson.num(hw.appWidgetId),
        "page" to LayoutBackupJson.num(hw.page),
        "row" to LayoutBackupJson.num(hw.row),
        "col" to LayoutBackupJson.num(hw.col),
        "spanX" to LayoutBackupJson.num(hw.spanX),
        "spanY" to LayoutBackupJson.num(hw.spanY),
        "providerPackage" to LayoutBackupJson.str(hw.providerPackage),
        "providerClass" to LayoutBackupJson.str(hw.providerClass),
    )

    private fun decodeHomeWidget(node: JsonNode): HomeWidgetEntity? {
        val obj = node as? JsonNode.Obj ?: return null
        val appWidgetId = obj.intOrNull("appWidgetId") ?: return null
        val pkg = obj.str("providerPackage")?.takeIf { it.isNotBlank() } ?: return null
        val cls = obj.str("providerClass")?.takeIf { it.isNotBlank() } ?: return null
        return HomeWidgetEntity(
            appWidgetId = appWidgetId,
            page = obj.int("page", 0).coerceAtLeast(0),
            row = obj.int("row", 0).coerceAtLeast(0),
            col = obj.int("col", 0).coerceAtLeast(0),
            spanX = obj.int("spanX", 1).coerceAtLeast(1),
            spanY = obj.int("spanY", 1).coerceAtLeast(1),
            providerPackage = pkg,
            providerClass = cls,
        )
    }

    private fun encodeWallpaperConfig(w: WallpaperConfig): JsonNode.Obj = LayoutBackupJson.objOf(
        "mode" to LayoutBackupJson.str(w.mode.name),
        "borderStyle" to LayoutBackupJson.str(w.borderStyle.name),
        "aspectPreset" to LayoutBackupJson.str(w.aspectPreset.name),
        "mood" to LayoutBackupJson.str(w.mood.name),
        "schemeStyle" to LayoutBackupJson.str(w.schemeStyle.name),
        "fixed64FrostedMaskEnabled" to LayoutBackupJson.bool(w.fixed64FrostedMaskEnabled),
        "secondaryBlurEnabled" to LayoutBackupJson.bool(w.secondaryBlurEnabled),
        "proceduralId" to LayoutBackupJson.str(w.proceduralId),
        "customImagePath" to LayoutBackupJson.strOrNull(w.customImagePath),
        "selectedSeedArgb" to LayoutBackupJson.num(w.selectedSeedArgb),
        "candidateSeeds" to JsonNode.Arr(w.candidateSeeds.map(LayoutBackupJson::num)),
        "syncToSystemWallpaper" to LayoutBackupJson.bool(w.syncToSystemWallpaper),
        "syncLockScreen" to LayoutBackupJson.bool(w.syncLockScreen),
        "clockDialShape" to LayoutBackupJson.str(w.clockDialShape.name),
        "cropZoom" to LayoutBackupJson.num(w.cropZoom),
        "cropOffsetX" to LayoutBackupJson.num(w.cropOffsetX),
        "cropOffsetY" to LayoutBackupJson.num(w.cropOffsetY),
    )

    private fun decodeWallpaperConfig(obj: JsonNode.Obj): WallpaperConfig {
        val d = WallpaperConfig()
        val seeds = obj.arr("candidateSeeds")?.items
            ?.mapNotNull { (it as? JsonNode.Num)?.asInt() }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf(HctColorEngine.DEFAULT_SEED_ARGB)
        val clamped = WallpaperCropMath.clampCropTransform(
            zoom = obj.float("cropZoom", d.cropZoom),
            offsetX = obj.float("cropOffsetX", d.cropOffsetX),
            offsetY = obj.float("cropOffsetY", d.cropOffsetY),
        )
        return WallpaperConfig(
            mode = enumOrDefault(obj.str("mode"), WallpaperMode.EDITORIAL_WINDOW),
            borderStyle = enumOrDefault(obj.str("borderStyle"), WindowBorderStyle.EDGE_TO_EDGE),
            aspectPreset = enumOrDefault(obj.str("aspectPreset"), WindowAspectPreset.AUTO_36_PERCENT),
            mood = enumOrDefault(obj.str("mood"), HctMood.LIGHT_PAPER),
            schemeStyle = enumOrDefault(obj.str("schemeStyle"), SchemeStyle.TONAL_SPOT),
            fixed64FrostedMaskEnabled = obj.bool("fixed64FrostedMaskEnabled", d.fixed64FrostedMaskEnabled),
            secondaryBlurEnabled = obj.bool("secondaryBlurEnabled", d.secondaryBlurEnabled),
            proceduralId = obj.str("proceduralId")?.takeIf { it.isNotBlank() } ?: d.proceduralId,
            customImagePath = obj.strOrNull("customImagePath")?.takeIf { it.isNotBlank() },
            selectedSeedArgb = obj.int("selectedSeedArgb", HctColorEngine.DEFAULT_SEED_ARGB),
            candidateSeeds = seeds,
            syncToSystemWallpaper = obj.bool("syncToSystemWallpaper", d.syncToSystemWallpaper),
            syncLockScreen = obj.bool("syncLockScreen", d.syncLockScreen),
            clockDialShape = enumOrDefault(obj.str("clockDialShape"), ExpressiveIconShape.COOKIE_9),
            cropZoom = clamped.zoom,
            cropOffsetX = clamped.offsetX,
            cropOffsetY = clamped.offsetY,
        )
    }

    private fun encodeFeedPreferences(p: FeedPreferences): JsonNode.Obj = LayoutBackupJson.objOf(
        "greetingText" to LayoutBackupJson.str(p.greetingText),
        "largeGreeting" to LayoutBackupJson.bool(p.largeGreeting),
        "weatherEnabled" to LayoutBackupJson.bool(p.weatherEnabled),
        "weatherCity" to LayoutBackupJson.str(p.weatherCity),
        "customLatitude" to LayoutBackupJson.doubleOrNull(p.customLatitude),
        "customLongitude" to LayoutBackupJson.doubleOrNull(p.customLongitude),
        "transparentHeaderBackground" to LayoutBackupJson.bool(p.transparentHeaderBackground),
    )

    private fun decodeFeedPreferences(obj: JsonNode.Obj): FeedPreferences {
        val d = FeedPreferences()
        return FeedPreferences(
            greetingText = obj.str("greetingText")?.takeIf { it.isNotBlank() } ?: d.greetingText,
            largeGreeting = obj.bool("largeGreeting", d.largeGreeting),
            weatherEnabled = obj.bool("weatherEnabled", d.weatherEnabled),
            weatherCity = obj.str("weatherCity")?.takeIf { it.isNotBlank() } ?: d.weatherCity,
            customLatitude = obj.doubleOrNull("customLatitude"),
            customLongitude = obj.doubleOrNull("customLongitude"),
            transparentHeaderBackground = obj.bool("transparentHeaderBackground", d.transparentHeaderBackground),
        )
    }

    private fun encodeFeedCard(c: FeedCardEntity): JsonNode.Obj = LayoutBackupJson.objOf(
        "id" to LayoutBackupJson.str(c.id),
        "cardType" to LayoutBackupJson.str(c.cardType),
        "position" to LayoutBackupJson.num(c.position),
        "heightDp" to LayoutBackupJson.num(c.heightDp),
        "noteId" to LayoutBackupJson.strOrNull(c.noteId),
        "appWidgetId" to LayoutBackupJson.intOrNull(c.appWidgetId),
    )

    private fun decodeFeedCard(node: JsonNode): FeedCardEntity? {
        val obj = node as? JsonNode.Obj ?: return null
        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val cardType = obj.str("cardType")?.takeIf { it.isNotBlank() } ?: return null
        return FeedCardEntity(
            id = id,
            cardType = cardType,
            position = obj.int("position", 0).coerceAtLeast(0),
            heightDp = obj.float("heightDp", 148f).coerceAtLeast(64f),
            noteId = obj.strOrNull("noteId"),
            appWidgetId = obj.intOrNull("appWidgetId"),
        )
    }

    private fun encodeNote(n: NoteEntity): JsonNode.Obj = LayoutBackupJson.objOf(
        "id" to LayoutBackupJson.str(n.id),
        "content" to LayoutBackupJson.str(n.content),
        "reminderEpochMs" to LayoutBackupJson.longOrNull(n.reminderEpochMs),
        "createdAtMs" to LayoutBackupJson.num(n.createdAtMs),
        "updatedAtMs" to LayoutBackupJson.num(n.updatedAtMs),
    )

    private fun decodeNote(node: JsonNode): NoteEntity? {
        val obj = node as? JsonNode.Obj ?: return null
        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val content = obj.str("content") ?: return null
        return NoteEntity(
            id = id,
            content = content,
            reminderEpochMs = obj.longOrNull("reminderEpochMs"),
            createdAtMs = obj.long("createdAtMs", 0L),
            updatedAtMs = obj.long("updatedAtMs", 0L),
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T {
        if (name.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }
}
