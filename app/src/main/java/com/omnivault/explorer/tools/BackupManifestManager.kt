package com.omnivault.explorer.tools

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

data class BackupFileEntry(
    val relativePath: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val sha256: String
)

data class BackupManifest(
    val profileName: String,
    val createdAt: Long,
    val fileCount: Int,
    val totalBytes: Long,
    val files: List<BackupFileEntry>
)

data class IntegrityReport(
    val verifiedCount: Int,
    val corruptedFiles: List<String>,
    val missingFiles: List<String>,
    val extraFiles: List<String>,
    val checkedAt: Long
) {
    val isHealthy: Boolean get() = corruptedFiles.isEmpty() && missingFiles.isEmpty()
    val summary: String
        get() = if (isHealthy && extraFiles.isEmpty()) {
            "Verified $verifiedCount file(s) • 0 errors"
        } else if (isHealthy) {
            "Verified $verifiedCount • ${extraFiles.size} extra file(s)"
        } else {
            "Issues: ${corruptedFiles.size} corrupted, ${missingFiles.size} missing"
        }
}

data class RestoreReport(
    val restoredCount: Int,
    val skippedCount: Int,
    val failedFiles: List<String>
) {
    val summary: String
        get() = if (failedFiles.isEmpty()) {
            "Restored $restoredCount file(s)" + if (skippedCount > 0) " ($skippedCount skipped)" else ""
        } else {
            "Restored $restoredCount, failed ${failedFiles.size}"
        }
}

/**
 * Pure-Kotlin Phase 6 Backup Manifest, SHA-256 Integrity Verification & Safe Restore engine.
 * Zero Android framework deps so every path is unit-tested on the JVM.
 */
object BackupManifestManager {

    const val MANIFEST_FILE_NAME = ".omnivault_backup_manifest.json"

    fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { inp ->
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun buildManifest(profileName: String, rootDir: File, nowMs: Long = System.currentTimeMillis()): BackupManifest {
        val entries = mutableListOf<BackupFileEntry>()
        if (rootDir.exists() && rootDir.isDirectory) {
            rootDir.walkTopDown()
                .filter { f ->
                    f.isFile &&
                        f.name != MANIFEST_FILE_NAME &&
                        !f.name.endsWith(".ovtmp") &&
                        !f.absolutePath.contains(".omnivault_trash")
                }
                .forEach { f ->
                    val rel = f.relativeTo(rootDir).path.replace('\\', '/')
                    entries.add(
                        BackupFileEntry(
                            relativePath = rel,
                            sizeBytes = f.length(),
                            lastModified = f.lastModified(),
                            sha256 = computeSha256(f)
                        )
                    )
                }
        }
        entries.sortBy { it.relativePath }
        return BackupManifest(
            profileName = profileName,
            createdAt = nowMs,
            fileCount = entries.size,
            totalBytes = entries.sumOf { it.sizeBytes },
            files = entries
        )
    }

    fun writeManifest(destDir: File, manifest: BackupManifest): File {
        destDir.mkdirs()
        val target = File(destDir, MANIFEST_FILE_NAME)
        val tmp = File(destDir, "$MANIFEST_FILE_NAME.ovtmp")
        tmp.writeText(serializeManifest(manifest), Charsets.UTF_8)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        return target
    }

    fun readManifest(destDir: File): Result<BackupManifest> = runCatching {
        val file = File(destDir, MANIFEST_FILE_NAME)
        if (!file.exists() || !file.isFile) error("No backup manifest found in ${destDir.name}")
        parseManifest(file.readText(Charsets.UTF_8))
    }

    fun verifyIntegrity(backupDir: File, manifest: BackupManifest, nowMs: Long = System.currentTimeMillis()): IntegrityReport {
        var verified = 0
        val corrupted = mutableListOf<String>()
        val missing = mutableListOf<String>()
        val expectedSet = mutableSetOf<String>()

        for (entry in manifest.files) {
            expectedSet.add(entry.relativePath)
            val safe = safeResolve(backupDir, entry.relativePath)
            if (safe == null || !safe.exists() || !safe.isFile) {
                missing.add(entry.relativePath)
                continue
            }
            val actualHash = runCatching { computeSha256(safe) }.getOrNull()
            if (actualHash != null && actualHash.equals(entry.sha256, ignoreCase = true) && safe.length() == entry.sizeBytes) {
                verified++
            } else {
                corrupted.add(entry.relativePath)
            }
        }

        val extras = mutableListOf<String>()
        if (backupDir.exists() && backupDir.isDirectory) {
            backupDir.walkTopDown()
                .filter { it.isFile && it.name != MANIFEST_FILE_NAME && !it.name.endsWith(".ovtmp") && !it.absolutePath.contains(".omnivault_trash") }
                .forEach { f ->
                    val rel = f.relativeTo(backupDir).path.replace('\\', '/')
                    if (rel !in expectedSet) extras.add(rel)
                }
        }

        return IntegrityReport(
            verifiedCount = verified,
            corruptedFiles = corrupted,
            missingFiles = missing,
            extraFiles = extras.sorted(),
            checkedAt = nowMs
        )
    }

    fun restoreBackup(
        backupDir: File,
        restoreDestDir: File,
        manifest: BackupManifest,
        verifyHashes: Boolean = true
    ): RestoreReport {
        restoreDestDir.mkdirs()
        var restored = 0
        var skipped = 0
        val failed = mutableListOf<String>()

        for (entry in manifest.files) {
            val src = safeResolve(backupDir, entry.relativePath)
            val dst = safeResolve(restoreDestDir, entry.relativePath)
            if (src == null || dst == null) {
                failed.add("${entry.relativePath} (unsafe path)")
                continue
            }
            if (!src.exists() || !src.isFile) {
                failed.add("${entry.relativePath} (missing in backup)")
                continue
            }
            if (verifyHashes) {
                val actualHash = runCatching { computeSha256(src) }.getOrNull()
                if (actualHash == null || !actualHash.equals(entry.sha256, ignoreCase = true)) {
                    failed.add("${entry.relativePath} (SHA-256 mismatch)")
                    continue
                }
            }
            try {
                if (dst.exists() && dst.length() == src.length() && dst.lastModified() == src.lastModified()) {
                    skipped++
                    continue
                }
                dst.parentFile?.mkdirs()
                val tmp = File(dst.parentFile, "${dst.name}.ovtmp")
                src.copyTo(tmp, overwrite = true)
                if (dst.exists()) dst.delete()
                if (!tmp.renameTo(dst)) {
                    tmp.copyTo(dst, overwrite = true)
                    tmp.delete()
                }
                dst.setLastModified(entry.lastModified)
                restored++
            } catch (t: Throwable) {
                failed.add("${entry.relativePath} (${t.message ?: "copy error"})")
            }
        }
        return RestoreReport(restored, skipped, failed)
    }

    /** Strict JSON serializer compatible with Phase 4's DocumentParsers.formatJson. */
    fun serializeManifest(manifest: BackupManifest): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"profileName\": ${jsonStr(manifest.profileName)},\n")
        sb.append("  \"createdAt\": ${manifest.createdAt},\n")
        sb.append("  \"fileCount\": ${manifest.fileCount},\n")
        sb.append("  \"totalBytes\": ${manifest.totalBytes},\n")
        sb.append("  \"files\": [\n")
        manifest.files.forEachIndexed { idx, f ->
            val comma = if (idx < manifest.files.lastIndex) "," else ""
            sb.append("    {\"path\": ${jsonStr(f.relativePath)}, \"size\": ${f.sizeBytes}, \"mtime\": ${f.lastModified}, \"sha256\": ${jsonStr(f.sha256)}}$comma\n")
        }
        sb.append("  ]\n")
        sb.append("}\n")
        return sb.toString()
    }

    /** Pure-Kotlin manifest parser (avoids org.json JVM stub issues in unit tests). */
    fun parseManifest(raw: String): BackupManifest {
        val profileName = extractJsonString(raw, "profileName") ?: "Backup"
        val createdAt = extractJsonLong(raw, "createdAt") ?: 0L
        val entries = mutableListOf<BackupFileEntry>()
        val filesBlockIdx = raw.indexOf("\"files\"")
        if (filesBlockIdx >= 0) {
            val arrStart = raw.indexOf('[', filesBlockIdx)
            val arrEnd = raw.lastIndexOf(']')
            if (arrStart >= 0 && arrEnd > arrStart) {
                val objRegex = Regex("\\{[^{}]*\\}")
                for (m in objRegex.findAll(raw.substring(arrStart, arrEnd + 1))) {
                    val obj = m.value
                    val path = extractJsonString(obj, "path") ?: continue
                    val size = extractJsonLong(obj, "size") ?: 0L
                    val mtime = extractJsonLong(obj, "mtime") ?: 0L
                    val sha = extractJsonString(obj, "sha256") ?: continue
                    entries.add(BackupFileEntry(path, size, mtime, sha))
                }
            }
        }
        return BackupManifest(
            profileName = profileName,
            createdAt = createdAt,
            fileCount = entries.size,
            totalBytes = entries.sumOf { it.sizeBytes },
            files = entries
        )
    }

    fun safeResolve(baseDir: File, relativePath: String): File? {
        if (relativePath.isBlank() || relativePath.contains('\u0000')) return null
        val norm = relativePath.replace('\\', '/')
        if (norm.startsWith("/") || norm.split('/').any { it == ".." }) return null
        val baseCanon = runCatching { baseDir.canonicalPath }.getOrNull() ?: return null
        val cand = File(baseDir, norm)
        val candCanon = runCatching { cand.canonicalPath }.getOrNull() ?: return null
        return if (candCanon.startsWith("$baseCanon${File.separator}")) cand else null
    }

    private fun extractJsonString(text: String, key: String): String? {
        val rx = Regex("\"$key\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        val raw = rx.find(text)?.groupValues?.get(1) ?: return null
        return unescapeJson(raw)
    }

    private fun extractJsonLong(text: String, key: String): Long? {
        val rx = Regex("\"$key\"\\s*:\\s*(-?\\d+)")
        return rx.find(text)?.groupValues?.get(1)?.toLongOrNull()
    }

    private fun jsonStr(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> out.append("\\\\")
                '"' -> out.append("\\\"")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) out.append(String.format(Locale.US, "\\u%04x", ch.code)) else out.append(ch)
            }
        }
        out.append('"')
        return out.toString()
    }

    private fun unescapeJson(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val n = s[i + 1]
                when (n) {
                    '\\' -> out.append('\\')
                    '"' -> out.append('"')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> if (i + 5 < s.length) {
                        out.append(s.substring(i + 2, i + 6).toInt(16).toChar())
                        i += 4
                    }
                    else -> out.append(n)
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}
