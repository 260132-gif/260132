package uz.namoz.vaqt

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings as AndroidSettings
import android.widget.EditText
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
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var settings: Settings
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            // Soat har daqiqada yangilanadi
            val minute = System.currentTimeMillis() / 60_000
            if (minute != lastMinute) {
                lastMinute = minute
                render()
                tasbeh.tick()
            }
            handler.postDelayed(this, 1_000)
        }
    }
    private var initializing = true

    private lateinit var placeView: TextView
    private lateinit var clockView: TextView
    private lateinit var tasbeh: TasbehPanel

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (!tasbeh.isShown) {
            tasbeh.doubleTap.onTouchEvent(ev)
            if (tasbeh.isShown) return true
        }
        return super.dispatchTouchEvent(ev)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (tasbeh.isShown) tasbeh.hide() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    /** Har bir zikr necha marta aytilgani. */
    private fun renderTasbeh() {
        val list = TasbehStore.list(this)
        val cur = TasbehStore.currentIndex(this)
        val box = findViewById<LinearLayout>(R.id.tasbehList)
        box.removeAllViews()
        val dp = resources.displayMetrics.density
        list.forEachIndexed { i, z ->
            box.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                minimumHeight = (48 * dp).toInt()
                setPadding((12 * dp).toInt(), 0, (12 * dp).toInt(), 0)
                if (i == cur) setBackgroundResource(R.drawable.row_current)
                addView(TextView(context).apply {
                    text = (if (i == cur) "● " else "") + z.name
                    textSize = 16f
                    setTextColor(TEXT)
                    if (i == cur) typeface = Fonts.medium(context)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(TextView(context).apply {
                    text = "${z.count} marta"
                    textSize = 16f
                    setTextColor(0xFFE6EBF7.toInt())
                    typeface = Fonts.medium(context)
                })
                setOnClickListener {
                    TasbehStore.select(this@MainActivity, i)
                    tasbeh.show()
                }
                setOnLongClickListener { ZikrDialogs.menu(this@MainActivity, i) { renderTasbeh() }; true }
            })
        }
    }
    private var lastMinute = -1L
    private lateinit var dateView: TextView
    private lateinit var nextTitle: TextView
    private lateinit var nextTime: TextView
    private lateinit var nextLeft: TextView
    private lateinit var rowsBox: LinearLayout
    private lateinit var regionSpinner: Spinner
    private lateinit var citySpinner: Spinner
    private val plansEdits = mutableListOf<EditText>()
    private var plansDate: java.time.LocalDate = Plans.tomorrow()
    private lateinit var plansStatus: TextView
    private lateinit var screenText: TextView
    private lateinit var screenButton: Button
    private lateinit var overlaySwitch: Switch
    private lateinit var lockChecks: LinearLayout
    private lateinit var lockSummary: TextView
    private lateinit var methodSpinner: Spinner
    private lateinit var asrSpinner: Spinner
    private lateinit var lockSwitch: Switch
    private lateinit var wxTop: View
    private lateinit var wxTemp: TextView
    private lateinit var wxPhrase: TextView
    private lateinit var wxDetails: TextView
    private lateinit var wxDays: LinearLayout
    private lateinit var wxStatus: TextView
    private var wxLoading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        window.setBackgroundDrawable(Themes.appBackground(this))
        EdgeToEdge.apply(this, findViewById(R.id.root))
        clockView = findViewById(R.id.clock)
        tasbeh = TasbehPanel(this).also { it.onHide = { renderTasbeh() } }
        findViewById<Button>(R.id.tasbehOpen).setOnClickListener { tasbeh.show() }
        findViewById<Button>(R.id.tasbehAdd).setOnClickListener { ZikrDialogs.edit(this, null) { renderTasbeh() } }

        placeView = findViewById(R.id.place)
        dateView = findViewById(R.id.date)
        nextTitle = findViewById(R.id.nextTitle)
        nextTime = findViewById(R.id.nextTime)
        nextLeft = findViewById(R.id.nextLeft)
        rowsBox = findViewById(R.id.rows)
        regionSpinner = findViewById(R.id.regionSpinner)
        citySpinner = findViewById(R.id.citySpinner)
        buildPlanFields()
        plansStatus = findViewById(R.id.plansStatus)
        screenText = findViewById(R.id.screenText)
        screenButton = findViewById(R.id.screenButton)
        overlaySwitch = findViewById(R.id.overlaySwitch)
        lockChecks = findViewById(R.id.lockChecks)
        lockSummary = findViewById(R.id.lockSummary)
        overlaySwitch.isChecked = Settings.load(this).lockOverlay
        overlaySwitch.setOnCheckedChangeListener { _, on ->
            update(settings.copy(lockOverlay = on))
            renderLockChecks()
        }
        findViewById<Button>(R.id.lockTest).setOnClickListener {
            startActivity(Intent(this, LockScreenActivity::class.java))
        }
        fillPlanFields()
        findViewById<Button>(R.id.plansSave).setOnClickListener { savePlans() }
        findViewById<Button>(R.id.plansClear).setOnClickListener {
            plansEdits.forEach { it.setText("") }
            savePlans()
        }
        screenButton.setOnClickListener {
            runCatching { startActivity(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS)) }
                .onFailure { toast("Sozlamalarni ochib bo'lmadi") }
        }
        methodSpinner = findViewById(R.id.methodSpinner)
        asrSpinner = findViewById(R.id.asrSpinner)
        lockSwitch = findViewById(R.id.lockSwitch)
        wxTop = findViewById(R.id.wxTop)
        wxTemp = findViewById(R.id.wxTemp)
        wxPhrase = findViewById(R.id.wxPhrase)
        wxDetails = findViewById(R.id.wxDetails)
        wxDays = findViewById(R.id.wxDays)
        wxStatus = findViewById(R.id.wxStatus)
        findViewById<View>(R.id.wxCard).setOnClickListener { loadWeather(force = true) }

        settings = Settings.load(this)
        setupControls()
        setupScreenLimit()
        setupTheme()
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
        loadWeather(force = false)
        renderScreenTime()
        renderPlansStatus()
        renderLockChecks()
        renderTasbeh()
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
        val regionNames = Places.regions.map { it.name } + listOf(GPS_LABEL)
        regionSpinner.adapter = spinnerAdapter(regionNames)
        val found = Places.find(settings.region, settings.placeName)
        val isGps = settings.region.isEmpty()
        val rIdx = when {
            isGps -> regionNames.lastIndex
            found != null -> found.first
            else -> 0
        }
        regionSpinner.setSelection(rIdx, false)
        fillPlaces(if (isGps) -1 else rIdx, found?.second ?: 0)

        regionSpinner.onItemSelectedListener = onSelect { pos ->
            if (pos >= Places.regions.size) {
                if (settings.region.isNotEmpty()) requestLocation()
                citySpinner.visibility = View.GONE
            } else if (Places.regions[pos].name != settings.region) {
                fillPlaces(pos, 0)
                choosePlace(pos, 0)
            } else {
                citySpinner.visibility = View.VISIBLE
            }
        }
        citySpinner.onItemSelectedListener = onSelect { pos ->
            val r = regionSpinner.selectedItemPosition
            if (r < Places.regions.size) choosePlace(r, pos)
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
            renderLockChecks()
            if (checked && !LockNotifier.canNotify(this) && Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            }
        }
    }

    private fun fillPlaces(region: Int, select: Int) {
        if (region < 0) {
            citySpinner.visibility = View.GONE
            return
        }
        citySpinner.visibility = View.VISIBLE
        citySpinner.adapter = spinnerAdapter(Places.regions[region].places.map { it.name })
        citySpinner.setSelection(select, false)
    }

    private fun choosePlace(region: Int, index: Int) {
        val r = Places.regions[region]
        val p = r.places.getOrNull(index) ?: return
        if (r.name == settings.region && p.name == settings.placeName) return
        update(settings.copy(region = r.name, placeName = p.name, lat = p.lat, lng = p.lng, zone = ZoneId.of(Places.ZONE)))
    }

    private fun savePlans() {
        Plans.saveSlots(this, plansDate, plansEdits.map { it.text.toString() })
        LockNotifier.refresh(this)
        renderPlansStatus()
        toast(if (Plans.items(this, plansDate).isEmpty()) "Rejalar tozalandi" else "Saqlandi — ertaga blokirovka ekranida chiqadi")
    }

    /** Har bir namoz oralig'i uchun sarlavha va yozish maydoni. */
    private fun buildPlanFields() {
        val box = findViewById<LinearLayout>(R.id.plansSlots)
        val dp = resources.displayMetrics.density
        for (k in 0..5) {
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (12 * dp).toInt(), 0, (4 * dp).toInt())
            }
            head.addView(TextView(this).apply {
                text = if (k < 5) Slots.NAMES[k] else "Istalgan vaqtda"
                textSize = 14f
                setTextColor(TEXT)
                typeface = Fonts.medium(context)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            head.addView(TextView(this).apply {
                tag = "slotTime$k"
                textSize = 13f
                setTextColor(0xFFBAC4E2.toInt())
                fontFeatureSettings = "tnum"
            })
            box.addView(head)
            val e = EditText(this).apply {
                setBackgroundResource(R.drawable.input)
                gravity = android.view.Gravity.TOP or android.view.Gravity.START
                hint = if (k < 5) "Reja yozing…" else "Vaqti muhim bo'lmagan ishlar"
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                minLines = 1
                setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
                setTextColor(TEXT)
                setHintTextColor(0xFF8A96B8.toInt())
                textSize = 16f
            }
            plansEdits.add(e)
            box.addView(e, LinearLayout.LayoutParams(-1, -2))
        }
    }

    /** Maydonlarni saqlangan rejalar bilan to'ldiradi; sarlavhalarda ertangi namoz vaqtlari. */
    private fun fillPlanFields() {
        Plans.slotTexts(this, plansDate).forEachIndexed { k, t -> plansEdits[k].setText(t) }
        val s = Settings.load(this)
        val t = PrayerCalc.compute(plansDate, s.lat, s.lng, s.zone, s.method, s.hanafi)
        val f = Timeline::fmt
        val times = listOf(
            "${f(t.fajr)} – ${f(t.dhuhr)}", "${f(t.dhuhr)} – ${f(t.asr)}", "${f(t.asr)} – ${f(t.sunset)}",
            "${f(t.sunset)} – ${f(t.isha)}", "${f(t.isha)} dan", "",
        )
        val box = findViewById<LinearLayout>(R.id.plansSlots)
        times.forEachIndexed { k, v -> box.findViewWithTag<TextView>("slotTime$k")?.text = v }
    }

    private fun dayName(d: java.time.LocalDate) =
        "${d.dayOfMonth}-${MONTHS[d.monthValue - 1].lowercase(Locale.ROOT)}"

    private fun renderPlansStatus() {
        // Kun almashgan bo'lsa (ilova ochiq qolib ketgan), muharrirni yangi "ertaga"ga o'tkazamiz
        val tomorrow = Plans.tomorrow()
        if (tomorrow != plansDate) {
            plansDate = tomorrow
            fillPlanFields()
        }
        findViewById<TextView>(R.id.plansHint).text =
            "Uxlashdan oldin yozing — ${dayName(plansDate)} kuni blokirovka ekranida namoz vaqtlari bo'yicha chiqadi. Har bir ishni yangi qatordan yozing."
        val n = Plans.items(this, plansDate).size
        plansStatus.text = if (n == 0) "Ertaga uchun hali reja yo'q." else "Ertaga uchun: $n ta ish"
        renderToday()
    }

    /** Bugungi rejalar ro'yxati va bajarilish foizi. Bosilsa — bajarildi/bajarilmadi. */
    private fun renderToday() {
        val day = Plans.today()
        val items = Plans.items(this, day)
        val pr = Plans.progress(this, day)
        val list = findViewById<LinearLayout>(R.id.todayList)
        list.removeAllViews()
        findViewById<TextView>(R.id.todayPercent).text = if (pr.total == 0) "" else "${pr.percent}%"
        findViewById<ProgressBar>(R.id.todayProgress).apply {
            visibility = if (pr.total == 0) View.GONE else View.VISIBLE
            progress = pr.percent
        }
        findViewById<TextView>(R.id.todaySummary).text = when {
            pr.total == 0 -> "${dayName(day)} uchun reja yozilmagan edi."
            pr.done == pr.total -> "Barakalla! Hammasi bajarildi (${pr.total}/${pr.total})."
            else -> "${pr.total} ta ishdan ${pr.done} tasi bajarildi. Belgilash uchun ustiga bosing."
        }
        val dp = resources.displayMetrics.density
        val grouped = items.withIndex().sortedBy { if (it.value.slot in 0..4) it.value.slot else -1 }
        var lastSlot = -2
        grouped.forEach { (i, it) ->
            val slot = if (it.slot in 0..4) it.slot else -1
            if (slot != lastSlot && items.any { x -> x.slot in 0..4 }) {
                lastSlot = slot
                list.addView(TextView(this).apply {
                    text = if (slot >= 0) Slots.NAMES[slot] else "Istalgan vaqtda"
                    textSize = 13f
                    setTextColor(0xFFFFD77A.toInt())
                    typeface = Fonts.medium(context)
                    setPadding(0, (10 * dp).toInt(), 0, 0)
                })
            }
            list.addView(TextView(this).apply {
                text = (if (it.done) "✓  " else "○  ") + it.text
                textSize = 16f
                minHeight = (44 * dp).toInt()
                gravity = android.view.Gravity.CENTER_VERTICAL
                setTextColor(if (it.done) 0xFFBAC4E2.toInt() else TEXT)
                if (it.done) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                setOnClickListener {
                    Plans.toggle(this@MainActivity, day, i)
                    LockNotifier.refresh(this@MainActivity)
                    renderToday()
                }
            })
        }
    }

    /** Katta blokirovka ekrani ishlashi uchun kerakli ruxsatlar ro'yxati. */
    private fun renderLockChecks() {
        lockChecks.removeAllViews()
        if (!settings.lockScreen || !settings.lockOverlay) {
            lockSummary.text = "O'chirilgan. Faqat bildirishnoma ko'rsatiladi."
            return
        }
        val notif = LockNotifier.canNotify(this)
        val overlay = LockOverlay.canDrawOverlays(this)
        val battery = LockOverlay.ignoresBattery(this)
        lockSummary.text = if (notif && overlay) {
            "Tayyor. Ekran o'chib yoqilganda qulf ustida ko'rinadi."
        } else {
            "Ishlashi uchun quyidagi ruxsatlarni bering (bir marta):"
        }
        addCheck("Bildirishnomalar", notif) {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            else open(LockOverlay.appDetails(this))
        }
        addCheck("Boshqa ilovalar ustidan ko'rsatish", overlay) { open(LockOverlay.overlaySettings(this)) }
        addCheck("Batareya cheklovisiz ishlash", battery) { open(LockOverlay.batterySettings(this)) }
        val brandHint = if (LockOverlay.isXiaomiFamily) {
            "Xiaomi: \"Qulflangan ekranda ko'rsatish\" va \"Fonda ishlayotganda oynalar ochish\"ni yoqing"
        } else {
            "Ba'zi telefonlarda: ilova sozlamalarida \"Qulflangan ekranda ko'rsatish\", \"Avtomatik ishga tushish\" bo'lsa, yoqing"
        }
        addCheck(brandHint, null) { LockOverlay.openBrandPermissions(this) }
    }

    /** ok = null – tekshirib bo'lmaydigan (ixtiyoriy) qadam. */
    private fun addCheck(label: String, ok: Boolean?, action: () -> Unit) {
        val dp = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (10 * dp).toInt(), 0, 0)
        }
        row.addView(TextView(this).apply {
            text = when (ok) { true -> "✅"; false -> "⚠️"; null -> "ℹ️" }
            textSize = 16f
            setPadding(0, 0, (10 * dp).toInt(), 0)
        })
        row.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(0xFFE6EBF7.toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (ok != true) {
            row.addView(Button(this).apply {
                text = if (ok == null) "Ochish" else "Ruxsat"
                isAllCaps = false
                textSize = 13f
                setTextColor(TEXT)
                setBackgroundResource(R.drawable.button)
                minWidth = 0
                minimumWidth = 0
                setPadding((14 * dp).toInt(), 0, (14 * dp).toInt(), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (40 * dp).toInt())
                    .apply { marginStart = (8 * dp).toInt() }
                setOnClickListener { action() }
            })
        }
        lockChecks.addView(row)
    }

    private fun open(i: Intent) {
        runCatching { startActivity(i) }.onFailure { runCatching { startActivity(LockOverlay.appDetails(this)) } }
    }

    private fun setupTheme() {
        val spinner = findViewById<Spinner>(R.id.themeSpinner)
        spinner.adapter = spinnerAdapter(Themes.ALL.map { it.second })
        spinner.setSelection(Themes.ALL.indexOfFirst { it.first == settings.theme }.coerceAtLeast(0), false)
        spinner.onItemSelectedListener = onSelect { pos ->
            update(settings.copy(theme = Themes.ALL[pos].first))
            window.setBackgroundDrawable(Themes.appBackground(this))
            tasbeh.refreshBackground()
        }
    }

    private fun setupScreenLimit() {
        val spinner = findViewById<Spinner>(R.id.screenLimit)
        spinner.adapter = spinnerAdapter(SCREEN_LIMITS.map { if (it == 0) "Yo'q" else ScreenTime.formatLimit(it) })
        spinner.setSelection(SCREEN_LIMITS.indexOf(settings.screenLimitMin).coerceAtLeast(0))
        spinner.onItemSelectedListener = onSelect { pos ->
            update(settings.copy(screenLimitMin = SCREEN_LIMITS[pos]))
            renderScreenTime()
        }
    }

    private fun renderScreenTime() {
        val ms = ScreenTime.todayMillis(this)
        if (ms == null) {
            screenText.text = "Ekran vaqtini ko'rsatish uchun \"Foydalanish tarixi\" ruxsatini bering: ro'yxatdan \"Daily Routine\"ni toping va yoqing."
            screenButton.visibility = View.VISIBLE
        } else {
            val over = settings.screenLimitMin > 0 && ms > settings.screenLimitMin * 60_000L
            screenText.text = "Bugun: ${ScreenTime.withLimit(ms, settings.screenLimitMin)}" +
                if (over) "\n⚠ Cheklovdan oshdi — blokirovka ekranida qizil bo'lib chiqadi" else ""
            screenText.setTextColor(if (over) 0xFFFF6B5E.toInt() else 0xFFE6EBF7.toInt())
            screenButton.visibility = View.GONE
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
        loadWeather(force = false)
    }

    private fun loadWeather(force: Boolean) {
        renderWeather()
        if (wxLoading || (!force && !Weather.isStale(this, settings))) return
        wxLoading = true
        if (Weather.cached(this, settings) == null) wxStatus.text = "Ob-havo yuklanmoqda…"
        val s = settings
        Weather.fetchAsync(this, s) { f ->
            wxLoading = false
            if (isDestroyed) return@fetchAsync
            if (f == null && Weather.cached(this, settings) == null) {
                wxStatus.text = "Ob-havoni olib bo'lmadi. Internetni tekshiring, qayta urinish uchun bosing."
            }
            renderWeather()
            if (f != null) LockNotifier.refresh(this)
        }
    }

    private fun renderWeather() {
        val f = Weather.cached(this, settings)
        if (f == null) {
            wxTop.visibility = View.GONE
            wxDays.visibility = View.GONE
            if (!wxLoading) wxStatus.text = "Ob-havo hali yuklanmagan. Yangilash uchun bosing."
            return
        }
        wxTop.visibility = View.VISIBLE
        wxDays.visibility = View.VISIBLE
        wxTemp.text = Weather.deg(f.now.temp)
        wxPhrase.text = "${Weather.icon(f.now.code)} ${Weather.describe(f.now.code)}"
        wxDetails.text = buildList {
            add("his qilinishi ${Weather.deg(f.now.feels)}")
            if (f.now.wind >= 0) add("shamol ${f.now.wind.roundToInt()} km/soat")
            if (f.now.humidity >= 0) add("namlik ${f.now.humidity}%")
        }.joinToString(" · ")

        wxDays.removeAllViews()
        val dp = resources.displayMetrics.density
        for ((i, d) in f.days.take(5).withIndex()) {
            val cell = TextView(this).apply {
                val name = if (i == 0) "Bugun" else SHORT_DAYS[d.date.dayOfWeek.value - 1]
                val rain = if (d.precip > 0) "\n💧${d.precip}%" else ""
                text = "$name\n${Weather.icon(d.code)}\n${Weather.deg(d.max)} / ${Weather.deg(d.min)}$rain"
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(0xFFE6EBF7.toInt())
                setPadding(0, (6 * dp).toInt(), 0, (6 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            wxDays.addView(cell)
        }
        val mins = ((System.currentTimeMillis() - f.fetchedAt) / 60_000).coerceAtLeast(0)
        wxStatus.text = "Open-Meteo · " + (if (mins < 1) "hozirgina yangilandi" else "$mins daqiqa oldin yangilandi") + " · yangilash uchun bosing"
    }

    private fun render() {
        val now = ZonedDateTime.now(settings.zone)
        val s = Timeline.build(settings, now)

        clockView.text = Timeline.fmt(now)
        val (greg, hijri) = formatDate(now)
        dateView.text = greg
        placeView.text = listOfNotNull(hijri, s.place).joinToString(" · ") +
            if (settings.region.isNotEmpty()) "\n${settings.region}" else ""

        nextTitle.text = "Keyingi · ${s.next.kind.title}"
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
            setTextColor(if (isNext) 0xFF1A2440.toInt() else TEXT)
            if (isNext) typeface = Fonts.medium(context)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val time = TextView(this).apply {
            text = if (e.end != null) "${Timeline.fmt(e.time)} – ${Timeline.fmt(e.end)}" else Timeline.fmt(e.time)
            textSize = 18f
            setTextColor(if (isNext) 0xFF1A2440.toInt() else 0xFFE6EBF7.toInt())
            typeface = if (isNext) Fonts.medium(context) else Fonts.regular(context)
            fontFeatureSettings = "tnum"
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

    /** Milodiy sana va hijriy sana (alohida). */
    private fun formatDate(now: ZonedDateTime): Pair<String, String?> {
        val greg = "${WEEKDAYS[now.dayOfWeek.value - 1]}, ${now.dayOfMonth}-${MONTHS[now.monthValue - 1].lowercase(Locale.ROOT)}"
        val hijri = runCatching {
            val h = HijrahDate.from(now.toLocalDate())
            "${h.get(ChronoField.DAY_OF_MONTH)} ${HIJRI[h.get(ChronoField.MONTH_OF_YEAR) - 1]} ${h.get(ChronoField.YEAR)}"
        }.getOrNull()
        return greg to hijri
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
        val name = "Joriy joylashuv" + String.format(Locale.US, " (%.3f, %.3f)", loc.latitude, loc.longitude)
        update(settings.copy(region = "", placeName = name, lat = loc.latitude, lng = loc.longitude, zone = ZoneId.systemDefault()))
        initializing = true
        regionSpinner.setSelection(Places.regions.size, false)
        citySpinner.visibility = View.GONE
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
                renderLockChecks()
            }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    companion object {
        private const val REQ_LOC = 1
        private const val REQ_NOTIF = 2
        private const val GPS_LABEL = "📍 Joriy joylashuv (GPS)"
        private val SCREEN_LIMITS = listOf(0, 60, 90, 120, 180, 240, 300, 360)
        private val SHORT_DAYS = listOf("Du", "Se", "Ch", "Pa", "Ju", "Sh", "Ya")
        private val WEEKDAYS = listOf("Dushanba", "Seshanba", "Chorshanba", "Payshanba", "Juma", "Shanba", "Yakshanba")
        private val MONTHS = listOf("Yanvar", "Fevral", "Mart", "Aprel", "May", "Iyun", "Iyul", "Avgust", "Sentabr", "Oktabr", "Noyabr", "Dekabr")
        private val HIJRI = listOf(
            "Muharram", "Safar", "Rabiul avval", "Rabiul oxir", "Jumodul avval", "Jumodul oxir",
            "Rajab", "Sha'bon", "Ramazon", "Shavvol", "Zulqa'da", "Zulhijja",
        )
    }
}
