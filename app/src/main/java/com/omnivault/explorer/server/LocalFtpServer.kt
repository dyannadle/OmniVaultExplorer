package com.omnivault.explorer.server

import android.os.Environment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class FtpServerState(
    val isRunning: Boolean = false,
    val port: Int = 2121,
    val rootPath: String = "",
    val username: String = "anonymous",
    val allowWrite: Boolean = true,
    val status: String = "Stopped",
    val error: String? = null
)

/**
 * Lightweight pure-Kotlin embedded FTP server (default port 2121) so ANY TV file manager
 * (X-Plore, MiXplorer, Solid Explorer, FX), Windows Explorer, Kodi, or VLC can browse & download
 * files directly from this phone via ftp://<phone-ip>:2121.
 */
object LocalFtpServer {
    private val running = AtomicBoolean(false)
    private var controlSocket: ServerSocket? = null
    private var executor = Executors.newCachedThreadPool()

    private val _state = MutableStateFlow(FtpServerState())
    val state: StateFlow<FtpServerState> = _state.asStateFlow()

    fun start(
        port: Int = 2121,
        rootPath: String = Environment.getExternalStorageDirectory().absolutePath,
        user: String = "",
        pass: String = "",
        allowWrite: Boolean = true
    ) {
        stop()
        val rootDir = File(rootPath)
        val ss = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", port))
            }
        } catch (t: Throwable) {
            _state.value = FtpServerState(isRunning = false, port = port, error = "Port $port busy: ${t.message}")
            return
        }
        controlSocket = ss
        running.set(true)
        executor = Executors.newCachedThreadPool()
        _state.value = FtpServerState(
            isRunning = true,
            port = port,
            rootPath = rootDir.absolutePath,
            username = user.ifBlank { "anonymous" },
            allowWrite = allowWrite,
            status = "Listening on port $port"
        )
        executor.execute {
            while (running.get()) {
                try {
                    val client = ss.accept()
                    executor.execute { handleSession(client, rootDir, user.trim(), pass, allowWrite) }
                } catch (_: Throwable) {
                    if (!running.get()) break
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { controlSocket?.close() }
        controlSocket = null
        runCatching { executor.shutdownNow() }
        _state.value = _state.value.copy(isRunning = false, status = "Stopped")
    }

    private fun handleSession(sock: Socket, rootDir: File, reqUser: String, reqPass: String, allowWrite: Boolean) {
        val canonicalRoot = runCatching { rootDir.canonicalPath }.getOrDefault(rootDir.absolutePath)
        var cwd = "/"
        var pendingUser = ""
        var authenticated = reqUser.isBlank()
        var pasvServer: ServerSocket? = null

        fun send(writer: PrintWriter, line: String) {
            writer.print("$line\r\n")
            writer.flush()
        }

        fun resolve(arg: String?): File? {
            val raw = arg?.trim().orEmpty()
            val combined = when {
                raw.isEmpty() -> cwd
                raw.startsWith("/") -> raw
                else -> "${cwd.trimEnd('/')}/$raw"
            }
            val candidate = File(canonicalRoot, combined.trimStart('/'))
            val can = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
            return if (can == canonicalRoot || can.startsWith("$canonicalRoot/")) candidate else null
        }

        try {
            sock.use { s ->
                s.soTimeout = 120_000
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))
                val writer = PrintWriter(OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true)
                send(writer, "220 OmniVault Explorer FTP Server Ready")

                while (running.get()) {
                    val line = reader.readLine() ?: break
                    val cmd = line.substringBefore(' ').uppercase(Locale.ROOT)
                    val arg = line.substringAfter(' ', "").trim()

                    when (cmd) {
                        "USER" -> {
                            pendingUser = arg
                            send(writer, "331 Password required for $pendingUser")
                        }
                        "PASS" -> {
                            authenticated = reqUser.isBlank() || (pendingUser == reqUser && arg == reqPass)
                            if (authenticated) send(writer, "230 Logged in")
                            else send(writer, "530 Login incorrect")
                        }
                        "SYST" -> send(writer, "215 UNIX Type: L8")
                        "FEAT" -> {
                            send(writer, "211-Features:")
                            send(writer, " UTF8")
                            send(writer, " SIZE")
                            send(writer, " PASV")
                            send(writer, "211 End")
                        }
                        "OPTS" -> send(writer, "200 OK")
                        "NOOP" -> send(writer, "200 OK")
                        "TYPE" -> send(writer, "200 Type set to $arg")
                        "QUIT" -> {
                            send(writer, "221 Goodbye")
                            break
                        }
                        "PWD", "XPWD" -> send(writer, "257 \"$cwd\" is current directory")
                        "CWD", "XCWD" -> {
                            val target = resolve(arg)
                            if (target != null && target.isDirectory) {
                                val rel = runCatching { target.canonicalPath }.getOrDefault(target.absolutePath).removePrefix(canonicalRoot)
                                cwd = if (rel.isEmpty()) "/" else rel
                                send(writer, "250 Directory changed to $cwd")
                            } else {
                                send(writer, "550 Directory not found")
                            }
                        }
                        "CDUP", "XCUP" -> {
                            val up = cwd.trimEnd('/').substringBeforeLast('/', "")
                            cwd = if (up.isEmpty()) "/" else up
                            send(writer, "250 Directory changed to $cwd")
                        }
                        "SIZE" -> {
                            val f = resolve(arg)
                            if (f != null && f.isFile) send(writer, "213 ${f.length()}")
                            else send(writer, "550 File not found")
                        }
                        "PASV" -> {
                            runCatching { pasvServer?.close() }
                            val ds = ServerSocket(0)
                            ds.soTimeout = 15_000
                            pasvServer = ds
                            val ipParts = (s.localAddress.hostAddress ?: "127.0.0.1").split('.')
                            val p = ds.localPort
                            if (ipParts.size == 4) {
                                send(writer, "227 Entering Passive Mode (${ipParts[0]},${ipParts[1]},${ipParts[2]},${ipParts[3]},${p / 256},${p % 256})")
                            } else {
                                send(writer, "227 Entering Passive Mode (127,0,0,1,${p / 256},${p % 256})")
                            }
                        }
                        "LIST", "NLST" -> {
                            if (!authenticated) { send(writer, "530 Not logged in"); continue }
                            val ds = pasvServer
                            if (ds == null) { send(writer, "425 Use PASV first"); continue }
                            val dir = resolve(if (arg.startsWith("-")) "" else arg) ?: resolve("")
                            send(writer, "150 Opening data connection")
                            try {
                                ds.accept().use { data ->
                                    val dw = PrintWriter(OutputStreamWriter(data.getOutputStream(), StandardCharsets.UTF_8), false)
                                    val df = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                                    dir?.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))?.forEach { f ->
                                        if (cmd == "NLST") {
                                            dw.print("${f.name}\r\n")
                                        } else {
                                            val perms = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
                                            val sz = if (f.isDirectory) 0L else f.length()
                                            dw.print("$perms 1 owner group $sz ${df.format(Date(f.lastModified()))} ${f.name}\r\n")
                                        }
                                    }
                                    dw.flush()
                                }
                                send(writer, "226 Transfer complete")
                            } catch (t: Throwable) {
                                send(writer, "426 Transfer failed: ${t.message}")
                            } finally {
                                runCatching { ds.close() }
                                pasvServer = null
                            }
                        }
                        "RETR" -> {
                            if (!authenticated) { send(writer, "530 Not logged in"); continue }
                            val ds = pasvServer
                            if (ds == null) { send(writer, "425 Use PASV first"); continue }
                            val f = resolve(arg)
                            if (f == null || !f.isFile) { send(writer, "550 File not found"); continue }
                            send(writer, "150 Opening BINARY mode data connection for ${f.name}")
                            try {
                                ds.accept().use { data ->
                                    BufferedInputStream(FileInputStream(f), 64 * 1024).use { inp ->
                                        BufferedOutputStream(data.getOutputStream(), 64 * 1024).use { out ->
                                            inp.copyTo(out, 64 * 1024)
                                            out.flush()
                                        }
                                    }
                                }
                                _state.value = _state.value.copy(status = "Sent ${f.name}")
                                send(writer, "226 Transfer complete")
                            } catch (t: Throwable) {
                                send(writer, "426 Transfer aborted: ${t.message}")
                            } finally {
                                runCatching { ds.close() }
                                pasvServer = null
                            }
                        }
                        "STOR" -> {
                            if (!authenticated) { send(writer, "530 Not logged in"); continue }
                            if (!allowWrite) { send(writer, "550 Write disabled"); continue }
                            val ds = pasvServer
                            if (ds == null) { send(writer, "425 Use PASV first"); continue }
                            val f = resolve(arg)
                            if (f == null) { send(writer, "550 Invalid path"); continue }
                            send(writer, "150 Opening BINARY mode data connection for ${f.name}")
                            try {
                                f.parentFile?.mkdirs()
                                ds.accept().use { data ->
                                    BufferedInputStream(data.getInputStream(), 64 * 1024).use { inp ->
                                        BufferedOutputStream(FileOutputStream(f), 64 * 1024).use { out ->
                                            inp.copyTo(out, 64 * 1024)
                                            out.flush()
                                        }
                                    }
                                }
                                _state.value = _state.value.copy(status = "Received ${f.name}")
                                send(writer, "226 Transfer complete")
                            } catch (t: Throwable) {
                                send(writer, "426 Upload failed: ${t.message}")
                            } finally {
                                runCatching { ds.close() }
                                pasvServer = null
                            }
                        }
                        "MKD", "XMKD" -> {
                            if (!allowWrite) { send(writer, "550 Write disabled"); continue }
                            val f = resolve(arg)
                            if (f != null && (f.mkdirs() || f.exists())) send(writer, "257 \"$arg\" created")
                            else send(writer, "550 Could not create directory")
                        }
                        "DELE" -> {
                            if (!allowWrite) { send(writer, "550 Write disabled"); continue }
                            val f = resolve(arg)
                            if (f != null && f.isFile && f.delete()) send(writer, "250 Deleted")
                            else send(writer, "550 Delete failed")
                        }
                        "RMD", "XRMD" -> {
                            if (!allowWrite) { send(writer, "550 Write disabled"); continue }
                            val f = resolve(arg)
                            if (f != null && f.isDirectory && f.delete()) send(writer, "250 Removed")
                            else send(writer, "550 Remove failed")
                        }
                        else -> send(writer, "502 Command not implemented")
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { pasvServer?.close() }
        }
    }
}
