package uz.namoz.vaqt

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

class PrayerCalcTest {
    private val zone = ZoneId.of("Asia/Tashkent")

    @Test
    fun tashkentTimesAreOrderedAndPlausible() {
        for (date in listOf(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 6, 21), LocalDate.of(2026, 3, 20))) {
            val t = PrayerCalc.compute(date, 41.2995, 69.2401, zone, Method.UZBEKISTAN, hanafi = true)
            println("$date  Bomdod ${t.fajr.toLocalTime()}  Quyosh ${t.sunrise.toLocalTime()}  Peshin ${t.dhuhr.toLocalTime()}  Asr ${t.asr.toLocalTime()}  Shom ${t.sunset.toLocalTime()}  Xufton ${t.isha.toLocalTime()}")
            val list = listOf(t.fajr, t.sunrise, t.dhuhr, t.asr, t.sunset, t.isha)
            assertTrue(list.zipWithNext().all { (a, b) -> a.isBefore(b) })
        }
        // Yozgi quyosh turishi: Toshkentda quyosh ~04:50 chiqadi, ~19:55 botadi
        val june = PrayerCalc.compute(LocalDate.of(2026, 6, 21), 41.2995, 69.2401, zone, Method.UZBEKISTAN, true)
        assertTrue(Duration.between(june.sunrise.toLocalTime().atDate(june.date), LocalDate.of(2026, 6, 21).atTime(4, 50)).abs().toMinutes() <= 6)
        assertTrue(Duration.between(june.sunset.toLocalTime().atDate(june.date), LocalDate.of(2026, 6, 21).atTime(19, 55)).abs().toMinutes() <= 6)
    }
}
