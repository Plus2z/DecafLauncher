package dev.decaf.launcher.core.data.workspace

import androidx.compose.runtime.Immutable
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import java.util.UUID

enum class ItemType {
    APP,
    FOLDER,
}

data class HomeItemRecord(
    val id: String,
    val type: ItemType,
    val page: Int,
    val row: Int,
    val col: Int,
    val key: ComponentKey? = null,
    val folderTitle: String = "",
    val sortOrder: Int = 0,
)

data class FolderAppRecord(
    val folderId: String,
    val key: ComponentKey,
    val position: Int,
)

@Immutable
sealed interface WorkspaceCellItem {
    val id: String
    val page: Int
    val row: Int
    val col: Int

    @Immutable
    data class AppItem(
        override val id: String,
        override val page: Int,
        override val row: Int,
        override val col: Int,
        val entry: AppEntry,
    ) : WorkspaceCellItem

    @Immutable
    data class FolderItem(
        override val id: String,
        override val page: Int,
        override val row: Int,
        override val col: Int,
        val title: String,
        val apps: List<AppEntry>,
    ) : WorkspaceCellItem
}

enum class DesktopGridPreset(
    val columns: Int,
    val rows: Int,
    val label: String,
) {
    GRID_3X5(columns = 3, rows = 5, label = "3×5"),
    GRID_4X5(columns = 4, rows = 5, label = "4×5"),
    GRID_4X6(columns = 4, rows = 6, label = "4×6"),
    GRID_4X7(columns = 4, rows = 7, label = "4×7"),
    ;

    val locksHiddenLabels: Boolean
        get() = this == GRID_4X7

    companion object {
        fun fromNameOrNull(name: String?): DesktopGridPreset? =
            if (name.isNullOrBlank()) null else entries.firstOrNull { it.name == name }

        fun fromDimensions(columns: Int, rows: Int): DesktopGridPreset =
            entries.firstOrNull { it.columns == columns && it.rows == rows }
                ?: if (columns <= 3) GRID_3X5 else GRID_4X5
    }
}

enum class DesktopSortMode(
    val label: String,
    val description: String,
) {
    CUSTOM(
        label = "自定义",
        description = "自由拖动与手动分组，保留当前副屏排布",
    ),
    USAGE_FREQUENCY(
        label = "使用频次",
        description = "按本地启动频次由高到低重排副屏，首页不变",
    ),
    ICON_COLOR(
        label = "图标颜色",
        description = "同色系独占一页，超出自动收纳至末尾同色文件夹",
    ),
    ;

    companion object {
        fun fromNameOrNull(name: String?): DesktopSortMode? =
            if (name.isNullOrBlank()) null else entries.firstOrNull { it.name == name }
    }
}

@Immutable
data class LauncherPreferences(
    val hideLabels: Boolean = false,
    val preferStandardMotion: Boolean = false,
    val clockStyle: ClockStyleId = ClockStyleId.HORIZON_PILL,
    val iconShape: ExpressiveIconShape = ExpressiveIconShape.SYSTEM_DEFAULT,
    val iconScale: Float = 1.0f,
    val defaultHomePage: Int = 0,
    val minimalGridPreset: DesktopGridPreset = DesktopGridPreset.GRID_3X5,
    val drawerGridPreset: DesktopGridPreset = DesktopGridPreset.GRID_4X5,
    val clockOffsetX: Float = 0f,
    val clockOffsetY: Float = 0f,
    val sortMode: DesktopSortMode = DesktopSortMode.CUSTOM,
) {
    fun activeGridPreset(useDrawerMode: Boolean): DesktopGridPreset =
        if (useDrawerMode) drawerGridPreset else minimalGridPreset

    fun withActiveGridPreset(
        useDrawerMode: Boolean,
        preset: DesktopGridPreset,
    ): LauncherPreferences = if (useDrawerMode) {
        copy(drawerGridPreset = preset)
    } else {
        copy(minimalGridPreset = preset)
    }

    fun isHideLabelsLocked(useDrawerMode: Boolean): Boolean =
        activeGridPreset(useDrawerMode).locksHiddenLabels

    fun effectiveHideLabels(useDrawerMode: Boolean): Boolean =
        isHideLabelsLocked(useDrawerMode) || hideLabels
}

data class ReconciledWorkspace(
    val items: List<HomeItemRecord>,
    val folderApps: List<FolderAppRecord>,
    val pageCount: Int,
)

