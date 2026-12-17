package uz.namoz.vaqt

import android.content.Context
import android.graphics.Typeface

/** Hamma telefonda bir xil shrift (Telegram kabi Roboto), ilova ichiga joylangan. */
object Fonts {
    private var reg: Typeface? = null
    private var med: Typeface? = null

    fun regular(ctx: Context): Typeface = reg ?: ctx.resources.getFont(R.font.roboto_regular).also { reg = it }
    fun medium(ctx: Context): Typeface = med ?: ctx.resources.getFont(R.font.roboto_medium).also { med = it }
}

/** Asosiy matn rangi: sof oq emas, ko'zni charchatmaydigan yumshoq oq. */
const val TEXT = 0xFFEEF1F8.toInt()
