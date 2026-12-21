package dev.decaf.launcher.ui.organizer

import androidx.compose.runtime.Immutable
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.workspace.FolderAppRecord
import dev.decaf.launcher.core.data.workspace.HomeItemRecord
import dev.decaf.launcher.core.data.workspace.ItemType
import dev.decaf.launcher.core.data.workspace.WorkspaceReconciler
import java.util.UUID
import kotlin.math.abs

@Immutable
data class OrganizerOrigin(
    val sourcePage: Int,
    val sourceRow: Int,
    val sourceCol: Int,
    val sourceFolderId: String? = null,
    val sourceFolderTitle: String? = null,
    val sourcePosition: Int = 0,
)

@Immutable
data class DissolvedFolderRecord(
    val folderId: String,
    val folderTitle: String,
    val page: Int,
    val row: Int,
    val col: Int,
    val sortOrder: Int = 0,
    val remainingSiblingKey: ComponentKey,
    val remainingSiblingPosition: Int = 0,
)

@Immutable
data class TrayAppItem(
    val key: ComponentKey,
    val label: String,
    val origin: OrganizerOrigin,
)

@Immutable
data class BatchOrganizerSession(
    val isActive: Boolean = false,
    val trayItems: List<TrayAppItem> = emptyList(),
    val items: List<HomeItemRecord> = emptyList(),
    val folderApps: List<FolderAppRecord> = emptyList(),
    val initialItems: List<HomeItemRecord> = emptyList(),
    val initialFolderApps: List<FolderAppRecord> = emptyList(),
    val dissolvedFolders: Map<String, DissolvedFolderRecord> = emptyMap(),
    val columns: Int = WorkspaceReconciler.DEFAULT_COLUMNS,
    val rows: Int = WorkspaceReconciler.DEFAULT_ROWS,
    val blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
) {
    val canCreateFolder: Boolean
        get() = trayItems.size >= 2

    val hasUncommittedChanges: Boolean
        get() = trayItems.isNotEmpty() || items != initialItems || folderApps != initialFolderApps
}

@Immutable
data class BatchOrganizerExitResult(
    val items: List<HomeItemRecord>,
    val folderApps: List<FolderAppRecord>,
    val returnedCount: Int,
)

object BatchOrganizerStateMachine {

    const val DEFAULT_FOLDER_TITLE = "新建文件夹"

    fun enter(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        columns: Int = WorkspaceReconciler.DEFAULT_COLUMNS,
        rows: Int = WorkspaceReconciler.DEFAULT_ROWS,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
    ): BatchOrganizerSession = BatchOrganizerSession(
        isActive = true,
        trayItems = emptyList(),
        items = items,
        folderApps = folderApps,
        initialItems = items,
        initialFolderApps = folderApps,
        dissolvedFolders = emptyMap(),
        columns = columns.coerceAtLeast(1),
        rows = rows.coerceAtLeast(WorkspaceReconciler.minRowForPage(0, rows) + 1),
        blockedSlots = blockedSlots,
    )

    fun cancel(session: BatchOrganizerSession): BatchOrganizerExitResult = BatchOrganizerExitResult(
        items = session.initialItems,
        folderApps = session.initialFolderApps,
        returnedCount = 0,
    )