data class WidgetBounds(
    val appWidgetId: Int = 0,
    val page: Int,
    val row: Int,
    val col: Int,
    val spanX: Int,
    val spanY: Int,
) {
    fun occupiedSlots(): List<Triple<Int, Int, Int>> {
        val safeSpanX = spanX.coerceAtLeast(1)
        val safeSpanY = spanY.coerceAtLeast(1)
        val slots = ArrayList<Triple<Int, Int, Int>>(safeSpanX * safeSpanY)
        for (r in row until row + safeSpanY) {
            for (c in col until col + safeSpanX) {
                slots += Triple(page, r, c)
            }
        }
        return slots
    }

    fun clampedToGrid(columns: Int, rows: Int): WidgetBounds {
        val minRow = WorkspaceReconciler.minRowForPage(page, rows)
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(minRow + 1)
        val clampedCol = col.coerceIn(0, safeCols - 1)
        val clampedRow = row.coerceIn(minRow, safeRows - 1)
        val clampedSpanX = spanX.coerceIn(1, safeCols - clampedCol)
        val clampedSpanY = spanY.coerceIn(1, safeRows - clampedRow)
        return copy(
            row = clampedRow,
            col = clampedCol,
            spanX = clampedSpanX,
            spanY = clampedSpanY,
        )
    }

    fun overlaps(other: WidgetBounds): Boolean {
        if (page != other.page) return false
        val rowOverlap = row < other.row + other.spanY && row + spanY > other.row
        val colOverlap = col < other.col + other.spanX && col + spanX > other.col
        return rowOverlap && colOverlap
    }
}

fun parseComponentStorageKey(raw: String): ComponentKey? {
    val firstSlash = raw.indexOf('/')
    if (firstSlash <= 0) return null
    val secondSlash = raw.indexOf('/', firstSlash + 1)
    if (secondSlash <= firstSlash + 1 || secondSlash >= raw.lastIndex) return null
    val userSerial = raw.substring(0, firstSlash).toLongOrNull() ?: return null
    val pkg = raw.substring(firstSlash + 1, secondSlash)
    val cls = raw.substring(secondSlash + 1)
    if (pkg.isBlank() || cls.isBlank()) return null
    return ComponentKey(pkg, cls, userSerial)
}

object WorkspaceReconciler {

    const val PAGE_ZERO_START_ROW = 2
    const val PAGE_ZERO_TALL_START_ROW = 3
    const val TALL_GRID_MIN_ROWS = 7
    const val DEFAULT_COLUMNS = 3
    const val DEFAULT_ROWS = 5

    fun minRowForPage(page: Int, rows: Int = DEFAULT_ROWS): Int = when {
        page != 0 -> 0
        rows >= TALL_GRID_MIN_ROWS -> PAGE_ZERO_TALL_START_ROW
        else -> PAGE_ZERO_START_ROW
    }

    fun isValidSlot(page: Int, row: Int, col: Int, columns: Int, rows: Int): Boolean {
        if (page < 0 || col !in 0 until columns) return false
        return row in minRowForPage(page, rows) until rows
    }

    private fun packSlot(page: Int, row: Int, col: Int): Long =
        (page.toLong() shl 32) or ((row.toLong() and 0xFFFFL) shl 16) or (col.toLong() and 0xFFFFL)

    fun occupiedWidgetSlots(
        widgets: List<WidgetBounds>,
        columns: Int? = null,
        rows: Int? = null,
    ): Set<Triple<Int, Int, Int>> {
        if (widgets.isEmpty()) return emptySet()
        val result = HashSet<Triple<Int, Int, Int>>()
        for (widget in widgets) {
            val normalized = if (columns != null && rows != null) {
                widget.clampedToGrid(columns, rows)
            } else {
                widget
            }
            result.addAll(normalized.occupiedSlots())
        }
        return result
    }

    fun canPlaceWidget(
        candidate: WidgetBounds,
        columns: Int,
        rows: Int,
        existingWidgets: List<WidgetBounds>,
        occupiedByApps: Set<Triple<Int, Int, Int>> = emptySet(),
        checkApps: Boolean = false,
    ): Boolean {
        if (columns < 1 || rows < 1) return false
        if (candidate.page < 0 || candidate.spanX < 1 || candidate.spanY < 1) return false
        val minRow = minRowForPage(candidate.page, rows)
        if (candidate.row < minRow || candidate.col < 0) return false
        if (candidate.row + candidate.spanY > rows || candidate.col + candidate.spanX > columns) return false
        for (existing in existingWidgets) {
            if (existing.appWidgetId != candidate.appWidgetId && candidate.overlaps(existing)) {
                return false
            }
        }
        if (checkApps && occupiedByApps.isNotEmpty()) {
            for (r in candidate.row until candidate.row + candidate.spanY) {
                for (c in candidate.col until candidate.col + candidate.spanX) {
                    if (Triple(candidate.page, r, c) in occupiedByApps) return false
                }
            }
        }
        return true
    }

