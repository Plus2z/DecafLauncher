package dev.decaf.launcher.core.blur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StackBlurEngineTest {

    @Test
    fun `computeSecondaryBlurAlpha enforces deadzone and 0 to 255 clamp`() {
        assertEquals(0, StackBlurEngine.computeSecondaryBlurAlpha(-0.2f))
        assertEquals(0, StackBlurEngine.computeSecondaryBlurAlpha(0.0f))
        assertEquals(0, StackBlurEngine.computeSecondaryBlurAlpha(0.001f))
        assertTrue(StackBlurEngine.computeSecondaryBlurAlpha(0.5f) in 127..128)
        assertEquals(255, StackBlurEngine.computeSecondaryBlurAlpha(1.0f))
        assertEquals(255, StackBlurEngine.computeSecondaryBlurAlpha(1.5f))
    }

    @Test
    fun `fixed64MaskAlphaFactor feathers across 0_36 to 0_52`() {
        assertEquals(0f, StackBlurEngine.fixed64MaskAlphaFactor(0.0f), 0.0001f)
        assertEquals(0f, StackBlurEngine.fixed64MaskAlphaFactor(0.36f), 0.0001f)
        assertEquals(0.5f, StackBlurEngine.fixed64MaskAlphaFactor(0.44f), 0.0001f)
        assertEquals(1f, StackBlurEngine.fixed64MaskAlphaFactor(0.52f), 0.0001f)
        assertEquals(1f, StackBlurEngine.fixed64MaskAlphaFactor(1.0f), 0.0001f)
    }

    @Test
    fun `blurPixelsInPlace smooths sharp impulse without alpha corruption`() {
        val w = 40
        val h = 40
        val pixels = IntArray(w * h) { 0xFF000000.toInt() }
        pixels[20 * w + 20] = 0xFFFFFFFF.toInt()

        StackBlurEngine.blurPixelsInPlace(pixels, w, h, radius = 4)

        val center = pixels[20 * w + 20]
        val neighbor = pixels[20 * w + 21]
        val centerAlpha = (center ushr 24) and 0xFF
        val centerRed = (center ushr 16) and 0xFF
        val neighborRed = (neighbor ushr 16) and 0xFF

        assertEquals(255, centerAlpha)
        assertTrue("Center impulse should diffuse below 255, got $centerRed", centerRed < 255)
        assertTrue("Neighbor should receive diffused brightness, got $neighborRed", neighborRed > 0)
    }
}