    fun collectFromWorkspace(
        session: BatchOrganizerSession,
        appKey: ComponentKey,
        label: String,
    ): BatchOrganizerSession {
        if (!session.isActive) return session
        if (session.trayItems.any { it.key == appKey }) return session

        val topLevelItem = session.items.firstOrNull {
            it.type == ItemType.APP && it.key == appKey
        }
        if (topLevelItem != null) {
            val matchingDissolved = session.dissolvedFolders.values.firstOrNull {
                it.remainingSiblingKey == appKey &&
                    it.page == topLevelItem.page &&
                    it.row == topLevelItem.row &&
                    it.col == topLevelItem.col
            }
            val origin = if (matchingDissolved != null) {
                OrganizerOrigin(
                    sourcePage = topLevelItem.page,
                    sourceRow = topLevelItem.row,
                    sourceCol = topLevelItem.col,
                    sourceFolderId = matchingDissolved.folderId,
                    sourceFolderTitle = matchingDissolved.folderTitle,
                    sourcePosition = matchingDissolved.remainingSiblingPosition,
                )
            } else {
                OrganizerOrigin(
                    sourcePage = topLevelItem.page,
                    sourceRow = topLevelItem.row,
                    sourceCol = topLevelItem.col,
                )
            }
            return session.copy(
                trayItems = session.trayItems + TrayAppItem(appKey, label, origin),
                items = session.items.filterNot { it.id == topLevelItem.id },
            )
        }

        val folderChild = session.folderApps.firstOrNull { it.key == appKey } ?: return session
        val parentFolder = session.items.firstOrNull {
            it.id == folderChild.folderId && it.type == ItemType.FOLDER
        } ?: return session

        val remainingChildren = session.folderApps
            .filter { it.folderId == parentFolder.id && it.key != appKey }
            .sortedBy { it.position }

        val withoutParentChildren = session.folderApps.filterNot { it.folderId == parentFolder.id }
        val updatedFolderApps = if (remainingChildren.size <= 1) {
            withoutParentChildren
        } else {
            withoutParentChildren + remainingChildren.mapIndexed { idx, child ->
                child.copy(position = idx)
            }
        }

        val updatedItems = when (remainingChildren.size) {
            0 -> session.items.filterNot { it.id == parentFolder.id }
            1 -> session.items.map { item ->
                if (item.id == parentFolder.id) {
                    val lastKey = remainingChildren[0].key
                    HomeItemRecord(
                        id = "app_${lastKey.storageKey}",
                        type = ItemType.APP,
                        page = parentFolder.page,
                        row = parentFolder.row,
                        col = parentFolder.col,
                        key = lastKey,
                        sortOrder = parentFolder.sortOrder,
                    )
                } else {
                    item
                }
            }
            else -> session.items
        }

        val updatedDissolved = if (remainingChildren.size == 1) {
            session.dissolvedFolders + (
                parentFolder.id to DissolvedFolderRecord(
                    folderId = parentFolder.id,
                    folderTitle = parentFolder.folderTitle,
                    page = parentFolder.page,
                    row = parentFolder.row,
                    col = parentFolder.col,
                    sortOrder = parentFolder.sortOrder,
                    remainingSiblingKey = remainingChildren[0].key,
                    remainingSiblingPosition = remainingChildren[0].position,
                )
            )
        } else {
            session.dissolvedFolders
        }

        val origin = OrganizerOrigin(
            sourcePage = parentFolder.page,
            sourceRow = parentFolder.row,
            sourceCol = parentFolder.col,
            sourceFolderId = parentFolder.id,
            sourceFolderTitle = parentFolder.folderTitle,
            sourcePosition = folderChild.position,
        )

        return session.copy(
            trayItems = session.trayItems + TrayAppItem(appKey, label, origin),
            items = updatedItems,
            folderApps = updatedFolderApps,
            dissolvedFolders = updatedDissolved,
        )
    }

    fun releaseAllToPage(
        session: BatchOrganizerSession,
        targetPage: Int,
    ): BatchOrganizerSession {
        if (!session.isActive || session.trayItems.isEmpty()) return session
        val safePage = targetPage.coerceAtLeast(0)
        val occupied = session.items.mapTo(HashSet(session.items.size + session.blockedSlots.size + session.trayItems.size)) {
            Triple(it.page, it.row, it.col)
        }
        occupied.addAll(session.blockedSlots)
        val placedItems = ArrayList<HomeItemRecord>(session.trayItems.size)
        for (trayItem in session.trayItems) {
            val slot = WorkspaceReconciler.findFirstFreeSlot(
                occupied = occupied,
                columns = session.columns,
                rows = session.rows,
                startPage = safePage,
            )
            occupied += slot
            placedItems += HomeItemRecord(
                id = "app_${trayItem.key.storageKey}",
                type = ItemType.APP,
                page = slot.first,
                row = slot.second,
                col = slot.third,
                key = trayItem.key,
            )
        }
        return session.copy(
            trayItems = emptyList(),
            items = session.items + placedItems,
        )
    }

