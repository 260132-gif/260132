package uz.namoz.vaqt

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder

/**
 * Doimiy (foreground) xizmat: ekran o'chganda katta blokirovka ekranini tayyorlab qo'yadi,
 * shunda telefon yoqilishi bilan u qulf ustida ko'rinadi.
 * Bildirishnomasi – namoz vaqtlari bildirishnomasining o'zi.
 */
class LockService : Service() {

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    // Ekran yoqilganda hamma narsa tayyor tursin
                    ScreenTime.warm(context)
                    syncKeyguard()
                    showLockScreen(context)
                }
                // Ekran yoqilishi bilan ob-havo yangilanadi
                Intent.ACTION_SCREEN_ON -> Weather.refreshOnScreenOn(context)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = LockNotifier.timesNotification(this, LockData.load(this))
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(LockNotifier.NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(LockNotifier.NOTIF_ID, n)
        }
        if (!LockOverlay.serviceWanted(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        syncKeyguard()
        return START_STICKY
    }

    /**
     * Telefonda PIN/parol/naqsh bo'lmasa, tizimning "surib ochish" ekranini o'chiramiz —
     * aks holda ekran yoqilganda avval u bir lahza ko'rinib, keyin bizning ekran chiqadi.
     * PIN o'rnatilsa, tizim ekrani darhol qaytadi (xavfsizlik saqlanadi).
     */
    @Suppress("DEPRECATION")
    private var keyguardLock: android.app.KeyguardManager.KeyguardLock? = null

    @Suppress("DEPRECATION")
    private fun syncKeyguard() {
        val km = getSystemService(android.app.KeyguardManager::class.java) ?: return
        val want = LockOverlay.isWanted(this) && LockOverlay.canDrawOverlays(this) && !km.isDeviceSecure
        runCatching {
            if (want && keyguardLock == null) {
                keyguardLock = km.newKeyguardLock("DailyRoutine").also { it.disableKeyguard() }
            } else if (!want && keyguardLock != null) {
                keyguardLock?.reenableKeyguard()
                keyguardLock = null
            }
        }
        systemLockOff = keyguardLock != null
    }

    override fun onDestroy() {
        @Suppress("DEPRECATION")
        runCatching { keyguardLock?.reenableKeyguard() }
        keyguardLock = null
        systemLockOff = false
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        /** Tizimning surib ochish ekrani hozir o'chirilganmi (faqat PIN yo'q bo'lsa). */
        @Volatile var systemLockOff = false
            private set

        fun showLockScreen(ctx: Context) {
            if (!LockOverlay.isWanted(ctx) || !LockOverlay.canDrawOverlays(ctx)) return
            // Qo'ng'iroq paytida (yaqinlik sensori ekranni o'chirganda) ochmaymiz
            val mode = ctx.getSystemService(AudioManager::class.java)?.mode
            if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE) return
            runCatching {
                ctx.startActivity(
                    Intent(ctx, LockScreenActivity::class.java).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION,
                    ),
                )
            }
        }
    }
}
