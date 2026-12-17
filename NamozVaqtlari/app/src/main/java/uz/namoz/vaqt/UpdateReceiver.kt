package uz.namoz.vaqt

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Vaqt kirganda, telefon yonganda yoki soat/mintaqa o'zgarganda bildirishnomani yangilaydi. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            LockNotifier.ACTION_PLANS_DONE -> {
                Plans.markAllDone(context, Plans.today())
                LockNotifier.refresh(context)
            }
            LockNotifier.ACTION_UPDATE,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                LockNotifier.refresh(context)
                val s = Settings.load(context)
                if (s.lockScreen && Weather.isStale(context, s)) {
                    val pending: PendingResult? = goAsync()
                    Thread {
                        try {
                            if (Weather.fetchBlocking(context, s) != null) LockNotifier.refresh(context)
                        } finally {
                            pending?.finish()
                        }
                    }.start()
                }
            }
        }
    }
}