    fun findBestWidgetPlacement(
        preferredPage: Int,
        rows: Int,
        columns: Int,
        spanX: Int,
        spanY: Int,
        existingWidgets: List<WidgetBounds>,
        occupiedByApps: Set<Triple<Int, Int, Int>>,
    ): Triple<Int, Int, Int> {
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        val safeSpanX = spanX.coerceIn(1, safeCols)
        val safeSpanY = spanY.coerceIn(1, safeRows)

        val blockedWidgetPacked = HashSet<Long>(existingWidgets.size * 4 + 4)
        for (w in existingWidgets) {
            val sx = w.spanX.coerceAtLeast(1)
            val sy = w.spanY.coerceAtLeast(1)
            for (r in w.row until w.row + sy) {
                for (c in w.col until w.col + sx) {
                    blockedWidgetPacked.add(packSlot(w.page, r, c))
                }
            }
        }
        val appPacked = HashSet<Long>(occupiedByApps.size + 4)
        for (slot in occupiedByApps) {
            appPacked.add(packSlot(slot.first, slot.second, slot.third))
        }

        fun rectClear(p: Int, startR: Int, startC: Int): Boolean {
            for (r in startR until startR + safeSpanY) {
                for (c in startC until startC + safeSpanX) {
                    val key = packSlot(p, r, c)
                    if (key in blockedWidgetPacked || key in appPacked) return false
                }
            }
            return true
        }

        var page = preferredPage.coerceAtLeast(0)
        while (true) {
            val minRow = minRowForPage(page, safeRows)
            val maxStartRow = safeRows - safeSpanY
            val maxStartCol = safeCols - safeSpanX
            if (maxStartRow >= minRow && maxStartCol >= 0) {
                for (r in minRow..maxStartRow) {
                    for (c in 0..maxStartCol) {
                        if (rectClear(page, r, c)) {
                            return Triple(page, r, c)
                        }
                    }
                }
            }
            page++
        }
    }

