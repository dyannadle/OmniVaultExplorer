package com.omnivault.explorer.ui.components

import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileSource
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.tools.*
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun AiAutomationTab(onJumpToFolder: ((String) -> Unit)? = null) {
    var subTab by remember { mutableStateOf(0) } // 0 = Smart Search, 1 = Doc Assistant, 2 = Automation

    Column(modifier = Modifier.fillMaxSize().background(BgDeep)) {
        TabRow(selectedTabIndex = subTab, containerColor = SurfaceCard, contentColor = AccentCyan) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Smart Search", fontSize = 11.sp) })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Doc AI & Tags", fontSize = 11.sp) })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("Automation", fontSize = 11.sp) })
        }
        when (subTab) {
            0 -> NaturalLanguageSearchSection(onJumpToFolder)
            1 -> DocAssistantSection()
            2 -> AutomationBuilderSection()
        }
    }
}

@Composable
private fun NaturalLanguageSearchSection(onJumpToFolder: ((String) -> Unit)?) {
    val scope = rememberCoroutineScope()
    val root = remember { Environment.getExternalStorageDirectory().absolutePath }
    var query by remember { mutableStateOf("large videos over 50MB") }
    var searching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<FileEntry>>(emptyList()) }

    val parsed = remember(query) { NaturalLanguageSearch.parse(query) }
    val chips = remember(parsed) { parsed.describeChips() }

    val runSearch: () -> Unit = {
        scope.launch {
            searching = true
            results = withContext(Dispatchers.IO) {
                NaturalLanguageSearch.executeLocalSearch(root, parsed)
            }
            hasSearched = true
            searching = false
        }
    }

    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Natural-Language Local Search", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AccentCyan)
                    Text("100% offline parser — type plain English filters for type, size, date, folder & text.", fontSize = 11.sp, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("e.g. PDFs from last 7 days in Download", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(enabled = !searching && query.isNotBlank(), onClick = runSearch) {
                            Text(if (searching) "..." else "Find", fontSize = 12.sp)
                        }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "large videos over 50MB",
                            "PDFs from last 30 days in Download",
                            "APKs older than 14 days",
                            "images today",
                            "archives under 100MB"
                        ).forEach { ex ->
                            AssistChip(onClick = { query = ex }, label = { Text(ex, fontSize = 10.sp) })
                        }
                    }
                    if (chips.isNotEmpty()) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            chips.forEach { c ->
                                Surface(shape = RoundedCornerShape(999.dp), color = AccentCyan.copy(alpha = 0.16f)) {
                                    Text(c, fontSize = 10.sp, color = AccentCyan, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (searching) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentCyan) }
        }
        if (hasSearched && !searching) {
            item { Text("Matches (${results.size})", fontWeight = FontWeight.Bold, color = AccentGreen, fontSize = 13.sp) }
            if (results.isEmpty()) {
                item { Text("No local files matched those filters.", fontSize = 12.sp, color = TextSecondary) }
            }
            items(results, key = { it.path }) { f ->
                Surface(shape = RoundedCornerShape(12.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${FileUtils.formatBytes(f.size)} • ${f.path}", fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (onJumpToFolder != null) {
                            TextButton(onClick = { onJumpToFolder(File(f.path).parent ?: root) }) {
                                Text("Open", fontSize = 11.sp, color = AccentCyan)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocAssistantSection() {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val scope = rememberCoroutineScope()

    var docName by remember { mutableStateOf("IMG_invoice_2026 (1).txt") }
    var docText by remember {
        mutableStateOf(
            "Quarterly invoice summary for March 2026. Total bill amount is INR 14,500 paid via UPI. " +
                "Next renewal is scheduled for June 2026. Keep this receipt for annual tax filing."
        )
    }
    var question by remember { mutableStateOf("What is the total amount and renewal date?") }
    var summary by remember { mutableStateOf<DocumentSummaryResult?>(null) }
    var qa by remember { mutableStateOf<QaAnswerResult?>(null) }
    var meta by remember { mutableStateOf<SuggestedMetadata?>(null) }

    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Offline Document Assistant", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AccentViolet)
                    Text("Runs 100% locally via extractive scoring — zero network calls and no hallucinated answers.", fontSize = 11.sp, color = TextSecondary)
                    OutlinedTextField(value = docName, onValueChange = { docName = it }, label = { Text("Sample / File Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = docText, onValueChange = { docText = it }, label = { Text("Document Text (paste or inspect)") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = question, onValueChange = { question = it }, label = { Text("Ask a question about this text") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(modifier = Modifier.weight(1f), onClick = { summary = LocalOfflineAiProvider.summarize(docText, 3) }) {
                            Text("Summarize", fontSize = 11.sp)
                        }
                        Button(modifier = Modifier.weight(1f), onClick = { qa = LocalOfflineAiProvider.answerQuestion(docText, question, 3) }) {
                            Text("Ask Q&A", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = { meta = LocalOfflineAiProvider.suggestMetadata(docName, "Download", docText) }) {
                            Text("Tags", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        summary?.let { s ->
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = SurfaceCard, border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Summary (${s.wordCount} words • ~${s.estimatedReadMinutes} min read)", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 12.sp)
                        s.summarySentences.forEach { Text("• $it", fontSize = 11.sp, color = TextPrimary) }
                        if (s.topKeywords.isNotEmpty()) {
                            Text("Keywords: ${s.topKeywords.joinToString(", ")}", fontSize = 10.sp, color = AccentGreen)
                        }
                    }
                }
            }
        }
        qa?.let { q ->
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = SurfaceCard, border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f))) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Grounded Q&A Excerpts", fontWeight = FontWeight.Bold, color = AccentGreen, fontSize = 12.sp)
                        Text(q.confidenceNote, fontSize = 10.sp, color = TextSecondary)
                        q.matchingExcerpts.forEach { Text("“$it”", fontSize = 11.sp, color = TextPrimary) }
                    }
                }
            }
        }
        meta?.let { m ->
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = SurfaceCard, border = BorderStroke(1.dp, AccentViolet.copy(alpha = 0.5f))) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Suggested Clean Name & Tags", fontWeight = FontWeight.Bold, color = AccentViolet, fontSize = 12.sp)
                        Text("Clean name: ${m.suggestedCleanName}", fontSize = 11.sp, color = TextPrimary)
                        Text(m.reason, fontSize = 10.sp, color = TextSecondary)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            m.suggestedTags.forEach { t ->
                                AssistChip(
                                    onClick = {
                                        scope.launch {
                                            val samplePath = "${Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath}/$docName"
                                            val saved = app.organizationRepository.addTagToEntries(
                                                listOf(
                                                    FileEntry(
                                                        name = docName,
                                                        path = samplePath,
                                                        isDirectory = false,
                                                        size = docText.length.toLong(),
                                                        lastModified = System.currentTimeMillis(),
                                                        isHidden = docName.startsWith("."),
                                                        source = FileSource.LOCAL
                                                    )
                                                ),
                                                t
                                            )
                                            Toast.makeText(
                                                context,
                                                if (saved != null) "Saved tag #$saved" else "Tag invalid or already set",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    label = { Text("#$t", fontSize = 10.sp) }
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            CollapsibleGuideCard(
                title = "AI & OCR Providers (Honest Status)",
                bullets = AiProviderRegistry.listProviders().map { p ->
                    val badge = when (p.status) {
                        AiProviderStatus.READY_OFFLINE -> "✓ OFFLINE READY"
                        AiProviderStatus.NOT_BUNDLED -> "Not Bundled"
                        AiProviderStatus.REQUIRES_API_KEY -> "API Key Needed"
                        AiProviderStatus.REQUIRES_ENDPOINT -> "Endpoint Needed"
                    }
                    "${p.name} [$badge]" to p.description
                },
                initiallyExpanded = true,
                accent = AccentAmber
            )
        }
    }
}

@Composable
private fun AutomationBuilderSection() {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val store = app.automationRulesStore
    val rules by store.rules.collectAsState()
    val scope = rememberCoroutineScope()
    val root = remember { Environment.getExternalStorageDirectory().absolutePath }

    var previewPlan by remember { mutableStateOf<AutomationPlan?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newSource by remember { mutableStateOf("$root/Download") }
    var newFilter by remember { mutableStateOf("apks older than 30 days") }
    var newAction by remember { mutableStateOf(AutomationActionType.MOVE_TO_FOLDER) }
    var newTarget by remember { mutableStateOf("$root/Download/Old_APKs") }

    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.45f))) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Approval-First Automation Rules", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AccentAmber)
                    Text(
                        "Scheduled checks ONLY count matching files for your approval — OmniVault never moves or deletes files silently in the background.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showCreate = !showCreate }) {
                            Text(if (showCreate) "Cancel" else "New Rule", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { store.refreshPreviewCounts() }
                                Toast.makeText(context, "Refreshed dry-run approval counts", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("Scan Pending", fontSize = 11.sp) }
                    }
                    Text("Quick Presets:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentCyan)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AutomationRulesEngine.presetTemplates(root).forEach { preset ->
                            AssistChip(
                                onClick = {
                                    store.save(preset.copy(id = java.util.UUID.randomUUID().toString()))
                                    Toast.makeText(context, "Added rule: ${preset.name}", Toast.LENGTH_SHORT).show()
                                },
                                label = { Text(preset.name, fontSize = 10.sp) }
                            )
                        }
                    }
                }
            }
        }

        if (showCreate) {
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Rule Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = newSource, onValueChange = { newSource = it }, label = { Text("Source Folder") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = newFilter, onValueChange = { newFilter = it }, label = { Text("NL Filter (e.g. pdfs invoice)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AutomationActionType.entries.forEach { a ->
                                FilterChip(selected = newAction == a, onClick = { newAction = a }, label = { Text(a.label, fontSize = 10.sp) })
                            }
                        }
                        if (newAction != AutomationActionType.MOVE_TO_TRASH) {
                            OutlinedTextField(
                                value = newTarget,
                                onValueChange = { newTarget = it },
                                label = { Text(if (newAction == AutomationActionType.SUGGEST_TAG) "Tag (e.g. finance)" else "Destination Folder") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                store.save(
                                    AutomationRule(
                                        name = newName.ifBlank { "Custom Rule" },
                                        sourceFolder = newSource.trim(),
                                        queryFilter = newFilter.trim(),
                                        actionType = newAction,
                                        targetValue = newTarget.trim()
                                    )
                                )
                                newName = ""
                                showCreate = false
                            }
                        ) { Text("Save Rule") }
                    }
                }
            }
        }

        if (rules.isEmpty()) {
            item { Text("No automation rules yet. Tap a preset above or create a custom rule.", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(6.dp)) }
        }

        items(rules, key = { it.id }) { rule ->
            Surface(shape = RoundedCornerShape(14.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(rule.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                            Text("${rule.actionType.label} • \"${rule.queryFilter}\"", fontSize = 10.sp, color = AccentCyan)
                            Text(
                                "${rule.lastExecutedSummary}" + if (rule.pendingMatches > 0) " • ${rule.pendingMatches} awaiting approval" else "",
                                fontSize = 10.sp,
                                color = if (rule.pendingMatches > 0) AccentAmber else TextSecondary
                            )
                        }
                        IconButton(onClick = { store.delete(rule.id) }) {
                            Icon(Icons.Default.DeleteOutline, "Delete", tint = AccentRose)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = busyId != rule.id,
                            onClick = {
                                busyId = rule.id
                                scope.launch {
                                    val plan = withContext(Dispatchers.IO) { AutomationRulesEngine.buildPlan(rule) }
                                    store.save(rule.copy(pendingMatches = plan.items.size, lastPreviewAt = System.currentTimeMillis()))
                                    previewPlan = plan
                                    busyId = null
                                }
                            }
                        ) { Text("Preview & Approve", fontSize = 11.sp) }
                    }
                }
            }
        }
    }

    previewPlan?.let { plan ->
        AlertDialog(
            onDismissRequest = { previewPlan = null },
            containerColor = SurfaceCard,
            title = { Text("Approve Rule Plan (${plan.items.size})", color = AccentAmber, fontSize = 15.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${plan.rule.name}\nTotal: ${FileUtils.formatBytes(plan.totalBytes)}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimary)
                    if (plan.items.isEmpty()) {
                        Text("No files currently match this rule.", fontSize = 12.sp, color = TextSecondary)
                    } else {
                        plan.items.take(10).forEach { item ->
                            Text("• ${item.description}", fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (plan.items.size > 10) {
                            Text("...and ${plan.items.size - 10} more file(s)", fontSize = 10.sp, color = AccentCyan)
                        }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { previewPlan = null }) { Text("Cancel") } },
            confirmButton = {
                if (plan.items.isNotEmpty()) {
                    Button(onClick = {
                        val activePlan = plan
                        previewPlan = null
                        busyId = activePlan.rule.id
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                AutomationRulesEngine.executeApprovedPlan(
                                    activePlan,
                                    onTrashFile = { file ->
                                        kotlinx.coroutines.runBlocking {
                                            app.recoveryManager.moveToTrash(
                                                FileEntry(
                                                    name = file.name,
                                                    path = file.absolutePath,
                                                    isDirectory = false,
                                                    size = file.length(),
                                                    lastModified = file.lastModified(),
                                                    isHidden = file.name.startsWith("."),
                                                    source = FileSource.LOCAL
                                                )
                                            )
                                        }
                                    },
                                    onTagFile = { file, tag ->
                                        kotlinx.coroutines.runBlocking {
                                            app.organizationRepository.addTagToEntries(
                                                listOf(
                                                    FileEntry(
                                                        name = file.name,
                                                        path = file.absolutePath,
                                                        isDirectory = false,
                                                        size = file.length(),
                                                        lastModified = file.lastModified(),
                                                        isHidden = file.name.startsWith("."),
                                                        source = FileSource.LOCAL
                                                    )
                                                ),
                                                tag
                                            )
                                        }
                                    }
                                )
                            }
                            store.save(activePlan.rule.copy(pendingMatches = 0, lastExecutedSummary = res.summary))
                            Toast.makeText(context, res.summary, Toast.LENGTH_LONG).show()
                            busyId = null
                        }
                    }) { Text("Approve & Execute") }
                }
            }
        )
    }
}
