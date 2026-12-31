package dev.decaf.launcher.ui.workspace

import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.workspace.HomeItemRecord
import dev.decaf.launcher.core.data.workspace.ItemType
import dev.decaf.launcher.core.data.workspace.WorkspacePageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverviewPageReorderTest {

    @Test
    fun `startSession rejects single page and out of range origin and builds identity order otherwise`() {
        assertNull(OverviewPageReorderMath.startSession(originPage = 0, pageCount = 1, pointerX = 500f))
        assertNull(OverviewPageReorderMath.startSession(originPage = -1, pageCount = 3, pointerX = 500f))
        assertNull(OverviewPageReorderMath.startSession(originPage = 3, pageCount = 3, pointerX = 500f))

        val session = OverviewPageReorderMath.startSession(
            originPage = 1,
            pageCount = 4,
            pointerX = 540f,
            nowMs = 1000L,
        )
        assertNotNull(session)
        assertEquals(1, session!!.originPage)
        assertEquals(1, session.currentSlot)
        assertEquals(listOf(0, 1, 2, 3), session.pageOrder)
        assertTrue(session.canMoveLeft)
        assertTrue(session.canMoveRight)
        assertFalse(session.hasMoved)
        assertEquals(1000L, session.lastSwapTimestampMs)
    }

    @Test
    fun `classifyOverviewTap maps center, left peek, right peek, and outside chrome correctly`() {
        val w = 1000f
        val h = 2000f
        // Center bounds at 0.60 scale: x in [200, 800], y in [400, 1600]
        assertEquals(
            OverviewTapTarget.CENTER_CARD,
            OverviewPageReorderMath.classifyOverviewTap(x = 500f, y = 1000f, viewportWidthPx = w, viewportHeightPx = h),
        )
        assertEquals(
            OverviewTapTarget.LEFT_PEEK_CARD,
            OverviewPageReorderMath.classifyOverviewTap(x = 120f, y = 1000f, viewportWidthPx = w, viewportHeightPx = h),
        )
        assertEquals(
            OverviewTapTarget.RIGHT_PEEK_CARD,
            OverviewPageReorderMath.classifyOverviewTap(x = 880f, y = 1000f, viewportWidthPx = w, viewportHeightPx = h),
        )
        assertEquals(
            OverviewTapTarget.OUTSIDE,
            OverviewPageReorderMath.classifyOverviewTap(x = 500f, y = 200f, viewportWidthPx = w, viewportHeightPx = h),
        )
        assertEquals(
            OverviewTapTarget.OUTSIDE,
            OverviewPageReorderMath.classifyOverviewTap(x = 500f, y = 1800f, viewportWidthPx = w, viewportHeightPx = h),
        )
        assertEquals(
            OverviewTapTarget.OUTSIDE,
            OverviewPageReorderMath.classifyOverviewTap(x = Float.NaN, y = 1000f, viewportWidthPx = w, viewportHeightPx = h),
        )
    }

    @Test
    fun `computeNeighborPullTranslationX is zero in normal mode and keeps constant gap across overview scroll`() {
        val width = 1000f
        val scale = 0.60f
        val gap = 48f
        val stride = OverviewPageReorderMath.computeOverviewSlotStridePx(width, scale, gap)
        assertEquals(648f, stride, 0.001f)

        assertEquals(
            0f,
            OverviewPageReorderMath.computeNeighborPullTranslationX(
                relativePage = 1f,
                viewportWidthPx = width,
                cardScale = scale,
                cardGapPx = gap,
                overviewProgress = 0f,
            ),
            0.001f,
        )

        // At rest (relative 0 and +1): right edge of card 0 = 800, left edge of card 1 = 1200 - 352 = 848 (gap = 48)
        val pull0 = OverviewPageReorderMath.computeNeighborPullTranslationX(0f, width, scale, gap, 1f)
        val pull1 = OverviewPageReorderMath.computeNeighborPullTranslationX(1f, width, scale, gap, 1f)
        val card0Right = 500f + 300f + pull0
        val card1Left = 1500f - 300f + pull1
        assertEquals(gap, card1Left - card0Right, 0.001f)

        // At mid-scroll (offsetFraction = 0.5f): relative -0.5 and +0.5
        val pullLeft = OverviewPageReorderMath.computeNeighborPullTranslationX(-0.5f, width, scale, gap, 1f)
        val pullRight = OverviewPageReorderMath.computeNeighborPullTranslationX(0.5f, width, scale, gap, 1f)
        val mid0Right = 0f + 300f + pullLeft
        val mid1Left = 1000f - 300f + pullRight
        assertEquals(gap, mid1Left - mid0Right, 0.001f)
    }

    @Test
    fun `computeNonDraggedSwapSlideX applies exact 2x displaced and 1x background multipliers`() {
        val stride = 648f
        assertEquals(
            0f,
            OverviewPageReorderMath.computeNonDraggedSwapSlideX(
                slotIndex = 0,
                lastDisplacedSlot = 1,
                lastSwapDirection = -1,
                slotStridePx = stride,
                slideProgress = 0f,
            ),
            0.001f,
        )
        assertEquals(
            -2f * stride,
            OverviewPageReorderMath.computeNonDraggedSwapSlideX(
                slotIndex = 1,
                lastDisplacedSlot = 1,
                lastSwapDirection = -1,
                slotStridePx = stride,
                slideProgress = 1f,
            ),
            0.001f,
        )
        assertEquals(
            -stride * 0.5f,
            OverviewPageReorderMath.computeNonDraggedSwapSlideX(
                slotIndex = 2,
                lastDisplacedSlot = 1,
                lastSwapDirection = -1,
                slotStridePx = stride,
                slideProgress = 0.5f,
            ),
            0.001f,
        )
        assertEquals(
            2f * stride,
            OverviewPageReorderMath.computeNonDraggedSwapSlideX(
                slotIndex = 1,
                lastDisplacedSlot = 1,
                lastSwapDirection = 1,
                slotStridePx = stride,
                slideProgress = 1f,
            ),
            0.001f,
        )
    }

    @Test
    fun `computeVisualDragOffset tracks 1 to 1 within limit, softens beyond, and rubber-bands at bounds`() {
        val w = 1000f
        assertEquals(
            150f,
            OverviewPageReorderMath.computeVisualDragOffset(150f, canMoveLeft = true, canMoveRight = true, w),
            0.001f,
        )
        assertEquals(
            -150f,
            OverviewPageReorderMath.computeVisualDragOffset(-150f, canMoveLeft = true, canMoveRight = true, w),
            0.001f,
        )
        // Beyond linear limit (280f): damped and capped at 360f
        val damped = OverviewPageReorderMath.computeVisualDragOffset(380f, canMoveLeft = true, canMoveRight = true, w)
        assertEquals(315f, damped, 0.001f)
        val capped = OverviewPageReorderMath.computeVisualDragOffset(900f, canMoveLeft = true, canMoveRight = true, w)
        assertEquals(360f, capped, 0.001f)

        // Rubber-band walls
        val leftWall = OverviewPageReorderMath.computeVisualDragOffset(-100f, canMoveLeft = false, canMoveRight = true, w)
        assertEquals(-22f, leftWall, 0.001f)
        val leftWallCap = OverviewPageReorderMath.computeVisualDragOffset(-1000f, canMoveLeft = false, canMoveRight = true, w)
        assertEquals(-90f, leftWallCap, 0.001f)
        val rightWallCap = OverviewPageReorderMath.computeVisualDragOffset(1000f, canMoveLeft = true, canMoveRight = false, w)
        assertEquals(90f, rightWallCap, 0.001f)
    }

    @Test
    fun `computeEdgeDirection detects left edge, neutral center, and right edge`() {
        val w = 1000f
        assertEquals(-1, OverviewPageReorderMath.computeEdgeDirection(180f, w))
        assertEquals(-1, OverviewPageReorderMath.computeEdgeDirection(20f, w))
        assertEquals(0, OverviewPageReorderMath.computeEdgeDirection(500f, w))
        assertEquals(1, OverviewPageReorderMath.computeEdgeDirection(820f, w))
        assertEquals(1, OverviewPageReorderMath.computeEdgeDirection(990f, w))
        assertEquals(0, OverviewPageReorderMath.computeEdgeDirection(500f, 0f))
    }

    @Test
    fun `updatePointer handles threshold crossing, cooldown guard, return to origin, and boundary clamps`() {
        val w = 1000f
        var session = OverviewPageReorderMath.startSession(originPage = 1, pageCount = 3, pointerX = 500f, nowMs = 0L)!!

        // Below threshold -> no swap
        val (s1, didSwap1) = OverviewPageReorderMath.updatePointer(session, pointerX = 350f, viewportWidthPx = w, nowMs = 200L)
        assertFalse(didSwap1)
        assertEquals(1, s1.currentSlot)

        // Crosses left threshold (-200px) -> swaps 1 -> 0
        val (s2, didSwap2) = OverviewPageReorderMath.updatePointer(s1, pointerX = 290f, viewportWidthPx = w, nowMs = 220L)
        assertTrue(didSwap2)
        assertEquals(0, s2.currentSlot)
        assertEquals(listOf(1, 0, 2), s2.pageOrder)
        assertEquals(-1, s2.lastSwapDirection)
        assertEquals(1, s2.lastDisplacedSlot)
        assertEquals(1, s2.swapGeneration)
        assertTrue(s2.hasMoved)

        // Attempt another swap left at boundary 0 -> blocked
        val (s3, didSwap3) = OverviewPageReorderMath.updatePointer(s2, pointerX = 50f, viewportWidthPx = w, nowMs = 500L)
        assertFalse(didSwap3)
        assertEquals(0, s3.currentSlot)

        // Dragging right inside cooldown -> ignored
        val (s4, didSwap4) = OverviewPageReorderMath.updatePointer(s3, pointerX = 400f, viewportWidthPx = w, nowMs = 300L)
        assertFalse(didSwap4)
        assertEquals(0, s4.currentSlot)

        // Dragging right after cooldown -> swaps 0 -> 1 (back to origin!)
        val (s5, didSwap5) = OverviewPageReorderMath.updatePointer(s4, pointerX = 500f, viewportWidthPx = w, nowMs = 500L)
        assertTrue(didSwap5)
        assertEquals(1, s5.currentSlot)
        assertEquals(listOf(0, 1, 2), s5.pageOrder)
        assertFalse(s5.hasMoved)
    }

    @Test
    fun `sequence of adjacent stepSwap moves matches WorkspacePageManager reorderPage permutation`() {
        val pageCount = 5
        val cases = listOf(0 to 3, 4 to 1, 1 to 4, 2 to 0, 3 to 2)
        for ((origin, target) in cases) {
            var session = OverviewPageReorderMath.startSession(origin, pageCount, pointerX = 500f, nowMs = 0L)!!
            val dir = if (target > origin) 1 else -1
            var t = 100L
            while (session.currentSlot != target) {
                session = OverviewPageReorderMath.stepSwap(session, dir, viewportWidthPx = 1000f, nowMs = t)!!
                t += 200L
            }

            val items = List(pageCount) { page ->
                val k = ComponentKey("pkg.p$page", "pkg.p$page.Main", 0L)
                HomeItemRecord(
                    id = "app_$page",
                    type = ItemType.APP,
                    page = page,
                    row = 3,
                    col = 0,
                    key = k,
                )
            }
            val res = WorkspacePageManager.reorderPage(
                items = items,
                widgets = emptyList(),
                fromPage = origin,
                toPage = target,
                totalPages = pageCount,
                defaultHomePage = 0,
                columns = 3,
                rows = 5,
            )

            // Verify every slot index holds the exact same original page in both session.pageOrder and reorderPage result
            for (slot in 0 until pageCount) {
                val expectedOriginalPage = session.pageOrder[slot]
                val actualItem = res.items.first { it.page == slot }
                assertEquals("origin=$origin target=$target slot=$slot", "app_$expectedOriginalPage", actualItem.id)
            }
        }
    }
}
