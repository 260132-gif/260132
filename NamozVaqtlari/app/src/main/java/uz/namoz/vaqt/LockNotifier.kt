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
 * Blokirovka ekranida doimiy ko'rinadigan bildirishnoma.
 * Har bir vaqt kirganda AlarmManager orqali yangilanadi.
 */
object LockNotifier {
    private const val CHANNEL = "lock_times"
    private const val NOTIF_ID = 1001
    const val ACTION_UPDATE = "uz.namoz.vaqt.UPDATE"

    fun refresh(ctx: Context) {
        val settings = Settings.load(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!settings.lockScreen || !canNotify(ctx)) {
            nm.cancel(NOTIF_ID)
            cancelAlarm(ctx)
            return
        }
        ensureChannel(ctx)
        val s = Timeline.build(settings)
        nm.notify(NOTIF_ID, build(ctx, s))
        scheduleAlarm(ctx, s.next.time.toInstant().toEpochMilli() + 1_000)
    }

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        // DEFAULT muhimlik – ba'zi telefonlar "jim" bildirishnomalarni blokirovkada yashiradi.
        // Ovoz va tebranish o'chirilgan.
        val ch = NotificationChannel(CHANNEL, "Blokirovka ekrani – vaqtlar", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Namoz vaqtlari, quyosh chiqishi/botishi va tahajjud vaqtini blokirovka ekranida ko'rsatadi"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(ch)
    }

    private fun build(ctx: Context, s: Schedule): Notification {
        val f = Timeline::fmt
        val nextTitle = "${s.next.kind.title} — ${f(s.next.time)}"
        val compact = s.rows.filter { it.kind != Kind.TAHAJJUD }.joinToString("  ") {
            "${shortName(it.kind)} ${f(it.time)}"
        }
        val big = s.rows.joinToString("\n") { e ->
            val time = if (e.end != null) "${f(e.time)} – ${f(e.end)}" else f(e.time)
            val mark = if (e == s.next) "▶ " else ""
            "$mark${e.kind.title}:  $time"
        }

        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_moon)
            .setContentTitle(nextTitle)
            .setContentText(compact)
            .setSubText(s.place)
            .setStyle(Notification.BigTextStyle().bigText(big))
            .setWhen(s.next.time.toInstant().toEpochMilli())
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFF1E6F5C.toInt())
            .setContentIntent(open)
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

    private fun scheduleAlarm(ctx: Context, atMillis: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, alarmIntent(ctx))
    }

    private fun cancelAlarm(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(alarmIntent(ctx))
    }
}
