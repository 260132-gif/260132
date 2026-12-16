package uz.namoz.vaqt

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId

/** Bugun telefon ekrani yoqilgan umumiy vaqt (Android "Foydalanish tarixi" ruxsati bilan). */
object ScreenTime {

    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Bugungi ekran vaqti, millisekundda; ruxsat bo'lmasa null. */
    fun todayMillis(ctx: Context, now: Long = System.currentTimeMillis()): Long? {
        if (!hasAccess(ctx)) return null
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= 28) {
                val ev = usm.queryEvents(start, now)
                val e = UsageEvents.Event()
                var onAt: Long? = null
                var seenAny = false
                var total = 0L
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    when (e.eventType) {
                        UsageEvents.Event.SCREEN_INTERACTIVE -> {
                            if (onAt == null) onAt = e.timeStamp
                            seenAny = true
                        }
                        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                            // Yarim tundan oldin yoqilgan bo'lsa, yarim tundan hisoblaymiz
                            total += e.timeStamp - (onAt ?: if (!seenAny) start else e.timeStamp)
                            onAt = null
                            seenAny = true
                        }
                    }
                }
                if (onAt != null) total += now - onAt
                total
            } else {
                usm.queryAndAggregateUsageStats(start, now).values.sumOf { it.totalTimeInForeground }
            }
        }.getOrNull()
    }

    fun format(ms: Long): String {
        val mins = ms / 60_000
        val h = mins / 60
        val m = mins % 60
        return if (h > 0) "$h soat $m daqiqa" else "$m daqiqa"
    }
}
