package uz.namoz.vaqt

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [26, 30, 33, 35], qualifiers = "w411dp-h891dp-xxhdpi")
class AppRunTest {

    private val outDir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }

    private fun save(view: View, name: String, w: Int, h: Int = 0) {
        val wSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val hSpec = if (h > 0) View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        else View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(wSpec, hSpec)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bmp = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        view.background?.let { } ?: c.drawColor(Color.parseColor("#0B2A33"))
        view.draw(c)
        File(outDir, "$name-sdk${Build.VERSION.SDK_INT}.png").outputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun mainScreenOpensAndNotificationIsPosted() {
        val app = RuntimeEnvironment.getApplication() as Application
        if (Build.VERSION.SDK_INT >= 33) shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        // Ob-havo keshi va ertangi rejalar oldindan tayyorlanadi
        val st = Settings.load(app)
        app.getSharedPreferences("weather", android.content.Context.MODE_PRIVATE).edit()
            .putString("json", WeatherTest.SAMPLE).putLong("at", System.currentTimeMillis())
            .putFloat("lat", st.lat.toFloat()).putFloat("lng", st.lng.toFloat()).commit()
        Plans.saveText(app, Plans.today(), "Ertalab yugurish\nBozorga borish\n\nKitob o'qish – 20 bet")
        Plans.toggle(app, Plans.today(), 0)
        Plans.saveText(app, Plans.tomorrow(), "Dars tayyorlash")
        ScreenTime.testMillis = 3 * 3600_000L + 12 * 60_000L
        Settings.load(app).copy(screenLimitMin = 120).save(app)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertTrue("ilova foni naqsh emas", controller.get().window.decorView.background is NaqshBackground)
        val activity = controller.get()
        val root = activity.window.decorView
        save(root, "main", 1233, 0)

        // Bugungi rejalar: 1/3 bajarildi → 33%
        assertEquals("33%", activity.findViewById<android.widget.TextView>(R.id.todayPercent).text.toString())
        val today = activity.findViewById<android.widget.LinearLayout>(R.id.todayList)
        assertEquals(3, today.childCount)
        today.getChildAt(1).performClick()
        assertEquals("67%", activity.findViewById<android.widget.TextView>(R.id.todayPercent).text.toString())
        // Ertangi rejalar muharriri ertangi kunni ko'rsatadi
        // Oraliqsiz eski reja — "Istalgan vaqtda" maydonida (6-maydon)
        val fields = activity.findViewById<android.widget.LinearLayout>(R.id.plansSlots)
        val edits = (0 until fields.childCount).map { fields.getChildAt(it) }.filterIsInstance<android.widget.EditText>()
        assertEquals(6, edits.size)
        assertEquals("Dars tayyorlash", edits[5].text.toString())
        // Peshin–Asr maydoniga yozib saqlash — reja shu oraliqqa tushadi
        edits[1].setText("Sport zal\nKitob o'qish")
        activity.findViewById<android.widget.Button>(R.id.plansSave).performClick()
        val saved = Plans.items(app, Plans.tomorrow())
        assertEquals(listOf("Sport zal" to 1, "Kitob o'qish" to 1, "Dars tayyorlash" to -1), saved.map { it.text to it.slot })
        assertTrue(activity.findViewById<android.widget.TextView>(R.id.screenText).text.contains("Cheklovdan oshdi"))
        save(root, "main-plans", 1233, 0)

        // Tasbeh kartasi: zikrlar ro'yxati
        assertEquals(3, activity.findViewById<android.widget.LinearLayout>(R.id.tasbehList).childCount)

        // Asosiy ekran: 7 qator (tahajjud + 6 vaqt)
        val rows = activity.findViewById<android.widget.LinearLayout>(R.id.rows)
        assertEquals(7, rows.childCount)

        // Viloyat va tumanni almashtirish – xatosiz ishlashi kerak
        val nm0 = app.getSystemService(NotificationManager::class.java)
        val title0 = shadowOf(nm0).allNotifications.first { it.extras.getCharSequence(Notification.EXTRA_TITLE)?.contains("—") == true }
        println("NOTIF sub=" + title0.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        val region = activity.findViewById<android.widget.Spinner>(R.id.regionSpinner)
        val samarqand = Places.regions.indexOfFirst { it.name == "Samarqand viloyati" }
        region.setSelection(samarqand)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val city = activity.findViewById<android.widget.Spinner>(R.id.citySpinner)
        val urgut = Places.regions[samarqand].places.indexOfFirst { it.name == "Urgut tumani" }
        city.setSelection(urgut)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val now = Settings.load(app)
        assertEquals("Samarqand viloyati", now.region)
        assertEquals("Urgut tumani", now.placeName)
        // Yangi joyda ham bildirishnoma qayta yaratiladi (ob-havo keshi Toshkent uchun – endi ko'rinmasligi kerak)
        save(root, "main-urgut", 1233, 0)

        // Blokirovka bildirishnomasi
        val nm = app.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(nm).allNotifications
        assertTrue("bildirishnoma chiqmadi", posted.isNotEmpty())
        val n = posted.first { it.extras.getCharSequence(Notification.EXTRA_TITLE)?.contains("—") == true }
        val plansN = posted.firstOrNull { it.extras.getCharSequence(Notification.EXTRA_TITLE)?.startsWith("Bugungi rejalar") == true }
        assertNotNull("rejalar bildirishnomasi chiqmadi", plansN)
        assertEquals(Notification.VISIBILITY_PUBLIC, plansN!!.visibility)
        println("PLANS title=" + plansN.extras.getCharSequence(Notification.EXTRA_TITLE))
        println("PLANS lines=" + plansN.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString(" | "))
        assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility)
        println("NOTIF title=" + n.extras.getCharSequence(Notification.EXTRA_TITLE))
        println("NOTIF text=" + n.extras.getCharSequence(Notification.EXTRA_TEXT))
        println("NOTIF big=\n" + n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))

        val b = Notification.Builder.recoverBuilder(activity, n)
        val big = b.createBigContentView()
        assertNotNull(big)
        val frame = FrameLayout(activity)
        frame.setBackgroundColor(Color.WHITE)
        frame.addView(big.apply(activity, frame))
        save(frame, "notification", 1233, 0)

        // Alarm rejalashtirilgan bo'lishi kerak
        val am = app.getSystemService(android.app.AlarmManager::class.java)
        assertNotNull(shadowOf(am).nextScheduledAlarm)

        // Qayta yuklash (BOOT_COMPLETED) xatosiz
        UpdateReceiver().onReceive(app, android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED))

        assertTrue(n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)!!.contains("CHEKLOVDAN OSHDI"))

        // "Hammasi bajarildi" tugmasi bugungi rejalarni bajarilgan qiladi (o'chirmaydi)
        UpdateReceiver().onReceive(app, android.content.Intent(LockNotifier.ACTION_PLANS_DONE))
        assertEquals(100, Plans.progress(app, Plans.today()).percent)
        assertEquals(3, Plans.items(app, Plans.today()).size)
        assertTrue(shadowOf(nm).allNotifications.none { it.extras.getCharSequence(Notification.EXTRA_TITLE)?.startsWith("Bugungi rejalar") == true })
        ScreenTime.testMillis = null

        controller.pause().stop().destroy()
    }
}
