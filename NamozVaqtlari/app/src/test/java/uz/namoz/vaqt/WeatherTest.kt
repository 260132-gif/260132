package uz.namoz.vaqt

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WeatherTest {
    companion object {
    // Open-Meteo hujjatidagi javob tuzilishi
    val SAMPLE = """{"latitude":41.3,"longitude":69.25,"timezone":"Asia/Tashkent",
      "current_units":{"temperature_2m":"°C"},
      "current":{"time":"2026-12-17T04:30","interval":900,"temperature_2m":-4.6,"apparent_temperature":-8.2,"relative_humidity_2m":78,"weather_code":3,"wind_speed_10m":5.4},
      "daily":{"time":["2026-12-17","2026-12-18","2026-12-19","2026-12-20","2026-12-21"],
        "weather_code":[2,3,61,0,73],"temperature_2m_max":[7.6,6.4,3.9,5.0,-0.8],"temperature_2m_min":[-3.8,1.1,-1.4,-2.2,-3.1],
        "precipitation_probability_max":[0,5,60,7,65]}}"""
    }

    @Test
    fun parsesOpenMeteo() {
        val f = Weather.parse(SAMPLE, 0)
        assertEquals(-4.6, f.now.temp, 0.01)
        assertEquals("Bulutli", Weather.describe(f.now.code))
        assertEquals(5, f.days.size)
        assertEquals(LocalDate.of(2026, 12, 19), f.days[2].date)
        assertEquals(60, f.days[2].precip)
        assertEquals("−5° Bulutli", Weather.short(f))
    }

    @Test
    fun parsesRealOpenMeteoResponse() {
        val json = javaClass.classLoader!!.getResource("open_meteo_urgut.json").readText()
        val f = Weather.parse(json, 0)
        assertEquals(5, f.days.size)
        println("REAL: " + Weather.short(f) + " | " + f.days.joinToString { "${it.date} ${Weather.deg(it.min)}..${Weather.deg(it.max)} ${Weather.describe(it.code)} ${it.precip}%" })
    }
}
