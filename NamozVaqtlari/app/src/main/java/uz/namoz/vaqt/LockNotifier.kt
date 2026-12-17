package uz.namoz.vaqt

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/**
 * Blokirovka ekranida doimiy ko'rinadigan ikki bildirishnoma:
 *  1) namoz vaqtlari + ob-havo + ekran vaqti;
 *  2) ertangi rejalar (agar yozilgan bo'lsa).
 * Har bir vaqt kirganda (va ekran vaqti uchun ~15 daqiqada) yangilanadi.
 */
object LockNotifier {
    private const val CHANNEL = "lock_times"
    const val NOTIF_ID = 1001
    private const val PLANS_ID = 1002
    private const val GROUP = "uz.namoz.vaqt.LOCK"
    const val ACTION_UPDATE = "uz.namoz.vaqt.UPDATE"
    const val ACTION_PLANS_DONE = "uz.namoz.vaqt.PLANS_DONE"
    private const val SCREEN_TIME_REFRESH_MS = 15 * 60_000L

    fun refresh(ctx: Context) {
        val settings = Settings.load(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!settings.lockScreen || !canNotify(ctx)) {
            LockOverlay.sync(ctx)
            nm.cancel(NOTIF_ID)
            nm.cancel(PLANS_ID)
            cancelAlarm(ctx)
            return
        }
        LockOverlay.sync(ctx)
        val d = LockData.load(ctx)
        val s = d.schedule
        val screen = d.screenMs
        nm.notify(NOTIF_ID, timesNotification(ctx, d))

        val plans = d.plans
        if (plans.isEmpty() || plans.all { it.done }) nm.cancel(PLANS_ID) else nm.notify(PLANS_ID, buildPlans(ctx, plans))

        val nextPrayer = s.next.time.toInstant().toEpochMilli() + 1_000
        if (screen != null) {
            // Ekran vaqti uchun tez-tez yangilash: uyg'otmaydigan (RTC) alarm – telefon yonganda ishlaydi
            val soon = System.currentTimeMillis() + SCREEN_TIME_REFRESH_MS
            if (soon < nextPrayer) scheduleAlarm(ctx, soon, wakeup = false) else scheduleAlarm(ctx, nextPrayer, wakeup = true)
        } else {
            scheduleAlarm(ctx, nextPrayer, wakeup = true)
        }
    }

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Namoz vaqtlari bildirishnomasi (xizmat ham shuni ishlatadi). */
    fun timesNotification(ctx: Context, d: LockData): Notification {
        ensureChannel(ctx)
        return buildTimes(ctx, d)
    }

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        // DEFAULT muhimlik – ba'zi telefonlar "jim" bildirishnomalarni blokirovkada yashiradi.
        // Ovoz va tebranish o'chirilgan.
        val ch = NotificationChannel(CHANNEL, "Blokirovka ekrani", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Namoz vaqtlari, ob-havo, ekran vaqti va ertangi rejalarni blokirovka ekranida ko'rsatadi"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(ch)
    }

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun base(ctx: Context) = Notification.Builder(ctx, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_moon)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setColor(0xFF3B5BDB.toInt())
        .setContentIntent(openApp(ctx))

    private fun buildTimes(ctx: Context, d: LockData): Notification {
        val s = d.schedule
        val wx = d.weather
        val f = Timeline::fmt
        val compact = s.rows.filter { it.kind != Kind.TAHAJJUD }.joinToString("  ") {
            "${shortName(it.kind)} ${f(it.time)}"
        }
        val lines = mutableListOf<String>()
        wx?.let {
            val d = it.days.firstOrNull()
            lines += Weather.short(it) + (d?.let { t -> "  (${Weather.deg(t.min)} … ${Weather.deg(t.max)})" } ?: "")
        }
        d.screenMs?.let {
            lines += (if (d.screenOver) "⚠ CHEKLOVDAN OSHDI — " else "") +
                "Ekran vaqti: ${ScreenTime.withLimit(it, d.settings.screenLimitMin)}"
        }
        s.rows.forEach { e ->
            val time = if (e.end != null) "${f(e.time)} – ${f(e.end)}" else f(e.time)
            lines += (if (e == s.next) "▶ " else "") + "${e.kind.title}:  $time"
        }
        val sub = listOfNotNull(s.place, wx?.let { Weather.short(it) }).joinToString(" · ")

        return base(ctx)
            .setContentTitle("${s.next.kind.title} — ${f(s.next.time)}")
            .setContentText(compact)
            .setSubText(sub)
            .setStyle(Notification.BigTextStyle().bigText(lines.joinToString("\n")))
            .setWhen(s.next.time.toInstant().toEpochMilli())
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setSortKey("1")
            .build()
    }

    private fun buildPlans(ctx: Context, plans: List<Plans.Item>): Notification {
        val left = plans.filter { !it.done }.map { it.text }
        val title = "Bugungi rejalar · ${plans.size - left.size}/${plans.size} bajarildi"
        val style = Notification.InboxStyle().setBigContentTitle(title)
        left.take(7).forEach { style.addLine("○ $it") }
        if (left.size > 7) style.setSummaryText("yana ${left.size - 7} ta")
        val items = left
        val done = PendingIntent.getBroadcast(
            ctx, 1, Intent(ctx, UpdateReceiver::class.java).setAction(ACTION_PLANS_DONE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return base(ctx)
            .setSmallIcon(R.drawable.ic_stat_note)
            .setContentTitle(title)
            .setContentText(items.joinToString(" · "))
            .setStyle(style)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setSortKey("2")
            .addAction(Notification.Action.Builder(null, "Hammasi bajarildi", done).build())
            .build()
    }

    private fun shortName(k: Kind) = when (k) {
        Kind.TAHAJJUD -> "Tahajjud"
        Kind.FAJR -> "Bomdod"
        Kind.SUNRISE -> "☀↑"
        Kind.DHUHR -> "Peshin"
        Kind.ASR -> "Asr"
        Kind.MAGHRIB -> "Shom"
        Kind.ISHA -> "Xufton"
    }

    private fun alarmIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 0,
        Intent(ctx, UpdateReceiver::class.java).setAction(ACTION_UPDATE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun scheduleAlarm(ctx: Context, atMillis: Long, wakeup: Boolean) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.setAndAllowWhileIdle(if (wakeup) AlarmManager.RTC_WAKEUP else AlarmManager.RTC, atMillis, alarmIntent(ctx))
    }

    private fun cancelAlarm(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(alarmIntent(ctx))
    }
}
