package uz.namoz.vaqt

import android.content.Context
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Kunlik rejalar. Kechqurun (uxlashdan oldin) ertangi kun uchun yoziladi,
 * ertasi kuni blokirovka ekranida "Bugungi rejalar" bo'lib chiqadi.
 *
 * Kun ertalab soat 4 da almashadi: tunda 01:00 da yozilgan rejalar ham
 * "ertaga" (ya'ni uyg'ongandan keyingi kun) uchun hisoblanadi.
 */
object Plans {
    private const val FILE = "plans"
    private const val DAY_START_HOUR = 4L
    private const val KEEP_DAYS = 30L

    data class Item(val text: String, val done: Boolean)

    data class Progress(val done: Int, val total: Int) {
        val percent: Int get() = if (total == 0) 0 else Math.round(done * 100f / total)
    }

    /** Hozir "bugun" hisoblangan kun. */
    fun today(now: ZonedDateTime = ZonedDateTime.now()): LocalDate = now.minusHours(DAY_START_HOUR).toLocalDate()

    /** Ilovada yoziladigan rejalar shu kun uchun. */
    fun tomorrow(now: ZonedDateTime = ZonedDateTime.now()): LocalDate = today(now).plusDays(1)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private fun key(date: LocalDate) = "d_$date"

    fun items(ctx: Context, date: LocalDate): List<Item> {
        migrate(ctx)
        val raw = prefs(ctx).getString(key(date), "") ?: ""
        return raw.lines().filter { it.length > 2 }.map { Item(it.substring(2), it[0] == '1') }
    }

    fun progress(ctx: Context, date: LocalDate): Progress {
        val list = items(ctx, date)
        return Progress(list.count { it.done }, list.size)
    }

    /** Matn ko'rinishi (tahrirlash uchun): har bir qator — bitta ish. */
    fun text(ctx: Context, date: LocalDate): String = items(ctx, date).joinToString("\n") { it.text }

    /** Matndan saqlaydi; avval bajarilgan deb belgilangan ishlar belgisi saqlanib qoladi. */
    fun saveText(ctx: Context, date: LocalDate, text: String) {
        val doneBefore = items(ctx, date).filter { it.done }.map { it.text }.toMutableList()
        val list = parse(text).map { t -> Item(t, doneBefore.remove(t)) }
        write(ctx, date, list)
    }

    fun toggle(ctx: Context, date: LocalDate, index: Int) {
        val list = items(ctx, date).toMutableList()
        if (index !in list.indices) return
        list[index] = list[index].copy(done = !list[index].done)
        write(ctx, date, list)
    }

    fun markAllDone(ctx: Context, date: LocalDate) =
        write(ctx, date, items(ctx, date).map { it.copy(done = true) })

    private fun parse(text: String): List<String> =
        text.lines().map { it.trim().removePrefix("•").removePrefix("-").trim() }.filter { it.isNotEmpty() }

    private fun write(ctx: Context, date: LocalDate, list: List<Item>) {
        val ed = prefs(ctx).edit()
        if (list.isEmpty()) ed.remove(key(date))
        else ed.putString(key(date), list.joinToString("\n") { (if (it.done) "1 " else "0 ") + it.text.replace('\n', ' ') })
        // Eski kunlarni tozalash
        val oldest = LocalDate.now().minusDays(KEEP_DAYS)
        for (k in prefs(ctx).all.keys) {
            if (k.startsWith("d_")) runCatching { if (LocalDate.parse(k.substring(2)).isBefore(oldest)) ed.remove(k) }
        }
        ed.commit()
    }

    /** 1.2 versiyadagi bitta "text" kaliti — ertangi kun rejalariga o'tkaziladi. */
    private fun migrate(ctx: Context) {
        val p = prefs(ctx)
        val old = p.getString("text", null) ?: return
        p.edit().remove("text").commit()
        if (old.isNotBlank()) write(ctx, tomorrow(), parse(old).map { Item(it, false) })
    }
}
