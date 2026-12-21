package dev.decaf.launcher.core.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperCropMathTest {

    @Test
    fun `computeWindowHeight supports 36 percent auto and aspect presets with abnormal fallback`() {
        assertEquals("视窗", WallpaperMode.EDITORIAL_WINDOW.displayName)
        assertEquals(864, WallpaperCropMath.computeWindowHeight(1080, 2400, WindowAspectPreset.AUTO_36_PERCENT))
        assertEquals(1080, WallpaperCropMath.computeWindowHeight(1080, 2400, WindowAspectPreset.RATIO_1_1))
        assertEquals(1440, WallpaperCropMath.computeWindowHeight(1440, 3120, WindowAspectPreset.RATIO_1_1))
        assertEquals(720, WallpaperCropMath.computeWindowHeight(1080, 2400, WindowAspectPreset.RATIO_3_2))
        assertEquals(810, WallpaperCropMath.computeWindowHeight(1080, 2400, WindowAspectPreset.RATIO_4_3))

        assertEquals(360, WallpaperCropMath.computeWindowHeight(1400, 1000, WindowAspectPreset.RATIO_4_3))
        assertEquals(360, WallpaperCropMath.computeWindowHeight(1400, 1000, WindowAspectPreset.RATIO_1_1))
    }

    @Test
    fun `computeCenterCropRect preserves exact aspect ratio for ultra-wide source`() {

        val rect = WallpaperCropMath.computeCenterCropRect(
            srcWidth = 3840,
            srcHeight = 1080,
            dstWidth = 1080,
            dstHeight = 864,
        )
        assertEquals(1080, rect.height)
        assertEquals(1350, rect.width)
        assertEquals((3840 - 1350) / 2, rect.left)
        assertEquals(0, rect.top)
    }

    @Test
    fun `computeInSampleSize clamps ultra-high resolution below 6144px`() {
        val sample = WallpaperCropMath.computeInSampleSize(
            outWidth = 12288,
            outHeight = 8192,
            reqWidth = 1080,
            reqHeight = 864,
            maxEdge = 6144,
        )
        assertTrue("Sample size $sample should bring width <= 6144", 12288 / sample <= 6144)
        assertTrue("Sample size must be power of two", (sample and (sample - 1)) == 0)
    }

    @Test
    fun `computeCropRect respects zoom clamping and image bounds across extreme offsets`() {
        val center = WallpaperCropMath.computeCenterCropRect(4000, 3000, 1080, 864)
        val defaultCrop = WallpaperCropMath.computeCropRect(4000, 3000, 1080, 864, 1f, 0f, 0f)
        assertEquals(center, defaultCrop)

        val zoomedTopLeft = WallpaperCropMath.computeCropRect(
            srcWidth = 4000,
            srcHeight = 3000,
            dstWidth = 1080,
            dstHeight = 864,
            zoom = 2.5f,
            offsetX = -5f,
            offsetY = -5f,
        )
        assertEquals(0, zoomedTopLeft.left)
        assertEquals(0, zoomedTopLeft.top)
        assertTrue(zoomedTopLeft.width < center.width)
        assertTrue(zoomedTopLeft.height < center.height)

        val zoomedBottomRight = WallpaperCropMath.computeCropRect(
            srcWidth = 4000,
            srcHeight = 3000,
            dstWidth = 1080,
            dstHeight = 864,
            zoom = WallpaperCropMath.MAX_CROPPER_ZOOM * 3f,
            offsetX = 5f,
            offsetY = 5f,
        )
        assertEquals(4000, zoomedBottomRight.right)
        assertEquals(3000, zoomedBottomRight.bottom)
        assertTrue(zoomedBottomRight.left >= 0)
        assertTrue(zoomedBottomRight.top >= 0)
        assertTrue(zoomedBottomRight.width >= 1)
        assertTrue(zoomedBottomRight.height >= 1)

        val nonFinite = WallpaperCropMath.computeCropRect(
            srcWidth = 2000,
            srcHeight = 1500,
            dstWidth = 1080,
            dstHeight = 864,
            zoom = Float.NaN,
            offsetX = Float.POSITIVE_INFINITY,
            offsetY = Float.NEGATIVE_INFINITY,
        )
        assertEquals(WallpaperCropMath.computeCenterCropRect(2000, 1500, 1080, 864), nonFinite)
    }

    @Test
    fun `computeCropRect stays within bounds across all WindowAspectPreset values`() {
        for (preset in WindowAspectPreset.entries) {
            val windowH = WallpaperCropMath.computeWindowHeight(1080, 2400, preset)
            for (zoom in listOf(1f, 2f, WallpaperCropMath.MAX_CROPPER_ZOOM)) {
                for (ox in listOf(-1f, 0f, 1f)) {
                    for (oy in listOf(-1f, 0f, 1f)) {
                        val rect = WallpaperCropMath.computeCropRect(
                            srcWidth = 1200,
                            srcHeight = 1800,
                            dstWidth = 1080,
                            dstHeight = windowH,
                            zoom = zoom,
                            offsetX = ox,
                            offsetY = oy,
                        )
                        assertTrue(rect.left >= 0)
                        assertTrue(rect.top >= 0)
                        assertTrue(rect.right <= 1200)
                        assertTrue(rect.bottom <= 1800)
                        assertTrue(rect.width >= 1)
                        assertTrue(rect.height >= 1)
                    }
                }
            }
        }
    }

    @Test
    fun `applyViewportGesture maps drag and pinch smoothly within normalized bounds`() {
        val zoomed = WallpaperCropMath.applyViewportGesture(
            currentZoom = 1f,
            currentOffsetX = 0f,
            currentOffsetY = 0f,
            srcWidth = 2000,
            srcHeight = 2000,
            viewportWidth = 500f,
            viewportHeight = 500f,
            panDeltaX = -100f,
            panDeltaY = 50f,
            zoomChange = 2f,
        )
        assertEquals(2f, zoomed.zoom, 0.001f)
        assertTrue(zoomed.offsetX > 0f && zoomed.offsetX <= 1f)
        assertTrue(zoomed.offsetY < 0f && zoomed.offsetY >= -1f)

        val clamped = WallpaperCropMath.applyViewportGesture(
            currentZoom = zoomed.zoom,
            currentOffsetX = zoomed.offsetX,
            currentOffsetY = zoomed.offsetY,
            srcWidth = 2000,
            srcHeight = 2000,
            viewportWidth = 500f,
            viewportHeight = 500f,
            panDeltaX = -10000f,
            panDeltaY = 10000f,
            zoomChange = 50f,
        )
        assertEquals(WallpaperCropMath.MAX_CROPPER_ZOOM, clamped.zoom, 0.001f)
        assertEquals(1f, clamped.offsetX, 0.001f)
        assertEquals(-1f, clamped.offsetY, 0.001f)
    }

    @Test
    fun `WallpaperCompositor computes consistent framed insets and target crop sizes`() {
        val metrics = CompositionMetrics(
            screenWidth = 1080,
            screenHeight = 2400,
            density = 3f,
            statusBarTopPx = 96f,
        )
        val windowH = WallpaperCropMath.computeWindowHeight(1080, 2400, WindowAspectPreset.AUTO_36_PERCENT)
        val framed = WallpaperCompositor.computeFramedWindowRect(metrics, windowH.toFloat())
        assertEquals(48f, framed.left, 0.01f)
        assertEquals(132f, framed.top, 0.01f)
        assertEquals(984f, framed.width, 0.01f)
        assertEquals(windowH - 132f, framed.height, 0.01f)
        assertEquals(84f, framed.cornerRadiusPx, 0.01f)

        val framedConfig = WallpaperConfig(
            mode = WallpaperMode.EDITORIAL_WINDOW,
            borderStyle = WindowBorderStyle.FRAMED_GALLERY,
        )
        assertEquals(984 to (windowH - 132), WallpaperCompositor.computeTargetCropSize(metrics, framedConfig))

        val edgeConfig = WallpaperConfig(
            mode = WallpaperMode.EDITORIAL_WINDOW,
            borderStyle = WindowBorderStyle.EDGE_TO_EDGE,
        )
        assertEquals(1080 to windowH, WallpaperCompositor.computeTargetCropSize(metrics, edgeConfig))
    }
}
