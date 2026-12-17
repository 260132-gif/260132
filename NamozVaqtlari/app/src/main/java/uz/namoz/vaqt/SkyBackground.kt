package uz.namoz.vaqt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import java.time.Duration
import java.time.ZonedDateTime

/** Ilova fonlari: "Dinamik osmon" (standart) yoki "Shisha". */
object Themes {
    const val SKY = "sky"
    const val GLASS = "glass"
    val ALL = listOf(SKY to "Dinamik osmon", GLASS to "Shisha")

    fun background(ctx: Context): Drawable =
        if (Settings.load(ctx).theme == GLASS) GlassBackground() else SkyBackground(ctx.applicationContext)

    /** Fon "Dinamik osmon" bo'lsa, uni hozirgi vaqtga moslaydi. */
    fun tick(d: Drawable?) {
        (d as? SkyBackground)?.update()
    }
}

/**
 * "Dinamik osmon" foni: osmon rangi namoz vaqtlariga qarab silliq o'zgaradi.
 * Tun → (bomdod) → tong → (quyosh chiqishi) → kun → (shomdan oldin) → shom → (xufton) → tun.
 */
class SkyBackground(private val ctx: Context, private val clock: () -> ZonedDateTime? = { null }) : Drawable() {
    enum class Phase(val title: String) { TUN("Tun"), TONG("Tong"), KUN("Kun"), SHOM("Shom") }

