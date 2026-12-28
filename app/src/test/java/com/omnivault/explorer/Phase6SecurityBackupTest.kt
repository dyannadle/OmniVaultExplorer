package com.omnivault.explorer

import com.omnivault.explorer.tools.BackupManifestManager
import com.omnivault.explorer.tools.DocumentParsers
import com.omnivault.explorer.tools.VaultCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream

class Phase6SecurityBackupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun vaultV2RoundTripAndWrongPasswordRejected() {
        val src = File(tempFolder.root, "secret_notes.txt").apply {
            writeText("Top secret Phase 6 content — unicode: café 🚀\n".repeat(50))
        }
        val enc = File(tempFolder.root, "secret_notes.txt.ovault")
        val encRes = VaultCrypto.encryptStreamV2(src, enc, "StrongPass#2026")
        assertTrue("Encrypt failed: ${encRes.exceptionOrNull()}", encRes.isSuccess)
        assertTrue(enc.exists() && enc.length() > src.length())

        // Wrong password must fail cleanly without leaving partial plaintext file
        val badOutDir = tempFolder.newFolder("bad_out")
        val badRes = VaultCrypto.decryptStreamAuto(enc, "WrongPass123", badOutDir)
        assertTrue(badRes.isFailure)
        assertFalse(File(badOutDir, "secret_notes.txt").exists())

        // Correct password restores byte-for-byte
        val okOutDir = tempFolder.newFolder("ok_out")
        val okRes = VaultCrypto.decryptStreamAuto(enc, "StrongPass#2026", okOutDir)
        assertTrue("Decrypt failed: ${okRes.exceptionOrNull()}", okRes.isSuccess)
        assertEquals(src.readText(), okRes.getOrThrow().readText())

