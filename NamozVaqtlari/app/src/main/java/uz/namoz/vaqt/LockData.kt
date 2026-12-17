package uz.namoz.vaqt

import android.content.Context
import java.time.LocalDate

/** Blokirovka ekrani (bildirishnoma va katta ekran) uchun bir lahzalik ma'lumot. */
data class LockData(
    val settings: Settings,
    val schedule: Schedule,
    val weather: Forecast?,
    /** Bugungi rejalar (kecha kechqurun yozilgan). */
    val planDate: LocalDate,
    val plans: List<Plans.Item>,
    val screenMs: Long?,
) {
    val screenLimitMs: Long get() = settings.screenLimitMin * 60_000L

    /** Ekran vaqti cheklovdan oshdimi. */
    val screenOver: Boolean get() = screenLimitMs > 0 && (screenMs ?: 0) > screenLimitMs

    val plansDone: Int get() = plans.count { it.done }

    companion object {
        fun load(ctx: Context): LockData {
            val s = Settings.load(ctx)
            val day = Plans.today()
            return LockData(
                settings = s,
                schedule = Timeline.build(s),
                weather = Weather.cached(ctx, s, 3 * 3600_000L),
                planDate = day,
                plans = Plans.items(ctx, day),
                screenMs = ScreenTime.todayMillisFast(ctx),
            )
        }
    }
}
