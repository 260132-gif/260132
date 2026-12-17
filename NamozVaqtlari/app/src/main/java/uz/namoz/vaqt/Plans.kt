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

    /** [slot] — namoz oralig'i (0..4, [Slots]); -1 — vaqt belgilanmagan. */
    data class Item(val text: String, val done: Boolean, val slot: Int = -1)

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
        return raw.lines().filter { it.length > 2 }.map { line ->
            // Yangi format: "0@2 matn" (2 — oraliq); eski: "0 matn"
            if (line.length > 4 && line[1] == '@' && line[3] == ' ') {
                Item(line.substring(4), line[0] == '1', line[2].digitToIntOrNull()?.takeIf { it in 0..4 } ?: -1)
            } else {
                Item(line.substring(2), line[0] == '1')
            }
        }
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

    /** Muharrir uchun: 0..4 — namoz oraliqlari, 5 — "Istalgan vaqtda" (oraliqsiz). */
    fun slotTexts(ctx: Context, date: LocalDate): List<String> {
        val list = items(ctx, date)
        return (0..5).map { k -> list.filter { (if (it.slot in 0..4) it.slot else 5) == k }.joinToString("\n") { it.text } }
    }

    /** Muharrirdan saqlash; avval bajarilgan ishlar belgisi saqlanib qoladi. */
    fun saveSlots(ctx: Context, date: LocalDate, texts: List<String>) {
        val doneBefore = items(ctx, date).filter { it.done }.map { it.text }.toMutableList()
        val list = texts.flatMapIndexed { k, t -> parse(t).map { Item(it, doneBefore.remove(it), if (k in 0..4) k else -1) } }
        write(ctx, date, list)
    }

    /** Tayyor ro'yxatni saqlash (oraliqlari bilan). */
    fun saveItems(ctx: Context, date: LocalDate, list: List<Item>) = write(ctx, date, list)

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
        else ed.putString(key(date), list.joinToString("\n") {
            (if (it.done) "1" else "0") + (if (it.slot in 0..4) "@${it.slot}" else "") + " " + it.text.replace('\n', ' ')
        })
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

/** Kunning namoz vaqtlari bo'yicha 5 oralig'i. */
object Slots {
    val NAMES = listOf("Bomdod – Peshin", "Peshin – Asr", "Asr – Shom", "Shom – Xufton", "Xuftondan keyin")
    /** Oraliq tugaydigan namoz ("...gacha"). */
    private val END_KIND = listOf(Kind.DHUHR, Kind.ASR, Kind.MAGHRIB, Kind.ISHA)
    val END_NAMES = listOf("Peshin", "Asr", "Shom", "Xufton")

    /** Hozirgi oraliq va uning tugash vaqti (oxirgisida null). */
    fun current(s: Schedule, now: ZonedDateTime, planDate: LocalDate): Pair<Int, ZonedDateTime?> {
        // Yarim tundan keyin (soat 4 gacha) hali kechagi kun — "Xuftondan keyin"
        if (now.toLocalDate() != planDate) return 4 to null
        val ends = END_KIND.map { k -> s.rows.firstOrNull { it.kind == k }?.time }
        for (i in ends.indices) {
            val e = ends[i] ?: continue
            if (now.isBefore(e)) return i to e
        }
        return 4 to null
    }
}
