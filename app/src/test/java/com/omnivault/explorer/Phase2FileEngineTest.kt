package com.omnivault.explorer

import com.omnivault.explorer.data.providers.LocalStorageProvider
import com.omnivault.explorer.data.repositories.FileOperationEngine
import com.omnivault.explorer.domain.model.ConflictPolicy
import com.omnivault.explorer.domain.model.DomainFileEntry
import com.omnivault.explorer.domain.model.OperationStatus
import com.omnivault.explorer.domain.model.StorageLocation
import com.omnivault.explorer.domain.model.StorageProviderType
import com.omnivault.explorer.domain.model.StorageResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Phase2FileEngineTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun File.toEntry(): DomainFileEntry = DomainFileEntry(
        id = absolutePath,
        name = name,
        uri = absolutePath,
        mimeType = null,
        size = if (isFile) length() else null,
        isDirectory = isDirectory,
        modifiedAt = lastModified(),
        isHidden = name.startsWith("."),
        canRead = canRead(),
        canWrite = canWrite(),
        providerType = StorageProviderType.LOCAL
    )

    @Test
    fun streamingCopyWithUnicodeAndChecksumVerification() = runTest {
        val engine = FileOperationEngine(null)
        val srcDir = temp.newFolder("src")
        val dstDir = temp.newFolder("dst")
        val srcFile = File(srcDir, "नोट्स_🎬_test.txt").apply { writeText("Hello OmniVault Phase 2! ".repeat(5000)) }

        val result = engine.copy(listOf(srcFile.toEntry()), dstDir.absolutePath, ConflictPolicy.REPLACE, verifyChecksum = true)
        assertEquals(OperationStatus.COMPLETED, result.status)
        assertEquals(1, result.succeededCount)
        assertEquals(0, result.failedCount)

        val copied = File(dstDir, srcFile.name)
        assertTrue(copied.exists())
        assertEquals(srcFile.readText(), copied.readText())
    }

    @Test
    fun conflictPoliciesSkipReplaceAndKeepBoth() = runTest {
        val engine = FileOperationEngine(null)
        val srcDir = temp.newFolder("src_c")
        val dstDir = temp.newFolder("dst_c")
        val src = File(srcDir, "report.txt").apply { writeText("NEW_DATA") }
        val existing = File(dstDir, "report.txt").apply { writeText("OLD_DATA") }

        // SKIP leaves old content untouched
        val skipRes = engine.copy(listOf(src.toEntry()), dstDir.absolutePath, ConflictPolicy.SKIP)
        assertEquals(OperationStatus.COMPLETED, skipRes.status)
        assertEquals(1, skipRes.skippedCount)
        assertEquals("OLD_DATA", existing.readText())

        // KEEP_BOTH creates "report (1).txt"
        val keepRes = engine.copy(listOf(src.toEntry()), dstDir.absolutePath, ConflictPolicy.KEEP_BOTH)
        assertEquals(OperationStatus.COMPLETED, keepRes.status)
        val dup = File(dstDir, "report (1).txt")
        assertTrue(dup.exists())
        assertEquals("NEW_DATA", dup.readText())
        assertEquals("OLD_DATA", existing.readText())

        // REPLACE overwrites original target
        val repRes = engine.copy(listOf(src.toEntry()), dstDir.absolutePath, ConflictPolicy.REPLACE)
        assertEquals(OperationStatus.COMPLETED, repRes.status)
        assertEquals("NEW_DATA", existing.readText())
    }

    @Test
    fun directorySelfCopyIsBlockedSafely() = runTest {
        val engine = FileOperationEngine(null)
        val parent = temp.newFolder("parent")
        val nested = File(parent, "sub/deep").apply { mkdirs() }
        File(parent, "a.txt").writeText("data")

        assertTrue(FileOperationEngine.isSubPathOrSame(parent, parent))
        assertTrue(FileOperationEngine.isSubPathOrSame(parent, nested))

        val res = engine.copy(listOf(parent.toEntry()), nested.absolutePath, ConflictPolicy.KEEP_BOTH)
        assertEquals(OperationStatus.FAILED, res.status)
        assertEquals(1, res.failedCount)
        assertTrue(res.errors.first().reason.contains("itself"))
    }

    @Test
    fun partialFailureAndSafeMove() = runTest {
        val engine = FileOperationEngine(null)
        val srcDir = temp.newFolder("src_m")
        val dstDir = temp.newFolder("dst_m")
        val real = File(srcDir, "keep.bin").apply { writeBytes(ByteArray(128 * 1024 + 37) { (it % 127).toByte() }) }
        val missing = File(srcDir, "missing.bin")

        val res = engine.move(listOf(real.toEntry(), missing.toEntry()), dstDir.absolutePath, ConflictPolicy.REPLACE, verifyChecksum = true)
        assertEquals(OperationStatus.PARTIAL, res.status)
        assertEquals(1, res.succeededCount)
        assertEquals(1, res.failedCount)
        assertFalse(real.exists())
        assertTrue(File(dstDir, "keep.bin").exists())
    }

    @Test
    fun localStorageProviderRespectsHiddenFlagAndRejectsPathEscape() = runTest {
        val provider = LocalStorageProvider()
        val dir = temp.newFolder("prov")
        File(dir, "visible.txt").writeText("ok")
        File(dir, ".secret").writeText("hidden")

        val hiddenOff = provider.list(StorageLocation(dir.absolutePath), showHidden = false)
        assertTrue(hiddenOff is StorageResult.Success)
        assertEquals(listOf("visible.txt"), (hiddenOff as StorageResult.Success).data.map { it.name })

        val hiddenOn = provider.list(StorageLocation(dir.absolutePath), showHidden = true)
        assertEquals(2, (hiddenOn as StorageResult.Success).data.size)

        val escape = provider.createDirectory(StorageLocation(dir.absolutePath), "../evil")
        assertTrue(escape is StorageResult.Error)
    }

    @Test
    fun sha256FileMatchesKnownDigest() = runTest {
        val f = File(temp.newFolder("hash"), "hello.txt").apply { writeText("hello") }
        val hash = FileOperationEngine.sha256File(f)
        assertTrue(hash is StorageResult.Success)
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", (hash as StorageResult.Success).data)
    }
}
