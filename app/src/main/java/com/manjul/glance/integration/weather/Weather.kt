package com.manjul.glance.integration.weather

import com.manjul.glance.integration.network.Http
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

data class City(val name: String, val region: String, val latitude: String, val longitude: String) {
    /** Coordinates only, already rounded to about a kilometre. */
    val key: String get() = "$latitude,$longitude"
}

class DayForecast(val date: LocalDate, val condition: String, val high: Int, val low: Int)
class Forecast(val temperature: Int, val condition: String, val days: List<DayForecast>)

/** Open-Meteo: no account, no key, and it only ever learns the city the user typed. */
object Weather {
    fun search(name: String): List<City> =
        parseCities(Http.request("https://geocoding-api.open-meteo.com/v1/search?count=6&language=en&name=" + URLEncoder.encode(name, "UTF-8")))

    fun fetch(key: String): String {
        val (latitude, longitude) = key.split(',')
        return Http.request(
            "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,weather_code" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=4",
        )
    }

    fun parseCities(text: String): List<City> {
        val results = JSONObject(text).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).map { i ->
            val item = results.getJSONObject(i)
            City(
                item.getString("name"),
                listOf(item.optString("admin1"), item.optString("country")).filter { it.isNotEmpty() }.distinct().joinToString(", "),
                "%.2f".format(Locale.ROOT, item.getDouble("latitude")), "%.2f".format(Locale.ROOT, item.getDouble("longitude")),
            )
        }
    }

    fun parse(text: String): Forecast {
        val json = JSONObject(text)
        val current = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        return Forecast(
            current.getDouble("temperature_2m").roundToInt(), condition(current.getInt("weather_code")),
            (0 until dates.length()).map { i ->
                DayForecast(
                    LocalDate.parse(dates.getString(i)), condition(daily.getJSONArray("weather_code").getInt(i)),
                    daily.getJSONArray("temperature_2m_max").getDouble(i).roundToInt(),
                    daily.getJSONArray("temperature_2m_min").getDouble(i).roundToInt(),
                )
            },
        )
    }

    /** WMO weather codes, as Open-Meteo documents them. */
    private fun condition(code: Int) = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow showers"
        in 95..99 -> "Thunderstorm"
        else -> "Unknown"
    }
}
