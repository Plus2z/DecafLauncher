package dev.decaf.launcher.core.data.workspace

import dev.decaf.launcher.core.data.apps.ComponentKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DesktopSortEngineTest {

    private fun key(name: String) = ComponentKey("pkg.$name", "pkg.$name.Main", 0L)

    private fun appItem(name: String, page: Int, row: Int, col: Int): HomeItemRecord {
        val k = key(name)
        return HomeItemRecord(
            id = "app_${k.storageKey}",
            type = ItemType.APP,
            page = page,
            row = row,
            col = col,
            key = k,
        )
    }

    private fun sig(
        group: IconColorGroup,
        hue: Float = group.hueStartDeg + 5f,
        sat: Float = 0.8f,
        tone: Float = 50f,
    ): IconColorSignature = IconColorSignature(
        group = group,
        primaryHue = if (group.isChromatic) hue else 0f,
        unwrappedGroupHue = if (group.isChromatic) IconColorAnalyzer.unwrapGroupHue(hue, group) else 0f,
        saturation = if (group.isChromatic) sat else 0f,
        tone = tone,
        dominantArgb = 0xFF000000.toInt(),
    )

    private fun collectAllKeys(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
    ): List<ComponentKey> = items.filter { it.type == ItemType.APP }.mapNotNull { it.key } +
        folderApps.map { it.key }

    @Test
    fun `usage frequency sort freezes page zero and orders secondary apps by count time and label`() {
        val homeFolder = HomeItemRecord(
            id = "folder_home",
            type = ItemType.FOLDER,
            page = 0,
            row = 3,
            col = 1,
            folderTitle = "首页文件夹",
        )
        val homeItems = listOf(
            appItem("home_a", page = 0, row = 2, col = 0),
            homeFolder,
        )
        val homeFolderApps = listOf(
            FolderAppRecord("folder_home", key("hf1"), 0),
            FolderAppRecord("folder_home", key("hf2"), 1),
        )
        val secondaryItems = listOf(
            appItem("low", page = 1, row = 0, col = 0),
            appItem("tie_old", page = 1, row = 0, col = 1),
            appItem("tie_new", page = 1, row = 0, col = 2),
            HomeItemRecord("folder_sec", ItemType.FOLDER, page = 1, row = 1, col = 0, folderTitle = "副屏"),
            appItem("zero_b", page = 2, row = 0, col = 0),
            appItem("zero_a", page = 2, row = 0, col = 1),
        )
        val secondaryFolderApps = listOf(
            FolderAppRecord("folder_sec", key("top"), 0),
            // Duplicate of home app inside secondary folder must not leak out onto page 1+
            FolderAppRecord("folder_sec", key("hf1"), 1),
        )
        val metrics = mapOf(
            key("top") to AppUsageMetric(launchCount = 12, lastLaunchedMs = 100L),
            key("tie_new") to AppUsageMetric(launchCount = 5, lastLaunchedMs = 900L),
            key("tie_old") to AppUsageMetric(launchCount = 5, lastLaunchedMs = 300L),
            key("low") to AppUsageMetric(launchCount = 1, lastLaunchedMs = 50L),
        )
        val blocked = setOf(Triple(1, 0, 1))

        val result = DesktopSortEngine.sortByUsageFrequency(
            items = homeItems + secondaryItems,
            folderApps = homeFolderApps + secondaryFolderApps,
            appsByKey = emptyMap(),
            usageMetrics = metrics,
            columns = 3,
            rows = 5,
            blockedSlots = blocked,
            homePage = 0,
            locale = Locale.ROOT,
        )

        assertEquals(homeItems.sortedBy { it.col }, result.items.filter { it.page == 0 })
        assertEquals(homeFolderApps, result.folderApps)
        assertEquals(
            listOf(key("top"), key("tie_new"), key("tie_old"), key("low"), key("zero_a"), key("zero_b")),
            result.items.filter { it.page >= 1 }.mapNotNull { it.key },
        )
        assertTrue(result.items.none { Triple(it.page, it.row, it.col) in blocked })
        assertEquals(
            collectAllKeys(result.items, result.folderApps).size,
            collectAllKeys(result.items, result.folderApps).distinct().size,
        )
    }

    @Test
    fun `color sort puts each non-empty group on its own page and skips empty groups`() {
        val items = listOf(
            appItem("home_app", page = 0, row = 2, col = 0),
            appItem("red_2", page = 1, row = 0, col = 0),
            appItem("red_1", page = 1, row = 0, col = 1),
            appItem("green_1", page = 1, row = 0, col = 2),
            appItem("dark_1", page = 1, row = 1, col = 0),
        )
        val signatures = mapOf(
            key("home_app") to sig(IconColorGroup.BLUE, hue = 210f),
            key("red_1") to sig(IconColorGroup.RED, hue = 350f),
            key("red_2") to sig(IconColorGroup.RED, hue = 10f),
            key("green_1") to sig(IconColorGroup.GREEN, hue = 120f),
            key("dark_1") to sig(IconColorGroup.DARK_NEUTRAL, tone = 15f),
        )

        val result = DesktopSortEngine.sortByIconColor(
            items = items,
            folderApps = emptyList(),
            appsByKey = emptyMap(),
            colorSignatures = signatures,
            usageMetrics = emptyMap(),
            columns = 3,
            rows = 5,
            homePage = 0,
            locale = Locale.ROOT,
        )

        assertEquals(3, result.colorPageCount)
        assertEquals(0, result.overflowFolderCount)
        assertEquals(appItem("home_app", page = 0, row = 2, col = 0), result.items.first { it.page == 0 })

        // Page 1: RED (350° unwrapped=25 before 10° unwrapped=45)
        assertEquals(listOf(key("red_1"), key("red_2")), result.items.filter { it.page == 1 }.mapNotNull { it.key })
        // Page 2: GREEN (ORANGE & YELLOW skipped!)
        assertEquals(listOf(key("green_1")), result.items.filter { it.page == 2 }.mapNotNull { it.key })
        // Page 3: DARK_NEUTRAL (BLUE, PURPLE, LIGHT_NEUTRAL skipped!)
        assertEquals(listOf(key("dark_1")), result.items.filter { it.page == 3 }.mapNotNull { it.key })
    }

    @Test
    fun `color sort overflows into folder on last slot keeping high-frequency apps visible`() {
        // 3x5 grid => K = 15. Provide 19 blue apps => 14 visible + 1 folder of 5 apps.
        val blueNames = (1..19).map { "blue_$it" }
        val items = blueNames.mapIndexed { idx, name ->
            appItem(name, page = 1 + (idx / 15), row = (idx % 15) / 3, col = (idx % 15) % 3)
        }
        val signatures = blueNames.associate { name ->
            val idx = name.substringAfter('_').toInt()
            key(name) to sig(IconColorGroup.BLUE, hue = 180f + idx * 3f)
        }
        // Make blue_15..blue_19 the lowest frequency (0 launches), blue_1..blue_14 high frequency.
        val metrics = blueNames.associate { name ->
            val idx = name.substringAfter('_').toInt()
            val launches = if (idx <= 14) 20 - idx else 0
            key(name) to AppUsageMetric(launchCount = launches, lastLaunchedMs = launches.toLong())
        }

        val result = DesktopSortEngine.sortByIconColor(
            items = items,
            folderApps = emptyList(),
            appsByKey = emptyMap(),
            colorSignatures = signatures,
            usageMetrics = metrics,
            columns = 3,
            rows = 5,
            homePage = 0,
            locale = Locale.ROOT,
        )

        assertEquals(1, result.colorPageCount)
        assertEquals(1, result.overflowFolderCount)
        val page1 = result.items.filter { it.page == 1 }
        assertEquals(15, page1.size)

        val visibleApps = page1.filter { it.type == ItemType.APP }
        assertEquals(14, visibleApps.size)
        // High-frequency apps blue_1..blue_14 remain visible, ordered by smooth hue ASC
        assertEquals(
            (1..14).map { key("blue_$it") },
            visibleApps.mapNotNull { it.key },
        )

        val overflowFolder = page1.single { it.type == ItemType.FOLDER }
        assertEquals("folder_color_blue", overflowFolder.id)
        assertEquals("蓝色系", overflowFolder.folderTitle)
        assertEquals(Triple(1, 4, 2), Triple(overflowFolder.page, overflowFolder.row, overflowFolder.col))

        val folderChildren = result.folderApps
            .filter { it.folderId == overflowFolder.id }
            .sortedBy { it.position }
            .map { it.key }
        assertEquals((15..19).map { key("blue_$it") }, folderChildren)
    }

    @Test
    fun `color sort handles widgets reducing page capacity and skips fully blocked pages`() {
        // Page 1 completely blocked by widgets (K=0), Page 2 has only 1 free slot (K=1) with 3 green apps,
        // Page 3 has 5 free slots (K=5) with 6 purple apps (4 visible + folder of 2).
        val blocked = HashSet<Triple<Int, Int, Int>>()
        for (r in 0 until 5) for (c in 0 until 3) blocked += Triple(1, r, c)
        for (r in 0 until 5) for (c in 0 until 3) {
            if (!(r == 4 && c == 2)) blocked += Triple(2, r, c)
        }
        for (r in 0 until 5) for (c in 0 until 3) {
            if (r >= 2 || (r == 1 && c == 2)) continue
            blocked += Triple(3, r, c)
        }
        // Page 3 free slots: (1,2), (2,0..2), (3,0..2), (4,0..2) => 10 free. Let's block (3,0..2) and (4,0..1) -> K=5!
        for (c in 0 until 3) blocked += Triple(3, 3, c)
        blocked += Triple(3, 4, 0)
        blocked += Triple(3, 4, 1)

        val items = listOf(
            appItem("g1", 1, 0, 0),
            appItem("g2", 1, 0, 1),
            appItem("g3", 1, 0, 2),
        ) + (1..6).map { appItem("p$it", 2, 0, it % 3) }

        val signatures = mapOf(
            key("g1") to sig(IconColorGroup.GREEN, hue = 110f),
            key("g2") to sig(IconColorGroup.GREEN, hue = 120f),
            key("g3") to sig(IconColorGroup.GREEN, hue = 130f),
        ) + (1..6).associate { key("p$it") to sig(IconColorGroup.PURPLE, hue = 270f + it * 4f) }

        val result = DesktopSortEngine.sortByIconColor(
            items = items,
            folderApps = emptyList(),
            appsByKey = emptyMap(),
            colorSignatures = signatures,
            usageMetrics = emptyMap(),
            columns = 3,
            rows = 5,
            blockedSlots = blocked,
            homePage = 0,
            locale = Locale.ROOT,
        )

        assertEquals(2, result.colorPageCount)
        assertEquals(2, result.overflowFolderCount)
        assertTrue(result.items.none { it.page == 1 })
        assertTrue(result.items.none { Triple(it.page, it.row, it.col) in blocked })

        // Page 2 has K=1 -> single folder holding all 3 green apps
        val page2Folder = result.items.filter { it.page == 2 }.single()
        assertEquals(ItemType.FOLDER, page2Folder.type)
        assertEquals("绿色系", page2Folder.folderTitle)
        assertEquals(3, result.folderApps.count { it.folderId == page2Folder.id })

        // Page 3 has K=5 -> 4 visible apps + 1 folder holding 2 purple apps
        val page3Items = result.items.filter { it.page == 3 }
        assertEquals(4, page3Items.count { it.type == ItemType.APP })
        val page3Folder = page3Items.single { it.type == ItemType.FOLDER }
        assertEquals("紫色系", page3Folder.folderTitle)
        assertEquals(2, result.folderApps.count { it.folderId == page3Folder.id })
    }

    @Test
    fun `restoreCustomLayoutPreservingHome keeps current page zero, restores folders, deduplicates and appends new apps`() {
        val savedCustomItems = listOf(
            appItem("old_home", page = 0, row = 2, col = 0),
            HomeItemRecord("saved_folder", ItemType.FOLDER, page = 1, row = 0, col = 1, folderTitle = "社交"),
            appItem("moved_to_home", page = 1, row = 1, col = 0),
        )
        val savedCustomFolderApps = listOf(
            FolderAppRecord("saved_folder", key("s1"), 0),
            FolderAppRecord("saved_folder", key("s2"), 1),
        )

        // User moved moved_to_home to Page 0, kept old_home replaced by new_home, installed brand_new app on Page 2.
        val currentItems = listOf(
            appItem("new_home", page = 0, row = 2, col = 0),
            appItem("moved_to_home", page = 0, row = 2, col = 1),
            appItem("s1", page = 1, row = 0, col = 0),
            appItem("s2", page = 1, row = 0, col = 1),
            appItem("brand_new", page = 2, row = 0, col = 0),
        )

        val restored = DesktopSortEngine.restoreCustomLayoutPreservingHome(
            currentItems = currentItems,
            currentFolderApps = emptyList(),
            savedCustomItems = savedCustomItems,
            savedCustomFolderApps = savedCustomFolderApps,
            columns = 3,
            rows = 5,
            homePage = 0,
        )

        // Current Page 0 preserved verbatim
        assertEquals(
            listOf(key("new_home"), key("moved_to_home")),
            restored.items.filter { it.page == 0 }.mapNotNull { it.key },
        )
        // Secondary folder restored at (1, 0, 1)
        val restoredFolder = restored.items.single { it.type == ItemType.FOLDER }
        assertEquals("saved_folder", restoredFolder.id)
        assertEquals("社交", restoredFolder.folderTitle)
        assertEquals(Triple(1, 0, 1), Triple(restoredFolder.page, restoredFolder.row, restoredFolder.col))
        assertEquals(
            listOf(key("s1"), key("s2")),
            restored.folderApps.filter { it.folderId == "saved_folder" }.sortedBy { it.position }.map { it.key },
        )
        // Brand new app appended to Page 1 free slot (1, 0, 0) without spilling to Page 0
        val newApp = restored.items.single { it.key == key("brand_new") }
        assertTrue(newApp.page >= 1)
        assertEquals(Triple(1, 0, 0), Triple(newApp.page, newApp.row, newApp.col))
        // No duplicates anywhere
        val allKeys = collectAllKeys(restored.items, restored.folderApps)
        assertEquals(allKeys.size, allKeys.distinct().size)
        assertFalse(restored.items.any { it.key == key("old_home") })
    }
}