    fun releaseToSlot(
        session: BatchOrganizerSession,
        appKey: ComponentKey,
        targetPage: Int,
        targetRow: Int? = null,
        targetCol: Int? = null,
    ): BatchOrganizerSession {
        if (!session.isActive) return session
        val trayItem = session.trayItems.firstOrNull { it.key == appKey } ?: return session

        val occupied = session.items.mapTo(HashSet()) { Triple(it.page, it.row, it.col) }
        occupied.addAll(session.blockedSlots)
        val safePage = targetPage.coerceAtLeast(0)
        val slot = resolveTargetSlot(
            occupied = occupied,
            columns = session.columns,
            rows = session.rows,
            targetPage = safePage,
            targetRow = targetRow,
            targetCol = targetCol,
        )

        val placed = HomeItemRecord(
            id = "app_${appKey.storageKey}",
            type = ItemType.APP,
            page = slot.first,
            row = slot.second,
            col = slot.third,
            key = appKey,
        )

        return session.copy(
            trayItems = session.trayItems.filterNot { it.key == appKey },
            items = session.items + placed,
        )
    }

    fun releaseToFolder(
        session: BatchOrganizerSession,
        appKey: ComponentKey,
        targetFolderId: String,
    ): BatchOrganizerSession {
        if (!session.isActive) return session
        val trayItem = session.trayItems.firstOrNull { it.key == appKey } ?: return session

        val targetFolder = session.items.firstOrNull {
            it.id == targetFolderId && it.type == ItemType.FOLDER
        }
        if (targetFolder == null) {
            return releaseToSlot(
                session = session,
                appKey = appKey,
                targetPage = trayItem.origin.sourcePage,
                targetRow = trayItem.origin.sourceRow,
                targetCol = trayItem.origin.sourceCol,
            )
        }

        val existingChildren = session.folderApps.filter { it.folderId == targetFolderId }
        val updatedFolderApps = if (existingChildren.any { it.key == appKey }) {
            session.folderApps
        } else {
            val nextPos = (existingChildren.maxOfOrNull { it.position } ?: -1) + 1
            session.folderApps + FolderAppRecord(
                folderId = targetFolderId,
                key = appKey,
                position = nextPos,
            )
        }

        return session.copy(
            trayItems = session.trayItems.filterNot { it.key == appKey },
            folderApps = updatedFolderApps,
        )
    }

    fun packTrayIntoNewFolder(
        session: BatchOrganizerSession,
        targetPage: Int,
        targetRow: Int? = null,
        targetCol: Int? = null,
        folderTitle: String = DEFAULT_FOLDER_TITLE,
        folderIdGenerator: () -> String = { "folder_${UUID.randomUUID()}" },
    ): BatchOrganizerSession {
        if (!session.isActive || session.trayItems.isEmpty()) return session

        if (session.trayItems.size == 1) {
            return releaseToSlot(
                session = session,
                appKey = session.trayItems[0].key,
                targetPage = targetPage,
                targetRow = targetRow,
                targetCol = targetCol,
            )
        }

        val occupied = session.items.mapTo(HashSet()) { Triple(it.page, it.row, it.col) }
        occupied.addAll(session.blockedSlots)
        val safePage = targetPage.coerceAtLeast(0)
        val slot = resolveTargetSlot(
            occupied = occupied,
            columns = session.columns,
            rows = session.rows,
            targetPage = safePage,
            targetRow = targetRow,
            targetCol = targetCol,
        )

        val folderId = folderIdGenerator()
        val cleanTitle = folderTitle.trim().ifEmpty { DEFAULT_FOLDER_TITLE }
        val folderItem = HomeItemRecord(
            id = folderId,
            type = ItemType.FOLDER,
            page = slot.first,
            row = slot.second,
            col = slot.third,
            folderTitle = cleanTitle,
        )
        val packedChildren = session.trayItems.mapIndexed { idx, item ->
            FolderAppRecord(
                folderId = folderId,
                key = item.key,
                position = idx,
            )
        }

        return session.copy(
            trayItems = emptyList(),
            items = session.items + folderItem,
            folderApps = session.folderApps + packedChildren,
        )
    }

