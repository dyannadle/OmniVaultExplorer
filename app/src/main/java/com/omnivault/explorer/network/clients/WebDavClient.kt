package com.omnivault.explorer.network.clients

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-Kotlin / JDK-standard WebDAV client supporting Nextcloud, ownCloud, Synology,
 * Apache mod_dav, and local WebDAV servers (PROPFIND Depth:1, GET, PUT, MKCOL, DELETE).
 * URL building and PROPFIND XML parsing have zero Android deps and are JVM unit-tested.
 */
object WebDavClient {

    fun buildUrl(cfg: NetworkShareConfig, remotePath: String): String {
        val scheme = if (cfg.useTls) "https" else "http"
        val cleanHost = cfg.host.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
        val hasExplicitPort = cleanHost.contains(':')
        val hostAuthority = if (hasExplicitPort) cleanHost else "$cleanHost:${cfg.port}"
        val base = listOf(cfg.shareName, remotePath)
            .joinToString("/") { it.trim('/') }
            .trim('/')
        val encodedPath = if (base.isEmpty()) "" else base.split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/") { encodeSegment(it) }
        return if (encodedPath.isEmpty()) "$scheme://$hostAuthority/" else "$scheme://$hostAuthority/$encodedPath"
    }

    private fun encodeSegment(seg: String): String =
        URLEncoder.encode(seg, "UTF-8").replace("+", "%20")

