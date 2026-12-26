package com.omnivault.explorer.tools

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Real AES-256-GCM local file encryption/decryption (no external deps).
 * Format: [8-byte MAGIC "OVAULT1\n"] [16-byte SALT] [12-byte IV] [ciphertext + 128-bit GCM tag]
 */
object FileVaultManager {

    private val MAGIC = "OVAULT1\n".toByteArray(Charsets.US_ASCII)
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val ITERATIONS = 65_000
    private const val KEY_BITS = 256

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
        return@withContext try {
            if (!source.exists() || !source.isFile) {
                return@withContext Result.failure(IllegalArgumentException("Source file not found"))
            }
            if (password.length < 4) {
                return@withContext Result.failure(IllegalArgumentException("Password must be at least 4 characters"))
            }
            val rng = SecureRandom()
            val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
            val iv = ByteArray(IV_LEN).also { rng.nextBytes(it) }
            val key = deriveKey(password, salt)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))

            val outFile = File(getVaultDir(), "${source.name}.ovault")
            FileOutputStream(outFile).use { out ->
                out.write(MAGIC)
                out.write(salt)
                out.write(iv)
                FileInputStream(source).use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        val enc = cipher.update(buf, 0, n)
                        if (enc != null && enc.isNotEmpty()) out.write(enc)
                    }
                }
                val finalBlock = cipher.doFinal()
                if (finalBlock.isNotEmpty()) out.write(finalBlock)
            }
            if (deleteOriginal) runCatching { source.delete() }
            Result.success(outFile)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun decryptFile(
        encryptedFile: File,
        password: String,
        destDir: File = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    ): Result<File> = withContext(Dispatchers.IO) {
        return@withContext try {
            if (!encryptedFile.exists() || !encryptedFile.isFile) {
                return@withContext Result.failure(IllegalArgumentException("Encrypted file not found"))
            }
            FileInputStream(encryptedFile).use { input ->
                val header = ByteArray(MAGIC.size)
                if (input.read(header) != MAGIC.size || !header.contentEquals(MAGIC)) {
                    return@withContext Result.failure(IllegalArgumentException("Not a valid OmniVault encrypted file"))
                }
                val salt = ByteArray(SALT_LEN)
                val iv = ByteArray(IV_LEN)
                if (input.read(salt) != SALT_LEN || input.read(iv) != IV_LEN) {
                    return@withContext Result.failure(IllegalArgumentException("Corrupted vault header"))
                }
                val key = deriveKey(password, salt)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))

                destDir.mkdirs()
                val originalName = encryptedFile.name.removeSuffix(".ovault").ifBlank { "decrypted_file" }
                val outFile = File(destDir, originalName)
                try {
                    FileOutputStream(outFile).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            val dec = cipher.update(buf, 0, n)
                            if (dec != null && dec.isNotEmpty()) out.write(dec)
                        }
                        val finalBlock = cipher.doFinal()
                        if (finalBlock.isNotEmpty()) out.write(finalBlock)
                    }
                    Result.success(outFile)
                } catch (t: Throwable) {
                    outFile.delete()
                    Result.failure(IllegalArgumentException("Wrong password or corrupted file"))
                }
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}