    fun reconcile(
        activeAppsOrdered: List<ComponentKey>,
        existingItems: List<HomeItemRecord>,
        existingFolderApps: List<FolderAppRecord>,
        columns: Int = DEFAULT_COLUMNS,
        rows: Int = DEFAULT_ROWS,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
        addAllMissingApps: Boolean = true,
        autoAddNewApps: Boolean = true,
        knownAppKeys: Set<ComponentKey> = emptySet(),
    ): ReconciledWorkspace {
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        val activeSet = activeAppsOrdered.toHashSet()
        val seenKeys = HashSet<ComponentKey>(activeAppsOrdered.size + 8)
        val survivingItems = ArrayList<HomeItemRecord>(existingItems.size)
        val survivingFolderApps = ArrayList<FolderAppRecord>(existingFolderApps.size)

        val appsByFolder = HashMap<String, ArrayList<FolderAppRecord>>()
        for (fa in existingFolderApps) {
            if (fa.key in activeSet) {
                appsByFolder.getOrPut(fa.folderId) { ArrayList(4) }.add(fa)
            }
        }
        for (list in appsByFolder.values) {
            if (list.size > 1) list.sortBy { it.position }
        }

        val sortedExisting = existingItems.sortedWith(ITEM_COMPARATOR)
        for (item in sortedExisting) {
            when (item.type) {
                ItemType.APP -> {
                    val key = item.key ?: continue
                    if (key in activeSet && seenKeys.add(key)) {
                        survivingItems += item
                    }
                }
                ItemType.FOLDER -> {
                    val rawChildren = appsByFolder[item.id] ?: continue
                    val children = ArrayList<FolderAppRecord>(rawChildren.size)
                    for (child in rawChildren) {
                        if (seenKeys.add(child.key)) {
                            children.add(child)
                        }
                    }
                    when (children.size) {
                        0 -> Unit
                        1 -> {
                            survivingItems += HomeItemRecord(
                                id = "app_${children[0].key.storageKey}",
                                type = ItemType.APP,
                                page = item.page,
                                row = item.row,
                                col = item.col,
                                key = children[0].key,
                                sortOrder = item.sortOrder,
                            )
                        }
                        else -> {
                            survivingItems += item
                            children.forEachIndexed { idx, child ->
                                survivingFolderApps += if (child.position == idx) child else child.copy(position = idx)
                            }
                        }
                    }
                }
            }
        }

        val occupiedByPage = ArrayList<BooleanArray>(8)
        val stride = safeRows * safeCols

        fun ensurePageMask(page: Int): BooleanArray {
            while (occupiedByPage.size <= page) {
                occupiedByPage.add(BooleanArray(stride))
            }
            return occupiedByPage[page]
        }

        fun tryOccupy(page: Int, row: Int, col: Int): Boolean {
            if (page < 0 || row < 0 || row >= safeRows || col < 0 || col >= safeCols) return false
            val mask = ensurePageMask(page)
            val idx = row * safeCols + col
            if (mask[idx]) return false
            mask[idx] = true
            return true
        }

        for (b in blockedSlots) {
            tryOccupy(b.first, b.second, b.third)
        }
        val placedItems = ArrayList<HomeItemRecord>(survivingItems.size + activeAppsOrdered.size)
        val misplacedItems = ArrayList<HomeItemRecord>()

        for (item in survivingItems) {
            if (isValidSlot(item.page, item.row, item.col, safeCols, safeRows) &&
                tryOccupy(item.page, item.row, item.col)
            ) {
                placedItems += item
            } else {
                misplacedItems += item
            }
        }

        var cursorPage = 0
        var cursorRow = minRowForPage(0, safeRows)
        var cursorCol = 0

        fun nextFreePacked(): Triple<Int, Int, Int> {
            while (true) {
                val startRow = minRowForPage(cursorPage, safeRows)
                if (cursorRow < startRow) {
                    cursorRow = startRow
                    cursorCol = 0
                }
                val mask = ensurePageMask(cursorPage)
                while (cursorRow < safeRows) {
                    val rowBase = cursorRow * safeCols
                    while (cursorCol < safeCols) {
                        val c = cursorCol++
                        if (!mask[rowBase + c]) {
                            mask[rowBase + c] = true
                            return Triple(cursorPage, cursorRow, c)
                        }
                    }
                    cursorCol = 0
                    cursorRow++
                }
                cursorPage++
                cursorRow = 0
                cursorCol = 0
            }
        }

        for (item in misplacedItems) {
            val free = nextFreePacked()
            placedItems += item.copy(page = free.first, row = free.second, col = free.third)
        }

        for (key in activeAppsOrdered) {
            if (key !in seenKeys) {
                val shouldAdd = addAllMissingApps || (autoAddNewApps && key !in knownAppKeys)
                if (shouldAdd) {
                    seenKeys.add(key)
                    val free = nextFreePacked()
                    placedItems += HomeItemRecord(
                        id = "app_${key.storageKey}",
                        type = ItemType.APP,
                        page = free.first,
                        row = free.second,
                        col = free.third,
                        key = key,
                    )
                }
            }
        }

        var maxPage = 0
        for (item in placedItems) {
            if (item.page > maxPage) maxPage = item.page
        }
        placedItems.sortWith(ITEM_POS_COMPARATOR)
        return ReconciledWorkspace(
            items = placedItems,
            folderApps = survivingFolderApps,
            pageCount = maxOf(1, maxPage + 1),
        )
    }

    private val ITEM_COMPARATOR = Comparator<HomeItemRecord> { a, b ->
        if (a.page != b.page) return@Comparator a.page - b.page
        if (a.row != b.row) return@Comparator a.row - b.row
        if (a.col != b.col) return@Comparator a.col - b.col
        a.sortOrder - b.sortOrder
    }

    private val ITEM_POS_COMPARATOR = Comparator<HomeItemRecord> { a, b ->
        if (a.page != b.page) return@Comparator a.page - b.page
        if (a.row != b.row) return@Comparator a.row - b.row
        a.col - b.col
    }

    fun findFirstFreeSlot(
        occupied: Set<Triple<Int, Int, Int>>,
        columns: Int,
        rows: Int,
        startPage: Int = 0,
    ): Triple<Int, Int, Int> {
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        var page = startPage.coerceAtLeast(0)
        while (true) {
            val startRow = minRowForPage(page, safeRows)
            for (r in startRow until safeRows) {
                for (c in 0 until safeCols) {
                    val slot = Triple(page, r, c)
                    if (slot !in occupied) return slot
                }
            }
            page++
        }
    }

