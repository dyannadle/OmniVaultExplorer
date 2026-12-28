package com.omnivault.explorer.tools

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class AutomationActionType(val label: String) {
    MOVE_TO_FOLDER("Move to Folder"),
    COPY_TO_FOLDER("Copy to Folder"),
    MOVE_TO_TRASH("Move to Trash"),
    SUGGEST_TAG("Suggest Tag")
}

data class AutomationRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val sourceFolder: String,
    val queryFilter: String,
    val actionType: AutomationActionType,
    val targetValue: String, // Destination folder path or #tag name
    val intervalHours: Long = 24L,
    val enabled: Boolean = true,
    val pendingMatches: Int = 0,
    val lastPreviewAt: Long = 0L,
    val lastExecutedSummary: String = "Not run yet"
)

data class AutomationPlanItem(
    val sourceFile: File,
    val description: String,
    val destinationFile: File? = null
)

data class AutomationPlan(
    val rule: AutomationRule,
    val items: List<AutomationPlanItem>,
    val totalBytes: Long,
    val createdAt: Long
)

data class AutomationExecutionResult(
    val succeeded: Int,
    val failed: Int,
    val summary: String,
    val errors: List<String>
)

/**
 * Pure-Kotlin Automation Engine with mandatory **Dry-Run Preview + Explicit Approval**.
 * Scheduled background checks only count matching items for approval — they never move
 * or delete user files silently without confirmation!
 */
object AutomationRulesEngine {

    fun buildPlan(
        rule: AutomationRule,
        nowMs: Long = System.currentTimeMillis(),
        maxItems: Int = 100
    ): AutomationPlan {
        val filter = NaturalLanguageSearch.parse(rule.queryFilter)
        val srcDir = File(rule.sourceFolder)
        if (!srcDir.exists() || !srcDir.isDirectory) {
            return AutomationPlan(rule, emptyList(), 0L, nowMs)
        }
        val candidates = srcDir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.endsWith(".ovtmp") && !it.name.startsWith(".omnivault") }
            .map { f ->
                com.omnivault.explorer.core.FileEntry(
                    name = f.name,
                    path = f.absolutePath,
                    isDirectory = false,
                    size = f.length(),
                    lastModified = f.lastModified(),
                    isHidden = f.name.startsWith("."),
                    source = com.omnivault.explorer.core.FileSource.LOCAL
                ) to f
            }
            .filter { (entry, _) -> NaturalLanguageSearch.matches(entry, filter, nowMs) }
            .take(maxItems)

        val items = candidates.map { (_, file) ->
            when (rule.actionType) {
                AutomationActionType.MOVE_TO_FOLDER -> {
                    val dst = File(rule.targetValue, file.name)
                    AutomationPlanItem(file, "Move → ${rule.targetValue}/${file.name}", dst)
                }
                AutomationActionType.COPY_TO_FOLDER -> {
                    val dst = File(rule.targetValue, file.name)
                    AutomationPlanItem(file, "Copy → ${rule.targetValue}/${file.name}", dst)
                }
                AutomationActionType.MOVE_TO_TRASH -> {
                    AutomationPlanItem(file, "Move to Trash: ${file.name}", null)
                }
                AutomationActionType.SUGGEST_TAG -> {
                    val tag = rule.targetValue.trim().trimStart('#').ifBlank { "auto" }
                    AutomationPlanItem(file, "Add tag #$tag to ${file.name}", null)
                }
            }
        }
        return AutomationPlan(
            rule = rule,
            items = items,
            totalBytes = items.sumOf { it.sourceFile.length() },
            createdAt = nowMs
        )
    }

    /** Executes a previously previewed plan ONLY after explicit user approval. */
    fun executeApprovedPlan(
        plan: AutomationPlan,
        onTrashFile: ((File) -> Boolean)? = null,
        onTagFile: ((File, String) -> Unit)? = null
    ): AutomationExecutionResult {
        var ok = 0
        var fail = 0
        val errs = mutableListOf<String>()

        for (item in plan.items) {
            try {
                when (plan.rule.actionType) {
                    AutomationActionType.MOVE_TO_FOLDER -> {
                        val dst = item.destinationFile ?: error("Missing destination")
                        if (dst.canonicalPath == item.sourceFile.canonicalPath) continue
                        dst.parentFile?.mkdirs()
                        val safeDst = resolveUnique(dst)
                        if (!item.sourceFile.renameTo(safeDst)) {
                            val tmp = File(safeDst.parentFile, "${safeDst.name}.ovtmp")
                            item.sourceFile.copyTo(tmp, overwrite = true)
                            if (!tmp.renameTo(safeDst)) {
                                tmp.copyTo(safeDst, overwrite = true)
                                tmp.delete()
                            }
                            if (!item.sourceFile.delete()) error("Copied but failed removing source")
                        }
                        ok++
                    }
                    AutomationActionType.COPY_TO_FOLDER -> {
                        val dst = item.destinationFile ?: error("Missing destination")
                        dst.parentFile?.mkdirs()
                        val safeDst = resolveUnique(dst)
                        val tmp = File(safeDst.parentFile, "${safeDst.name}.ovtmp")
                        item.sourceFile.copyTo(tmp, overwrite = true)
                        if (!tmp.renameTo(safeDst)) {
                            tmp.copyTo(safeDst, overwrite = true)
                            tmp.delete()
                        }
                        ok++
                    }
                    AutomationActionType.MOVE_TO_TRASH -> {
                        val moved = onTrashFile?.invoke(item.sourceFile) ?: false
                        if (moved) ok++ else { fail++; errs.add("${item.sourceFile.name}: trash handler failed") }
                    }
                    AutomationActionType.SUGGEST_TAG -> {
                        val tag = plan.rule.targetValue.trim().trimStart('#').ifBlank { "auto" }
                        onTagFile?.invoke(item.sourceFile, tag)
                        ok++
                    }
                }
            } catch (t: Throwable) {
                fail++
                errs.add("${item.sourceFile.name}: ${t.message ?: "error"}")
            }
        }
        val summary = if (fail == 0) "Approved & completed: $ok item(s)" else "Done: $ok ok, $fail failed"
        return AutomationExecutionResult(ok, fail, summary, errs)
    }

    private fun resolveUnique(desired: File): File {
        if (!desired.exists()) return desired
        val parent = desired.parentFile ?: return desired
        val base = desired.nameWithoutExtension
        val ext = desired.extension
        var n = 1
        while (n < 500) {
            val candName = if (ext.isNotEmpty()) "${base}_$n.$ext" else "${base}_$n"
            val cand = File(parent, candName)
            if (!cand.exists()) return cand
            n++
        }
        return desired
    }

    fun presetTemplates(rootPath: String): List<AutomationRule> = listOf(
        AutomationRule(
            name = "Archive Old APK Installers (>30d)",
            sourceFolder = "$rootPath/Download",
            queryFilter = "apks older than 30 days",
            actionType = AutomationActionType.MOVE_TO_FOLDER,
            targetValue = "$rootPath/Download/Old_APKs",
            intervalHours = 24L
        ),
        AutomationRule(
            name = "Move Large Downloaded Videos (>100MB)",
            sourceFolder = "$rootPath/Download",
            queryFilter = "videos over 100mb",
            actionType = AutomationActionType.MOVE_TO_FOLDER,
            targetValue = "$rootPath/Movies/From_Downloads",
            intervalHours = 24L
        ),
        AutomationRule(
            name = "Auto-Tag Finance PDFs (#finance)",
            sourceFolder = "$rootPath/Download",
            queryFilter = "pdfs invoice",
            actionType = AutomationActionType.SUGGEST_TAG,
            targetValue = "finance",
            intervalHours = 12L
        ),
        AutomationRule(
            name = "Review Old Screenshots (>60d)",
            sourceFolder = "$rootPath/Pictures/Screenshots",
            queryFilter = "images older than 60 days",
            actionType = AutomationActionType.MOVE_TO_TRASH,
            targetValue = "",
            intervalHours = 24L
        )
    )
}

class AutomationRulesStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("omnivault_automation", Context.MODE_PRIVATE)
    private val _rules = MutableStateFlow(load())
    val rules: StateFlow<List<AutomationRule>> = _rules.asStateFlow()

    private fun load(): List<AutomationRule> {
        val raw = prefs.getString("rules_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val act = AutomationActionType.entries.firstOrNull { it.name == o.optString("actionType") }
                    ?: AutomationActionType.SUGGEST_TAG
                AutomationRule(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name", "Rule"),
                    sourceFolder = o.optString("sourceFolder"),
                    queryFilter = o.optString("queryFilter"),
                    actionType = act,
                    targetValue = o.optString("targetValue"),
                    intervalHours = o.optLong("intervalHours", 24L).coerceAtLeast(1L),
                    enabled = o.optBoolean("enabled", true),
                    pendingMatches = o.optInt("pendingMatches", 0),
                    lastPreviewAt = o.optLong("lastPreviewAt", 0L),
                    lastExecutedSummary = o.optString("lastExecutedSummary", "Not run yet")
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun persist(list: List<AutomationRule>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("sourceFolder", r.sourceFolder)
                    put("queryFilter", r.queryFilter)
                    put("actionType", r.actionType.name)
                    put("targetValue", r.targetValue)
                    put("intervalHours", r.intervalHours)
                    put("enabled", r.enabled)
                    put("pendingMatches", r.pendingMatches)
                    put("lastPreviewAt", r.lastPreviewAt)
                    put("lastExecutedSummary", r.lastExecutedSummary)
                }
            )
        }
        prefs.edit().putString("rules_json", arr.toString()).apply()
        _rules.value = list
        rescheduleWorker(list)
    }

    fun save(rule: AutomationRule) {
        val cur = _rules.value.toMutableList()
        val idx = cur.indexOfFirst { it.id == rule.id }
        if (idx >= 0) cur[idx] = rule else cur.add(0, rule)
        persist(cur)
    }

    fun delete(id: String) {
        persist(_rules.value.filterNot { it.id == id })
    }

    fun refreshPreviewCounts() {
        val now = System.currentTimeMillis()
        val updated = _rules.value.map { r ->
            if (!r.enabled) r
            else {
                val plan = AutomationRulesEngine.buildPlan(r, now)
                r.copy(pendingMatches = plan.items.size, lastPreviewAt = now)
            }
        }
        persist(updated)
    }

    private fun rescheduleWorker(list: List<AutomationRule>) {
        val wm = WorkManager.getInstance(context)
        val enabled = list.filter { it.enabled }
        if (enabled.isEmpty()) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val shortest = enabled.minOf { it.intervalHours }.coerceAtLeast(1L)
        val req = PeriodicWorkRequestBuilder<AutomationPreviewWorker>(shortest, TimeUnit.HOURS).build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    companion object {
        private const val WORK_NAME = "omnivault_automation_preview"
    }
}

/** Background worker only refreshes dry-run approval counts — never mutates files unattended. */
class AutomationPreviewWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return runCatching {
            AutomationRulesStore(applicationContext).refreshPreviewCounts()
            Result.success()
        }.getOrElse { Result.retry() }
    }
}
