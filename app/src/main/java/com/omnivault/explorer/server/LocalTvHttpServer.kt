package com.omnivault.explorer.server

import android.os.Build
import com.omnivault.explorer.core.FileUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight embedded HTTP/1.1 server supporting:
 * - HTTP 206 Partial Content streaming (smooth video/audio scrubbing on smart TVs)
 * - Directory listing with hidden files toggle
 * - Safe canonical path traversal protection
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
    private val onClientActivity: (String) -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val validTokens = mutableSetOf<String>()
    private val canonicalRoot: String = rootDir.canonicalPath
    private val deviceLabel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"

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
                    executor.execute { handleClient(socket) }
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
        executor.shutdownNow()
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 30_000
            val input = BufferedInputStream(sock.getInputStream())
            val output = BufferedOutputStream(sock.getOutputStream())

            val requestLine = readLineAscii(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLineAscii(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val remoteIp = sock.inetAddress?.hostAddress ?: "client"
            val pathPart = fullTarget.substringBefore('?')
            val queryParams = parseQuery(fullTarget.substringAfter('?', ""))
            val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L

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
                    onClientActivity("TV connected ($remoteIp)")
                    sendJson(
                        output, 200, """{"ok":true}""",
                        extraHeaders = mapOf("Set-Cookie" to "ov_token=$token; Path=/; HttpOnly; SameSite=Lax")
                    )
                } else {
                    sendJson(output, 401, """{"error":"Invalid PIN"}""")
                }
                return
            }

            val authorized = isAuthorized(headers)
            if (!authorized) {
                if (pathPart.startsWith("/api/")) {
                    sendJson(output, 401, """{"error":"PIN required"}""")
                } else {
                    sendHtml(output, 200, TvWebUi.buildPinPage())
                }
                return
            }

            when {
                pathPart == "/" && method == "GET" -> {
                    onClientActivity("TV opened dashboard ($remoteIp)")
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
                        onClientActivity("Link received from $sender ($remoteIp)")
                        sendJson(output, 200, """{"ok":true,"id":"${created.id}"}""")
                    } else {
                        sendJson(output, 400, """{"error":"Empty content"}""")
                    }
                }

                pathPart == "/api/links" && method == "DELETE" -> {
                    val id = queryParams["id"] ?: ""
                    if (id.isNotEmpty()) linkStore.removeItem(id)
                    sendJson(output, 200, """{"ok":true}""")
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
                        val childRel = f.canonicalPath.removePrefix(canonicalRoot).trimStart('/')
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

                pathPart == "/api/file" && (method == "GET" || method == "HEAD") -> {
                    val rel = queryParams["path"] ?: ""
                    val download = queryParams["download"] == "1"
                    val target = resolveSafe(rel)
                    if (target == null || !target.exists() || !target.isFile) {
                        sendText(output, 404, "File not found")
                        return
                    }
                    onClientActivity("Streaming ${target.name} to $remoteIp")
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
                        URLDecoder.decode(it, "UTF-8")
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
                        onClientActivity("Uploaded ${dst.name} from $remoteIp")
                        sendJson(output, 200, """{"ok":true,"name":"${dst.name}"}""")
                    } catch (t: Throwable) {
                        sendJson(output, 500, """{"error":"${t.message ?: "Write error"}"}""")
                    }
                }

                else -> sendText(output, 404, "Not found")
            }
        }
    }

    private fun isAuthorized(headers: Map<String, String>): Boolean {
        if (pinCode.isNullOrBlank()) return true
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
        val totalLen = file.length()
        val mime = FileUtils.getMimeType(file.name)
        val disp = if (download) "attachment; filename=\"${file.name.replace("\"", "")}\"" else "inline"

        var start = 0L
        var end = totalLen - 1
        var isPartial = false

        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(",")
            val rangeParts = spec.split("-")
            val s = rangeParts.getOrNull(0)?.toLongOrNull()
            val e = rangeParts.getOrNull(1)?.toLongOrNull()
            if (s != null && s in 0 until totalLen) {
                start = s
                end = if (e != null && e in start until totalLen) e else totalLen - 1
                isPartial = true
            }
        }

        val length = (end - start + 1).coerceAtLeast(0L)
        val status = if (isPartial) "206 Partial Content" else "200 OK"
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $status\r\n")
        sb.append("Content-Type: $mime\r\n")
        sb.append("Content-Disposition: $disp\r\n")
        sb.append("Accept-Ranges: bytes\r\n")
        sb.append("Content-Length: $length\r\n")
        if (isPartial) {
            sb.append("Content-Range: bytes $start-$end/$totalLen\r\n")
        }
        sb.append("Connection: close\r\n\r\n")
        output.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))

        if (!headOnly && length > 0) {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                val buf = ByteArray(64 * 1024)
                var remaining = length
                while (remaining > 0) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val n = raf.read(buf, 0, toRead)
                    if (n <= 0) break
                    output.write(buf, 0, n)
                    remaining -= n
                }
            }
        }
        output.flush()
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
        val out = ByteArrayOutputStream(length.toInt())
        val buf = ByteArray(4096)
        var rem = length
        while (rem > 0) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
            if (n <= 0) break
            out.write(buf, 0, n)
            rem -= n
        }
        return out.toByteArray()
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
            val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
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
        else -> "Error"
    }
}
