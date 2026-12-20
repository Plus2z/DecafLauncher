package dev.decaf.launcher.core.icons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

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

    @Test
    fun `rejects doctype declarations and internal entity expansion`() {
        val inertEntityXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE resources [
              <!ENTITY a "marker_">
              <!ENTITY b "&a;&a;&a;&a;">
            ]>
            <resources>
              <item component="ComponentInfo{com.example/com.example.Main}" drawable="&b;" />
            </resources>
        """.trimIndent()

        val result = AppFilterParser.parse(inertEntityXml)

        assertEquals(AppFilterMap.EMPTY, result)
        assertNull(result.resolveDrawableName("com.example", "com.example.Main"))
    }

    @Test
    fun `rejects doctype declarations via lexical handler fallback when apache feature is unavailable`() {
        val inertEntityXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE resources [
              <!ENTITY a "marker_">
              <!ENTITY b "&a;&a;&a;&a;">
            ]>
            <resources>
              <item component="ComponentInfo{com.example/com.example.Main}" drawable="&b;" />
            </resources>
        """.trimIndent()

        val result = ByteArrayInputStream(inertEntityXml.toByteArray(StandardCharsets.UTF_8)).use { stream ->
            AppFilterParser.parse(
                inputStream = stream,
                maxBytes = AppFilterParser.MAX_APPFILTER_BYTES,
                enableDisallowDoctypeFeature = false,
            )
        }

        assertEquals(AppFilterMap.EMPTY, result)
        assertNull(result.resolveDrawableName("com.example", "com.example.Main"))
    }

    @Test
    fun `rejects oversized input streams exceeding maximum byte limit`() {
        val header = """<resources><item component="ComponentInfo{com.example/com.example.Main}" drawable="ic_main" />"""
        val footer = "</resources>"
        val paddingLength = AppFilterParser.MAX_APPFILTER_BYTES - header.length - footer.length + 64
        val oversized = buildString(header.length + paddingLength + footer.length) {
            append(header)
            append("<!--")
            repeat(paddingLength - 7) { append('a') }
            append("-->")
            append(footer)
        }

        val streamResult = ByteArrayInputStream(oversized.toByteArray(StandardCharsets.UTF_8)).use { stream ->
            AppFilterParser.parse(stream)
        }
        val stringResult = AppFilterParser.parse(oversized)

        assertEquals(AppFilterMap.EMPTY, streamResult)
        assertNull(streamResult.resolveDrawableName("com.example", "com.example.Main"))
        assertEquals(AppFilterMap.EMPTY, stringResult)
    }

    @Test
    fun `enforces exact byte limit boundary on input streams`() {
        val xml = """<resources><item component="ComponentInfo{com.example/com.example.Main}" drawable="ic_main" /></resources>"""
        val bytes = xml.toByteArray(StandardCharsets.UTF_8)

        val exactResult = ByteArrayInputStream(bytes).use { stream ->
            AppFilterParser.parse(stream, maxBytes = bytes.size)
        }
        val overByOneResult = ByteArrayInputStream(bytes).use { stream ->
            AppFilterParser.parse(stream, maxBytes = bytes.size - 1)
        }

        assertEquals("ic_main", exactResult.resolveDrawableName("com.example", "com.example.Main"))
        assertEquals(AppFilterMap.EMPTY, overByOneResult)
    }

    @Test
    fun `preserves standard xml character references without doctype`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <item component="ComponentInfo{com.example.app/com.example.app.Main}" drawable="ic_a&amp;b" />
                <item component="ComponentInfo{com.example.other/com.example.other.Main}" drawable="ic_&lt;tag&gt;&quot;1&quot;" />
            </resources>
        """.trimIndent()

        val result = AppFilterParser.parse(xml)

        assertEquals("ic_a&b", result.resolveDrawableName("com.example.app", "com.example.app.Main"))
        assertEquals("ic_<tag>\"1\"", result.resolveDrawableName("com.example.other", "com.example.other.Main"))
    }
}
