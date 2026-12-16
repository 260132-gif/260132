package uz.namoz.vaqt

import android.app.Activity
import android.app.KeyguardManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.time.ZonedDateTime
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/**
 * Telefon qulflangan paytda qulf ustida ko'rinadigan katta ekran.
 * Qulfni chetlab o'tmaydi: "Ochish" bosilganda telefonning o'z qulfi (PIN/barmoq izi) so'raladi.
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
        findViewById<View>(R.id.unlock).setOnClickListener { unlock() }
    }

    override fun onResume() {
        super.onResume()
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
            })
        } else {
            finish()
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
        text(R.id.lPlans, d.plans.take(8).joinToString("\n") { "•  $it" } + if (d.plans.size > 8) "\n…" else "")

        show(R.id.lScreen, d.screenMs != null)
        d.screenMs?.let { text(R.id.lScreen, "📱 Ekran vaqti bugun: ${ScreenTime.format(it)}") }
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