    fun moveOrSwap(
        items: List<HomeItemRecord>,
        draggedId: String,
        targetPage: Int,
        targetRow: Int,
        targetCol: Int,
        columns: Int,
        rows: Int,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
    ): List<HomeItemRecord> {
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        if (!isValidSlot(targetPage, targetRow, targetCol, safeCols, safeRows)) return items
        if (Triple(targetPage, targetRow, targetCol) in blockedSlots) return items
        val dragged = items.firstOrNull { it.id == draggedId } ?: return items
        val occupant = items.firstOrNull {
            it.id != draggedId && it.page == targetPage && it.row == targetRow && it.col == targetCol
        }

        val occupantFallbackSlot: Triple<Int, Int, Int>? = if (occupant != null) {
            val originSlot = Triple(dragged.page, dragged.row, dragged.col)
            if (isValidSlot(dragged.page, dragged.row, dragged.col, safeCols, safeRows) &&
                originSlot !in blockedSlots
            ) {
                originSlot
            } else {
                val occupied = HashSet<Triple<Int, Int, Int>>(items.size + blockedSlots.size + 1)
                occupied.addAll(blockedSlots)
                for (item in items) {
                    if (item.id != dragged.id && item.id != occupant.id) {
                        occupied.add(Triple(item.page, item.row, item.col))
                    }
                }
                occupied.add(Triple(targetPage, targetRow, targetCol))
                findFirstFreeSlot(occupied, safeCols, safeRows, startPage = dragged.page.coerceAtLeast(0))
            }
        } else {
            null
        }

        return items.map { item ->
            when (item.id) {
                dragged.id -> item.copy(page = targetPage, row = targetRow, col = targetCol)
                occupant?.id -> {
                    val slot = occupantFallbackSlot!!
                    item.copy(page = slot.first, row = slot.second, col = slot.third)
                }
                else -> item
            }
        }
    }

    fun removeItem(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        itemId: String,
    ): Pair<List<HomeItemRecord>, List<FolderAppRecord>> {
        val removed = items.firstOrNull { it.id == itemId } ?: return items to folderApps
        val nextItems = items.filterNot { it.id == itemId }
        val nextFolderApps = if (removed.type == ItemType.FOLDER) {
            folderApps.filterNot { it.folderId == itemId }
        } else {
            folderApps
        }
        return nextItems to nextFolderApps
    }

    fun removeAppFromFolder(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        folderId: String,
        appKey: ComponentKey,
    ): Pair<List<HomeItemRecord>, List<FolderAppRecord>> {
        items.firstOrNull { it.id == folderId && it.type == ItemType.FOLDER }
            ?: return items to folderApps
        val remainingChildren = folderApps
            .filter { it.folderId == folderId && it.key != appKey }
            .sortedBy { it.position }

        val withoutFolder = folderApps.filterNot { it.folderId == folderId }
        val updatedFolderApps = if (remainingChildren.size <= 1) {
            withoutFolder
        } else {
            withoutFolder + remainingChildren.mapIndexed { idx, child -> child.copy(position = idx) }
        }

        val updatedItems = when (remainingChildren.size) {
            0 -> items.filterNot { it.id == folderId }
            1 -> items.map { item ->
                if (item.id == folderId) {
                    HomeItemRecord(
                        id = "app_${remainingChildren[0].key.storageKey}",
                        type = ItemType.APP,
                        page = item.page,
                        row = item.row,
                        col = item.col,
                        key = remainingChildren[0].key,
                        sortOrder = item.sortOrder,
                    )
                } else {
                    item
                }
            }
            else -> items
        }
        return updatedItems to updatedFolderApps
    }

