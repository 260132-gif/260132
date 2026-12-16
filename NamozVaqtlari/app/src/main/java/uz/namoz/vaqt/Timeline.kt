package uz.namoz.vaqt

import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

enum class Kind(val title: String) {
    TAHAJJUD("Tahajjud"),
    FAJR("Bomdod"),
    SUNRISE("Quyosh chiqishi"),
    DHUHR("Peshin"),
    ASR("Asr"),
    MAGHRIB("Shom · quyosh botishi"),
    ISHA("Xufton"),
}

data class Event(val kind: Kind, val time: ZonedDateTime, val end: ZonedDateTime? = null)

/** Bir kunlik ko'rsatish uchun tayyor ro'yxat va keyingi voqea. */
data class Schedule(
    val place: String,
    val date: LocalDate,
    val rows: List<Event>,
    val next: Event,
    /** Hozir davom etayotgan vaqt (masalan, peshin kirgan, asr hali kirmagan). */
    val current: Event?,
)

object Timeline {
    private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun fmt(t: ZonedDateTime): String = t.format(HM)

    fun build(settings: Settings, now: ZonedDateTime = ZonedDateTime.now(settings.zone)): Schedule {
        val nowZ = now.withZoneSameInstant(settings.zone)
        val today = nowZ.toLocalDate()
        fun day(d: LocalDate) = PrayerCalc.compute(
            d, settings.lat, settings.lng, settings.zone, settings.method, settings.hanafi
        )

        val days = (-1L..2L).associate { off -> today.plusDays(off) to day(today.plusDays(off)) }

        /** Tun: d-1 kuni quyosh botishidan d kuni bomdodgacha. Tahajjud – oxirgi uchdan biri. */
        fun tahajjudEndingOn(d: LocalDate): Event {
            val fajr = days.getValue(d).fajr
            val prevSunset = days.getValue(d.minusDays(1)).sunset
            val night = Duration.between(prevSunset, fajr)
            return Event(Kind.TAHAJJUD, fajr.minus(night.dividedBy(3)), fajr)
        }

        fun eventsOf(d: LocalDate): List<Event> {
            val t = days.getValue(d)
            return listOf(
                tahajjudEndingOn(d),
                Event(Kind.FAJR, t.fajr),
                Event(Kind.SUNRISE, t.sunrise),
                Event(Kind.DHUHR, t.dhuhr),
                Event(Kind.ASR, t.asr),
                Event(Kind.MAGHRIB, t.sunset),
                Event(Kind.ISHA, t.isha),
            )
        }

        val all = (eventsOf(today) + eventsOf(today.plusDays(1))).sortedBy { it.time }
        val next = all.first { it.time.isAfter(nowZ) }

        val todayEvents = eventsOf(today)
        // Bugungi bomdod o'tgan bo'lsa, ro'yxatda bu kechagi (kelayotgan) tahajjudni ko'rsatamiz
        val rows = if (nowZ.isBefore(todayEvents[1].time)) todayEvents
        else listOf(tahajjudEndingOn(today.plusDays(1))) + todayEvents.drop(1)

        val prevAll = (eventsOf(today.minusDays(1)) + all).sortedBy { it.time }
        val current = prevAll.lastOrNull { !it.time.isAfter(nowZ) }

        return Schedule(settings.placeName, today, rows, next, current)
    }

    fun remaining(from: ZonedDateTime, to: ZonedDateTime): String {
        val mins = Duration.between(from, to).toMinutes().coerceAtLeast(0)
        val h = mins / 60
        val m = mins % 60
        return when {
            h > 0 -> "$h soat $m daqiqa"
            m > 0 -> "$m daqiqa"
            else -> "1 daqiqadan kam"
        }
    }
}
