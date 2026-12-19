package dev.decaf.launcher.core.icons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFilterParserTest {

    @Test
    fun `parses standard ComponentInfo items and resolves drawables`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <!-- Sample icon pack mappings -->
                <item component="ComponentInfo{com.example.clock/com.example.clock.ClockActivity}" drawable="ic_clock_themed" />
                <item component="ComponentInfo{org.sample.weather/org.sample.weather.MainActivity}" drawable="@drawable/ic_weather_sun" />
            </resources>
        """.trimIndent()

        val result = AppFilterParser.parse(xml)

        assertEquals(2, result.componentToDrawable.size)
        assertEquals(
            "ic_clock_themed",
            result.resolveDrawableName("com.example.clock", "com.example.clock.ClockActivity"),
        )
        assertEquals(
            "ic_weather_sun",
            result.resolveDrawableName("ComponentInfo{org.sample.weather/org.sample.weather.MainActivity}"),
        )
        assertNull(result.resolveDrawableName("com.example.unknown", "com.example.unknown.Main"))
    }

    @Test
    fun `expands leading dot shorthand class names consistently`() {
        val xml = """
            <resources>
                <item component="ComponentInfo{com.example.notes/.EditorActivity}" drawable="ic_notes" />
            </resources>
        """.trimIndent()

        val result = AppFilterParser.parse(xml)

        assertEquals(
            "ic_notes",
            result.resolveDrawableName("com.example.notes", "com.example.notes.EditorActivity"),
        )
        assertEquals(
            "ic_notes",
            result.resolveDrawableName("com.example.notes", ".EditorActivity"),
        )
    }

    @Test
    fun `parses iconback iconmask iconupon scale and skips invalid entries`() {
        val xml = "\uFEFF" + """
            <resources>
                <iconback img1="pack_back_1" img2="pack_back_2" />
                <iconmask img1="pack_mask" />
                <iconupon img1="pack_upon" />
                <scale factor="0.82" />
                <item component="" drawable="missing_component" />
                <item component="ComponentInfo{invalid_no_slash}" drawable="bad_component" />
                <item component="ComponentInfo{com.example.calc/com.example.calc.Home}" drawable="  " />
                <item component="ComponentInfo{com.example.calc/com.example.calc.Home}" drawable="ic_calc" />
            </resources>
        """.trimIndent()

        val result = AppFilterParser.parse(xml)

        assertEquals(listOf("pack_back_1", "pack_back_2"), result.iconBackNames)
        assertEquals("pack_mask", result.iconMaskName)
        assertEquals("pack_upon", result.iconUponName)
        assertEquals(0.82f, result.scaleFactor, 0.0001f)
        assertEquals(1, result.componentToDrawable.size)
        assertEquals("ic_calc", result.resolveDrawableName("com.example.calc", "com.example.calc.Home"))
    }

    @Test
    fun `handles empty and malformed xml safely without throwing`() {
        assertTrue(AppFilterParser.parse("").componentToDrawable.isEmpty())
        assertTrue(AppFilterParser.parse("   \n  ").componentToDrawable.isEmpty())

        val malformed = """
            <resources>
                <item component="ComponentInfo{com.example.a/com.example.a.Main}" drawable="ic_a" />
                <item component="unclosed
        """.trimIndent()
        val parsed = AppFilterParser.parse(malformed)

        assertTrue(parsed.componentToDrawable.size <= 1)
    }
}
