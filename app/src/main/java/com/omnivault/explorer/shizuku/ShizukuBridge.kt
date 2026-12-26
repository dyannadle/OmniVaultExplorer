package com.omnivault.explorer.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.omnivault.explorer.BuildConfig
import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    CONNECTING,
    CONNECTED
}

data class ShizukuState(
    val status: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val uidInfo: String = "",
    val detail: String = "Shizuku not detected"
)

class ShizukuBridge(private val context: Context) {

    private val _state = MutableStateFlow(ShizukuState())
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    @Volatile
    private var service: IShizukuFileService? = null

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShizukuFileService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_file_service_v3")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                val svc = IShizukuFileService.Stub.asInterface(binder)
                service = svc
                val uid = try {
                    svc.uidInfo
                } catch (_: Throwable) {
                    "shell"
                }
                _state.value = ShizukuState(
                    status = ShizukuStatus.CONNECTED,
                    uidInfo = uid,
                    detail = "Connected via $uid — Android/data & obb unlocked where OS permits"
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            refreshState()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refreshState() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        refreshState()
    }
    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQ_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) bindService()
                else refreshState()
            }
        }

    fun register() {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {
        }
        refreshState()
    }

    fun unregister() {
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {
        }
    }

    fun isConnected(): Boolean = service?.asBinder()?.pingBinder() == true

    fun getService(): IShizukuFileService? = if (isConnected()) service else null

    fun refreshState() {
        if (!isShizukuInstalled()) {
            _state.value = ShizukuState(
                status = ShizukuStatus.NOT_INSTALLED,
                detail = "Install Shizuku + enable Wireless Debugging (Developer Options) for Android/data & obb"
            )
            return
        }
        val alive = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
        if (!alive) {
            _state.value = ShizukuState(
                status = ShizukuStatus.NOT_RUNNING,
                detail = "Shizuku installed, but service is stopped. Start Shizuku via Wireless Debugging."
            )
            return
        }
        val granted = try {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        if (!granted) {
            _state.value = ShizukuState(
                status = ShizukuStatus.PERMISSION_REQUIRED,
                detail = "Shizuku is running — tap Authorize to unlock Android/data & obb"
            )
            return
        }
        if (isConnected()) {
            val uid = try {
                service?.uidInfo ?: "shell"
            } catch (_: Throwable) {
                "shell"
            }
            _state.value = ShizukuState(
                status = ShizukuStatus.CONNECTED,
                uidInfo = uid,
                detail = "Connected via $uid"
            )
        } else {
            bindService()
        }
    }

    fun requestPermissionOrBind() {
        refreshState()
        val current = _state.value.status
        if (current == ShizukuStatus.PERMISSION_REQUIRED) {
            try {
                Shizuku.requestPermission(REQ_CODE_SHIZUKU)
            } catch (t: Throwable) {
                _state.value = _state.value.copy(detail = "Permission error: ${t.message}")
            }
        } else if (current == ShizukuStatus.NOT_RUNNING || current == ShizukuStatus.CONNECTING) {
            try {
                if (Shizuku.pingBinder()) bindService()
            } catch (_: Throwable) {
            }
        } else if (current == ShizukuStatus.CONNECTED) {
            try {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            } catch (_: Throwable) {
            }
            service = null
            bindService()
        }
    }

    private fun bindService() {
        _state.value = ShizukuState(
            status = ShizukuStatus.CONNECTING,
            detail = "Starting Shizuku file bridge..."
        )
        try {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        } catch (t: Throwable) {
            _state.value = ShizukuState(
                status = ShizukuStatus.PERMISSION_REQUIRED,
                detail = "Could not bind Shizuku service: ${t.message}"
            )
        }
    }

    fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Returns Pair(success, errorMessageOrOk) */
    fun deleteWithDetail(path: String): Pair<Boolean, String> {
        val svc = getService() ?: return false to "Shizuku service disconnected"
        return try {
            val res = svc.deleteWithDetail(path)
            if (res == "OK") true to "OK" else false to res
        } catch (t: Throwable) {
            false to (t.message ?: "IPC delete error")
        }
    }

    fun getPathStats(path: String): String? {
        return try {
            getService()?.getPathStats(path)
        } catch (_: Throwable) {
            null
        }
    }

    fun execCommand(command: String): Pair<Int, String> {
        val svc = getService() ?: return -1 to "Shizuku service not connected"
        return try {
            val raw = svc.execCommand(command) ?: return -1 to "Empty response"
            val sep = raw.indexOf('|')
            if (sep < 0) -1 to raw else (raw.substring(0, sep).toIntOrNull() ?: -1) to raw.substring(sep + 1)
        } catch (t: Throwable) {
            -1 to (t.message ?: "Shizuku shell error")
        }
    }

    fun searchRecursive(rootPath: String, query: String, showHidden: Boolean, maxResults: Int = 120): List<FileEntry> {
        val svc = getService() ?: return emptyList()
        val lines = try {
            svc.searchRecursive(rootPath, query, showHidden, maxResults)
        } catch (_: Throwable) {
            return emptyList()
        }
        return lines.mapNotNull { line ->
            val parts = line.split('|', limit = 8)
            if (parts.size < 8) return@mapNotNull null
            FileEntry(
                isDirectory = parts[0] == "1",
                size = parts[1].toLongOrNull() ?: 0L,
                lastModified = parts[2].toLongOrNull() ?: 0L,
                isHidden = parts[3] == "1",
                canRead = parts[4] == "1",
                canWrite = parts[5] == "1",
                name = parts[6].replace('\u00A6', '|'),
                path = parts[7].replace('\u00A6', '|'),
                source = FileSource.SHIZUKU
            )
        }
    }

    /** Copy a file from a Shizuku-restricted path to a regular local file in chunks. */
    fun copyOutToLocal(remotePath: String, localFile: File): Boolean {
        val svc = getService() ?: return false
        return try {
            val total = svc.getFileSize(remotePath)
            if (total < 0L) return false
            localFile.parentFile?.mkdirs()
            FileOutputStream(localFile).use { out ->
                var offset = 0L
                val chunk = 256 * 1024
                while (offset < total) {
                    val data = svc.readBytes(remotePath, offset, chunk)
                    if (data.isEmpty()) break
                    out.write(data)
                    offset += data.size
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Recursively copy a Shizuku-accessible folder to a local directory (used for Recycle Bin). */
    fun copyOutDirToLocal(remoteDir: String, localDir: File): Boolean {
        val svc = getService() ?: return false
        return try {
            localDir.mkdirs()
            val lines = svc.listDirectory(remoteDir, true)
            for (line in lines) {
                val parts = line.split('|', limit = 8)
                if (parts.size < 8) continue
                val isDir = parts[0] == "1"
                val name = parts[6].replace('\u00A6', '|')
                val childRemote = parts[7].replace('\u00A6', '|')
                val childLocal = File(localDir, name)
                val ok = if (isDir) {
                    copyOutDirToLocal(childRemote, childLocal)
                } else {
                    copyOutToLocal(childRemote, childLocal)
                }
                if (!ok) return false
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Copy a local file into a Shizuku-restricted path in chunks. */
    fun copyLocalToRemote(localFile: File, remotePath: String): Boolean {
        val svc = getService() ?: return false
        if (!localFile.exists() || !localFile.isFile) return false
        return try {
            val buf = ByteArray(256 * 1024)
            var first = true
            FileInputStream(localFile).use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    val payload = if (n == buf.size) buf else buf.copyOf(n)
                    if (!svc.writeBytes(remotePath, payload, !first)) return false
                    first = false
                }
            }
            if (first) svc.writeBytes(remotePath, ByteArray(0), false) else true
        } catch (_: Throwable) {
            false
        }
    }

    /** Recursively restore a local directory back into a Shizuku-restricted path. */
    fun copyLocalDirToRemote(localDir: File, remoteDir: String): Boolean {
        val svc = getService() ?: return false
        return try {
            if (!svc.mkdirs(remoteDir)) return false
            val children = localDir.listFiles() ?: return true
            for (child in children) {
                val remoteChild = "$remoteDir/${child.name}"
                val ok = if (child.isDirectory) {
                    copyLocalDirToRemote(child, remoteChild)
                } else {
                    copyLocalToRemote(child, remoteChild)
                }
                if (!ok) return false
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Copies a Shizuku file into app cache so it can be previewed/opened/shared/edited seamlessly. */
    fun stageToCache(remotePath: String, displayName: String): File? {
        val cacheDir = File(context.cacheDir, "shizuku_stage").apply { mkdirs() }
        val safe = displayName.replace(Regex("[^a-zA-Z0-9._ -]"), "_")
        val target = File(cacheDir, safe)
        return if (copyOutToLocal(remotePath, target)) target else null
    }

    companion object {
        const val REQ_CODE_SHIZUKU = 4201
    }
}
