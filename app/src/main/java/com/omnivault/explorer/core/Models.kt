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
    val scannedAt: Long
)

data class AppInfoEntry(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val apkPath: String,
    val apkSize: Long,
    val isSystemApp: Boolean,
    val targetSdk: Int,
    val permissionsCount: Int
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
