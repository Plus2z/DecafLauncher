package dev.decaf.launcher.core.data.workspace

import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.search.AppLabelComparator
import java.text.Collator
import java.util.Locale

data class AppUsageMetric(
    val launchCount: Int = 0,
    val lastLaunchedMs: Long = 0L,
)

data class DesktopSortPlanResult(
    val items: List<HomeItemRecord>,
    val folderApps: List<FolderAppRecord>,
    val colorPageCount: Int = 0,
    val overflowFolderCount: Int = 0,
    val secondaryAppCount: Int = 0,
    val changed: Boolean = true,
)

object DesktopSortEngine {

    private data class PartitionedWorkspace(
        val homeItems: List<HomeItemRecord>,
        val homeFolderApps: List<FolderAppRecord>,
        val homeAppKeys: Set<ComponentKey>,
        val secondaryAppKeys: List<ComponentKey>,
    )

    private val ITEM_POS_COMPARATOR = compareBy<HomeItemRecord>({ it.page }, { it.row }, { it.col }, { it.sortOrder })

    fun extractSecondaryAppKeys(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        homePage: Int = 0,
    ): List<ComponentKey> = partitionHomeAndSecondaryApps(items, folderApps, homePage).secondaryAppKeys

    fun sortByUsageFrequency(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        appsByKey: Map<ComponentKey, AppEntry>,
        usageMetrics: Map<ComponentKey, AppUsageMetric>,
        columns: Int,
        rows: Int,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
        homePage: Int = 0,
        locale: Locale = Locale.getDefault(),
    ): DesktopSortPlanResult {
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        val partitioned = partitionHomeAndSecondaryApps(items, folderApps, homePage)
        if (partitioned.secondaryAppKeys.isEmpty()) {
            return DesktopSortPlanResult(
                items = items.sortedWith(ITEM_POS_COMPARATOR),
                folderApps = folderApps,
                secondaryAppCount = 0,
                changed = false,
            )
        }

        val collator = AppLabelComparator.primaryCollator(locale)
        val labelCache = precomputeLabelKeys(partitioned.secondaryAppKeys, appsByKey)
        val sortedSecondary = partitioned.secondaryAppKeys.sortedWith { a, b ->
            val metricA = usageMetrics[a]
            val metricB = usageMetrics[b]
            val countCmp = (metricB?.launchCount ?: 0).compareTo(metricA?.launchCount ?: 0)
            if (countCmp != 0) return@sortedWith countCmp
            val timeCmp = (metricB?.lastLaunchedMs ?: 0L).compareTo(metricA?.lastLaunchedMs ?: 0L)
            if (timeCmp != 0) return@sortedWith timeCmp
            compareByLabel(a, b, labelCache, collator)
        }

        val firstSecondaryPage = if (homePage == 0) 1 else 0
        var page = firstSecondaryPage
        var row = 0
        var col = 0
        val placedSecondary = ArrayList<HomeItemRecord>(sortedSecondary.size)

        fun nextFreeSecondarySlot(): Triple<Int, Int, Int> {
            while (true) {
                if (page == homePage) {
                    page++
                    row = 0
                    col = 0
                    continue
                }
                while (row < safeRows) {
                    while (col < safeCols) {
                        val slot = Triple(page, row, col)
                        col++
                        if (slot !in blockedSlots) {
                            return slot
                        }
                    }
                    col = 0
                    row++
                }
                page++
                row = 0
                col = 0
            }
        }

        for (key in sortedSecondary) {
            val slot = nextFreeSecondarySlot()
            placedSecondary += HomeItemRecord(
                id = "app_${key.storageKey}",
                type = ItemType.APP,
                page = slot.first,
                row = slot.second,
                col = slot.third,
                key = key,
            )
        }

        val nextItems = (partitioned.homeItems + placedSecondary).sortedWith(ITEM_POS_COMPARATOR)
        val changed = nextItems != items.sortedWith(ITEM_POS_COMPARATOR) ||
            partitioned.homeFolderApps != folderApps
        return DesktopSortPlanResult(
            items = nextItems,
            folderApps = partitioned.homeFolderApps,
            secondaryAppCount = sortedSecondary.size,
            changed = changed,
        )
    }

