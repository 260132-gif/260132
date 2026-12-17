package uz.namoz.vaqt

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

/** Tasbeh sanog'i: ilova yopilsa ham saqlanadi va keyingi safar davom etadi. */
object TasbehStore {
    private const val FILE = "tasbeh"
    const val ROUND = 33
    val DHIKR = listOf("Subhanalloh", "Alhamdulillah", "Allohu akbar")

    fun count(ctx: Context): Int = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt("count", 0)

    fun set(ctx: Context, n: Int) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putInt("count", n).apply()
    }

    fun dhikr(total: Int) = DHIKR[(total / ROUND) % DHIKR.size]
}

/** Halqa: joriy 33 talik davr qancha to'lganini ko'rsatadi. */
class TasbehRing @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var value = 0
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
        val inRound = value % TasbehStore.ROUND
        val sweep = if (value > 0 && inRound == 0) 360f else 360f * inRound / TasbehStore.ROUND
        if (sweep > 0) c.drawArc(box, -90f, sweep, false, arc)
        val cx = width / 2f
        val cy = height / 2f
        val shown = if (value > 0 && inRound == 0) TasbehStore.ROUND else inRound
        c.drawText(shown.toString(), cx, cy + big.textSize * 0.3f, big)
        c.drawText("/ ${TasbehStore.ROUND}", cx, cy + big.textSize * 0.3f + small.textSize * 1.6f, small)
    }
}

/**
 * Ekranga ikki marta bosilganda ochiladigan tasbeh oynasi.
 * Oynaning istalgan joyiga bosish +1; har 33 da kuchliroq tebranadi va zikr almashadi.
 */
class TasbehPanel(private val activity: Activity) {
    private val root: View = LayoutInflater.from(activity).inflate(R.layout.view_tasbeh, null)
    private val ring = root.findViewById<TasbehRing>(R.id.tRing)
    private val name = root.findViewById<TextView>(R.id.tName)
    private val total = root.findViewById<TextView>(R.id.tTotal)

    val isShown get() = root.visibility == View.VISIBLE

    init {
        root.visibility = View.GONE
        root.background = GlassBackground()
        activity.addContentView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.setOnClickListener { add() }
        root.findViewById<View>(R.id.tClose).setOnClickListener { hide() }
        // Tasodifan o'chib ketmasligi uchun: bosib turilganda nolga tushadi
        root.findViewById<View>(R.id.tReset).apply {
            setOnClickListener {
                android.widget.Toast.makeText(activity, "Nolga tushirish uchun bosib turing", android.widget.Toast.LENGTH_SHORT).show()
            }
            setOnLongClickListener {
                TasbehStore.set(activity, 0)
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

    var onHide: (() -> Unit)? = null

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
        val n = TasbehStore.count(activity) + 1
        TasbehStore.set(activity, n)
        root.performHapticFeedback(
            if (n % TasbehStore.ROUND == 0) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP,
        )
        update()
    }

    private fun update() {
        val n = TasbehStore.count(activity)
        ring.value = n
        // 33 ga yetganda shu zikr nomi qoladi, keyingi bosishda almashadi
        name.text = TasbehStore.dhikr(if (n > 0 && n % TasbehStore.ROUND == 0) n - 1 else n)
        total.text = "Jami: $n · ${n / TasbehStore.ROUND} davra"
        ring.contentDescription = "${name.text}, $n"
    }
}
