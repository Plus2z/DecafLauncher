package dev.decaf.launcher.core.data.workspace

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.ui.workspace.GridGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceReconcilerTest {

    private fun key(name: String) = ComponentKey("pkg.$name", "pkg.$name.MainActivity", 0L)

    @Test
    fun `reconcile reserves Page 0 top two rows and seats orphan apps chronologically`() {
        val active = listOf(key("a"), key("b"), key("c"), key("d"))
        val result = WorkspaceReconciler.reconcile(
            activeAppsOrdered = active,
            existingItems = emptyList(),
            existingFolderApps = emptyList(),
            columns = 3,
            rows = 5,
        )
        assertEquals(4, result.items.size)
        assertTrue(result.items.all { it.page == 0 && it.row >= WorkspaceReconciler.PAGE_ZERO_START_ROW })
        assertEquals(Triple(0, 2, 0), Triple(result.items[0].page, result.items[0].row, result.items[0].col))
        assertEquals(Triple(0, 3, 0), Triple(result.items[3].page, result.items[3].row, result.items[3].col))
    }

    @Test
    fun `reconcile prunes uninstalled apps and dissolves single-item folder`() {
        val k1 = key("keep1")
        val k2 = key("uninstalled")
        val existingItems = listOf(
            HomeItemRecord(
                id = "folder_1",
                type = ItemType.FOLDER,
                page = 0,
                row = 2,
                col = 1,
                folderTitle = "工具",
            ),
        )
        val existingFolderApps = listOf(
            FolderAppRecord("folder_1", k1, 0),
            FolderAppRecord("folder_1", k2, 1),
        )

        val result = WorkspaceReconciler.reconcile(
            activeAppsOrdered = listOf(k1),
            existingItems = existingItems,
            existingFolderApps = existingFolderApps,
            columns = 3,
            rows = 5,
        )
        assertEquals(1, result.items.size)
        assertEquals(ItemType.APP, result.items[0].type)
        assertEquals(k1, result.items[0].key)
        assertEquals(Triple(0, 2, 1), Triple(result.items[0].page, result.items[0].row, result.items[0].col))
        assertTrue(result.folderApps.isEmpty())
    }

    @Test
    fun `mergeIntoFolder and extractFromFolder handle creation and auto-dissolution`() {
        val k1 = key("one")
        val k2 = key("two")
        val initialItems = listOf(
            HomeItemRecord("app_1", ItemType.APP, page = 0, row = 2, col = 0, key = k1),
            HomeItemRecord("app_2", ItemType.APP, page = 0, row = 2, col = 1, key = k2),
        )
        val (mergedItems, mergedApps) = WorkspaceReconciler.mergeIntoFolder(
            items = initialItems,
            folderApps = emptyList(),
            draggedItemId = "app_1",
            targetItemId = "app_2",
        )
        assertEquals(1, mergedItems.size)
        assertEquals(ItemType.FOLDER, mergedItems[0].type)
        assertEquals(2, mergedApps.size)

        val folderId = mergedItems[0].id
        val (extractedItems, extractedApps) = WorkspaceReconciler.extractFromFolder(
            items = mergedItems,
            folderApps = mergedApps,
            folderId = folderId,
            extractedKey = k1,
            targetPage = 0,
            targetRow = 3,
            targetCol = 2,
            columns = 3,
            rows = 5,
        )
        assertEquals(2, extractedItems.size)
        assertTrue(extractedItems.all { it.type == ItemType.APP })
        assertTrue(extractedApps.isEmpty())
    }

    @Test
    fun `batchCreateFolder packs top-level and folder apps and dissolves depleted folders`() {
        val k1 = key("one")
        val k2 = key("two")
        val k3 = key("three")
        val initialItems = listOf(
            HomeItemRecord("app_1", ItemType.APP, page = 0, row = 2, col = 0, key = k1),
            HomeItemRecord("folder_a", ItemType.FOLDER, page = 0, row = 2, col = 1, folderTitle = "旧文件夹"),
        )
        val initialFolderApps = listOf(
            FolderAppRecord("folder_a", k2, 0),
            FolderAppRecord("folder_a", k3, 1),
        )

        val (nextItems, nextFolderApps) = WorkspaceReconciler.batchCreateFolder(
            items = initialItems,
            folderApps = initialFolderApps,
            keys = listOf(k1, k2),
            targetPage = 1,
            targetRow = 0,
            targetCol = 0,
            columns = 3,
            rows = 5,
            folderIdGenerator = { "folder_new" },
        )

        val dissolvedK3 = nextItems.first { it.key == k3 }
        assertEquals(ItemType.APP, dissolvedK3.type)
        assertEquals(Triple(0, 2, 1), Triple(dissolvedK3.page, dissolvedK3.row, dissolvedK3.col))

        val newFolder = nextItems.first { it.id == "folder_new" }
        assertEquals(ItemType.FOLDER, newFolder.type)
        assertEquals(Triple(1, 0, 0), Triple(newFolder.page, newFolder.row, newFolder.col))
        assertEquals(listOf(k1, k2), nextFolderApps.filter { it.folderId == "folder_new" }.map { it.key })
    }

    @Test
    fun `reconcile moveOrSwap extractFromFolder and batchCreateFolder never overlap widget blockedSlots`() {
        val k1 = key("one")
        val k2 = key("two")
        val k3 = key("three")
        val k4 = key("four")
        val widget = WidgetBounds(appWidgetId = 10, page = 0, row = 2, col = 0, spanX = 2, spanY = 2)
        val blocked = WorkspaceReconciler.occupiedWidgetSlots(listOf(widget))

        val existing = listOf(
            HomeItemRecord("app_1", ItemType.APP, page = 0, row = 2, col = 0, key = k1),
            HomeItemRecord("app_2", ItemType.APP, page = 0, row = 2, col = 2, key = k2),
        )
        val reconciled = WorkspaceReconciler.reconcile(
            activeAppsOrdered = listOf(k1, k2),
            existingItems = existing,
            existingFolderApps = emptyList(),
            columns = 3,
            rows = 5,
            blockedSlots = blocked,
        )
        val r1 = reconciled.items.first { it.key == k1 }
        assertFalse(Triple(r1.page, r1.row, r1.col) in blocked)

        val afterBlockedMove = WorkspaceReconciler.moveOrSwap(
            items = reconciled.items,
            draggedId = r1.id,
            targetPage = 0,
            targetRow = 3,
            targetCol = 1,
            columns = 3,
            rows = 5,
            blockedSlots = blocked,
        )
        assertEquals(reconciled.items, afterBlockedMove)

        val folderItems = listOf(
            HomeItemRecord("folder_1", ItemType.FOLDER, page = 0, row = 2, col = 2, folderTitle = "A"),
        )
        val folderApps = listOf(
            FolderAppRecord("folder_1", k3, 0),
            FolderAppRecord("folder_1", k4, 1),
        )
        val (extracted, _) = WorkspaceReconciler.extractFromFolder(
            items = folderItems,
            folderApps = folderApps,
            folderId = "folder_1",
            extractedKey = k3,
            targetPage = 0,
            targetRow = 2,
            targetCol = 0,
            columns = 3,
            rows = 5,
            blockedSlots = blocked,
        )
        val k3Item = extracted.first { it.key == k3 }
        assertFalse(Triple(k3Item.page, k3Item.row, k3Item.col) in blocked)

        val (batched, _) = WorkspaceReconciler.batchCreateFolder(
            items = listOf(
                HomeItemRecord("app_3", ItemType.APP, page = 0, row = 2, col = 2, key = k3),
                HomeItemRecord("app_4", ItemType.APP, page = 0, row = 3, col = 2, key = k4),
            ),
            folderApps = emptyList(),
            keys = listOf(k3, k4),
            targetPage = 0,
            targetRow = 2,
            targetCol = 1,
            columns = 3,
            rows = 5,
            blockedSlots = blocked,
            folderIdGenerator = { "folder_batch" },
        )
        val fBatch = batched.first { it.id == "folder_batch" }
        assertFalse(Triple(fBatch.page, fBatch.row, fBatch.col) in blocked)
    }

    @Test
    fun `findBestWidgetPlacement advances to page 1 when page 0 is full or widget exceeds 3 rows`() {
        val existingOnPage0 = listOf(
            WidgetBounds(appWidgetId = 1, page = 0, row = 2, col = 0, spanX = 3, spanY = 3),
        )
        val placedNextPage = WorkspaceReconciler.findBestWidgetPlacement(
            preferredPage = 0,
            rows = 5,
            columns = 3,
            spanX = 2,
            spanY = 2,
            existingWidgets = existingOnPage0,
            occupiedByApps = emptySet(),
        )
        assertEquals(Triple(1, 0, 0), placedNextPage)

        val tallPlacement = WorkspaceReconciler.findBestWidgetPlacement(
            preferredPage = 0,
            rows = 5,
            columns = 3,
            spanX = 2,
            spanY = 4,
            existingWidgets = emptyList(),
            occupiedByApps = setOf(Triple(1, 0, 0)),
        )
        assertEquals(1, tallPlacement.first)
        assertEquals(1, tallPlacement.third)

        val crowdedPage0Apps = setOf(
            Triple(0, 2, 1),
            Triple(0, 3, 1),
            Triple(0, 4, 1),
        )
        val nonDisplacingPlacement = WorkspaceReconciler.findBestWidgetPlacement(
            preferredPage = 0,
            rows = 5,
            columns = 3,
            spanX = 2,
            spanY = 2,
            existingWidgets = emptyList(),
            occupiedByApps = crowdedPage0Apps,
        )
        assertEquals(Triple(1, 0, 0), nonDisplacingPlacement)
    }

    @Test
    fun `drawer mode honors autoAddNewApps and keeps user-removed shortcuts off home`() {
        val kKeep = key("keep")
        val kRemoved = key("removed")
        val kNew = key("brand_new")

        val home = listOf(
            HomeItemRecord("app_keep", ItemType.APP, page = 0, row = 2, col = 0, key = kKeep),
        )
        val known = setOf(kKeep, kRemoved)

        val noAutoAdd = WorkspaceReconciler.reconcile(
            activeAppsOrdered = listOf(kKeep, kRemoved, kNew),
            existingItems = home,
            existingFolderApps = emptyList(),
            addAllMissingApps = false,
            autoAddNewApps = false,
            knownAppKeys = known,
        )
        assertEquals(listOf(kKeep), noAutoAdd.items.mapNotNull { it.key })

        val withAutoAdd = WorkspaceReconciler.reconcile(
            activeAppsOrdered = listOf(kKeep, kRemoved, kNew),
            existingItems = home,
            existingFolderApps = emptyList(),
            addAllMissingApps = false,
            autoAddNewApps = true,
            knownAppKeys = known,
        )
        assertEquals(setOf(kKeep, kNew), withAutoAdd.items.mapNotNull { it.key }.toSet())
    }

    @Test
    fun `extractAndMerge and null-slot extractFromFolder work cleanly`() {
        val k1 = key("a")
        val k2 = key("b")
        val k3 = key("c")
        val items = listOf(
            HomeItemRecord("folder_src", ItemType.FOLDER, page = 0, row = 2, col = 0, folderTitle = "Src"),
            HomeItemRecord("app_c", ItemType.APP, page = 0, row = 2, col = 1, key = k3),
        )
        val folderApps = listOf(
            FolderAppRecord("folder_src", k1, 0),
            FolderAppRecord("folder_src", k2, 1),
        )

        val (extItems, extFolderApps) = WorkspaceReconciler.extractFromFolder(
            items = items,
            folderApps = folderApps,
            folderId = "folder_src",
            extractedKey = k1,
            targetPage = 0,
            targetRow = null,
            targetCol = null,
            columns = 3,
            rows = 5,
        )
        assertTrue(extFolderApps.isEmpty())
        val extractedK1 = extItems.first { it.key == k1 }
        assertEquals(Triple(0, 2, 2), Triple(extractedK1.page, extractedK1.row, extractedK1.col))

        val (mergedItems, mergedFolderApps) = WorkspaceReconciler.extractAndMerge(
            items = items,
            folderApps = folderApps,
            sourceFolderId = "folder_src",
            extractedKey = k1,
            targetItemId = "app_c",
        )
        val dissolvedK2 = mergedItems.first { it.key == k2 }
        assertEquals(Triple(0, 2, 0), Triple(dissolvedK2.page, dissolvedK2.row, dissolvedK2.col))
        val createdFolder = mergedItems.first { it.type == ItemType.FOLDER }
        assertEquals(Triple(0, 2, 1), Triple(createdFolder.page, createdFolder.row, createdFolder.col))
        assertEquals(setOf(k3, k1), mergedFolderApps.filter { it.folderId == createdFolder.id }.map { it.key }.toSet())
    }

    @Test
    fun `layout snapshot codec preserves coordinates and special characters across mode switch`() {
        val k1 = key("alpha")
        val k2 = key("beta")
        val items = listOf(
            HomeItemRecord("folder_1", ItemType.FOLDER, page = 1, row = 0, col = 2, folderTitle = "Work|Tool\\2\nTab"),
            HomeItemRecord("app_alpha", ItemType.APP, page = 0, row = 3, col = 1, key = k1),
        )
        val folderApps = listOf(
            FolderAppRecord("folder_1", k2, 0),
        )

        val encoded = WorkspaceLayoutSnapshotCodec.serialize(items, folderApps)
        val (decodedItems, decodedFolderApps) = WorkspaceLayoutSnapshotCodec.deserialize(encoded)
        assertEquals(items, decodedItems)
        assertEquals(folderApps, decodedFolderApps)
    }

    @Test
    fun `hotseat slot manager keeps pinned slots stable and leaves gaps on unpin`() {
        val k1 = key("one")
        val k2 = key("two")
        val k3 = key("three")
        val k4 = key("four")
        val k5 = key("five")

        var slots = HotseatSlotManager.initializeDefaultSlots(
            topFrequentKeys = listOf(k1, k2),
            firstPageAppKeys = listOf(k3),
            allKeysOrdered = listOf(k1, k2, k3, k4, k5),
        )
        assertEquals(listOf(k1, k2, k3, k4), slots)

        slots = HotseatSlotManager.unpinApp(slots, k2)
        assertEquals(listOf(k1, null, k3, k4), slots)

        slots = HotseatSlotManager.pinApp(slots, k5)
        assertEquals(listOf(k1, k5, k3, k4), slots)

        slots = HotseatSlotManager.sanitize(slots, setOf(k1, k5, k4))
        assertEquals(listOf(k1, k5, null, k4), slots)
    }

    @Test
    fun `grid geometry maps scaled drag coordinates back to unscaled cell slots and skips widgets`() {
        val geom = GridGeometry(
            columns = 3,
            rows = 5,
            leftPx = 30f,
            topPx = 600f,
            cellWidthPx = 300f,
            cellHeightPx = 300f,
            iconSizeDp = 56.dp,
        )

        val mapped = geom.mapRootPointerToGridSpace(
            pointerRootOffset = Offset(724f, 1780f),
            viewportWidthPx = 1000f,
            viewportHeightPx = 2200f,
            workspaceScale = 0.80f,
        )
        assertEquals(780f, mapped.x, 0.01f)
        assertEquals(1950f, mapped.y, 0.01f)
        assertEquals(Triple(0, 4, 2), geom.hitTestSlot(0, mapped))

        assertNull(geom.hitTestSlot(0, mapped, blockedSlots = setOf(Triple(0, 4, 2))))
    }
}