    fun mergeIntoFolder(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        draggedItemId: String,
        targetItemId: String,
        defaultFolderTitle: String = "新建文件夹",
    ): Pair<List<HomeItemRecord>, List<FolderAppRecord>> {
        if (draggedItemId == targetItemId) return items to folderApps
        val dragged = items.firstOrNull { it.id == draggedItemId } ?: return items to folderApps
        val target = items.firstOrNull { it.id == targetItemId } ?: return items to folderApps
        val draggedKey = dragged.key ?: return items to folderApps
        if (dragged.type != ItemType.APP) return items to folderApps

        return when (target.type) {
            ItemType.APP -> {
                val targetKey = target.key ?: return items to folderApps
                if (targetKey == draggedKey) return items to folderApps
                val newFolderId = "folder_${UUID.randomUUID()}"
                val folderItem = HomeItemRecord(
                    id = newFolderId,
                    type = ItemType.FOLDER,
                    page = target.page,
                    row = target.row,
                    col = target.col,
                    folderTitle = defaultFolderTitle,
                )
                val updatedItems = items.filterNot { it.id == dragged.id || it.id == target.id } + folderItem
                val updatedFolderApps = folderApps + listOf(
                    FolderAppRecord(newFolderId, targetKey, 0),
                    FolderAppRecord(newFolderId, draggedKey, 1),
                )
                updatedItems to updatedFolderApps
            }
            ItemType.FOLDER -> {
                val existingChildren = folderApps.filter { it.folderId == target.id }
                if (existingChildren.any { it.key == draggedKey }) {
                    return items to folderApps
                }
                val updatedItems = items.filterNot { it.id == dragged.id }
                val updatedFolderApps = folderApps + FolderAppRecord(
                    folderId = target.id,
                    key = draggedKey,
                    position = (existingChildren.maxOfOrNull { it.position } ?: -1) + 1,
                )
                updatedItems to updatedFolderApps
            }
        }
    }

    fun extractFromFolder(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        folderId: String,
        extractedKey: ComponentKey,
        targetPage: Int,
        targetRow: Int? = null,
        targetCol: Int? = null,
        columns: Int,
        rows: Int,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
    ): Pair<List<HomeItemRecord>, List<FolderAppRecord>> {
        items.firstOrNull { it.id == folderId && it.type == ItemType.FOLDER }
            ?: return items to folderApps
        val (baseItems, updatedFolderApps) = removeAppFromFolder(
            items = items,
            folderApps = folderApps,
            folderId = folderId,
            appKey = extractedKey,
        )

        val occupied = baseItems.mapTo(HashSet()) { Triple(it.page, it.row, it.col) }
        occupied.addAll(blockedSlots)
        val safePage = targetPage.coerceAtLeast(0)
        val finalSlot = if (
            targetRow != null &&
            targetCol != null &&
            isValidSlot(safePage, targetRow, targetCol, columns, rows) &&
            Triple(safePage, targetRow, targetCol) !in occupied
        ) {
            Triple(safePage, targetRow, targetCol)
        } else {
            findFirstFreeSlot(occupied, columns, rows, startPage = safePage)
        }

        val extractedItem = HomeItemRecord(
            id = "app_${extractedKey.storageKey}",
            type = ItemType.APP,
            page = finalSlot.first,
            row = finalSlot.second,
            col = finalSlot.third,
            key = extractedKey,
        )
        return (baseItems + extractedItem) to updatedFolderApps
    }

    fun extractAndMerge(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        sourceFolderId: String,
        extractedKey: ComponentKey,
        targetItemId: String,
        defaultFolderTitle: String = "新建文件夹",
    ): Pair<List<HomeItemRecord>, List<FolderAppRecord>> {
        if (sourceFolderId == targetItemId) return items to folderApps
        val hasChild = folderApps.any { it.folderId == sourceFolderId && it.key == extractedKey }
        if (!hasChild) return items to folderApps
        val (baseItems, baseFolderApps) = removeAppFromFolder(
            items = items,
            folderApps = folderApps,
            folderId = sourceFolderId,
            appKey = extractedKey,
        )
        val target = baseItems.firstOrNull { it.id == targetItemId } ?: return items to folderApps
        return when (target.type) {
            ItemType.APP -> {
                val targetKey = target.key ?: return items to folderApps
                if (targetKey == extractedKey) return baseItems to baseFolderApps
                val newFolderId = "folder_${UUID.randomUUID()}"
                val folderItem = HomeItemRecord(
                    id = newFolderId,
                    type = ItemType.FOLDER,
                    page = target.page,
                    row = target.row,
                    col = target.col,
                    folderTitle = defaultFolderTitle,
                )
                val updatedItems = baseItems.filterNot { it.id == target.id } + folderItem
                val updatedFolderApps = baseFolderApps + listOf(
                    FolderAppRecord(newFolderId, targetKey, 0),
                    FolderAppRecord(newFolderId, extractedKey, 1),
                )
                updatedItems to updatedFolderApps
            }
            ItemType.FOLDER -> {
                val existingChildren = baseFolderApps.filter { it.folderId == target.id }
                if (existingChildren.any { it.key == extractedKey }) {
                    return baseItems to baseFolderApps
                }
                val nextPos = (existingChildren.maxOfOrNull { it.position } ?: -1) + 1
                baseItems to (baseFolderApps + FolderAppRecord(target.id, extractedKey, nextPos))
            }
        }
    }

