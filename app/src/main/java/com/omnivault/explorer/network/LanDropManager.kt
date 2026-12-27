package com.omnivault.explorer.network

import android.os.Build
import android.os.Environment
import com.omnivault.explorer.core.NetworkDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class DropTransferTask(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val targetLabel: String,
    val targetIp: String,
    val totalBytes: Long,
    val sentBytes: Long = 0L,
    val status: String = "Queued",
    val done: Boolean = false,
    val failed: Boolean = false
) {
    val progress: Float get() = if (totalBytes > 0L) (sentBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else if (done) 1f else 0f
}

/**
 * Cross-device LAN file transfer ("OmniDrop"):
 * Sends one or more files directly to ANY number of selected devices on the same network
 * running OmniVault Explorer (via POST /api/drop/receive), with live byte-level progress.
 */
object LanDropManager {
    private val _transfers = MutableStateFlow<List<DropTransferTask>>(emptyList())
    val transfers: StateFlow<List<DropTransferTask>> = _transfers.asStateFlow()

    private val _receivedFiles = MutableStateFlow<List<String>>(emptyList())
    val receivedFiles: StateFlow<List<String>> = _receivedFiles.asStateFlow()

    private val senderName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"

    fun dropInboxDir(): File {
        val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return File(dl, "OmniVault_Drop").apply { mkdirs() }
    }

    fun recordReceivedFile(name: String, sender: String) {
        _receivedFiles.value = (listOf("$name (from $sender)") + _receivedFiles.value).take(25)
    }

    fun clearHistory() {
        _transfers.value = _transfers.value.filter { !it.done && !it.failed }
    }

    private fun updateTask(id: String, transform: (DropTransferTask) -> DropTransferTask) {
        _transfers.value = _transfers.value.map { if (it.id == id) transform(it) else it }
    }

    suspend fun sendFilesToDevices(files: List<File>, targets: List<NetworkDevice>) = withContext(Dispatchers.IO) {
        for (file in files) {
            if (!file.exists() || !file.isFile) continue
            for (device in targets) {
                val port = if (device.port in 1..65535 && device.omniVaultUrl != null) device.port else 8080
                val task = DropTransferTask(
                    fileName = file.name,
                    targetLabel = device.name,
                    targetIp = device.ip,
                    totalBytes = file.length(),
                    status = "Connecting..."
                )
                _transfers.value = listOf(task) + _transfers.value
                sendSingle(task.id, file, device.ip, port)
            }
        }
    }

    suspend fun sendFilesToIp(files: List<File>, ip: String, port: Int = 8080) = withContext(Dispatchers.IO) {
        for (file in files) {
            if (!file.exists() || !file.isFile) continue
            val task = DropTransferTask(
                fileName = file.name,
                targetLabel = ip,
                targetIp = ip,
                totalBytes = file.length(),
                status = "Connecting..."
            )
            _transfers.value = listOf(task) + _transfers.value
            sendSingle(task.id, file, ip, port)
        }
    }

    private fun sendSingle(taskId: String, file: File, ip: String, port: Int) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL("http://$ip:$port/api/drop/receive")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 6000
                readTimeout = 60_000
                setFixedLengthStreamingMode(file.length())
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("X-Filename", URLEncoder.encode(file.name, "UTF-8"))
                setRequestProperty("X-Sender", URLEncoder.encode(senderName, "UTF-8"))
            }
            updateTask(taskId) { it.copy(status = "Sending...") }
            var sent = 0L
            var lastReport = 0L
            BufferedOutputStream(conn.outputStream, 64 * 1024).use { out ->
                BufferedInputStream(FileInputStream(file), 64 * 1024).use { inp ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        sent += n
                        if (sent - lastReport >= 128 * 1024L || sent == file.length()) {
                            lastReport = sent
                            updateTask(taskId) { it.copy(sentBytes = sent) }
                        }
                    }
                }
                out.flush()
            }
            val code = conn.responseCode
            if (code in 200..299) {
                updateTask(taskId) { it.copy(sentBytes = file.length(), status = "Delivered!", done = true) }
            } else {
                val msg = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull()
                updateTask(taskId) { it.copy(status = "HTTP $code ${msg?.take(40) ?: ""}", failed = true) }
            }
        } catch (t: Throwable) {
            updateTask(taskId) {
                it.copy(
                    status = "Failed: ${t.message ?: "Peer unreachable (open OmniVault TV Server on receiver)"}",
                    failed = true
                )
            }
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
