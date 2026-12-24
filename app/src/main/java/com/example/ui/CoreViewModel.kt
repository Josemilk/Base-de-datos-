package com.example.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.CoreDbApplication
import com.example.data.CoreRepository
import com.example.data.local.AppEstado
import com.example.data.local.AppRegistrada
import com.example.data.local.AppSummaryRow
import com.example.data.local.ColaSyncItem
import com.example.data.local.CoreSettings
import com.example.data.local.DatoApp
import com.example.data.local.LogComportamiento
import com.example.data.local.LogNivel
import com.example.mqtt.BrokerMetrics
import com.example.mqtt.CoreMqttBrokerService
import com.example.security.CertInfo
import com.example.storage.BackupWorker
import com.example.storage.StorageStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface UiNotice {
    data class Snack(val message: String) : UiNotice
    data class ShareFile(val file: File, val mimeType: String, val chooserTitle: String) : UiNotice
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CoreViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CoreDbApplication
    private val container = app.container
    private val repo = container.repository
    private val prefs = container.preferences
    private val broker = container.broker
    private val tlsManager = container.tlsCertManager
    private val sdStorage = container.sdStorage
    private val paho = container.pahoClient

    val apps: StateFlow<List<AppSummaryRow>> = repo.appSummaries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentLogs: StateFlow<List<LogComportamiento>> = repo.recentLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalPendingSync: StateFlow<Int> = repo.totalPendingSync
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalErrors: StateFlow<Int> = repo.totalErrors
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalRecords: StateFlow<Int> = repo.totalRecords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val settings: StateFlow<CoreSettings> = prefs.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CoreSettings())

    val brokerMetrics: StateFlow<BrokerMetrics> = broker.metrics

    private val _selectedAppId = MutableStateFlow<String?>(null)
    val selectedAppId: StateFlow<String?> = _selectedAppId.asStateFlow()

    val selectedAppLogs: StateFlow<List<LogComportamiento>> = _selectedAppId
        .flatMapLatest { id -> if (id != null) repo.observeLogsForApp(id) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedAppDatos: StateFlow<List<DatoApp>> = _selectedAppId
        .flatMapLatest { id -> if (id != null) repo.observeDatosForApp(id) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedAppQueue: StateFlow<List<ColaSyncItem>> = _selectedAppId
        .flatMapLatest { id -> if (id != null) repo.observeQueueForApp(id) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _certInfo = MutableStateFlow<CertInfo?>(null)
    val certInfo: StateFlow<CertInfo?> = _certInfo.asStateFlow()

    private val _createdLinkApp = MutableStateFlow<AppRegistrada?>(null)
    val createdLinkApp: StateFlow<AppRegistrada?> = _createdLinkApp.asStateFlow()

    private val _showNewAppDialog = MutableStateFlow(false)
    val showNewAppDialog: StateFlow<Boolean> = _showNewAppDialog.asStateFlow()

    private val _busyAction = MutableStateFlow(false)
    val busyAction: StateFlow<Boolean> = _busyAction.asStateFlow()

    private val _notices = MutableSharedFlow<UiNotice>(extraBufferCapacity = 8)
    val notices: SharedFlow<UiNotice> = _notices.asSharedFlow()

    private val mediaStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            viewModelScope.launch(Dispatchers.IO) {
                refreshStorageStats()
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addAction(Intent.ACTION_MEDIA_CHECKING)
            addDataScheme("file")
        }
        runCatching {
            ContextCompat.registerReceiver(
                app,
                mediaStateReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val info = tlsManager.ensureCertificateExists()
            _certInfo.value = info
            prefs.saveCertMetadata(info.fingerprintSha256, info.validFrom)
            refreshStorageStats()

            val currentSettings = prefs.current()
            if (currentSettings.brokerAutoStart && !broker.metrics.value.running) {
                withContext(Dispatchers.Main) {
                    CoreMqttBrokerService.start(app, currentSettings.brokerPort, currentSettings.brokerBindLan)
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                refreshStorageStats()
                delay(5_000L)
            }
        }
    }

    override fun onCleared() {
        runCatching { app.unregisterReceiver(mediaStateReceiver) }
        super.onCleared()
    }

    fun createSdPickerIntent(): Intent = sdStorage.createPreferredSdTreeIntent()

    fun refreshStorageNow() {
        viewModelScope.launch {
            _busyAction.value = true
            refreshStorageStats()
            _busyAction.value = false
            val stats = _storageStats.value
            val message = if (stats.sdDetected) {
                val space = stats.sdFreeBytes?.let { com.example.util.Formatters.formatBytes(it) } ?: "espacio n/d"
                "SD detectada: ${stats.sdVolumeLabel} ($space libre)"
            } else {
                "No se detectó ninguna Micro SD montada en este dispositivo."
            }
            _notices.emit(UiNotice.Snack(message))
        }
    }

    fun openNewAppDialog() {
        _createdLinkApp.value = null
        _showNewAppDialog.value = true
    }

    fun closeNewAppDialog() {
        _showNewAppDialog.value = false
        _createdLinkApp.value = null
    }

    fun showQrForExistingApp(appItem: AppRegistrada) {
        _createdLinkApp.value = appItem
        _showNewAppDialog.value = true
    }

    fun createNewApp(nombre: String) {
        viewModelScope.launch {
            if (nombre.isBlank()) {
                _notices.emit(UiNotice.Snack("Escribe el nombre de la nueva aplicación."))
                return@launch
            }
            val created = withContext(Dispatchers.IO) {
                repo.registerNewApp(nombre)
            }
            _createdLinkApp.value = created
            refreshStorageStats()
        }
    }

    fun selectAppDetail(appId: String?) {
        _selectedAppId.value = appId
    }

    fun toggleBlockApp(appItem: AppRegistrada) {
        viewModelScope.launch(Dispatchers.IO) {
            val next = if (appItem.estado == AppEstado.BLOQUEADA) AppEstado.ACTIVA else AppEstado.BLOQUEADA
            repo.setAppEstado(appItem.idApp, next)
            _notices.emit(
                UiNotice.Snack(
                    if (next == AppEstado.BLOQUEADA) "${appItem.nombre} bloqueada" else "${appItem.nombre} reactivada"
                )
            )
        }
    }

    fun setAppEstado(appId: String, estado: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.setAppEstado(appId, estado)
            _notices.emit(UiNotice.Snack("Estado actualizado a $estado"))
        }
    }

    fun deleteDato(dato: DatoApp) {
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = repo.deleteDato(dato.idApp, dato.tabla, dato.clave, "CoreDB:UI")
            refreshStorageStats()
            _notices.emit(
                UiNotice.Snack(
                    if (deleted) "Registro ${dato.tabla}/${dato.clave} eliminado" else "No se encontró el registro"
                )
            )
        }
    }

    fun deleteApp(appItem: AppRegistrada) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteApp(appItem.idApp)
            if (_selectedAppId.value == appItem.idApp) _selectedAppId.value = null
            refreshStorageStats()
            _notices.emit(UiNotice.Snack("Aplicación ${appItem.nombre} eliminada"))
        }
    }

    fun clearAllApps() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearAllAppsAndData()
            _selectedAppId.value = null
            refreshStorageStats()
            _notices.emit(UiNotice.Snack("Panel vaciado: apps, datos, cola y logs eliminados"))
        }
    }

    fun clearDatosForApp(appId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearDatosForApp(appId)
            refreshStorageStats()
            _notices.emit(UiNotice.Snack("Datos de $appId vaciados"))
        }
    }

    fun clearQueueForApp(appId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearQueueForApp(appId)
            _notices.emit(UiNotice.Snack("Cola de $appId vaciada"))
        }
    }

    fun clearAllQueue() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearAllQueue()
            _notices.emit(UiNotice.Snack("cola_sync vaciada por completo"))
        }
    }

    fun deleteQueueItem(item: ColaSyncItem) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteQueueItem(item.id)
            _notices.emit(UiNotice.Snack("Paquete #${item.id} eliminado de cola_sync"))
        }
    }

    fun clearLogsForApp(appId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearLogsForApp(appId)
            _notices.emit(UiNotice.Snack("Logs de $appId vaciados"))
        }
    }

    fun clearAllLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearAllLogs()
            _notices.emit(UiNotice.Snack("Logs vaciados"))
        }
    }

    fun deleteLogItem(log: LogComportamiento) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteLogItem(log.id)
        }
    }

    fun resetBrokerMetrics() {
        broker.resetMetrics()
        viewModelScope.launch {
            _notices.emit(UiNotice.Snack("Contadores y gráfica del monitor reiniciados"))
        }
    }

    fun unlinkSdFolder() {
        viewModelScope.launch(Dispatchers.IO) {
            val currentUri = prefs.current().sdTreeUri
            sdStorage.releaseTreePermission(currentUri)
            prefs.clearSdUri()
            BackupWorker.cancel(app)
            refreshStorageStats()
            _notices.emit(UiNotice.Snack("Carpeta SAF desvinculada"))
        }
    }

    fun clearBackupHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            prefs.clearBackupMetadata()
            _notices.emit(UiNotice.Snack("Historial de respaldo borrado"))
        }
    }

    fun resetStorageSettings() {
        viewModelScope.launch(Dispatchers.IO) {
            val currentUri = prefs.current().sdTreeUri
            sdStorage.releaseTreePermission(currentUri)
            prefs.resetToDefaults()
            BackupWorker.cancel(app)
            if (brokerMetrics.value.running) {
                withContext(Dispatchers.Main) { CoreMqttBrokerService.stop(app) }
                delay(400L)
                withContext(Dispatchers.Main) { CoreMqttBrokerService.start(app, 8883, false) }
            }
            refreshStorageStats()
            _notices.emit(UiNotice.Snack("Ajustes de SD y broker restablecidos"))
        }
    }

    fun toggleBroker() {
        val current = settings.value
        if (brokerMetrics.value.running) {
            CoreMqttBrokerService.stop(app)
        } else {
            CoreMqttBrokerService.start(app, current.brokerPort, current.brokerBindLan)
        }
    }

    fun updateBrokerPort(portText: String) {
        val parsed = portText.trim().toIntOrNull()
        if (parsed == null || parsed !in 1024..65535) {
            viewModelScope.launch {
                _notices.emit(UiNotice.Snack("Puerto inválido (usa un valor entre 1024 y 65535)."))
            }
            return
        }
        viewModelScope.launch {
            prefs.setBrokerPort(parsed)
            if (brokerMetrics.value.running) {
                CoreMqttBrokerService.stop(app)
                delay(400L)
                CoreMqttBrokerService.start(app, parsed, settings.value.brokerBindLan)
            }
            _notices.emit(UiNotice.Snack("Puerto MQTT TLS actualizado a $parsed"))
        }
    }

    fun setBrokerBindLan(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBrokerBindLan(enabled)
            if (brokerMetrics.value.running) {
                CoreMqttBrokerService.stop(app)
                delay(400L)
                CoreMqttBrokerService.start(app, settings.value.brokerPort, enabled)
            }
            _notices.emit(
                UiNotice.Snack(
                    if (enabled) "Escucha LAN habilitada (0.0.0.0) con TLS" else "Escucha restringida a local (127.0.0.1)"
                )
            )
        }
    }

    fun verifyBrokerTls(targetApp: AppRegistrada? = null) {
        viewModelScope.launch {
            val chosen = targetApp ?: apps.value.firstOrNull { it.app.estado == AppEstado.ACTIVA }?.app
            if (chosen == null) {
                _notices.emit(UiNotice.Snack("Registra primero una aplicación activa con el botón +."))
                return@launch
            }
            _busyAction.value = true
            val res = paho.verifyBrokerHandshake(chosen.idApp, chosen.tokenLink, settings.value.brokerPort)
            _busyAction.value = false
            res.onSuccess { msg ->
                _notices.emit(UiNotice.Snack(msg))
            }.onFailure { err ->
                _notices.emit(UiNotice.Snack("Error TLS: ${err.message ?: "broker detenido"}"))
            }
        }
    }

    fun flushSyncQueueNow() {
        viewModelScope.launch {
            _busyAction.value = true
            val result = paho.flushQueue(port = settings.value.brokerPort, forceAllPending = true)
            _busyAction.value = false
            refreshStorageStats()
            _notices.emit(UiNotice.Snack(result.message))
        }
    }

    fun onSdFolderSelected(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val label = sdStorage.persistTreePermission(uri)
                prefs.saveSdUri(uri.toString(), label)
                if (prefs.current().autoBackup24h) {
                    BackupWorker.schedule(app)
                }
                repo.logEvent(
                    idApp = CoreRepository.SYSTEM_APP_ID,
                    evento = "SAF_SD_VINCULADA",
                    detalle = "Permiso persistente guardado para carpeta SAF: $label",
                    nivel = LogNivel.SECURITY,
                )
                refreshStorageStats()
                _notices.emit(UiNotice.Snack("Micro SD vinculada: $label"))
            } catch (e: Exception) {
                _notices.emit(UiNotice.Snack("No se pudo persistir permiso SAF: ${e.message}"))
            }
        }
    }

    fun setAutoBackup24h(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setAutoBackup24h(enabled)
            if (enabled && settings.value.sdTreeUri.isNotBlank()) {
                BackupWorker.schedule(app)
                _notices.emit(UiNotice.Snack("Backup automático 24h activado"))
            } else if (enabled) {
                BackupWorker.cancel(app)
                _notices.emit(UiNotice.Snack("Activado: selecciona la carpeta SAF de la Micro SD para iniciar respaldos."))
            } else {
                BackupWorker.cancel(app)
                _notices.emit(UiNotice.Snack("Backup automático pausado"))
            }
        }
    }

    fun runManualBackup() {
        viewModelScope.launch {
            _busyAction.value = true
            val res = sdStorage.performEncryptedBackup()
            _busyAction.value = false
            refreshStorageStats()
            res.onSuccess { b ->
                _notices.emit(
                    UiNotice.Snack("Backup ${b.fileName} (${b.sha256Short}) en ${b.destinationLabel}")
                )
            }.onFailure { err ->
                _notices.emit(UiNotice.Snack("Backup cancelado: ${err.message}"))
            }
        }
    }

    fun exportLogs() {
        viewModelScope.launch {
            _busyAction.value = true
            val safResult = sdStorage.saveLogsToSafIfConfigured()
            val fileResult = sdStorage.prepareLogsExportFile()
            _busyAction.value = false
            fileResult.onSuccess { file ->
                if (safResult.isSuccess) {
                    _notices.emit(UiNotice.Snack("Logs guardados en SD: ${safResult.getOrNull()}"))
                }
                _notices.emit(
                    UiNotice.ShareFile(
                        file = file,
                        mimeType = "application/octet-stream",
                        chooserTitle = "Exportar logs de CoreDB",
                    )
                )
            }.onFailure { err ->
                _notices.emit(UiNotice.Snack(err.message ?: "No hay logs para exportar."))
            }
        }
    }

    fun exportCaCertificate() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { tlsManager.ensureCertificateExists() }
            _notices.emit(
                UiNotice.ShareFile(
                    file = tlsManager.caPemFile,
                    mimeType = "application/x-x509-ca-cert",
                    chooserTitle = "Exportar certificado CA CoreDB",
                )
            )
        }
    }

    fun rotateTlsCertificate() {
        viewModelScope.launch(Dispatchers.IO) {
            _busyAction.value = true
            val info = tlsManager.rotateCertificate()
            _certInfo.value = info
            prefs.saveCertMetadata(info.fingerprintSha256, info.validFrom)
            repo.logEvent(
                idApp = CoreRepository.SYSTEM_APP_ID,
                evento = "TLS_CERT_ROTADO",
                detalle = "Nuevo certificado X.509 auto-firmado generado (${info.fingerprintSha256.take(23)}…).",
                nivel = LogNivel.SECURITY,
            )
            if (brokerMetrics.value.running) {
                withContext(Dispatchers.Main) {
                    CoreMqttBrokerService.stop(app)
                }
                delay(400L)
                val s = prefs.current()
                withContext(Dispatchers.Main) {
                    CoreMqttBrokerService.start(app, s.brokerPort, s.brokerBindLan)
                }
            }
            _busyAction.value = false
            _notices.emit(UiNotice.Snack("Certificado TLS regenerado. Re-exporta coredb_ca.crt."))
        }
    }

    fun handleIncomingConnectUri(uri: Uri) {
        val appId = uri.getQueryParameter("app").orEmpty()
        val token = uri.getQueryParameter("token").orEmpty()
        if (appId.isNotBlank() && token.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                val ok = repo.validateToken(appId, token, "DeepLink:app://conectar")
                _notices.emit(
                    UiNotice.Snack(
                        if (ok) "Enlace válido para $appId" else "Enlace inválido o app bloqueada ($appId)"
                    )
                )
            }
        }
    }

    fun copyAndNotify(label: String, value: String) {
        viewModelScope.launch {
            _notices.emit(UiNotice.Snack("$label copiado"))
        }
    }

    private suspend fun refreshStorageStats() {
        _storageStats.value = sdStorage.inspectStorageStats()
    }
}
