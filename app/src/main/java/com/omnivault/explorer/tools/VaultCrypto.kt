package com.omnivault.explorer.tools

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin cryptographic helpers for Phase 6 (zero Android framework deps, JVM-testable):
 * - Password-based AES-256-GCM encryption/decryption supporting OVAULT1 (legacy 65k iter) & OVAULT2 (100k iter)
 * - Salted PBKDF2-HMAC-SHA256 PIN hashing with constant-time verification
 * - Failed-attempt lockout state machine
 * - Safe output filename resolution preventing path traversal on decrypt
 */
object VaultCrypto {
    val MAGIC_V1: ByteArray = "OVAULT1\n".toByteArray(Charsets.US_ASCII)
    val MAGIC_V2: ByteArray = "OVAULT2\n".toByteArray(Charsets.US_ASCII)
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val ITERATIONS_V1 = 65_000
    private const val ITERATIONS_V2 = 100_000
    private const val PIN_ITERATIONS = 50_000
    private const val KEY_BITS = 256

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int = ITERATIONS_V2): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun encryptStreamV2(source: File, outFile: File, password: String): Result<File> = runCatching {
        if (!source.exists() || !source.isFile) error("Source file not found")
        if (password.length < 4) error("Password must be at least 4 characters")
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { rng.nextBytes(it) }
        val key = deriveKey(password.toCharArray(), salt, ITERATIONS_V2)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        outFile.parentFile?.mkdirs()

        val tempFile = File(outFile.parentFile, "${outFile.name}.ovtmp")
        try {
            FileOutputStream(tempFile).use { out ->
                out.write(MAGIC_V2)
                out.write(salt)
                out.write(iv)
                FileInputStream(source).use { inp ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        val enc = cipher.update(buf, 0, n)
                        if (enc != null && enc.isNotEmpty()) out.write(enc)
                    }
                }
                val finalBlock = cipher.doFinal()
                if (finalBlock.isNotEmpty()) out.write(finalBlock)
            }
            if (outFile.exists()) outFile.delete()
            if (!tempFile.renameTo(outFile)) {
                tempFile.copyTo(outFile, overwrite = true)
                tempFile.delete()
            }
            outFile
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    fun decryptStreamAuto(encryptedFile: File, password: String, destDir: File): Result<File> = runCatching {
        if (!encryptedFile.exists() || !encryptedFile.isFile) error("Encrypted file not found")
        val safeName = sanitizeOutputName(encryptedFile.name.removeSuffix(".ovault"))
            ?: error("Unsafe output filename rejected")

        FileInputStream(encryptedFile).use { inp ->
            val header = ByteArray(MAGIC_V2.size)
            if (inp.read(header) != header.size) error("Corrupted vault header")
            val iterations = when {
                header.contentEquals(MAGIC_V2) -> ITERATIONS_V2
                header.contentEquals(MAGIC_V1) -> ITERATIONS_V1
                else -> error("Not a valid OmniVault encrypted file")
            }
            val salt = ByteArray(SALT_LEN)
            val iv = ByteArray(IV_LEN)
            if (inp.read(salt) != SALT_LEN || inp.read(iv) != IV_LEN) error("Corrupted vault header")

            val key = deriveKey(password.toCharArray(), salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))

            destDir.mkdirs()
            val outFile = File(destDir, safeName)
            val tempFile = File(destDir, "$safeName.ovtmp")
            try {
                FileOutputStream(tempFile).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        val dec = cipher.update(buf, 0, n)
                        if (dec != null && dec.isNotEmpty()) out.write(dec)
                    }
                    val finalBlock = cipher.doFinal()
                    if (finalBlock.isNotEmpty()) out.write(finalBlock)
                }
                if (outFile.exists()) outFile.delete()
                if (!tempFile.renameTo(outFile)) {
                    tempFile.copyTo(outFile, overwrite = true)
                    tempFile.delete()
                }
                outFile
            } catch (_: Throwable) {
                tempFile.delete()
                error("Wrong password or corrupted file")
            }
        }
    }

    /** Rejects empty names, null bytes, slashes, or dot-dot traversal segments. */
    fun sanitizeOutputName(rawName: String): String? {
        val cleaned = rawName.trim()
        if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") return null
        if (cleaned.contains('/') || cleaned.contains('\\') || cleaned.contains('\u0000') || cleaned.contains("..")) {
            return null
        }
        return cleaned
    }

    /** Produces "saltB64:hashB64" using salted PBKDF2-HMAC-SHA256. Never stores plaintext PIN. */
    fun hashPin(pin: String): String {
        require(pin.length in 4..12 && pin.all { it.isDigit() }) { "PIN must be 4–12 digits" }
        val salt = ByteArray(SALT_LEN).also { SecureRandom().nextBytes(it) }
        val derived = deriveKey(pin.toCharArray(), salt, PIN_ITERATIONS).encoded
        val enc = Base64.getEncoder()
        return "${enc.encodeToString(salt)}:${enc.encodeToString(derived)}"
    }

    /** Constant-time PIN verification against stored "saltB64:hashB64". */
    fun verifyPin(pin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrBlank()) return false
        val parts = storedHash.split(":")
        if (parts.size != 2) return false
        return runCatching {
            val dec = Base64.getDecoder()
            val salt = dec.decode(parts[0])
            val expected = dec.decode(parts[1])
            val actual = deriveKey(pin.toCharArray(), salt, PIN_ITERATIONS).encoded
            MessageDigest.isEqual(expected, actual)
        }.getOrDefault(false)
    }

    data class AttemptState(
        val failedAttempts: Int = 0,
        val lockoutUntilMs: Long = 0L
    ) {
        fun isLockedOut(nowMs: Long): Boolean = lockoutUntilMs > nowMs
        fun remainingLockSeconds(nowMs: Long): Long =
            ((lockoutUntilMs - nowMs).coerceAtLeast(0L) + 999L) / 1000L
    }

    /** Pure rate-limiter: 5 failures -> 30s lock, 8+ failures -> 120s lock. */
    object AttemptLimiter {
        fun recordFailure(prev: AttemptState, nowMs: Long): AttemptState {
            val nextCount = prev.failedAttempts + 1
            val lockMs = when {
                nextCount >= 8 -> 120_000L
                nextCount >= 5 -> 30_000L
                else -> 0L
            }
            return AttemptState(
                failedAttempts = nextCount,
                lockoutUntilMs = if (lockMs > 0L) nowMs + lockMs else prev.lockoutUntilMs
            )
        }

        fun recordSuccess(): AttemptState = AttemptState(failedAttempts = 0, lockoutUntilMs = 0L)
    }
}
