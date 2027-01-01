package com.omnivault.explorer.network.clients

import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class CloudOAuthSession(
    val provider: CloudProviderType,
    val clientId: String,
    val redirectUri: String,
    val codeVerifier: String,
    val state: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class CloudTokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSec: Long
)

data class CloudRemoteItem(
    val id: String,
    val name: String,
    val pathOrId: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedText: String = ""
)

/**
 * Pure-Kotlin RFC 7636 OAuth 2.0 PKCE engine & URL builder for
 * Google Drive, Dropbox, and Microsoft OneDrive (zero Android deps, JVM-testable).
 */
object CloudOAuthEngine {

    const val DEFAULT_REDIRECT_URI = "omnivault://oauth/callback"

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return base64UrlNoPad(bytes)
    }

    fun generateCodeChallengeS256(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64UrlNoPad(digest)
    }

    fun generateState(): String {
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        return base64UrlNoPad(bytes)
    }

    fun buildAuthorizationUrl(session: CloudOAuthSession): String {
        val challenge = generateCodeChallengeS256(session.codeVerifier)
        val cid = enc(session.clientId.trim())
        val red = enc(session.redirectUri.trim())
        val st = enc(session.state)
        val ch = enc(challenge)
        return when (session.provider) {
            CloudProviderType.GOOGLE_DRIVE ->
                "https://accounts.google.com/o/oauth2/v2/auth" +
                    "?client_id=$cid&redirect_uri=$red&response_type=code" +
                    "&scope=${enc("https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/drive.metadata.readonly")}" +
                    "&access_type=offline&prompt=consent" +
                    "&code_challenge=$ch&code_challenge_method=S256&state=$st"

            CloudProviderType.DROPBOX ->
                "https://www.dropbox.com/oauth2/authorize" +
                    "?client_id=$cid&redirect_uri=$red&response_type=code" +
                    "&token_access_type=offline" +
                    "&code_challenge=$ch&code_challenge_method=S256&state=$st"

            CloudProviderType.ONEDRIVE ->
                "https://login.microsoftonline.com/common/oauth2/v2.0/authorize" +
                    "?client_id=$cid&redirect_uri=$red&response_type=code" +
                    "&scope=${enc("offline_access Files.ReadWrite.All")}" +
                    "&code_challenge=$ch&code_challenge_method=S256&state=$st"

            CloudProviderType.WEBDAV -> error("WebDAV uses URL + Basic Auth, not OAuth")
        }
    }

    fun tokenEndpoint(provider: CloudProviderType): String = when (provider) {
        CloudProviderType.GOOGLE_DRIVE -> "https://oauth2.googleapis.com/token"
        CloudProviderType.DROPBOX -> "https://api.dropboxapi.com/oauth2/token"
        CloudProviderType.ONEDRIVE -> "https://login.microsoftonline.com/common/oauth2/v2.0/token"
        CloudProviderType.WEBDAV -> error("WebDAV does not use OAuth tokens")
    }

    fun buildCodeExchangeBody(session: CloudOAuthSession, code: String): String =
        "grant_type=authorization_code" +
            "&code=${enc(code.trim())}" +
            "&client_id=${enc(session.clientId.trim())}" +
            "&redirect_uri=${enc(session.redirectUri.trim())}" +
            "&code_verifier=${enc(session.codeVerifier)}"

    fun buildRefreshBody(clientId: String, refreshToken: String): String =
        "grant_type=refresh_token" +
            "&client_id=${enc(clientId.trim())}" +
            "&refresh_token=${enc(refreshToken.trim())}"

    fun parseTokenJson(rawJson: String): CloudTokenResponse? {
        val access = extractJsonString(rawJson, "access_token") ?: return null
        val refresh = extractJsonString(rawJson, "refresh_token").orEmpty()
        val exp = Regex("\"expires_in\"\\s*:\\s*(\\d+)").find(rawJson)?.groupValues?.get(1)?.toLongOrNull() ?: 3600L
        return CloudTokenResponse(accessToken = access, refreshToken = refresh, expiresInSec = exp)
    }

    private fun extractJsonString(json: String, key: String): String? {
        val rx = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        val raw = rx.find(json)?.groupValues?.get(1) ?: return null
        return raw.replace("\\\"", "\"").replace("\\\\", "\\").replace("\\/", "/")
    }

    private fun base64UrlNoPad(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
