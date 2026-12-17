package uz.namoz.vaqt

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class WeatherNow(val temp: Double, val feels: Double, val humidity: Int, val code: Int, val wind: Double)
data class WeatherDay(val date: LocalDate, val code: Int, val max: Double, val min: Double, val precip: Int)
data class Forecast(val now: WeatherNow, val days: List<WeatherDay>, val fetchedAt: Long)

/** Open-Meteo (bepul, kalit talab qilmaydi) orqali ob-havo. Natija keshda saqlanadi. */
object Weather {
    private const val FILE = "weather"
    const val REFRESH_MS = 30 * 60_000L
    const val SHOW_MAX_AGE_MS = 6 * 3600_000L

    fun url(lat: Double, lng: Double): String = String.format(
        Locale.US,
        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=5",
        lat, lng,
    )

    fun parse(json: String, fetchedAt: Long): Forecast {
        val o = JSONObject(json)
        val c = o.getJSONObject("current")
        val now = WeatherNow(
            temp = c.getDouble("temperature_2m"),
            feels = c.optDouble("apparent_temperature", c.getDouble("temperature_2m")),
            humidity = c.optInt("relative_humidity_2m", -1),
            code = c.optInt("weather_code", -1),
            wind = c.optDouble("wind_speed_10m", -1.0),
        )
        val d = o.getJSONObject("daily")
        val time = d.getJSONArray("time")
        val codes = d.optJSONArray("weather_code")
        val max = d.getJSONArray("temperature_2m_max")
        val min = d.getJSONArray("temperature_2m_min")
        val pr = d.optJSONArray("precipitation_probability_max")
        val days = (0 until time.length()).map { i ->
            WeatherDay(
                date = LocalDate.parse(time.getString(i)),
                code = codes?.optInt(i, -1) ?: -1,
                max = max.getDouble(i),
                min = min.getDouble(i),
                precip = pr?.optInt(i, -1) ?: -1,
            )
        }
        return Forecast(now, days, fetchedAt)
    }

    /** Keshdagi ob-havo, agar joylashuv mos va juda eski bo'lmasa. */
    fun cached(ctx: Context, s: Settings, maxAge: Long = SHOW_MAX_AGE_MS): Forecast? {
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val json = p.getString("json", null) ?: return null
        val at = p.getLong("at", 0)
        if (System.currentTimeMillis() - at > maxAge) return null
        if (abs(p.getFloat("lat", 0f) - s.lat) > 0.05 || abs(p.getFloat("lng", 0f) - s.lng) > 0.05) return null
        return runCatching { parse(json, at) }.getOrNull()
    }

    fun isStale(ctx: Context, s: Settings) = cached(ctx, s, REFRESH_MS) == null

    /** Tarmoqdan oladi (fon oqimida chaqiring). Xato bo'lsa null. */
    fun fetchBlocking(ctx: Context, s: Settings): Forecast? = runCatching {
        val conn = URL(url(s.lat, s.lng)).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 8_000
        try {
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val now = System.currentTimeMillis()
            val f = parse(body, now)
            ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putString("json", body).putLong("at", now)
                .putFloat("lat", s.lat.toFloat()).putFloat("lng", s.lng.toFloat())
                .apply()
            f
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    /** Ekran yoqilganda: shu daqiqalar ichida yangilangan bo'lsa, qayta so'ralmaydi. */
    const val SCREEN_ON_MIN_MS = 5 * 60_000L
    private val screenOnBusy = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Faqat testlar uchun: tarmoq o'rniga chaqiriladi. */
    internal var testFetch: ((Settings) -> Unit)? = null

    /**
     * Telefon ekrani yoqilganda ob-havoni yangilaydi (5 daqiqadan eski bo'lsa).
     * Natija keshga yoziladi: blokirovka ekrani uni har soniyada o'qiydi, bildirishnoma ham yangilanadi.
     */
    fun refreshOnScreenOn(ctx: Context) {
        val s = Settings.load(ctx)
        if (!s.lockScreen || cached(ctx, s, SCREEN_ON_MIN_MS) != null) return
        testFetch?.let { it(s); return }
        if (!screenOnBusy.compareAndSet(false, true)) return
        val app = ctx.applicationContext
        Thread {
            try {
                if (fetchBlocking(app, s) != null) {
                    Handler(Looper.getMainLooper()).post { LockNotifier.refresh(app) }
                }
            } finally {
                screenOnBusy.set(false)
            }
        }.start()
    }

    fun fetchAsync(ctx: Context, s: Settings, done: (Forecast?) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val f = fetchBlocking(app, s)
            Handler(Looper.getMainLooper()).post { done(f) }
        }.start()
    }

    fun deg(v: Double): String {
        val r = v.roundToInt()
        return (if (r < 0) "−${-r}" else "$r") + "°"
    }

    fun describe(code: Int): String = when (code) {
        0 -> "Ochiq osmon"
        1 -> "Asosan ochiq"
        2 -> "Qisman bulutli"
        3 -> "Bulutli"
        45, 48 -> "Tuman"
        51, 53, 55 -> "Mayda yomg'ir"
        56, 57 -> "Muzli mayda yomg'ir"
        61 -> "Yengil yomg'ir"
        63 -> "Yomg'ir"
        65 -> "Kuchli yomg'ir"
        66, 67 -> "Muzli yomg'ir"
        71 -> "Yengil qor"
        73 -> "Qor"
        75 -> "Kuchli qor"
        77 -> "Qor donachalari"
        80, 81 -> "Jala"
        82 -> "Kuchli jala"
        85, 86 -> "Qor aralash jala"
        95 -> "Momaqaldiroq"
        96, 99 -> "Do'lli momaqaldiroq"
        else -> "—"
    }

    fun icon(code: Int): String = when (code) {
        0, 1 -> "☀️"
        2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫"
        in 51..67, 80, 81, 82 -> "🌧"
        in 71..77, 85, 86 -> "❄️"
        95, 96, 99 -> "⛈"
        else -> "🌡"
    }

    /** Bildirishnoma uchun qisqa satr: "−5° Bulutli". */
    fun short(f: Forecast) = "${deg(f.now.temp)} ${describe(f.now.code)}"
}
