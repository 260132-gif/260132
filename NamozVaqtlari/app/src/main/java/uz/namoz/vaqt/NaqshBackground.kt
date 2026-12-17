package uz.namoz.vaqt

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Ilova ichi foni "Naqsh": to'q lojuvard gradient ustida juda xira geometrik naqsh
 * (to'rt uchli yulduz va 45° burilgan kvadrat — girih uslubida).
 */
class NaqshBackground(density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        val t = (44 * density).toInt().coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(t, t, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val u = t / 44f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Yulduz
        p.strokeWidth = 1f * u
        p.color = 0x383FC1C9
        val star = Path().apply {
            moveTo(22 * u, 4 * u); lineTo(27 * u, 17 * u); lineTo(40 * u, 22 * u); lineTo(27 * u, 27 * u)
            lineTo(22 * u, 40 * u); lineTo(17 * u, 27 * u); lineTo(4 * u, 22 * u); lineTo(17 * u, 17 * u); close()
        }
        c.drawPath(star, p)
        // Burilgan kvadrat
        p.strokeWidth = 0.8f * u
        p.color = 0x33E8C36A
        c.save()
        c.rotate(45f, 22 * u, 22 * u)
        c.drawRect(15 * u, 15 * u, 29 * u, 29 * u, p)
        c.restore()
        tilePaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        paint.shader = LinearGradient(0f, 0f, 0f, h, 0xFF14306E.toInt(), 0xFF0B1A45.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        c.drawRect(0f, 0f, w, h, tilePaint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}