    fun exitSafely(session: BatchOrganizerSession): BatchOrganizerExitResult {
        if (session.trayItems.isEmpty()) {
            return BatchOrganizerExitResult(
                items = session.items.sortedWith(compareBy({ it.page }, { it.row }, { it.col })),
                folderApps = session.folderApps,
                returnedCount = 0,
            )
        }

        val workingItems = session.items.toMutableList()
        val workingFolderApps = session.folderApps.toMutableList()
        val folderIdSet = HashSet<String>(workingItems.size)
        for (item in workingItems) {
            if (item.type == ItemType.FOLDER) folderIdSet.add(item.id)
        }
        val folderKeysByFolder = HashMap<String, HashSet<ComponentKey>>()
        val maxPosByFolder = HashMap<String, Int>()
        for (fa in workingFolderApps) {
            folderKeysByFolder.getOrPut(fa.folderId) { HashSet() }.add(fa.key)
            val prevMax = maxPosByFolder[fa.folderId] ?: -1
            if (fa.position > prevMax) maxPosByFolder[fa.folderId] = fa.position
        }
        val occupied = workingItems.mapTo(HashSet(workingItems.size + session.blockedSlots.size)) {
            Triple(it.page, it.row, it.col)
        }
        occupied.addAll(session.blockedSlots)

        val trayCountBySourceFolder = HashMap<String, Int>()
        for (trayItem in session.trayItems) {
            val fid = trayItem.origin.sourceFolderId ?: continue
            trayCountBySourceFolder[fid] = (trayCountBySourceFolder[fid] ?: 0) + 1
        }

        for (trayItem in session.trayItems) {
            val origin = trayItem.origin

            val originFolderId = origin.sourceFolderId
            if (originFolderId != null && originFolderId in folderIdSet) {
                val keySet = folderKeysByFolder.getOrPut(originFolderId) { HashSet() }
                if (keySet.add(trayItem.key)) {
                    val nextPos = (maxPosByFolder[originFolderId] ?: -1) + 1
                    maxPosByFolder[originFolderId] = nextPos
                    workingFolderApps += FolderAppRecord(
                        folderId = originFolderId,
                        key = trayItem.key,
                        position = nextPos,
                    )
                }
                continue
            }

            if (originFolderId != null) {
                val dissolved = session.dissolvedFolders[originFolderId]
                if (dissolved != null) {
                    val siblingIndex = workingItems.indexOfFirst {
                        it.type == ItemType.APP && it.key == dissolved.remainingSiblingKey
                    }
                    if (siblingIndex >= 0) {
                        val siblingItem = workingItems[siblingIndex]
                        workingItems[siblingIndex] = HomeItemRecord(
                            id = dissolved.folderId,
                            type = ItemType.FOLDER,
                            page = siblingItem.page,
                            row = siblingItem.row,
                            col = siblingItem.col,
                            folderTitle = dissolved.folderTitle,
                            sortOrder = dissolved.sortOrder,
                        )
                        folderIdSet.add(dissolved.folderId)
                        val orderedKeys = listOf(
                            dissolved.remainingSiblingPosition to dissolved.remainingSiblingKey,
                            origin.sourcePosition to trayItem.key,
                        ).sortedBy { it.first }
                        val keySet = folderKeysByFolder.getOrPut(dissolved.folderId) { HashSet() }
                        var pos = 0
                        for ((_, childKey) in orderedKeys) {
                            if (keySet.add(childKey)) {
                                workingFolderApps += FolderAppRecord(
                                    folderId = dissolved.folderId,
                                    key = childKey,
                                    position = pos,
                                )
                                maxPosByFolder[dissolved.folderId] = pos
                                pos++
                            }
                        }
                        continue
                    } else if ((trayCountBySourceFolder[originFolderId] ?: 0) >= 2) {
                        val dissolvedSlot = Triple(dissolved.page, dissolved.row, dissolved.col)
                        val folderSlot = if (
                            WorkspaceReconciler.isValidSlot(
                                dissolved.page,
                                dissolved.row,
                                dissolved.col,
                                session.columns,
                                session.rows,
                            ) && dissolvedSlot !in occupied
                        ) {
                            dissolvedSlot
                        } else {
                            findNearestFreeSlot(
                                occupied = occupied,
                                columns = session.columns,
                                rows = session.rows,
                                preferredPage = dissolved.page.coerceAtLeast(0),
                                preferredRow = dissolved.row,
                                preferredCol = dissolved.col,
                            )
                        }
                        occupied += folderSlot
                        workingItems += HomeItemRecord(
                            id = dissolved.folderId,
                            type = ItemType.FOLDER,
                            page = folderSlot.first,
                            row = folderSlot.second,
                            col = folderSlot.third,
                            folderTitle = dissolved.folderTitle,
                            sortOrder = dissolved.sortOrder,
                        )
                        folderIdSet.add(dissolved.folderId)
                        val keySet = folderKeysByFolder.getOrPut(dissolved.folderId) { HashSet() }
                        if (keySet.add(trayItem.key)) {
                            workingFolderApps += FolderAppRecord(
                                folderId = dissolved.folderId,
                                key = trayItem.key,
                                position = 0,
                            )
                            maxPosByFolder[dissolved.folderId] = 0
                        }
                        continue
                    }
                }
            }

            val exactSlot = Triple(origin.sourcePage, origin.sourceRow, origin.sourceCol)
            val chosenSlot = if (
                WorkspaceReconciler.isValidSlot(
                    origin.sourcePage,
                    origin.sourceRow,
                    origin.sourceCol,
                    session.columns,
                    session.rows,
                ) && exactSlot !in occupied
            ) {
                exactSlot
            } else {

                findNearestFreeSlot(
                    occupied = occupied,
                    columns = session.columns,
                    rows = session.rows,
                    preferredPage = origin.sourcePage.coerceAtLeast(0),
                    preferredRow = origin.sourceRow,
                    preferredCol = origin.sourceCol,
                )
            }

            occupied += chosenSlot
            workingItems += HomeItemRecord(
                id = "app_${trayItem.key.storageKey}",
                type = ItemType.APP,
                page = chosenSlot.first,
                row = chosenSlot.second,
                col = chosenSlot.third,
                key = trayItem.key,
            )
        }

        return BatchOrganizerExitResult(
            items = workingItems.sortedWith(compareBy({ it.page }, { it.row }, { it.col })),
            folderApps = workingFolderApps,
            returnedCount = session.trayItems.size,
        )
    }

