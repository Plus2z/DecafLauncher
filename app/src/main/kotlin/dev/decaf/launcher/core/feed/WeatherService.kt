package dev.decaf.launcher.core.feed

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class WeatherCityPreset(
    val name: String,
    val latitude: Double,
    val longitude: Double,
)

data class WeatherSnapshot(
    val cityName: String,
    val temperatureCelsius: Double,
    val weatherCode: Int,
    val description: String,
    val windSpeedKmh: Double? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

sealed interface WeatherFetchResult {
    data class Success(val snapshot: WeatherSnapshot) : WeatherFetchResult
    data class Error(val message: String) : WeatherFetchResult
}

interface WeatherProvider {
    suspend fun fetchWeather(
        latitude: Double,
        longitude: Double,
        cityLabel: String,
        enforceMinLoadingDelay: Boolean = true,
    ): WeatherFetchResult
}

class WeatherService(
    private val minLoadingDelayMs: Long = MIN_LOADING_DELAY_MS,
    private val timeoutMs: Int = REQUEST_TIMEOUT_MS,
) : WeatherProvider {

    override suspend fun fetchWeather(
        latitude: Double,
        longitude: Double,
        cityLabel: String,
        enforceMinLoadingDelay: Boolean,
    ): WeatherFetchResult {
        val startNs = System.nanoTime()
        val result = withContext(Dispatchers.IO) {
            fetchFromOpenMeteo(latitude, longitude, cityLabel)
        }
        if (enforceMinLoadingDelay && minLoadingDelayMs > 0L) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            val remaining = minLoadingDelayMs - elapsedMs
            if (remaining > 0L) {
                delay(remaining)
            }
        }
        return result
    }

    private fun fetchFromOpenMeteo(
        latitude: Double,
        longitude: Double,
        cityLabel: String,
    ): WeatherFetchResult {
        var connection: HttpURLConnection? = null
        return try {
            val endpoint = buildString {
                append("https://api.open-meteo.com/v1/forecast")
                append("?latitude=").append(latitude)
                append("&longitude=").append(longitude)
                append("&current=temperature_2m,weather_code,wind_speed_10m")
                append("&timezone=auto")
            }
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("Accept", "application/json")
            }
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                return WeatherFetchResult.Error("HTTP $statusCode")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val parsed = parseOpenMeteoJson(body)
                ?: return WeatherFetchResult.Error("天气数据解析失败")
            WeatherFetchResult.Success(parsed.copy(cityName = cityLabel))
        } catch (e: IOException) {
            WeatherFetchResult.Error(e.message ?: "网络请求失败")
        } catch (e: SecurityException) {
            WeatherFetchResult.Error(e.message ?: "缺少网络权限")
        } catch (e: Exception) {
            WeatherFetchResult.Error(e.message ?: "天气加载失败")
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    companion object {
        const val MIN_LOADING_DELAY_MS = 800L
        const val REQUEST_TIMEOUT_MS = 30_000

        val DEFAULT_CITY_PRESETS: List<WeatherCityPreset> = listOf(
            WeatherCityPreset(name = "北京", latitude = 39.9042, longitude = 116.4074),
            WeatherCityPreset(name = "上海", latitude = 31.2304, longitude = 121.4737),
            WeatherCityPreset(name = "广州", latitude = 23.1291, longitude = 113.2644),
            WeatherCityPreset(name = "深圳", latitude = 22.5431, longitude = 114.0579),
            WeatherCityPreset(name = "杭州", latitude = 30.2741, longitude = 120.1551),
            WeatherCityPreset(name = "成都", latitude = 30.5728, longitude = 104.0668),
        )

        fun findCityPreset(cityName: String): WeatherCityPreset? =
            DEFAULT_CITY_PRESETS.firstOrNull { it.name == cityName.trim() }

        fun parseOpenMeteoJson(json: String): WeatherSnapshot? {
            if (json.isBlank()) return null

            val currentBlock = extractJsonObjectBlock(json, "current")
                ?: extractJsonObjectBlock(json, "current_weather")
                ?: return null

            val temp = extractDoubleField(currentBlock, "temperature_2m")
                ?: extractDoubleField(currentBlock, "temperature")
                ?: return null

            val code = extractIntField(currentBlock, "weather_code")
                ?: extractIntField(currentBlock, "weathercode")
                ?: return null

            val wind = extractDoubleField(currentBlock, "wind_speed_10m")
                ?: extractDoubleField(currentBlock, "windspeed")

            return WeatherSnapshot(
                cityName = "",
                temperatureCelsius = temp,
                weatherCode = code,
                description = wmoCodeToDescription(code),
                windSpeedKmh = wind,
            )
        }

        fun wmoCodeToDescription(code: Int): String = when (code) {
            0 -> "晴"
            1 -> "大部晴朗"
            2 -> "多云"
            3 -> "阴"
            45, 48 -> "雾"
            51, 53, 55 -> "毛毛雨"
            56, 57 -> "冻毛毛雨"
            61 -> "小雨"
            63 -> "中雨"
            65 -> "大雨"
            66, 67 -> "冻雨"
            71 -> "小雪"
            73 -> "中雪"
            75 -> "大雪"
            77 -> "雪粒"
            80, 81, 82 -> "阵雨"
            85, 86 -> "阵雪"
            95 -> "雷暴"
            96, 99 -> "雷暴伴冰雹"
            else -> "未知天气"
        }

        private fun extractJsonObjectBlock(json: String, key: String): String? {
            val keyRegex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\\{")
            val match = keyRegex.find(json) ?: return null
            val openBraceIndex = match.range.last
            var depth = 0
            var inString = false
            var escaped = false

            for (i in openBraceIndex until json.length) {
                val c = json[i]
                if (escaped) {
                    escaped = false
                    continue
                }
                if (c == '\\' && inString) {
                    escaped = true
                    continue
                }
                if (c == '"') {
                    inString = !inString
                    continue
                }
                if (!inString) {
                    if (c == '{') {
                        depth++
                    } else if (c == '}') {
                        depth--
                        if (depth == 0) {
                            return json.substring(openBraceIndex, i + 1)
                        }
                    }
                }
            }
            return null
        }

        private fun extractDoubleField(block: String, field: String): Double? {
            val regex = Regex("\"${Regex.escape(field)}\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
            return regex.find(block)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        }

        private fun extractIntField(block: String, field: String): Int? {
            val regex = Regex("\"${Regex.escape(field)}\"\\s*:\\s*(-?\\d+)(?:\\.0+)?(?=[,\\s}])")
            return regex.find(block)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
    }
}
