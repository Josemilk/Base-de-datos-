package com.example.mqtt

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * Codificador/decodificador binario MQTT v3.1.1 compacto (ideal para redes 2G).
 */
object MqttPacketCodec {
    const val TYPE_CONNECT = 1
    const val TYPE_CONNACK = 2
    const val TYPE_PUBLISH = 3
    const val TYPE_PUBACK = 4
    const val TYPE_SUBSCRIBE = 8
    const val TYPE_SUBACK = 9
    const val TYPE_UNSUBSCRIBE = 10
    const val TYPE_UNSUBACK = 11
    const val TYPE_PINGREQ = 12
    const val TYPE_PINGRESP = 13
    const val TYPE_DISCONNECT = 14

    const val CONNACK_ACCEPTED = 0x00
    const val CONNACK_BAD_CREDENTIALS = 0x04
    const val CONNACK_NOT_AUTHORIZED = 0x05

    data class RawPacket(val type: Int, val flags: Int, val payload: ByteArray)

    data class ConnectPacket(
        val clientId: String,
        val username: String?,
        val password: String?,
        val cleanSession: Boolean,
        val keepAliveSec: Int,
    )

    data class PublishPacket(
        val topic: String,
        val qos: Int,
        val retain: Boolean,
        val packetId: Int?,
        val payload: ByteArray,
    )

    data class SubscribePacket(
        val packetId: Int,
        val topics: List<Pair<String, Int>>,
    )

    fun readPacket(input: DataInputStream): RawPacket? {
        val header = try {
            input.readUnsignedByte()
        } catch (_: EOFException) {
            return null
        }
        val type = (header shr 4) and 0x0F
        val flags = header and 0x0F
        val remainingLength = readRemainingLength(input)
        if (remainingLength < 0 || remainingLength > MAX_PACKET_BYTES) {
            throw IOException("Longitud MQTT inválida: $remainingLength")
        }
        val payload = ByteArray(remainingLength)
        input.readFully(payload)
        return RawPacket(type = type, flags = flags, payload = payload)
    }

    private fun readRemainingLength(input: DataInputStream): Int {
        var multiplier = 1
        var value = 0
        var count = 0
        do {
            val encodedByte = input.readUnsignedByte()
            value += (encodedByte and 127) * multiplier
            if (multiplier > 128 * 128 * 128) {
                throw IOException("Remaining length MQTT malformado")
            }
            multiplier *= 128
            count++
            if (count > 4) throw IOException("Remaining length MQTT excede 4 bytes")
        } while ((encodedByte and 128) != 0)
        return value
    }

    fun parseConnect(payload: ByteArray): ConnectPacket {
        var idx = 0
        fun readU16(): Int {
            if (idx + 2 > payload.size) throw IOException("CONNECT truncado")
            val v = ((payload[idx].toInt() and 0xFF) shl 8) or (payload[idx + 1].toInt() and 0xFF)
            idx += 2
            return v
        }
        fun readUtf8(): String {
            val len = readU16()
            if (idx + len > payload.size) throw IOException("String MQTT truncado")
            val s = String(payload, idx, len, StandardCharsets.UTF_8)
            idx += len
            return s
        }

        val protoName = readUtf8()
        if (protoName != "MQTT" && protoName != "MQIsdp") {
            throw IOException("Protocolo no soportado: $protoName")
        }
        val protoLevel = payload[idx++].toInt() and 0xFF
        if (protoLevel != 4 && protoLevel != 3) {
            throw IOException("Versión MQTT no soportada: $protoLevel")
        }
        val connectFlags = payload[idx++].toInt() and 0xFF
        val cleanSession = (connectFlags and 0x02) != 0
        val willFlag = (connectFlags and 0x04) != 0
        val passwordFlag = (connectFlags and 0x40) != 0
        val usernameFlag = (connectFlags and 0x80) != 0
        val keepAlive = readU16()

        val clientId = readUtf8()
        if (willFlag) {
            readUtf8() // will topic
            val willLen = readU16()
            idx += willLen
        }
        val username = if (usernameFlag) readUtf8() else null
        val password = if (passwordFlag) readUtf8() else null
        return ConnectPacket(clientId, username, password, cleanSession, keepAlive)
    }

    fun parsePublish(flags: Int, payload: ByteArray): PublishPacket {
        var idx = 0
        val retain = (flags and 0x01) != 0
        val qos = (flags shr 1) and 0x03
        if (idx + 2 > payload.size) throw IOException("PUBLISH truncado")
        val topicLen = ((payload[idx].toInt() and 0xFF) shl 8) or (payload[idx + 1].toInt() and 0xFF)
        idx += 2
        if (idx + topicLen > payload.size) throw IOException("Tópico PUBLISH truncado")
        val topic = String(payload, idx, topicLen, StandardCharsets.UTF_8)
        idx += topicLen
        val packetId = if (qos > 0) {
            if (idx + 2 > payload.size) throw IOException("Packet ID PUBLISH faltante")
            val id = ((payload[idx].toInt() and 0xFF) shl 8) or (payload[idx + 1].toInt() and 0xFF)
            idx += 2
            id
        } else {
            null
        }
        val msgBytes = payload.copyOfRange(idx, payload.size)
        return PublishPacket(topic, qos, retain, packetId, msgBytes)
    }

