package uz.namoz.vaqt

import android.content.Context
import java.time.ZoneId

data class Settings(
    /** Viloyat nomi (GPS bo'lsa bo'sh). */
    val region: String,
    val placeName: String,
    val lat: Double,
    val lng: Double,
    val zone: ZoneId,
    val method: Method,
    val hanafi: Boolean,
    val lockScreen: Boolean,
    /** Telefon yoqilganda qulf ustida katta ekran ko'rsatish. */
    val lockOverlay: Boolean = true,
    /** Kunlik ekran vaqti cheklovi, daqiqada (0 — cheklov yo'q). */
    val screenLimitMin: Int = 0,
    /** Fon mavzusi: Themes.SKY yoki Themes.GLASS. */
    val theme: String = Themes.SKY,
) {
    /** Bildirishnoma va sarlavhada ko'rsatiladigan nom. */
    val title: String get() = placeName

    companion object {
        private const val FILE = "settings"

        fun load(ctx: Context): Settings {
            val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val defRegion = Places.regions.first()
            val def = defRegion.places.first { it.name.startsWith("Yunusobod") }
            return Settings(
                region = p.getString("region", defRegion.name)!!,
                placeName = p.getString("place", def.name)!!,
                lat = p.getFloat("lat", def.lat.toFloat()).toDouble(),
                lng = p.getFloat("lng", def.lng.toFloat()).toDouble(),
                zone = runCatching { ZoneId.of(p.getString("zone", Places.ZONE)) }
                    .getOrDefault(ZoneId.systemDefault()),
                method = runCatching { Method.valueOf(p.getString("method", Method.UZBEKISTAN.name)!!) }
                    .getOrDefault(Method.UZBEKISTAN),
                hanafi = p.getBoolean("hanafi", true),
                lockScreen = p.getBoolean("lock", true),
                lockOverlay = p.getBoolean("overlay", true),
                screenLimitMin = p.getInt("slimit", 0),
                theme = p.getString("theme", Themes.SKY)!!,
            )
        }
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("region", region)
            .putString("place", placeName)
            .putFloat("lat", lat.toFloat())
            .putFloat("lng", lng.toFloat())
            .putString("zone", zone.id)
            .putString("method", method.name)
            .putBoolean("hanafi", hanafi)
            .putBoolean("lock", lockScreen)
            .putBoolean("overlay", lockOverlay)
            .putInt("slimit", screenLimitMin)
            .putString("theme", theme)
            .apply()
    }
}
