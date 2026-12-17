package uz.namoz.vaqt

import android.Manifest
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSettings
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [26, 30, 34, 35], qualifiers = "w411dp-h891dp-xxhdpi")
class LockScreenTest {

    private val app get() = RuntimeEnvironment.getApplication() as Application

    @Test
    fun serviceOpensLockScreenWhenScreenTurnsOff() {
        if (Build.VERSION.SDK_INT >= 33) shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowSettings.setCanDrawOverlays(true)

        val svc = Robolectric.buildService(LockService::class.java).create().startCommand(0, 1).get()
        val shadow = shadowOf(svc)
        assertEquals(LockNotifier.NOTIF_ID, shadow.lastForegroundNotificationId)
        assertNotNull(shadow.lastForegroundNotification)

        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val started = shadowOf(app).nextStartedActivity
        assertNotNull("katta ekran ochilmadi", started)
        assertEquals(LockScreenActivity::class.java.name, started.component?.className)
    }

    @Test
    fun systemSwipeLockIsOffOnlyWithoutPin() {
        if (Build.VERSION.SDK_INT >= 33) shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowSettings.setCanDrawOverlays(true)
        val km = shadowOf(app.getSystemService(android.app.KeyguardManager::class.java))
        km.setIsDeviceSecure(false)
        val ctl = Robolectric.buildService(LockService::class.java).create().startCommand(0, 1)
        assertTrue("PIN yo'q — tizim ekrani o'chirilishi kerak", LockService.systemLockOff)
        // PIN o'rnatildi — keyingi ekran o'chishida tizim ekrani qaytadi
        km.setIsDeviceSecure(true)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(false, LockService.systemLockOff)
        km.setIsDeviceSecure(false)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(LockService.systemLockOff)
        ctl.destroy()
        assertEquals(false, LockService.systemLockOff)
    }

