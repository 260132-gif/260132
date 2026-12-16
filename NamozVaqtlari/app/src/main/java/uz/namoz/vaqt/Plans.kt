package uz.namoz.vaqt

import android.content.Context

/** Ertangi rejalar: har bir qator — bitta ish. */
object Plans {
    private const val FILE = "plans"

    fun text(ctx: Context): String =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("text", "") ?: ""

    fun items(ctx: Context): List<String> =
        text(ctx).lines().map { it.trim().removePrefix("•").removePrefix("-").trim() }.filter { it.isNotEmpty() }

    fun save(ctx: Context, text: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("text", text.trim()).apply()
    }

    fun clear(ctx: Context) = save(ctx, "")
}
