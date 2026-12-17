package uz.namoz.vaqt

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings

/** Katta blokirovka ekrani uchun ruxsatlar va xizmatni boshqarish. */
object LockOverlay {

    fun isWanted(ctx: Context): Boolean {
        val s = Settings.load(ctx)
        return s.lockScreen && s.lockOverlay
    }

    fun canDrawOverlays(ctx: Context) = AndroidSettings.canDrawOverlays(ctx)

    fun ignoresBattery(ctx: Context) =
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true

    /** Xizmatni ishga tushiradi yoki to'xtatadi. Fon holatida Android ruxsat bermasa, jim o'tadi. */
    /**
     * Xizmat blokirovka bildirishnomasi yoqilgan bo'lsa ishlaydi (katta ekran o'chiq bo'lsa ham):
     * ekran yoqilganda ob-havoni yangilaydi. Bildirishnomasi – shu vaqtlar bildirishnomasi, qo'shimcha emas.
     */
    fun serviceWanted(ctx: Context): Boolean = Settings.load(ctx).lockScreen

    fun sync(ctx: Context) {
        val intent = Intent(ctx, LockService::class.java)
        if (serviceWanted(ctx) && LockNotifier.canNotify(ctx)) {
            runCatching { ctx.startForegroundService(intent) }
        } else {
            ctx.stopService(intent)
        }
    }

    val isXiaomiFamily: Boolean
        get() = Build.MANUFACTURER.lowercase().let { it.contains("xiaomi") || it.contains("redmi") || it.contains("poco") }

    fun overlaySettings(ctx: Context) = Intent(
        AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"),
    )

    @android.annotation.SuppressLint("BatteryLife")
    fun batterySettings(ctx: Context) = Intent(
        AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"),
    )

    fun appDetails(ctx: Context) = Intent(
        AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"),
    )

    /** Xiaomi'da "Qulflangan ekranda ko'rsatish" va "Fonda oyna ochish" shu yerda. */
    fun openBrandPermissions(ctx: Context) {
        val tries = mutableListOf<Intent>()
        if (isXiaomiFamily) {
            tries += Intent("miui.intent.action.APP_PERM_EDITOR")
                .setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity"))
                .putExtra("extra_pkgname", ctx.packageName)
            tries += Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", ctx.packageName)
        }
        tries += appDetails(ctx)
        for (i in tries) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
    }
}
