package pl.krykom.service

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import pl.krykom.proto.degToE6

/** GPS without Google Play Services: works in airplane mode (GPS receiver only). */
@SuppressLint("MissingPermission")
class LocationHelper(ctx: Context) {
    private val lm = ctx.getSystemService(LocationManager::class.java)
    @Volatile private var last: Location? = null
    private val listener = LocationListener { last = it }

    fun start() {
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
            try {
                if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 30_000L, 10f, listener, Looper.getMainLooper())
            } catch (_: Exception) {}
        }
    }

    fun stop() { runCatching { lm.removeUpdates(listener) } }

    fun current(): Location? {
        var best = last
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
            val l = try { lm.getLastKnownLocation(p) } catch (_: Exception) { null } ?: continue
            if (best == null || l.time > best.time) best = l
        }
        // Older than 2 h is not useful in a crisis.
        return best?.takeIf { System.currentTimeMillis() - it.time < 2 * 3600_000 }
    }

    /** (lat, lon) in degrees × 1e6, or (0, 0) when unknown. */
    fun e6(): Pair<Int, Int> = current()?.let { degToE6(it.latitude) to degToE6(it.longitude) } ?: (0 to 0)

    companion object {
        fun distanceM(lat1: Int, lon1: Int, lat2: Int, lon2: Int): Float {
            val r = FloatArray(1)
            Location.distanceBetween(lat1 / 1e6, lon1 / 1e6, lat2 / 1e6, lon2 / 1e6, r)
            return r[0]
        }
    }
}
