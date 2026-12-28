package dev.decaf.launcher.core.data.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IconColorAnalyzerTest {

    private fun solidPixels(argb: Int, size: Int = 36): IntArray =
        IntArray(size * size) { argb }

    private fun adaptiveWhiteWithCenteredRect(
        foregroundArgb: Int,
        fgFraction: Float,
        size: Int = 36,
    ): IntArray {
        val pixels = IntArray(size * size) { 0xFFFFFFFF.toInt() }
        val margin = ((1f - fgFraction) * size / 2f).toInt()
        for (y in margin until (size - margin)) {
            for (x in margin until (size - margin)) {
                pixels[y * size + x] = foregroundArgb
            }
        }
        return pixels
    }

    private fun darkBgWithAccentBorder(
        bgArgb: Int,
        accentArgb: Int,
        size: Int = 36,
    ): IntArray {
        val pixels = IntArray(size * size) { bgArgb }
        // Small thin accent stripe near center (low total coverage ~6%)
        val stripeY = size / 2
        for (x in 12 until 24) {
            pixels[stripeY * size + x] = accentArgb
            pixels[(stripeY + 1) * size + x] = accentArgb
        }
        return pixels
    }

    @Test
    fun `solid representative palette colors classify into expected 8 groups`() {
        val cases = listOf(
            0xFFE60026.toInt() to IconColorGroup.RED,
            0xFFFB7299.toInt() to IconColorGroup.RED,
            0xFFFF5000.toInt() to IconColorGroup.ORANGE,
            0xFFFFD000.toInt() to IconColorGroup.YELLOW,
            0xFF07C160.toInt() to IconColorGroup.GREEN,
            0xFF1677FF.toInt() to IconColorGroup.BLUE,
            0xFF9146FF.toInt() to IconColorGroup.PURPLE,
            0xFFFFFFFF.toInt() to IconColorGroup.LIGHT_NEUTRAL,
            0xFFD8D8D8.toInt() to IconColorGroup.LIGHT_NEUTRAL,
            0xFF404040.toInt() to IconColorGroup.DARK_NEUTRAL,
            0xFF111111.toInt() to IconColorGroup.DARK_NEUTRAL,
        )

        for ((argb, expectedGroup) in cases) {
            val sig = IconColorAnalyzer.analyzePixels(solidPixels(argb), 36, 36)
            assertEquals(
                "Color 0x${argb.toUInt().toString(16)} expected $expectedGroup but got ${sig.group} (hue=${sig.primaryHue}, sat=${sig.saturation}, tone=${sig.tone})",
                expectedGroup,
                sig.group,
            )
        }
    }

    @Test
    fun `white adaptive icon with centered colored mark stays chromatic`() {
        val redMark = adaptiveWhiteWithCenteredRect(0xFFFF0000.toInt(), fgFraction = 0.56f)
        val greenMark = adaptiveWhiteWithCenteredRect(0xFF07C160.toInt(), fgFraction = 0.56f)
        val blueMark = adaptiveWhiteWithCenteredRect(0xFF1677FF.toInt(), fgFraction = 0.56f)

        assertEquals(IconColorGroup.RED, IconColorAnalyzer.analyzePixels(redMark, 36, 36).group)
        assertEquals(IconColorGroup.GREEN, IconColorAnalyzer.analyzePixels(greenMark, 36, 36).group)
        assertEquals(IconColorGroup.BLUE, IconColorAnalyzer.analyzePixels(blueMark, 36, 36).group)
    }

    @Test
    fun `minimal light icon with tiny red accent classifies as LIGHT_NEUTRAL`() {
        val pixels = IntArray(36 * 36) { 0xFFFFFFFF.toInt() }
        // Tiny 6% top red bar
        for (y in 8 until 10) {
            for (x in 12 until 24) {
                pixels[y * 36 + x] = 0xFFE53935.toInt()
            }
        }
        val sig = IconColorAnalyzer.analyzePixels(pixels, 36, 36)
        assertEquals(IconColorGroup.LIGHT_NEUTRAL, sig.group)
    }

    @Test
    fun `dark icon with tiny neon accent classifies as DARK_NEUTRAL`() {
        val pixels = darkBgWithAccentBorder(
            bgArgb = 0xFF111111.toInt(),
            accentArgb = 0xFF25F4EE.toInt(),
        )
        val sig = IconColorAnalyzer.analyzePixels(pixels, 36, 36)
        assertEquals(IconColorGroup.DARK_NEUTRAL, sig.group)
    }

    @Test
    fun `multi-color warm gradient does not collapse to neutral gray`() {
        val size = 36
        val pixels = IntArray(size * size) { idx ->
            val x = idx % size
            when {
                x < 12 -> 0xFFFF2D55.toInt()
                x < 24 -> 0xFFFF5E3A.toInt()
                else -> 0xFFFF9500.toInt()
            }
        }
        val sig = IconColorAnalyzer.analyzePixels(pixels, size, size)
        assertTrue(
            "Expected warm chromatic group, got ${sig.group}",
            sig.group == IconColorGroup.RED || sig.group == IconColorGroup.ORANGE,
        )
    }

    @Test
    fun `red hue wraparound across 0 and 360 degrees orders monotonically`() {
        val redBeforeZero = IconColorAnalyzer.analyzePixels(solidPixels(0xFFFF002B.toInt()), 36, 36) // ~350°
        val redAfterZero = IconColorAnalyzer.analyzePixels(solidPixels(0xFFFF2B00.toInt()), 36, 36) // ~10°

        assertEquals(IconColorGroup.RED, redBeforeZero.group)
        assertEquals(IconColorGroup.RED, redAfterZero.group)
        assertTrue(
            "Expected unwrapped hue of 350° (${redBeforeZero.unwrappedGroupHue}) < 10° (${redAfterZero.unwrappedGroupHue})",
            redBeforeZero.unwrappedGroupHue < redAfterZero.unwrappedGroupHue,
        )
    }
}
