package com.omnivault.explorer.network.clients

import android.content.Context
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.UserInfo
import com.omnivault.explorer.tools.AndroidKeystoreVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.EnumSet
import java.util.Properties
import java.util.UUID

enum class ShareProtocol(val label: String, val defaultPort: Int) {
    SMB("SMB (Windows/NAS/Router)", 445),
    FTP("FTP", 21),
    SFTP("SFTP (SSH)", 22),
    WEBDAV("WebDAV (Nextcloud/HTTPS)", 443)
}

data class NetworkShareConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: ShareProtocol,
    val host: String,
    val port: Int = protocol.defaultPort,
    val shareName: String = "",
    val username: String = "",
    val password: String = "",
    val anonymous: Boolean = false,
    val startPath: String = "",
    val useTls: Boolean = true
)

data class RemoteShareEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long
)

data class ConnectionTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val message: String,
    val itemCount: Int = 0,
    val hostKeyFingerprint: String? = null
)

/**
 * Persists SMB / FTP / SFTP / WebDAV connection profiles with Phase 7 credential protection:
 * Passwords are sealed using hardware-backed [AndroidKeystoreVault] AES-256-GCM.
 * Any legacy plaintext "password" field is automatically migrated and cleared on load.
 */
class NetworkSharesStore(context: Context) {
    private val prefs = context.getSharedPreferences("omnivault_shares", Context.MODE_PRIVATE)
    val sshHostKeyStore = SshHostKeyStore(context)
    private val keystoreReady = AndroidKeystoreVault.isKeystoreReady()

    private val _shares = MutableStateFlow(load())
    val shares: StateFlow<List<NetworkShareConfig>> = _shares.asStateFlow()

    val isCredentialEncryptionActive: Boolean get() = keystoreReady

    private fun load(): List<NetworkShareConfig> {
        val raw = prefs.getString("shares_json", null) ?: return emptyList()
        var migratedLegacy = false
        val loaded = try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val proto = ShareProtocol.entries.firstOrNull { it.name == o.optString("protocol") } ?: ShareProtocol.SMB
                val encPass = o.optString("encPassword", "")
                val legacyPass = o.optString("password", "")
                val resolvedPass = when {
                    encPass.isNotBlank() && keystoreReady ->
                        AndroidKeystoreVault.unsealBytes(encPass).getOrNull()?.toString(Charsets.UTF_8) ?: ""
                    legacyPass.isNotBlank() -> {
                        migratedLegacy = true
                        legacyPass
                    }
                    else -> ""
                }
                NetworkShareConfig(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name", o.optString("host")),
                    protocol = proto,
                    host = o.optString("host"),
                    port = o.optInt("port", proto.defaultPort),
                    shareName = o.optString("shareName"),
                    username = o.optString("username"),
                    password = resolvedPass,
                    anonymous = o.optBoolean("anonymous", false),
                    startPath = o.optString("startPath"),
                    useTls = o.optBoolean("useTls", proto == ShareProtocol.WEBDAV)
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
        if (migratedLegacy && keystoreReady) {
            persist(loaded)
        }
        return loaded
    }

    private fun persist(list: List<NetworkShareConfig>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("protocol", s.protocol.name)
                    put("host", s.host)
                    put("port", s.port)
                    put("shareName", s.shareName)
                    put("username", s.username)
                    put("anonymous", s.anonymous)
                    put("startPath", s.startPath)
                    put("useTls", s.useTls)
                    if (s.password.isNotEmpty()) {
                        if (keystoreReady) {
                            val sealed = AndroidKeystoreVault.sealBytes(s.password.toByteArray(Charsets.UTF_8)).getOrNull()
                            if (sealed != null) put("encPassword", sealed) else put("password", s.password)
                        } else {
                            put("password", s.password)
                        }
                    }
                }
            )
        }
        prefs.edit().putString("shares_json", arr.toString()).apply()
        _shares.value = list
    }

    fun save(config: NetworkShareConfig) {
        val cur = _shares.value.toMutableList()
        val idx = cur.indexOfFirst { it.id == config.id }
        if (idx >= 0) cur[idx] = config else cur.add(0, config)
        persist(cur)
    }

    fun delete(id: String) {
        persist(_shares.value.filterNot { it.id == id })
    }
}

object RemoteShareClient {

