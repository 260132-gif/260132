package uz.namoz.vaqt

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var settings: Settings
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 30_000)
        }
    }
    private var initializing = true

    private lateinit var placeView: TextView
    private lateinit var dateView: TextView
    private lateinit var nextTitle: TextView
    private lateinit var nextTime: TextView
    private lateinit var nextLeft: TextView
    private lateinit var rowsBox: LinearLayout
    private lateinit var citySpinner: Spinner
    private lateinit var methodSpinner: Spinner
    private lateinit var asrSpinner: Spinner
    private lateinit var lockSwitch: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.root)
        root.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }

        placeView = findViewById(R.id.place)
        dateView = findViewById(R.id.date)
        nextTitle = findViewById(R.id.nextTitle)
        nextTime = findViewById(R.id.nextTime)
        nextLeft = findViewById(R.id.nextLeft)
        rowsBox = findViewById(R.id.rows)
        citySpinner = findViewById(R.id.citySpinner)
        methodSpinner = findViewById(R.id.methodSpinner)
        asrSpinner = findViewById(R.id.asrSpinner)
        lockSwitch = findViewById(R.id.lockSwitch)

        settings = Settings.load(this)
        setupControls()
        findViewById<Button>(R.id.gpsButton).setOnClickListener { requestLocation() }

        if (settings.lockScreen && !LockNotifier.canNotify(this) && Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
        initializing = false
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
        LockNotifier.refresh(this)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun spinnerAdapter(items: List<String>) =
        ArrayAdapter(this, R.layout.spinner_item, items).apply {
            setDropDownViewResource(R.layout.spinner_dropdown_item)
        }

    private fun setupControls() {
        val cityNames = Cities.list.map { it.name } + listOf(GPS_LABEL)
        citySpinner.adapter = spinnerAdapter(cityNames)
        val idx = Cities.list.indexOfFirst { it.name == settings.placeName }
        citySpinner.setSelection(if (idx >= 0) idx else cityNames.lastIndex, false)
        citySpinner.onItemSelectedListener = onSelect { pos ->
            if (pos < Cities.list.size) {
                val c = Cities.list[pos]
                update(settings.copy(placeName = c.name, lat = c.lat, lng = c.lng, zone = ZoneId.of(Cities.ZONE)))
            } else if (Cities.list.none { it.name == settings.placeName }) {
                // allaqachon GPS joylashuv tanlangan
            } else {
                requestLocation()
            }
        }

        methodSpinner.adapter = spinnerAdapter(Method.entries.map { it.title })
        methodSpinner.setSelection(settings.method.ordinal, false)
        methodSpinner.onItemSelectedListener = onSelect { pos ->
            update(settings.copy(method = Method.entries[pos]))
        }

        asrSpinner.adapter = spinnerAdapter(listOf("Hanafiy (soya 2 barobar)", "Shofiiy (soya 1 barobar)"))
        asrSpinner.setSelection(if (settings.hanafi) 0 else 1, false)
        asrSpinner.onItemSelectedListener = onSelect { pos -> update(settings.copy(hanafi = pos == 0)) }

        lockSwitch.isChecked = settings.lockScreen
        lockSwitch.setOnCheckedChangeListener { _, checked ->
            update(settings.copy(lockScreen = checked))
            if (checked && !LockNotifier.canNotify(this) && Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            }
        }
    }

    private fun onSelect(block: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
            if (!initializing) block(pos)
        }
        override fun onNothingSelected(p: AdapterView<*>?) {}
    }

    private fun update(s: Settings) {
        if (s == settings) return
        settings = s
        s.save(this)
        render()
        LockNotifier.refresh(this)
    }

    private fun render() {
        val now = ZonedDateTime.now(settings.zone)
        val s = Timeline.build(settings, now)

        placeView.text = "📍 ${s.place}"
        dateView.text = formatDate(now)

        nextTitle.text = "Keyingi: ${s.next.kind.title}"
        nextTime.text = Timeline.fmt(s.next.time)
        nextLeft.text = "${Timeline.remaining(now, s.next.time)} qoldi"

        rowsBox.removeAllViews()
        for (e in s.rows) {
            val isNext = e == s.next
            val isCurrent = s.current?.let { it.kind == e.kind && it.time == e.time } == true
            rowsBox.addView(row(e, isNext, isCurrent))
        }
    }

    private fun row(e: Event, isNext: Boolean, isCurrent: Boolean): View {
        val dp = resources.displayMetrics.density
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
            when {
                isNext -> setBackgroundResource(R.drawable.row_next)
                isCurrent -> setBackgroundResource(R.drawable.row_current)
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = (4 * dp).toInt() }
        }
        val icon = TextView(this).apply {
            text = iconFor(e.kind)
            textSize = 20f
            setPadding(0, 0, (14 * dp).toInt(), 0)
        }
        val name = TextView(this).apply {
            text = e.kind.title
            textSize = 17f
            setTextColor(0xFFFFFFFF.toInt())
            if (isNext) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val time = TextView(this).apply {
            text = if (e.end != null) "${Timeline.fmt(e.time)} – ${Timeline.fmt(e.end)}" else Timeline.fmt(e.time)
            textSize = 18f
            setTextColor(if (isNext) 0xFFFFD27A.toInt() else 0xFFE6F2EE.toInt())
            setTypeface(Typeface.MONOSPACE, if (isNext) Typeface.BOLD else Typeface.NORMAL)
        }
        line.addView(icon)
        line.addView(name)
        line.addView(time)
        return line
    }

    private fun iconFor(k: Kind) = when (k) {
        Kind.TAHAJJUD -> "✨"
        Kind.FAJR -> "🌄"
        Kind.SUNRISE -> "☀️"
        Kind.DHUHR -> "🕛"
        Kind.ASR -> "🌤"
        Kind.MAGHRIB -> "🌇"
        Kind.ISHA -> "🌙"
    }

    private fun formatDate(now: ZonedDateTime): String {
        val greg = "${WEEKDAYS[now.dayOfWeek.value - 1]}, ${now.dayOfMonth}-${MONTHS[now.monthValue - 1].lowercase(Locale.ROOT)} ${now.year}"
        val hijri = runCatching {
            val h = HijrahDate.from(now.toLocalDate())
            "${h.get(ChronoField.DAY_OF_MONTH)} ${HIJRI[h.get(ChronoField.MONTH_OF_YEAR) - 1]} ${h.get(ChronoField.YEAR)} h."
        }.getOrNull()
        return if (hijri != null) "$greg\n$hijri" else greg
    }

    // ---- Joylashuv ----

    private fun requestLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
                REQ_LOC,
            )
            return
        }
        fetchLocation()
    }

    @SuppressLint("MissingPermission")
    private fun fetchLocation() {
        val lm = getSystemService(LocationManager::class.java)
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) {
            toast("Joylashuv (GPS) o'chirilgan. Uni yoqing yoki shaharni ro'yxatdan tanlang.")
            return
        }
        toast("Joylashuv aniqlanmoqda…")
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < 30 * 60_000) {
            applyLocation(last)
            return
        }
        if (Build.VERSION.SDK_INT >= 30) {
            lm.getCurrentLocation(providers.first(), null, mainExecutor) { loc ->
                if (loc != null) applyLocation(loc) else if (last != null) applyLocation(last)
                else toast("Joylashuvni aniqlab bo'lmadi")
            }
        } else {
            @Suppress("DEPRECATION")
            lm.requestSingleUpdate(providers.first(), { loc -> applyLocation(loc) }, Looper.getMainLooper())
        }
    }

    private fun applyLocation(loc: Location) {
        val name = GPS_LABEL + String.format(Locale.US, " (%.3f, %.3f)", loc.latitude, loc.longitude)
        update(settings.copy(placeName = name, lat = loc.latitude, lng = loc.longitude, zone = ZoneId.systemDefault()))
        initializing = true
        citySpinner.setSelection(Cities.list.size, false)
        initializing = false
        toast("Joylashuv saqlandi")
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQ_LOC -> if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) fetchLocation()
            else toast("Ruxsat berilmadi. Shaharni ro'yxatdan tanlang.")
            REQ_NOTIF -> {
                if (grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
                    toast("Bildirishnomaga ruxsat berilmasa, blokirovka ekranida ko'rinmaydi")
                }
                LockNotifier.refresh(this)
            }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    companion object {
        private const val REQ_LOC = 1
        private const val REQ_NOTIF = 2
        private const val GPS_LABEL = "Joriy joylashuv"
        private val WEEKDAYS = listOf("Dushanba", "Seshanba", "Chorshanba", "Payshanba", "Juma", "Shanba", "Yakshanba")
        private val MONTHS = listOf("Yanvar", "Fevral", "Mart", "Aprel", "May", "Iyun", "Iyul", "Avgust", "Sentabr", "Oktabr", "Noyabr", "Dekabr")
        private val HIJRI = listOf(
            "Muharram", "Safar", "Rabiul avval", "Rabiul oxir", "Jumodul avval", "Jumodul oxir",
            "Rajab", "Sha'bon", "Ramazon", "Shavvol", "Zulqa'da", "Zulhijja",
        )
    }
}
