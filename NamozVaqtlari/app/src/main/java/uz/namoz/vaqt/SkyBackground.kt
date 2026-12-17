package uz.namoz.vaqt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Random
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Ilova fonlari: "Shahar osmoni" (standart) yoki "Shisha". */
object Themes {
    const val SKY = "sky"
    const val GLASS = "glass"
    val ALL = listOf(SKY to "Shahar osmoni + Naqsh", GLASS to "Shisha")

    fun background(ctx: Context): Drawable =
        if (Settings.load(ctx).theme == GLASS) GlassBackground() else SkyBackground(ctx.applicationContext)

    /** Ilova ichi foni: standart mavzuda "Naqsh". */
    fun appBackground(ctx: Context): Drawable =
        if (Settings.load(ctx).theme == GLASS) GlassBackground() else NaqshBackground(ctx.resources.displayMetrics.density)

    /** Fon osmon bo'lsa, uni hozirgi vaqtga moslaydi. */
    fun tick(d: Drawable?) {
        (d as? SkyBackground)?.update()
    }
}

/** Quyoshning osmondagi haqiqiy o'rni (NOAA formulalari). */
object Sun {
    data class Pos(val altitude: Double, val azimuth: Double)

    fun position(t: ZonedDateTime, lat: Double, lng: Double): Pos {
        val u = t.withZoneSameInstant(ZoneOffset.UTC)
        val hour = u.hour + u.minute / 60.0 + u.second / 3600.0
        val g = 2 * Math.PI / 365 * (u.dayOfYear - 1 + (hour - 12) / 24)
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
            0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val tst = hour * 60 + eq + 4 * lng
        val ha = Math.toRadians(tst / 4 - 180)
        val la = Math.toRadians(lat)
        val cz = (sin(la) * sin(decl) + cos(la) * cos(decl) * cos(ha)).coerceIn(-1.0, 1.0)
        val z = acos(cz)
        val ca = ((sin(la) * cz - sin(decl)) / (cos(la) * sin(z))).coerceIn(-1.0, 1.0)
        var az = Math.toDegrees(acos(ca))
        az = if (ha > 0) (az + 180) % 360 else (540 - az) % 360
        return Pos(90 - Math.toDegrees(z), az)
    }
}

/**
 * "Shahar osmoni": osmon va quyosh haqiqiy holatda (joy va vaqt bo'yicha hisoblanadi),
 * pastda gumbaz, minoralar va uylar silueti; kechasi yulduzlar, oy va derazalarda chiroq.
 */
