package pl.krykom.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import pl.krykom.Graph
import pl.krykom.R
import pl.krykom.alarm.AlarmController
import pl.krykom.ui.MainActivity
import pl.krykom.ui.Permissions

/** Keeps BLE mesh running in the background with a permanent "Tryb kryzysowy aktywny" notification. */
class MeshService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, AlarmController.CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Tryb kryzysowy aktywny")
            .setContentText("KryKom przekazuje wiadomości przez Bluetooth – bez internetu")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        try {
            ServiceCompat.startForeground(this, 1, n, type)
        } catch (e: Exception) {
            stopSelf(); return
        }
        Graph.engine.startTransport(this)
        Graph.location.start()
        Graph.messenger.helloIfDue()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        Graph.engine.stopTransport()
        Graph.location.stop()
        super.onDestroy()
    }

    companion object {
        fun start(ctx: Context) {
            if (!Permissions.allGranted(ctx)) return
            // Android 12+ refuses foreground-service starts from the background; the UI retries on next open.
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, MeshService::class.java)) }
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, MeshService::class.java)) }
    }
}