    suspend fun testConnection(
        config: NetworkShareConfig,
        sshHostKeyStore: SshHostKeyStore? = null
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val rootPath = if (config.protocol == ShareProtocol.SMB) config.startPath else config.startPath.ifBlank { "/" }
        val res = list(config, rootPath, sshHostKeyStore)
        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val fp = if (config.protocol == ShareProtocol.SFTP) sshHostKeyStore?.getPinnedFingerprint(config.host, config.port) else null
        res.fold(
            onSuccess = { items ->
                ConnectionTestResult(
                    ok = true,
                    latencyMs = latency,
                    message = "Connected in ${latency} ms • ${items.size} item(s)" + if (fp != null) " • SSH pinned" else "",
                    itemCount = items.size,
                    hostKeyFingerprint = fp
                )
            },
            onFailure = { err ->
                ConnectionTestResult(
                    ok = false,
                    latencyMs = latency,
                    message = err.message ?: "Connection failed",
                    hostKeyFingerprint = fp
                )
            }
        )
    }

    suspend fun list(
        config: NetworkShareConfig,
        path: String,
        sshHostKeyStore: SshHostKeyStore? = null
    ): Result<List<RemoteShareEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            when (config.protocol) {
                ShareProtocol.FTP -> listFtp(config, path)
                ShareProtocol.SFTP -> listSftp(config, path, sshHostKeyStore)
                ShareProtocol.SMB -> listSmb(config, path)
                ShareProtocol.WEBDAV -> WebDavClient.list(config, path)
            }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        }
    }

    suspend fun download(
        config: NetworkShareConfig,
        remotePath: String,
        destFile: File,
        sshHostKeyStore: SshHostKeyStore? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destFile.parentFile?.mkdirs()
            when (config.protocol) {
                ShareProtocol.FTP -> downloadFtp(config, remotePath, destFile)
                ShareProtocol.SFTP -> downloadSftp(config, remotePath, destFile, sshHostKeyStore)
                ShareProtocol.SMB -> downloadSmb(config, remotePath, destFile)
                ShareProtocol.WEBDAV -> WebDavClient.download(config, remotePath, destFile)
            }
            destFile
        }
    }

    suspend fun upload(
        config: NetworkShareConfig,
        localFile: File,
        remoteDir: String,
        sshHostKeyStore: SshHostKeyStore? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            when (config.protocol) {
                ShareProtocol.FTP -> uploadFtp(config, localFile, remoteDir)
                ShareProtocol.SFTP -> uploadSftp(config, localFile, remoteDir, sshHostKeyStore)
                ShareProtocol.SMB -> uploadSmb(config, localFile, remoteDir)
                ShareProtocol.WEBDAV -> WebDavClient.upload(config, localFile, remoteDir)
            }
            Unit
        }
    }

    suspend fun delete(
        config: NetworkShareConfig,
        remotePath: String,
        isDirectory: Boolean,
        sshHostKeyStore: SshHostKeyStore? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            when (config.protocol) {
                ShareProtocol.FTP -> deleteFtp(config, remotePath, isDirectory)
                ShareProtocol.SFTP -> deleteSftp(config, remotePath, isDirectory, sshHostKeyStore)
                ShareProtocol.SMB -> deleteSmb(config, remotePath, isDirectory)
                ShareProtocol.WEBDAV -> WebDavClient.delete(config, remotePath)
            }
        }
    }

    suspend fun mkdir(
        config: NetworkShareConfig,
        parentPath: String,
        folderName: String,
        sshHostKeyStore: SshHostKeyStore? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = folderName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
            require(clean.isNotEmpty()) { "Invalid folder name" }
            when (config.protocol) {
                ShareProtocol.FTP -> withFtp(config) { ftp ->
                    val target = joinUnix(parentPath, clean)
                    check(ftp.makeDirectory(target)) { "FTP mkdir failed: ${ftp.replyString}" }
                }
                ShareProtocol.SFTP -> withSftp(config, sshHostKeyStore) { sftp ->
                    sftp.mkdir(joinUnix(parentPath.ifBlank { "." }, clean))
                }
                ShareProtocol.SMB -> withSmbShare(config) { share ->
                    val rel = joinWin(parentPath, clean)
                    share.mkdir(rel)
                }
                ShareProtocol.WEBDAV -> WebDavClient.mkdir(config, parentPath, clean)
            }
        }
    }

    // ---------------- FTP ----------------
    private fun <T> withFtp(cfg: NetworkShareConfig, block: (FTPClient) -> T): T {
        val ftp = FTPClient()
        ftp.connectTimeout = 8000
        ftp.defaultTimeout = 15000
        ftp.connect(cfg.host, cfg.port)
        val user = if (cfg.anonymous || cfg.username.isBlank()) "anonymous" else cfg.username
        val pass = if (cfg.anonymous || cfg.username.isBlank()) "omnivault@local" else cfg.password
        check(ftp.login(user, pass)) { "FTP login failed: ${ftp.replyString.trim()}" }
        ftp.enterLocalPassiveMode()
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        return try {
            block(ftp)
        } finally {
            runCatching { ftp.logout() }
            runCatching { ftp.disconnect() }
        }
    }

    private fun listFtp(cfg: NetworkShareConfig, path: String): List<RemoteShareEntry> = withFtp(cfg) { ftp ->
        val dir = path.ifBlank { "/" }
        ftp.listFiles(dir).orEmpty()
            .filter { it.name != "." && it.name != ".." }
            .map { f ->
                RemoteShareEntry(
                    name = f.name,
                    fullPath = joinUnix(dir, f.name),
                    isDirectory = f.isDirectory,
                    size = if (f.isFile) f.size else -1L,
                    lastModified = f.timestamp?.timeInMillis ?: 0L
                )
            }
    }

    private fun downloadFtp(cfg: NetworkShareConfig, remotePath: String, destFile: File) = withFtp(cfg) { ftp ->
        BufferedOutputStream(FileOutputStream(destFile)).use { out ->
            check(ftp.retrieveFile(remotePath, out)) { "FTP download failed: ${ftp.replyString.trim()}" }
        }
    }

    private fun uploadFtp(cfg: NetworkShareConfig, localFile: File, remoteDir: String) = withFtp(cfg) { ftp ->
        val target = joinUnix(remoteDir.ifBlank { "/" }, localFile.name)
        BufferedInputStream(FileInputStream(localFile)).use { inp ->
            check(ftp.storeFile(target, inp)) { "FTP upload failed: ${ftp.replyString.trim()}" }
        }
    }

    private fun deleteFtp(cfg: NetworkShareConfig, remotePath: String, isDir: Boolean) = withFtp(cfg) { ftp ->
        val ok = if (isDir) ftp.removeDirectory(remotePath) else ftp.deleteFile(remotePath)
        check(ok) { "FTP delete failed: ${ftp.replyString.trim()}" }
    }

    // ---------------- SFTP (with TOFU SHA-256 host-key pinning) ----------------
    private class TofuHostKeyRepository(
        private val port: Int,
        private val pinStore: SshHostKeyStore
    ) : HostKeyRepository {
        var lastMismatchMessage: String? = null

        override fun check(host: String, key: ByteArray): Int {
            val (decision, fp) = pinStore.checkAndPin(host, port, key)
            return when (decision) {
                PinDecision.TRUST_FIRST_USE, PinDecision.MATCHED -> HostKeyRepository.OK
                PinDecision.CHANGED_REJECTED -> {
                    lastMismatchMessage = "SSH host key CHANGED for $host:$port ($fp)! Possible MITM attack. Reset pin in share card only if server was rebuilt."
                    HostKeyRepository.CHANGED
                }
            }
        }

        override fun add(hostkey: HostKey, ui: UserInfo?) {}
        override fun remove(host: String, type: String?) {
            pinStore.resetPin(host, port)
        }
        override fun remove(host: String, type: String?, key: ByteArray?) {
            pinStore.resetPin(host, port)
        }
        override fun getKnownHostsRepositoryID(): String = "omnivault_tofu_pins"
        override fun getHostKey(): Array<HostKey> = emptyArray()
        override fun getHostKey(host: String, type: String?): Array<HostKey> = emptyArray()
    }

    private fun <T> withSftp(
        cfg: NetworkShareConfig,
        pinStore: SshHostKeyStore?,
        block: (ChannelSftp) -> T
    ): T {
        val jsch = JSch()
        val tofuRepo = pinStore?.let { TofuHostKeyRepository(cfg.port, it) }
        if (tofuRepo != null) {
            jsch.hostKeyRepository = tofuRepo
        }
        val session = jsch.getSession(cfg.username.ifBlank { "root" }, cfg.host, cfg.port)
        session.setPassword(cfg.password)
        val props = Properties()
        props["StrictHostKeyChecking"] = if (tofuRepo != null) "yes" else "ask"
        session.setConfig(props)
        try {
            session.connect(10_000)
        } catch (t: Throwable) {
            val mismatch = tofuRepo?.lastMismatchMessage
            if (mismatch != null) error(mismatch)
            throw t
        }
        val channel = session.openChannel("sftp") as ChannelSftp
        channel.connect(10_000)
        return try {
            block(channel)
        } finally {
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun listSftp(cfg: NetworkShareConfig, path: String, pinStore: SshHostKeyStore?): List<RemoteShareEntry> =
        withSftp(cfg, pinStore) { sftp ->
            val dir = path.ifBlank { sftp.pwd() }
            @Suppress("UNCHECKED_CAST")
            val entries = sftp.ls(dir) as java.util.Vector<ChannelSftp.LsEntry>
            entries.filter { it.filename != "." && it.filename != ".." }.map { e ->
                RemoteShareEntry(
                    name = e.filename,
                    fullPath = joinUnix(dir, e.filename),
                    isDirectory = e.attrs.isDir,
                    size = if (e.attrs.isDir) -1L else e.attrs.size,
                    lastModified = e.attrs.mTime.toLong() * 1000L
                )
            }
        }

    private fun downloadSftp(cfg: NetworkShareConfig, remotePath: String, destFile: File, pinStore: SshHostKeyStore?) =
        withSftp(cfg, pinStore) { sftp ->
            BufferedOutputStream(FileOutputStream(destFile)).use { out ->
                sftp.get(remotePath, out)
            }
        }

    private fun uploadSftp(cfg: NetworkShareConfig, localFile: File, remoteDir: String, pinStore: SshHostKeyStore?) =
        withSftp(cfg, pinStore) { sftp ->
            val dir = remoteDir.ifBlank { sftp.pwd() }
            BufferedInputStream(FileInputStream(localFile)).use { inp ->
                sftp.put(inp, joinUnix(dir, localFile.name))
            }
        }

    private fun deleteSftp(cfg: NetworkShareConfig, remotePath: String, isDir: Boolean, pinStore: SshHostKeyStore?) =
        withSftp(cfg, pinStore) { sftp ->
            if (isDir) sftp.rmdir(remotePath) else sftp.rm(remotePath)
        }

    // ---------------- SMB2/3 ----------------
    private fun <T> withSmbShare(cfg: NetworkShareConfig, block: (DiskShare) -> T): T {
        val client = SMBClient()
        try {
            val connection = client.connect(cfg.host, cfg.port)
            connection.use { conn ->
                val auth = if (cfg.anonymous || cfg.username.isBlank()) {
                    AuthenticationContext.anonymous()
                } else {
                    AuthenticationContext(cfg.username, cfg.password.toCharArray(), "")
                }
                val session = conn.authenticate(auth)
                session.use { sess ->
                    val shareName = cfg.shareName.trim().trim('/', '\\')
                    require(shareName.isNotEmpty()) { "Enter SMB Share name (e.g. Users, Movies, share)" }
                    val share = sess.connectShare(shareName) as? DiskShare
                        ?: error("Share '$shareName' is not a disk share")
                    share.use { return block(it) }
                }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    private fun listSmb(cfg: NetworkShareConfig, path: String): List<RemoteShareEntry> = withSmbShare(cfg) { share ->
        val cleanPath = path.trim('/', '\\').replace('/', '\\')
        share.list(cleanPath)
            .filter { it.fileName != "." && it.fileName != ".." }
            .map { info ->
                val isDir = (info.fileAttributes and 0x10L) != 0L
                RemoteShareEntry(
                    name = info.fileName,
                    fullPath = joinWin(cleanPath, info.fileName),
                    isDirectory = isDir,
                    size = if (isDir) -1L else info.endOfFile,
                    lastModified = info.lastWriteTime?.toEpochMillis() ?: 0L
                )
            }
    }

    private fun downloadSmb(cfg: NetworkShareConfig, remotePath: String, destFile: File) = withSmbShare(cfg) { share ->
        val clean = remotePath.trim('/', '\\').replace('/', '\\')
        share.openFile(
            clean,
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ),
            SMB2CreateDisposition.FILE_OPEN,
            null
        ).use { rf ->
            rf.inputStream.use { inp ->
                BufferedOutputStream(FileOutputStream(destFile)).use { out ->
                    inp.copyTo(out, 64 * 1024)
                }
            }
        }
    }

    private fun uploadSmb(cfg: NetworkShareConfig, localFile: File, remoteDir: String) = withSmbShare(cfg) { share ->
        val target = joinWin(remoteDir, localFile.name)
        share.openFile(
            target,
            EnumSet.of(AccessMask.GENERIC_WRITE, AccessMask.GENERIC_READ),
            null,
            EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ),
            SMB2CreateDisposition.FILE_OVERWRITE_IF,
            null
        ).use { rf ->
            rf.outputStream.use { out ->
                BufferedInputStream(FileInputStream(localFile)).use { inp ->
                    inp.copyTo(out, 64 * 1024)
                }
            }
        }
    }

    private fun deleteSmb(cfg: NetworkShareConfig, remotePath: String, isDir: Boolean) = withSmbShare(cfg) { share ->
        val clean = remotePath.trim('/', '\\').replace('/', '\\')
        if (isDir) share.rmdir(clean, false) else share.rm(clean)
    }

    private fun joinUnix(base: String, child: String): String {
        val b = base.trimEnd('/')
        val c = child.trimStart('/')
        return if (b.isEmpty()) "/$c" else "$b/$c"
    }

    private fun joinWin(base: String, child: String): String {
        val b = base.trim('/', '\\').replace('/', '\\')
        val c = child.trim('/', '\\').replace('/', '\\')
        return if (b.isEmpty()) c else "$b\\$c"
    }
}
