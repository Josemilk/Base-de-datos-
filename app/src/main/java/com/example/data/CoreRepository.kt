package com.example.data

import android.net.Uri
import com.example.data.local.AppEstado
import com.example.data.local.AppRegistrada
import com.example.data.local.AppSummaryRow
import com.example.data.local.ColaSyncItem
import com.example.data.local.CoreDatabase
import com.example.data.local.DatoApp
import com.example.data.local.KeyVault
import com.example.data.local.LogComportamiento
import com.example.data.local.LogNivel
import com.example.data.local.SyncEstado
import com.example.util.Formatters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

class CoreRepository(
    val database: CoreDatabase,
    private val keyVault: KeyVault,
) {
    private val appsDao = database.appsDao()
    private val datosDao = database.datosDao()
    private val colaDao = database.colaSyncDao()
    private val logsDao = database.logsDao()

    val appSummaries: Flow<List<AppSummaryRow>> = combine(
        appsDao.observeAll(),
        colaDao.observePendingCountsGrouped(),
        logsDao.observeErrorCountsGrouped(),
        datosDao.observeCountsGrouped(),
    ) { apps, pendingList, errorList, dataList ->
        val pendingMap = pendingList.associate { it.idApp to it.count }
        val errorMap = errorList.associate { it.idApp to it.count }
        val dataMap = dataList.associate { it.idApp to it.count }
        apps.map { app ->
            AppSummaryRow(
                app = app,
                mensajesPendientes = pendingMap[app.idApp] ?: 0,
                errores = errorMap[app.idApp] ?: 0,
                totalRegistros = dataMap[app.idApp] ?: 0,
            )
        }
    }

    val recentLogs: Flow<List<LogComportamiento>> = logsDao.observeRecent()
    val allQueueItems: Flow<List<ColaSyncItem>> = colaDao.observeAll()
    val totalPendingSync: Flow<Int> = colaDao.observeTotalPending()
    val totalErrors: Flow<Int> = logsDao.observeTotalErrors()
    val totalRecords: Flow<Int> = datosDao.observeTotalCount()

    fun observeLogsForApp(idApp: String): Flow<List<LogComportamiento>> = logsDao.observeByApp(idApp)
    fun observeDatosForApp(idApp: String): Flow<List<DatoApp>> = datosDao.observeByApp(idApp)
    fun observeQueueForApp(idApp: String): Flow<List<ColaSyncItem>> = colaDao.observeByApp(idApp)

    suspend fun getApp(idApp: String): AppRegistrada? = appsDao.getById(idApp)

    suspend fun registerNewApp(nombreInput: String): AppRegistrada {
        val cleanName = nombreInput.trim().take(60)
        require(cleanName.isNotEmpty()) { "El nombre de la aplicación es obligatorio." }
        val now = System.currentTimeMillis()
        var appId = keyVault.generateAppId(cleanName)
        while (appsDao.getById(appId) != null) {
            appId = keyVault.generateAppId(cleanName)
        }
        val token = keyVault.generateSecretToken()
        val app = AppRegistrada(
            idApp = appId,
            nombre = cleanName,
            tokenLink = token,
            fechaCreacion = now,
            ultimoAcceso = 0L,
            estado = AppEstado.ACTIVA,
        )
        appsDao.insert(app)

        logEvent(
            idApp = appId,
            evento = "APP_REGISTRADA",
            detalle = "Aplicación \"$cleanName\" registrada con token único y aislamiento por id_app.",
            nivel = LogNivel.SECURITY,
        )
        return app
    }

    suspend fun setAppEstado(idApp: String, nuevoEstado: String) {
        appsDao.updateEstado(idApp, nuevoEstado)
        val nivel = if (nuevoEstado == AppEstado.ACTIVA) LogNivel.INFO else LogNivel.SECURITY
        logEvent(
            idApp = idApp,
            evento = "ESTADO_${nuevoEstado.uppercase()}",
            detalle = "Estado cambiado manualmente a $nuevoEstado.",
            nivel = nivel,
        )
    }

    suspend fun deleteApp(idApp: String) {
        datosDao.deleteAllForApp(idApp)
        colaDao.deleteAllForApp(idApp)
        logsDao.deleteAllForApp(idApp)
        appsDao.deleteById(idApp)
        logEvent(
            idApp = SYSTEM_APP_ID,
            evento = "APP_ELIMINADA",
            detalle = "Se eliminó el registro y datos aislados de $idApp.",
            nivel = LogNivel.SECURITY,
        )
    }

    suspend fun clearAllAppsAndData() {
        datosDao.deleteAll()
        colaDao.deleteAll()
        logsDao.deleteAll()
        appsDao.deleteAll()
    }

    suspend fun clearDatosForApp(idApp: String) {
        datosDao.deleteAllForApp(idApp)
    }

    suspend fun clearQueueForApp(idApp: String) {
        colaDao.deleteAllForApp(idApp)
    }

    suspend fun clearAllQueue() {
        colaDao.deleteAll()
    }

    suspend fun deleteQueueItem(id: Long) {
        colaDao.deleteAcked(id)
    }

    suspend fun clearLogsForApp(idApp: String) {
        logsDao.deleteAllForApp(idApp)
    }

    suspend fun clearAllLogs() {
        logsDao.deleteAll()
    }

    suspend fun deleteLogItem(id: Long) {
        logsDao.deleteById(id)
    }

    suspend fun validateToken(idApp: String, token: String, origen: String): Boolean {
        if (idApp.isBlank() || token.isBlank()) {
            logEvent(
                idApp = idApp.ifBlank { "desconocida" },
                evento = "AUTH_RECHAZADA",
                detalle = "Credenciales vacías desde $origen.",
                nivel = LogNivel.ERROR,
            )
            return false
        }
        val app = appsDao.getById(idApp)
        if (app == null) {
            logEvent(
                idApp = idApp,
                evento = "AUTH_APP_INEXISTENTE",
                detalle = "Intento de acceso desde $origen con ID no registrado.",
                nivel = LogNivel.ERROR,
            )
            return false
        }
        if (!keyVault.verifyTokenConstantTime(app.tokenLink, token)) {
            logEvent(
                idApp = idApp,
                evento = "AUTH_TOKEN_INVALIDO",
                detalle = "Token inválido recibido desde $origen.",
                nivel = LogNivel.ERROR,
            )
            return false
        }
        if (app.estado != AppEstado.ACTIVA) {
            logEvent(
                idApp = idApp,
                evento = "AUTH_APP_${app.estado.uppercase()}",
                detalle = "Acceso bloqueado desde $origen (estado actual: ${app.estado}).",
                nivel = LogNivel.WARN,
            )
            return false
        }
        appsDao.updateUltimoAcceso(idApp, System.currentTimeMillis())
        return true
    }

    suspend fun upsertDato(
        idApp: String,
        tabla: String,
        clave: String,
        valorJson: String,
        origen: String,
    ): Boolean {
        val cleanTabla = sanitizeSegment(tabla)
        val cleanClave = sanitizeSegment(clave)
        if (cleanTabla.isEmpty() || cleanClave.isEmpty()) return false
        val normalizedJson = Formatters.normalizeJsonOrWrap(valorJson)
        val now = System.currentTimeMillis()
        datosDao.upsert(
            DatoApp(
                idApp = idApp,
                tabla = cleanTabla,
                clave = cleanClave,
                valorJson = normalizedJson,
                actualizadoEn = now,
            )
        )
        appsDao.updateUltimoAcceso(idApp, now)
        logEvent(
            idApp = idApp,
            evento = "DATO_GUARDADO",
            detalle = "[$origen] $cleanTabla/$cleanClave (${normalizedJson.length} B)",
            nivel = LogNivel.INFO,
        )
        return true
    }

    suspend fun deleteDato(idApp: String, tabla: String, clave: String, origen: String): Boolean {
        val cleanTabla = sanitizeSegment(tabla)
        val cleanClave = sanitizeSegment(clave)
        if (cleanTabla.isEmpty() || cleanClave.isEmpty()) return false
        val existing = datosDao.getOne(idApp, cleanTabla, cleanClave) ?: return false
        datosDao.deleteOne(idApp, cleanTabla, cleanClave)
        appsDao.updateUltimoAcceso(idApp, System.currentTimeMillis())
        logEvent(
            idApp = idApp,
            evento = "DATO_ELIMINADO",
            detalle = "[$origen] $cleanTabla/$cleanClave eliminado (id=${existing.id}).",
            nivel = LogNivel.INFO,
        )
        return true
    }

    suspend fun getDatoJson(idApp: String, tabla: String, clave: String): String? {
        val value = datosDao.getOne(idApp, sanitizeSegment(tabla), sanitizeSegment(clave))?.valorJson
        if (value != null) {
            appsDao.updateUltimoAcceso(idApp, System.currentTimeMillis())
        }
        return value
    }

    suspend fun getDatosTablaJson(idApp: String, tabla: String): String {
        val items = datosDao.getByAppAndTabla(idApp, sanitizeSegment(tabla))
        appsDao.updateUltimoAcceso(idApp, System.currentTimeMillis())
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("clave", item.clave)
                    .put("valor_json", item.valorJson)
                    .put("actualizado_en", item.actualizadoEn)
            )
        }
        return array.toString()
    }

    suspend fun enqueueSync(idApp: String, accion: String, datosJson: String): Long {
        val compact = Formatters.normalizeJsonOrWrap(datosJson)
        val now = System.currentTimeMillis()
        val id = colaDao.insert(
            ColaSyncItem(
                idApp = idApp,
                accion = accion.trim().take(48).ifEmpty { "datos/nuevo" },
                datosJson = compact,
                estado = SyncEstado.PENDIENTE,
                reintentos = 0,
                proximoIntento = now,
                creadoEn = now,
            )
        )
        logEvent(
            idApp = idApp,
            evento = "SYNC_ENCOLADO",
            detalle = "Paquete #$id ($accion) guardado en cola_sync (${compact.length} B).",
            nivel = LogNivel.INFO,
        )
        return id
    }

    suspend fun getDueSyncItems(forceAllPending: Boolean = false): List<ColaSyncItem> {
        val horizon = if (forceAllPending) Long.MAX_VALUE else System.currentTimeMillis()
        return colaDao.getDueItems(SyncEstado.PENDIENTE, horizon, 30)
    }

    suspend fun markSyncAcked(itemId: Long, idApp: String) {
        colaDao.deleteAcked(itemId)
        logEvent(
            idApp = idApp,
            evento = "SYNC_ACK_OK",
            detalle = "Paquete #$itemId confirmado con PUBACK y removido de cola_sync.",
            nivel = LogNivel.INFO,
        )
    }

    suspend fun markSyncRetry(item: ColaSyncItem, reason: String) {
        val nextAttemptCount = item.reintentos + 1
        val delayMs = computeExponentialBackoffMs(nextAttemptCount)
        colaDao.updateRetry(
            id = item.id,
            estado = SyncEstado.PENDIENTE,
            reintentos = nextAttemptCount,
            proximoIntento = System.currentTimeMillis() + delayMs,
        )
        logEvent(
            idApp = item.idApp,
            evento = "SYNC_REINTENTO",
            detalle = "Paquete #${item.id} falló ($reason). Backoff ${delayMs / 1000}s (intento $nextAttemptCount).",
            nivel = LogNivel.WARN,
        )
    }

    suspend fun logEvent(
        idApp: String,
        evento: String,
        detalle: String,
        nivel: String = LogNivel.INFO,
    ) {
        logsDao.insert(
            LogComportamiento(
                idApp = idApp,
                evento = evento,
                fecha = System.currentTimeMillis(),
                detalle = detalle.take(500),
                nivel = nivel,
            )
        )
    }

    suspend fun buildLogsExportJsonLines(): String {
        val logs = logsDao.getAllForExport()
        val sb = StringBuilder()
        logs.forEach { log ->
            val obj = JSONObject()
                .put("fecha", log.fecha)
                .put("fecha_txt", Formatters.formatFullDate(log.fecha))
                .put("id_app", log.idApp)
                .put("nivel", log.nivel)
                .put("evento", log.evento)
                .put("detalle", log.detalle)
            sb.appendLine(obj.toString())
        }
        return sb.toString()
    }

    companion object {
        const val SYSTEM_APP_ID = "_coredb"

        fun buildConnectLink(app: AppRegistrada): String {
            return "app://conectar?app=${Uri.encode(app.idApp)}&token=${Uri.encode(app.tokenLink)}"
        }

        fun topicNuevo(idApp: String): String = "central/app-$idApp/datos/nuevo"
        fun topicActualizar(idApp: String): String = "central/app-$idApp/datos/actualizar"
        const val TOPIC_MONITOR_ESTADO = "central/monitor/estado"

        /**
         * Backoff exponencial: 2s, 4s, 8s, 16s, 32s, 64s, 128s, 256s, máximo 5 min.
         */
        fun computeExponentialBackoffMs(retryCount: Int): Long {
            val exp = min(retryCount.coerceAtLeast(0), 8)
            return min(300_000L, 2_000L * (1L shl exp))
        }

        private fun sanitizeSegment(input: String): String {
            return input.trim()
                .replace(Regex("[^a-zA-Z0-9_\\-.:]"), "")
                .take(64)
        }
    }
}
