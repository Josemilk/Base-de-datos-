package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.data.CoreRepository
import com.example.data.local.CoreDatabase
import com.example.data.local.CorePreferences
import com.example.data.local.KeyVault
import com.example.mqtt.CoreMqttBroker
import com.example.mqtt.PahoLocalClient
import com.example.security.TlsCertManager
import com.example.storage.BackupWorker
import com.example.storage.SdStorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val keyVault = KeyVault(application)
    val preferences = CorePreferences(application)
    val database = CoreDatabase.getInstance(application, keyVault)
    val repository = CoreRepository(database, keyVault)
    val tlsCertManager = TlsCertManager(application, keyVault)
    val broker = CoreMqttBroker(repository, tlsCertManager)
    val pahoClient = PahoLocalClient(repository, tlsCertManager)
    val sdStorage = SdStorageManager(application, database, repository, preferences)
}

class CoreDbApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
        appScope.launch {
            val settings = container.preferences.current()
            if (settings.autoBackup24h && settings.sdTreeUri.isNotBlank()) {
                BackupWorker.schedule(this@CoreDbApplication)
            } else if (!settings.autoBackup24h) {
                BackupWorker.cancel(this@CoreDbApplication)
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_BROKER,
                getString(R.string.notif_channel_broker),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_broker_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_BROKER = "coredb_mqtt_broker"
    }
}
