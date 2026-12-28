package com.omnivault.explorer.domain.model

data class StorageCapabilities(
    val canList: Boolean = true,
    val canRead: Boolean = true,
    val canWrite: Boolean = false,
    val canCreateDirectory: Boolean = false,
    val canRename: Boolean = false,
    val canDelete: Boolean = false,
    val canMoveAtomically: Boolean = false,
    val supportsHiddenFiles: Boolean = false,
    val supportsFreeSpaceCheck: Boolean = false
)

enum class StorageProviderType(val displayName: String) {
    LOCAL("Internal / Shared Storage"),
    SAF("SAF Document Tree (SD / USB)"),
    MEDIA_STORE("MediaStore Collection")
}

data class StorageLocation(
    val uri: String,
    val providerType: StorageProviderType = StorageProviderType.LOCAL,
    val displayName: String = ""
)

data class DomainFileEntry(
    val id: String,
    val name: String,
    val uri: String,
    val mimeType: String?,
    val size: Long?,
    val isDirectory: Boolean,
    val modifiedAt: Long?,
    val isHidden: Boolean,
    val canRead: Boolean,
    val canWrite: Boolean,
    val providerType: StorageProviderType
)

data class DomainFileDetails(
    val entry: DomainFileEntry,
    val parentUri: String?,
    val createdAt: Long?,
    val lastAccessedAt: Long?,
    val extension: String?,
    val checksum: String?,
    val metadata: Map<String, String> = emptyMap()
)

sealed interface StorageResult<out T> {
    data class Success<T>(val data: T) : StorageResult<T>
    data class Error(val message: String, val cause: Throwable? = null) : StorageResult<Nothing>
}

enum class ConflictPolicy {
    ASK,
    REPLACE,
    SKIP,
    KEEP_BOTH
}

enum class OperationType(val label: String) {
    COPY("Copy"),
    MOVE("Move"),
    DELETE("Delete"),
    RENAME("Rename"),
    CREATE_DIR("Create Folder")
}

enum class OperationStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    PARTIAL,
    FAILED,
    CANCELLED
}

data class FileOperationError(
    val itemName: String,
    val reason: String
)

data class OperationProgress(
    val operationId: String,
    val type: OperationType,
    val status: OperationStatus,
    val currentFileName: String = "",
    val completedItems: Int = 0,
    val totalItems: Int = 0,
    val bytesCopied: Long = 0L,
    val totalBytes: Long = 0L,
    val succeededCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val errors: List<FileOperationError> = emptyList(),
    val summary: String = ""
) {
    val byteFraction: Float
        get() = when {
            status == OperationStatus.COMPLETED -> 1f
            totalBytes > 0L -> (bytesCopied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalItems > 0 -> (completedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class OperationConflict(
    val sourceName: String,
    val sourceSize: Long?,
    val sourceModifiedAt: Long?,
    val destinationPath: String,
    val destinationSize: Long?,
    val destinationModifiedAt: Long?
)

data class OperationResult(
    val operationId: String,
    val type: OperationType,
    val status: OperationStatus,
    val succeededCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val errors: List<FileOperationError> = emptyList(),
    val summary: String
)
