package com.omnivault.explorer.network.clients

enum class CloudProviderType(val displayName: String, val authRequirement: String) {
    WEBDAV("WebDAV (Nextcloud / ownCloud / NAS)", "Ready now — URL + Basic Auth"),
    GOOGLE_DRIVE("Google Drive", "Full REST v3 client ready — add your OAuth Client ID"),
    DROPBOX("Dropbox", "Full API v2 client ready — add your Dropbox App Key"),
    ONEDRIVE("Microsoft OneDrive", "Full Graph v1.0 client ready — add your Azure Client ID")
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
 * Dynamic honest Cloud Provider registry.
 * WebDAV is always READY; Google Drive, Dropbox & OneDrive have full REST + PKCE OAuth 2.0
 * implementations built in and flip to READY the moment the user enters their Client ID / App Key.
 */
object CloudProviderRegistry {
    fun listAdapters(configuredProviders: Set<CloudProviderType> = emptySet()): List<CloudAdapterDescriptor> = listOf(
        CloudAdapterDescriptor(
            type = CloudProviderType.WEBDAV,
            status = CloudAdapterStatus.READY,
            detail = "Works directly with Nextcloud, ownCloud, Synology, Apache, and local WebDAV servers."
        ),
        CloudAdapterDescriptor(
            type = CloudProviderType.GOOGLE_DRIVE,
            status = if (CloudProviderType.GOOGLE_DRIVE in configuredProviders) CloudAdapterStatus.READY else CloudAdapterStatus.REQUIRES_OAUTH_CONFIG,
            detail = if (CloudProviderType.GOOGLE_DRIVE in configuredProviders) {
                "Google Drive API v3 + Keystore-encrypted PKCE OAuth ready."
            } else {
                "Full Drive API v3 client built in. Enter your Google OAuth Client ID in Cloud Drives to sign in."
            }
        ),
        CloudAdapterDescriptor(
            type = CloudProviderType.DROPBOX,
            status = if (CloudProviderType.DROPBOX in configuredProviders) CloudAdapterStatus.READY else CloudAdapterStatus.REQUIRES_OAUTH_CONFIG,
            detail = if (CloudProviderType.DROPBOX in configuredProviders) {
                "Dropbox API v2 + Keystore-encrypted PKCE OAuth ready."
            } else {
                "Full Dropbox API v2 client built in. Enter your Dropbox App Key in Cloud Drives to sign in."
            }
        ),
        CloudAdapterDescriptor(
            type = CloudProviderType.ONEDRIVE,
            status = if (CloudProviderType.ONEDRIVE in configuredProviders) CloudAdapterStatus.READY else CloudAdapterStatus.REQUIRES_OAUTH_CONFIG,
            detail = if (CloudProviderType.ONEDRIVE in configuredProviders) {
                "Microsoft Graph OneDrive client + Keystore-encrypted PKCE OAuth ready."
            } else {
                "Full OneDrive Graph v1.0 client built in. Enter your Entra/Azure Client ID in Cloud Drives to sign in."
            }
        )
    )
}
