package pl.krykom.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.krykom.R
import pl.krykom.proto.AlertLevel
import pl.krykom.ui.MainActivity

/**
 * Sound alarm for staff ALERTs. ALARM: looping sound on the alarm stream (plays even when the
 * ringer is silent), repeating vibration and a full-screen notification until "Rozumiem".
 */
class AlarmController(private val ctx: Context) {
    companion object {
        const val CH_ALARM = "alarm"
        const val CH_WARNING = "warning"
        const val CH_INFO = "info"
        const val CH_MESSAGES = "messages"
        const val CH_STAFF = "staff_sos"
        const val CH_SERVICE = "service"
        const val EXTRA_ALERT_ID = "alert_id"
        private const val ALERT_NOTIFICATION_ID = 1001
    }

    private val _active = MutableStateFlow<String?>(null)
    /** Id of the alert currently shown full-screen (null = none). */
    val active: StateFlow<String?> = _active

    private val _ringing = MutableStateFlow(false)
    /** True while the siren is sounding: the alert screen flashes. */
    val ringing: StateFlow<Boolean> = _ringing

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val stopWarning = Runnable { stopSound() }
    private var savedAlarmVolume: Int? = null
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= 31)
        ctx.getSystemService(VibratorManager::class.java).defaultVibrator
    else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)

    private val alarmAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val siren = Siren(alarmAttrs)

    fun createChannels() {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        fun ch(id: String, name: String, imp: Int, block: NotificationChannel.() -> Unit = {}) =
            nm.createNotificationChannel(NotificationChannel(id, name, imp).apply(block))
        ch(CH_ALARM, "Alarm – komunikaty służb", NotificationManager.IMPORTANCE_HIGH) {
            setSound(null, null) // sound is played by us on the alarm stream
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        ch(CH_WARNING, "Ostrzeżenia służb", NotificationManager.IMPORTANCE_HIGH) { setBypassDnd(true) }
        ch(CH_INFO, "Informacje służb", NotificationManager.IMPORTANCE_DEFAULT)
        ch(CH_MESSAGES, "Wiadomości", NotificationManager.IMPORTANCE_DEFAULT)
        ch(CH_STAFF, "Sztab – nowe zgłoszenia", NotificationManager.IMPORTANCE_HIGH)
        ch(CH_SERVICE, "Tryb kryzysowy", NotificationManager.IMPORTANCE_LOW)
    }

    private fun openIntent(alertId: String?): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (alertId != null) i.putExtra(EXTRA_ALERT_ID, alertId)
        return PendingIntent.getActivity(ctx, alertId?.hashCode() ?: 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun notify(id: Int, b: NotificationCompat.Builder) {
        try { NotificationManagerCompat.from(ctx).notify(id, b.build()) } catch (_: SecurityException) {}
    }

    fun onAlert(alertId: String, level: Int, title: String, text: String) {
        when (level) {
            AlertLevel.ALARM -> {
                _active.value = alertId
                startAlarmSound()
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 500), 0), alarmAttrs)
                val pi = openIntent(alertId)
                notify(ALERT_NOTIFICATION_ID, NotificationCompat.Builder(ctx, CH_ALARM)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle("ALARM: $title")
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setFullScreenIntent(pi, true)
                    .setContentIntent(pi)
                    .setOngoing(true))
            }
            AlertLevel.WARNING -> {
                _active.value = alertId
                startAlarmSound()
                main.postDelayed(stopWarning, 5_000) // warning: one short siren burst
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 300, 600), -1), alarmAttrs)
                notify(alertId.hashCode(), NotificationCompat.Builder(ctx, CH_WARNING)
                    .setSmallIcon(R.drawable.ic_stat).setContentTitle("OSTRZEŻENIE: $title").setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(openIntent(alertId)).setAutoCancel(true))
            }
            else -> notify(alertId.hashCode(), NotificationCompat.Builder(ctx, CH_INFO)
                .setSmallIcon(R.drawable.ic_stat).setContentTitle("Informacja: $title").setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openIntent(alertId)).setAutoCancel(true))
        }
    }

    private fun startAlarmSound() {
        stopSound()
        try {
            savedAlarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (_: Exception) {}
        try { siren.start() } catch (e: Exception) { beep(4000) }
        _ringing.value = true
    }

    private fun beep(ms: Int) {
        try { ToneGenerator(AudioManager.STREAM_ALARM, 100).startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, ms) } catch (_: Exception) {}
    }

    private fun stopSound() {
        main.removeCallbacks(stopWarning)
        siren.stop()
        _ringing.value = false
        savedAlarmVolume?.let { runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } }
        savedAlarmVolume = null
    }
    /** "Rozumiem" or a reply: stop sound, vibration and the ongoing notification. */
    fun dismiss() {
        stopSound()
        vibrator.cancel()
        NotificationManagerCompat.from(ctx).cancel(ALERT_NOTIFICATION_ID)
        _active.value = null
    }

    fun dismissIf(alertIds: Collection<String>) { if (_active.value in alertIds) dismiss() }

    /** Open an alert screen without sound (e.g. tapped in the list). */
    fun show(alertId: String) { _active.value = alertId }

    /** Staff phone: short signal for a new SOS / urgent report. */
    fun staffSignal(title: String, text: String) {
        beep(700)
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
        notify(title.hashCode() xor text.hashCode(), NotificationCompat.Builder(ctx, CH_STAFF)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(openIntent(null)).setAutoCancel(true))
    }

    /** Resident: staff confirmed that help is on the way for their SOS. */
    fun helpComing(text: String) {
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 400), -1), alarmAttrs)
        notify("help".hashCode(), NotificationCompat.Builder(ctx, CH_WARNING)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("Pomoc jest w drodze")
            .setContentText(text.ifBlank { "Służby przyjęły Twoje zgłoszenie" })
            .setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(openIntent(null)).setAutoCancel(true))
    }

    fun message(title: String, text: String) {
        notify(title.hashCode() xor text.hashCode(), NotificationCompat.Builder(ctx, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setContentIntent(openIntent(null)).setAutoCancel(true))
    }
}
