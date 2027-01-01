package com.omnivault.explorer.network.clients

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Full REST API clients (zero bloated SDK dependencies) for:
 * - Google Drive REST API v3
 * - Dropbox API v2
 * - Microsoft OneDrive Graph API v1.0
 */
class CloudStorageClient(private val store: CloudAccountStore) {

    suspend fun exchangeAuthCode(session: CloudOAuthSession, code: String): Result<CloudTokenResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = CloudOAuthEngine.buildCodeExchangeBody(session, code)
                val raw = postForm(CloudOAuthEngine.tokenEndpoint(session.provider), body)
                val token = CloudOAuthEngine.parseTokenJson(raw) ?: error("Invalid token response: ${raw.take(220)}")
                store.saveTokens(session.provider, token)
                token
            }
        }

    suspend fun ensureFreshToken(provider: CloudProviderType): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val acct = store.get(provider)
            require(acct.isConnected) { "Not signed in to ${provider.displayName}" }
            if (acct.accessToken.isNotBlank() && !acct.isExpired) return@runCatching acct.accessToken
            require(acct.refreshToken.isNotBlank() && acct.clientId.isNotBlank()) { "Session expired — please sign in again" }
            val raw = postForm(
                CloudOAuthEngine.tokenEndpoint(provider),
                CloudOAuthEngine.buildRefreshBody(acct.clientId, acct.refreshToken)
            )
            val refreshed = CloudOAuthEngine.parseTokenJson(raw) ?: error("Token refresh failed: ${raw.take(200)}")
            store.saveTokens(provider, refreshed)
            refreshed.accessToken
        }
    }

    suspend fun listFolder(provider: CloudProviderType, pathOrId: String): Result<List<CloudRemoteItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = ensureFreshToken(provider).getOrThrow()
                when (provider) {
                    CloudProviderType.GOOGLE_DRIVE -> listGoogleDrive(token, pathOrId.ifBlank { "root" })
                    CloudProviderType.DROPBOX -> listDropbox(token, pathOrId)
                    CloudProviderType.ONEDRIVE -> listOneDrive(token, pathOrId)
                    CloudProviderType.WEBDAV -> error("Use RemoteShareClient for WebDAV")
                }
            }
        }

    suspend fun downloadFile(provider: CloudProviderType, item: CloudRemoteItem, destFile: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = ensureFreshToken(provider).getOrThrow()
                destFile.parentFile?.mkdirs()
                val tmp = File(destFile.parentFile, "${destFile.name}.ovtmp")
                val conn = when (provider) {
                    CloudProviderType.GOOGLE_DRIVE ->
                        openConn("https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(item.id, "UTF-8")}?alt=media", "GET", token)
                    CloudProviderType.DROPBOX ->
                        openConn("https://content.dropboxapi.com/2/files/download", "POST", token).apply {
                            setRequestProperty("Dropbox-API-Arg", JSONObject().put("path", item.pathOrId).toString())
                        }
                    CloudProviderType.ONEDRIVE ->
                        openConn("https://graph.microsoft.com/v1.0/me/drive/items/${URLEncoder.encode(item.id, "UTF-8")}/content", "GET", token)
                    CloudProviderType.WEBDAV -> error("Use RemoteShareClient for WebDAV")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val err = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                    conn.disconnect()
                    error("Download failed (HTTP $code): ${err.take(180)}")
                }
                conn.inputStream.use { inp -> FileOutputStream(tmp).use { out -> inp.copyTo(out, 64 * 1024) } }
                conn.disconnect()
                if (destFile.exists()) destFile.delete()
                if (!tmp.renameTo(destFile)) { tmp.copyTo(destFile, overwrite = true); tmp.delete() }
                destFile
            }
        }

    suspend fun uploadFile(provider: CloudProviderType, parentPathOrId: String, localFile: File): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(localFile.isFile) { "Local file not found" }
                val token = ensureFreshToken(provider).getOrThrow()
                when (provider) {
                    CloudProviderType.GOOGLE_DRIVE -> uploadGoogleDrive(token, parentPathOrId.ifBlank { "root" }, localFile)
                    CloudProviderType.DROPBOX -> uploadDropbox(token, parentPathOrId, localFile)
                    CloudProviderType.ONEDRIVE -> uploadOneDrive(token, parentPathOrId, localFile)
                    CloudProviderType.WEBDAV -> error("Use RemoteShareClient for WebDAV")
                }
            }
        }

    suspend fun createFolder(provider: CloudProviderType, parentPathOrId: String, name: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanName = name.trim().replace("/", "_")
                require(cleanName.isNotBlank()) { "Folder name required" }
                val token = ensureFreshToken(provider).getOrThrow()
                when (provider) {
                    CloudProviderType.GOOGLE_DRIVE -> {
                        val meta = JSONObject()
                            .put("name", cleanName)
                            .put("mimeType", "application/vnd.google-apps.folder")
                            .put("parents", JSONArray().put(parentPathOrId.ifBlank { "root" }))
                        postJson("https://www.googleapis.com/drive/v3/files", token, meta.toString())
                        "Created $cleanName"
                    }
                    CloudProviderType.DROPBOX -> {
                        val target = "${parentPathOrId.trimEnd('/')}/$cleanName"
                        postJson("https://api.dropboxapi.com/2/files/create_folder_v2", token, JSONObject().put("path", target).toString())
                        "Created $cleanName"
                    }
                    CloudProviderType.ONEDRIVE -> {
                        val base = if (parentPathOrId.isBlank() || parentPathOrId == "root") {
                            "https://graph.microsoft.com/v1.0/me/drive/root/children"
                        } else {
                            "https://graph.microsoft.com/v1.0/me/drive/items/${URLEncoder.encode(parentPathOrId, "UTF-8")}/children"
                        }
                        val body = JSONObject().put("name", cleanName).put("folder", JSONObject()).toString()
                        postJson(base, token, body)
                        "Created $cleanName"
                    }
                    CloudProviderType.WEBDAV -> error("Use RemoteShareClient for WebDAV")
                }
            }
        }

    suspend fun deleteItem(provider: CloudProviderType, item: CloudRemoteItem): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = ensureFreshToken(provider).getOrThrow()
                when (provider) {
                    CloudProviderType.GOOGLE_DRIVE -> {
                        val conn = openConn("https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(item.id, "UTF-8")}", "DELETE", token)
                        val code = conn.responseCode
                        conn.disconnect()
                        check(code in 200..299) { "Delete failed (HTTP $code)" }
                    }
                    CloudProviderType.DROPBOX -> {
                        postJson("https://api.dropboxapi.com/2/files/delete_v2", token, JSONObject().put("path", item.pathOrId).toString())
                    }
                    CloudProviderType.ONEDRIVE -> {
                        val conn = openConn("https://graph.microsoft.com/v1.0/me/drive/items/${URLEncoder.encode(item.id, "UTF-8")}", "DELETE", token)
                        val code = conn.responseCode
                        conn.disconnect()
                        check(code in 200..299) { "Delete failed (HTTP $code)" }
                    }
                    CloudProviderType.WEBDAV -> error("Use RemoteShareClient for WebDAV")
                }
                "Deleted ${item.name}"
            }
        }

    private fun listGoogleDrive(token: String, parentId: String): List<CloudRemoteItem> {
        val q = URLEncoder.encode("'$parentId' in parents and trashed = false", "UTF-8")
        val fields = URLEncoder.encode("files(id,name,mimeType,size,modifiedTime)", "UTF-8")
        val raw = getText("https://www.googleapis.com/drive/v3/files?q=$q&pageSize=100&fields=$fields&orderBy=folder,name", token)
        val arr = JSONObject(raw).optJSONArray("files") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val mime = o.optString("mimeType", "")
            val id = o.optString("id", "")
            CloudRemoteItem(
                id = id,
                name = o.optString("name", "Untitled"),
                pathOrId = id,
                isDirectory = mime == "application/vnd.google-apps.folder",
                sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L,
                modifiedText = o.optString("modifiedTime", "")
            )
        }
    }

    private fun uploadGoogleDrive(token: String, parentId: String, localFile: File): String {
        val boundary = "----OmniVaultBoundary${System.currentTimeMillis()}"
        val meta = JSONObject()
            .put("name", localFile.name)
            .put("parents", JSONArray().put(parentId))
            .toString()
        val conn = openConn("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart", "POST", token)
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        conn.outputStream.use { out ->
            val head = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
                "--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n"
            out.write(head.toByteArray(Charsets.UTF_8))
            localFile.inputStream().use { it.copyTo(out, 64 * 1024) }
            out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
        }
        val code = conn.responseCode
        val err = if (code !in 200..299) conn.errorStream?.bufferedReader()?.readText().orEmpty() else ""
        conn.disconnect()
        check(code in 200..299) { "Drive upload failed (HTTP $code): ${err.take(180)}" }
        return "Uploaded ${localFile.name} to Google Drive"
    }

    private fun listDropbox(token: String, path: String): List<CloudRemoteItem> {
        val raw = postJson(
            "https://api.dropboxapi.com/2/files/list_folder",
            token,
            JSONObject().put("path", if (path == "root") "" else path).put("limit", 100).toString()
        )
        val arr = JSONObject(raw).optJSONArray("entries") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val tag = o.optString(".tag", "")
            val lower = o.optString("path_lower", o.optString("path_display", ""))
            CloudRemoteItem(
                id = o.optString("id", lower),
                name = o.optString("name", ""),
                pathOrId = lower,
                isDirectory = tag == "folder",
                sizeBytes = o.optLong("size", 0L),
                modifiedText = o.optString("client_modified", "")
            )
        }.sortedWith(compareByDescending<CloudRemoteItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun uploadDropbox(token: String, parentPath: String, localFile: File): String {
        val cleanParent = if (parentPath == "root") "" else parentPath.trimEnd('/')
        val remotePath = "$cleanParent/${localFile.name}"
        val conn = openConn("https://content.dropboxapi.com/2/files/upload", "POST", token)
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/octet-stream")
        conn.setRequestProperty(
            "Dropbox-API-Arg",
            JSONObject().put("path", remotePath).put("mode", "overwrite").put("autorename", true).toString()
        )
        conn.outputStream.use { out -> localFile.inputStream().use { it.copyTo(out, 64 * 1024) } }
        val code = conn.responseCode
        val err = if (code !in 200..299) conn.errorStream?.bufferedReader()?.readText().orEmpty() else ""
        conn.disconnect()
        check(code in 200..299) { "Dropbox upload failed (HTTP $code): ${err.take(180)}" }
        return "Uploaded ${localFile.name} to Dropbox"
    }

    private fun listOneDrive(token: String, parentId: String): List<CloudRemoteItem> {
        val url = if (parentId.isBlank() || parentId == "root") {
            "https://graph.microsoft.com/v1.0/me/drive/root/children?\$top=100"
        } else {
            "https://graph.microsoft.com/v1.0/me/drive/items/${URLEncoder.encode(parentId, "UTF-8")}/children?\$top=100"
        }
        val raw = getText(url, token)
        val arr = JSONObject(raw).optJSONArray("value") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id", "")
            CloudRemoteItem(
                id = id,
                name = o.optString("name", ""),
                pathOrId = id,
                isDirectory = o.has("folder"),
                sizeBytes = o.optLong("size", 0L),
                modifiedText = o.optString("lastModifiedDateTime", "")
            )
        }.sortedWith(compareByDescending<CloudRemoteItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun uploadOneDrive(token: String, parentId: String, localFile: File): String {
        val encodedName = URLEncoder.encode(localFile.name, "UTF-8").replace("+", "%20")
        val url = if (parentId.isBlank() || parentId == "root") {
            "https://graph.microsoft.com/v1.0/me/drive/root:/$encodedName:/content"
        } else {
            "https://graph.microsoft.com/v1.0/me/drive/items/${URLEncoder.encode(parentId, "UTF-8")}:/$encodedName:/content"
        }
        val conn = openConn(url, "PUT", token)
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/octet-stream")
        conn.outputStream.use { out -> localFile.inputStream().use { it.copyTo(out, 64 * 1024) } }
        val code = conn.responseCode
        val err = if (code !in 200..299) conn.errorStream?.bufferedReader()?.readText().orEmpty() else ""
        conn.disconnect()
        check(code in 200..299) { "OneDrive upload failed (HTTP $code): ${err.take(180)}" }
        return "Uploaded ${localFile.name} to OneDrive"
    }

    private fun openConn(url: String, method: String, bearer: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 25_000
            setRequestProperty("Authorization", "Bearer $bearer")
        }

    private fun getText(url: String, bearer: String): String {
        val conn = openConn(url, "GET", bearer)
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        check(code in 200..299) { "HTTP $code: ${body.take(200)}" }
        return body
    }

    private fun postJson(url: String, bearer: String, jsonBody: String): String {
        val conn = openConn(url, "POST", bearer)
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        check(code in 200..299) { "HTTP $code: ${body.take(200)}" }
        return body
    }

    private fun postForm(url: String, formBody: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        check(code in 200..299) { "OAuth HTTP $code: ${body.take(220)}" }
        return body
    }
}
