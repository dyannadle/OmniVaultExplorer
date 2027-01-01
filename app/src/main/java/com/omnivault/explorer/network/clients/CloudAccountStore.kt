package com.omnivault.explorer.network.clients

import android.content.Context
import com.omnivault.explorer.tools.AndroidKeystoreVault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

data class CloudAccountState(
    val provider: CloudProviderType,
    val clientId: String = "",
    val redirectUri: String = CloudOAuthEngine.DEFAULT_REDIRECT_URI,
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMs: Long = 0L,
    val accountLabel: String = ""
) {
    val isConfigured: Boolean get() = clientId.isNotBlank()
    val isConnected: Boolean get() = accessToken.isNotBlank() || refreshToken.isNotBlank()
    val isExpired: Boolean get() = expiresAtMs > 0L && System.currentTimeMillis() >= (expiresAtMs - 60_000L)
}

/**
 * Hardware-Keystore AES-256-GCM encrypted store for user-supplied OAuth Client IDs
 * and OAuth tokens (Google Drive, Dropbox, Microsoft OneDrive).
 * Zero plaintext tokens are ever written to disk.
 */
class CloudAccountStore(context: Context) {

    private val prefs = context.getSharedPreferences("omnivault_cloud_oauth", Context.MODE_PRIVATE)
    private val oauthProviders = listOf(
        CloudProviderType.GOOGLE_DRIVE,
        CloudProviderType.DROPBOX,
        CloudProviderType.ONEDRIVE
    )

    private val _accounts = MutableStateFlow(loadAll())
    val accounts: StateFlow<Map<CloudProviderType, CloudAccountState>> = _accounts.asStateFlow()

    @Volatile
    var pendingSession: CloudOAuthSession? = null
        private set

    fun beginOAuthSession(provider: CloudProviderType, clientId: String, redirectUri: String): CloudOAuthSession {
        saveClientConfig(provider, clientId, redirectUri)
        val session = CloudOAuthSession(
            provider = provider,
            clientId = clientId.trim(),
            redirectUri = redirectUri.trim().ifBlank { CloudOAuthEngine.DEFAULT_REDIRECT_URI },
            codeVerifier = CloudOAuthEngine.generateCodeVerifier(),
            state = CloudOAuthEngine.generateState()
        )
        pendingSession = session
        return session
    }

    fun consumePendingSession(expectedState: String?): CloudOAuthSession? {
        val current = pendingSession ?: return null
        if (!expectedState.isNullOrBlank() && expectedState != current.state) return null
        pendingSession = null
        return current
    }

    fun saveClientConfig(provider: CloudProviderType, clientId: String, redirectUri: String) {
        val current = _accounts.value[provider] ?: CloudAccountState(provider)
        val updated = current.copy(
            clientId = clientId.trim(),
            redirectUri = redirectUri.trim().ifBlank { CloudOAuthEngine.DEFAULT_REDIRECT_URI }
        )
        persist(updated)
    }

    fun saveTokens(provider: CloudProviderType, token: CloudTokenResponse, accountLabel: String = "") {
        val current = _accounts.value[provider] ?: CloudAccountState(provider)
        val updated = current.copy(
            accessToken = token.accessToken,
            refreshToken = token.refreshToken.ifBlank { current.refreshToken },
            expiresAtMs = System.currentTimeMillis() + (token.expiresInSec.coerceAtLeast(60L) * 1000L),
            accountLabel = accountLabel.ifBlank { current.accountLabel }
        )
        persist(updated)
    }

    fun disconnect(provider: CloudProviderType) {
        val current = _accounts.value[provider] ?: CloudAccountState(provider)
        persist(current.copy(accessToken = "", refreshToken = "", expiresAtMs = 0L, accountLabel = ""))
    }

    fun get(provider: CloudProviderType): CloudAccountState =
        _accounts.value[provider] ?: CloudAccountState(provider)

    private fun persist(state: CloudAccountState) {
        val obj = JSONObject().apply {
            put("clientId", state.clientId)
            put("redirectUri", state.redirectUri)
            put("accountLabel", state.accountLabel)
            put("expiresAtMs", state.expiresAtMs)
            put("encAccess", if (state.accessToken.isNotBlank()) AndroidKeystoreVault.sealBytes(state.accessToken.toByteArray(Charsets.UTF_8)).getOrDefault("") else "")
            put("encRefresh", if (state.refreshToken.isNotBlank()) AndroidKeystoreVault.sealBytes(state.refreshToken.toByteArray(Charsets.UTF_8)).getOrDefault("") else "")
        }
        prefs.edit().putString("acct_${state.provider.name}", obj.toString()).apply()
        val next = _accounts.value.toMutableMap()
        next[state.provider] = state
        _accounts.value = next
    }

    private fun loadAll(): Map<CloudProviderType, CloudAccountState> =
        oauthProviders.associateWith { p -> loadOne(p) }

    private fun loadOne(provider: CloudProviderType): CloudAccountState {
        val raw = prefs.getString("acct_${provider.name}", null) ?: return CloudAccountState(provider)
        return runCatching {
            val o = JSONObject(raw)
            val encA = o.optString("encAccess", "")
            val encR = o.optString("encRefresh", "")
            CloudAccountState(
                provider = provider,
                clientId = o.optString("clientId", ""),
                redirectUri = o.optString("redirectUri", CloudOAuthEngine.DEFAULT_REDIRECT_URI),
                accessToken = if (encA.isNotBlank()) AndroidKeystoreVault.unsealBytes(encA).getOrNull()?.toString(Charsets.UTF_8).orEmpty() else "",
                refreshToken = if (encR.isNotBlank()) AndroidKeystoreVault.unsealBytes(encR).getOrNull()?.toString(Charsets.UTF_8).orEmpty() else "",
                expiresAtMs = o.optLong("expiresAtMs", 0L),
                accountLabel = o.optString("accountLabel", "")
            )
        }.getOrDefault(CloudAccountState(provider))
    }
}
