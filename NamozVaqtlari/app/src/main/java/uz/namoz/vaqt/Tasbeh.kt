package uz.namoz.vaqt

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.InputType
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** Bitta zikr yoki sura: nomi, bir davradagi soni (0 — chegarasiz) va jami necha marta aytilgani. */
data class Zikr(val name: String, val target: Int, val count: Int)

/** Tasbeh ma'lumotlari: zikrlar ro'yxati va tanlangani. Ilova yopilsa ham saqlanadi. */
object TasbehStore {
    private const val FILE = "tasbeh"
    private val DEFAULTS = listOf(Zikr("Subhanalloh", 33, 0), Zikr("Alhamdulillah", 33, 0), Zikr("Allohu akbar", 33, 0))

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun list(ctx: Context): List<Zikr> {
        val p = prefs(ctx)
        val raw = p.getString("list", null)
        if (raw == null) {
            // 1.6 versiyadagi umumiy sanoq birinchi zikrga o'tkaziladi
            val old = p.getInt("count", 0)
            val l = DEFAULTS.toMutableList()
            if (old > 0) l[0] = l[0].copy(count = old)
            save(ctx, l)
            return l
        }
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                Zikr(o.getString("n"), o.optInt("t", 33), o.optInt("c", 0))
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: DEFAULTS
    }

    private fun save(ctx: Context, l: List<Zikr>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("n", it.name).put("t", it.target).put("c", it.count)) }
        prefs(ctx).edit().putString("list", a.toString()).remove("count").commit()
    }

    fun currentIndex(ctx: Context): Int = prefs(ctx).getInt("cur", 0).coerceIn(0, list(ctx).size - 1)

    fun current(ctx: Context): Zikr = list(ctx)[currentIndex(ctx)]

    fun select(ctx: Context, i: Int) {
        prefs(ctx).edit().putInt("cur", i).commit()
    }

    fun add(ctx: Context, name: String, target: Int) {
        val l = list(ctx) + Zikr(name, target, 0)
        save(ctx, l)
        select(ctx, l.size - 1)
    }

    fun edit(ctx: Context, i: Int, name: String, target: Int) {
        val l = list(ctx).toMutableList()
        if (i !in l.indices) return
        l[i] = l[i].copy(name = name, target = target)
        save(ctx, l)
    }

    fun delete(ctx: Context, i: Int) {
        val l = list(ctx).toMutableList()
        if (i !in l.indices || l.size <= 1) return
        l.removeAt(i)
        save(ctx, l)
        val cur = currentIndex(ctx)
        select(ctx, if (cur >= i && cur > 0) cur - 1 else cur)
    }

    /** Tanlangan zikrga +1; yangi qiymatni qaytaradi. */
    fun increment(ctx: Context): Zikr {
        val l = list(ctx).toMutableList()
        val i = currentIndex(ctx)
        l[i] = l[i].copy(count = l[i].count + 1)
        save(ctx, l)
        return l[i]
    }

    fun reset(ctx: Context, i: Int = currentIndex(ctx)) {
        val l = list(ctx).toMutableList()
        if (i !in l.indices) return
        l[i] = l[i].copy(count = 0)
        save(ctx, l)
    }

    /** Davrda nechanchi: 33 ga yetganda 33 ko'rinadi, keyingisida 1 dan boshlanadi. */
    fun inRound(z: Zikr): Int = when {
        z.target <= 0 -> z.count
        z.count > 0 && z.count % z.target == 0 -> z.target
        else -> z.count % z.target
    }
}

/** Zikr qo'shish va tahrirlash oynalari (ilovada ham, blokirovka ekranida ham). */
object ZikrDialogs {
    fun edit(a: Activity, index: Int?, onDone: () -> Unit) {
        val z = index?.let { TasbehStore.list(a).getOrNull(it) }
        val dp = a.resources.displayMetrics.density
        val name = EditText(a).apply {
            hint = "Masalan: Ixlos surasi, Salovat, Astag'firulloh"
            setText(z?.name ?: "")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val target = EditText(a).apply {
            hint = "Bir davrada necha marta (0 — chegarasiz)"
            setText((z?.target ?: 33).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * dp).toInt()
            setPadding(p, (8 * dp).toInt(), p, 0)
            addView(TextView(a).apply { text = "Zikr yoki sura nomi" })
            addView(name)
            addView(TextView(a).apply { text = "Bir davrada necha marta"; setPadding(0, (12 * dp).toInt(), 0, 0) })
            addView(target)
        }
        AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (z == null) "Yangi zikr" else "Zikrni tahrirlash")
            .setView(box)
            .setPositiveButton("Saqlash") { _, _ ->
                val n = name.text.toString().trim()
                if (n.isEmpty()) {
                    Toast.makeText(a, "Nomini yozing", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val t = target.text.toString().toIntOrNull()?.coerceIn(0, 100_000) ?: 33
                if (index == null) TasbehStore.add(a, n, t) else TasbehStore.edit(a, index, n, t)
                onDone()
            }
            .setNegativeButton("Bekor qilish", null)
            .show()
    }

    /** Ro'yxatdagi zikr ustiga bosib turilganda: tahrirlash, nolga tushirish, o'chirish. */
    fun menu(a: Activity, index: Int, onDone: () -> Unit) {
        val z = TasbehStore.list(a).getOrNull(index) ?: return
        AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("${z.name} · ${z.count} marta")
            .setItems(arrayOf("Tahrirlash", "Nolga tushirish", "O'chirish")) { _, which ->
                when (which) {
                    0 -> edit(a, index, onDone)
                    1 -> { TasbehStore.reset(a, index); onDone() }
                    2 -> {
                        if (TasbehStore.list(a).size <= 1) Toast.makeText(a, "Kamida bitta zikr qolishi kerak", Toast.LENGTH_SHORT).show()
                        else { TasbehStore.delete(a, index); onDone() }
                    }
                }
            }
            .show()
    }
}

/** Halqa: joriy davr qancha to'lganini ko'rsatadi. */
class TasbehRing @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var zikr: Zikr = Zikr("", 33, 0)
        set(v) { field = v; invalidate() }

    private val dp = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 14 * dp; color = 0x33FFFFFF
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 14 * dp; color = 0xFFFFFFFF.toInt(); strokeCap = Paint.Cap.ROUND
    }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-black", Typeface.NORMAL); textSize = 84 * dp
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE6EBF7.toInt(); textAlign = Paint.Align.CENTER; textSize = 18 * dp
    }
    private val box = RectF()

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height).toFloat()
        val pad = track.strokeWidth
        val l = (width - s) / 2 + pad
        val t = (height - s) / 2 + pad
        box.set(l, t, l + s - 2 * pad, t + s - 2 * pad)
        c.drawArc(box, 0f, 360f, false, track)
        val z = zikr
        val shown = TasbehStore.inRound(z)
        if (z.target > 0 && shown > 0) c.drawArc(box, -90f, 360f * shown / z.target, false, arc)
        val cx = width / 2f
        val cy = height / 2f
        val text = shown.toString()
        big.textSize = (if (text.length > 4) 56 else 84) * dp
        c.drawText(text, cx, cy + big.textSize * 0.3f, big)
        c.drawText(if (z.target > 0) "/ ${z.target}" else "marta", cx, cy + big.textSize * 0.3f + small.textSize * 1.6f, small)
    }
}

