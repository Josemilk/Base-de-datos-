package com.example.mqtt

import com.example.data.CoreRepository
import com.example.data.local.ColaSyncItem
import com.example.data.local.LogNivel
import com.example.security.TlsCertManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject

data class SyncFlushResult(
    val ackedCount: Int,
    val retriedCount: Int,
    val message: String,
)

/**
 * Cliente real Eclipse Paho MQTT v3 con TLS 1.2/1.3 fijado al certificado CA de CoreDB.
 * - verifyBrokerHandshake: comprueba handshake TLS + autenticación sin escribir datos falsos en DB.
 * - flushQueue: envía paquetes reales pendientes en cola_sync con QoS 1 y solo borra tras PUBACK.
 */
class PahoLocalClient(
    private val repository: CoreRepository,
    private val tlsCertManager: TlsCertManager,
) {
    suspend fun verifyBrokerHandshake(appId: String, token: String, port: Int): Result<String> =
        withContext(Dispatchers.IO) {
            var client: MqttClient? = null
            val startMs = System.currentTimeMillis()
            try {
                val uri = "ssl://127.0.0.1:$port"
                val clientId = "verify_${appId.take(10)}_${startMs % 10000}"
                client = MqttClient(uri, clientId, MemoryPersistence())
                client.connect(buildOptions(appId, token))
                val connected = client.isConnected
                val latency = System.currentTimeMillis() - startMs
                client.disconnect()
                client.close()
                if (connected) {
                    Result.success("TLS + auth verificados en $uri (${latency} ms)")
                } else {
                    Result.failure(IllegalStateException("El broker no confirmó la conexión."))
                }
            } catch (e: Exception) {
                try {
                    client?.close()
                } catch (_: Exception) {
                }
                Result.failure(e)
            }
        }

    suspend fun flushQueue(port: Int, forceAllPending: Boolean = false): SyncFlushResult =
        withContext(Dispatchers.IO) {
            val dueItems = repository.getDueSyncItems(forceAllPending)
            if (dueItems.isEmpty()) {
                return@withContext SyncFlushResult(0, 0, "cola_sync sin paquetes pendientes.")
            }

            var acked = 0
            var retried = 0
            val grouped = dueItems.groupBy { it.idApp }

            for ((appId, items) in grouped) {
                val app = repository.getApp(appId)
                if (app == null) {
                    items.forEach { repository.markSyncRetry(it, "app_no_encontrada") }
                    retried += items.size
                    continue
                }
                var client: MqttClient? = null
                try {
                    val uri = "ssl://127.0.0.1:$port"
                    client = MqttClient(
                        uri,
                        "sync_${appId.take(8)}_${System.currentTimeMillis() % 10000}",
                        MemoryPersistence(),
                    )
                    client.connect(buildOptions(app.idApp, app.tokenLink))

                    for (item in items) {
                        val ok = publishSingleItem(client, app.idApp, item)
                        if (ok) {
                            repository.markSyncAcked(item.id, app.idApp)
                            acked++
                        } else {
                            repository.markSyncRetry(item, "sin_puback")
                            retried++
                        }
                    }
                    client.disconnect()
                    client.close()
                } catch (e: Exception) {
                    try {
                        client?.close()
                    } catch (_: Exception) {
                    }
                    val reason = e.message?.take(60) ?: "broker_offline"
                    items.forEach { repository.markSyncRetry(it, reason) }
                    retried += items.size
                    repository.logEvent(
                        idApp = appId,
                        evento = "SYNC_OFFLINE",
                        detalle = "No se pudo conectar por MQTT TLS ($reason). Backoff programado.",
                        nivel = LogNivel.WARN,
                    )
                }
            }

            SyncFlushResult(
                ackedCount = acked,
                retriedCount = retried,
                message = "Confirmados: $acked • Reprogramados: $retried",
            )
        }

    private fun publishSingleItem(client: MqttClient, appId: String, item: ColaSyncItem): Boolean {
        return try {
            val topic = if (item.accion.contains("actualizar")) {
                CoreRepository.topicActualizar(appId)
            } else {
                CoreRepository.topicNuevo(appId)
            }
            val packet = JSONObject()
                .put("tabla", "sync_cola")
                .put("clave", "pkg_${item.id}")
                .put("accion", item.accion)
                .put("valor", item.datosJson)
                .toString()
            val message = MqttMessage(packet.toByteArray(Charsets.UTF_8)).apply {
                qos = 1
                isRetained = false
            }
            client.publish(topic, message)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun buildOptions(appId: String, token: String): MqttConnectOptions {
        return MqttConnectOptions().apply {
            userName = appId
            password = token.toCharArray()
            isCleanSession = true
            isAutomaticReconnect = false
            connectionTimeout = 5
            keepAliveInterval = 20
            socketFactory = tlsCertManager.createClientSslSocketFactory()
        }
    }
}