        // Short password rejected
        assertTrue(VaultCrypto.encryptStreamV2(src, File(tempFolder.root, "short.ovault"), "12").isFailure)
    }

    @Test
    fun vaultRejectsPathTraversalAndCorruptHeader() {
        assertNull(VaultCrypto.sanitizeOutputName("../evil.txt"))
        assertNull(VaultCrypto.sanitizeOutputName("sub/file.txt"))
        assertNull(VaultCrypto.sanitizeOutputName("a\\b.txt"))
        assertNull(VaultCrypto.sanitizeOutputName("bad\u0000name"))
        assertNull(VaultCrypto.sanitizeOutputName(".."))
        assertEquals("passport.pdf", VaultCrypto.sanitizeOutputName("passport.pdf"))

        val corrupt = File(tempFolder.root, "corrupt.ovault")
        FileOutputStream(corrupt).use { it.write("NOTVAULT1234567890".toByteArray()) }
        assertTrue(VaultCrypto.decryptStreamAuto(corrupt, "StrongPass#2026", tempFolder.newFolder("c_out")).isFailure)
    }

    @Test
    fun pinHashingUsesRandomSaltAndConstantTimeVerify() {
        val h1 = VaultCrypto.hashPin("246810")
        val h2 = VaultCrypto.hashPin("246810")
        assertNotEquals("Each hash must use a unique random salt", h1, h2)
        assertTrue(VaultCrypto.verifyPin("246810", h1))
        assertTrue(VaultCrypto.verifyPin("246810", h2))
        assertFalse(VaultCrypto.verifyPin("246811", h1))
        assertFalse(VaultCrypto.verifyPin("246810", null))
        assertFalse(VaultCrypto.verifyPin("246810", "malformed"))
    }

    @Test
    fun attemptLimiterLocksOutAndResetsOnSuccess() {
        var st = VaultCrypto.AttemptState()
        val t0 = 1_000_000L
        repeat(4) {
            st = VaultCrypto.AttemptLimiter.recordFailure(st, t0)
            assertFalse(st.isLockedOut(t0))
        }
        // 5th failure triggers 30s lockout
        st = VaultCrypto.AttemptLimiter.recordFailure(st, t0)
        assertTrue(st.isLockedOut(t0))
        assertEquals(30L, st.remainingLockSeconds(t0))
        assertFalse(st.isLockedOut(t0 + 31_000L))

        // 8th failure escalates to 120s lockout
        repeat(3) { st = VaultCrypto.AttemptLimiter.recordFailure(st, t0) }
        assertEquals(120L, st.remainingLockSeconds(t0))

        // Success clears counter and lockout
        st = VaultCrypto.AttemptLimiter.recordSuccess()
        assertEquals(0, st.failedAttempts)
        assertFalse(st.isLockedOut(t0))
    }

    @Test
    fun backupManifestSerializeParseAndIntegrityDetection() {
        val backupDir = tempFolder.newFolder("backup_root")
        File(backupDir, "a.txt").writeText("alpha")
        File(backupDir, "sub").mkdirs()
        File(backupDir, "sub/b.txt").writeText("bravo")

        val manifest = BackupManifestManager.buildManifest("Photos \"2026\"", backupDir, nowMs = 1_700_000_000_000L)
        assertEquals(2, manifest.fileCount)

        val json = BackupManifestManager.serializeManifest(manifest)
        assertTrue("Manifest JSON must be strictly valid", DocumentParsers.formatJson(json).isSuccess)

        val written = BackupManifestManager.writeManifest(backupDir, manifest)
        assertTrue(written.exists())

        val parsed = BackupManifestManager.readManifest(backupDir).getOrThrow()
        assertEquals("Photos \"2026\"", parsed.profileName)
        assertEquals(2, parsed.files.size)

        // Initially healthy
        val clean = BackupManifestManager.verifyIntegrity(backupDir, parsed)
        assertTrue(clean.isHealthy)
        assertEquals(2, clean.verifiedCount)
        assertTrue(clean.extraFiles.isEmpty())

        // Tamper a.txt, delete sub/b.txt, add extra.txt
        File(backupDir, "a.txt").writeText("CORRUPTED!")
        File(backupDir, "sub/b.txt").delete()
        File(backupDir, "extra.txt").writeText("stranger")

        val report = BackupManifestManager.verifyIntegrity(backupDir, parsed)
        assertFalse(report.isHealthy)
        assertEquals(0, report.verifiedCount)
        assertEquals(listOf("a.txt"), report.corruptedFiles)
        assertEquals(listOf("sub/b.txt"), report.missingFiles)
        assertEquals(listOf("extra.txt"), report.extraFiles)
    }

    @Test
    fun restoreBackupRestoresValidFilesAndBlocksCorruptOrTraversal() {
        val backupDir = tempFolder.newFolder("bk_src")
        File(backupDir, "good.txt").writeText("verified content")
        File(backupDir, "tampered.txt").writeText("original")

        val manifest = BackupManifestManager.buildManifest("Job", backupDir)
        // Corrupt tampered.txt after manifest snapshot
        File(backupDir, "tampered.txt").writeText("tampered!")

        // Inject a malicious traversal path into manifest
        val evilManifest = manifest.copy(
            files = manifest.files + manifest.files.first().copy(relativePath = "../../escape.txt")
        )

        val restoreDir = tempFolder.newFolder("restore_dst")
        val report = BackupManifestManager.restoreBackup(backupDir, restoreDir, evilManifest, verifyHashes = true)
        assertEquals(1, report.restoredCount)
        assertEquals("verified content", File(restoreDir, "good.txt").readText())
        assertFalse(File(restoreDir, "tampered.txt").exists())
        assertEquals(2, report.failedFiles.size)
        assertTrue(report.failedFiles.any { it.contains("SHA-256 mismatch") })
        assertTrue(report.failedFiles.any { it.contains("unsafe path") })

        assertNotNull(BackupManifestManager.safeResolve(restoreDir, "folder/ok.txt"))
        assertNull(BackupManifestManager.safeResolve(restoreDir, "../outside.txt"))
    }
}
