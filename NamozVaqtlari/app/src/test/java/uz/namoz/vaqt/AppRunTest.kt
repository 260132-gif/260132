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

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.window.decorView
        save(root, "main", 1233, 0)

        // Asosiy ekran: 7 qator (tahajjud + 6 vaqt)
        val rows = activity.findViewById<android.widget.LinearLayout>(R.id.rows)
        assertEquals(7, rows.childCount)

        // Shaharni almashtirish – xatosiz ishlashi kerak
        activity.findViewById<android.widget.Spinner>(R.id.citySpinner).setSelection(18)
        shadowOf(android.os.Looper.getMainLooper()).idle()

        // Blokirovka bildirishnomasi
        val nm = app.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(nm).allNotifications
        assertTrue("bildirishnoma chiqmadi", posted.isNotEmpty())
        val n = posted.first()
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

        controller.pause().stop().destroy()
    }
}