class SkyBackground(private val ctx: Context, private val clock: () -> ZonedDateTime? = { null }) : Drawable() {
    enum class Phase(val title: String) { TUN("Tun"), TONG("Tong"), KUN("Kun"), SHOM("Shom") }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** Quyosh balandligi (daraja, ufqdan) va yo'nalishi (daraja, shimoldan soat yo'nalishida). */
    var altitude = 30.0; private set
    var azimuth = 180.0; private set
    var phase = Phase.KUN; private set
    private var key = ""

    init { update() }

    fun update() {
        val s = Settings.load(ctx)
        val now = clock() ?: testNow?.withZoneSameInstant(s.zone) ?: ZonedDateTime.now(s.zone)
        val p = Sun.position(now, s.lat, s.lng)
        altitude = p.altitude
        azimuth = p.azimuth
        phase = when {
            altitude < -6 -> Phase.TUN
            altitude < 8 -> if (azimuth < 180) Phase.TONG else Phase.SHOM
            else -> Phase.KUN
        }
        // Chorak daraja o'zgarganda qayta chizamiz (taxminan har 1–2 daqiqada)
        val k = "${Math.round(altitude * 4)}|${Math.round(azimuth * 2)}"
        if (k != key) {
            key = k
            invalidateSelf()
        }
    }

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0 || h <= 0) return
        val alt = altitude.toFloat()
        val hy = h * 0.64f // ufq
        val zen = lerp(ZEN, alt); val mid = lerp(MID, alt); val hor = lerp(HOR, alt)

        // Osmon
        paint.color = Color.BLACK
        paint.shader = LinearGradient(0f, 0f, 0f, hy, intArrayOf(zen, mid, hor), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)

        val sx = (((azimuth - 90) / 180).toFloat() * w).coerceIn(w * 0.06f, w * 0.94f)
        // Ufqqa yaqin joyda tezroq ko'tariladi, shunda past quyosh uylar ortida yo'qolib qolmaydi
        val sy = hy + h * 0.01f - h * (0.22f * kotlin.math.sqrt(max(min(alt, 30f), 0f) / 30f) + 0.13f * (min(max(alt - 30f, 0f), 45f) / 45f)) +
            (if (alt < 0) -alt * h * 0.01f else 0f)
        val low = ((1 - alt / 14f)).coerceIn(0f, 1f)

        // Yulduzlar va oy
        val night = ((-alt - 6) / 8).coerceIn(0f, 1f)
        if (night > 0f) {
            paint.shader = null
            val r = Random(11)
            repeat(110) {
                val x = r.nextFloat() * w; val y = r.nextFloat() * hy * 0.95f
                val rad = (r.nextFloat() * 1.3f + 0.3f) * w / 260f
                paint.color = Color.argb((night * (0.3f + r.nextFloat() * 0.7f) * 255).toInt(), 255, 255, 255)
                c.drawCircle(x, y, rad, paint)
            }
            val mx = w * 0.72f; val my = h * 0.52f; val mr = w * 0.045f
            radial(c, mx, my, mr * 6, Color.argb((night * 90).toInt(), 200, 215, 255))
            // Hilol: to'liq doiradan siljigan doirani kesib olamiz
            val layer = c.saveLayer(RectF(mx - mr * 2, my - mr * 2, mx + mr * 2, my + mr * 2), null)
            paint.shader = null
            paint.color = Color.argb((night * 255).toInt(), 246, 242, 222)
            c.drawCircle(mx, my, mr, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            paint.color = Color.BLACK
            c.drawCircle(mx + mr * 0.45f, my - mr * 0.2f, mr * 0.88f, paint)
            paint.xfermode = null
            c.restoreToCount(layer)
        }

        // Quyosh tomonidagi ufq nuri (botgandan keyin ham bir oz qoladi)
        if (alt > -10) {
            val k = ((alt + 10) / 10).coerceIn(0f, 1f) * low
            paint.color = Color.BLACK
            paint.shader = RadialGradient(
                sx, hy, w * 1.1f,
                intArrayOf(Color.argb((0.75f * k * 255).toInt(), 255, 150, 80), Color.argb((0.35f * k * 255).toInt(), 255, 120, 90), Color.argb(0, 255, 120, 90)),
                floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, w, hy + h * 0.03f, paint)
        }

        // Quyosh
        if (alt > -1.5f) {
            val sc = lerp(SUN, alt)
            val rr = w * (0.05f + 0.02f * low)
            paint.color = Color.BLACK
            paint.shader = RadialGradient(
                sx, sy, w * (0.55f - 0.15f * low),
                intArrayOf(alpha(sc, 0.9f), alpha(sc, 0.45f), alpha(sc, 0.12f), alpha(sc, 0f)),
                floatArrayOf(0f, 0.12f, 0.4f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, w, h, paint)
            c.save()
            c.clipRect(0f, 0f, w, hy + h * 0.02f)
            paint.shader = null
            paint.color = sc
            val flat = if (alt < 3) 0.88f else 1f
            c.drawOval(sx - rr, sy - rr * flat, sx + rr, sy + rr * flat, paint)
            paint.color = Color.argb(((1 - low * 0.7f) * 255).toInt(), 255, 247, 205)
            c.drawCircle(sx, sy, rr * 0.7f, paint)
            c.restore()
        }

        // Shahar silueti
        val dark = lerp(GROUND, alt)
        paint.shader = null
        paint.color = dark
        path.reset()
        path.moveTo(0f, h)
        path.lineTo(0f, hy + h * 0.02f)
        val r = Random(3)
        var x = 0f
        while (x < w) {
            val bw = w * (0.06f + r.nextFloat() * 0.08f)
            val bh = h * (0.03f + r.nextFloat() * 0.08f)
            val top = hy - bh + h * 0.06f
            path.lineTo(x, top); path.lineTo(x + bw, top)
            x += bw
        }
        path.lineTo(w, h); path.close()
        c.drawPath(path, paint)
        // Gumbaz va ikki minora
        val dx = w * 0.32f; val dr = w * 0.11f
        c.drawArc(RectF(dx - dr, hy - dr * 1.15f, dx + dr, hy + dr * 1.15f), 180f, 180f, true, paint)
        c.drawRect(dx - dr * 1.1f, hy, dx + dr * 1.1f, hy + h * 0.1f, paint)
        c.drawRect(dx - w * 0.005f, hy - dr * 1.15f - h * 0.03f, dx + w * 0.005f, hy - dr * 1.15f + 2f, paint)
        for (m in floatArrayOf(dx - dr * 1.6f, dx + dr * 1.6f)) {
            c.drawRect(m - w * 0.018f, hy - h * 0.13f, m + w * 0.018f, hy + h * 0.07f, paint)
            path.reset()
            path.moveTo(m - w * 0.026f, hy - h * 0.13f); path.lineTo(m, hy - h * 0.165f); path.lineTo(m + w * 0.026f, hy - h * 0.13f); path.close()
            c.drawPath(path, paint)
        }
        c.drawRect(0f, hy + h * 0.06f, w, h, paint)
        // Pastga qarab yanada to'qroq (matn o'qilishi uchun)
        paint.shader = LinearGradient(0f, hy + h * 0.06f, 0f, h, Color.argb(0, 0, 0, 0), Color.argb(90, 0, 0, 0), Shader.TileMode.CLAMP)
        c.drawRect(0f, hy + h * 0.06f, w, h, paint)
        paint.shader = null
        // Kechasi derazalarda chiroq
        val lights = ((-alt - 2) / 6).coerceIn(0f, 1f)
        if (lights > 0f) {
            val r2 = Random(9)
            val sz = w / 180f
            repeat(70) {
                paint.color = Color.argb(((0.5f + r2.nextFloat() * 0.5f) * lights * 255).toInt(), 255, 200 + r2.nextInt(40), 120)
                val lx = r2.nextFloat() * w; val ly = hy - h * 0.02f + r2.nextFloat() * h * 0.1f
                c.drawRect(lx, ly, lx + sz, ly + sz * 1.25f, paint)
            }
        }
    }

    private fun radial(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        paint.color = Color.BLACK
        paint.shader = RadialGradient(x, y, r, intArrayOf(color, color and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, paint)
        paint.shader = null
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE

    companion object {
        /** Faqat testlar uchun: soatni almashtirish. */
        internal var testNow: ZonedDateTime? = null

        // Quyosh balandligiga qarab ranglar: (daraja, rang)
        private val ZEN = arrayOf(-18f to 0xFF02040F, -12f to 0xFF070D2A, -6f to 0xFF141B47, -2f to 0xFF26336F, 2f to 0xFF3657A0, 8f to 0xFF2F64BF, 20f to 0xFF2463C9, 40f to 0xFF1F5CCC)
        private val MID = arrayOf(-18f to 0xFF0A1030, -12f to 0xFF0D1438, -6f to 0xFF2D2C63, -2f to 0xFF7A4F86, 1f to 0xFFC77A83, 4f to 0xFFD99C8A, 10f to 0xFF7DA8E0, 25f to 0xFF5C95E0)
        private val HOR = arrayOf(-18f to 0xFF18204A, -12f to 0xFF222A5A, -6f to 0xFF5A3A6C, -3f to 0xFFC2566A, 0f to 0xFFF2804C, 3f to 0xFFF9A964, 7f to 0xFFF2C994, 14f to 0xFFA9CBEF, 30f to 0xFF97C0EE)
        private val SUN = arrayOf(0f to 0xFFFF5A1F, 3f to 0xFFFF8C3A, 8f to 0xFFFFBE55, 16f to 0xFFFFD866, 30f to 0xFFFFE47E, 60f to 0xFFFFEFA8)
        private val GROUND = arrayOf(-12f to 0xFF05071A, -4f to 0xFF140F2C, 2f to 0xFF1F1733, 10f to 0xFF1A2238, 25f to 0xFF1D2840)

        private fun lerp(keys: Array<Pair<Float, Long>>, x: Float): Int {
            if (x <= keys.first().first) return keys.first().second.toInt()
            for (i in 0 until keys.size - 1) {
                val (a, ca) = keys[i]; val (b, cb) = keys[i + 1]
                if (x <= b) return blend(ca.toInt(), cb.toInt(), (x - a) / (b - a))
            }
            return keys.last().second.toInt()
        }

        private fun alpha(c: Int, a: Float) = (c and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)

        fun blend(a: Int, b: Int, f: Float): Int {
            val g = f.coerceIn(0f, 1f)
            fun ch(s: Int) = (((a shr s) and 0xFF) * (1 - g) + ((b shr s) and 0xFF) * g).toInt() shl s
            return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
        }
    }
}