    /** Har bir holat uchun osmon gradienti (yuqoridan pastga). */
    private val palettes = mapOf(
        Phase.TUN to intArrayOf(0xFF070B1E.toInt(), 0xFF101842.toInt(), 0xFF1B2558.toInt(), 0xFF263168.toInt(), 0xFF2E3A74.toInt()),
        Phase.TONG to intArrayOf(0xFF22306A.toInt(), 0xFF5A4A9A.toInt(), 0xFFC9728F.toInt(), 0xFFF2A97A.toInt(), 0xFFFFD9A0.toInt()),
        Phase.KUN to intArrayOf(0xFF1C4DA8.toInt(), 0xFF2D68C8.toInt(), 0xFF4685DE.toInt(), 0xFF66A2EA.toInt(), 0xFF8BBEF2.toInt()),
        Phase.SHOM to intArrayOf(0xFF2B2D6E.toInt(), 0xFF6B3F8C.toInt(), 0xFFD4617A.toInt(), 0xFFF6A04D.toInt(), 0xFFFFD27A.toInt()),
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hills = Path()
    private var times: DayTimes? = null
    private var timesKey: String? = null

    /** Joriy ranglar va bezaklar (oxirgi update() natijasi). */
    var colors: IntArray = palettes.getValue(Phase.KUN); private set
    var phase: Phase = Phase.KUN; private set
    private var night = 0f   // yulduzlar ko'rinishi 0..1
    private var glow = 0f    // ufqdagi quyosh nuri 0..1
    private var day = 0f     // kunduzgi quyosh 0..1
    private var key = ""

    init { update() }

    /** Hozirgi vaqtga moslaydi; o'zgarish bo'lsa qayta chizadi. */
    fun update() {
        val s = Settings.load(ctx)
        val now = clock() ?: testNow?.withZoneSameInstant(s.zone) ?: ZonedDateTime.now(s.zone)
        val date = now.toLocalDate()
        val tk = "$date|${s.lat}|${s.lng}|${s.method}|${s.hanafi}"
        if (tk != timesKey) {
            timesKey = tk
            times = PrayerCalc.compute(date, s.lat, s.lng, s.zone, s.method, s.hanafi)
        }
        apply(now, times!!)
    }

    private fun apply(now: ZonedDateTime, t: DayTimes) {
        val min = { z: ZonedDateTime -> Duration.between(t.fajr.toLocalDate().atStartOfDay(z.zone), z).toMinutes().toFloat() }
        val n = min(now)
        // Kalit nuqtalar: (vaqt daqiqada, holat)
        val keys = listOf(
            min(t.fajr) to Phase.TUN,
            min(t.sunrise) to Phase.TONG,
            min(t.sunrise) + 90 to Phase.KUN,
            min(t.sunset) - 75 to Phase.KUN,
            min(t.sunset) to Phase.SHOM,
            min(t.isha) to Phase.TUN,
        )
        var a = Phase.TUN; var b = Phase.TUN; var f = 0f
        if (n > keys.first().first && n < keys.last().first) {
            for (i in 0 until keys.size - 1) {
                val (t0, p0) = keys[i]; val (t1, p1) = keys[i + 1]
                if (n >= t0 && n < t1) { a = p0; b = p1; f = ((n - t0) / (t1 - t0)).coerceIn(0f, 1f); break }
            }
        }
        val pa = palettes.getValue(a); val pb = palettes.getValue(b)
        val c = IntArray(pa.size) { blend(pa[it], pb[it], f) }
        fun w(p: Phase) = (if (a == p) 1 - f else 0f) + (if (b == p) f else 0f)
        val newPhase = if (f < 0.5f) a else b
        val newKey = c.joinToString() + newPhase
        night = w(Phase.TUN); glow = w(Phase.TONG) + w(Phase.SHOM); day = w(Phase.KUN)
        phase = newPhase
        if (newKey != key) {
            key = newKey
            colors = c
            invalidateSelf()
        }
    }

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0 || h <= 0) return
        paint.color = Color.BLACK
        paint.shader = LinearGradient(0f, 0f, 0f, h * 0.62f, colors, floatArrayOf(0f, 0.3f, 0.55f, 0.8f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)

        // Yulduzlar
        if (night > 0.05f) {
            paint.shader = null
            val rnd = java.util.Random(7)
            repeat(60) {
                val x = rnd.nextFloat() * w
                val y = rnd.nextFloat() * h * 0.5f
                val r = (0.6f + rnd.nextFloat() * 1.4f) * w / 400f
                paint.color = Color.argb((night * (90 + rnd.nextInt(130))).toInt(), 255, 255, 255)
                c.drawCircle(x, y, r, paint)
            }
        }
        if (night > 0.25f) {
            // Oy
            val mx = w * 0.88f; val my = h * 0.055f; val mr = w * 0.04f
            radial(c, mx, my, mr * 4, Color.argb((night * 60).toInt(), 200, 215, 255))
            paint.shader = null
            paint.color = Color.argb((night * 235).toInt(), 245, 243, 225)
            c.drawCircle(mx, my, mr, paint)
        }
        // Ufqdagi quyosh (tong / shom)
        if (glow > 0.05f) {
            radial(c, w * 0.5f, h * 0.6f, w * 0.75f, Color.argb((glow * 200).toInt(), 255, 214, 130))
            radial(c, w * 0.5f, h * 0.6f, w * 0.2f, Color.argb((glow * 255).toInt(), 255, 243, 200))
        }
        // Kunduzgi quyosh
        if (day > 0.05f) {
            radial(c, w * 0.9f, h * 0.05f, w * 0.55f, Color.argb((day * 120).toInt(), 255, 255, 230))
            radial(c, w * 0.9f, h * 0.05f, w * 0.1f, Color.argb((day * 230).toInt(), 255, 252, 235))
        }

        // Tepaliklar (pastdagi matn o'qilishi uchun to'q)
        val hillTop = blend(0xFF3A1D45.toInt(), 0xFF101836.toInt(), night * 0.6f + day * 0.4f)
        val hillBottom = blend(0xFF1E1030.toInt(), 0xFF090D22.toInt(), night * 0.6f + day * 0.4f)
        hills.reset()
        hills.moveTo(0f, h * 0.64f)
        hills.cubicTo(w * 0.22f, h * 0.58f, w * 0.42f, h * 0.66f, w * 0.6f, h * 0.62f)
        hills.cubicTo(w * 0.78f, h * 0.58f, w * 0.9f, h * 0.63f, w, h * 0.61f)
        hills.lineTo(w, h); hills.lineTo(0f, h); hills.close()
        paint.color = Color.BLACK
        paint.shader = LinearGradient(0f, h * 0.6f, 0f, h, hillTop, hillBottom, Shader.TileMode.CLAMP)
        c.drawPath(hills, paint)
        paint.shader = null
    }

    private fun radial(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        paint.color = Color.BLACK
        paint.shader = RadialGradient(x, y, r, intArrayOf(color, color and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE

    companion object {
        /** Faqat testlar uchun: soatni almashtirish. */
        internal var testNow: ZonedDateTime? = null

        fun blend(a: Int, b: Int, f: Float): Int {
            val g = f.coerceIn(0f, 1f)
            fun ch(s: Int) = (((a shr s) and 0xFF) * (1 - g) + ((b shr s) and 0xFF) * g).toInt() shl s
            return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
        }
    }
}
