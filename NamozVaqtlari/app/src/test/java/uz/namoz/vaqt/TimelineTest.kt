package uz.namoz.vaqt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class TimelineTest {
    private val zone = ZoneId.of("Asia/Tashkent")
    private val s = Settings("Toshkent shahri", "Yunusobod tumani", 41.2995, 69.2401, zone, Method.UZBEKISTAN, true, true)

    @Test
    fun worksEveryMinuteOfSeveralDays() {
        var t = ZonedDateTime.of(2026, 12, 30, 0, 0, 0, 0, zone)
        val end = t.plusDays(4) // yil almashinuvi ham
        while (t.isBefore(end)) {
            val sc = Timeline.build(s, t)
            assertEquals(7, sc.rows.size)
            assertTrue(sc.next.time.isAfter(t))
            t = t.plusMinutes(7)
        }
    }

    @Test
    fun printToday() {
        for (h in listOf(1, 6, 13, 20)) {
            val now = ZonedDateTime.of(2026, 12, 17, h, 0, 0, 0, zone)
            val sc = Timeline.build(s, now)
            println("soat $h:00 -> keyingi ${sc.next.kind.title} ${Timeline.fmt(sc.next.time)} | " +
                sc.rows.joinToString { "${it.kind.title} ${Timeline.fmt(it.time)}" + (it.end?.let { e -> "-" + Timeline.fmt(e) } ?: "") })
        }
    }
}
