package uz.namoz.vaqt

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/** Bomdod va xufton uchun quyosh burchaklari (gorizontdan pastda, gradusda). */
enum class Method(val title: String, val fajrAngle: Double, val ishaAngle: Double) {
    UZBEKISTAN("O'zbekiston (15° / 15°)", 15.0, 15.0),
    MWL("Muslim World League (18° / 17°)", 18.0, 17.0),
    KARACHI("Karachi (18° / 18°)", 18.0, 18.0),
    EGYPT("Misr (19.5° / 17.5°)", 19.5, 17.5),
}

data class DayTimes(
    val date: LocalDate,
    val fajr: ZonedDateTime,
    val sunrise: ZonedDateTime,
    val dhuhr: ZonedDateTime,
    val asr: ZonedDateTime,
    val sunset: ZonedDateTime,
    val isha: ZonedDateTime,
)

/**
 * Namoz vaqtlarini astronomik hisoblash (PrayTimes.org algoritmiga asoslangan).
 * Internet talab qilinmaydi.
 */
object PrayerCalc {

    private const val RISE_SET_ANGLE = 0.833

    fun compute(
        date: LocalDate,
        lat: Double,
        lng: Double,
        zone: ZoneId,
        method: Method,
        hanafi: Boolean,
    ): DayTimes {
        val jd = julian(date.year, date.monthValue, date.dayOfMonth) - lng / (15.0 * 24.0)
        val asrFactor = if (hanafi) 2.0 else 1.0

        fun sunPosition(j: Double): Pair<Double, Double> {
            val d = j - 2451545.0
            val g = fix(357.529 + 0.98560028 * d, 360.0)
            val q = fix(280.459 + 0.98564736 * d, 360.0)
            val l = fix(q + 1.915 * sinD(g) + 0.020 * sinD(2 * g), 360.0)
            val e = 23.439 - 0.00000036 * d
            val ra = fix(atan2D(cosD(e) * sinD(l), cosD(l)) / 15.0, 24.0)
            val eqt = q / 15.0 - ra
            val decl = asinD(sinD(e) * sinD(l))
            return decl to eqt
        }

        fun midDay(t: Double): Double = fix(12 - sunPosition(jd + t).second, 24.0)

        fun angleTime(angle: Double, t: Double, ccw: Boolean): Double {
            val decl = sunPosition(jd + t).first
            val noon = midDay(t)
            val c = (-sinD(angle) - sinD(decl) * sinD(lat)) / (cosD(decl) * cosD(lat))
            val tt = acosD(c.coerceIn(-1.0, 1.0)) / 15.0
            return noon + if (ccw) -tt else tt
        }

        fun asrTime(t: Double): Double {
            val decl = sunPosition(jd + t).first
            val angle = -acotD(asrFactor + tanD(abs(lat - decl)))
            return angleTime(angle, t, ccw = false)
        }

        // Taxminiy boshlang'ich vaqtlar (soatda), so'ng aniqlashtiramiz
        var t = doubleArrayOf(5.0, 6.0, 12.0, 13.0, 18.0, 18.0)
        repeat(2) {
            val p = t.map { it / 24.0 }
            t = doubleArrayOf(
                angleTime(method.fajrAngle, p[0], ccw = true),
                angleTime(RISE_SET_ANGLE, p[1], ccw = true),
                midDay(p[2]),
                asrTime(p[3]),
                angleTime(RISE_SET_ANGLE, p[4], ccw = false),
                angleTime(method.ishaAngle, p[5], ccw = false),
            )
        }

        val noonLocal = date.atTime(12, 0).atZone(zone)
        val tz = noonLocal.offset.totalSeconds / 3600.0
        fun toTime(hours: Double, extraMinutes: Int = 0): ZonedDateTime {
            val local = hours + tz - lng / 15.0
            val totalSec = (local * 3600.0).roundToLong()
            // eng yaqin daqiqaga yaxlitlash
            val minutes = Math.floorDiv(totalSec + 30, 60L) + extraMinutes
            return date.atTime(LocalTime.MIDNIGHT).atZone(zone).plusMinutes(minutes)
        }

        return DayTimes(
            date = date,
            fajr = toTime(t[0]),
            sunrise = toTime(t[1]),
            dhuhr = toTime(t[2], extraMinutes = 2), // ehtiyot uchun zavoldan 2 daqiqa keyin
            asr = toTime(t[3]),
            sunset = toTime(t[4]),
            isha = toTime(t[5]),
        )
    }

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun fix(a: Double, b: Double): Double {
        val r = a - b * floor(a / b)
        return if (r < 0) r + b else r
    }

    private fun dtr(d: Double) = d * PI / 180.0
    private fun rtd(r: Double) = r * 180.0 / PI
    private fun sinD(d: Double) = sin(dtr(d))
    private fun cosD(d: Double) = cos(dtr(d))
    private fun tanD(d: Double) = tan(dtr(d))
    private fun asinD(x: Double) = rtd(asin(x))
    private fun acosD(x: Double) = rtd(acos(x))
    private fun atan2D(y: Double, x: Double) = rtd(atan2(y, x))
    private fun acotD(x: Double) = rtd(atan(1.0 / x))
}
