package dev.decaf.launcher.ui.organizer

import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.workspace.FolderAppRecord
import dev.decaf.launcher.core.data.workspace.HomeItemRecord
import dev.decaf.launcher.core.data.workspace.ItemType
import dev.decaf.launcher.core.data.workspace.WorkspaceReconciler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchOrganizerStateTest {

    private fun key(name: String) = ComponentKey("pkg.$name", "pkg.$name.MainActivity", 0L)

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

    private fun collectAllKeys(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
    ): Set<ComponentKey> {
        val top = items.filter { it.type == ItemType.APP }.mapNotNull { it.key }
        val inFolders = folderApps.map { it.key }
        return (top + inFolders).toSet()
    }

    @Test
    fun `collect from multiple pages and release to target slot`() {
        val k1 = key("alpha")
        val k2 = key("beta")
        val initial = listOf(
            appItem("alpha", page = 0, row = 2, col = 0),
            appItem("beta", page = 1, row = 0, col = 1),
        )

        var session = BatchOrganizerStateMachine.enter(initial, emptyList(), columns = 3, rows = 5)
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k1, "Alpha")
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k2, "Beta")

        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k1, "Alpha")

        assertEquals(2, session.trayItems.size)
        assertTrue(session.items.isEmpty())
        assertTrue(session.canCreateFolder)

        session = BatchOrganizerStateMachine.releaseToSlot(session, k1, targetPage = 1, targetRow = 2, targetCol = 2)
        assertEquals(1, session.trayItems.size)
        assertEquals(1, session.items.size)
        assertEquals(Triple(1, 2, 2), Triple(session.items[0].page, session.items[0].row, session.items[0].col))

        session = BatchOrganizerStateMachine.releaseToSlot(session, k2, targetPage = 1)
        assertTrue(session.trayItems.isEmpty())
        assertFalse(session.canCreateFolder)
        assertEquals(setOf(k1, k2), collectAllKeys(session.items, session.folderApps))
    }

    @Test
    fun `collect from folder dissolves two-app folder and releaseToFolder adds back`() {
        val k1 = key("one")
        val k2 = key("two")
        val k3 = key("three")
        val items = listOf(
            HomeItemRecord("folder_1", ItemType.FOLDER, page = 0, row = 2, col = 0, folderTitle = "Tools"),
            appItem("three", page = 0, row = 2, col = 1),
        )
        val folderApps = listOf(
            FolderAppRecord("folder_1", k1, 0),
            FolderAppRecord("folder_1", k2, 1),
        )

        var session = BatchOrganizerStateMachine.enter(items, folderApps, columns = 3, rows = 5)
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k1, "One")

        assertEquals(1, session.trayItems.size)
        assertTrue(session.folderApps.isEmpty())
        val dissolved = session.items.first { it.key == k2 }
        assertEquals(ItemType.APP, dissolved.type)
        assertEquals(Triple(0, 2, 0), Triple(dissolved.page, dissolved.row, dissolved.col))

        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k3, "Three")
        session = BatchOrganizerStateMachine.packTrayIntoNewFolder(
            session = session,
            targetPage = 1,
            targetRow = 1,
            targetCol = 1,
            folderTitle = "Packed",
            folderIdGenerator = { "folder_new" },
        )

        assertTrue(session.trayItems.isEmpty())
        val packedFolder = session.items.first { it.id == "folder_new" }
        assertEquals(ItemType.FOLDER, packedFolder.type)
        assertEquals("Packed", packedFolder.folderTitle)
        assertEquals(Triple(1, 1, 1), Triple(packedFolder.page, packedFolder.row, packedFolder.col))
        assertEquals(listOf(k1, k3), session.folderApps.filter { it.folderId == "folder_new" }.sortedBy { it.position }.map { it.key })

        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k2, "Two")
        session = BatchOrganizerStateMachine.releaseToFolder(session, k2, "folder_new")
        assertTrue(session.trayItems.isEmpty())
        assertEquals(setOf(k1, k2, k3), collectAllKeys(session.items, session.folderApps))
    }

    @Test
    fun `exitSafely returns unplaced items to original slot or nearest free slot without loss`() {
        val k1 = key("stay_original")
        val k2 = key("conflict_slot")
        val k3 = key("placer")
        val initial = listOf(
            appItem("stay_original", page = 0, row = 2, col = 0),
            appItem("conflict_slot", page = 0, row = 2, col = 1),
            appItem("placer", page = 1, row = 0, col = 0),
        )

        var session = BatchOrganizerStateMachine.enter(initial, emptyList(), columns = 3, rows = 5)
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k1, "Stay")
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k2, "Conflict")
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k3, "Placer")

        session = BatchOrganizerStateMachine.releaseToSlot(session, k3, targetPage = 0, targetRow = 2, targetCol = 1)
        val result = BatchOrganizerStateMachine.exitSafely(session)

        assertEquals(2, result.returnedCount)
        assertEquals(setOf(k1, k2, k3), collectAllKeys(result.items, result.folderApps))

        val restoredK1 = result.items.first { it.key == k1 }
        assertEquals(Triple(0, 2, 0), Triple(restoredK1.page, restoredK1.row, restoredK1.col))

        val placedK3 = result.items.first { it.key == k3 }
        assertEquals(Triple(0, 2, 1), Triple(placedK3.page, placedK3.row, placedK3.col))

        val restoredK2 = result.items.first { it.key == k2 }
        assertEquals(0, restoredK2.page)
        assertTrue(restoredK2.row >= WorkspaceReconciler.PAGE_ZERO_START_ROW)
        assertEquals(Triple(0, 2, 2), Triple(restoredK2.page, restoredK2.row, restoredK2.col))
    }

    @Test
    fun `exitSafely restores folder child back into surviving source folder`() {
        val k1 = key("f1")
        val k2 = key("f2")
        val k3 = key("f3")
        val items = listOf(
            HomeItemRecord("folder_keep", ItemType.FOLDER, page = 0, row = 3, col = 1, folderTitle = "Media"),
        )
        val folderApps = listOf(
            FolderAppRecord("folder_keep", k1, 0),
            FolderAppRecord("folder_keep", k2, 1),
            FolderAppRecord("folder_keep", k3, 2),
        )

        var session = BatchOrganizerStateMachine.enter(items, folderApps, columns = 3, rows = 5)
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k2, "F2")

        val result = BatchOrganizerStateMachine.exitSafely(session)
        assertEquals(1, result.returnedCount)
        assertEquals(1, result.items.size)
        assertEquals("folder_keep", result.items[0].id)
        assertEquals(setOf(k1, k2, k3), collectAllKeys(result.items, result.folderApps))
        assertEquals(3, result.folderApps.count { it.folderId == "folder_keep" })
    }

    @Test
    fun `batch organizer skips widget blockedSlots in releaseToSlot packTray and exitSafely`() {
        val k1 = key("alpha")
        val k2 = key("beta")
        val blocked = setOf(Triple(0, 2, 0), Triple(0, 2, 1))
        val initial = listOf(
            appItem("alpha", page = 0, row = 2, col = 2),
            appItem("beta", page = 0, row = 3, col = 0),
        )
        var session = BatchOrganizerStateMachine.enter(
            items = initial,
            folderApps = emptyList(),
            columns = 3,
            rows = 5,
            blockedSlots = blocked,
        )
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k1, "Alpha")
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k2, "Beta")

        session = BatchOrganizerStateMachine.releaseToSlot(session, k1, targetPage = 0, targetRow = 2, targetCol = 0)
        val releasedK1 = session.items.first { it.key == k1 }
        assertFalse(Triple(releasedK1.page, releasedK1.row, releasedK1.col) in blocked)

        val exit = BatchOrganizerStateMachine.exitSafely(session)
        assertTrue(exit.items.none { Triple(it.page, it.row, it.col) in blocked })
    }
}