    fun batchCreateFolder(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        keys: List<ComponentKey>,
        targetPage: Int,
        targetRow: Int,
        targetCol: Int,
        columns: Int = DEFAULT_COLUMNS,
        rows: Int = DEFAULT_ROWS,
        defaultFolderTitle: String = "新建文件夹",
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
        folderIdGenerator: () -> String = { "folder_${UUID.randomUUID()}" },
    ): Pair<List<HomeItemRecord>, List<FolderAppRecord>> {
        val distinctKeys = keys.distinct()
        if (distinctKeys.size < 2) return items to folderApps

        val keySet = distinctKeys.toSet()
        val nextItems = ArrayList<HomeItemRecord>(items.size + 1)
        val nextFolderApps = ArrayList<FolderAppRecord>(folderApps.size + distinctKeys.size)
        val appsByFolder = folderApps.groupBy { it.folderId }

        for (item in items) {
            when (item.type) {
                ItemType.APP -> {
                    if (item.key !in keySet) {
                        nextItems += item
                    }
                }
                ItemType.FOLDER -> {
                    val remaining = appsByFolder[item.id].orEmpty()
                        .filter { it.key !in keySet }
                        .sortedBy { it.position }
                    when (remaining.size) {
                        0 -> Unit
                        1 -> {
                            val lastKey = remaining[0].key
                            nextItems += HomeItemRecord(
                                id = "app_${lastKey.storageKey}",
                                type = ItemType.APP,
                                page = item.page,
                                row = item.row,
                                col = item.col,
                                key = lastKey,
                                sortOrder = item.sortOrder,
                            )
                        }
                        else -> {
                            nextItems += item
                            remaining.forEachIndexed { idx, child ->
                                nextFolderApps += child.copy(position = idx)
                            }
                        }
                    }
                }
            }
        }

        val occupied = nextItems.mapTo(HashSet()) { Triple(it.page, it.row, it.col) }
        occupied.addAll(blockedSlots)
        val safePage = targetPage.coerceAtLeast(0)
        val desiredSlot = Triple(safePage, targetRow, targetCol)
        val finalSlot = if (
            isValidSlot(safePage, targetRow, targetCol, columns, rows) &&
            desiredSlot !in occupied
        ) {
            desiredSlot
        } else {
            findFirstFreeSlot(occupied, columns, rows, startPage = safePage)
        }

        val newFolderId = folderIdGenerator()
        val cleanTitle = defaultFolderTitle.trim().ifEmpty { "新建文件夹" }
        nextItems += HomeItemRecord(
            id = newFolderId,
            type = ItemType.FOLDER,
            page = finalSlot.first,
            row = finalSlot.second,
            col = finalSlot.third,
            folderTitle = cleanTitle,
        )
        distinctKeys.forEachIndexed { idx, key ->
            nextFolderApps += FolderAppRecord(
                folderId = newFolderId,
                key = key,
                position = idx,
            )
        }
        return nextItems to nextFolderApps
    }
}

object HotseatSlotManager {
    const val APP_SLOT_COUNT = 4

    fun initializeDefaultSlots(
        topFrequentKeys: List<ComponentKey>,
        firstPageAppKeys: List<ComponentKey>,
        allKeysOrdered: List<ComponentKey>,
    ): List<ComponentKey?> {
        val result = ArrayList<ComponentKey>(APP_SLOT_COUNT)
        val seen = HashSet<ComponentKey>()
        fun addUpToCap(candidates: Iterable<ComponentKey>) {
            for (k in candidates) {
                if (result.size >= APP_SLOT_COUNT) return
                if (seen.add(k)) result += k
            }
        }
        addUpToCap(topFrequentKeys)
        addUpToCap(firstPageAppKeys)
        addUpToCap(allKeysOrdered)
        return List(APP_SLOT_COUNT) { idx -> result.getOrNull(idx) }
    }

    fun pinApp(
        current: List<ComponentKey?>,
        key: ComponentKey,
        preferredSlot: Int? = null,
    ): List<ComponentKey?> {
        val slots = MutableList(APP_SLOT_COUNT) { idx -> current.getOrNull(idx) }
        val existingIdx = slots.indexOf(key)
        val targetIdx = preferredSlot?.coerceIn(0, APP_SLOT_COUNT - 1)
        if (targetIdx != null) {
            if (existingIdx == targetIdx) return slots
            if (existingIdx >= 0) {
                slots[existingIdx] = slots[targetIdx]
            }
            slots[targetIdx] = key
            return slots
        }
        if (existingIdx >= 0) return slots
        val firstEmpty = slots.indexOfFirst { it == null }
        val replaceIdx = if (firstEmpty >= 0) firstEmpty else APP_SLOT_COUNT - 1
        slots[replaceIdx] = key
        return slots
    }