    fun list(cfg: NetworkShareConfig, path: String): List<RemoteShareEntry> {
        val urlStr = buildUrl(cfg, path).let { if (it.endsWith('/')) it else "$it/" }
        val conn = openConn(urlStr, "PROPFIND", cfg)
        conn.setRequestProperty("Depth", "1")
        conn.setRequestProperty("Content-Type", "application/xml; charset=utf-8")
        conn.doOutput = true
        val body = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:displayname/><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"""
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val respText = try {
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        } finally {
            conn.disconnect()
        }
        check(code in 200..299) { "WebDAV PROPFIND failed (HTTP $code)" }
        val requestedNorm = path.trim('/').lowercase(Locale.ROOT)
        return parsePropfindXml(respText, path, requestedNorm)
    }

    fun download(cfg: NetworkShareConfig, remotePath: String, destFile: File) {
        val conn = openConn(buildUrl(cfg, remotePath), "GET", cfg)
        try {
            val code = conn.responseCode
            check(code in 200..299) { "WebDAV download failed (HTTP $code)" }
            destFile.parentFile?.mkdirs()
            val tmp = File(destFile.parentFile, "${destFile.name}.ovtmp")
            conn.inputStream.use { inp ->
                BufferedOutputStream(FileOutputStream(tmp), 64 * 1024).use { out ->
                    inp.copyTo(out, 64 * 1024)
                }
            }
            if (destFile.exists()) destFile.delete()
            if (!tmp.renameTo(destFile)) {
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
        } finally {
            conn.disconnect()
        }
    }

    fun upload(cfg: NetworkShareConfig, localFile: File, remoteDir: String) {
        val targetPath = (remoteDir.trimEnd('/') + "/" + localFile.name).ifBlank { localFile.name }
        val conn = openConn(buildUrl(cfg, targetPath), "PUT", cfg)
        conn.doOutput = true
        conn.setFixedLengthStreamingMode(localFile.length())
        try {
            BufferedInputStream(FileInputStream(localFile), 64 * 1024).use { inp ->
                BufferedOutputStream(conn.outputStream, 64 * 1024).use { out ->
                    inp.copyTo(out, 64 * 1024)
                }
            }
            val code = conn.responseCode
            check(code in 200..299) { "WebDAV upload failed (HTTP $code)" }
        } finally {
            conn.disconnect()
        }
    }

    fun mkdir(cfg: NetworkShareConfig, parentPath: String, folderName: String) {
        val target = (parentPath.trimEnd('/') + "/" + folderName).trimStart('/')
        val conn = openConn(buildUrl(cfg, target), "MKCOL", cfg)
        try {
            val code = conn.responseCode
            check(code in 200..299) { "WebDAV mkdir failed (HTTP $code)" }
        } finally {
            conn.disconnect()
        }
    }

    fun delete(cfg: NetworkShareConfig, remotePath: String) {
        val conn = openConn(buildUrl(cfg, remotePath), "DELETE", cfg)
        try {
            val code = conn.responseCode
            check(code in 200..299 || code == 204) { "WebDAV delete failed (HTTP $code)" }
        } finally {
            conn.disconnect()
        }
    }

    private fun openConn(urlStr: String, method: String, cfg: NetworkShareConfig): HttpURLConnection {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
        }
        if (!cfg.anonymous && cfg.username.isNotBlank()) {
            val token = Base64.getEncoder()
                .encodeToString("${cfg.username}:${cfg.password}".toByteArray(Charsets.UTF_8))
            conn.setRequestProperty("Authorization", "Basic $token")
        }
        return conn
    }

    /**
     * Pure-Kotlin WebDAV PROPFIND XML response parser (namespace-agnostic: handles d:, D:, dav:, or default).
     */
    fun parsePropfindXml(xml: String, currentDir: String, skipSelfNorm: String = currentDir.trim('/').lowercase(Locale.ROOT)): List<RemoteShareEntry> {
        val results = mutableListOf<RemoteShareEntry>()
        val respRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?response\\b[^>]*>(.*?)</(?:[a-zA-Z0-9_-]+:)?response>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val hrefRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?href\\b[^>]*>(.*?)</(?:[a-zA-Z0-9_-]+:)?href>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val dispRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?displayname\\b[^>]*>(.*?)</(?:[a-zA-Z0-9_-]+:)?displayname>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val lenRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?getcontentlength\\b[^>]*>(\\d+)</(?:[a-zA-Z0-9_-]+:)?getcontentlength>", RegexOption.IGNORE_CASE)
        val modRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?getlastmodified\\b[^>]*>(.*?)</(?:[a-zA-Z0-9_-]+:)?getlastmodified>", RegexOption.IGNORE_CASE)
        val collRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?collection\\s*/?>", RegexOption.IGNORE_CASE)

        val normDir = currentDir.trim('/')
        val isFirstSkipped = mutableSetOf<String>()

        for (match in respRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val rawHref = hrefRegex.find(block)?.groupValues?.get(1)?.trim() ?: continue
            val decodedHref = runCatching {
                URLDecoder.decode(
                    rawHref.removePrefix("https://").removePrefix("http://").let {
                        if (rawHref.startsWith("http")) "/" + it.substringAfter('/', "") else rawHref
                    },
                    "UTF-8"
                )
            }.getOrDefault(rawHref)

            val hrefTrimmed = decodedHref.trim('/')
            // Skip self-collection entry matching requested path
            if (hrefTrimmed.lowercase(Locale.ROOT) == skipSelfNorm ||
                (normDir.isNotEmpty() && hrefTrimmed.lowercase(Locale.ROOT).endsWith("/${normDir.lowercase(Locale.ROOT)}") && decodedHref.endsWith('/') && isFirstSkipped.isEmpty())
            ) {
                isFirstSkipped.add(hrefTrimmed)
                continue
            }

            val isDir = collRegex.containsMatchIn(block) || decodedHref.endsWith('/')
            val nameFromHref = hrefTrimmed.substringAfterLast('/', hrefTrimmed)
            val dispName = dispRegex.find(block)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
            val finalName = unescapeXml(dispName ?: nameFromHref)
            if (finalName.isBlank()) continue

            val size = if (isDir) -1L else (lenRegex.find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L)
            val lastModStr = modRegex.find(block)?.groupValues?.get(1)?.trim()
            val lastMod = parseHttpDate(lastModStr)

            val fullPath = if (decodedHref.startsWith('/')) decodedHref.trimEnd('/') else "/${hrefTrimmed}"
            results.add(
                RemoteShareEntry(
                    name = finalName,
                    fullPath = fullPath.ifBlank { "/" },
                    isDirectory = isDir,
                    size = size,
                    lastModified = lastMod
                )
            )
        }
        return results
    }

    private fun unescapeXml(s: String): String =
        s.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")

    private fun parseHttpDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }
        return runCatching { fmt.parse(raw)?.time ?: 0L }.getOrDefault(0L)
    }
}
