package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.coreDataStore: DataStore<Preferences> by preferencesDataStore(name = "coredb_settings")

data class CoreSettings(
    val sdTreeUri: String = "",
    val sdDisplayLabel: String = "",
    val autoBackup24h: Boolean = true,
    val lastBackupAt: Long = 0L,
    val lastBackupFileName: String = "",
    val brokerPort: Int = 8883,
    val brokerBindLan: Boolean = false,
    val brokerAutoStart: Boolean = true,
    val certFingerprint: String = "",
    val certCreatedAt: Long = 0L,
)

class CorePreferences(private val context: Context) {

    val settings: Flow<CoreSettings> = context.coreDataStore.data.map { prefs ->
        CoreSettings(
            sdTreeUri = prefs[KEY_SD_URI] ?: "",
            sdDisplayLabel = prefs[KEY_SD_LABEL] ?: "",
            autoBackup24h = prefs[KEY_AUTO_BACKUP] ?: true,
            lastBackupAt = prefs[KEY_LAST_BACKUP_AT] ?: 0L,
            lastBackupFileName = prefs[KEY_LAST_BACKUP_FILE] ?: "",
            brokerPort = prefs[KEY_BROKER_PORT] ?: 8883,
            brokerBindLan = prefs[KEY_BIND_LAN] ?: false,
            brokerAutoStart = prefs[KEY_AUTO_START] ?: true,
            certFingerprint = prefs[KEY_CERT_FP] ?: "",
            certCreatedAt = prefs[KEY_CERT_AT] ?: 0L,
        )
    }

    suspend fun current(): CoreSettings = settings.first()

    suspend fun saveSdUri(uri: String, label: String) {
        context.coreDataStore.edit {
            it[KEY_SD_URI] = uri
            it[KEY_SD_LABEL] = label
        }
    }

    suspend fun clearSdUri() {
        context.coreDataStore.edit {
            it.remove(KEY_SD_URI)
            it.remove(KEY_SD_LABEL)
        }
    }

    suspend fun setAutoBackup24h(enabled: Boolean) {
        context.coreDataStore.edit { it[KEY_AUTO_BACKUP] = enabled }
    }

    suspend fun recordBackup(timestamp: Long, fileName: String) {
        context.coreDataStore.edit {
            it[KEY_LAST_BACKUP_AT] = timestamp
            it[KEY_LAST_BACKUP_FILE] = fileName
        }
    }

    suspend fun setBrokerBindLan(bindLan: Boolean) {
        context.coreDataStore.edit { it[KEY_BIND_LAN] = bindLan }
    }

    suspend fun setBrokerPort(port: Int) {
        context.coreDataStore.edit { it[KEY_BROKER_PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun clearBackupMetadata() {
        context.coreDataStore.edit {
            it.remove(KEY_LAST_BACKUP_AT)
            it.remove(KEY_LAST_BACKUP_FILE)
        }
    }

    suspend fun resetToDefaults() {
        context.coreDataStore.edit {
            it.remove(KEY_SD_URI)
            it.remove(KEY_SD_LABEL)
            it.remove(KEY_LAST_BACKUP_AT)
            it.remove(KEY_LAST_BACKUP_FILE)
            it[KEY_AUTO_BACKUP] = true
            it[KEY_BROKER_PORT] = 8883
            it[KEY_BIND_LAN] = false
            it[KEY_AUTO_START] = true
        }
    }

    suspend fun saveCertMetadata(fingerprint: String, createdAt: Long) {
        context.coreDataStore.edit {
            it[KEY_CERT_FP] = fingerprint
            it[KEY_CERT_AT] = createdAt
        }
    }

    companion object {
        private val KEY_SD_URI = stringPreferencesKey("sd_tree_uri")
        private val KEY_SD_LABEL = stringPreferencesKey("sd_display_label")
        private val KEY_AUTO_BACKUP = booleanPreferencesKey("auto_backup_24h")
        private val KEY_LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        private val KEY_LAST_BACKUP_FILE = stringPreferencesKey("last_backup_file")
        private val KEY_BROKER_PORT = intPreferencesKey("broker_port")
        private val KEY_BIND_LAN = booleanPreferencesKey("broker_bind_lan")
        private val KEY_AUTO_START = booleanPreferencesKey("broker_auto_start")
        private val KEY_CERT_FP = stringPreferencesKey("cert_fingerprint")
        private val KEY_CERT_AT = longPreferencesKey("cert_created_at")
    }
}