    fun unpinApp(
        current: List<ComponentKey?>,
        key: ComponentKey,
    ): List<ComponentKey?> =
        List(APP_SLOT_COUNT) { idx ->
            val slot = current.getOrNull(idx)
            if (slot == key) null else slot
        }

    fun sanitize(
        current: List<ComponentKey?>,
        activeKeys: Set<ComponentKey>,
    ): List<ComponentKey?> =
        List(APP_SLOT_COUNT) { idx ->
            val slot = current.getOrNull(idx)
            if (slot != null && slot in activeKeys) slot else null
        }
}

object WorkspaceLayoutSnapshotCodec {
    private const val HEADER = "DECAF_LAYOUT_V1"

    fun serialize(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
    ): String {
        val sb = StringBuilder()
        sb.append(HEADER).append('\n')
        for (item in items) {
            sb.append("I|")
                .append(escape(item.id)).append('|')
                .append(item.type.name).append('|')
                .append(item.page).append('|')
                .append(item.row).append('|')
                .append(item.col).append('|')
                .append(escape(item.key?.storageKey.orEmpty())).append('|')
                .append(escape(item.folderTitle)).append('|')
                .append(item.sortOrder)
                .append('\n')
        }
        for (fa in folderApps) {
            sb.append("F|")
                .append(escape(fa.folderId)).append('|')
                .append(escape(fa.key.storageKey)).append('|')
                .append(fa.position)
                .append('\n')
        }
        return sb.toString()
    }

    fun deserialize(raw: String): Pair<List<HomeItemRecord>, List<FolderAppRecord>> {
        if (raw.isBlank()) return emptyList<HomeItemRecord>() to emptyList()
        val lines = raw.lineSequence().iterator()
        if (!lines.hasNext() || lines.next().trim() != HEADER) {
            return emptyList<HomeItemRecord>() to emptyList()
        }
        val items = ArrayList<HomeItemRecord>()
        val folderApps = ArrayList<FolderAppRecord>()
        while (lines.hasNext()) {
            val line = lines.next()
            if (line.isBlank()) continue
            val parts = splitEscaped(line, '|')
            when (parts.firstOrNull()) {
                "I" -> {
                    if (parts.size < 9) continue
                    val id = unescape(parts[1])
                    val type = if (parts[2] == ItemType.FOLDER.name) ItemType.FOLDER else ItemType.APP
                    val page = parts[3].toIntOrNull() ?: continue
                    val row = parts[4].toIntOrNull() ?: continue
                    val col = parts[5].toIntOrNull() ?: continue
                    val key = unescape(parts[6]).takeIf { it.isNotBlank() }?.let(::parseComponentStorageKey)
                    if (type == ItemType.APP && key == null) continue
                    val folderTitle = unescape(parts[7])
                    val sortOrder = parts[8].toIntOrNull() ?: 0
                    items += HomeItemRecord(
                        id = id,
                        type = type,
                        page = page,
                        row = row,
                        col = col,
                        key = key,
                        folderTitle = folderTitle,
                        sortOrder = sortOrder,
                    )
                }
                "F" -> {
                    if (parts.size < 4) continue
                    val folderId = unescape(parts[1])
                    val key = parseComponentStorageKey(unescape(parts[2])) ?: continue
                    val pos = parts[3].toIntOrNull() ?: 0
                    folderApps += FolderAppRecord(folderId, key, pos)
                }
            }
        }
        return items to folderApps
    }

    private fun escape(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '|' -> append("\\p")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(ch)
            }
        }
    }

    private fun unescape(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> {
                        append('\\')
                        i += 2
                        continue
                    }
                    'p' -> {
                        append('|')
                        i += 2
                        continue
                    }
                    'n' -> {
                        append('\n')
                        i += 2
                        continue
                    }
                    'r' -> {
                        append('\r')
                        i += 2
                        continue
                    }
                }
            }
            append(ch)
            i++
        }
    }

    private fun splitEscaped(line: String, delimiter: Char): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        var escaped = false
        for (ch in line) {
            if (escaped) {
                current.append('\\').append(ch)
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == delimiter) {
                result += current.toString()
                current.clear()
            } else {
                current.append(ch)
            }
        }
        if (escaped) current.append('\\')
        result += current.toString()
        return result
    }
}