    fun parseSubscribe(payload: ByteArray): SubscribePacket {
        var idx = 0
        if (idx + 2 > payload.size) throw IOException("SUBSCRIBE truncado")
        val packetId = ((payload[idx].toInt() and 0xFF) shl 8) or (payload[idx + 1].toInt() and 0xFF)
        idx += 2
        val topics = mutableListOf<Pair<String, Int>>()
        while (idx < payload.size) {
            if (idx + 2 > payload.size) break
            val len = ((payload[idx].toInt() and 0xFF) shl 8) or (payload[idx + 1].toInt() and 0xFF)
            idx += 2
            if (idx + len + 1 > payload.size) break
            val filter = String(payload, idx, len, StandardCharsets.UTF_8)
            idx += len
            val qos = payload[idx++].toInt() and 0x03
            topics.add(filter to qos)
        }
        return SubscribePacket(packetId, topics)
    }

    data class UnsubscribePacket(
        val packetId: Int,
        val topics: List<String>,
    )

    fun parseUnsubscribe(payload: ByteArray): UnsubscribePacket {
        var idx = 0
        if (idx + 2 > payload.size) return UnsubscribePacket(0, emptyList())
        val packetId = ((payload[idx].toInt() and 0xFF) shl 8) or (payload[idx + 1].toInt() and 0xFF)
        idx += 2
        val topics = mutableListOf<String>()
        while (idx < payload.size) {
            if (idx + 2 > payload.size) break
            val len = ((payload[idx].toInt() and 0xFF) shl 8) or (payload[idx + 1].toInt() and 0xFF)
            idx += 2
            if (idx + len > payload.size) break
            val filter = String(payload, idx, len, StandardCharsets.UTF_8)
            idx += len
            topics.add(filter)
        }
        return UnsubscribePacket(packetId, topics)
    }

    fun encodeConnAck(sessionPresent: Boolean, returnCode: Int): ByteArray {
        return byteArrayOf(
            (TYPE_CONNACK shl 4).toByte(),
            0x02,
            if (sessionPresent) 0x01 else 0x00,
            returnCode.toByte(),
        )
    }

    fun encodePubAck(packetId: Int): ByteArray {
        return byteArrayOf(
            (TYPE_PUBACK shl 4).toByte(),
            0x02,
            ((packetId shr 8) and 0xFF).toByte(),
            (packetId and 0xFF).toByte(),
        )
    }

    fun encodeSubAck(packetId: Int, grantedQos: List<Int>): ByteArray {
        val body = ByteArrayOutputStream()
        body.write((packetId shr 8) and 0xFF)
        body.write(packetId and 0xFF)
        grantedQos.forEach { body.write(it.coerceIn(0, 1)) }
        return wrapPacket(TYPE_SUBACK shl 4, body.toByteArray())
    }

    fun encodeUnsubAck(packetId: Int): ByteArray {
        return byteArrayOf(
            (TYPE_UNSUBACK shl 4).toByte(),
            0x02,
            ((packetId shr 8) and 0xFF).toByte(),
            (packetId and 0xFF).toByte(),
        )
    }

    fun encodePingResp(): ByteArray = byteArrayOf((TYPE_PINGRESP shl 4).toByte(), 0x00)

    fun encodePublish(topic: String, payload: ByteArray, qos: Int = 0, packetId: Int? = null): ByteArray {
        val topicBytes = topic.toByteArray(StandardCharsets.UTF_8)
        val body = ByteArrayOutputStream()
        body.write((topicBytes.size shr 8) and 0xFF)
        body.write(topicBytes.size and 0xFF)
        body.write(topicBytes)
        if (qos > 0 && packetId != null) {
            body.write((packetId shr 8) and 0xFF)
            body.write(packetId and 0xFF)
        }
        body.write(payload)
        val fixedHeader = (TYPE_PUBLISH shl 4) or ((qos and 0x03) shl 1)
        return wrapPacket(fixedHeader, body.toByteArray())
    }

    private fun wrapPacket(firstByte: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(firstByte)
        var x = body.size
        do {
            var digit = x % 128
            x /= 128
            if (x > 0) digit = digit or 128
            out.write(digit)
        } while (x > 0)
        out.write(body)
        return out.toByteArray()
    }

    /**
     * Comparación estándar de filtros de tópicos MQTT con comodines '+' y '#'.
     */
    fun topicMatches(filter: String, topic: String): Boolean {
        if (filter == "#" || filter == topic) return true
        val filterParts = filter.split("/")
        val topicParts = topic.split("/")
        var i = 0
        while (i < filterParts.size) {
            val f = filterParts[i]
            if (f == "#") return true
            if (i >= topicParts.size) return false
            if (f != "+" && f != topicParts[i]) return false
            i++
        }
        return i == topicParts.size
    }

    private const val MAX_PACKET_BYTES = 256 * 1024 // Límite 256 KB para proteger RAM y 2G
}
