package dev.decaf.launcher.core.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperCropMathTest {

    @Test
    fun `computeWindowHeight supports 36 percent auto and aspect presets with abnormal fallback`() {
        assertEquals(864, WallpaperCropMath.computeWindowHeight(1080, 2400, WindowAspectPreset.AUTO_36_PERCENT))
        assertEquals(720, WallpaperCropMath.computeWindowHeight(1080, 2400, WindowAspectPreset.RATIO_3_2))
        assertEquals(810, WallpaperCropMath.computeWindowHeight(1080, 2400, WindowAspectPreset.RATIO_4_3))

        assertEquals(360, WallpaperCropMath.computeWindowHeight(1400, 1000, WindowAspectPreset.RATIO_4_3))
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
}
