package dev.decaf.launcher.ui.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockPositionMathTest {

    @Test
    fun `computeClampedPlacement enforces horizontal and vertical safe bounds`() {
        val topLeft = ClockPositionMath.computeClampedPlacement(
            containerWidthPx = 1000f,
            containerHeightPx = 2000f,
            clockWidthPx = 200f,
            clockHeightPx = 100f,
            defaultXPx = 400f,
            defaultYPx = 600f,
            offsetX = -1f,
            offsetY = -1f,
            minXMarginPx = 24f,
            minTopPx = 120f,
            minBottomMarginPx = 48f,
        )
        assertEquals(24, topLeft.xPx)
        assertEquals(120, topLeft.yPx)
        assertFalse(topLeft.snappedCenterX)
        assertFalse(topLeft.snappedHorizonY)

        val bottomRight = ClockPositionMath.computeClampedPlacement(
            containerWidthPx = 1000f,
            containerHeightPx = 2000f,
            clockWidthPx = 200f,
            clockHeightPx = 100f,
            defaultXPx = 400f,
            defaultYPx = 600f,
            offsetX = 1f,
            offsetY = 1f,
            minXMarginPx = 24f,
            minTopPx = 120f,
            minBottomMarginPx = 48f,
        )
        assertEquals(776, bottomRight.xPx)
        assertEquals(1852, bottomRight.yPx)
    }

    @Test
    fun `computeClampedPlacement snaps to horizontal center and window horizon within threshold`() {
        val snapped = ClockPositionMath.computeClampedPlacement(
            containerWidthPx = 1000f,
            containerHeightPx = 2000f,
            clockWidthPx = 200f,
            clockHeightPx = 100f,
            defaultXPx = 408f,
            defaultYPx = 716f,
            offsetX = 0f,
            offsetY = 0f,
            minXMarginPx = 16f,
            minTopPx = 100f,
            minBottomMarginPx = 32f,
            snapHorizonYPx = 760f,
            snapThresholdPx = 16f,
        )
        assertEquals(400, snapped.xPx)
        assertEquals(710, snapped.yPx)
        assertTrue(snapped.snappedCenterX)
        assertTrue(snapped.snappedHorizonY)
    }

    @Test
    fun `computeClampedPlacement handles non-finite offsets and round-trips normalized values`() {
        val safe = ClockPositionMath.computeClampedPlacement(
            containerWidthPx = 1000f,
            containerHeightPx = 2000f,
            clockWidthPx = 200f,
            clockHeightPx = 100f,
            defaultXPx = 300f,
            defaultYPx = 500f,
            offsetX = Float.NaN,
            offsetY = Float.POSITIVE_INFINITY,
            minXMarginPx = 16f,
            minTopPx = 80f,
            minBottomMarginPx = 32f,
        )
        assertEquals(300, safe.xPx)
        assertEquals(500, safe.yPx)

        val (nx, ny) = ClockPositionMath.computeNormalizedOffsetFromPosition(
            finalXPx = 550f,
            finalYPx = 800f,
            defaultXPx = 300f,
            defaultYPx = 500f,
            containerWidthPx = 1000f,
            containerHeightPx = 2000f,
        )
        assertEquals(0.25f, nx, 0.001f)
        assertEquals(0.15f, ny, 0.001f)
    }
}
