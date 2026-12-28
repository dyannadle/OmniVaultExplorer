package com.omnivault.explorer.domain.repository

import com.omnivault.explorer.domain.model.ConflictPolicy
import com.omnivault.explorer.domain.model.DomainFileDetails
import com.omnivault.explorer.domain.model.DomainFileEntry
import com.omnivault.explorer.domain.model.OperationProgress
import com.omnivault.explorer.domain.model.OperationResult
import com.omnivault.explorer.domain.model.StorageCapabilities
import com.omnivault.explorer.domain.model.StorageLocation
import com.omnivault.explorer.domain.model.StorageProviderType
import com.omnivault.explorer.domain.model.StorageResult
import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream
import java.io.OutputStream

interface StorageProvider {
    val type: StorageProviderType
    val capabilities: StorageCapabilities

    suspend fun list(location: StorageLocation, showHidden: Boolean = false): StorageResult<List<DomainFileEntry>>
    suspend fun getDetails(entry: DomainFileEntry): StorageResult<DomainFileDetails>
    suspend fun createDirectory(parent: StorageLocation, name: String): StorageResult<DomainFileEntry>
    suspend fun rename(entry: DomainFileEntry, newName: String): StorageResult<DomainFileEntry>
    suspend fun delete(entry: DomainFileEntry): StorageResult<Unit>
    suspend fun openInputStream(entry: DomainFileEntry): StorageResult<InputStream>
    suspend fun openOutputStream(location: StorageLocation, fileName: String): StorageResult<OutputStream>
    suspend fun freeSpaceBytes(location: StorageLocation): Long? = null
}

interface FileOperationRepository {
    val activeOperations: StateFlow<List<OperationProgress>>

    suspend fun copy(
        sources: List<DomainFileEntry>,
        destinationDir: String,
        conflictPolicy: ConflictPolicy = ConflictPolicy.KEEP_BOTH,
        verifyChecksum: Boolean = false
    ): OperationResult

    suspend fun move(
        sources: List<DomainFileEntry>,
        destinationDir: String,
        conflictPolicy: ConflictPolicy = ConflictPolicy.KEEP_BOTH,
        verifyChecksum: Boolean = false
    ): OperationResult

    suspend fun delete(sources: List<DomainFileEntry>): OperationResult

    suspend fun calculateSha256(entry: DomainFileEntry): StorageResult<String>

    fun cancel(operationId: String)

    fun dismissCompleted()
}
