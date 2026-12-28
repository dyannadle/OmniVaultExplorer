package com.omnivault.explorer.network.clients

enum class CloudProviderType(val displayName: String, val authRequirement: String) {
    WEBDAV("WebDAV (Nextcloud / ownCloud / NAS)", "Ready now — URL + Basic Auth"),
    GOOGLE_DRIVE("Google Drive", "Requires OAuth 2.0 Client ID + Play Console SHA-1"),
    DROPBOX("Dropbox", "Requires Dropbox App Key + OAuth PKCE redirect"),
    ONEDRIVE("Microsoft OneDrive", "Requires Azure AD Client ID + OAuth redirect")
}

enum class CloudAdapterStatus {
    READY,
    REQUIRES_OAUTH_CONFIG
}

data class CloudAdapterDescriptor(
    val type: CloudProviderType,
    val status: CloudAdapterStatus,
    val detail: String
)

/**
 * Honest Phase 7 Cloud Provider adapter contract.
 * WebDAV is fully implemented offline/LAN/HTTPS right now; proprietary OAuth cloud APIs
 * expose their formal adapter contract and report NOT_CONFIGURED until API credentials are registered.
 */
object CloudProviderRegistry {
    fun listAdapters(): List<CloudAdapterDescriptor> = listOf(
        CloudAdapterDescriptor(
            type = CloudProviderType.WEBDAV,
            status = CloudAdapterStatus.READY,
            detail = "Works directly with Nextcloud, ownCloud, Synology, Apache, and local WebDAV servers."
        ),
        CloudAdapterDescriptor(
            type = CloudProviderType.GOOGLE_DRIVE,
            status = CloudAdapterStatus.REQUIRES_OAUTH_CONFIG,
            detail = "Adapter boundary ready. Not connected because no OAuth Client ID is bundled in this open build."
        ),
        CloudAdapterDescriptor(
            type = CloudProviderType.DROPBOX,
            status = CloudAdapterStatus.REQUIRES_OAUTH_CONFIG,
            detail = "Adapter boundary ready. Configure a Dropbox App Key to enable PKCE sign-in."
        ),
        CloudAdapterDescriptor(
            type = CloudProviderType.ONEDRIVE,
            status = CloudAdapterStatus.REQUIRES_OAUTH_CONFIG,
            detail = "Adapter boundary ready. Configure a Microsoft Entra ID client to enable Graph API access."
        )
    )
}
