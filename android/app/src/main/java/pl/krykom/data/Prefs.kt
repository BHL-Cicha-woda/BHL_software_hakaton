package pl.krykom.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Small settings store; [changes] lets Compose recompose on any change. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("krykom", Context.MODE_PRIVATE)
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes

    private fun edit(block: android.content.SharedPreferences.Editor.() -> Unit) {
        sp.edit().apply(block).apply()
        _changes.value++
    }

    var name: String
        get() = sp.getString("name", "") ?: ""
        set(v) = edit { putString("name", v) }
    var phone: String
        get() = sp.getString("phone", "") ?: ""
        set(v) = edit { putString("phone", v) }
    var registered: Boolean
        get() = sp.getBoolean("registered", false)
        set(v) = edit { putBoolean("registered", v) }
    var staffMode: Boolean
        get() = sp.getBoolean("staff", false)
        set(v) = edit { putBoolean("staff", v) }
    var crisisMode: Boolean
        get() = sp.getBoolean("crisis", true)
        set(v) = edit { putBoolean("crisis", v) }
    var criticalMode: Boolean
        get() = sp.getBoolean("critical", false)
        set(v) = edit { putBoolean("critical", v) }
    var batteryThreshold: Int
        get() = sp.getInt("battery_threshold", 50)
        set(v) = edit { putInt("battery_threshold", v) }
    var simulateLowBattery: Boolean
        get() = sp.getBoolean("simulate_low", false)
        set(v) = edit { putBoolean("simulate_low", v) }
    var allowUnknownSos: Boolean
        get() = sp.getBoolean("unknown_sos", true)
        set(v) = edit { putBoolean("unknown_sos", v) }
    /** Transmission limits (per sender, per neighbour, radio budget). Off only for tests/demo. */
    var rateLimits: Boolean
        get() = sp.getBoolean("rate_limits", true)
        set(v) = edit { putBoolean("rate_limits", v) }
    var lang: String
        get() = sp.getString("lang", "pl") ?: "pl"
        set(v) = edit { putString("lang", v) }
    var lastHelloAt: Long
        get() = sp.getLong("last_hello", 0)
        set(v) = edit { putLong("last_hello", v) }
}
