package dev.decaf.launcher.core.backup

import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.db.FeedCardEntity
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.core.data.db.NoteEntity
import dev.decaf.launcher.core.data.workspace.DesktopGridPreset
import dev.decaf.launcher.core.data.workspace.DesktopSortMode
import dev.decaf.launcher.core.data.workspace.FolderAppRecord
import dev.decaf.launcher.core.data.workspace.HomeItemRecord
import dev.decaf.launcher.core.data.workspace.ItemType
import dev.decaf.launcher.core.data.workspace.LauncherPreferences
import dev.decaf.launcher.core.feed.FeedPreferences
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctMood
import dev.decaf.launcher.core.theme.SchemeStyle
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import dev.decaf.launcher.core.wallpaper.WallpaperConfig
import dev.decaf.launcher.core.wallpaper.WallpaperMode
import dev.decaf.launcher.core.wallpaper.WindowAspectPreset
import dev.decaf.launcher.core.wallpaper.WindowBorderStyle
import dev.decaf.launcher.ui.settings.GestureAction
import dev.decaf.launcher.ui.settings.LauncherSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutBackupCodecTest {

    @Test
    fun `LayoutBackupJson round-trips nested structures, unicode, escapes, and rejects malformed input`() {
        val node = LayoutBackupJson.objOf(
            "text" to LayoutBackupJson.str("你好 \"桌面\"\n路径\\test\t\u0007"),
            "intVal" to LayoutBackupJson.num(42),
            "floatVal" to LayoutBackupJson.num(1.25f),
            "flag" to LayoutBackupJson.bool(true),
            "empty" to JsonNode.Null,
            "list" to JsonNode.Arr(
                listOf(
                    LayoutBackupJson.num(1),
                    LayoutBackupJson.str("item"),
                    LayoutBackupJson.objOf("nested" to LayoutBackupJson.bool(false)),
                ),
            ),
        )
        val encoded = LayoutBackupJson.stringify(node)
        val parsed = LayoutBackupJson.parse(encoded) as? JsonNode.Obj
        assertNotNull(parsed)
        assertEquals("你好 \"桌面\"\n路径\\test\t\u0007", parsed!!.str("text"))
        assertEquals(42, parsed.int("intVal", 0))
        assertEquals(1.25f, parsed.float("floatVal", 0f), 0.0001f)
        assertEquals(true, parsed.bool("flag", false))
        assertNull(parsed.strOrNull("empty"))
        assertEquals(3, parsed.arr("list")?.items?.size)

        assertNull(LayoutBackupJson.parse(""))
        assertNull(LayoutBackupJson.parse("{unclosed"))
        assertNull(LayoutBackupJson.parse("{\"a\": 1} trailing"))
        assertNull(LayoutBackupJson.parse("[1, 2,]"))
    }

    @Test
    fun `LayoutBackupCodec round-trips full payload accurately`() {
        val k1 = ComponentKey("com.example.one", "com.example.one.Main", 0L)
        val k2 = ComponentKey("com.example.two", "com.example.two.Main", 0L)
        val k3 = ComponentKey("com.example.three", "com.example.three.Main", 10L)

        val payload = LayoutBackupPayload(
            name = "日常 4×6 布局",
            createdAtMs = 1_766_750_000_000L,
            isAuto = false,
            settings = LauncherSettings(
                enableMinusOneFeed = true,
                swipeUpAction = GestureAction.OPEN_APP_DRAWER,
                swipeDownAction = GestureAction.OPEN_GLOBAL_SEARCH,
                doubleTapAction = GestureAction.LOCK_SCREEN,
                pinchOutAction = GestureAction.OPEN_OVERVIEW,
                homePressAction = GestureAction.NONE,
                showRecentAppsInSearch = true,
                enableWidgets = true,
                allowRotation = true,
                useDrawerMode = true,
                hideLabels = true,
                autoAddNewApps = false,
                preferStandardMotion = true,
                weatherEnabled = true,
                weatherCity = "杭州",
                minimalGridPreset = DesktopGridPreset.GRID_3X5,
                drawerGridPreset = DesktopGridPreset.GRID_4X6,
            ),
            workspacePrefs = LauncherPreferences(
                hideLabels = true,
                preferStandardMotion = true,
                clockStyle = ClockStyleId.EDITORIAL_SWISS,
                iconShape = ExpressiveIconShape.SYSTEM_DEFAULT,
                iconScale = 1.15f,
                defaultHomePage = 1,
                minimalGridPreset = DesktopGridPreset.GRID_3X5,
                drawerGridPreset = DesktopGridPreset.GRID_4X6,
                clockOffsetX = 0.1f,
                clockOffsetY = -0.2f,
                sortMode = DesktopSortMode.ICON_COLOR,
            ),
            hotseatKeys = listOf(k1, null, k2, k3),
            homeItems = listOf(
                HomeItemRecord("app_${k1.storageKey}", ItemType.APP, page = 0, row = 2, col = 0, key = k1),
                HomeItemRecord("folder_1", ItemType.FOLDER, page = 1, row = 0, col = 1, folderTitle = "工具"),
            ),
            folderApps = listOf(
                FolderAppRecord("folder_1", k2, 0),
                FolderAppRecord("folder_1", k3, 1),
            ),
            layoutSnapshots = mapOf(
                "minimal_3x5" to (
                    listOf(HomeItemRecord("app_${k1.storageKey}", ItemType.APP, 0, 2, 0, key = k1)) to
                        emptyList()
                    ),
            ),
            homeWidgets = listOf(
                HomeWidgetEntity(
                    appWidgetId = 77,
                    page = 0,
                    row = 3,
                    col = 0,
                    spanX = 2,
                    spanY = 1,
                    providerPackage = "com.example.widget",
                    providerClass = "com.example.widget.Clock",
                ),
            ),
            wallpaperConfig = WallpaperConfig(
                mode = WallpaperMode.PORTRAIT_FULL_SCREEN,
                borderStyle = WindowBorderStyle.FRAMED_GALLERY,
                aspectPreset = WindowAspectPreset.RATIO_4_3,
                mood = HctMood.EXPRESSIVE_BOLD,
                schemeStyle = SchemeStyle.VIBRANT,
                fixed64FrostedMaskEnabled = true,
                secondaryBlurEnabled = false,
                proceduralId = "dusk_coral",
                customImagePath = "/data/user/0/dev.decaf.launcher/files/wallpapers/custom_source_v1.png",
                selectedSeedArgb = -1234567,
                candidateSeeds = listOf(-1234567, -7654321),
                syncToSystemWallpaper = false,
                syncLockScreen = false,
                clockDialShape = ExpressiveIconShape.CLOVER_4,
                cropZoom = 1.5f,
                cropOffsetX = 0.25f,
                cropOffsetY = -0.35f,
            ),
            iconPackPackage = "com.example.iconpack",
            feedPreferences = FeedPreferences(
                greetingText = "早安，专注当下",
                largeGreeting = true,
                weatherEnabled = true,
                weatherCity = "杭州",
                customLatitude = 30.2741,
                customLongitude = 120.1551,
                transparentHeaderBackground = true,
            ),
            feedCards = listOf(
                FeedCardEntity(id = "card_note_1", cardType = "NOTE", position = 0, heightDp = 160f, noteId = "note_1"),
            ),
            notes = listOf(
                NoteEntity(
                    id = "note_1",
                    content = "买咖啡豆\n整理照片",
                    reminderEpochMs = 1_766_800_000_000L,
                    createdAtMs = 1_766_700_000_000L,
                    updatedAtMs = 1_766_750_000_000L,
                ),
            ),
        )

        val encoded = LayoutBackupCodec.encode(payload)
        val decoded = LayoutBackupCodec.decode(encoded)
        assertEquals(payload, decoded)

        val meta = LayoutBackupCodec.buildMetadata("id_1", decoded!!)
        assertEquals(4, meta.columns)
        assertEquals(6, meta.rows)
        assertEquals(2, meta.pageCount)
        assertEquals(2, meta.itemCount)
        assertEquals(1, meta.folderCount)
        assertTrue(meta.useDrawerMode)
    }

    @Test
    fun `LayoutBackupCodec rejects wrong format and unsupported version`() {
        assertNull(LayoutBackupCodec.decode("""{"format":"other_launcher","version":1}"""))
        assertNull(LayoutBackupCodec.decode("""{"format":"decaf_launcher_layout_backup","version":99}"""))
        assertNull(LayoutBackupCodec.decode("""{"format":"decaf_launcher_layout_backup","version":0}"""))
        assertNull(LayoutBackupCodec.decode("""{"version":1}"""))
    }

    @Test
    fun `remapUserSerials remaps uninstalled serial to primary user when matching component exists`() {
        val oldPrimary = ComponentKey("com.app.a", "com.app.a.Main", 99L)
        val newPrimary = ComponentKey("com.app.a", "com.app.a.Main", 0L)
        val workApp = ComponentKey("com.app.b", "com.app.b.Main", 10L)

        val remapped = LayoutBackupCodec.remapUserSerials(
            items = listOf(
                HomeItemRecord("app_${oldPrimary.storageKey}", ItemType.APP, 0, 2, 0, key = oldPrimary),
                HomeItemRecord("app_${workApp.storageKey}", ItemType.APP, 0, 2, 1, key = workApp),
            ),
            folderApps = listOf(FolderAppRecord("f1", oldPrimary, 0)),
            hotseatKeys = listOf(oldPrimary, workApp, null, null),
            activeAppKeys = setOf(newPrimary, workApp),
            primaryUserSerial = 0L,
        )

        assertEquals(newPrimary, remapped.items[0].key)
        assertEquals("app_${newPrimary.storageKey}", remapped.items[0].id)
        assertEquals(workApp, remapped.items[1].key)
        assertEquals(newPrimary, remapped.folderApps[0].key)
        assertEquals(listOf(newPrimary, workApp, null, null), remapped.hotseatKeys)
    }

    @Test
    fun `selectAutoBackupsToPrune keeps newest 8 auto backups and never deletes manual backups`() {
        val manual = (1..4).map { idx ->
            LayoutBackupMetadata(
                id = "manual_$idx",
                name = "手动 $idx",
                createdAtMs = idx.toLong(),
                isAuto = false,
                columns = 4,
                rows = 5,
                pageCount = 1,
                itemCount = 5,
                folderCount = 0,
                useDrawerMode = false,
            )
        }
        val auto = (1..11).map { idx ->
            LayoutBackupMetadata(
                id = "auto_$idx",
                name = "自动 $idx",
                createdAtMs = 100L + idx,
                isAuto = true,
                columns = 4,
                rows = 5,
                pageCount = 1,
                itemCount = 5,
                folderCount = 0,
                useDrawerMode = false,
            )
        }

        val toPrune = LayoutBackupCodec.selectAutoBackupsToPrune(manual + auto, maxAutoBackups = 8)
        assertEquals(listOf("auto_3", "auto_2", "auto_1"), toPrune)
    }

    @Test
    fun `LayoutBackupCodec defaults sortMode to CUSTOM when field is absent`() {
        val legacyJson = """{"format":"decaf_launcher_layout_backup","version":1,"workspacePrefs":{"hideLabels":true}}"""
        val decoded = LayoutBackupCodec.decode(legacyJson)
        assertNotNull(decoded)
        assertEquals(DesktopSortMode.CUSTOM, decoded!!.workspacePrefs.sortMode)
    }

    @Test
    fun `LayoutBackupCodec defaults transparentHeaderBackground to false when field is absent`() {
        val legacyJson = """{"format":"decaf_launcher_layout_backup","version":1,"feedPreferences":{"greetingText":"你好","largeGreeting":true}}"""
        val decoded = LayoutBackupCodec.decode(legacyJson)
        assertNotNull(decoded)
        assertEquals("你好", decoded!!.feedPreferences.greetingText)
        assertEquals(true, decoded.feedPreferences.largeGreeting)
        assertEquals(false, decoded.feedPreferences.transparentHeaderBackground)
    }
}