    @Test
    fun noLockScreenWithoutOverlayPermissionOrWhenDisabled() {
        ShadowSettings.setCanDrawOverlays(false)
        LockService.showLockScreen(app)
        assertNull(shadowOf(app).nextStartedActivity)

        ShadowSettings.setCanDrawOverlays(true)
        Settings.load(app).copy(lockOverlay = false).save(app)
        LockService.showLockScreen(app)
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun lockScreenRenders() {
        Plans.saveText(app, Plans.today(), "Ertalab yugurish\nBozorga borish\nOnamga qo'ng'iroq qilish")
        Plans.toggle(app, Plans.today(), 0)
        ScreenTime.testMillis = 3 * 3600_000L + 12 * 60_000L
        Settings.load(app).copy(screenLimitMin = 120).save(app)
        val st = Settings.load(app)
        app.getSharedPreferences("weather", android.content.Context.MODE_PRIVATE).edit()
            .putString("json", WeatherTest.SAMPLE).putLong("at", System.currentTimeMillis())
            .putFloat("lat", st.lat.toFloat()).putFloat("lng", st.lng.toFloat()).commit()

        val a = Robolectric.buildActivity(LockScreenActivity::class.java).setup().get()
        val root = a.window.decorView
        val w = View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY)
        root.measure(w, h)
        root.layout(0, 0, 1233, 2673)
        val bmp = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val out = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(out, "lock-sdk${Build.VERSION.SDK_INT}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        ScreenTime.testMillis = null
        // Ekran vaqti cheklovdan oshgan – qizil
        assertTrue(a.findViewById<android.widget.TextView>(R.id.lScreen).text.contains("cheklovdan oshdi"))
        // Ish ustiga bosib turish – bajarildi deb saqlanadi
        val plans = a.findViewById<android.widget.LinearLayout>(R.id.lPlans)
        assertEquals(3, plans.childCount)
        plans.getChildAt(1).performLongClick()
        assertEquals(2, Plans.progress(app, Plans.today()).done)
        plans.getChildAt(0).performLongClick()
        assertEquals(false, Plans.items(app, Plans.today())[0].done)

        // Qisqa teginish – yopilmaydi
        swipe(a, 2400f, 2380f)
        assertEquals(false, a.isFinishing)
        // Yuqoriga surish – qulf bo'lmasa ekranni yopadi
        swipe(a, 2500f, 1700f)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(true, a.isFinishing)
    }

    @Test
    fun doubleTapOpensTasbehAndCountContinues() {
        // O'z zikrini qo'shadi: Ixlos surasi, davra 3 ta
        TasbehStore.add(app, "Ixlos surasi", 3)
        assertEquals(3, TasbehStore.currentIndex(app))
        val a = Robolectric.buildActivity(LockScreenActivity::class.java).setup().get()
        val t = android.os.SystemClock.uptimeMillis()
        fun tap(at: Long) {
            a.dispatchTouchEvent(android.view.MotionEvent.obtain(at, at, android.view.MotionEvent.ACTION_DOWN, 500f, 900f, 0))
            a.dispatchTouchEvent(android.view.MotionEvent.obtain(at, at + 40, android.view.MotionEvent.ACTION_UP, 500f, 900f, 0))
        }
        tap(t)
        tap(t + 150)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        val ring = a.findViewById<TasbehRing>(R.id.tRing)
        val panel = ring.parent as View
        assertEquals(View.VISIBLE, panel.visibility)
        assertEquals("Ixlos surasi", a.findViewById<android.widget.TextView>(R.id.tName).text.toString())
        repeat(4) { panel.performClick() }
        assertEquals(4, TasbehStore.current(app).count)
        assertEquals(1, TasbehStore.inRound(TasbehStore.current(app)))
        // Boshqa zikrga o'tish (chip) – har biri o'z sanog'ini saqlaydi
        val chips = a.findViewById<android.widget.LinearLayout>(R.id.tChips)
        assertEquals(5, chips.childCount) // 4 zikr + "Qo'shish"
        chips.getChildAt(0).performClick()
        panel.performClick()
        assertEquals(1, TasbehStore.list(app)[0].count)
        assertEquals(4, TasbehStore.list(app)[3].count)
        // Yopib qayta ochilsa sanoq davom etadi
        a.findViewById<View>(R.id.tClose).performClick()
        assertEquals(View.GONE, panel.visibility)
        TasbehStore.select(app, 3)
        val bmp = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888)
        tap(t + 2000)
        tap(t + 2150)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(4, ring.zikr.count)
        val root = a.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1233, 2673)
        root.draw(Canvas(bmp))
        val out = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(out, "tasbeh-sdk${Build.VERSION.SDK_INT}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(sdk = [34])
    fun plansGroupedByPrayerIntervals() {
        val day = Plans.today()
        Plans.saveItems(app, day, listOf(
            Plans.Item("Qur'on o'qish", true, 0),
            Plans.Item("Nonushta tayyorlash", true, 0),
            Plans.Item("Dars tayyorlash", false, 1),
            Plans.Item("Onamga qo'ng'iroq qilish", false, 1),
            Plans.Item("Sport zal", false, 2),
            Plans.Item("Kitob o'qish", false, 3),
            Plans.Item("Ertangi rejani yozish", false, 4),
        ))
        // Saqlash formati: oraliq qaytib o'qiladi
        assertEquals(listOf(0, 0, 1, 1, 2, 3, 4), Plans.items(app, day).map { it.slot })
        ScreenTime.testMillis = 3 * 3600_000L + 12 * 60_000L
        val st = Settings.load(app)
        app.getSharedPreferences("weather", android.content.Context.MODE_PRIVATE).edit()
            .putString("json", WeatherTest.SAMPLE).putLong("at", System.currentTimeMillis())
            .putFloat("lat", st.lat.toFloat()).putFloat("lng", st.lng.toFloat()).commit()
        try {
            val a = Robolectric.buildActivity(LockScreenActivity::class.java).setup().get()
            val box = a.findViewById<android.widget.LinearLayout>(R.id.lPlans)
            assertEquals("5 ta oraliq bo'lishi kerak", 5, box.childCount)
            val root = a.window.decorView
            root.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1233, 2673)
            val bmp = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bmp))
            val out = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
            File(out, "lock-slots.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            // Butun aylantiriladigan qism (pastga surilganda ko'rinadigani ham)
            val scroll = a.findViewById<View>(R.id.lScroll) as android.widget.ScrollView
            val content = scroll.getChildAt(0)
            val full = Bitmap.createBitmap(1233, content.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val c = Canvas(full)
            a.findViewById<View>(R.id.lockRoot).background.draw(c)
            content.draw(c)
            File(out, "lock-slots-full.png").outputStream().use { full.compress(Bitmap.CompressFormat.PNG, 100, it) }

            // Tun, shom va tongda ham yozuvlar o'qilishini ko'rish uchun
            val t = PrayerCalc.compute(java.time.LocalDate.now(st.zone), st.lat, st.lng, st.zone, st.method, st.hanafi)
            for ((name, at) in listOf("tun" to t.isha.plusHours(2), "shom" to t.sunset.minusMinutes(15), "tong" to t.sunrise.plusMinutes(20))) {
                SkyBackground.testNow = at
                try {
                    val b = Robolectric.buildActivity(LockScreenActivity::class.java).setup().get()
                    val r = b.window.decorView
                    r.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY))
                    r.layout(0, 0, 1233, 2673)
                    val bm = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888)
                    r.draw(Canvas(bm))
                    File(out, "lock-slots-$name.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
                } finally {
                    SkyBackground.testNow = null
                }
            }