    fun sortByIconColor(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        appsByKey: Map<ComponentKey, AppEntry>,
        colorSignatures: Map<ComponentKey, IconColorSignature>,
        usageMetrics: Map<ComponentKey, AppUsageMetric>,
        columns: Int,
        rows: Int,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
        homePage: Int = 0,
        locale: Locale = Locale.getDefault(),
    ): DesktopSortPlanResult {
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        val partitioned = partitionHomeAndSecondaryApps(items, folderApps, homePage)
        if (partitioned.secondaryAppKeys.isEmpty()) {
            return DesktopSortPlanResult(
                items = items.sortedWith(ITEM_POS_COMPARATOR),
                folderApps = folderApps,
                colorPageCount = 0,
                overflowFolderCount = 0,
                secondaryAppCount = 0,
                changed = false,
            )
        }

        val collator = AppLabelComparator.primaryCollator(locale)
        val labelCache = precomputeLabelKeys(partitioned.secondaryAppKeys, appsByKey)
        val defaultSignature = IconColorSignature(
            group = IconColorGroup.DARK_NEUTRAL,
            primaryHue = 0f,
            unwrappedGroupHue = 0f,
            saturation = 0f,
            tone = 0f,
            dominantArgb = 0xFF000000.toInt(),
        )

        val grouped = HashMap<IconColorGroup, ArrayList<ComponentKey>>()
        for (key in partitioned.secondaryAppKeys) {
            val sig = colorSignatures[key] ?: defaultSignature
            grouped.getOrPut(sig.group) { ArrayList() }.add(key)
        }

        val secondaryItems = ArrayList<HomeItemRecord>(partitioned.secondaryAppKeys.size)
        val secondaryFolderApps = ArrayList<FolderAppRecord>()
        var currentPage = if (homePage == 0) 1 else 0
        var colorPageCount = 0
        var overflowFolderCount = 0

        for (group in IconColorGroup.entries) {
            val groupKeys = grouped[group]
            if (groupKeys.isNullOrEmpty()) continue

            var freeSlots: List<Triple<Int, Int, Int>>
            while (true) {
                if (currentPage == homePage) {
                    currentPage++
                    continue
                }
                freeSlots = collectFreeSlotsOnPage(currentPage, safeCols, safeRows, blockedSlots)
                if (freeSlots.isNotEmpty()) break
                currentPage++
            }

            val colorComparator = Comparator<ComponentKey> { a, b ->
                val sigA = colorSignatures[a] ?: defaultSignature
                val sigB = colorSignatures[b] ?: defaultSignature
                if (group.isChromatic) {
                    val hueCmp = sigA.unwrappedGroupHue.compareTo(sigB.unwrappedGroupHue)
                    if (hueCmp != 0) return@Comparator hueCmp
                    val toneCmp = sigB.tone.compareTo(sigA.tone)
                    if (toneCmp != 0) return@Comparator toneCmp
                    val satCmp = sigB.saturation.compareTo(sigA.saturation)
                    if (satCmp != 0) return@Comparator satCmp
                } else {
                    val toneCmp = sigB.tone.compareTo(sigA.tone)
                    if (toneCmp != 0) return@Comparator toneCmp
                }
                compareByLabel(a, b, labelCache, collator)
            }

            val frequencyPriorityComparator = Comparator<ComponentKey> { a, b ->
                val metricA = usageMetrics[a]
                val metricB = usageMetrics[b]
                val countCmp = (metricB?.launchCount ?: 0).compareTo(metricA?.launchCount ?: 0)
                if (countCmp != 0) return@Comparator countCmp
                val timeCmp = (metricB?.lastLaunchedMs ?: 0L).compareTo(metricA?.lastLaunchedMs ?: 0L)
                if (timeCmp != 0) return@Comparator timeCmp
                colorComparator.compare(a, b)
            }

            val capacity = freeSlots.size
            if (groupKeys.size <= capacity) {
                val sorted = groupKeys.sortedWith(colorComparator)
                sorted.forEachIndexed { idx, key ->
                    val slot = freeSlots[idx]
                    secondaryItems += HomeItemRecord(
                        id = "app_${key.storageKey}",
                        type = ItemType.APP,
                        page = slot.first,
                        row = slot.second,
                        col = slot.third,
                        key = key,
                    )
                }
            } else {
                val prioritySorted = groupKeys.sortedWith(frequencyPriorityComparator)
                val visibleCount = (capacity - 1).coerceAtLeast(0)
                val visibleKeys = prioritySorted.take(visibleCount).sortedWith(colorComparator)
                val overflowKeys = prioritySorted.drop(visibleCount)

                visibleKeys.forEachIndexed { idx, key ->
                    val slot = freeSlots[idx]
                    secondaryItems += HomeItemRecord(
                        id = "app_${key.storageKey}",
                        type = ItemType.APP,
                        page = slot.first,
                        row = slot.second,
                        col = slot.third,
                        key = key,
                    )
                }

                val folderSlot = freeSlots[capacity - 1]
                val folderId = "folder_color_${group.name.lowercase(Locale.ROOT)}"
                secondaryItems += HomeItemRecord(
                    id = folderId,
                    type = ItemType.FOLDER,
                    page = folderSlot.first,
                    row = folderSlot.second,
                    col = folderSlot.third,
                    folderTitle = group.displayName,
                )
                overflowKeys.forEachIndexed { idx, key ->
                    secondaryFolderApps += FolderAppRecord(
                        folderId = folderId,
                        key = key,
                        position = idx,
                    )
                }
                overflowFolderCount++
            }

            colorPageCount++
            currentPage++
        }

        val nextItems = (partitioned.homeItems + secondaryItems).sortedWith(ITEM_POS_COMPARATOR)
        val nextFolderApps = partitioned.homeFolderApps + secondaryFolderApps
        val changed = nextItems != items.sortedWith(ITEM_POS_COMPARATOR) || nextFolderApps != folderApps
        return DesktopSortPlanResult(
            items = nextItems,
            folderApps = nextFolderApps,
            colorPageCount = colorPageCount,
            overflowFolderCount = overflowFolderCount,
            secondaryAppCount = partitioned.secondaryAppKeys.size,
            changed = changed,
        )
    }