    fun findNearestFreeSlot(
        occupied: Set<Triple<Int, Int, Int>>,
        columns: Int,
        rows: Int,
        preferredPage: Int,
        preferredRow: Int,
        preferredCol: Int,
    ): Triple<Int, Int, Int> {
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        val basePage = preferredPage.coerceAtLeast(0)
        var pageOffset = 0
        while (true) {
            val candidates = if (pageOffset == 0) {
                listOf(basePage)
            } else {
                buildList {
                    add(basePage + pageOffset)
                    if (basePage - pageOffset >= 0) add(basePage - pageOffset)
                }
            }

            for (page in candidates) {
                val startRow = WorkspaceReconciler.minRowForPage(page, safeRows)
                var bestSlot: Triple<Int, Int, Int>? = null
                var bestDistance = Int.MAX_VALUE
                for (r in startRow until safeRows) {
                    for (c in 0 until safeCols) {
                        val slot = Triple(page, r, c)
                        if (slot !in occupied) {
                            val dist = abs(r - preferredRow) + abs(c - preferredCol)
                            if (dist < bestDistance) {
                                bestDistance = dist
                                bestSlot = slot
                            }
                        }
                    }
                }
                if (bestSlot != null) return bestSlot
            }
            pageOffset++
        }
    }

    private fun resolveTargetSlot(
        occupied: Set<Triple<Int, Int, Int>>,
        columns: Int,
        rows: Int,
        targetPage: Int,
        targetRow: Int?,
        targetCol: Int?,
    ): Triple<Int, Int, Int> {
        if (targetRow != null && targetCol != null) {
            val exact = Triple(targetPage, targetRow, targetCol)
            if (WorkspaceReconciler.isValidSlot(targetPage, targetRow, targetCol, columns, rows) &&
                exact !in occupied
            ) {
                return exact
            }
            return findNearestFreeSlot(
                occupied = occupied,
                columns = columns,
                rows = rows,
                preferredPage = targetPage,
                preferredRow = targetRow,
                preferredCol = targetCol,
            )
        }
        return WorkspaceReconciler.findFirstFreeSlot(
            occupied = occupied,
            columns = columns,
            rows = rows,
            startPage = targetPage,
        )
    }
}