            // "Sport zal" (2-indeks guruhida) ustiga bosib turish — aynan o'sha reja belgilanadi
            fun findRow(v: View, t: String): View? = when {
                v is android.widget.TextView && v.text == t -> v
                v is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findRow(v.getChildAt(it), t) }
                else -> null
            }
            findRow(box, "Sport zal")!!.performLongClick()
            assertEquals(true, Plans.items(app, day)[4].done)
            assertEquals(2, Plans.items(app, day)[4].slot)
        } finally {
            ScreenTime.testMillis = null
        }
    }

    @Test
    @Config(sdk = [34])
    fun dynamicSkyFollowsPrayerTimes() {
        val st = Settings.load(app)
        assertEquals(Themes.SKY, st.theme)
        val day = java.time.LocalDate.of(2026, 12, 17)
        val t = PrayerCalc.compute(day, st.lat, st.lng, st.zone, st.method, st.hanafi)
        val cases = listOf(
            "tun" to t.fajr.minusHours(2),
            "tong" to t.sunrise.plusMinutes(25),
            "kun" to t.dhuhr.plusMinutes(90),
            "shom" to t.sunset.minusMinutes(20),
        )
        // Quyosh hisobi namoz vaqtlariga mos: chiqish/botishda ufqda, peshinda eng baland (~25° dekabrda)
        for (z in listOf(t.sunrise, t.sunset)) {
            val a = Sun.position(z, st.lat, st.lng).altitude
            assertTrue("ufqda emas: $a", a in -1.6..0.2)
        }
        val noon = Sun.position(t.dhuhr, st.lat, st.lng)
        assertTrue("peshin balandligi: ${noon.altitude}", noon.altitude in 24.0..27.0)
        assertTrue("peshinda janubda: ${noon.azimuth}", noon.azimuth in 175.0..185.0)
        assertTrue(Sun.position(t.sunrise, st.lat, st.lng).azimuth < 130)
        val out = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        try {
            for ((name, now) in cases) {
                SkyBackground.testNow = now
                val a = Robolectric.buildActivity(LockScreenActivity::class.java).setup().get()
                val sky = a.findViewById<View>(R.id.lockRoot).background as SkyBackground
                assertEquals(name, sky.phase.title.lowercase())
                val root = a.window.decorView
                root.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, 1233, 2673)
                val bmp = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888)
                root.draw(Canvas(bmp))
                File(out, "sky-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            // Shisha mavzusi tanlansa – eski fon
            Settings.load(app).copy(theme = Themes.GLASS).save(app)
            val a = Robolectric.buildActivity(LockScreenActivity::class.java).setup().get()
            assertTrue(a.findViewById<View>(R.id.lockRoot).background is GlassBackground)
        } finally {
            SkyBackground.testNow = null
        }
    }

    @Test
    fun screenOnRefreshesStaleWeatherOnly() {
        if (Build.VERSION.SDK_INT >= 33) shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        var calls = 0
        Weather.testFetch = { calls++ }
        try {
            // Katta ekran o'chiq bo'lsa ham xizmat ishlaydi va ekran yoqilganini eshitadi
            Settings.load(app).copy(lockOverlay = false).save(app)
            LockOverlay.sync(app)
            val started = shadowOf(app).nextStartedService
            assertEquals(LockService::class.java.name, started?.component?.className)
            val svc = Robolectric.buildService(LockService::class.java).create().get()
            app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(1, calls) // kesh yo'q – yangilanadi
            val st = Settings.load(app)
            app.getSharedPreferences("weather", android.content.Context.MODE_PRIVATE).edit()
                .putString("json", WeatherTest.SAMPLE).putLong("at", System.currentTimeMillis())
                .putFloat("lat", st.lat.toFloat()).putFloat("lng", st.lng.toFloat()).commit()
            app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(1, calls) // hozirgina yangilangan – qayta so'ralmaydi
            svc.onDestroy()
        } finally {
            Weather.testFetch = null
        }
    }

    private fun swipe(a: LockScreenActivity, fromY: Float, toY: Float) {
        val t = android.os.SystemClock.uptimeMillis()
        fun ev(action: Int, y: Float, dt: Long) =
            android.view.MotionEvent.obtain(t, t + dt, action, 600f, y, 0)
        a.dispatchTouchEvent(ev(android.view.MotionEvent.ACTION_DOWN, fromY, 0))
        for (i in 1..10) a.dispatchTouchEvent(ev(android.view.MotionEvent.ACTION_MOVE, fromY + (toY - fromY) * i / 10, i * 16L))
        a.dispatchTouchEvent(ev(android.view.MotionEvent.ACTION_UP, toY, 200))
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
    }
}
