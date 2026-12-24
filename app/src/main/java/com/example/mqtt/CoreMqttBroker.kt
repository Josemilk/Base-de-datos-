package com.example.mqtt

import com.example.data.CoreRepository
import com.example.data.local.LogNivel
import com.example.security.TlsCertManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

data class BrokerMetrics(
    val running: Boolean = false,
    val port: Int = 8883,
    val bindHost: String = "127.0.0.1",
    val tlsProtocols: String = "TLSv1.3 / TLSv1.2",
    val connectedAppIds: List<String> = emptyList(),
    val messagesReceived: Long = 0L,
    val messagesSent: Long = 0L,
    val brokerErrors: Long = 0L,
    val trafficHistory: List<Int> = emptyList(),
    val lastError: String? = null,
    val lastActivityAt: Long = 0L,
)

/**
 * Broker MQTT v3.1.1 embebido con TLS 1.2/1.3 corriendo dentro de CoreDB.
 * Autentica cada APK hija contra la tabla cifrada apps_registradas, soporta
 * SUBSCRIBE/UNSUBSCRIBE reales, mensajes retenidos y emite PUBACK solo tras
 * persistir en SQLCipher.
 */
class CoreMqttBroker(
    private val repository: CoreRepository,
    private val tlsCertManager: TlsCertManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)
    private var serverSocket: SSLServerSocket? = null
    private var acceptJob: Job? = null

    private val sessions = ConcurrentHashMap<String, ClientSession>()
    private val retainedMessages = ConcurrentHashMap<String, ByteArray>()
    private val msgInCount = AtomicLong(0L)
    private val msgOutCount = AtomicLong(0L)
    private val errCount = AtomicLong(0L)
    private val currentWindowMsgs = AtomicInteger(0)

    private val _metrics = MutableStateFlow(BrokerMetrics())
    val metrics: StateFlow<BrokerMetrics> = _metrics.asStateFlow()

    private class ClientSession(
        val sessionKey: String,
        val appId: String,
        val socket: SSLSocket,
        private val out: OutputStream,
        val subscriptions: ConcurrentHashMap<String, Int> = ConcurrentHashMap(),
    ) {
        @Synchronized
        fun send(bytes: ByteArray) {
            out.write(bytes)
            out.flush()
        }

        fun close() {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    fun start(port: Int = 8883, bindLan: Boolean = false) {
        if (!running.compareAndSet(false, true)) return
        val bindHost = if (bindLan) "0.0.0.0" else "127.0.0.1"
        acceptJob = scope.launch {
            try {
                val sslContext = tlsCertManager.createServerSslContext()
                val ss = sslContext.serverSocketFactory.createServerSocket(
                    port,
                    32,
                    InetAddress.getByName(bindHost),
                ) as SSLServerSocket

                val allowed = ss.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
                if (allowed.isNotEmpty()) {
                    ss.enabledProtocols = allowed
                }
                ss.reuseAddress = true
                serverSocket = ss

                _metrics.update {
                    it.copy(
                        running = true,
                        port = port,
                        bindHost = bindHost,
                        tlsProtocols = allowed.joinToString(" / ").ifEmpty { "TLSv1.2" },
                        lastError = null,
                    )
                }

                repository.logEvent(
                    idApp = CoreRepository.SYSTEM_APP_ID,
                    evento = "BROKER_INICIADO",
                    detalle = "Broker MQTT TLS escuchando en mqtts://$bindHost:$port (${allowed.joinToString("/")})",
                    nivel = LogNivel.SECURITY,
                )

                acceptLoop(ss)
            } catch (e: Exception) {
                errCount.incrementAndGet()
                running.set(false)
                _metrics.update {
                    it.copy(
                        running = false,
                        brokerErrors = errCount.get(),
                        lastError = e.message ?: "Error al iniciar socket TLS",
                    )
                }
                repository.logEvent(
                    idApp = CoreRepository.SYSTEM_APP_ID,
                    evento = "BROKER_ERROR_INICIO",
                    detalle = e.message ?: "No se pudo abrir el puerto $port",
                    nivel = LogNivel.ERROR,
                )
            }
        }
    }

    @Synchronized
    fun stop() {
        if (!running.getAndSet(false)) return
        acceptJob?.cancel()
        acceptJob = null
        sessions.values.forEach { it.close() }
        sessions.clear()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        _metrics.update {
            it.copy(
                running = false,
                connectedAppIds = emptyList(),
            )
        }
        scope.launch {
            repository.logEvent(
                idApp = CoreRepository.SYSTEM_APP_ID,
                evento = "BROKER_DETENIDO",
                detalle = "Broker MQTT TLS detenido manualmente.",
                nivel = LogNivel.INFO,
            )
        }
    }

    private fun acceptLoop(ss: SSLServerSocket) {
        while (running.get() && !ss.isClosed) {
            try {
                val clientSocket = ss.accept() as SSLSocket
                clientSocket.soTimeout = 90_000
                scope.launch { handleClient(clientSocket) }
            } catch (e: Exception) {
                if (running.get()) {
                    errCount.incrementAndGet()
                    _metrics.update {
                        it.copy(
                            brokerErrors = errCount.get(),
                            lastError = e.message,
                        )
                    }
                }
            }
        }
    }

    private suspend fun handleClient(socket: SSLSocket) {
        var session: ClientSession? = null
        try {
            socket.startHandshake()
            val input = DataInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val first = MqttPacketCodec.readPacket(input) ?: return
            if (first.type != MqttPacketCodec.TYPE_CONNECT) {
                socket.close()
                return
            }

            val connect = MqttPacketCodec.parseConnect(first.payload)
            val appId = connect.username.orEmpty().trim()
            val token = connect.password.orEmpty()

            val authorized = repository.validateToken(appId, token, "MQTT-TLS")
            if (!authorized) {
                errCount.incrementAndGet()
                output.write(MqttPacketCodec.encodeConnAck(false, MqttPacketCodec.CONNACK_NOT_AUTHORIZED))
                output.flush()
                publishMetricsSnapshot(broadcastMonitor = false)
                socket.close()
                return
            }

            val sessionKey = "${appId}_${connect.clientId}_${System.nanoTime()}"
            session = ClientSession(sessionKey, appId, socket, output)
            sessions[sessionKey] = session
            session.send(MqttPacketCodec.encodeConnAck(false, MqttPacketCodec.CONNACK_ACCEPTED))

            repository.logEvent(
                idApp = appId,
                evento = "MQTT_CONECTADO",
                detalle = "Cliente ${connect.clientId} conectado vía ${socket.session.protocol}.",
                nivel = LogNivel.INFO,
            )
            publishMetricsSnapshot(broadcastMonitor = true)

            while (running.get() && !socket.isClosed) {
                val packet = MqttPacketCodec.readPacket(input) ?: break
                when (packet.type) {
                    MqttPacketCodec.TYPE_PINGREQ -> {
                        session.send(MqttPacketCodec.encodePingResp())
                    }
                    MqttPacketCodec.TYPE_SUBSCRIBE -> {
                        val sub = MqttPacketCodec.parseSubscribe(packet.payload)
                        val granted = sub.topics.map { (filter, qos) ->
                            val allowedTopic = filter == CoreRepository.TOPIC_MONITOR_ESTADO ||
                                filter.startsWith("central/app-$appId/")
                            if (allowedTopic) {
                                session.subscriptions[filter] = qos.coerceIn(0, 1)
                                qos.coerceIn(0, 1)
                            } else {
                                repository.logEvent(
                                    idApp = appId,
                                    evento = "MQTT_SUB_DENEGADA",
                                    detalle = "Suscripción fuera de ámbito rechazada: $filter",
                                    nivel = LogNivel.ERROR,
                                )
                                0x80
                            }
                        }
                        session.send(MqttPacketCodec.encodeSubAck(sub.packetId, granted))
                        // Entregar mensajes retenidos coincidentes al nuevo suscriptor
                        sub.topics.zip(granted).forEach { (pair, qosCode) ->
                            if (qosCode != 0x80) {
                                val filter = pair.first
                                retainedMessages.forEach { (topic, payload) ->
                                    if (MqttPacketCodec.topicMatches(filter, topic)) {
                                        try {
                                            session.send(MqttPacketCodec.encodePublish(topic, payload, qos = 0))
                                            msgOutCount.incrementAndGet()
                                        } catch (_: Exception) {
                                        }
                                    }
                                }
                            }
                        }
                    }
                    MqttPacketCodec.TYPE_UNSUBSCRIBE -> {
                        val unsub = MqttPacketCodec.parseUnsubscribe(packet.payload)
                        unsub.topics.forEach { filter ->
                            session.subscriptions.remove(filter)
                        }
                        session.send(MqttPacketCodec.encodeUnsubAck(unsub.packetId))
                    }
                    MqttPacketCodec.TYPE_PUBLISH -> {
                        handlePublish(session, packet.flags, packet.payload)
                    }
                    MqttPacketCodec.TYPE_DISCONNECT -> {
                        break
                    }
                }
            }
        } catch (e: Exception) {
            if (running.get() && session != null) {
                errCount.incrementAndGet()
                repository.logEvent(
                    idApp = session.appId,
                    evento = "MQTT_DESCONEXION_ERR",
                    detalle = e.message ?: "Corte de conexión TLS",
                    nivel = LogNivel.WARN,
                )
            }
        } finally {
            if (session != null) {
                sessions.remove(session.sessionKey)
                session.close()
                publishMetricsSnapshot(broadcastMonitor = true)
            } else {
                try {
                    socket.close()
                } catch (_: Exception) {
                }
            }
        }
    }

    private suspend fun handlePublish(session: ClientSession, flags: Int, rawPayload: ByteArray) {
        val pub = MqttPacketCodec.parsePublish(flags, rawPayload)
        val appId = session.appId
        val prefix = "central/app-$appId/"
        val isNuevo = pub.topic == CoreRepository.topicNuevo(appId)
        val isActualizar = pub.topic == CoreRepository.topicActualizar(appId)
        val isMonitor = pub.topic == CoreRepository.TOPIC_MONITOR_ESTADO

        if (!isNuevo && !isActualizar && !isMonitor && !pub.topic.startsWith(prefix)) {
            errCount.incrementAndGet()
            repository.logEvent(
                idApp = appId,
                evento = "MQTT_TOPICO_DENEGADO",
                detalle = "Publicación bloqueada en tópico ajeno: ${pub.topic}",
                nivel = LogNivel.ERROR,
            )
            publishMetricsSnapshot(broadcastMonitor = false)
            return
        }

        if (pub.retain) {
            if (pub.payload.isEmpty()) {
                retainedMessages.remove(pub.topic)
            } else {
                retainedMessages[pub.topic] = pub.payload
            }
        }

        val payloadText = String(pub.payload, Charsets.UTF_8)
        msgInCount.incrementAndGet()
        currentWindowMsgs.incrementAndGet()

        if (isNuevo || isActualizar || pub.topic.startsWith(prefix)) {
            val (tabla, clave, valorJson) = extractRecord(payloadText, pub.topic)
            val saved = repository.upsertDato(
                idApp = appId,
                tabla = tabla,
                clave = clave,
                valorJson = valorJson,
                origen = if (isNuevo) "MQTT:nuevo" else "MQTT:actualizar",
            )
            // Solo enviamos PUBACK si SQLCipher persistió correctamente (entrega sin pérdida)
            if (saved && pub.qos > 0 && pub.packetId != null) {
                session.send(MqttPacketCodec.encodePubAck(pub.packetId))
                msgOutCount.incrementAndGet()
            }
        } else if (pub.qos > 0 && pub.packetId != null) {
            session.send(MqttPacketCodec.encodePubAck(pub.packetId))
            msgOutCount.incrementAndGet()
        }

        fanOut(pub.topic, pub.payload)
        publishMetricsSnapshot(broadcastMonitor = true)
    }

    private fun extractRecord(rawJson: String, topic: String): Triple<String, String, String> {
        return try {
            val obj = JSONObject(rawJson)
            val tabla = obj.optString("tabla", if (topic.endsWith("/actualizar")) "actualizaciones" else "eventos")
            val clave = obj.optString("clave", "msg_${System.currentTimeMillis()}")
            val valor = when {
                obj.has("valor") -> obj.get("valor").toString()
                obj.has("datos") -> obj.get("datos").toString()
                else -> rawJson
            }
            Triple(tabla, clave, valor)
        } catch (_: Exception) {
            Triple("mensajes", "msg_${System.currentTimeMillis()}", rawJson)
        }
    }

    private fun fanOut(topic: String, payload: ByteArray) {
        sessions.values.forEach { target ->
            val matched = target.subscriptions.keys.any { filter ->
                MqttPacketCodec.topicMatches(filter, topic)
            }
            if (matched) {
                try {
                    target.send(MqttPacketCodec.encodePublish(topic, payload, qos = 0))
                    msgOutCount.incrementAndGet()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun recordTrafficTick() {
        val sample = currentWindowMsgs.getAndSet(0)
        _metrics.update { state ->
            state.copy(trafficHistory = (state.trafficHistory + sample).takeLast(24))
        }
    }

    fun resetMetrics() {
        msgInCount.set(0L)
        msgOutCount.set(0L)
        errCount.set(0L)
        currentWindowMsgs.set(0)
        retainedMessages.clear()
        _metrics.update {
            it.copy(
                messagesReceived = 0L,
                messagesSent = 0L,
                brokerErrors = 0L,
                trafficHistory = emptyList(),
                lastError = null,
                lastActivityAt = 0L,
            )
        }
    }

    private fun publishMetricsSnapshot(broadcastMonitor: Boolean) {
        val activeApps = sessions.values.map { it.appId }.distinct()
        _metrics.update {
            it.copy(
                connectedAppIds = activeApps,
                messagesReceived = msgInCount.get(),
                messagesSent = msgOutCount.get(),
                brokerErrors = errCount.get(),
                lastActivityAt = System.currentTimeMillis(),
            )
        }
        if (broadcastMonitor) {
            val statusJson = JSONObject()
                .put("apps_conectadas", activeApps.size)
                .put("msgs_in", msgInCount.get())
                .put("msgs_out", msgOutCount.get())
                .put("errores", errCount.get())
                .put("ts", System.currentTimeMillis())
                .toString()
            val bytes = statusJson.toByteArray(Charsets.UTF_8)
            retainedMessages[CoreRepository.TOPIC_MONITOR_ESTADO] = bytes
            fanOut(CoreRepository.TOPIC_MONITOR_ESTADO, bytes)
        }
    }
}
