package uz.namoz.vaqt

import android.app.Activity
import android.app.KeyguardManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.time.ZonedDateTime
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/**
 * Telefon qulflangan paytda qulf ustida ko'rinadigan katta ekran.
 * Qulfni chetlab o'tmaydi: yuqoriga surilganda telefonning o'z qulfi (PIN/barmoq izi) so'raladi.
 */
class LockScreenActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        setContentView(R.layout.activity_lock)
        findViewById<View>(R.id.lockRoot).setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }
    }

    // ---- Yuqoriga surib ochish ----
    private var downX = 0f
    private var downY = 0f
    private var canSwipe = false
    private var dragging = false
    private var unlocking = false

    /** Ekran ochilganda strelka 3 marta sakraydi (cheksiz animatsiya batareyani yeydi). */
    private fun bounceArrow(left: Int = 3) {
        if (left <= 0) return
        // "Animatsiyalarni o'chirish" yoqilgan bo'lsa – harakatsiz (aks holda cheksiz tsikl)
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return
        val arrow = findViewById<View>(R.id.swipeArrow)
        val dp = resources.displayMetrics.density
        arrow.animate().translationY(-6 * dp).setDuration(700).withEndAction {
            arrow.animate().translationY(0f).setDuration(700).withEndAction {
                if (!isFinishing) bounceArrow(left - 1)
            }.start()
        }.start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val scroll = findViewById<View>(R.id.lScroll)
        val hint = findViewById<View>(R.id.swipeHint)
        val content = findViewById<View>(R.id.lockRoot)
        val moving = listOf(scroll, hint)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                dragging = false
                val loc = IntArray(2).also { hint.getLocationOnScreen(it) }
                // Pastki "suring" qismidan yoki ro'yxat oxirigacha aylantirilgan bo'lsa – istalgan joydan
                canSwipe = !unlocking && (ev.rawY >= loc[1] || !scroll.canScrollVertically(1))
            }
            MotionEvent.ACTION_MOVE -> if (canSwipe) {
                val dy = downY - ev.rawY
                val dx = Math.abs(ev.rawX - downX)
                if (!dragging && dy > ViewConfiguration.get(this).scaledTouchSlop && dy > dx) {
                    dragging = true
                    // Ichki ScrollView/tugmalarga bekor qilish yuboriladi
                    val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                }
                if (dragging) {
                    val d = dy.coerceAtLeast(0f)
                    for (v in moving) {
                        v.translationY = -d * 0.6f
                        v.alpha = (1f - d / content.height.coerceAtLeast(1)).coerceIn(0.3f, 1f)
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                val dy = downY - ev.rawY
                val need = minOf(content.height * 0.18f, 140 * resources.displayMetrics.density)
                if (ev.actionMasked == MotionEvent.ACTION_UP && dy >= need) {
                    unlocking = true
                    scroll.animate().translationY(-content.height * 0.25f).alpha(0f).setDuration(150).start()
                    hint.animate().translationY(-content.height * 0.25f).alpha(0f).setDuration(150)
                        .withEndAction { unlock() }.start()
                } else {
                    restore()
                }
                return true
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        if (unlocking) restore()
        bounceArrow()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = finish()
                override fun onDismissCancelled() = restore()
                override fun onDismissError() = restore()
            })
        } else {
            finish()
        }
    }

    /** PIN oynasi bekor qilinsa, ekran joyiga qaytadi. */
    private fun restore() {
        unlocking = false
        for (id in intArrayOf(R.id.lScroll, R.id.swipeHint)) {
            findViewById<View>(id).animate().translationY(0f).alpha(1f).setDuration(200).start()
        }
    }


    private fun render() {
        val d = LockData.load(this)
        val now = ZonedDateTime.now(d.settings.zone)
        val s = d.schedule

        text(R.id.lClock, Timeline.fmt(now))
        val hijri = runCatching {
            val h = HijrahDate.from(now.toLocalDate())
            " · ${h.get(ChronoField.DAY_OF_MONTH)} ${HIJRI[h.get(ChronoField.MONTH_OF_YEAR) - 1]}"
        }.getOrDefault("")
        text(R.id.lDate, "${WEEKDAYS[now.dayOfWeek.value - 1]}, ${now.dayOfMonth}-${MONTHS[now.monthValue - 1]}$hijri")
        text(R.id.lPlace, "📍 ${s.place}")

        text(R.id.lNextName, s.next.kind.title)
        text(R.id.lNextTime, Timeline.fmt(s.next.time))
        val sec = java.time.Duration.between(now, s.next.time).seconds.coerceAtLeast(0)
        text(R.id.lNextLeft, "%d:%02d:%02d qoldi".format(sec / 3600, sec % 3600 / 60, sec % 60))

        val rows = findViewById<LinearLayout>(R.id.lRows)
        rows.removeAllViews()
        for (e in s.rows) rows.addView(row(e, e == s.next))

        val wx = d.weather
        show(R.id.lWeather, wx != null)
        if (wx != null) {
            val day = wx.days.firstOrNull()
            text(
                R.id.lWeather,
                "${Weather.icon(wx.now.code)}  ${Weather.short(wx)}" +
                    (day?.let { "   ${Weather.deg(it.min)} … ${Weather.deg(it.max)}" } ?: ""),
            )
        }

        show(R.id.lPlansBox, d.plans.isNotEmpty())
        text(R.id.lPlansTitle, "📝 Bugungi rejalar · ${d.plansDone}/${d.plans.size}")
        // Faqat o'zgarganda qayta chiziladi (aks holda bosib turish har soniyada uzilib qoladi)
        val sig = "${d.planDate}|" + d.plans.joinToString("|") { "${it.done}${it.text}" }
        if (sig != plansSig) {
            plansSig = sig
            val box = findViewById<LinearLayout>(R.id.lPlans)
            box.removeAllViews()
            d.plans.forEachIndexed { i, item -> box.addView(planRow(d.planDate, i, item)) }
        }

        val screen = findViewById<TextView>(R.id.lScreen)
        show(R.id.lScreen, d.screenMs != null)
        d.screenMs?.let {
            if (d.screenOver) {
                screen.text = "⚠ Ekran vaqti: ${ScreenTime.withLimit(it, d.settings.screenLimitMin)} — cheklovdan oshdi"
                screen.setBackgroundResource(R.drawable.screen_over)
                screen.setTextColor(0xFFFFFFFF.toInt())
                screen.setTypeface(null, Typeface.BOLD)
            } else {
                screen.text = "📱 Ekran vaqti: ${ScreenTime.withLimit(it, d.settings.screenLimitMin)}"
                screen.background = null
                screen.setTextColor(0xFFB8D4CC.toInt())
                screen.setTypeface(null, Typeface.NORMAL)
            }
        }
    }

    private var plansSig = ""

    private fun planRow(date: java.time.LocalDate, index: Int, item: Plans.Item): View {
        val dp = resources.displayMetrics.density
        return TextView(this).apply {
            text = (if (item.done) "✓  " else "○  ") + item.text
            textSize = 16f
            minHeight = (44 * dp).toInt()
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(if (item.done) 0xFF8FB3A9.toInt() else 0xFFFFFFFF.toInt())
            paintFlags = if (item.done) paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
            else paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
            isLongClickable = true
            setOnLongClickListener {
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                Plans.toggle(this@LockScreenActivity, date, index)
                render()
                LockNotifier.refresh(this@LockScreenActivity)
                true
            }
        }
    }

    private fun row(e: Event, isNext: Boolean): View {
        val dp = resources.displayMetrics.density
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * dp).toInt(), (7 * dp).toInt(), (14 * dp).toInt(), (7 * dp).toInt())
            if (isNext) setBackgroundResource(R.drawable.row_next)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val color = if (isNext) 0xFFFFD27A.toInt() else 0xFFE6F2EE.toInt()
        line.addView(TextView(this).apply {
            text = e.kind.title
            textSize = 16f
            setTextColor(color)
            if (isNext) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        line.addView(TextView(this).apply {
            text = if (e.end != null) "${Timeline.fmt(e.time)} – ${Timeline.fmt(e.end)}" else Timeline.fmt(e.time)
            textSize = 16f
            setTextColor(color)
            setTypeface(Typeface.MONOSPACE, if (isNext) Typeface.BOLD else Typeface.NORMAL)
        })
        return line
    }

    private fun text(id: Int, t: String) {
        findViewById<TextView>(id).text = t
    }

    private fun show(id: Int, visible: Boolean) {
        findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
    }

    companion object {
        private val WEEKDAYS = listOf("Dushanba", "Seshanba", "Chorshanba", "Payshanba", "Juma", "Shanba", "Yakshanba")
        private val MONTHS = listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr")
        private val HIJRI = listOf(
            "Muharram", "Safar", "Rabiul avval", "Rabiul oxir", "Jumodul avval", "Jumodul oxir",
            "Rajab", "Sha'bon", "Ramazon", "Shavvol", "Zulqa'da", "Zulhijja",
        )
    }
}
