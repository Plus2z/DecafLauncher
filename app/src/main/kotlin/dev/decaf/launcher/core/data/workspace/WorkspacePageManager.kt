package dev.decaf.launcher.core.data.workspace

enum class DeletePageRejection {
    LAST_REMAINING_PAGE,
    PAGE_NOT_EMPTY,
}

enum class TidyAlignment {
    BOTTOM,
    TOP,
}

data class TidyPageResult(
    val items: List<HomeItemRecord>,
    val alignment: TidyAlignment,
    val changed: Boolean,
)

data class PageMutationResult(
    val items: List<HomeItemRecord>,
    val widgets: List<WidgetBounds>,
    val defaultHomePage: Int,
    val targetActivePage: Int,
    val changed: Boolean,
)

data class DeletePageResult(
    val items: List<HomeItemRecord>,
    val widgets: List<WidgetBounds>,
    val defaultHomePage: Int,
    val targetActivePage: Int,
    val deleted: Boolean,
    val rejection: DeletePageRejection? = null,
)

object WorkspacePageManager {

    fun isPageEmpty(
        pageIndex: Int,
        items: List<HomeItemRecord>,
        widgets: List<WidgetBounds>,
    ): Boolean = items.none { it.page == pageIndex } && widgets.none { it.page == pageIndex }

    fun movePage(
        items: List<HomeItemRecord>,
        widgets: List<WidgetBounds>,
        fromPage: Int,
        toPage: Int,
        totalPages: Int,
        defaultHomePage: Int,
        columns: Int = WorkspaceReconciler.DEFAULT_COLUMNS,
        rows: Int = WorkspaceReconciler.DEFAULT_ROWS,
    ): PageMutationResult {
        val safeTotal = totalPages.coerceAtLeast(1)
        val safeDefault = defaultHomePage.coerceIn(0, safeTotal - 1)
        if (fromPage !in 0 until safeTotal || toPage !in 0 until safeTotal || fromPage == toPage) {
            return PageMutationResult(
                items = items,
                widgets = widgets,
                defaultHomePage = safeDefault,
                targetActivePage = fromPage.coerceIn(0, safeTotal - 1),
                changed = false,
            )
        }

        fun remapPage(page: Int): Int = when (page) {
            fromPage -> toPage
            toPage -> fromPage
            else -> page
        }

        val swappedWidgets = widgets.map { widget ->
            val mapped = remapPage(widget.page)
            if (mapped == widget.page) widget else widget.copy(page = mapped)
        }
        val reconciledWidgets = reconcileWidgetsForGrid(swappedWidgets, columns, rows)

        val swappedItems = items.map { item ->
            val mapped = remapPage(item.page)
            if (mapped == item.page) item else item.copy(page = mapped)
        }
        val blockedSlots = WorkspaceReconciler.occupiedWidgetSlots(reconciledWidgets, columns, rows)
        val reconciledItems = reconcileItemsForGrid(swappedItems, columns, rows, blockedSlots)

        val nextDefaultHome = remapPage(safeDefault).coerceIn(0, safeTotal - 1)
        return PageMutationResult(
            items = reconciledItems,
            widgets = reconciledWidgets,
            defaultHomePage = nextDefaultHome,
            targetActivePage = toPage,
            changed = true,
        )
    }