/**
 * Ekranga ikki marta bosilganda ochiladigan tasbeh oynasi.
 * Yuqoridagi ro'yxatdan zikr tanlanadi; oynaning istalgan boshqa joyiga bosish +1.
 */
class TasbehPanel(private val activity: Activity) {
    private val root: View = LayoutInflater.from(activity).inflate(R.layout.view_tasbeh, null)
    private val ring = root.findViewById<TasbehRing>(R.id.tRing)
    private val name = root.findViewById<TextView>(R.id.tName)
    private val total = root.findViewById<TextView>(R.id.tTotal)
    private val chips = root.findViewById<LinearLayout>(R.id.tChips)

    val isShown get() = root.visibility == View.VISIBLE
    var onHide: (() -> Unit)? = null

    init {
        root.visibility = View.GONE
        root.background = GlassBackground()
        activity.addContentView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.setOnClickListener { add() }
        root.findViewById<View>(R.id.tClose).setOnClickListener { hide() }
        // Tasodifan o'chib ketmasligi uchun: bosib turilganda nolga tushadi
        root.findViewById<View>(R.id.tReset).apply {
            setOnClickListener {
                Toast.makeText(activity, "Nolga tushirish uchun bosib turing", Toast.LENGTH_SHORT).show()
            }
            setOnLongClickListener {
                TasbehStore.reset(activity)
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                update()
                true
            }
        }
        root.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }
    }

    fun show() {
        update()
        root.visibility = View.VISIBLE
        root.alpha = 0f
        root.animate().alpha(1f).setDuration(150).start()
        root.requestApplyInsets()
    }

    fun hide() {
        root.visibility = View.GONE
        onHide?.invoke()
    }

    /** Ikki marta bosishni aniqlovchi: activity'ning dispatchTouchEvent'idan chaqiriladi. */
    val doubleTap = android.view.GestureDetector(activity, object : android.view.GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
            if (!isShown) show()
            return true
        }
    })

    fun add() {
        val z = TasbehStore.increment(activity)
        root.performHapticFeedback(
            if (z.target > 0 && z.count % z.target == 0) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP,
        )
        update()
    }

    private fun update() {
        val list = TasbehStore.list(activity)
        val cur = TasbehStore.currentIndex(activity)
        val z = list[cur]
        ring.zikr = z
        name.text = z.name
        total.text = "Jami: ${z.count} marta" + if (z.target > 0) " · ${z.count / z.target} davra" else ""
        ring.contentDescription = "${z.name}, ${z.count}"
        renderChips(list, cur)
    }

    private fun renderChips(list: List<Zikr>, cur: Int) {
        val dp = activity.resources.displayMetrics.density
        chips.removeAllViews()
        fun chip(text: String, on: Boolean, gap: Boolean) = TextView(activity).apply {
            this.text = text
            textSize = 14f
            gravity = Gravity.CENTER
            minHeight = (44 * dp).toInt()
            setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), 0)
            setBackgroundResource(if (on) R.drawable.glass_chip_on else R.drawable.glass_chip)
            setTextColor(if (on) 0xFF1A2440.toInt() else 0xFFFFFFFF.toInt())
            if (on) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { if (gap) marginStart = (8 * dp).toInt() }
        }
        list.forEachIndexed { i, z ->
            chips.addView(chip(z.name, i == cur, i > 0).apply {
                setOnClickListener { TasbehStore.select(activity, i); update() }
                setOnLongClickListener { ZikrDialogs.menu(activity, i) { update() }; true }
            })
        }
        chips.addView(chip("＋ Qo'shish", false, true).apply {
            contentDescription = "Yangi zikr qo'shish"
            setOnClickListener { ZikrDialogs.edit(activity, null) { update() } }
        })
        // Tanlangan zikr ko'rinadigan joyga aylantiriladi
        chips.post {
            val sel = chips.getChildAt(cur) ?: return@post
            (chips.parent as? android.widget.HorizontalScrollView)?.scrollTo(maxOf(0, sel.left - (20 * dp).toInt()), 0)
        }
    }
}
