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
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class DropTransferTask(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val targetLabel: String,
    val targetIp: String,
    val targetPort: Int = 8080,
    val totalBytes: Long,
    val sentBytes: Long = 0L,
    val status: String = "Queued",
    val done: Boolean = false,
    val failed: Boolean = false,
    val sourcePath: String? = null
) {
    val progress: Float get() = if (totalBytes > 0L) (sentBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else if (done) 1f else 0f
}

data class StagedDropFile(
    val id: String = UUID.randomUUID().toString().take(8),
    val file: File,
    val addedAt: Long = System.currentTimeMillis()
)

/**
 * Cross-device LAN file transfer ("OmniDrop"):
 * 1) Direct push to any device running OmniVault TV Server (POST /api/drop/receive)
 * 2) Short TV-Browser Download Shelf (GET http://<phone-ip>:8080/d) so Android TVs / iPhones / PCs
 *    WITHOUT OmniVault installed yet can download APKs & large files with one click.
 */
object LanDropManager {
    private val _transfers = MutableStateFlow<List<DropTransferTask>>(emptyList())
    val transfers: StateFlow<List<DropTransferTask>> = _transfers.asStateFlow()

    private val _receivedFiles = MutableStateFlow<List<String>>(emptyList())
    val receivedFiles: StateFlow<List<String>> = _receivedFiles.asStateFlow()

    private val _stagedDownloads = MutableStateFlow<List<StagedDropFile>>(emptyList())
    val stagedDownloads: StateFlow<List<StagedDropFile>> = _stagedDownloads.asStateFlow()

    private val senderName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"

    fun dropInboxDir(): File {
        val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return File(dl, "OmniVault_Drop").apply { mkdirs() }
    }

    fun stageForTvDownload(files: List<File>) {
        val cur = _stagedDownloads.value.toMutableList()
        files.filter { it.exists() && it.isFile }.forEach { f ->
            if (cur.none { it.file.absolutePath == f.absolutePath }) {
                cur.add(0, StagedDropFile(file = f))
            }
        }
        _stagedDownloads.value = cur.take(25)
    }

    fun resolveStagedDownload(id: String): File? {
        return _stagedDownloads.value.firstOrNull { it.id == id }?.file?.takeIf { it.exists() && it.isFile }
    }

    fun removeStagedDownload(id: String) {
        _stagedDownloads.value = _stagedDownloads.value.filterNot { it.id == id }
    }

    fun clearStagedDownloads() {
        _stagedDownloads.value = emptyList()
    }

    fun recordReceivedFile(name: String, sender: String) {
        _receivedFiles.value = (listOf("$name (from $sender)") + _receivedFiles.value).take(25)
    }

    fun removeTask(id: String) {
        _transfers.value = _transfers.value.filterNot { it.id == id }
    }

    fun clearHistory() {
        _transfers.value = _transfers.value.filter { !it.done && !it.failed }
    }

    fun clearAllHistory() {
        _transfers.value = emptyList()
    }

    private fun updateTask(id: String, transform: (DropTransferTask) -> DropTransferTask) {
        _transfers.value = _transfers.value.map { if (it.id == id) transform(it) else it }
    }

    suspend fun retryTask(task: DropTransferTask) = withContext(Dispatchers.IO) {
        val path = task.sourcePath ?: return@withContext
        val file = File(path)
        if (!file.exists()) {
            updateTask(task.id) { it.copy(status = "Source file no longer exists", failed = true) }
            return@withContext
        }
        updateTask(task.id) { it.copy(sentBytes = 0L, status = "Retrying...", failed = false, done = false) }
        sendSingle(task.id, file, task.targetIp, task.targetPort, task.targetLabel)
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
                    targetPort = port,
                    totalBytes = file.length(),
                    status = "Connecting...",
                    sourcePath = file.absolutePath
                )
                _transfers.value = listOf(task) + _transfers.value
                sendSingle(task.id, file, device.ip, port, device.name)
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
                targetPort = port,
                totalBytes = file.length(),
                status = "Connecting...",
                sourcePath = file.absolutePath
            )
            _transfers.value = listOf(task) + _transfers.value
            sendSingle(task.id, file, ip, port, ip)
        }
    }

    suspend fun sendFilesViaLocalSend(files: List<File>, peer: LocalSendPeerInfo) = withContext(Dispatchers.IO) {
        for (file in files) {
            if (!file.exists() || !file.isFile) continue
            val task = DropTransferTask(
                fileName = file.name,
                targetLabel = "${peer.alias} (LocalSend)",
                targetIp = peer.ip,
                targetPort = peer.port,
                totalBytes = file.length(),
                status = "Preparing LocalSend transfer...",
                sourcePath = file.absolutePath
            )
            _transfers.value = listOf(task) + _transfers.value
            val res = LocalSendClient.sendFile(peer, file) { sent, msg ->
                updateTask(task.id) { it.copy(sentBytes = sent, status = msg) }
            }
            res.onSuccess {
                updateTask(task.id) { it.copy(sentBytes = file.length(), status = "Delivered via LocalSend!", done = true) }
            }.onFailure { err ->
                updateTask(task.id) {
                    it.copy(
                        status = "LocalSend failed: ${err.message ?: "Error"} — try 'Host TV Link (/d)'.",
                        failed = true
                    )
                }
            }
        }
    }

    private fun sendSingle(taskId: String, file: File, ip: String, port: Int, targetLabel: String) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL("http://$ip:$port/api/drop/receive")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 5000
                readTimeout = 90_000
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
                updateTask(taskId) { it.copy(status = "HTTP $code ${msg?.take(48) ?: ""}", failed = true) }
            }
        } catch (_: ConnectException) {
            updateTask(taskId) {
                it.copy(
                    status = "$targetLabel has no OmniVault receiver on port $port. Install/start OmniVault TV Server on it, OR tap 'Share TV Link (/d)' below!",
                    failed = true
                )
            }
        } catch (_: SocketTimeoutException) {
            updateTask(taskId) {
                it.copy(
                    status = "Timed out reaching $targetLabel ($ip:$port). Check Wi-Fi/Hotspot or use 'Share TV Link (/d)'.",
                    failed = true
                )
            }
        } catch (t: Throwable) {
            updateTask(taskId) {
                it.copy(
                    status = "Could not send: ${t.message ?: "Receiver unreachable"} — try 'Share TV Link (/d)'.",
                    failed = true
                )
            }
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
