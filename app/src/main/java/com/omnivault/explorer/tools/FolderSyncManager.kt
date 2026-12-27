package com.omnivault.explorer.tools

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

data class SyncProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val sourcePath: String,
    val destPath: String,
    val intervalHours: Long = 12L,
    val deleteMissing: Boolean = false,
    val enabled: Boolean = true,
    val lastRunAt: Long = 0L,
    val lastStatus: String = "Never synced",
    val lastFilesCopied: Int = 0
)

class FolderSyncStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("omnivault_sync", Context.MODE_PRIVATE)
    private val _profiles = MutableStateFlow(load())
    val profiles: StateFlow<List<SyncProfile>> = _profiles.asStateFlow()

    private fun load(): List<SyncProfile> {
        val raw = prefs.getString("profiles_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                SyncProfile(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name", "Sync Job"),
                    sourcePath = o.optString("sourcePath"),
                    destPath = o.optString("destPath"),
                    intervalHours = o.optLong("intervalHours", 12L).coerceAtLeast(1L),
                    deleteMissing = o.optBoolean("deleteMissing", false),
                    enabled = o.optBoolean("enabled", true),
                    lastRunAt = o.optLong("lastRunAt", 0L),
                    lastStatus = o.optString("lastStatus", "Never synced"),
                    lastFilesCopied = o.optInt("lastFilesCopied", 0)
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun persist(list: List<SyncProfile>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("sourcePath", p.sourcePath)
                    put("destPath", p.destPath)
                    put("intervalHours", p.intervalHours)
                    put("deleteMissing", p.deleteMissing)
                    put("enabled", p.enabled)
                    put("lastRunAt", p.lastRunAt)
                    put("lastStatus", p.lastStatus)
                    put("lastFilesCopied", p.lastFilesCopied)
                }
            )
        }
        prefs.edit().putString("profiles_json", arr.toString()).apply()
        _profiles.value = list
        rescheduleWorker(list)
    }

    fun save(profile: SyncProfile) {
        val cur = _profiles.value.toMutableList()
        val idx = cur.indexOfFirst { it.id == profile.id }
        if (idx >= 0) cur[idx] = profile else cur.add(0, profile)
        persist(cur)
    }

    fun delete(id: String) {
        persist(_profiles.value.filterNot { it.id == id })
    }

    fun toggleEnabled(id: String, enabled: Boolean) {
        persist(_profiles.value.map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    fun rescheduleWorker(list: List<SyncProfile> = _profiles.value) {
        val wm = WorkManager.getInstance(context)
        val enabled = list.filter { it.enabled }
        if (enabled.isEmpty()) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val shortestHours = enabled.minOf { it.intervalHours }.coerceAtLeast(1L)
        val req = PeriodicWorkRequestBuilder<FolderSyncWorker>(shortestHours, TimeUnit.HOURS).build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    suspend fun runProfileNow(profile: SyncProfile): SyncProfile = withContext(Dispatchers.IO) {
        val srcDir = File(profile.sourcePath)
        val dstDir = File(profile.destPath)
        val updated = if (!srcDir.exists() || !srcDir.isDirectory) {
            profile.copy(lastRunAt = System.currentTimeMillis(), lastStatus = "Source folder not found", lastFilesCopied = 0)
        } else {
            runCatching {
                dstDir.mkdirs()
                var copied = 0
                var deleted = 0
                val srcRelSet = mutableSetOf<String>()
                srcDir.walkTopDown().forEach { f ->
                    if (f.absolutePath.contains(".omnivault_trash")) return@forEach
                    val rel = f.relativeTo(srcDir).path
                    if (rel.isEmpty()) return@forEach
                    srcRelSet.add(rel)
                    val target = File(dstDir, rel)
                    if (f.isDirectory) {
                        target.mkdirs()
                    } else {
                        val needsCopy = !target.exists() ||
                            target.length() != f.length() ||
                            f.lastModified() > target.lastModified() + 2000L
                        if (needsCopy) {
                            target.parentFile?.mkdirs()
                            f.copyTo(target, overwrite = true)
                            target.setLastModified(f.lastModified())
                            copied++
                        }
                    }
                }
                if (profile.deleteMissing) {
                    dstDir.walkBottomUp().forEach { f ->
                        if (f == dstDir) return@forEach
                        val rel = f.relativeTo(dstDir).path
                        if (rel !in srcRelSet) {
                            if (f.delete()) deleted++
                        }
                    }
                }
                val note = buildString {
                    append("OK • $copied copied")
                    if (deleted > 0) append(", $deleted pruned")
                }
                profile.copy(lastRunAt = System.currentTimeMillis(), lastStatus = note, lastFilesCopied = copied)
            }.getOrElse { err ->
                profile.copy(lastRunAt = System.currentTimeMillis(), lastStatus = "Error: ${err.message}", lastFilesCopied = 0)
            }
        }
        save(updated)
        updated
    }

    suspend fun runAllDue() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        for (p in _profiles.value) {
            if (!p.enabled) continue
            val intervalMs = p.intervalHours * 3600_000L
            if (now - p.lastRunAt >= intervalMs - 60_000L) {
                runProfileNow(p)
            }
        }
    }

    companion object {
        private const val WORK_NAME = "omnivault_folder_sync"
    }
}

class FolderSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            FolderSyncStore(applicationContext).runAllDue()
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}
