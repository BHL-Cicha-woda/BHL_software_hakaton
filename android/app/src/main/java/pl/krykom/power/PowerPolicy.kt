package pl.krykom.power

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import pl.krykom.data.Prefs

/**
 * Battery policy: at or above the threshold (or charging, or staff) the phone is a full relay.
 * Below it, the phone does not relay others' messages and may only send SOS, but still receives.
 */
class PowerPolicy(private val ctx: Context, private val prefs: Prefs) {
    private var cache: Pair<Long, Pair<Int, Boolean>>? = null

    private fun read(): Pair<Int, Boolean> {
        val now = System.currentTimeMillis()
        cache?.let { if (now - it.first < 10_000) return it.second }
        val i: Intent? = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else 100
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return (pct to charging).also { cache = now to it }
    }

    val batteryPercent: Int get() = read().first
    val charging: Boolean get() = read().second

    fun isRelay(): Boolean {
        if (prefs.staffMode) return true
        if (prefs.simulateLowBattery) return false
        val (pct, charging) = read()
        return charging || pct >= prefs.batteryThreshold
    }

    fun roleLabel() = if (isRelay()) "Twój telefon pomaga przekazywać wiadomości" else "Oszczędzanie baterii: tylko SOS"
}
