package uz.namoz.vaqt

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * "Shisha" dizayni foni: to'q ko'k ustida yumshoq rangli dog'lar va pastda to'lqin.
 * Har qanday ekran o'lchamiga moslashadi (o'lchamlar ekran eniga nisbatan).
 */
class GlassBackground : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wave = Path()

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        c.drawColor(0xFF1A2440.toInt())
        blob(c, w * 0.15f, h * 0.21f, w * 0.62f, 0xC03B5BDB.toInt())
        blob(c, w * 0.92f, h * 0.50f, w * 0.68f, 0xB30C8599.toInt())
        blob(c, w * 0.31f, h * 0.90f, w * 0.72f, 0x99862E9C.toInt())
        wave.reset()
        wave.moveTo(0f, h * 0.66f)
        wave.cubicTo(w * 0.31f, h * 0.59f, w * 0.64f, h * 0.73f, w, h * 0.64f)
        wave.lineTo(w, h)
        wave.lineTo(0f, h)
        wave.close()
        paint.shader = null
        paint.color = 0x8C0B1226.toInt()
        c.drawPath(wave, paint)
    }

    private fun blob(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        paint.shader = RadialGradient(x, y, r, intArrayOf(color, color and 0x00FFFFFF), floatArrayOf(0.35f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}
