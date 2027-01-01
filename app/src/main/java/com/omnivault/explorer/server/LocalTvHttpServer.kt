package com.omnivault.explorer.server

import android.os.Build
import com.omnivault.explorer.BuildConfig
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.RemotePlayRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Hardened embedded HTTP/1.1 server supporting:
 * - Crash-safe HTTP 206 Partial Content streaming (large 4GB+ movies, suffix/open ranges, broken-pipe safe)
 * - DLNA streaming headers (transferMode.dlna.org, contentFeatures.dlna.org) for Smart TVs
 * - CORS headers for cross-device / browser playback
 * - Directory listing with hidden files toggle
 * - Safe canonical path traversal protection
 * - Peer discovery & info endpoint (/api/info)
 * - Direct Remote Play endpoint (/api/remote/play) for zero-touch playback on OmniVault TV/phone peers
 * - Live Phone <-> TV Link & Clipboard JSON API
 * - Optional 4-digit PIN authentication via session cookie
 * - Optional file upload from TV/PC browser
 */
class LocalTvHttpServer(
    private val port: Int,
    private val rootDir: File,
    private val linkStore: LinkBridgeStore,
    private val pinCode: String?,
    private val allowUpload: Boolean,
    private val onClientActivity: (String) -> Unit = {},
    private val onRemotePlayRequest: (RemotePlayRequest) -> Unit = {},
    private val onBytesServed: (Long) -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val validTokens = mutableSetOf<String>()
    private val canonicalRoot: String = try {
        rootDir.canonicalPath
    } catch (_: Throwable) {
        rootDir.absolutePath
    }
    private val deviceLabel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
    private val lastActivityAt = AtomicLong(0L)

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress("0.0.0.0", port))
        serverSocket = ss
        executor.execute {
            while (running.get()) {
                try {
                    val socket = ss.accept()
                    try {
                        executor.execute { handleClientSafely(socket) }
                    } catch (_: RejectedExecutionException) {
                        runCatching { socket.close() }
                    }
                } catch (_: Throwable) {
                    if (!running.get()) break
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        try {
            executor.shutdownNow()
        } catch (_: Throwable) {
        }
    }

    private fun reportActivity(message: String, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val prev = lastActivityAt.get()
        if (force || now - prev > 1200L) {
            if (lastActivityAt.compareAndSet(prev, now) || force) {
                try {
                    onClientActivity(message)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun handleClientSafely(socket: Socket) {
        try {
            handleClient(socket)
        } catch (_: SocketException) {
            // Normal when a TV or browser aborts/seeks a large video stream mid-chunk
        } catch (_: IOException) {
            // Normal broken pipe / client disconnect during streaming
        } catch (_: Throwable) {
            // Never allow any background socket error to crash the app
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.soTimeout = 45_000
                sock.tcpNoDelay = true
                sock.sendBufferSize = 256 * 1024
            }
            val input = BufferedInputStream(sock.getInputStream(), 16 * 1024)
            val output = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)

            val requestLine = readLineAscii(input) ?: return
            val parts = requestLine.trim().split(Regex("\\s+"))
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]

            val headers = mutableMapOf<String, String>()
            var headerCount = 0
            while (headerCount < 100) {
                val line = readLineAscii(input) ?: break
                if (line.isEmpty()) break
                headerCount++
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            if (method == "OPTIONS") {
                val sb = StringBuilder()
                sb.append("HTTP/1.1 204 No Content\r\n")
                sb.append("Access-Control-Allow-Origin: *\r\n")
                sb.append("Access-Control-Allow-Methods: GET, POST, DELETE, HEAD, OPTIONS\r\n")
                sb.append("Access-Control-Allow-Headers: Content-Type, Range, X-Filename\r\n")
                sb.append("Connection: close\r\n\r\n")
                output.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
                output.flush()
                return
            }

            val remoteIp = sock.inetAddress?.hostAddress ?: "client"
            val pathPart = fullTarget.substringBefore('?')
            val queryParams = parseQuery(fullTarget.substringAfter('?', ""))
            val contentLength = headers["content-length"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

            // Public discovery info endpoint so OmniVault peers can auto-detect this device
            if (pathPart == "/api/info" && (method == "GET" || method == "HEAD")) {
                val info = JSONObject().apply {
                    put("app", "OmniVaultExplorer")
                    put("version", BuildConfig.VERSION_NAME)
                    put("deviceName", deviceLabel)
                    put("port", port)
                    put("pinRequired", !pinCode.isNullOrBlank())
                    put("allowUpload", allowUpload)
                    put("supportsRemotePlay", true)
                    put("supportsBrowse", true)
                }
                sendJson(output, 200, info.toString())
                return
            }

            if (pathPart == "/api/auth" && method == "POST") {
                val body = readBodyBytes(input, contentLength.coerceAtMost(4096)).toString(StandardCharsets.UTF_8)
                val providedPin = try {
                    JSONObject(body).optString("pin", "")
                } catch (_: Throwable) {
                    ""
                }
                if (pinCode.isNullOrBlank() || providedPin == pinCode) {
                    val token = UUID.randomUUID().toString()
                    synchronized(validTokens) { validTokens.add(token) }
                    reportActivity("TV connected ($remoteIp)", force = true)
                    sendJson(
                        output, 200, """{"ok":true}""",
                        extraHeaders = mapOf("Set-Cookie" to "ov_token=$token; Path=/; HttpOnly; SameSite=Lax")
                    )
                } else {
                    sendJson(output, 401, """{"error":"Invalid PIN"}""")
                }
                return
            }

            val mirrorActive = com.omnivault.explorer.service.ScreenMirrorService.state.value.isMirroring
            val authorized = pathPart == "/api/cast-stage" ||
                pathPart == "/d" ||
                pathPart == "/d/" ||
                pathPart == "/d/file" ||
                pathPart == "/api/drop/receive" ||
                pathPart == "/api/speedtest" ||
                (mirrorActive && (pathPart == "/mirror" || pathPart == "/api/mirror" || pathPart == "/api/mirror/frame")) ||
                isAuthorized(headers, queryParams)
            if (!authorized) {
                if (pathPart.startsWith("/api/")) {
                    sendJson(output, 401, """{"error":"PIN required"}""")
                } else {
                    sendHtml(output, 200, TvWebUi.buildPinPage())
                }
                return
            }

            when {
                pathPart == "/mirror" && method == "GET" -> {
                    reportActivity("TV/Browser opened Live Screen Mirror ($remoteIp)", force = true)
                    val mirrorHtml = """<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>OmniVault Live Mirror</title>
<style>html,body{margin:0;padding:0;background:#05080f;color:#e2e8f0;font-family:system-ui,sans-serif;height:100%;display:flex;flex-direction:column}
header{display:flex;justify-content:space-between;align-items:center;padding:8px 14px;background:#0d1424;font-size:13px}
.live{color:#34d399;font-weight:700}.wrap{flex:1;display:flex;align-items:center;justify-content:center;overflow:hidden}
img{max-width:100%;max-height:100%;object-fit:contain}button{background:#1e293b;color:#38bdf8;border:1px solid #38bdf8;border-radius:8px;padding:6px 12px;cursor:pointer}</style></head>
<body><header><span><span class='live'>● LIVE</span> OmniVault Screen Mirror — <b>$deviceLabel</b> (No Dev Mode)</span>
<span><button onclick="document.documentElement.requestFullscreen && document.documentElement.requestFullscreen()">Fullscreen</button> <button onclick="location.reload()">Refresh</button></span></header>
<div class='wrap'><img id='scr' src='/api/mirror' alt='Waiting for phone screen frame...'></div>
<script>const img=document.getElementById('scr');img.onerror=()=>{setTimeout(()=>{img.src='/api/mirror/frame?t='+Date.now();},450);};</script></body></html>"""
                    sendHtml(output, 200, mirrorHtml)
                }

                pathPart == "/api/mirror/frame" && method == "GET" -> {
                    val frame = com.omnivault.explorer.service.ScreenMirrorService.latestJpegFrame
                    if (frame == null) {
                        sendText(output, 503, "No mirror frame yet")
                    } else {
                        val hdr = "HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nCache-Control: no-store\r\nContent-Length: ${frame.size}\r\nConnection: close\r\n\r\n"
                        output.write(hdr.toByteArray(Charsets.US_ASCII))
                        output.write(frame)
                        output.flush()
                    }
                }

                pathPart == "/api/mirror" && method == "GET" -> {
                    if (!com.omnivault.explorer.service.ScreenMirrorService.state.value.isMirroring) {
                        sendText(output, 503, "Screen mirror is stopped on phone")
                        return
                    }
                    val boundary = "omnivaultframe"
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=$boundary\r\nCache-Control: no-store, no-cache\r\nPragma: no-cache\r\nConnection: close\r\n\r\n"
                    output.write(hdr.toByteArray(Charsets.US_ASCII))
                    output.flush()
                    var lastSeq = -1L
                    var idleTicks = 0
                    while (com.omnivault.explorer.service.ScreenMirrorService.state.value.isMirroring && idleTicks < 200) {
                        val seq = com.omnivault.explorer.service.ScreenMirrorService.frameSeq
                        val frame = com.omnivault.explorer.service.ScreenMirrorService.latestJpegFrame
                        if (frame != null && seq != lastSeq) {
                            lastSeq = seq
                            idleTicks = 0
                            try {
                                output.write(com.omnivault.explorer.service.ScreenMirrorService.buildMjpegChunk(boundary, frame))
                                output.flush()
                            } catch (_: Throwable) {
                                break
                            }
                        } else {
                            idleTicks++
                            try { Thread.sleep(60L) } catch (_: Throwable) { break }
                        }
                    }
                }

                (pathPart == "/d" || pathPart == "/d/") && method == "GET" -> {
                    reportActivity("TV/Browser opened Drop Shelf /d ($remoteIp)", force = true)
                    val staged = com.omnivault.explorer.network.LanDropManager.stagedDownloads.value
                    val itemsHtml = if (staged.isEmpty()) {
                        "<p style='color:#94a3b8;font-size:17px'>No files staged right now. On your phone, open OmniVault → tap any file → <b>Send via OmniDrop</b> → <b>Host TV Link (/d)</b>.</p>"
                    } else {
                        staged.joinToString("\n") { s ->
                            val safe = s.file.name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                            val sz = FileUtils.formatBytes(s.file.length())
                            "<a class='btn' href='/d/file?id=${s.id}' download><span>⬇ $safe</span><span class='sz'>$sz</span></a>"
                        }
                    }
                    val html = """<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>OmniDrop Transfer</title>
<style>body{font-family:system-ui,sans-serif;background:#070d1a;color:#f1f5f9;padding:24px;max-width:780px;margin:0 auto}
h1{color:#38bdf8;margin:0 0 6px}p.sub{color:#94a3b8;margin:0 0 18px;font-size:15px}
.btn{display:flex;justify-content:space-between;align-items:center;gap:12px;background:#111c33;border:2px solid #38bdf8;border-radius:14px;padding:16px 18px;margin:10px 0;color:#fff;text-decoration:none;font-size:18px;font-weight:700;word-break:break-word}
.btn:focus,.btn:hover{background:#0ea5e9;color:#051324}.sz{font-size:14px;opacity:.9;white-space:nowrap}
.card{background:#111c33;border:1px solid #243658;border-radius:14px;padding:16px;margin-top:20px}
.upbtn{background:#34d399;color:#052018;border:none;border-radius:10px;padding:10px 18px;font-weight:700;font-size:15px;cursor:pointer}
.foot{margin-top:22px;font-size:14px;color:#64748b}a.home{color:#38bdf8}</style></head>
<body><h1>⚡ OmniDrop Quick Transfer</h1><p class='sub'>From <b>$deviceLabel</b> — tap any file below with your TV remote or browser to download directly:</p>
$itemsHtml
<div class='card'><h3 style='margin:0 0 8px;color:#34d399'>Send a File Back to Phone</h3>
<input id='f' type='file' style='color:#f1f5f9;margin-bottom:10px;max-width:100%'><br>
<button class='upbtn' onclick='up()'>Upload to Phone</button>
<p id='st' style='font-size:13px;color:#94a3b8;margin:8px 0 0'></p></div>
<p class='foot'><a class='home' href='/'>Open Full TV File Explorer</a> • <a class='home' href='/d'>Refresh</a></p>
<script>async function up(){const f=document.getElementById('f').files[0];const st=document.getElementById('st');if(!f){st.textContent='Pick a file first';return;}st.textContent='Uploading '+f.name+'...';const r=await fetch('/api/drop/receive',{method:'POST',headers:{'X-Filename':encodeURIComponent(f.name),'X-Sender':'TV-Browser'},body:f});st.textContent=r.ok?'✓ Sent to phone Download/OmniVault_Drop/':'Failed: HTTP '+r.status;}</script>
</body></html>"""
                    sendHtml(output, 200, html)
                }

                pathPart == "/d/file" && (method == "GET" || method == "HEAD") -> {
                    val id = queryParams["id"] ?: ""
                    val target = com.omnivault.explorer.network.LanDropManager.resolveStagedDownload(id)
                    if (target == null) {
                        sendText(output, 404, "Staged download not found or removed on phone.")
                        return
                    }
                    reportActivity("TV/Browser downloading ${target.name} ($remoteIp)", force = true)
                    serveFileWithRange(output, target, headers["range"], download = true, headOnly = method == "HEAD")
                }

                pathPart == "/api/speedtest" && method == "GET" -> {
                    val mb = (queryParams["mb"]?.toIntOrNull() ?: 4).coerceIn(1, 16)
                    val total = mb * 1024L * 1024L
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: $total\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
                    output.write(hdr.toByteArray(StandardCharsets.US_ASCII))
                    val chunk = ByteArray(64 * 1024)
                    var left = total
                    while (left > 0 && running.get()) {
                        val n = minOf(chunk.size.toLong(), left).toInt()
                        output.write(chunk, 0, n)
                        left -= n
                    }
                    output.flush()
                }

                pathPart == "/" && method == "GET" -> {
                    reportActivity("TV/Browser opened dashboard ($remoteIp)", force = true)
                    sendHtml(output, 200, TvWebUi.buildMainPage(deviceLabel, allowUpload))
                }

                pathPart == "/api/links" && method == "GET" -> {
                    sendJson(output, 200, linkStore.toJsonArray().toString())
                }

                pathPart == "/api/links" && method == "POST" -> {
                    val body = readBodyBytes(input, contentLength.coerceAtMost(64 * 1024)).toString(StandardCharsets.UTF_8)
                    val obj = try {
                        JSONObject(body)
                    } catch (_: Throwable) {
                        sendJson(output, 400, """{"error":"Invalid JSON"}""")
                        return
                    }
                    val content = obj.optString("content", "")
                    val sender = obj.optString("sender", "TV")
                    val created = linkStore.addItem(content, sender)
                    if (created != null) {
                        reportActivity("Link received from $sender ($remoteIp)", force = true)
                        sendJson(output, 200, JSONObject().put("ok", true).put("id", created.id).toString())
                    } else {
                        sendJson(output, 400, """{"error":"Empty content"}""")
                    }
                }

                pathPart == "/api/links" && method == "DELETE" -> {
                    val id = queryParams["id"] ?: ""
                    if (id.isNotEmpty()) linkStore.removeItem(id)
                    sendJson(output, 200, """{"ok":true}""")
                }

                // Live auto-play push to any open TV browser tab
                pathPart == "/api/tv/now-playing" && method == "GET" -> {
                    val np = TvServerService.getBrowserPush()
                    if (np == null) {
                        sendJson(output, 200, """{"id":""}""")
                    } else {
                        sendJson(
                            output, 200,
                            JSONObject().apply {
                                put("id", np.id)
                                put("url", np.url)
                                put("title", np.title)
                                put("mimeType", np.mimeType)
                                put("timestamp", np.timestamp)
                            }.toString()
                        )
                    }
                }

                pathPart == "/api/tv/now-playing" && method == "DELETE" -> {
                    TvServerService.clearBrowserPush()
                    sendJson(output, 200, """{"ok":true}""")
                }

                pathPart == "/api/mkdir" && method == "POST" -> {
                    if (!allowUpload) {
                        sendJson(output, 403, """{"error":"Write disabled on phone"}""")
                        return
                    }
                    val body = readBodyBytes(input, contentLength.coerceAtMost(4096)).toString(StandardCharsets.UTF_8)
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    val rel = obj?.optString("path", "").orEmpty()
                    val folderName = obj?.optString("name", "").orEmpty().replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
                    val parent = resolveSafe(rel)
                    if (parent == null || folderName.isEmpty()) {
                        sendJson(output, 400, """{"error":"Invalid folder name"}""")
                        return
                    }
                    val ok = runCatching { File(parent, folderName).mkdirs() || File(parent, folderName).exists() }.getOrDefault(false)
                    sendJson(output, if (ok) 200 else 500, JSONObject().put("ok", ok).toString())
                }

                // OmniDrop cross-device LAN transfer receiver (saves to Download/OmniVault_Drop/)
                pathPart == "/api/drop/receive" && method == "POST" -> {
                    val rawName = headers["x-filename"]?.let { safeUrlDecode(it) } ?: "drop_${System.currentTimeMillis()}"
                    val sender = headers["x-sender"]?.let { safeUrlDecode(it) } ?: remoteIp
                    val safeName = File(rawName).name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "drop_${System.currentTimeMillis()}" }
                    val inbox = com.omnivault.explorer.network.LanDropManager.dropInboxDir()
                    var dst = File(inbox, safeName)
                    if (dst.exists()) {
                        val base = safeName.substringBeforeLast('.')
                        val ext = if (safeName.contains('.')) ".${safeName.substringAfterLast('.')}" else ""
                        dst = File(inbox, "${base}_${System.currentTimeMillis() % 10000}$ext")
                    }
                    try {
                        var total = 0L
                        FileOutputStream(dst).use { out ->
                            var remaining = contentLength
                            val buf = ByteArray(64 * 1024)
                            while (remaining > 0L) {
                                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                val n = input.read(buf, 0, toRead)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                remaining -= n
                                total += n
                            }
                        }
                        com.omnivault.explorer.network.LanDropManager.recordReceivedFile(dst.name, sender)
                        reportActivity("OmniDrop received ${dst.name} (${FileUtils.formatBytes(total)}) from $sender", force = true)
                        sendJson(output, 200, JSONObject().put("ok", true).put("name", dst.name).put("size", total).toString())
                    } catch (t: Throwable) {
                        sendJson(output, 500, JSONObject().put("error", t.message ?: "Drop write failed").toString())
                    }
                }

                pathPart == "/api/drop/inbox" && method == "GET" -> {
                    val inbox = com.omnivault.explorer.network.LanDropManager.dropInboxDir()
                    val arr = JSONArray()
                    inbox.listFiles()?.sortedByDescending { it.lastModified() }?.take(100)?.forEach { f ->
                        if (f.isFile) {
                            arr.put(JSONObject().put("name", f.name).put("size", f.length()).put("lastModified", f.lastModified()))
                        }
                    }
                    sendJson(output, 200, arr.toString())
                }

                // Direct zero-touch playback endpoint for OmniVault-to-OmniVault casting
                pathPart == "/api/remote/play" && method == "POST" -> {
                    val body = readBodyBytes(input, contentLength.coerceAtMost(64 * 1024)).toString(StandardCharsets.UTF_8)
                    val obj = try {
                        JSONObject(body)
                    } catch (_: Throwable) {
                        sendJson(output, 400, """{"error":"Invalid JSON"}""")
                        return
                    }
                    val url = obj.optString("url", "").trim()
                    if (url.isEmpty()) {
                        sendJson(output, 400, """{"error":"Missing url"}""")
                        return
                    }
                    val title = obj.optString("title", "Streamed Media")
                    val mime = obj.optString("mimeType", FileUtils.getMimeType(title))
                    val sender = obj.optString("sender", remoteIp)
                    val req = RemotePlayRequest(
                        id = UUID.randomUUID().toString(),
                        url = url,
                        title = title,
                        mimeType = mime,
                        sender = sender,
                        timestamp = System.currentTimeMillis()
                    )
                    reportActivity("Direct cast received from $sender: $title", force = true)
                    onRemotePlayRequest(req)
                    sendJson(output, 200, JSONObject().put("ok", true).put("id", req.id).toString())
                }

                pathPart == "/api/list" && method == "GET" -> {
                    val rel = queryParams["path"] ?: ""
                    val showHidden = queryParams["hidden"] == "1"
                    val target = resolveSafe(rel)
                    if (target == null || !target.exists() || !target.isDirectory) {
                        sendJson(output, 404, """{"error":"Directory not found"}""")
                        return
                    }
                    val list = target.listFiles()?.mapNotNull { f ->
                        val hidden = f.name.startsWith(".") || f.isHidden
                        if (!showHidden && hidden) return@mapNotNull null
                        val childRel = try {
                            f.canonicalPath.removePrefix(canonicalRoot).trimStart('/')
                        } catch (_: Throwable) {
                            f.absolutePath.removePrefix(canonicalRoot).trimStart('/')
                        }
                        JSONObject().apply {
                            put("name", f.name)
                            put("relPath", childRel)
                            put("isDir", f.isDirectory)
                            put("size", if (f.isFile) f.length() else -1L)
                            put("isHidden", hidden)
                            put("lastModified", f.lastModified())
                        }
                    }?.sortedWith(
                        compareBy<JSONObject>({ !it.getBoolean("isDir") }, { it.getString("name").lowercase() })
                    ) ?: emptyList()
                    val arr = JSONArray()
                    list.forEach { arr.put(it) }
                    sendJson(output, 200, arr.toString())
                }

                pathPart == "/api/cast-stage" && (method == "GET" || method == "HEAD") -> {
                    val token = queryParams["token"] ?: ""
                    val target = TvServerService.resolveStagedFile(token)
                    if (target == null || !target.exists() || !target.isFile) {
                        sendText(output, 404, "Staged cast file not found")
                        return
                    }
                    reportActivity("Casting ${target.name} to $remoteIp")
                    serveFileWithRange(output, target, headers["range"], download = false, headOnly = method == "HEAD")
                }

                pathPart == "/api/file" && (method == "GET" || method == "HEAD") -> {
                    val rel = queryParams["path"] ?: ""
                    val download = queryParams["download"] == "1"
                    val target = resolveSafe(rel)
                    if (target == null || !target.exists() || !target.isFile) {
                        sendText(output, 404, "File not found")
                        return
                    }
                    reportActivity("Streaming ${target.name} to $remoteIp")
                    serveFileWithRange(output, target, headers["range"], download, headOnly = method == "HEAD")
                }

                pathPart == "/api/upload" && method == "POST" -> {
                    if (!allowUpload) {
                        sendJson(output, 403, """{"error":"Uploads disabled on phone"}""")
                        return
                    }
                    val rel = queryParams["path"] ?: ""
                    val dir = resolveSafe(rel)
                    if (dir == null || !dir.exists() || !dir.isDirectory) {
                        sendJson(output, 400, """{"error":"Invalid destination"}""")
                        return
                    }
                    val rawName = headers["x-filename"]?.let {
                        safeUrlDecode(it)
                    } ?: "upload_${System.currentTimeMillis()}"
                    val safeName = File(rawName).name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    val dst = File(dir, safeName)
                    try {
                        FileOutputStream(dst).use { out ->
                            var remaining = contentLength
                            val buf = ByteArray(64 * 1024)
                            while (remaining > 0) {
                                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                val n = input.read(buf, 0, toRead)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                remaining -= n
                            }
                        }
                        reportActivity("Uploaded ${dst.name} from $remoteIp", force = true)
                        sendJson(output, 200, JSONObject().put("ok", true).put("name", dst.name).toString())
                    } catch (t: Throwable) {
                        sendJson(output, 500, JSONObject().put("error", t.message ?: "Write error").toString())
                    }
                }

                else -> sendText(output, 404, "Not found")
            }
        }
    }

    private fun isAuthorized(headers: Map<String, String>, queryParams: Map<String, String>): Boolean {
        if (pinCode.isNullOrBlank()) return true
        // Allow TV/DLNA devices fetching a direct stream URL when matching ?pin= or cookie token
        val queryPin = queryParams["pin"]
        if (queryPin != null && queryPin == pinCode) return true
        val cookie = headers["cookie"] ?: return false
        val token = cookie.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("ov_token=") }
            ?.removePrefix("ov_token=")
            ?: return false
        return synchronized(validTokens) { token in validTokens }
    }

    private fun resolveSafe(relPath: String): File? {
        return try {
            val cleaned = relPath.trimStart('/')
            val candidate = if (cleaned.isEmpty()) rootDir else File(rootDir, cleaned)
            val canonical = candidate.canonicalPath
            if (canonical == canonicalRoot || canonical.startsWith("$canonicalRoot/")) {
                candidate
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun serveFileWithRange(
        output: BufferedOutputStream,
        file: File,
        rangeHeader: String?,
        download: Boolean,
        headOnly: Boolean
    ) {
        val totalLen = file.length().coerceAtLeast(0L)
        val mime = FileUtils.getMimeType(file.name)
        val safeFileName = file.name.replace("\"", "").replace("\r", "").replace("\n", "")
        val disp = if (download) "attachment; filename=\"$safeFileName\"" else "inline"

        var start = 0L
        var end = (totalLen - 1L).coerceAtLeast(0L)
        var isPartial = false

        if (totalLen > 0L && rangeHeader != null && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
            val spec = rangeHeader.substringAfter("=").substringBefore(",").trim()
            val dashIdx = spec.indexOf('-')
            if (dashIdx >= 0) {
                val startStr = spec.substring(0, dashIdx).trim()
                val endStr = spec.substring(dashIdx + 1).trim()
                val s = startStr.toLongOrNull()
                val e = endStr.toLongOrNull()
                when {
                    s == null && e != null && e > 0L -> {
                        // Suffix byte range: bytes=-500
                        val suffixLen = e.coerceAtMost(totalLen)
                        start = totalLen - suffixLen
                        end = totalLen - 1L
                        isPartial = true
                    }
                    s != null && s in 0L until totalLen -> {
                        start = s
                        end = if (e != null && e in start until totalLen) e else totalLen - 1L
                        isPartial = true
                    }
                    s != null && s >= totalLen -> {
                        val sb = StringBuilder()
                        sb.append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                        sb.append("Content-Range: bytes */$totalLen\r\n")
                        sb.append("Access-Control-Allow-Origin: *\r\n")
                        sb.append("Connection: close\r\n\r\n")
                        output.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
                        output.flush()
                        return
                    }
                }
            }
        }

        val length = if (totalLen == 0L) 0L else (end - start + 1L).coerceAtLeast(0L)
        val status = if (isPartial) "206 Partial Content" else "200 OK"
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $status\r\n")
        sb.append("Content-Type: $mime\r\n")
        sb.append("Content-Disposition: $disp\r\n")
        sb.append("Accept-Ranges: bytes\r\n")
        sb.append("Content-Length: $length\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")
        sb.append("transferMode.dlna.org: ${if (mime.startsWith("image/")) "Interactive" else "Streaming"}\r\n")
        sb.append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
        if (isPartial) {
            sb.append("Content-Range: bytes $start-$end/$totalLen\r\n")
        }
        sb.append("Connection: close\r\n\r\n")
        output.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
        output.flush()

        if (!headOnly && length > 0L) {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                val buf = ByteArray(64 * 1024)
                var remaining = length
                var batch = 0L
                while (remaining > 0L && running.get()) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val n = raf.read(buf, 0, toRead)
                    if (n <= 0) break
                    output.write(buf, 0, n)
                    remaining -= n
                    batch += n
                    if (batch >= 256 * 1024L) {
                        onBytesServed(batch)
                        batch = 0L
                    }
                }
                if (batch > 0L) onBytesServed(batch)
            }
            output.flush()
        }
    }

    private fun sendHtml(out: BufferedOutputStream, code: Int, html: String) {
        val bytes = html.toByteArray(StandardCharsets.UTF_8)
        writeResponse(out, code, "OK", "text/html; charset=utf-8", bytes)
    }

    private fun sendJson(
        out: BufferedOutputStream,
        code: Int,
        json: String,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val bytes = json.toByteArray(StandardCharsets.UTF_8)
        writeResponse(out, code, statusText(code), "application/json; charset=utf-8", bytes, extraHeaders)
    }

    private fun sendText(out: BufferedOutputStream, code: Int, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        writeResponse(out, code, statusText(code), "text/plain; charset=utf-8", bytes)
    }

    private fun writeResponse(
        out: BufferedOutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $code $reason\r\n")
        sb.append("Content-Type: $contentType\r\n")
        sb.append("Content-Length: ${body.size}\r\n")
        sb.append("Cache-Control: no-store\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")
        extraHeaders.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun readLineAscii(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var b = input.read()
        if (b == -1) return null
        while (b != -1) {
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
            if (baos.size() > 8192) break
            b = input.read()
        }
        return baos.toString(StandardCharsets.US_ASCII.name())
    }

    private fun readBodyBytes(input: BufferedInputStream, length: Long): ByteArray {
        if (length <= 0L) return ByteArray(0)
        val out = ByteArrayOutputStream(length.toInt().coerceAtMost(64 * 1024))
        val buf = ByteArray(4096)
        var rem = length
        while (rem > 0L) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
            if (n <= 0) break
            out.write(buf, 0, n)
            rem -= n
        }
        return out.toByteArray()
    }

    private fun safeUrlDecode(raw: String): String {
        return try {
            URLDecoder.decode(raw, "UTF-8")
        } catch (_: Throwable) {
            raw
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val k = safeUrlDecode(pair.substring(0, idx))
            val v = safeUrlDecode(pair.substring(idx + 1))
            k to v
        }.toMap()
    }

    private fun statusText(code: Int): String = when (code) {
        200 -> "OK"
        206 -> "Partial Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        416 -> "Range Not Satisfiable"
        else -> "Error"
    }
}
