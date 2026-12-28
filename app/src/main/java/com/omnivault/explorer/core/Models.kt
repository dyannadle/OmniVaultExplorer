package com.omnivault.explorer.core

enum class FileSource {
    LOCAL,
    SHIZUKU,
    ROOT
}

data class FileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val isHidden: Boolean,
    val canRead: Boolean = true,
    val canWrite: Boolean = true,
    val source: FileSource = FileSource.LOCAL,
    val childCount: Int? = null
)

data class StorageVolumeInfo(
    val label: String,
    val path: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val isPrimary: Boolean,
    val isRemovable: Boolean
)

data class TrashEntry(
    val id: String,
    val originalPath: String,
    val trashedPath: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val deletedAt: Long,
    val source: FileSource = FileSource.LOCAL
)

data class TrashOpResult(
    val success: Boolean,
    val message: String
)

data class FolderStats(
    val path: String,
    val totalBytes: Long,
    val fileCount: Int,
    val folderCount: Int,
    val permissions: String
)

data class BookmarkEntry(
    val label: String,
    val path: String,
    val addedAt: Long
)

data class RecentFileEntry(
    val name: String,
    val path: String,
    val source: FileSource,
    val openedAt: Long
)

data class ExplorerTab(
    val id: String,
    val path: String
)

enum class FileFilter(val label: String) {
    ALL("All"),
    FOLDERS("Folders"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCS("PDF/Docs"),
    APKS("APKs"),
    ARCHIVES("ZIP"),
    HIDDEN("Hidden")
}

data class MediaTrashItem(
    val id: Long,
    val contentUri: String,
    val displayName: String,
    val relativePath: String,
    val size: Long,
    val dateModifiedSec: Long,
    val mimeType: String,
    val isVideo: Boolean
)

enum class ResidualCategory(val label: String) {
    THUMBNAILS("Thumbnails"),
    CACHE_TEMP("Temp & Cache"),
    WHATSAPP_HIDDEN("Hidden App Media"),
    EMPTY_FOLDER("Empty Folder")
}

data class ResidualItem(
    val path: String,
    val name: String,
    val size: Long,
    val lastModified: Long,
    val category: ResidualCategory,
    val note: String
)

data class SharedLinkItem(
    val id: String,
    val content: String,
    val isUrl: Boolean,
    val sender: String,
    val timestamp: Long
)

data class CategoryBreakdown(
    val label: String,
    val bytes: Long,
    val count: Int,
    val colorHex: Long
)

data class DuplicateGroup(
    val hash: String,
    val sizeEach: Long,
    val files: List<FileEntry>
)

data class StorageAnalysis(
    val totalScannedBytes: Long,
    val totalFiles: Int,
    val categories: List<CategoryBreakdown>,
    val largestFiles: List<FileEntry>,
    val duplicates: List<DuplicateGroup>,
    val scannedAt: Long,
    val folders: List<com.omnivault.explorer.tools.FolderUsage> = emptyList(),
    val emptyFolders: List<String> = emptyList(),
    val recommendations: List<com.omnivault.explorer.tools.CleanupRecommendation> = emptyList(),
    val reclaimableDuplicateBytes: Long = 0L,
    val durationMs: Long = 0L,
    val rootPath: String = ""
)

data class AppInfoEntry(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long = 0L,
    val apkPath: String,
    val splitApkPaths: List<String> = emptyList(),
    val dataDir: String = "",
    val apkSize: Long,
    val isSystemApp: Boolean,
    val isUpdatedSystemApp: Boolean = false,
    val isEnabled: Boolean = true,
    val isInstalledForUser: Boolean = true,
    val targetSdk: Int,
    val minSdk: Int = 0,
    val uid: Int = 0,
    val permissionsCount: Int,
    val permissions: List<String> = emptyList(),
    val partitionTag: String = "USER",
    val lastUpdateTime: Long = 0L,
    val isCriticalSystem: Boolean = false
)

enum class AppFilter(val label: String) {
    ALL("All"),
    USER("User"),
    SYSTEM("System"),
    DISABLED("Disabled"),
    UNINSTALLED("Removed")
}

enum class NetworkDeviceType(val label: String) {
    DLNA_TV("Smart TV (DLNA)"),
    OMNIVAULT_PEER("OmniVault Device"),
    ROKU_TV("Roku TV"),
    CAST_DEVICE("Google Cast / Android TV"),
    WEB_TV("Network TV / Box"),
    PC_SHARE("PC / File Server"),
    ROUTER("Wi-Fi Router"),
    UNKNOWN("LAN Device")
}

data class PortCheckResult(
    val port: Int,
    val label: String,
    val open: Boolean
)

data class DeviceDiagnosticReport(
    val ip: String,
    val isPrivateLanIp: Boolean,
    val reachablePing: Boolean,
    val latencyMs: Long,
    val ports: List<PortCheckResult>,
    val summary: String,
    val advice: String
)

data class WifiDetailInfo(
    val frequencyMhz: Int = 0,
    val bandLabel: String = "Unknown",
    val linkSpeedMbps: Int = 0,
    val rssiDbm: Int = 0,
    val gatewayIp: String? = null
)

data class NetworkDevice(
    val id: String,
    val name: String,
    val ip: String,
    val port: Int = 0,
    val type: NetworkDeviceType = NetworkDeviceType.UNKNOWN,
    val manufacturer: String = "",
    val model: String = "",
    val avTransportUrl: String? = null,
    val renderingControlUrl: String? = null,
    val dialAppUrl: String? = null,
    val omniVaultUrl: String? = null,
    val supportsDirectPlay: Boolean = false,
    val supportsBrowseFiles: Boolean = false,
    val discoverySource: String = "LAN",
    val lastSeenAt: Long = System.currentTimeMillis()
)

data class CastSessionState(
    val device: NetworkDevice? = null,
    val title: String = "",
    val mediaUrl: String = "",
    val mimeType: String = "",
    val isPlaying: Boolean = false,
    val positionSec: Int = 0,
    val durationSec: Int = 0,
    val volume: Int = 50,
    val isMuted: Boolean = false,
    val statusMessage: String = "",
    val error: String? = null
)

data class RemotePlayRequest(
    val id: String,
    val url: String,
    val title: String,
    val mimeType: String,
    val sender: String,
    val timestamp: Long
)

data class NetworkStatusInfo(
    val isWifiConnected: Boolean = false,
    val isHotspotLikely: Boolean = false,
    val isCellularOnly: Boolean = false,
    val primaryIp: String? = null,
    val allIps: List<String> = emptyList(),
    val interfaceLabel: String = "Offline",
    val warning: String? = null
)

enum class SortMode(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Date"),
    TYPE("Type")
}

data class DirectoryListingResult(
    val entries: List<FileEntry>,
    val source: FileSource,
    val restrictedReason: String? = null,
    val needsShizukuPrompt: Boolean = false
)
