package com.example.service

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-End Encrypted (AES-256-GCM) Cloud Relay using MQTT 3.1.1 over TLS WebSockets (wss://).
 * Allows HTTPS websites (Vercel, GitHub Pages, PWABuilder) and browsers on ANY network
 * (4G/5G Mobile Data or different Wi-Fi) to connect seamlessly to the phone without Mixed Content blocks.
 */
class LifelineCloudRelay(
    private val scope: CoroutineScope,
    private val onCommandReceived: (JSONObject) -> Unit,
    private val onConnectedReady: () -> Unit
) {
    companion object {
        private const val TAG = "LifelineCloudRelay"
        private val BROKER_URLS = listOf(
            "wss://broker.emqx.io:8084/mqtt",
            "wss://broker.hivemq.com:8884/mqtt"
        )
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val random = SecureRandom()
    @Volatile
    private var activeWebSocket: WebSocket? = null
    @Volatile
    private var isRunning = false
    @Volatile
    private var isMqttReady = false
    @Volatile
    private var lastRxAtMs = 0L
    @Volatile
    private var lastPingSentAtMs = 0L
    @Volatile
    private var connectStartedAtMs = 0L
    private var loopJob: Job? = null
    private var pingJob: Job? = null
    private var brokerIndex = 0

    private val rxLock = Any()
    private val rxBuffer = ByteArrayOutputStream()

    fun isStarted(): Boolean = isRunning

    fun start() {
        if (isRunning) return
        isRunning = true
        loopJob?.cancel()
        loopJob = scope.launch(Dispatchers.IO) {
            var backoffMs = 400L
            while (isRunning && isActive) {
                if (!RemoteControlState.isCloudRelayEnabled.value) {
                    RemoteControlState.setCloudRelayStatus("OFFLINE")
                    delay(1500)
                    continue
                }
                val ws = activeWebSocket
                if (ws == null) {
                    connectOnce()
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(3500L)
                } else if (!isMqttReady && connectStartedAtMs > 0L && System.currentTimeMillis() - connectStartedAtMs > 8_000L) {
                    Log.w(TAG, "Cloud relay MQTT handshake/CONNACK timed out after 8s; rotating broker")
                    cleanupSocket(ws)
                    try {
                        ws.cancel()
                    } catch (_: Exception) {}
                    backoffMs = 400L
                    delay(300L)
                } else {
                    backoffMs = 400L
                    delay(1000L)
                }
            }
        }
    }

    fun restart() {
        stop()
        start()
    }

    fun reconnectNow() {
        if (!isRunning || !RemoteControlState.isCloudRelayEnabled.value) return
        isMqttReady = false
        connectStartedAtMs = 0L
        pingJob?.cancel()
        pingJob = null
        val old = activeWebSocket
        activeWebSocket = null
        try {
            old?.close(1000, "Network changed")
        } catch (_: Exception) {}
        restart()
    }

    fun stop() {
        isRunning = false
        isMqttReady = false
        connectStartedAtMs = 0L
        pingJob?.cancel()
        pingJob = null
        loopJob?.cancel()
        loopJob = null
        try {
            activeWebSocket?.close(1000, "Service stopped")
        } catch (_: Exception) {}
        activeWebSocket = null
        RemoteControlState.setCloudRelayStatus("OFFLINE")
    }

    fun isConnected(): Boolean = isMqttReady && activeWebSocket != null

    fun canSendMediaFrame(): Boolean {
        val ws = activeWebSocket ?: return false
        return isMqttReady && ws.queueSize() < 196_608L
    }

    private fun currentCreds(): Pair<String, String> {
        return RemoteControlState.cloudDeviceId.value to RemoteControlState.pairingPin.value
    }

    private fun topicRoot(deviceId: String, pin: String): String {
        val digest = sha256Bytes("$deviceId:$pin".toByteArray(StandardCharsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return "lifeline/v1/$hex"
    }

    private fun aesKey(deviceId: String, pin: String): SecretKeySpec {
        val raw = sha256Bytes("LIFELINE_E2E:$deviceId:$pin".toByteArray(StandardCharsets.UTF_8))
        return SecretKeySpec(raw, "AES")
    }

    private fun encryptEnvelope(plainText: String, deviceId: String, pin: String): ByteArray {
        val iv = ByteArray(12)
        random.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey(deviceId, pin), GCMParameterSpec(128, iv))
        val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        return JSONObject().apply {
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ct", Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
        }.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun decryptEnvelope(payload: ByteArray, deviceId: String, pin: String): String? {
        return try {
            val env = JSONObject(String(payload, StandardCharsets.UTF_8))
            val iv = Base64.decode(env.getString("iv"), Base64.DEFAULT)
            val ct = Base64.decode(env.getString("ct"), Base64.DEFAULT)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey(deviceId, pin), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Decrypt failed (PIN mismatch or invalid packet): ${e.message}")
            null
        }
    }

    fun publishStatus(statusJson: String) {
        if (!isMqttReady || !RemoteControlState.isCloudRelayEnabled.value) return
        val (devId, pin) = currentCreds()
        val topic = "${topicRoot(devId, pin)}/status"
        try {
            val encrypted = encryptEnvelope(statusJson, devId, pin)
            sendMqttPublish(topic, encrypted, retain = true)
        } catch (e: Exception) {
            Log.w(TAG, "publishStatus failed: ${e.message}")
        }
    }

    fun publishFrame(mode: String, jpegBytes: ByteArray): Boolean {
        if (!canSendMediaFrame() || !RemoteControlState.isCloudRelayEnabled.value) return false
        val (devId, pin) = currentCreds()
        val topic = "${topicRoot(devId, pin)}/frame"
        return try {
            val frameJson = JSONObject().apply {
                put("mode", mode)
                put("ts", System.currentTimeMillis())
                put("jpg", Base64.encodeToString(jpegBytes, Base64.NO_WRAP))
            }.toString()
            val encrypted = encryptEnvelope(frameJson, devId, pin)
            sendMqttPublish(topic, encrypted, retain = false)
        } catch (e: Exception) {
            Log.w(TAG, "publishFrame failed: ${e.message}")
            false
        }
    }

    fun publishAudio(chunk: AudioChunkSnapshot) {
        if (!isMqttReady || !RemoteControlState.isCloudRelayEnabled.value) return
        val (devId, pin) = currentCreds()
        val topic = "${topicRoot(devId, pin)}/audio"
        try {
            val audioJson = JSONObject().apply {
                put("seq", chunk.seq)
                put("sr", chunk.sampleRate)
                put("pcm", chunk.pcmBase64)
                put("rms", chunk.rmsPct)
                put("ts", chunk.ts)
            }.toString()
            val encrypted = encryptEnvelope(audioJson, devId, pin)
            sendMqttPublish(topic, encrypted, retain = false)
        } catch (e: Exception) {
            Log.w(TAG, "publishAudio failed: ${e.message}")
        }
    }

    private fun connectOnce() {
        val url = BROKER_URLS[brokerIndex % BROKER_URLS.size]
        brokerIndex++
        RemoteControlState.setCloudRelayStatus("CONNECTING")
        synchronized(rxLock) { rxBuffer.reset() }
        isMqttReady = false
        connectStartedAtMs = System.currentTimeMillis()

        val request = Request.Builder()
            .url(url)
            .header("Sec-WebSocket-Protocol", "mqtt")
            .build()

        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.i(TAG, "WebSocket opened to $url; sending MQTT CONNECT")
                lastRxAtMs = System.currentTimeMillis()
                lastPingSentAtMs = 0L
                val (devId, _) = currentCreds()
                val clientId = "lf_phone_${devId}_${System.currentTimeMillis() % 10000}"
                webSocket.send(buildMqttConnect(clientId).toByteString())
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleIncomingBytes(webSocket, bytes.toByteArray())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                cleanupSocket(webSocket)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                cleanupSocket(webSocket)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "Cloud relay socket failure ($url): ${t.message}")
                cleanupSocket(webSocket)
            }
        })
        activeWebSocket = ws
    }

    private fun cleanupSocket(ws: WebSocket) {
        if (activeWebSocket === ws) {
            activeWebSocket = null
        }
        isMqttReady = false
        connectStartedAtMs = 0L
        pingJob?.cancel()
        pingJob = null
        if (isRunning && RemoteControlState.isCloudRelayEnabled.value) {
            RemoteControlState.setCloudRelayStatus("RECONNECTING")
        } else {
            RemoteControlState.setCloudRelayStatus("OFFLINE")
        }
    }

    private fun handleIncomingBytes(ws: WebSocket, chunk: ByteArray) {
        val framesToProcess = mutableListOf<ByteArray>()
        synchronized(rxLock) {
            rxBuffer.write(chunk)
            val data = rxBuffer.toByteArray()
            var offset = 0
            while (offset + 2 <= data.size) {
                var multiplier = 1
                var remLen = 0
                var lenBytes = 0
                var completeLenHeader = false
                for (i in 1..4) {
                    if (offset + i >= data.size) break
                    val encodedByte = data[offset + i].toInt() and 0xFF
                    remLen += (encodedByte and 127) * multiplier
                    multiplier *= 128
                    lenBytes++
                    if ((encodedByte and 128) == 0) {
                        completeLenHeader = true
                        break
                    }
                }
                if (!completeLenHeader) break
                val totalPacketLen = 1 + lenBytes + remLen
                if (offset + totalPacketLen > data.size) break
                framesToProcess.add(data.copyOfRange(offset, offset + totalPacketLen))
                offset += totalPacketLen
            }
            rxBuffer.reset()
            if (offset < data.size) {
                rxBuffer.write(data, offset, data.size - offset)
            }
        }

        framesToProcess.forEach { packet ->
            processMqttPacket(ws, packet)
        }
    }

    private fun processMqttPacket(ws: WebSocket, packet: ByteArray) {
        if (packet.isEmpty()) return
        lastRxAtMs = System.currentTimeMillis()
        val firstByte = packet[0].toInt() and 0xFF
        val packetType = firstByte ushr 4

        when (packetType) {
            2 -> { // CONNACK
                if (packet.size >= 4 && (packet[3].toInt() and 0xFF) == 0) {
                    val (devId, pin) = currentCreds()
                    val cmdTopic = "${topicRoot(devId, pin)}/cmd"
                    ws.send(buildMqttSubscribe(1, cmdTopic).toByteString())
                    isMqttReady = true
                    RemoteControlState.setCloudRelayStatus("CONNECTED")
                    lastPingSentAtMs = System.currentTimeMillis()
                    ws.send(byteArrayOf(0xC0.toByte(), 0x00).toByteString())
                    startPingLoop(ws)
                    scope.launch(Dispatchers.IO) { onConnectedReady() }
                } else {
                    ws.close(1002, "CONNACK rejected")
                }
            }
            3 -> { // PUBLISH
                var idx = 1
                while (idx < packet.size && (packet[idx].toInt() and 0x80) != 0) idx++
                idx++
                if (idx + 2 > packet.size) return
                val topicLen = ((packet[idx].toInt() and 0xFF) shl 8) or (packet[idx + 1].toInt() and 0xFF)
                idx += 2 + topicLen
                val qos = (firstByte ushr 1) and 0x03
                if (qos > 0) idx += 2
                if (idx >= packet.size) return
                val payload = packet.copyOfRange(idx, packet.size)
                val (devId, pin) = currentCreds()
                val decrypted = decryptEnvelope(payload, devId, pin) ?: return
                try {
                    val json = JSONObject(decrypted)
                    onCommandReceived(json)
                } catch (e: Exception) {
                    Log.w(TAG, "Invalid command JSON: ${e.message}")
                }
            }
            13 -> { // PINGRESP
                val sent = lastPingSentAtMs
                if (sent > 0L) {
                    val rtt = (System.currentTimeMillis() - sent).toInt().coerceIn(1, 9999)
                    RemoteControlState.setCloudRelayLatencyMs(rtt)
                    lastPingSentAtMs = 0L
                }
            }
            14 -> { // DISCONNECT
                cleanupSocket(ws)
                try { ws.close(1000, "Broker sent DISCONNECT") } catch (_: Exception) {}
            }
        }
    }

    private fun startPingLoop(ws: WebSocket) {
        pingJob?.cancel()
        pingJob = scope.launch(Dispatchers.IO) {
            while (isActive && isRunning && activeWebSocket === ws) {
                delay(12_000L)
                if (!isActive || !isRunning || activeWebSocket !== ws) break
                val now = System.currentTimeMillis()
                val pingTimedOut = lastPingSentAtMs > 0L && now - lastPingSentAtMs > 16_000L
                val rxTimedOut = lastRxAtMs > 0L && now - lastRxAtMs > 28_000L
                if (pingTimedOut || rxTimedOut) {
                    Log.w(TAG, "Cloud relay heartbeat timeout (rx=${now - lastRxAtMs}ms); forcing instant reconnect")
                    cleanupSocket(ws)
                    try {
                        ws.cancel()
                    } catch (_: Exception) {}
                    break
                }
                try {
                    lastPingSentAtMs = now
                    val sent = ws.send(byteArrayOf(0xC0.toByte(), 0x00).toByteString())
                    if (!sent) {
                        cleanupSocket(ws)
                        break
                    }
                } catch (_: Exception) {
                    cleanupSocket(ws)
                    break
                }
            }
        }
    }

    private fun sendMqttPublish(topic: String, payload: ByteArray, retain: Boolean = false): Boolean {
        val ws = activeWebSocket ?: return false
        val topicBytes = topic.toByteArray(StandardCharsets.UTF_8)
        val body = ByteArrayOutputStream()
        body.write((topicBytes.size ushr 8) and 0xFF)
        body.write(topicBytes.size and 0xFF)
        body.write(topicBytes)
        body.write(payload)

        val packet = ByteArrayOutputStream()
        packet.write(if (retain) 0x31 else 0x30) // PUBLISH QoS 0 (+ RETAIN if requested)
        writeRemainingLength(packet, body.size())
        packet.write(body.toByteArray())
        val ok = try {
            ws.send(packet.toByteArray().toByteString())
        } catch (_: Exception) {
            false
        }
        if (!ok) {
            cleanupSocket(ws)
        }
        return ok
    }

    private fun buildMqttConnect(clientId: String): ByteArray {
        val clientBytes = clientId.toByteArray(StandardCharsets.UTF_8)
        val body = ByteArrayOutputStream()
        // Protocol Name "MQTT"
        body.write(0x00); body.write(0x04)
        body.write('M'.code); body.write('Q'.code); body.write('T'.code); body.write('T'.code)
        body.write(0x04) // Protocol Level 3.1.1
        body.write(0x02) // Clean Session
        body.write(0x00); body.write(0x3C) // KeepAlive 60s
        body.write((clientBytes.size ushr 8) and 0xFF)
        body.write(clientBytes.size and 0xFF)
        body.write(clientBytes)

        val packet = ByteArrayOutputStream()
        packet.write(0x10) // CONNECT
        writeRemainingLength(packet, body.size())
        packet.write(body.toByteArray())
        return packet.toByteArray()
    }

    private fun buildMqttSubscribe(packetId: Int, topic: String): ByteArray {
        val topicBytes = topic.toByteArray(StandardCharsets.UTF_8)
        val body = ByteArrayOutputStream()
        body.write((packetId ushr 8) and 0xFF)
        body.write(packetId and 0xFF)
        body.write((topicBytes.size ushr 8) and 0xFF)
        body.write(topicBytes.size and 0xFF)
        body.write(topicBytes)
        body.write(0x00) // QoS 0

        val packet = ByteArrayOutputStream()
        packet.write(0x82) // SUBSCRIBE
        writeRemainingLength(packet, body.size())
        packet.write(body.toByteArray())
        return packet.toByteArray()
    }

    private fun writeRemainingLength(out: ByteArrayOutputStream, len: Int) {
        var x = len
        do {
            var digit = x % 128
            x /= 128
            if (x > 0) digit = digit or 0x80
            out.write(digit)
        } while (x > 0)
    }

    private fun sha256Bytes(input: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(input)
    }
}
