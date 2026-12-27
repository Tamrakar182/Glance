package np.com.manjultamrakar.glance.integration.weather

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WeatherTest {
    @Test fun parsesAForecast() {
        val forecast = Weather.parse(
            """{"current":{"temperature_2m":11.6,"weather_code":2},"daily":{"time":["2026-12-24","2026-12-25"],
            "weather_code":[2,63],"temperature_2m_max":[18.4,-0.4],"temperature_2m_min":[3.5,-7.8]}}""",
        )
        assertEquals(12, forecast.temperature)
        assertEquals("Partly cloudy", forecast.condition)
        assertEquals("Rain", forecast.days[1].condition)
        assertEquals(-8, forecast.days[1].low)
    }

    @Test fun parsesCitiesAndEmptyResults() {
        val cities = Weather.parseCities(
            """{"results":[{"name":"Kathmandu","admin1":"Bagmati Province","country":"Nepal","latitude":27.70169,"longitude":85.3206}]}""",
        )
        assertEquals(City("Kathmandu", "Bagmati Province, Nepal", "27.70", "85.32"), cities.single())
        assertEquals(emptyList<City>(), Weather.parseCities("""{"generationtime_ms":0.5}"""))
    }

    @Test fun rejectsErrors() {
        assertThrows(JSONException::class.java) { Weather.parse("""{"error":true}""") }
    }
}