    fun reorderPage(
        items: List<HomeItemRecord>,
        widgets: List<WidgetBounds>,
        fromPage: Int,
        toPage: Int,
        totalPages: Int,
        defaultHomePage: Int,
        columns: Int = WorkspaceReconciler.DEFAULT_COLUMNS,
        rows: Int = WorkspaceReconciler.DEFAULT_ROWS,
        followDefaultHomePage: Boolean = false,
    ): PageMutationResult {
        val safeTotal = totalPages.coerceAtLeast(1)
        val safeDefault = defaultHomePage.coerceIn(0, safeTotal - 1)
        if (fromPage !in 0 until safeTotal || toPage !in 0 until safeTotal || fromPage == toPage) {
            return PageMutationResult(
                items = items,
                widgets = widgets,
                defaultHomePage = safeDefault,
                targetActivePage = fromPage.coerceIn(0, safeTotal - 1),
                changed = false,
            )
        }

        fun remapPage(page: Int): Int = when {
            page == fromPage -> toPage
            fromPage < toPage && page in (fromPage + 1)..toPage -> page - 1
            fromPage > toPage && page in toPage until fromPage -> page + 1
            else -> page
        }

        val shiftedWidgets = widgets.map { widget ->
            val mapped = remapPage(widget.page)
            if (mapped == widget.page) widget else widget.copy(page = mapped)
        }
        val reconciledWidgets = reconcileWidgetsForGrid(shiftedWidgets, columns, rows)

        val shiftedItems = items.map { item ->
            val mapped = remapPage(item.page)
            if (mapped == item.page) item else item.copy(page = mapped)
        }
        val blockedSlots = WorkspaceReconciler.occupiedWidgetSlots(reconciledWidgets, columns, rows)
        val reconciledItems = reconcileItemsForGrid(shiftedItems, columns, rows, blockedSlots)

        val nextDefaultHome = if (followDefaultHomePage) {
            remapPage(safeDefault).coerceIn(0, safeTotal - 1)
        } else {
            safeDefault
        }
        return PageMutationResult(
            items = reconciledItems,
            widgets = reconciledWidgets,
            defaultHomePage = nextDefaultHome,
            targetActivePage = toPage,
            changed = true,
        )
    }

    fun deleteEmptyPage(
        items: List<HomeItemRecord>,
        widgets: List<WidgetBounds>,
        pageIndex: Int,
        totalPages: Int,
        defaultHomePage: Int,
        columns: Int = WorkspaceReconciler.DEFAULT_COLUMNS,
        rows: Int = WorkspaceReconciler.DEFAULT_ROWS,
    ): DeletePageResult {
        val safeTotal = totalPages.coerceAtLeast(1)
        val safeDefault = defaultHomePage.coerceIn(0, safeTotal - 1)
        if (safeTotal <= 1) {
            return DeletePageResult(
                items = items,
                widgets = widgets,
                defaultHomePage = safeDefault,
                targetActivePage = 0,
                deleted = false,
                rejection = DeletePageRejection.LAST_REMAINING_PAGE,
            )
        }
        if (pageIndex !in 0 until safeTotal || !isPageEmpty(pageIndex, items, widgets)) {
            return DeletePageResult(
                items = items,
                widgets = widgets,
                defaultHomePage = safeDefault,
                targetActivePage = pageIndex.coerceIn(0, safeTotal - 1),
                deleted = false,
                rejection = DeletePageRejection.PAGE_NOT_EMPTY,
            )
        }

        val shiftedWidgets = widgets.map { widget ->
            if (widget.page > pageIndex) widget.copy(page = widget.page - 1) else widget
        }
        val reconciledWidgets = if (pageIndex == 0) {
            reconcileWidgetsForGrid(shiftedWidgets, columns, rows)
        } else {
            shiftedWidgets
        }

        val shiftedItems = items.map { item ->
            if (item.page > pageIndex) item.copy(page = item.page - 1) else item
        }
        val blockedSlots = WorkspaceReconciler.occupiedWidgetSlots(reconciledWidgets, columns, rows)
        val reconciledItems = if (pageIndex == 0) {
            reconcileItemsForGrid(shiftedItems, columns, rows, blockedSlots)
        } else {
            shiftedItems
        }

        val nextTotal = (safeTotal - 1).coerceAtLeast(1)
        val nextDefaultHome = when {
            safeDefault > pageIndex -> safeDefault - 1
            safeDefault == pageIndex -> safeDefault.coerceAtMost(nextTotal - 1)
            else -> safeDefault
        }.coerceIn(0, nextTotal - 1)

        return DeletePageResult(
            items = reconciledItems,
            widgets = reconciledWidgets,
            defaultHomePage = nextDefaultHome,
            targetActivePage = pageIndex.coerceAtMost(nextTotal - 1),
            deleted = true,
            rejection = null,
        )
    }

