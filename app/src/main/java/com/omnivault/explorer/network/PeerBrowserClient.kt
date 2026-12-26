package com.omnivault.explorer.network

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class PeerFileItem(
    val name: String,
    val relPath: String,
    val isDir: Boolean,
    val size: Long,
    val isHidden: Boolean,
    val lastModified: Long
)

/**
 * Client for browsing and downloading files directly from another phone/tablet/TV
 * running OmniVault Explorer on the same Wi-Fi network.
 */
object PeerBrowserClient {

    suspend fun listRemoteDir(
        baseUrl: String,
        relPath: String,
        showHidden: Boolean,
        pin: String? = null
    ): Result<List<PeerFileItem>> = withContext(Dispatchers.IO) {
        return@withContext try {
            val encPath = URLEncoder.encode(relPath, "UTF-8")
            val pinPart = if (!pin.isNullOrBlank()) "&pin=${URLEncoder.encode(pin, "UTF-8")}" else ""
            val url = "$baseUrl/api/list?path=$encPath&hidden=${if (showHidden) "1" else "0"}$pinPart"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 5000
            }
            val code = conn.responseCode
            if (code == 401) {
                conn.disconnect()
                return@withContext Result.failure(SecurityException("PIN required on remote device"))
            }
            if (code !in 200..299) {
                conn.disconnect()
                return@withContext Result.failure(IllegalStateException("Remote returned HTTP $code"))
            }
            val arr = JSONArray(conn.inputStream.bufferedReader().readText())
            conn.disconnect()
            val list = mutableListOf<PeerFileItem>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    PeerFileItem(
                        name = o.getString("name"),
                        relPath = o.getString("relPath"),
                        isDir = o.getBoolean("isDir"),
                        size = o.optLong("size", -1L),
                        isHidden = o.optBoolean("isHidden", false),
                        lastModified = o.optLong("lastModified", 0L)
                    )
                )
            }
            Result.success(list)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun buildRemoteFileUrl(baseUrl: String, relPath: String, pin: String? = null, download: Boolean = false): String {
        val enc = URLEncoder.encode(relPath, "UTF-8").replace("+", "%20")
        val dl = if (download) "&download=1" else ""
        val pinPart = if (!pin.isNullOrBlank()) "&pin=${URLEncoder.encode(pin, "UTF-8")}" else ""
        return "$baseUrl/api/file?path=$enc$dl$pinPart"
    }

    suspend fun downloadRemoteFile(
        baseUrl: String,
        item: PeerFileItem,
        pin: String? = null
    ): File? = withContext(Dispatchers.IO) {
        return@withContext try {
            val url = buildRemoteFileUrl(baseUrl, item.relPath, pin, download = true)
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 30_000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@withContext null
            }
            val outDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "OmniVault_Received"
            ).apply { mkdirs() }
            val dst = File(outDir, item.name)
            conn.inputStream.use { input ->
                FileOutputStream(dst).use { out ->
                    input.copyTo(out, 64 * 1024)
                }
            }
            conn.disconnect()
            dst
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun sendLinkToPeer(baseUrl: String, content: String, sender: String, pin: String? = null): Boolean =
        withContext(Dispatchers.IO) {
            return@withContext try {
                val pinPart = if (!pin.isNullOrBlank()) "?pin=${URLEncoder.encode(pin, "UTF-8")}" else ""
                val conn = (URL("$baseUrl/api/links$pinPart").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 3000
                    readTimeout = 3000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                val payload = JSONObject().put("content", content).put("sender", sender).toString()
                conn.outputStream.use { it.write(payload.toByteArray()) }
                val ok = conn.responseCode in 200..299
                conn.disconnect()
                ok
            } catch (_: Throwable) {
                false
            }
        }
}
