package uz.namoz.vaqt

import android.content.Context

/** Blokirovka ekrani (bildirishnoma va katta ekran) uchun bir lahzalik ma'lumot. */
data class LockData(
    val settings: Settings,
    val schedule: Schedule,
    val weather: Forecast?,
    val plans: List<String>,
    val screenMs: Long?,
) {
    companion object {
        fun load(ctx: Context): LockData {
            val s = Settings.load(ctx)
            return LockData(
                settings = s,
                schedule = Timeline.build(s),
                weather = Weather.cached(ctx, s, 3 * 3600_000L),
                plans = Plans.items(ctx),
                screenMs = ScreenTime.todayMillis(ctx),
            )
        }
    }
}