    fun tidyPage(
        items: List<HomeItemRecord>,
        pageIndex: Int,
        columns: Int = WorkspaceReconciler.DEFAULT_COLUMNS,
        rows: Int = WorkspaceReconciler.DEFAULT_ROWS,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
        alignment: TidyAlignment = TidyAlignment.TOP,
    ): List<HomeItemRecord> {
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(WorkspaceReconciler.minRowForPage(0, rows) + 1)
        val (onPage, otherPages) = items.partition { it.page == pageIndex }
        if (onPage.isEmpty()) return items

        val sortedOnPage = onPage.sortedWith(
            compareBy<HomeItemRecord>({ it.row }, { it.col }, { it.sortOrder }),
        )
        val occupied = otherPages.mapTo(HashSet(items.size + blockedSlots.size)) {
            Triple(it.page, it.row, it.col)
        }
        occupied.addAll(blockedSlots)

        val safePage = pageIndex.coerceAtLeast(0)
        val minRow = WorkspaceReconciler.minRowForPage(safePage, safeRows)
        val pageFreeSlots = ArrayList<Triple<Int, Int, Int>>(sortedOnPage.size)

        if (alignment == TidyAlignment.BOTTOM) {
            for (r in (safeRows - 1) downTo minRow) {
                for (c in 0 until safeCols) {
                    val slot = Triple(safePage, r, c)
                    if (slot !in occupied) {
                        pageFreeSlots += slot
                        if (pageFreeSlots.size == sortedOnPage.size) break
                    }
                }
                if (pageFreeSlots.size == sortedOnPage.size) break
            }
            // Restore reading order (row ASC, col ASC) so icons never scramble across toggles
            pageFreeSlots.sortWith(compareBy({ it.second }, { it.third }))
        } else {
            for (r in minRow until safeRows) {
                for (c in 0 until safeCols) {
                    val slot = Triple(safePage, r, c)
                    if (slot !in occupied) {
                        pageFreeSlots += slot
                        if (pageFreeSlots.size == sortedOnPage.size) break
                    }
                }
                if (pageFreeSlots.size == sortedOnPage.size) break
            }
        }

        val compacted = ArrayList<HomeItemRecord>(sortedOnPage.size)
        sortedOnPage.forEachIndexed { idx, item ->
            val slot = if (idx < pageFreeSlots.size) {
                pageFreeSlots[idx].also { occupied += it }
            } else {
                WorkspaceReconciler.findFirstFreeSlot(
                    occupied = occupied,
                    columns = safeCols,
                    rows = safeRows,
                    startPage = safePage,
                ).also { occupied += it }
            }
            compacted += item.copy(
                page = slot.first,
                row = slot.second,
                col = slot.third,
            )
        }

        return (otherPages + compacted).sortedWith(
            compareBy<HomeItemRecord>({ it.page }, { it.row }, { it.col }),
        )
    }

    fun tidyPageToggle(
        items: List<HomeItemRecord>,
        pageIndex: Int,
        columns: Int = WorkspaceReconciler.DEFAULT_COLUMNS,
        rows: Int = WorkspaceReconciler.DEFAULT_ROWS,
        blockedSlots: Set<Triple<Int, Int, Int>> = emptySet(),
    ): TidyPageResult {
        val bottomItems = tidyPage(
            items = items,
            pageIndex = pageIndex,
            columns = columns,
            rows = rows,
            blockedSlots = blockedSlots,
            alignment = TidyAlignment.BOTTOM,
        )
        if (bottomItems != items) {
            return TidyPageResult(
                items = bottomItems,
                alignment = TidyAlignment.BOTTOM,
                changed = true,
            )
        }
        val topItems = tidyPage(
            items = items,
            pageIndex = pageIndex,
            columns = columns,
            rows = rows,
            blockedSlots = blockedSlots,
            alignment = TidyAlignment.TOP,
        )
        if (topItems != items) {
            return TidyPageResult(
                items = topItems,
                alignment = TidyAlignment.TOP,
                changed = true,
            )
        }
        return TidyPageResult(
            items = items,
            alignment = TidyAlignment.BOTTOM,
            changed = false,
        )
    }

