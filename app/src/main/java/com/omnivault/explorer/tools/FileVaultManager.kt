package com.omnivault.explorer.tools

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * High-level local Vault file manager backed by [VaultCrypto] (AES-256-GCM).
 * - Encrypts new files with OVAULT2 (PBKDF2-HMAC-SHA256 100k iterations, atomic temp write)
 * - Transparently decrypts legacy OVAULT1 (65k iterations) and OVAULT2 files
 * - Rejects unsafe path-traversal filenames on decrypt
 */
object FileVaultManager {

    fun getVaultDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        "OmniVault_Vault"
    ).apply { mkdirs() }

    fun listEncryptedFiles(): List<File> {
        return getVaultDir().listFiles()
            ?.filter { it.isFile && it.name.endsWith(".ovault", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    suspend fun encryptFile(
        source: File,
        password: String,
        deleteOriginal: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        val safeName = VaultCrypto.sanitizeOutputName(source.name)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsafe filename"))
        val outFile = File(getVaultDir(), "$safeName.ovault")
        val res = VaultCrypto.encryptStreamV2(source, outFile, password)
        if (res.isSuccess && deleteOriginal) {
            runCatching { source.delete() }
        }
        res
    }

    suspend fun decryptFile(
        encryptedFile: File,
        password: String,
        destDir: File = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    ): Result<File> = withContext(Dispatchers.IO) {
        VaultCrypto.decryptStreamAuto(encryptedFile, password, destDir)
    }
}
