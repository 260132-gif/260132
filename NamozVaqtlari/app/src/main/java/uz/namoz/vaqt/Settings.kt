package uz.namoz.vaqt

import android.content.Context
import java.time.ZoneId

data class Settings(
    val placeName: String,
    val lat: Double,
    val lng: Double,
    val zone: ZoneId,
    val method: Method,
    val hanafi: Boolean,
    val lockScreen: Boolean,
) {
    companion object {
        private const val FILE = "settings"

        fun load(ctx: Context): Settings {
            val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val def = Cities.list.first()
            return Settings(
                placeName = p.getString("place", def.name)!!,
                lat = p.getFloat("lat", def.lat.toFloat()).toDouble(),
                lng = p.getFloat("lng", def.lng.toFloat()).toDouble(),
                zone = runCatching { ZoneId.of(p.getString("zone", Cities.ZONE)) }
                    .getOrDefault(ZoneId.systemDefault()),
                method = runCatching { Method.valueOf(p.getString("method", Method.UZBEKISTAN.name)!!) }
                    .getOrDefault(Method.UZBEKISTAN),
                hanafi = p.getBoolean("hanafi", true),
                lockScreen = p.getBoolean("lock", true),
            )
        }
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("place", placeName)
            .putFloat("lat", lat.toFloat())
            .putFloat("lng", lng.toFloat())
            .putString("zone", zone.id)
            .putString("method", method.name)
            .putBoolean("hanafi", hanafi)
            .putBoolean("lock", lockScreen)
            .apply()
    }
}