    fun restoreCustomLayoutPreservingHome(
        currentItems: List<HomeItemRecord>,
        currentFolderApps: List<FolderAppRecord>,
        savedCustomItems: List<HomeItemRecord>,
        savedCustomFolderApps: List<FolderAppRecord>,
        columns: Int,
        rows: Int,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
        homePage: Int = 0,
    ): DesktopSortPlanResult {
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        val partitioned = partitionHomeAndSecondaryApps(currentItems, currentFolderApps, homePage)
        val currentSecondaryKeySet = partitioned.secondaryAppKeys.toHashSet()

        val savedFolderAppsByFolder = HashMap<String, ArrayList<FolderAppRecord>>()
        for (fa in savedCustomFolderApps) {
            savedFolderAppsByFolder.getOrPut(fa.folderId) { ArrayList(4) }.add(fa)
        }
        for (list in savedFolderAppsByFolder.values) {
            if (list.size > 1) list.sortBy { it.position }
        }

        val placedKeys = HashSet<ComponentKey>(partitioned.secondaryAppKeys.size)
        val survivingSecondary = ArrayList<HomeItemRecord>()
        val survivingSecondaryFolderApps = ArrayList<FolderAppRecord>()

        val sortedSavedSecondary = savedCustomItems
            .filter { it.page != homePage }
            .sortedWith(ITEM_POS_COMPARATOR)

        for (item in sortedSavedSecondary) {
            when (item.type) {
                ItemType.APP -> {
                    val key = item.key ?: continue
                    if (key !in partitioned.homeAppKeys &&
                        key in currentSecondaryKeySet &&
                        placedKeys.add(key)
                    ) {
                        survivingSecondary += item
                    }
                }
                ItemType.FOLDER -> {
                    val rawChildren = savedFolderAppsByFolder[item.id] ?: continue
                    val children = ArrayList<FolderAppRecord>(rawChildren.size)
                    for (child in rawChildren) {
                        if (child.key !in partitioned.homeAppKeys &&
                            child.key in currentSecondaryKeySet &&
                            placedKeys.add(child.key)
                        ) {
                            children += child
                        }
                    }
                    when (children.size) {
                        0 -> Unit
                        1 -> {
                            val onlyKey = children[0].key
                            survivingSecondary += HomeItemRecord(
                                id = "app_${onlyKey.storageKey}",
                                type = ItemType.APP,
                                page = item.page,
                                row = item.row,
                                col = item.col,
                                key = onlyKey,
                                sortOrder = item.sortOrder,
                            )
                        }
                        else -> {
                            survivingSecondary += item
                            children.forEachIndexed { idx, child ->
                                survivingSecondaryFolderApps += if (child.position == idx) {
                                    child
                                } else {
                                    child.copy(position = idx)
                                }
                            }
                        }
                    }
                }
            }
        }

        val occupied = HashSet<Triple<Int, Int, Int>>(blockedSlots.size + survivingSecondary.size)
        occupied.addAll(blockedSlots)
        val finalSecondary = ArrayList<HomeItemRecord>(survivingSecondary.size + partitioned.secondaryAppKeys.size)
        val misplacedSecondary = ArrayList<HomeItemRecord>()

        for (item in survivingSecondary) {
            val slot = Triple(item.page, item.row, item.col)
            if (item.page != homePage &&
                WorkspaceReconciler.isValidSlot(item.page, item.row, item.col, safeCols, safeRows) &&
                occupied.add(slot)
            ) {
                finalSecondary += item
            } else {
                misplacedSecondary += item
            }
        }

        val firstSecondaryPage = if (homePage == 0) 1 else 0
        var cursorPage = firstSecondaryPage
        var cursorRow = 0
        var cursorCol = 0

        fun nextFreeSecondarySlot(): Triple<Int, Int, Int> {
            while (true) {
                if (cursorPage == homePage) {
                    cursorPage++
                    cursorRow = 0
                    cursorCol = 0
                    continue
                }
                while (cursorRow < safeRows) {
                    while (cursorCol < safeCols) {
                        val slot = Triple(cursorPage, cursorRow, cursorCol)
                        cursorCol++
                        if (occupied.add(slot)) {
                            return slot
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

        for (item in misplacedSecondary) {
            val free = nextFreeSecondarySlot()
            finalSecondary += item.copy(page = free.first, row = free.second, col = free.third)
        }

        for (key in partitioned.secondaryAppKeys) {
            if (placedKeys.add(key)) {
                val free = nextFreeSecondarySlot()
                finalSecondary += HomeItemRecord(
                    id = "app_${key.storageKey}",
                    type = ItemType.APP,
                    page = free.first,
                    row = free.second,
                    col = free.third,
                    key = key,
                )
            }
        }

        val nextItems = (partitioned.homeItems + finalSecondary).sortedWith(ITEM_POS_COMPARATOR)
        val nextFolderApps = partitioned.homeFolderApps + survivingSecondaryFolderApps
        val changed = nextItems != currentItems.sortedWith(ITEM_POS_COMPARATOR) ||
            nextFolderApps != currentFolderApps
        return DesktopSortPlanResult(
            items = nextItems,
            folderApps = nextFolderApps,
            secondaryAppCount = partitioned.secondaryAppKeys.size,
            changed = changed,
        )
    }

    private fun partitionHomeAndSecondaryApps(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        homePage: Int,
    ): PartitionedWorkspace {
        val homeItems = ArrayList<HomeItemRecord>()
        val homeFolderIds = HashSet<String>()
        val homeAppKeys = HashSet<ComponentKey>()

        for (item in items) {
            if (item.page == homePage) {
                homeItems += item
                if (item.type == ItemType.FOLDER) {
                    homeFolderIds += item.id
                } else {
                    item.key?.let(homeAppKeys::add)
                }
            }
        }

        val homeFolderApps = ArrayList<FolderAppRecord>()
        val folderAppsByFolder = HashMap<String, ArrayList<FolderAppRecord>>()
        for (fa in folderApps) {
            if (fa.folderId in homeFolderIds) {
                homeFolderApps += fa
                homeAppKeys += fa.key
            } else {
                folderAppsByFolder.getOrPut(fa.folderId) { ArrayList(4) }.add(fa)
            }
        }
        for (list in folderAppsByFolder.values) {
            if (list.size > 1) list.sortBy { it.position }
        }

        val seenSecondary = LinkedHashSet<ComponentKey>()
        val secondaryOrderedItems = items
            .filter { it.page != homePage }
            .sortedWith(ITEM_POS_COMPARATOR)

        for (item in secondaryOrderedItems) {
            when (item.type) {
                ItemType.APP -> {
                    val key = item.key ?: continue
                    if (key !in homeAppKeys) {
                        seenSecondary += key
                    }
                }
                ItemType.FOLDER -> {
                    val children = folderAppsByFolder[item.id] ?: continue
                    for (child in children) {
                        if (child.key !in homeAppKeys) {
                            seenSecondary += child.key
                        }
                    }
                }
            }
        }

        return PartitionedWorkspace(
            homeItems = homeItems.sortedWith(ITEM_POS_COMPARATOR),
            homeFolderApps = homeFolderApps,
            homeAppKeys = homeAppKeys,
            secondaryAppKeys = seenSecondary.toList(),
        )
    }

    private fun collectFreeSlotsOnPage(
        page: Int,
        columns: Int,
        rows: Int,
        blockedSlots: Set<Triple<Int, Int, Int>>,
    ): List<Triple<Int, Int, Int>> {
        val slots = ArrayList<Triple<Int, Int, Int>>(columns * rows)
        for (r in 0 until rows) {
            for (c in 0 until columns) {
                val slot = Triple(page, r, c)
                if (slot !in blockedSlots) {
                    slots += slot
                }
            }
        }
        return slots
    }

    private fun precomputeLabelKeys(
        keys: List<ComponentKey>,
        appsByKey: Map<ComponentKey, AppEntry>,
    ): Map<ComponentKey, Pair<String, String>> {
        val map = HashMap<ComponentKey, Pair<String, String>>(keys.size)
        for (key in keys) {
            val label = appsByKey[key]?.label ?: key.packageName
            val collationKey = AppLabelComparator.collationKeyForLabel(label)
            map[key] = label to collationKey
        }
        return map
    }

    private fun compareByLabel(
        a: ComponentKey,
        b: ComponentKey,
        labelCache: Map<ComponentKey, Pair<String, String>>,
        collator: Collator,
    ): Int {
        val (labelA, keyA) = labelCache[a] ?: (a.packageName to a.packageName.lowercase(Locale.ROOT))
        val (labelB, keyB) = labelCache[b] ?: (b.packageName to b.packageName.lowercase(Locale.ROOT))
        return AppLabelComparator.compareLabels(
            aLabel = labelA,
            aKey = keyA,
            aComponentKey = a,
            bLabel = labelB,
            bKey = keyB,
            bComponentKey = b,
            collator = collator,
        )
    }
}
