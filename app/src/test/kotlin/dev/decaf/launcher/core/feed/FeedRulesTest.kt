package dev.decaf.launcher.core.feed

import dev.decaf.launcher.core.data.db.FeedCardEntity
import dev.decaf.launcher.core.data.db.FeedCardType
import dev.decaf.launcher.core.data.db.NoteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRulesTest {

    private fun card(id: String, type: FeedCardType, pos: Int): FeedCardEntity =
        FeedCardEntity(
            id = id,
            cardType = type.name,
            position = pos,
            heightDp = 160f,
        )

    @Test
    fun `max 16 non-note cap allows up to 16 and blocks 17th non-note card`() {
        val existing = (0 until FeedCardRules.MAX_NON_NOTE_CARDS).map { idx ->
            val type = when (idx % 3) {
                0 -> FeedCardType.FREQUENT_APPS
                1 -> FeedCardType.CONTACTS
                else -> FeedCardType.APP_WIDGET
            }
            card("c_$idx", type, idx)
        }

        assertEquals(16, FeedCardRules.countNonNoteCards(existing))
        assertFalse(FeedCardRules.canAddCard(existing, FeedCardType.FREQUENT_APPS))
        assertFalse(FeedCardRules.canAddCard(existing, FeedCardType.CONTACTS))
        assertFalse(FeedCardRules.canAddCard(existing, FeedCardType.APP_WIDGET))

        val fifteen = existing.dropLast(1)
        assertTrue(FeedCardRules.canAddCard(fifteen, FeedCardType.APP_WIDGET))
    }

    @Test
    fun `notes are exempt from max 16 non-note card cap`() {
        val nonNotes = (0 until FeedCardRules.MAX_NON_NOTE_CARDS).map { idx ->
            card("w_$idx", FeedCardType.APP_WIDGET, idx)
        }
        val notes = (0 until 5).map { idx ->
            card("n_$idx", FeedCardType.NOTE, 16 + idx)
        }
        val combined = nonNotes + notes

        assertEquals(16, FeedCardRules.countNonNoteCards(combined))
        assertTrue(FeedCardRules.canAddCard(combined, FeedCardType.NOTE))
        assertFalse(FeedCardRules.canAddCard(combined, FeedCardType.CONTACTS))

        val mixed = nonNotes.take(10) + notes
        assertEquals(10, FeedCardRules.countNonNoteCards(mixed))
        assertTrue(FeedCardRules.canAddCard(mixed, FeedCardType.FREQUENT_APPS))
    }

    @Test
    fun `clampHeight enforces type-specific minimum and 360dp maximum`() {
        assertEquals(116f, FeedCardRules.clampHeight(50f, FeedCardType.NOTE), 0.001f)
        assertEquals(200f, FeedCardRules.clampHeight(200f, FeedCardType.NOTE), 0.001f)
        assertEquals(360f, FeedCardRules.clampHeight(500f, FeedCardType.NOTE), 0.001f)

        assertEquals(82f, FeedCardRules.clampHeight(40f, FeedCardType.APP_WIDGET), 0.001f)
        assertEquals(82f, FeedCardRules.clampHeight(81.9f, FeedCardType.CONTACTS), 0.001f)
        assertEquals(360f, FeedCardRules.clampHeight(420f, FeedCardType.FREQUENT_APPS), 0.001f)
    }

    @Test
    fun `feed APP_WIDGET minHeight and initialHeight respect provider dimensions clamped to 360dp`() {
        assertEquals(
            140f,
            FeedCardRules.minHeightFor(
                cardType = FeedCardType.APP_WIDGET,
                providerMinHeightDp = 220,
                providerMinResizeHeightDp = 140,
            ),
            0.001f,
        )
        assertEquals(
            220f,
            FeedCardRules.widgetInitialHeightDp(
                providerMinHeightDp = 220,
                providerMinResizeHeightDp = 140,
            ),
            0.001f,
        )
        assertEquals(
            140f,
            FeedCardRules.clampHeight(
                heightDp = 96f,
                cardType = FeedCardType.APP_WIDGET,
                providerMinHeightDp = 220,
                providerMinResizeHeightDp = 140,
            ),
            0.001f,
        )
        assertEquals(
            82f,
            FeedCardRules.minHeightFor(
                cardType = FeedCardType.APP_WIDGET,
                providerMinHeightDp = 40,
                providerMinResizeHeightDp = 40,
            ),
            0.001f,
        )
        assertEquals(
            360f,
            FeedCardRules.minHeightFor(
                cardType = FeedCardType.APP_WIDGET,
                providerMinHeightDp = 480,
                providerMinResizeHeightDp = 420,
            ),
            0.001f,
        )
        assertEquals(
            360f,
            FeedCardRules.widgetInitialHeightDp(
                providerMinHeightDp = 480,
                providerMinResizeHeightDp = 420,
            ),
            0.001f,
        )
    }

    @Test
    fun `widgetInitialHeightDp scales with targetSpanY when provider minHeightDp is small`() {
        assertEquals(
            86f,
            FeedCardRules.widgetInitialHeightDp(
                providerMinHeightDp = 56,
                providerMinResizeHeightDp = 56,
                targetSpanY = 1,
            ),
            0.001f,
        )
        assertEquals(
            172f,
            FeedCardRules.widgetInitialHeightDp(
                providerMinHeightDp = 56,
                providerMinResizeHeightDp = 56,
                targetSpanY = 2,
            ),
            0.001f,
        )
        assertEquals(
            258f,
            FeedCardRules.widgetInitialHeightDp(
                providerMinHeightDp = 110,
                providerMinResizeHeightDp = 110,
                targetSpanY = 3,
            ),
            0.001f,
        )
        assertEquals(
            344f,
            FeedCardRules.widgetInitialHeightDp(
                providerMinHeightDp = 110,
                providerMinResizeHeightDp = 110,
                targetSpanY = 4,
            ),
            0.001f,
        )
        assertEquals(
            360f,
            FeedCardRules.widgetInitialHeightDp(
                providerMinHeightDp = 110,
                providerMinResizeHeightDp = 110,
                targetSpanY = 5,
            ),
            0.001f,
        )
    }

    @Test
    fun `parseOpenMeteoJson parses v1 current payload even with current_units present`() {
        val json = """
            {
              "latitude": 31.25,
              "longitude": 121.5,
              "current_units": {
                "time": "iso8601",
                "temperature_2m": "°C",
                "weather_code": "wmo code"
              },
              "current": {
                "time": "2026-12-12T10:00",
                "interval": 900,
                "temperature_2m": 18.4,
                "weather_code": 2,
                "wind_speed_10m": 11.5
              }
            }
        """.trimIndent()

        val parsed = WeatherService.parseOpenMeteoJson(json)
        assertNotNull(parsed)
        assertEquals(18.4, parsed!!.temperatureCelsius, 0.001)
        assertEquals(2, parsed.weatherCode)
        assertEquals("多云", parsed.description)
        assertEquals(11.5, parsed.windSpeedKmh!!, 0.001)
    }

    @Test
    fun `parseOpenMeteoJson supports negative temperatures, legacy current_weather, and rejects invalid input`() {
        val legacyJson = """
            {
              "latitude": 39.9,
              "longitude": 116.4,
              "current_weather": {
                "temperature": -4.2,
                "windspeed": 15.0,
                "weathercode": 73
              }
            }
        """.trimIndent()

        val parsed = WeatherService.parseOpenMeteoJson(legacyJson)
        assertNotNull(parsed)
        assertEquals(-4.2, parsed!!.temperatureCelsius, 0.001)
        assertEquals(73, parsed.weatherCode)
        assertEquals("中雪", parsed.description)
        assertEquals(15.0, parsed.windSpeedKmh!!, 0.001)

        assertNull(WeatherService.parseOpenMeteoJson(""))
        assertNull(WeatherService.parseOpenMeteoJson("{\"latitude\": 31.2}"))
    }

    @Test
    fun `wmoCodeToDescription maps standard WMO weather codes accurately`() {
        assertEquals("晴", WeatherService.wmoCodeToDescription(0))
        assertEquals("大部晴朗", WeatherService.wmoCodeToDescription(1))
        assertEquals("多云", WeatherService.wmoCodeToDescription(2))
        assertEquals("阴", WeatherService.wmoCodeToDescription(3))
        assertEquals("雾", WeatherService.wmoCodeToDescription(45))
        assertEquals("毛毛雨", WeatherService.wmoCodeToDescription(51))
        assertEquals("小雨", WeatherService.wmoCodeToDescription(61))
        assertEquals("中雨", WeatherService.wmoCodeToDescription(63))
        assertEquals("大雨", WeatherService.wmoCodeToDescription(65))
        assertEquals("阵雨", WeatherService.wmoCodeToDescription(80))
        assertEquals("雷暴", WeatherService.wmoCodeToDescription(95))
        assertEquals("雷暴伴冰雹", WeatherService.wmoCodeToDescription(99))
        assertEquals("未知天气", WeatherService.wmoCodeToDescription(999))
    }

    @Test
    fun `default city presets include all 6 Chinese cities`() {
        val expected = listOf("北京", "上海", "广州", "深圳", "杭州", "成都")
        expected.forEach { city ->
            assertNotNull("Missing city preset: $city", WeatherService.findCityPreset(city))
        }
    }

    @Test
    fun `findPendingReminders filters only future non-blank note reminders`() {
        val now = 1_700_000_000_000L
        val notes = listOf(
            NoteEntity("n_future", "买咖啡豆", now + 60_000L, now, now),
            NoteEntity("n_past", "过期提醒", now - 1_000L, now, now),
            NoteEntity("n_exact", "刚好到期", now, now, now),
            NoteEntity("n_none", "无提醒", null, now, now),
            NoteEntity("n_blank", "   ", now + 60_000L, now, now),
        )
        val pending = FeedCardRules.findPendingReminders(notes, now)
        assertEquals(listOf("n_future"), pending.map { it.id })
    }
}
