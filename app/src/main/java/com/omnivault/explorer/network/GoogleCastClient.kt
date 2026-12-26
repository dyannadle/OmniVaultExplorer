package com.omnivault.explorer.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Lightweight pure-Kotlin Google Cast V2 client over TLS port 8009.
 * Allows direct zero-touch video/audio/photo playback on ANY Android TV, Google TV,
 * or Chromecast device using Google's Default Media Receiver (CC1AD845) — NO Play Services
 * and NO extra app required on the TV!
 */
object GoogleCastClient {

    private const val DEFAULT_MEDIA_RECEIVER_APP_ID = "CC1AD845"
    private const val NS_CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
    private const val NS_HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
    private const val NS_RECEIVER = "urn:x-cast:com.google.cast.receiver"
    private const val NS_MEDIA = "urn:x-cast:com.google.cast.media"
    private const val SENDER_ID = "sender-0"
    private const val RECEIVER_ID = "receiver-0"

    private val reqId = AtomicInteger(1)

    @Volatile
    private var activeSocket: SSLSocket? = null
    @Volatile
    private var activeTransportId: String? = null
    @Volatile
    private var activeMediaSessionId: Long = -1L
    @Volatile
    private var activeIp: String? = null

    private val trustAllSslContext: SSLContext by lazy {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }
    }

    /** Connects to Android TV / Chromecast port 8009, launches Default Media Receiver, and plays mediaUrl. */
    suspend fun castMedia(
        ip: String,
        port: Int = 8009,
        mediaUrl: String,
        title: String,
        mimeType: String
    ): DlnaCastClient.CastActionResult = withContext(Dispatchers.IO) {
        closeActive()
        var socket: SSLSocket? = null
        try {
            val raw = Socket()
            raw.connect(InetSocketAddress(ip, port), 5000)
            raw.soTimeout = 10_000
            socket = (trustAllSslContext.socketFactory.createSocket(raw, ip, port, true) as SSLSocket).apply {
                soTimeout = 10_000
                startHandshake()
            }
            val out = socket.outputStream
            val input = DataInputStream(socket.inputStream)

            // 1. Connect to receiver-0
            sendCastMessage(out, RECEIVER_ID, NS_CONNECTION, JSONObject().put("type", "CONNECT").toString())

            // 2. Launch Google's Default Media Receiver app
            val launchId = reqId.incrementAndGet()
            val launchJson = JSONObject()
                .put("type", "LAUNCH")
                .put("appId", DEFAULT_MEDIA_RECEIVER_APP_ID)
                .put("requestId", launchId)
                .toString()
            sendCastMessage(out, RECEIVER_ID, NS_RECEIVER, launchJson)

            // 3. Wait for RECEIVER_STATUS containing CC1AD845 transportId
            var transportId: String? = null
            val launchDeadline = System.currentTimeMillis() + 15_000L
            while (System.currentTimeMillis() < launchDeadline && transportId == null) {
                val msg = readCastMessage(input) ?: break
                if (msg.namespace == NS_HEARTBEAT && msg.payload.contains("PING")) {
                    sendCastMessage(out, RECEIVER_ID, NS_HEARTBEAT, """{"type":"PONG"}""")
                    continue
                }
                if (msg.namespace == NS_RECEIVER && msg.payload.contains("RECEIVER_STATUS")) {
                    val obj = runCatching { JSONObject(msg.payload) }.getOrNull() ?: continue
                    val apps = obj.optJSONObject("status")?.optJSONArray("applications") ?: continue
                    for (i in 0 until apps.length()) {
                        val app = apps.optJSONObject(i) ?: continue
                        if (app.optString("appId") == DEFAULT_MEDIA_RECEIVER_APP_ID) {
                            transportId = app.optString("transportId").takeIf { it.isNotBlank() }
                        }
                    }
                }
                if (msg.namespace == NS_RECEIVER && msg.payload.contains("LAUNCH_ERROR")) {
                    val reason = runCatching { JSONObject(msg.payload).optString("reason", "unknown") }.getOrDefault("unknown")
                    closeQuietly(socket)
                    return@withContext DlnaCastClient.CastActionResult(false, "TV refused Cast launch: $reason")
                }
            }

            if (transportId == null) {
                closeQuietly(socket)
                return@withContext DlnaCastClient.CastActionResult(
                    false,
                    "Connected to TV ($ip:$port), but Default Media Receiver didn't start in time."
                )
            }

            // 4. Connect to the receiver app transport
            sendCastMessage(out, transportId, NS_CONNECTION, JSONObject().put("type", "CONNECT").toString())

            // 5. Send LOAD command so TV immediately starts streaming our HTTP URL
            val loadId = reqId.incrementAndGet()
            val cleanMime = when {
                mimeType.startsWith("video/") -> if (mimeType == "video/x-matroska") "video/mp4" else mimeType
                mimeType.startsWith("audio/") -> mimeType
                mimeType.startsWith("image/") -> mimeType
                else -> "video/mp4"
            }
            val metadataType = when {
                cleanMime.startsWith("image/") -> 4
                cleanMime.startsWith("audio/") -> 3
                else -> 1
            }
            val mediaObj = JSONObject()
                .put("contentId", mediaUrl)
                .put("streamType", if (cleanMime.startsWith("image/")) "NONE" else "BUFFERED")
                .put("contentType", cleanMime)
                .put("metadata", JSONObject().put("metadataType", metadataType).put("title", title))
            val loadJson = JSONObject()
                .put("type", "LOAD")
                .put("media", mediaObj)
                .put("autoplay", true)
                .put("currentTime", 0)
                .put("requestId", loadId)
                .toString()
            sendCastMessage(out, transportId, NS_MEDIA, loadJson)

            // 6. Wait briefly for MEDIA_STATUS or LOAD_FAILED
            var mediaSessionId = -1L
            var loadError: String? = null
            val loadDeadline = System.currentTimeMillis() + 8_000L
            while (System.currentTimeMillis() < loadDeadline && mediaSessionId < 0L && loadError == null) {
                val msg = try {
                    readCastMessage(input)
                } catch (_: Throwable) {
                    break
                } ?: break
                if (msg.namespace == NS_HEARTBEAT && msg.payload.contains("PING")) {
                    sendCastMessage(out, RECEIVER_ID, NS_HEARTBEAT, """{"type":"PONG"}""")
                    continue
                }
                if (msg.namespace == NS_MEDIA) {
                    val obj = runCatching { JSONObject(msg.payload) }.getOrNull() ?: continue
                    val type = obj.optString("type")
                    if (type == "LOAD_FAILED") {
                        loadError = "TV could not play this format (codec/URL error). Try VLC/DLNA or MP4 H.264."
                    } else if (type == "MEDIA_STATUS") {
                        val arr = obj.optJSONArray("status")
                        if (arr != null && arr.length() > 0) {
                            mediaSessionId = arr.optJSONObject(0)?.optLong("mediaSessionId", -1L) ?: -1L
                        }
                    }
                }
            }

            if (loadError != null) {
                closeQuietly(socket)
                return@withContext DlnaCastClient.CastActionResult(false, loadError)
            }

            activeSocket = socket
            activeTransportId = transportId
            activeMediaSessionId = mediaSessionId
            activeIp = ip
            DlnaCastClient.CastActionResult(true, "Playing \"$title\" on TV via Google Cast!")
        } catch (t: Throwable) {
            closeQuietly(socket)
            DlnaCastClient.CastActionResult(false, "Cast error ($ip:$port): ${t.message ?: t.javaClass.simpleName}")
        }
    }

    suspend fun pause(): Boolean = sendMediaSimple("PAUSE")
    suspend fun play(): Boolean = sendMediaSimple("PLAY")
    suspend fun seek(seconds: Int): Boolean = withContext(Dispatchers.IO) {
        val sock = activeSocket ?: return@withContext false
        val tid = activeTransportId ?: return@withContext false
        if (activeMediaSessionId < 0) return@withContext false
        return@withContext try {
            val payload = JSONObject()
                .put("type", "SEEK")
                .put("mediaSessionId", activeMediaSessionId)
                .put("currentTime", seconds.coerceAtLeast(0))
                .put("requestId", reqId.incrementAndGet())
                .toString()
            sendCastMessage(sock.outputStream, tid, NS_MEDIA, payload)
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun setVolume(volumePercent: Int): Boolean = withContext(Dispatchers.IO) {
        val sock = activeSocket ?: return@withContext false
        return@withContext try {
            val level = (volumePercent.coerceIn(0, 100)) / 100.0
            val payload = JSONObject()
                .put("type", "SET_VOLUME")
                .put("volume", JSONObject().put("level", level))
                .put("requestId", reqId.incrementAndGet())
                .toString()
            sendCastMessage(sock.outputStream, RECEIVER_ID, NS_RECEIVER, payload)
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun setMuted(muted: Boolean): Boolean = withContext(Dispatchers.IO) {
        val sock = activeSocket ?: return@withContext false
        return@withContext try {
            val payload = JSONObject()
                .put("type", "SET_VOLUME")
                .put("volume", JSONObject().put("muted", muted))
                .put("requestId", reqId.incrementAndGet())
                .toString()
            sendCastMessage(sock.outputStream, RECEIVER_ID, NS_RECEIVER, payload)
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun stop(): Boolean = withContext(Dispatchers.IO) {
        val sock = activeSocket
        val tid = activeTransportId
        var ok = false
        if (sock != null && tid != null) {
            runCatching {
                val payload = JSONObject()
                    .put("type", "STOP")
                    .put("mediaSessionId", activeMediaSessionId)
                    .put("requestId", reqId.incrementAndGet())
                    .toString()
                sendCastMessage(sock.outputStream, tid, NS_MEDIA, payload)
                ok = true
            }
        }
        closeActive()
        ok
    }

    fun isActiveFor(ip: String): Boolean = activeSocket != null && activeIp == ip && activeSocket?.isClosed == false

    private suspend fun sendMediaSimple(type: String): Boolean = withContext(Dispatchers.IO) {
        val sock = activeSocket ?: return@withContext false
        val tid = activeTransportId ?: return@withContext false
        if (activeMediaSessionId < 0) return@withContext false
        return@withContext try {
            val payload = JSONObject()
                .put("type", type)
                .put("mediaSessionId", activeMediaSessionId)
                .put("requestId", reqId.incrementAndGet())
                .toString()
            sendCastMessage(sock.outputStream, tid, NS_MEDIA, payload)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun closeActive() {
        closeQuietly(activeSocket)
        activeSocket = null
        activeTransportId = null
        activeMediaSessionId = -1L
        activeIp = null
    }

    private fun closeQuietly(s: Socket?) {
        runCatching { s?.close() }
    }

    private data class CastMsg(val namespace: String, val payload: String)

    // Minimal protobuf wire encoder for extensions.api.cast_channel.CastMessage
    @Throws(IOException::class)
    private fun sendCastMessage(out: OutputStream, destId: String, namespace: String, payloadUtf8: String) {
        val body = ByteArrayOutputStream()
        writeVarintField(body, 1, 0) // protocol_version = CASTV2_1_0 (0)
        writeStringField(body, 2, SENDER_ID)
        writeStringField(body, 3, destId)
        writeStringField(body, 4, namespace)
        writeVarintField(body, 5, 0) // payload_type = STRING (0)
        writeStringField(body, 6, payloadUtf8)
        val bytes = body.toByteArray()
        val header = ByteBuffer.allocate(4).putInt(bytes.size).array()
        synchronized(out) {
            out.write(header)
            out.write(bytes)
            out.flush()
        }
    }

    @Throws(IOException::class)
    private fun readCastMessage(input: DataInputStream): CastMsg? {
        val lenBytes = ByteArray(4)
        input.readFully(lenBytes)
        val length = ByteBuffer.wrap(lenBytes).int
        if (length <= 0 || length > 2 * 1024 * 1024) return null
        val data = ByteArray(length)
        input.readFully(data)
        return parseCastMessage(data)
    }

    private fun parseCastMessage(data: ByteArray): CastMsg {
        var idx = 0
        var namespace = ""
        var payload = ""
        while (idx < data.size) {
            val (tag, nextIdx) = readVarint(data, idx)
            idx = nextIdx
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x7L).toInt()
            when (wireType) {
                0 -> {
                    val (_, after) = readVarint(data, idx)
                    idx = after
                }
                2 -> {
                    val (len, afterLen) = readVarint(data, idx)
                    val byteLen = len.toInt()
                    idx = afterLen
                    if (byteLen < 0 || idx + byteLen > data.size) break
                    val str = String(data, idx, byteLen, StandardCharsets.UTF_8)
                    idx += byteLen
                    when (fieldNum) {
                        4 -> namespace = str
                        6 -> payload = str
                    }
                }
                else -> break
            }
        }
        return CastMsg(namespace, payload)
    }

    private fun writeVarintField(out: ByteArrayOutputStream, fieldNum: Int, value: Long) {
        writeVarint(out, ((fieldNum shl 3) or 0).toLong())
        writeVarint(out, value)
    }

    private fun writeStringField(out: ByteArrayOutputStream, fieldNum: Int, str: String) {
        val bytes = str.toByteArray(StandardCharsets.UTF_8)
        writeVarint(out, ((fieldNum shl 3) or 2).toLong())
        writeVarint(out, bytes.size.toLong())
        out.write(bytes)
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
    }

    private fun readVarint(data: ByteArray, start: Int): Pair<Long, Int> {
        var idx = start
        var shift = 0
        var result = 0L
        while (idx < data.size && shift < 64) {
            val b = data[idx++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return result to idx
    }
}
