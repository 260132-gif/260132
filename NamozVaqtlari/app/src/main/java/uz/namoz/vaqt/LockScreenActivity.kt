package uz.namoz.vaqt

import android.app.Activity
import android.app.KeyguardManager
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
        findViewById<View>(R.id.lockRoot).background = Themes.background(this)
        EdgeToEdge.apply(this, findViewById(R.id.lockRoot))
        tasbeh = TasbehPanel(this)
    }

    private lateinit var tasbeh: TasbehPanel

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (tasbeh.isShown) tasbeh.hide() else @Suppress("DEPRECATION") super.onBackPressed()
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
        // Tasbeh ochiq bo'lsa – bosishlar sanoqqa ketadi
        if (tasbeh.isShown) return super.dispatchTouchEvent(ev)
        if (!dragging) tasbeh.doubleTap.onTouchEvent(ev)
        if (tasbeh.isShown) return true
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
        // Birinchi kadr darhol yangi vaqt bilan chizilsin (eski soat ko'rinib qolmasin)
        handler.removeCallbacks(ticker)
        render()
        handler.postDelayed(ticker, 1_000)
        Weather.refreshOnScreenOn(this)
        bounceArrow()
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        // Ekran o'chganda qayta chaqiriladi: keyingi yoqilishga tayyorlab qo'yamiz
        render()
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
        Themes.tick(findViewById<View>(R.id.lockRoot).background)
        tasbeh.tick()

        text(R.id.lClock, Timeline.fmt(now))
        text(R.id.lDate, "${WEEKDAYS[now.dayOfWeek.value - 1]}, ${now.dayOfMonth}-${MONTHS[now.monthValue - 1]}")
        val hijri = runCatching {
            val h = HijrahDate.from(now.toLocalDate())
            "${h.get(ChronoField.DAY_OF_MONTH)} ${HIJRI[h.get(ChronoField.MONTH_OF_YEAR) - 1]} ${h.get(ChronoField.YEAR)} · "
        }.getOrDefault("")
        text(R.id.lPlace, hijri + s.place)

        // Namoz chiplari (tahajjud alohida kartada)
        val chipsSig = s.rows.joinToString("|") { "${it.kind}${Timeline.fmt(it.time)}" } + "|" + s.next.kind
        if (chipsSig != this.chipsSig) {
            this.chipsSig = chipsSig
            val chips = findViewById<LinearLayout>(R.id.lChips)
            chips.removeAllViews()
            s.rows.filter { it.kind != Kind.TAHAJJUD }.forEachIndexed { i, e -> chips.addView(chip(e, e == s.next, i > 0)) }
        }

        // Keyingi vaqtgacha qolgan
        val left = java.time.Duration.between(now, s.next.time).seconds.coerceAtLeast(0)
        text(R.id.lNextName, "${s.next.kind.title.substringBefore(" ·")}gacha")
        val mins = (left + 59) / 60
        text(R.id.lNextLeft, if (mins >= 60) "${mins / 60} s ${mins % 60} daq" else "$mins daq")
        val tah = s.rows.firstOrNull { it.kind == Kind.TAHAJJUD }
        text(
            R.id.lNextTime,
            if (s.next.kind == Kind.TAHAJJUD || tah == null) "Soat ${Timeline.fmt(s.next.time)} da"
            else "Tahajjud ${Timeline.fmt(tah.time)}",
        )

        // Ob-havo
        val wx = d.weather
        show(R.id.lWeather, wx != null)
        if (wx != null) {
            val day = wx.days.firstOrNull()
            val upd = java.time.Instant.ofEpochMilli(wx.fetchedAt).atZone(d.settings.zone)
            text(R.id.lWxPlace, "${d.settings.placeName.substringBefore(" ")} · ${Timeline.fmt(upd)}")
            text(R.id.lWxTemp, Weather.deg(wx.now.temp))
            text(R.id.lWxText, Weather.describe(wx.now.code) + (day?.let { " · ${Weather.deg(it.max)} / ${Weather.deg(it.min)}" } ?: ""))
        }

        // Bugungi rejalar
        show(R.id.lPlansBox, d.plans.isNotEmpty())
        text(R.id.lPlansTitle, "${d.plansDone}/${d.plans.size} bajarildi")
        // Faqat o'zgarganda qayta chiziladi (aks holda bosib turish har soniyada uzilib qoladi)
        val (slot, slotEnd) = Slots.current(s, now, d.planDate)
        val sig = "${d.planDate}|$slot|" + d.plans.joinToString("|") { "${it.done}${it.slot}${it.text}" }
        if (sig != plansSig) {
            plansSig = sig
            buildPlans(d, slot)
        }
        slotLeft?.text = slotEnd?.let {
            val m = (java.time.Duration.between(now, it).seconds.coerceAtLeast(0) + 59) / 60
            "${Slots.END_NAMES[slot]}gacha " + if (m >= 60) "${m / 60} s ${m % 60} daq" else "$m daq"
        } ?: ""

        // Ekran vaqti: cheklovdan oshsa qizil
        val screen = findViewById<TextView>(R.id.lScreen)
        show(R.id.lScreen, d.screenMs != null)
        d.screenMs?.let {
            if (d.screenOver) {
                screen.text = "⚠ Ekran vaqti cheklovdan oshdi: ${ScreenTime.short(it)} / ${ScreenTime.short(d.screenLimitMs)}"
                screen.setBackgroundResource(R.drawable.screen_over)
                screen.setTextColor(TEXT)
                screen.typeface = Fonts.medium(this)
            } else {
                screen.text = "Ekran vaqti: ${ScreenTime.withLimit(it, d.settings.screenLimitMin)}"
                screen.background = null
                screen.setTextColor(0xFFE6EBF7.toInt())
                screen.typeface = Fonts.regular(this)
            }
        }
    }

    private var plansSig = ""
    private var chipsSig = ""

    private fun chip(e: Event, isNext: Boolean, gap: Boolean): View {
        val dp = resources.displayMetrics.density
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
            setBackgroundResource(if (isNext) R.drawable.glass_chip_on else R.drawable.glass_chip)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (gap) marginStart = (6 * dp).toInt()
            }
            val dark = 0xFF1A2440.toInt()
            addView(TextView(context).apply {
                text = CHIP_NAMES[e.kind] ?: e.kind.title
                gravity = Gravity.CENTER
                textSize = 11f
                maxLines = 1
                setTextColor(if (isNext) dark else 0xFFDFE6F5.toInt())
                if (isNext) typeface = Fonts.medium(context)
            })
            addView(TextView(context).apply {
                text = Timeline.fmt(e.time)
                gravity = Gravity.CENTER
                textSize = 14f
                maxLines = 1
                setTextColor(if (isNext) dark else TEXT)
                typeface = Fonts.medium(context)
                fontFeatureSettings = "tnum"
            })
        }
    }

    private var slotLeft: TextView? = null

    /** Rejalar namoz oraliqlari bo'yicha: hozirgisi sariq ramkada, o'tganlari xira. */
    private fun buildPlans(d: LockData, cur: Int) {
        val box = findViewById<LinearLayout>(R.id.lPlans)
        box.removeAllViews()
        slotLeft = null
        val dp = resources.displayMetrics.density
        val indexed = d.plans.withIndex().toList()
        // Oraliq belgilanmagan rejalar (eski usul) — oddiy ro'yxat
        val free = indexed.filter { it.value.slot !in 0..4 }
        if (free.isNotEmpty() && free.size != indexed.size) {
            val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            sectionHeader(wrap, "Istalgan vaqtda", "${free.count { it.value.done }}/${free.size}", 0xFFAEB8D6.toInt())
            box.addView(wrap)
        }
        free.forEach { box.addView(planRow(d.planDate, it.index, it.value)) }
        for (slot in 0..4) {
            val list = indexed.filter { it.value.slot == slot }
            if (list.isEmpty()) continue
            val done = list.count { it.value.done }
            val past = slot < cur
            if (slot == cur) {
                val frame = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(R.drawable.plan_now)
                    setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (2 * dp).toInt())
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = (6 * dp).toInt() }
                }
                val left = sectionHeader(frame, "● Hozir: ${Slots.NAMES[slot]}", "", 0xFFFFD77A.toInt())
                slotLeft = left
                list.forEach { frame.addView(planRow(d.planDate, it.index, it.value)) }
                box.addView(frame)
            } else {
                val wrap = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    alpha = if (past) 0.6f else 1f
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = (6 * dp).toInt() }
                }
                sectionHeader(wrap, Slots.NAMES[slot], if (done == list.size) "✓ $done/${list.size}" else "$done/${list.size}", 0xFFAEB8D6.toInt())
                // O'tgan va to'liq bajarilgan oraliq — faqat sarlavha
                if (!(past && done == list.size)) list.forEach { wrap.addView(planRow(d.planDate, it.index, it.value)) }
                box.addView(wrap)
            }
        }
    }

    /** Oraliq sarlavhasi; o'ng tomondagi matn maydonini qaytaradi. */
    private fun sectionHeader(parent: LinearLayout, title: String, right: String, color: Int): TextView {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply {
            text = title; textSize = 12.5f; setTextColor(color); typeface = Fonts.medium(context)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val r = TextView(this).apply { text = right; textSize = 12f; setTextColor(color) }
        row.addView(r)
        parent.addView(row)
        return r
    }

    private fun planRow(date: java.time.LocalDate, index: Int, item: Plans.Item): View {
        val dp = resources.displayMetrics.density
        return TextView(this).apply {
            text = item.text
            textSize = 14.5f
            minHeight = (38 * dp).toInt()
            gravity = Gravity.CENTER_VERTICAL
            compoundDrawablePadding = (10 * dp).toInt()
            setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (item.done) R.drawable.ic_check_on else R.drawable.ic_check_off, 0, 0, 0,
            )
            setTextColor(if (item.done) 0xFFC9D2E8.toInt() else TEXT)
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

    private fun text(id: Int, t: String) {
        findViewById<TextView>(id).text = t
    }

    private fun show(id: Int, visible: Boolean) {
        findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
    }

    companion object {
        private val WEEKDAYS = listOf("Dushanba", "Seshanba", "Chorshanba", "Payshanba", "Juma", "Shanba", "Yakshanba")
        private val MONTHS = listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr")
        private val CHIP_NAMES = mapOf(Kind.SUNRISE to "Quyosh", Kind.MAGHRIB to "Shom")
        private val HIJRI = listOf(
            "Muharram", "Safar", "Rabiul avval", "Rabiul oxir", "Jumodul avval", "Jumodul oxir",
            "Rajab", "Sha'bon", "Ramazon", "Shavvol", "Zulqa'da", "Zulhijja",
        )
    }
}
