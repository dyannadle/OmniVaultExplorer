package com.omnivault.explorer.network

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class LocalSendPeerInfo(
    val ip: String,
    val port: Int = 53317,
    val alias: String,
    val deviceModel: String,
    val useHttps: Boolean
)

/**
 * Pure-Kotlin LocalSend v2 sender (port 53317) so OmniVault can directly beam APKs, videos,
 * and any file straight into LocalSend running on a Mi TV, Windows PC, Mac, iPhone, or Android phone.
 */
object LocalSendClient {

    private val aliasName = "OmniVault (${Build.MODEL})"

    private val trustAllSsl by lazy {
        val tm = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        SSLContext.getInstance("TLS").apply { init(null, tm, SecureRandom()) }
    }

    private fun openConn(urlStr: String, method: String, timeoutMs: Int = 6000): HttpURLConnection {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        if (conn is HttpsURLConnection) {
            conn.sslSocketFactory = trustAllSsl.socketFactory
            conn.setHostnameVerifier { _, _ -> true }
        }
        conn.requestMethod = method
        conn.connectTimeout = timeoutMs
        conn.readTimeout = 90_000
        return conn
    }

    suspend fun probePeer(ip: String, port: Int = 53317): LocalSendPeerInfo? = withContext(Dispatchers.IO) {
        // Fast TCP check first so non-LocalSend devices return immediately
        val open = runCatching {
            Socket().use { s -> s.connect(InetSocketAddress(ip, port), 550); true }
        }.getOrDefault(false)
        if (!open) return@withContext null

        for (https in listOf(true, false)) {
            val scheme = if (https) "https" else "http"
            runCatching {
                val conn = openConn("$scheme://$ip:$port/api/localsend/v2/info", "GET", 2500)
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().readText()
                    conn.disconnect()
                    val obj = JSONObject(body)
                    return@withContext LocalSendPeerInfo(
                        ip = ip,
                        port = port,
                        alias = obj.optString("alias", "LocalSend Device"),
                        deviceModel = obj.optString("deviceModel", ""),
                        useHttps = https
                    )
                }
                conn.disconnect()
            }
        }
        null
    }

    suspend fun sendFile(
        peer: LocalSendPeerInfo,
        file: File,
        onProgress: (Long, String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val scheme = if (peer.useHttps) "https" else "http"
            val base = "$scheme://${peer.ip}:${peer.port}"
            val fileId = UUID.randomUUID().toString()
            val fingerprint = UUID.randomUUID().toString().replace("-", "")

            val payload = JSONObject().apply {
                put("info", JSONObject().apply {
                    put("alias", aliasName)
                    put("version", "2.0")
                    put("deviceModel", Build.MODEL)
                    put("deviceType", "mobile")
                    put("fingerprint", fingerprint)
                    put("port", 53317)
                    put("protocol", scheme)
                })
                put("files", JSONObject().apply {
                    put(fileId, JSONObject().apply {
                        put("id", fileId)
                        put("fileName", file.name)
                        put("size", file.length())
                        put("fileType", if (file.name.endsWith(".apk", true)) "application/vnd.android.package-archive" else "application/octet-stream")
                    })
                })
            }.toString()

            onProgress(0L, "Waiting for ${peer.alias} to accept on LocalSend...")
            val prepConn = openConn("$base/api/localsend/v2/prepare-upload", "POST", 10_000).apply {
                doOutput = true
                readTimeout = 45_000
                setRequestProperty("Content-Type", "application/json")
            }
            prepConn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val prepCode = prepConn.responseCode
            if (prepCode == 403) error("Receiver declined the LocalSend transfer.")
            if (prepCode !in 200..299) {
                val err = runCatching { prepConn.errorStream?.bufferedReader()?.readText() }.getOrNull()
                prepConn.disconnect()
                error("LocalSend prepare HTTP $prepCode ${err?.take(60) ?: ""}")
            }
            val prepJson = JSONObject(prepConn.inputStream.bufferedReader().readText())
            prepConn.disconnect()

            val sessionId = prepJson.getString("sessionId")
            val token = prepJson.getJSONObject("files").getString(fileId)

            val uploadUrl = "$base/api/localsend/v2/upload?sessionId=${URLEncoder.encode(sessionId, "UTF-8")}&fileId=${URLEncoder.encode(fileId, "UTF-8")}&token=${URLEncoder.encode(token, "UTF-8")}"
            val upConn = openConn(uploadUrl, "POST", 8000).apply {
                doOutput = true
                setFixedLengthStreamingMode(file.length())
                setRequestProperty("Content-Type", "application/octet-stream")
            }

            onProgress(0L, "Sending via LocalSend...")
            var sent = 0L
            var lastReport = 0L
            BufferedOutputStream(upConn.outputStream, 64 * 1024).use { out ->
                BufferedInputStream(FileInputStream(file), 64 * 1024).use { inp ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        sent += n
                        if (sent - lastReport >= 128 * 1024L || sent == file.length()) {
                            lastReport = sent
                            onProgress(sent, "Sending via LocalSend...")
                        }
                    }
                }
                out.flush()
            }
            val upCode = upConn.responseCode
            upConn.disconnect()
            check(upCode in 200..299) { "LocalSend upload HTTP $upCode" }
            Unit
        }
    }
}
