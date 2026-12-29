package dev.decaf.launcher.core.data.workspace

import dev.decaf.launcher.core.data.apps.ComponentKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspacePageManagerTest {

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

    @Test
    fun `movePage swaps items and widgets together and updates defaultHomePage`() {
        val items = listOf(
            appItem("p1_app", page = 1, row = 0, col = 0),
            appItem("p2_app", page = 2, row = 1, col = 1),
        )
        val widgets = listOf(
            WidgetBounds(appWidgetId = 10, page = 1, row = 2, col = 0, spanX = 2, spanY = 1),
            WidgetBounds(appWidgetId = 20, page = 2, row = 3, col = 1, spanX = 1, spanY = 1),
        )

        val res = WorkspacePageManager.movePage(
            items = items,
            widgets = widgets,
            fromPage = 1,
            toPage = 2,
            totalPages = 3,
            defaultHomePage = 1,
            columns = 3,
            rows = 5,
        )

        assertTrue(res.changed)
        assertEquals(2, res.targetActivePage)
        assertEquals(2, res.defaultHomePage)
        assertEquals(2, res.items.first { it.key == key("p1_app") }.page)
        assertEquals(1, res.items.first { it.key == key("p2_app") }.page)
        assertEquals(2, res.widgets.first { it.appWidgetId == 10 }.page)
        assertEquals(1, res.widgets.first { it.appWidgetId == 20 }.page)
    }

    @Test
    fun `movePage into page zero reconciles items and widgets colliding with clock rows`() {
        val items = listOf(
            appItem("top_app", page = 1, row = 0, col = 0),
            appItem("low_app", page = 1, row = 2, col = 0),
        )
        val widgets = listOf(
            WidgetBounds(appWidgetId = 99, page = 1, row = 0, col = 1, spanX = 2, spanY = 2),
        )

        val res = WorkspacePageManager.movePage(
            items = items,
            widgets = widgets,
            fromPage = 1,
            toPage = 0,
            totalPages = 2,
            defaultHomePage = 0,
            columns = 3,
            rows = 5,
        )

        assertTrue(res.changed)
        assertEquals(0, res.targetActivePage)
        assertEquals(1, res.defaultHomePage)

        val movedWidget = res.widgets.single()
        assertEquals(0, movedWidget.page)
        assertTrue(movedWidget.row >= WorkspaceReconciler.PAGE_ZERO_START_ROW)

        val blocked = WorkspaceReconciler.occupiedWidgetSlots(res.widgets, columns = 3, rows = 5)
        for (item in res.items) {
            if (item.page == 0) {
                assertTrue(item.row >= WorkspaceReconciler.PAGE_ZERO_START_ROW)
            }
            assertFalse(Triple(item.page, item.row, item.col) in blocked)
        }
    }

    @Test
    fun `reorderPage shifts pages left when moving a page to the right`() {
        val items = listOf(
            appItem("p0", page = 0, row = 2, col = 0),
            appItem("p1", page = 1, row = 0, col = 0),
            appItem("p2", page = 2, row = 0, col = 0),
            appItem("p3", page = 3, row = 0, col = 0),
        )
        val widgets = listOf(
            WidgetBounds(appWidgetId = 1, page = 0, row = 3, col = 0, spanX = 2, spanY = 1),
            WidgetBounds(appWidgetId = 2, page = 1, row = 2, col = 0, spanX = 1, spanY = 1),
            WidgetBounds(appWidgetId = 3, page = 2, row = 2, col = 0, spanX = 1, spanY = 1),
            WidgetBounds(appWidgetId = 4, page = 3, row = 2, col = 0, spanX = 1, spanY = 1),
        )

        val res = WorkspacePageManager.reorderPage(
            items = items,
            widgets = widgets,
            fromPage = 0,
            toPage = 2,
            totalPages = 4,
            defaultHomePage = 0,
            columns = 3,
            rows = 5,
            followDefaultHomePage = false,
        )

        assertTrue(res.changed)
        assertEquals(2, res.targetActivePage)
        assertEquals(0, res.defaultHomePage)
        // [0, 1, 2, 3] -> [1, 2, 0, 3]
        assertEquals(2, res.items.first { it.key == key("p0") }.page)
        assertEquals(0, res.items.first { it.key == key("p1") }.page)
        assertEquals(1, res.items.first { it.key == key("p2") }.page)
        assertEquals(3, res.items.first { it.key == key("p3") }.page)
        assertEquals(2, res.widgets.first { it.appWidgetId == 1 }.page)
        assertEquals(0, res.widgets.first { it.appWidgetId == 2 }.page)
        assertEquals(1, res.widgets.first { it.appWidgetId == 3 }.page)
        assertEquals(3, res.widgets.first { it.appWidgetId == 4 }.page)
    }

    @Test
    fun `reorderPage shifts pages right when moving a page to the left`() {
        val items = listOf(
            appItem("p0", page = 0, row = 2, col = 0),
            appItem("p1", page = 1, row = 0, col = 0),
            appItem("p2", page = 2, row = 0, col = 0),
            appItem("p3", page = 3, row = 0, col = 0),
        )
        val widgets = listOf(
            WidgetBounds(appWidgetId = 1, page = 1, row = 1, col = 0, spanX = 1, spanY = 1),
            WidgetBounds(appWidgetId = 2, page = 3, row = 2, col = 1, spanX = 1, spanY = 1),
        )

        val res = WorkspacePageManager.reorderPage(
            items = items,
            widgets = widgets,
            fromPage = 3,
            toPage = 1,
            totalPages = 4,
            defaultHomePage = 0,
            columns = 3,
            rows = 5,
            followDefaultHomePage = false,
        )

        assertTrue(res.changed)
        assertEquals(1, res.targetActivePage)
        assertEquals(0, res.defaultHomePage)
        // [0, 1, 2, 3] -> [0, 3, 1, 2]
        assertEquals(0, res.items.first { it.key == key("p0") }.page)
        assertEquals(2, res.items.first { it.key == key("p1") }.page)
        assertEquals(3, res.items.first { it.key == key("p2") }.page)
        assertEquals(1, res.items.first { it.key == key("p3") }.page)
        assertEquals(2, res.widgets.first { it.appWidgetId == 1 }.page)
        assertEquals(1, res.widgets.first { it.appWidgetId == 2 }.page)
    }

    @Test
    fun `reorderPage into page zero reconciles clock rows and respects followDefaultHomePage`() {
        val items = listOf(
            appItem("p0_app", page = 0, row = 2, col = 0),
            appItem("p2_top", page = 2, row = 0, col = 0),
        )
        val widgets = listOf(
            WidgetBounds(appWidgetId = 55, page = 2, row = 0, col = 1, spanX = 2, spanY = 2),
        )

        val anchored = WorkspacePageManager.reorderPage(
            items = items,
            widgets = widgets,
            fromPage = 2,
            toPage = 0,
            totalPages = 3,
            defaultHomePage = 0,
            columns = 3,
            rows = 5,
            followDefaultHomePage = false,
        )
        assertTrue(anchored.changed)
        assertEquals(0, anchored.defaultHomePage)
        assertEquals(0, anchored.widgets.single().page)
        assertTrue(anchored.widgets.single().row >= WorkspaceReconciler.PAGE_ZERO_START_ROW)
        val blocked = WorkspaceReconciler.occupiedWidgetSlots(anchored.widgets, columns = 3, rows = 5)
        for (item in anchored.items) {
            if (item.page == 0) {
                assertTrue(item.row >= WorkspaceReconciler.PAGE_ZERO_START_ROW)
            }
            assertFalse(Triple(item.page, item.row, item.col) in blocked)
        }

        val following = WorkspacePageManager.reorderPage(
            items = items,
            widgets = widgets,
            fromPage = 2,
            toPage = 0,
            totalPages = 3,
            defaultHomePage = 0,
            columns = 3,
            rows = 5,
            followDefaultHomePage = true,
        )
        assertTrue(following.changed)
        assertEquals(1, following.defaultHomePage)
    }

    @Test
    fun `reorderPage is a no-op for same page, out of bounds, or single page`() {
        val items = listOf(appItem("only", page = 0, row = 2, col = 0))

        val samePage = WorkspacePageManager.reorderPage(
            items = items,
            widgets = emptyList(),
            fromPage = 1,
            toPage = 1,
            totalPages = 3,
            defaultHomePage = 0,
        )
        assertFalse(samePage.changed)
        assertEquals(1, samePage.targetActivePage)

        val outOfBounds = WorkspacePageManager.reorderPage(
            items = items,
            widgets = emptyList(),
            fromPage = 0,
            toPage = 4,
            totalPages = 2,
            defaultHomePage = 0,
        )
        assertFalse(outOfBounds.changed)

        val singlePage = WorkspacePageManager.reorderPage(
            items = items,
            widgets = emptyList(),
            fromPage = 0,
            toPage = 0,
            totalPages = 1,
            defaultHomePage = 0,
        )
        assertFalse(singlePage.changed)
        assertEquals(0, singlePage.targetActivePage)
    }

    @Test
    fun `deleteEmptyPage removes empty page, shifts higher items and widgets down, and updates defaultHomePage`() {
        val items = listOf(
            appItem("p0_app", page = 0, row = 2, col = 0),
            appItem("p2_app", page = 2, row = 0, col = 1),
        )
        val widgets = listOf(
            WidgetBounds(appWidgetId = 7, page = 2, row = 2, col = 0, spanX = 2, spanY = 1),
        )

        val res = WorkspacePageManager.deleteEmptyPage(
            items = items,
            widgets = widgets,
            pageIndex = 1,
            totalPages = 3,
            defaultHomePage = 2,
            columns = 3,
            rows = 5,
        )

        assertTrue(res.deleted)
        assertNull(res.rejection)
        assertEquals(1, res.defaultHomePage)
        assertEquals(1, res.targetActivePage)
        assertEquals(0, res.items.first { it.key == key("p0_app") }.page)
        assertEquals(1, res.items.first { it.key == key("p2_app") }.page)
        assertEquals(1, res.widgets.single().page)
    }

    @Test
    fun `deleteEmptyPage on page zero reconciles shifted page one items and widgets out of clock rows`() {
        val items = listOf(
            appItem("p1_top", page = 1, row = 0, col = 0),
        )
        val widgets = listOf(
            WidgetBounds(appWidgetId = 8, page = 1, row = 0, col = 1, spanX = 2, spanY = 1),
        )

        val res = WorkspacePageManager.deleteEmptyPage(
            items = items,
            widgets = widgets,
            pageIndex = 0,
            totalPages = 2,
            defaultHomePage = 1,
            columns = 3,
            rows = 5,
        )

        assertTrue(res.deleted)
        assertEquals(0, res.defaultHomePage)
        assertEquals(0, res.widgets.single().page)
        assertTrue(res.widgets.single().row >= WorkspaceReconciler.PAGE_ZERO_START_ROW)
        assertEquals(0, res.items.single().page)
        assertTrue(res.items.single().row >= WorkspaceReconciler.PAGE_ZERO_START_ROW)
    }

    @Test
    fun `deleteEmptyPage rejects non-empty pages and last remaining page`() {
        val appOnPage0 = listOf(appItem("only", page = 0, row = 2, col = 0))
        val widgetOnPage1 = listOf(
            WidgetBounds(appWidgetId = 5, page = 1, row = 1, col = 0, spanX = 1, spanY = 1),
        )

        val rejectLast = WorkspacePageManager.deleteEmptyPage(
            items = emptyList(),
            widgets = emptyList(),
            pageIndex = 0,
            totalPages = 1,
            defaultHomePage = 0,
        )
        assertFalse(rejectLast.deleted)
        assertEquals(DeletePageRejection.LAST_REMAINING_PAGE, rejectLast.rejection)

        val rejectApp = WorkspacePageManager.deleteEmptyPage(
            items = appOnPage0,
            widgets = emptyList(),
            pageIndex = 0,
            totalPages = 2,
            defaultHomePage = 0,
        )
        assertFalse(rejectApp.deleted)
        assertEquals(DeletePageRejection.PAGE_NOT_EMPTY, rejectApp.rejection)

        val rejectWidget = WorkspacePageManager.deleteEmptyPage(
            items = emptyList(),
            widgets = widgetOnPage1,
            pageIndex = 1,
            totalPages = 2,
            defaultHomePage = 0,
        )
        assertFalse(rejectWidget.deleted)
        assertEquals(DeletePageRejection.PAGE_NOT_EMPTY, rejectWidget.rejection)
    }

    @Test
    fun `tidyPage compacts empty grid gaps while respecting page zero clock rows and widget blockedSlots`() {
        val blocked = setOf(Triple(0, 2, 1))
        val items = listOf(
            appItem("a", page = 0, row = 2, col = 2),
            appItem("b", page = 0, row = 4, col = 0),
            appItem("c", page = 0, row = 4, col = 2),
            appItem("other_page", page = 1, row = 3, col = 2),
        )

        val tidied = WorkspacePageManager.tidyPage(
            items = items,
            pageIndex = 0,
            columns = 3,
            rows = 5,
            blockedSlots = blocked,
        )

        val a = tidied.first { it.key == key("a") }
        val b = tidied.first { it.key == key("b") }
        val c = tidied.first { it.key == key("c") }
        val other = tidied.first { it.key == key("other_page") }

        assertEquals(Triple(0, 2, 0), Triple(a.page, a.row, a.col))
        assertEquals(Triple(0, 2, 2), Triple(b.page, b.row, b.col))
        assertEquals(Triple(0, 3, 0), Triple(c.page, c.row, c.col))
        assertEquals(Triple(1, 3, 2), Triple(other.page, other.row, other.col))
        assertTrue(tidied.none { Triple(it.page, it.row, it.col) in blocked })
    }

    @Test
    fun `tidyPage BOTTOM packs icons to bottom rows with left-aligned partial upper row and preserves order`() {
        val items = listOf(
            appItem("a", page = 0, row = 2, col = 0),
            appItem("b", page = 0, row = 2, col = 2),
            appItem("c", page = 0, row = 3, col = 0),
            appItem("d", page = 0, row = 3, col = 1),
        )

        val tidied = WorkspacePageManager.tidyPage(
            items = items,
            pageIndex = 0,
            columns = 3,
            rows = 5,
            alignment = TidyAlignment.BOTTOM,
        )

        val a = tidied.first { it.key == key("a") }
        val b = tidied.first { it.key == key("b") }
        val c = tidied.first { it.key == key("c") }
        val d = tidied.first { it.key == key("d") }

        assertEquals(Triple(0, 3, 0), Triple(a.page, a.row, a.col))
        assertEquals(Triple(0, 4, 0), Triple(b.page, b.row, b.col))
        assertEquals(Triple(0, 4, 1), Triple(c.page, c.row, c.col))
        assertEquals(Triple(0, 4, 2), Triple(d.page, d.row, d.col))
    }

    @Test
    fun `tidyPage BOTTOM respects page zero clock rows and widget blockedSlots`() {
        val blocked = setOf(Triple(0, 4, 1))
        val items = listOf(
            appItem("a", page = 0, row = 2, col = 0),
            appItem("b", page = 0, row = 2, col = 1),
            appItem("c", page = 0, row = 2, col = 2),
        )

        val tidied = WorkspacePageManager.tidyPage(
            items = items,
            pageIndex = 0,
            columns = 3,
            rows = 5,
            blockedSlots = blocked,
            alignment = TidyAlignment.BOTTOM,
        )

        val a = tidied.first { it.key == key("a") }
        val b = tidied.first { it.key == key("b") }
        val c = tidied.first { it.key == key("c") }

        assertEquals(Triple(0, 3, 0), Triple(a.page, a.row, a.col))
        assertEquals(Triple(0, 4, 0), Triple(b.page, b.row, b.col))
        assertEquals(Triple(0, 4, 2), Triple(c.page, c.row, c.col))
        assertTrue(tidied.none { Triple(it.page, it.row, it.col) in blocked })
    }

    @Test
    fun `tidyPageToggle defaults to BOTTOM, then toggles TOP and back while preserving reading order`() {
        val initial = listOf(
            appItem("a", page = 1, row = 0, col = 0),
            appItem("b", page = 1, row = 1, col = 2),
            appItem("c", page = 1, row = 2, col = 1),
            appItem("d", page = 1, row = 3, col = 0),
        )

        val first = WorkspacePageManager.tidyPageToggle(
            items = initial,
            pageIndex = 1,
            columns = 3,
            rows = 5,
        )
        assertTrue(first.changed)
        assertEquals(TidyAlignment.BOTTOM, first.alignment)
        assertEquals(
            listOf(key("a"), key("b"), key("c"), key("d")),
            first.items.map { it.key },
        )
        assertEquals(3, first.items.first { it.key == key("a") }.row)
        assertEquals(4, first.items.first { it.key == key("d") }.row)

        val second = WorkspacePageManager.tidyPageToggle(
            items = first.items,
            pageIndex = 1,
            columns = 3,
            rows = 5,
        )
        assertTrue(second.changed)
        assertEquals(TidyAlignment.TOP, second.alignment)
        assertEquals(
            listOf(key("a"), key("b"), key("c"), key("d")),
            second.items.map { it.key },
        )
        assertEquals(0, second.items.first { it.key == key("a") }.row)
        assertEquals(1, second.items.first { it.key == key("d") }.row)

        val third = WorkspacePageManager.tidyPageToggle(
            items = second.items,
            pageIndex = 1,
            columns = 3,
            rows = 5,
        )
        assertTrue(third.changed)
        assertEquals(TidyAlignment.BOTTOM, third.alignment)
        assertEquals(first.items, third.items)
    }

    @Test
    fun `tidyPageToggle returns unchanged when page is empty or completely full`() {
        val emptyRes = WorkspacePageManager.tidyPageToggle(
            items = emptyList(),
            pageIndex = 0,
            columns = 3,
            rows = 5,
        )
        assertFalse(emptyRes.changed)

        val fullPage = buildList {
            var idx = 0
            for (r in 2 until 5) {
                for (c in 0 until 3) {
                    add(appItem("app_$idx", page = 0, row = r, col = c))
                    idx++
                }
            }
        }
        val fullRes = WorkspacePageManager.tidyPageToggle(
            items = fullPage,
            pageIndex = 0,
            columns = 3,
            rows = 5,
        )
        assertFalse(fullRes.changed)
    }
}
