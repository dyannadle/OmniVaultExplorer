package com.omnivault.explorer.core

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.omnivault.explorer.shizuku.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Manages realistic deleted-file recovery without root:
 * 1) Built-in Recycle Bin (now supports BOTH local files AND Shizuku Android/data & obb files!)
 * 2) Android 11+ MediaStore Trash (trashed photos/videos/audio from Gallery & system apps)
 * 3) Residual / Cache / Thumbnail / Hidden App Media scanner in shared storage
 */
class RecoveryManager(
    private val context: Context,
    private val shizukuBridge: ShizukuBridge
) {

    private val trashRoot: File = File(context.getExternalFilesDir(null) ?: context.filesDir, ".omnivault_trash").apply {
        mkdirs()
    }
    private val indexFile: File = File(trashRoot, "index.json")

    private val _trashEntries = MutableStateFlow<List<TrashEntry>>(emptyList())
    val trashEntries: StateFlow<List<TrashEntry>> = _trashEntries.asStateFlow()

    init {
        loadTrashIndex()
    }

    private fun loadTrashIndex() {
        try {
            if (!indexFile.exists()) {
                _trashEntries.value = emptyList()
                return
            }
            val arr = JSONArray(indexFile.readText())
            val list = mutableListOf<TrashEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val trashedPath = obj.getString("trashedPath")
                if (!File(trashedPath).exists()) continue
                val srcName = obj.optString("source", FileSource.LOCAL.name)
                val source = runCatching { FileSource.valueOf(srcName) }.getOrDefault(FileSource.LOCAL)
                list.add(
                    TrashEntry(
                        id = obj.getString("id"),
                        originalPath = obj.getString("originalPath"),
                        trashedPath = trashedPath,
                        name = obj.getString("name"),
                        isDirectory = obj.getBoolean("isDirectory"),
                        size = obj.getLong("size"),
                        deletedAt = obj.getLong("deletedAt"),
                        source = source
                    )
                )
            }
            _trashEntries.value = list.sortedByDescending { it.deletedAt }
        } catch (_: Throwable) {
            _trashEntries.value = emptyList()
        }
    }

    private fun saveTrashIndex(list: List<TrashEntry>) {
        val arr = JSONArray()
        for (item in list) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("originalPath", item.originalPath)
                    put("trashedPath", item.trashedPath)
                    put("name", item.name)
                    put("isDirectory", item.isDirectory)
                    put("size", item.size)
                    put("deletedAt", item.deletedAt)
                    put("source", item.source.name)
                }
            )
        }
        indexFile.writeText(arr.toString())
        _trashEntries.value = list.sortedByDescending { it.deletedAt }
    }

    suspend fun moveToTrash(entry: FileEntry): Boolean = moveToTrashWithDetail(entry).success

    suspend fun moveToTrashWithDetail(entry: FileEntry): TrashOpResult = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val dst = File(trashRoot, "${id}_${entry.name}")

        // Shizuku path (Android/data, Android/obb)
        if (entry.source == FileSource.SHIZUKU || FileUtils.isRestrictedAndroidDataPath(entry.path)) {
            if (!shizukuBridge.isConnected()) {
                return@withContext TrashOpResult(false, "Shizuku is disconnected — reconnect in Access tab")
            }
            val copied = if (entry.isDirectory) {
                shizukuBridge.copyOutDirToLocal(entry.path, dst)
            } else {
                shizukuBridge.copyOutToLocal(entry.path, dst)
            }
            if (!copied) {
                dst.deleteRecursively()
                return@withContext TrashOpResult(false, "Could not back up ${entry.name} to Recycle Bin (use Delete Permanently)")
            }
            val (deleted, err) = shizukuBridge.deleteWithDetail(entry.path)
            if (!deleted) {
                dst.deleteRecursively()
                return@withContext TrashOpResult(false, "OS blocked delete: $err")
            }
            val size = if (dst.isDirectory) computeDirSize(dst) else dst.length()
            val newItem = TrashEntry(
                id = id,
                originalPath = entry.path,
                trashedPath = dst.absolutePath,
                name = entry.name,
                isDirectory = entry.isDirectory,
                size = size,
                deletedAt = System.currentTimeMillis(),
                source = FileSource.SHIZUKU
            )
            saveTrashIndex(_trashEntries.value + newItem)
            return@withContext TrashOpResult(true, "Moved ${entry.name} to Recycle Bin")
        }

        // Standard local shared storage path
        val src = File(entry.path)
        if (!src.exists()) return@withContext TrashOpResult(false, "File no longer exists")
        val size = if (src.isDirectory) computeDirSize(src) else src.length()
        val moved = try {
            if (src.renameTo(dst)) true
            else if (src.isDirectory) {
                src.copyRecursively(dst, overwrite = true) && src.deleteRecursively()
            } else {
                src.copyTo(dst, overwrite = true)
                src.delete()
            }
        } catch (t: Throwable) {
            return@withContext TrashOpResult(false, t.message ?: "Move failed")
        }
        if (moved) {
            val newItem = TrashEntry(
                id = id,
                originalPath = entry.path,
                trashedPath = dst.absolutePath,
                name = entry.name,
                isDirectory = entry.isDirectory,
                size = size,
                deletedAt = System.currentTimeMillis(),
                source = FileSource.LOCAL
            )
            saveTrashIndex(_trashEntries.value + newItem)
            TrashOpResult(true, "Moved ${entry.name} to Recycle Bin")
        } else {
            TrashOpResult(false, "Permission denied moving ${entry.name}")
        }
    }

    suspend fun restoreFromTrash(item: TrashEntry): Boolean = withContext(Dispatchers.IO) {
        val trashed = File(item.trashedPath)
        if (!trashed.exists()) {
            saveTrashIndex(_trashEntries.value.filterNot { it.id == item.id })
            return@withContext false
        }

        // Restore back to Shizuku Android/data or Android/obb
        if (item.source == FileSource.SHIZUKU || FileUtils.isRestrictedAndroidDataPath(item.originalPath)) {
            if (!shizukuBridge.isConnected()) return@withContext false
            val ok = if (item.isDirectory) {
                shizukuBridge.copyLocalDirToRemote(trashed, item.originalPath)
            } else {
                shizukuBridge.copyLocalToRemote(trashed, item.originalPath)
            }
            if (ok) {
                trashed.deleteRecursively()
                saveTrashIndex(_trashEntries.value.filterNot { it.id == item.id })
            }
            return@withContext ok
        }

        val orig = File(item.originalPath)
        val target = if (orig.exists()) {
            val parent = orig.parentFile ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            File(parent, "Restored_${item.name}")
        } else orig
        target.parentFile?.mkdirs()
        val ok = try {
            if (trashed.renameTo(target)) true
            else if (trashed.isDirectory) {
                trashed.copyRecursively(target, overwrite = true) && trashed.deleteRecursively()
            } else {
                trashed.copyTo(target, overwrite = true)
                trashed.delete()
            }
        } catch (_: Throwable) {
            false
        }
        if (ok) {
            saveTrashIndex(_trashEntries.value.filterNot { it.id == item.id })
        }
        ok
    }

    suspend fun deleteTrashItemPermanently(item: TrashEntry): Boolean = withContext(Dispatchers.IO) {
        val ok = File(item.trashedPath).deleteRecursively()
        saveTrashIndex(_trashEntries.value.filterNot { it.id == item.id })
        ok
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        _trashEntries.value.forEach { File(it.trashedPath).deleteRecursively() }
        saveTrashIndex(emptyList())
    }

    suspend fun queryMediaStoreTrash(): List<MediaTrashItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
        val results = mutableListOf<MediaTrashItem>()
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.RELATIVE_PATH,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.MEDIA_TYPE
        )
        val selection = "${MediaStore.MediaColumns.IS_TRASHED} = 1"
        try {
            val bundle = android.os.Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            }
            context.contentResolver.query(uri, projection, bundle, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.RELATIVE_PATH)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val mime = cursor.getString(mimeCol) ?: "application/octet-stream"
                    val isVideo = cursor.getInt(typeCol) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO || mime.startsWith("video/")
                    val itemUri = if (isVideo) {
                        ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    } else if (mime.startsWith("image/")) {
                        ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    } else {
                        ContentUris.withAppendedId(uri, id)
                    }
                    results.add(
                        MediaTrashItem(
                            id = id,
                            contentUri = itemUri.toString(),
                            displayName = cursor.getString(nameCol) ?: "Trashed Item",
                            relativePath = cursor.getString(pathCol) ?: "",
                            size = cursor.getLong(sizeCol),
                            dateModifiedSec = cursor.getLong(dateCol),
                            mimeType = mime,
                            isVideo = isVideo
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        results.sortedByDescending { it.dateModifiedSec }
    }

    fun createRestoreMediaIntent(item: MediaTrashItem): PendingIntent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            MediaStore.createTrashRequest(
                context.contentResolver,
                listOf(Uri.parse(item.contentUri)),
                false
            )
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun scanResidualFiles(): List<ResidualItem> = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory()
        val found = mutableListOf<ResidualItem>()

        val thumbnailDirs = listOf(
            File(root, "DCIM/.thumbnails"),
            File(root, "Pictures/.thumbnails"),
            File(root, "Movies/.thumbnails")
        )
        for (dir in thumbnailDirs) {
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.take(150)?.forEach { f ->
                    if (f.isFile && f.length() > 1024L) {
                        found.add(
                            ResidualItem(
                                path = f.absolutePath,
                                name = f.name,
                                size = f.length(),
                                lastModified = f.lastModified(),
                                category = ResidualCategory.THUMBNAILS,
                                note = "Cached preview image in ${dir.name}"
                            )
                        )
                    }
                }
            }
        }

        val hiddenMediaDirs = listOf(
            File(root, "Android/media/com.whatsapp/WhatsApp/Media/.Statuses") to "WhatsApp cached status",
            File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent") to "WhatsApp sent image copy",
            File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent") to "WhatsApp sent video copy",
            File(root, "WhatsApp/Media/.Statuses") to "Legacy WhatsApp status"
        )
        for ((dir, label) in hiddenMediaDirs) {
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.take(100)?.forEach { f ->
                    if (f.isFile && f.length() > 0 && !f.name.startsWith(".nomedia")) {
                        found.add(
                            ResidualItem(
                                path = f.absolutePath,
                                name = f.name,
                                size = f.length(),
                                lastModified = f.lastModified(),
                                category = ResidualCategory.WHATSAPP_HIDDEN,
                                note = label
                            )
                        )
                    }
                }
            }
        }

        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)
        var visited = 0
        val tempExts = setOf("tmp", "temp", "bak", "cache", "chk", "old")
        while (queue.isNotEmpty() && visited < 4000 && found.size < 400) {
            val (dir, depth) = queue.removeFirst()
            visited++
            val children = try {
                dir.listFiles()
            } catch (_: Throwable) {
                null
            } ?: continue
            if (children.isEmpty() && depth > 1 && !dir.absolutePath.contains("/Android/")) {
                found.add(
                    ResidualItem(
                        path = dir.absolutePath,
                        name = dir.name,
                        size = 0L,
                        lastModified = dir.lastModified(),
                        category = ResidualCategory.EMPTY_FOLDER,
                        note = "Empty directory"
                    )
                )
            }
            for (f in children) {
                if (f.isDirectory) {
                    val abs = f.absolutePath
                    if (depth < 4 && !abs.contains("/Android/data") && !abs.contains("/Android/obb") && !abs.contains(".omnivault_trash")) {
                        queue.add(f to depth + 1)
                    }
                } else {
                    val ext = FileUtils.getExtension(f.name)
                    if (ext in tempExts || f.name.endsWith(".trashed", true)) {
                        found.add(
                            ResidualItem(
                                path = f.absolutePath,
                                name = f.name,
                                size = f.length(),
                                lastModified = f.lastModified(),
                                category = ResidualCategory.CACHE_TEMP,
                                note = "Temp/backup file (.$ext)"
                            )
                        )
                    }
                }
            }
        }
        found.sortedByDescending { it.size }
    }

    suspend fun recoverResidualCopy(item: ResidualItem): File? = withContext(Dispatchers.IO) {
        val src = File(item.path)
        if (!src.exists() || !src.isFile) return@withContext null
        val destDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "OmniVault_Recovered"
        ).apply { mkdirs() }
        val dst = File(destDir, "${System.currentTimeMillis()}_${src.name}")
        return@withContext try {
            src.copyTo(dst, overwrite = true)
            dst
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeDirSize(dir: File): Long {
        var total = 0L
        dir.walkTopDown().maxDepth(8).forEach { if (it.isFile) total += it.length() }
        return total
    }
}