    private fun reconcileWidgetsForGrid(
        widgets: List<WidgetBounds>,
        columns: Int,
        rows: Int,
    ): List<WidgetBounds> {
        if (widgets.isEmpty()) return widgets
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(WorkspaceReconciler.minRowForPage(0, rows) + 1)
        val placed = ArrayList<WidgetBounds>(widgets.size)
        val ordered = widgets.sortedWith(compareBy({ it.page }, { it.row }, { it.col }, { it.appWidgetId }))
        for (widget in ordered) {
            val minRow = WorkspaceReconciler.minRowForPage(widget.page, safeRows)
            val maxSpanY = (safeRows - minRow).coerceAtLeast(1)
            val safeSpanX = widget.spanX.coerceIn(1, safeCols)
            val safeSpanY = widget.spanY.coerceIn(1, maxSpanY)
            val candidate = widget.copy(
                spanX = safeSpanX,
                spanY = safeSpanY,
            )
            val resolved = if (
                WorkspaceReconciler.canPlaceWidget(
                    candidate = candidate,
                    columns = safeCols,
                    rows = safeRows,
                    existingWidgets = placed,
                )
            ) {
                candidate
            } else {
                val clamped = candidate.clampedToGrid(safeCols, safeRows)
                if (
                    WorkspaceReconciler.canPlaceWidget(
                        candidate = clamped,
                        columns = safeCols,
                        rows = safeRows,
                        existingWidgets = placed,
                    )
                ) {
                    clamped
                } else {
                    val best = WorkspaceReconciler.findBestWidgetPlacement(
                        preferredPage = widget.page.coerceAtLeast(0),
                        rows = safeRows,
                        columns = safeCols,
                        spanX = safeSpanX,
                        spanY = safeSpanY,
                        existingWidgets = placed,
                        occupiedByApps = emptySet(),
                    )
                    candidate.copy(
                        page = best.first,
                        row = best.second,
                        col = best.third,
                    )
                }
            }
            placed += resolved
        }
        return placed
    }

    private fun reconcileItemsForGrid(
        items: List<HomeItemRecord>,
        columns: Int,
        rows: Int,
        blockedSlots: Set<Triple<Int, Int, Int>>,
    ): List<HomeItemRecord> {
        if (items.isEmpty()) return items
        val safeCols = columns.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(WorkspaceReconciler.minRowForPage(0, rows) + 1)
        val occupied = HashSet<Triple<Int, Int, Int>>(items.size + blockedSlots.size)
        occupied.addAll(blockedSlots)
        val validPlaced = ArrayList<HomeItemRecord>(items.size)
        val misplaced = ArrayList<HomeItemRecord>()

        val sorted = items.sortedWith(compareBy({ it.page }, { it.row }, { it.col }, { it.sortOrder }))
        for (item in sorted) {
            val slot = Triple(item.page, item.row, item.col)
            if (WorkspaceReconciler.isValidSlot(item.page, item.row, item.col, safeCols, safeRows) &&
                occupied.add(slot)
            ) {
                validPlaced += item
            } else {
                misplaced += item
            }
        }

        for (item in misplaced) {
            val free = WorkspaceReconciler.findFirstFreeSlot(
                occupied = occupied,
                columns = safeCols,
                rows = safeRows,
                startPage = item.page.coerceAtLeast(0),
            )
            occupied += free
            validPlaced += item.copy(page = free.first, row = free.second, col = free.third)
        }

        return validPlaced.sortedWith(compareBy({ it.page }, { it.row }, { it.col }))
    }
}
