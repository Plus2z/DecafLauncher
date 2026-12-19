package dev.decaf.launcher.core.theme

import com.materialkolor.hct.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HctColorEngineTest {

    @Test
    fun `bottom plate color respects HCT guardrails and avoids middle dead zone`() {
        val neonSeed = 0xFFFF00FF.toInt()
        val graySeed = 0xFF808080.toInt()

        for (seed in listOf(neonSeed, graySeed, HctColorEngine.DEFAULT_SEED_ARGB)) {
            val lightPlate = HctColorEngine.computeBottomPlateColor(seed, HctMood.LIGHT_PAPER)
            val lightHct = Hct.fromInt(lightPlate)
            assertTrue("Light tone expected >= 88, got ${lightHct.tone}", lightHct.tone >= 88.0)
            assertTrue("Light chroma expected <= 28, got ${lightHct.chroma}", lightHct.chroma <= 28.0)

            val darkPlate = HctColorEngine.computeBottomPlateColor(seed, HctMood.DARK_INK)
            val darkHct = Hct.fromInt(darkPlate)
            assertTrue("Dark tone expected <= 20, got ${darkHct.tone}", darkHct.tone <= 20.0)
            assertTrue("Dark chroma expected <= 26, got ${darkHct.chroma}", darkHct.chroma <= 26.0)

            val boldPlate = HctColorEngine.computeBottomPlateColor(seed, HctMood.EXPRESSIVE_BOLD)
            val boldHct = Hct.fromInt(boldPlate)
            assertFalse(
                "Bold tone should avoid dead zone (45..65), got ${boldHct.tone}",
                boldHct.tone in 45.0..65.0,
            )
        }
    }

    @Test
    fun `evaluatePixelArrayContrast detects extremely light and dark backgrounds`() {
        val pureWhitePixels = IntArray(64) { 0xFFFFFFFF.toInt() }
        val whiteResult = HctColorEngine.evaluatePixelArrayContrast(pureWhitePixels)
        assertTrue(whiteResult.isExtremelyLight)
        assertFalse(whiteResult.isExtremelyDark)
        assertFalse(whiteResult.preferLightForeground)

        val pureBlackPixels = IntArray(64) { 0xFF000000.toInt() }
        val blackResult = HctColorEngine.evaluatePixelArrayContrast(pureBlackPixels)
        assertFalse(blackResult.isExtremelyLight)
        assertTrue(blackResult.isExtremelyDark)
        assertTrue(blackResult.preferLightForeground)
    }

    @Test
    fun `wcagContrast matches expected black on white ratio`() {
        val contrast = HctColorEngine.wcagContrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        assertEquals(21.0, contrast, 0.1)
    }
}
