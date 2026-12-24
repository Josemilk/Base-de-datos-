package com.example.mqtt

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.CoreDbApplication
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano (dataSync) que mantiene vivo el Broker MQTT TLS embebido.
 */
class CoreMqttBrokerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tickJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as CoreDbApplication
        val port = intent?.getIntExtra(EXTRA_PORT, 8883) ?: 8883
        val bindLan = intent?.getBooleanExtra(EXTRA_BIND_LAN, false) ?: false

        if (intent?.action == ACTION_STOP) {
            app.container.broker.stop()
            tickJob?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification(port))
        app.container.broker.start(port = port, bindLan = bindLan)

        if (tickJob?.isActive != true) {
            tickJob = scope.launch {
                while (isActive) {
                    delay(2_000L)
                    app.container.broker.recordTrafficTick()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        tickJob?.cancel()
        val app = application as CoreDbApplication
        app.container.broker.stop()
        super.onDestroy()
    }

    private fun buildNotification(port: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CoreDbApplication.CHANNEL_BROKER)
            .setSmallIcon(R.drawable.ic_stat_coredb)
            .setContentTitle(getString(R.string.notif_broker_title))
            .setContentText(getString(R.string.notif_broker_text, port))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pending)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "coredb.action.START_BROKER"
        const val ACTION_STOP = "coredb.action.STOP_BROKER"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_BIND_LAN = "extra_bind_lan"

        fun start(context: Context, port: Int, bindLan: Boolean) {
            val intent = Intent(context, CoreMqttBrokerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PORT, port)
                putExtra(EXTRA_BIND_LAN, bindLan)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, CoreMqttBrokerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
