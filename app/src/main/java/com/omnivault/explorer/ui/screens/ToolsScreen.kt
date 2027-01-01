package com.omnivault.explorer.ui.screens

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.omnivault.explorer.BuildConfig
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.*
import com.omnivault.explorer.tools.*
import com.omnivault.explorer.ui.components.TagBadge
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ToolsScreen(
    initialTab: Int = 0,
    onJumpToFolder: ((String) -> Unit)? = null
) {
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }

    Column(modifier = Modifier.fillMaxSize().background(BgDeep)) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp)) {
            Text("Power Tools", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(10.dp))
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = SurfaceCard,
                contentColor = AccentCyan,
                edgePadding = 4.dp
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Storage", fontSize = 12.sp) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Root/System APKs", fontSize = 12.sp) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Shell", fontSize = 12.sp) })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Vault", fontSize = 12.sp) })
                Tab(selected = selectedTab == 4, onClick = { selectedTab = 4 }, text = { Text("Device & Net", fontSize = 12.sp) })
                Tab(selected = selectedTab == 5, onClick = { selectedTab = 5 }, text = { Text("Sync & Theme", fontSize = 12.sp) })
                Tab(selected = selectedTab == 6, onClick = { selectedTab = 6 }, text = { Text("Utilities", fontSize = 12.sp) })
                Tab(selected = selectedTab == 7, onClick = { selectedTab = 7 }, text = { Text("Network Hub", fontSize = 12.sp) })
                Tab(selected = selectedTab == 8, onClick = { selectedTab = 8 }, text = { Text("AI & Auto", fontSize = 12.sp) })
                Tab(selected = selectedTab == 9, onClick = { selectedTab = 9 }, text = { Text("Pro Monitor", fontSize = 12.sp) })
                Tab(selected = selectedTab == 10, onClick = { selectedTab = 10 }, text = { Text("Studio", fontSize = 12.sp) })
            }
        }

        when (selectedTab) {
            0 -> StorageAnalyzerTab(onJumpToFolder = onJumpToFolder)
            1 -> SystemApkManagerTab(onJumpToFolder = onJumpToFolder)
            2 -> ShellConsoleTab()
            3 -> EncryptedVaultTab(onJumpToFolder = onJumpToFolder)
            4 -> DeviceInfoTab()
            5 -> SyncAndThemeTab()
            6 -> com.omnivault.explorer.ui.components.UtilitiesPowerTab()
            7 -> com.omnivault.explorer.ui.components.NetworkHubTab()
            8 -> com.omnivault.explorer.ui.components.AiAutomationTab(onJumpToFolder = onJumpToFolder)
            9 -> com.omnivault.explorer.ui.components.ProUtilityHubTab()
            10 -> com.omnivault.explorer.ui.components.StudioAndExtrasTab(onJumpToFolder = onJumpToFolder)
        }
    }
}

@Composable
private fun StorageAnalyzerTab(onJumpToFolder: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val recovery = app.recoveryManager
    val scanDao = app.metadataDatabase.storageScanDao()
    val scanHistory by scanDao.observeHistory(20).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    var analysis by remember { mutableStateOf<StorageAnalysis?>(null) }
    var analyzing by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    var largeMinMb by remember { mutableStateOf(0) } // 0 = All, 10, 50, 100
    var exportNotice by remember { mutableStateOf<String?>(null) }

    val deviceStats = remember {
        runCatching {
            val st = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            val total = st.totalBytes
            val free = st.availableBytes
            Triple(total, (total - free).coerceAtLeast(0L), free)
        }.getOrNull()
    }

    suspend fun runScanAndRecord() {
        analyzing = true
        val res = StorageAnalyzer.analyze()
        analysis = res
        runCatching {
            scanDao.insert(
                com.omnivault.explorer.core.database.StorageScanHistoryEntity(
                    rootPath = res.rootPath,
                    totalScannedBytes = res.totalScannedBytes,
                    totalFiles = res.totalFiles,
                    duplicateGroups = res.duplicates.size,
                    reclaimableBytes = res.reclaimableDuplicateBytes,
                    emptyFolderCount = res.emptyFolders.size,
                    topCategory = res.categories.firstOrNull()?.label ?: "None",
                    durationMs = res.durationMs,
                    scannedAt = res.scannedAt
                )
            )
        }
        analyzing = false
    }

    fun exportReport(format: String) {
        val data = analysis ?: return
        scope.launch {
            val outResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "OmniVault_Reports"
                    ).apply { mkdirs() }
                    val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US)
                        .format(java.util.Date(data.scannedAt))
                    val file = File(dir, "storage_report_$stamp.$format")
                    val body = if (format == "csv") {
                        StorageIntelligence.exportCsv(data)
                    } else {
                        StorageIntelligence.exportJson(data)
                    }
                    file.writeText(body)
                    file
                }
            }
            outResult.onSuccess { file ->
                exportNotice = "Saved ${file.name} in Download/OmniVault_Reports/"
                Toast.makeText(context, "Exported ${file.name}", Toast.LENGTH_LONG).show()
            }.onFailure {
                Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val previousScan = remember(scanHistory, analysis) {
        val cur = analysis
        if (cur == null) scanHistory.firstOrNull()
        else scanHistory.firstOrNull { it.scannedAt < cur.scannedAt }
    }

    val filteredLargest = remember(analysis, largeMinMb) {
        val list = analysis?.largestFiles.orEmpty()
        if (largeMinMb <= 0) list
        else list.filter { it.size >= largeMinMb.toLong() * 1024L * 1024L }
    }

    val dateFmt = remember { java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale.US) }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Storage Overview Hero Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Storage Intelligence", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                            val subtitle = analysis?.let {
                                val delta = StorageIntelligence.computeStorageDeltaBytes(it.totalScannedBytes, previousScan?.totalScannedBytes)
                                val deltaText = delta?.let { d -> " • Δ ${StorageIntelligence.formatDeltaCompact(d)}" } ?: ""
                                "${it.totalFiles} files • ${FileUtils.formatBytes(it.totalScannedBytes)} • ${it.durationMs} ms$deltaText"
                            } ?: "Treemap, folders, duplicates, recommendations & exports"
                            Text(subtitle, fontSize = 11.sp, color = TextSecondary)
                        }
                        Button(enabled = !analyzing, onClick = { scope.launch { runScanAndRecord() } }) {
                            Text(if (analyzing) "Scanning..." else "Analyze", fontSize = 12.sp)
                        }
                    }

                    deviceStats?.let { (total, used, free) ->
                        val frac = if (total > 0L) (used.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        val barColor = when {
                            frac >= 0.9f -> AccentRose
                            frac >= 0.75f -> AccentAmber
                            else -> AccentCyan
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Device: ${FileUtils.formatBytes(used)} / ${FileUtils.formatBytes(total)}", fontSize = 11.sp, color = TextPrimary)
                                Text("${FileUtils.formatBytes(free)} free (${(frac * 100).toInt()}%)", fontSize = 11.sp, color = barColor, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)).background(BgDeep)
                            ) {
                                Box(modifier = Modifier.fillMaxWidth(frac).fillMaxHeight().background(barColor, RoundedCornerShape(999.dp)))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = !cleaning,
                            onClick = {
                                cleaning = true
                                scope.launch {
                                    val count = StorageAnalyzer.cleanEmptyFolders()
                                    cleaning = false
                                    Toast.makeText(
                                        context,
                                        if (count > 0) "Cleaned $count empty folder(s)!" else "No empty folders found.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    if (count > 0 && analysis != null) runScanAndRecord()
                                }
                            }
                        ) {
                            Text(if (cleaning) "Cleaning..." else "Clean Empty", fontSize = 11.sp)
                        }
                        OutlinedButton(enabled = analysis != null, onClick = { exportReport("csv") }) {
                            Text("Export CSV", fontSize = 11.sp)
                        }
                        OutlinedButton(enabled = analysis != null, onClick = { exportReport("json") }) {
                            Text("Export JSON", fontSize = 11.sp)
                        }
                    }

                    exportNotice?.let { msg ->
                        Text(msg, fontSize = 10.sp, color = AccentGreen)
                    }
                }
            }
        }

        if (analyzing) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentCyan) }
        }

        analysis?.let { data ->
            // Visual Storage Treemap
            item {
                com.omnivault.explorer.ui.components.StorageTreemapCard(
                    analysis = data,
                    onJumpToFolder = onJumpToFolder
                )
            }

            // Cleanup Recommendations
            if (data.recommendations.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Cleanup Recommendations", fontWeight = FontWeight.Bold, color = AccentAmber, fontSize = 14.sp)
                            data.recommendations.forEach { rec ->
                                val badgeColor = when (rec.severity) {
                                    RecommendationSeverity.HIGH -> AccentRose
                                    RecommendationSeverity.MEDIUM -> AccentAmber
                                    RecommendationSeverity.INFO -> AccentCyan
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = BgDeep,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(999.dp)).background(badgeColor))
                                        Column(Modifier.weight(1f)) {
                                            Text(rec.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                            Text(
                                                buildString {
                                                    append(rec.subtitle)
                                                    if (rec.estimatedBytes > 0L) append(" (~${FileUtils.formatBytes(rec.estimatedBytes)})")
                                                },
                                                fontSize = 10.sp,
                                                color = TextSecondary
                                            )
                                        }
                                        TextButton(onClick = {
                                            when (rec.actionType) {
                                                CleanupActionType.CLEAN_EMPTY_FOLDERS -> {
                                                    cleaning = true
                                                    scope.launch {
                                                        val removed = StorageAnalyzer.cleanEmptyFolders()
                                                        cleaning = false
                                                        Toast.makeText(context, "Cleaned $removed empty folder(s)", Toast.LENGTH_SHORT).show()
                                                        runScanAndRecord()
                                                    }
                                                }
                                                CleanupActionType.OPEN_FOLDER -> {
                                                    val p = rec.targetPath
                                                    if (!p.isNullOrBlank() && onJumpToFolder != null) onJumpToFolder(p)
                                                }
                                                CleanupActionType.REVIEW_DUPLICATES -> {
                                                    val idx = 1 + 1 + 1 + 1 + (if (data.folders.isNotEmpty()) 1 else 0)
                                                    scope.launch { listState.animateScrollToItem(idx) }
                                                }
                                                CleanupActionType.REVIEW_LARGE_FILES -> {
                                                    largeMinMb = 100
                                                    val dupCount = if (data.duplicates.isNotEmpty()) 1 + data.duplicates.size.coerceAtMost(25) else 0
                                                    val idx = 1 + 1 + 1 + 1 + (if (data.folders.isNotEmpty()) 1 else 0) + dupCount
                                                    scope.launch { listState.animateScrollToItem(idx) }
                                                }
                                            }
                                        }) {
                                            Text(rec.actionLabel, fontSize = 11.sp, color = AccentCyan)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Category Analysis
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceCard,
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Usage by Category", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 14.sp)
                        data.categories.forEach { cat ->
                            val frac = if (data.totalScannedBytes > 0) (cat.bytes.toFloat() / data.totalScannedBytes).coerceIn(0f, 1f) else 0f
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${cat.label} (${cat.count})", fontSize = 13.sp, color = TextPrimary)
                                    Text(
                                        "${FileUtils.formatBytes(cat.bytes)} (${(frac * 100).toInt()}%)",
                                        fontSize = 12.sp,
                                        color = TextSecondary
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(BgDeep)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .fillMaxHeight()
                                            .background(Color(cat.colorHex), RoundedCornerShape(999.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Top Folders Analysis
            if (data.folders.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Top Folders (${data.folders.size})", fontWeight = FontWeight.Bold, color = AccentViolet, fontSize = 14.sp)
                            data.folders.forEach { folder ->
                                val frac = if (data.totalScannedBytes > 0L) (folder.bytes.toFloat() / data.totalScannedBytes).coerceIn(0f, 1f) else 0f
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color(folder.colorHex))
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${folder.name} (${folder.fileCount})", fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${FileUtils.formatBytes(folder.bytes)} • ${(frac * 100).toInt()}%", fontSize = 11.sp, color = TextSecondary)
                                        }
                                        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)).background(BgDeep)) {
                                            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Color(folder.colorHex), RoundedCornerShape(999.dp)))
                                        }
                                    }
                                    if (onJumpToFolder != null && folder.name != "(Root files)" && folder.name != "(Other)") {
                                        TextButton(onClick = { onJumpToFolder(folder.path) }) {
                                            Text("Open", fontSize = 11.sp, color = AccentCyan)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Duplicate Files
            if (data.duplicates.isNotEmpty()) {
                item {
                    Text(
                        "Duplicate Files (${data.duplicates.size} groups • ${FileUtils.formatBytes(data.reclaimableDuplicateBytes)} reclaimable)",
                        fontWeight = FontWeight.Bold,
                        color = AccentAmber,
                        fontSize = 14.sp
                    )
                }
                items(data.duplicates.take(25), key = { it.hash }) { group ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceCard,
                        border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "${group.files.size} identical copies • ${FileUtils.formatBytes(group.sizeEach)} each",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentAmber
                            )
                            group.files.forEachIndexed { idx, file ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(file.name, fontSize = 13.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(file.path, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (idx > 0) {
                                        TextButton(onClick = {
                                            scope.launch {
                                                val ok = recovery.moveToTrash(file)
                                                Toast.makeText(context, if (ok) "Moved duplicate to Recycle Bin" else "Failed", Toast.LENGTH_SHORT).show()
                                                runScanAndRecord()
                                            }
                                        }) {
                                            Text("Trash", color = AccentRose, fontSize = 12.sp)
                                        }
                                    } else {
                                        Text("Keep", color = AccentGreen, fontSize = 11.sp, modifier = Modifier.padding(end = 8.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Largest Files with filter chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Largest Files (${filteredLargest.size})", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "All", 10 to ">10 MB", 50 to ">50 MB", 100 to ">100 MB").forEach { (mb, label) ->
                            FilterChip(
                                selected = largeMinMb == mb,
                                onClick = { largeMinMb = mb },
                                label = { Text(label, fontSize = 10.sp) }
                            )
                        }
                    }
                }
            }
            items(filteredLargest, key = { it.path }) { f ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceCard, RoundedCornerShape(12.dp))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(f.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(f.path, color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(FileUtils.formatBytes(f.size), color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    TextButton(onClick = {
                        scope.launch {
                            val ok = recovery.moveToTrash(f)
                            Toast.makeText(context, if (ok) "Moved to Recycle Bin" else "Failed", Toast.LENGTH_SHORT).show()
                            if (ok) runScanAndRecord()
                        }
                    }) {
                        Text("Trash", color = AccentRose, fontSize = 11.sp)
                    }
                }
            }
        }

        // Scan History (Room persisted)
        if (scanHistory.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceCard,
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Scan History (${scanHistory.size})", fontWeight = FontWeight.Bold, color = AccentGreen, fontSize = 14.sp)
                            TextButton(onClick = { scope.launch { scanDao.clearAll() } }) {
                                Text("Clear", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                        scanHistory.take(8).forEachIndexed { idx, row ->
                            val older = scanHistory.getOrNull(idx + 1)
                            val delta = StorageIntelligence.computeStorageDeltaBytes(row.totalScannedBytes, older?.totalScannedBytes)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(BgDeep, RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${dateFmt.format(java.util.Date(row.scannedAt))} • ${row.topCategory}",
                                        fontSize = 12.sp,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        "${row.totalFiles} files • ${row.duplicateGroups} dup groups • ${row.emptyFolderCount} empty",
                                        fontSize = 10.sp,
                                        color = TextSecondary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(FileUtils.formatBytes(row.totalScannedBytes), fontSize = 11.sp, color = AccentCyan, fontWeight = FontWeight.Bold)
                                    delta?.let {
                                        Text(
                                            StorageIntelligence.formatDeltaCompact(it),
                                            fontSize = 10.sp,
                                            color = if (it > 0L) AccentAmber else if (it < 0L) AccentGreen else TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemApkManagerTab(onJumpToFolder: ((String) -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<AppInfoEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var filter by remember { mutableStateOf(AppFilter.SYSTEM) }
    var query by remember { mutableStateOf("") }
    var refreshTick by remember { mutableStateOf(0) }
    var privilege by remember { mutableStateOf(ApkManager.detectPrivilegeMode()) }
    var selectedApp by remember { mutableStateOf<AppInfoEntry?>(null) }
    var selectedPkgs by remember { mutableStateOf(setOf<String>()) }
    var backupBeforeUninstall by remember { mutableStateOf(true) }
    var lastResultBanner by remember { mutableStateOf<String?>(null) }
    var batchBusy by remember { mutableStateOf(false) }

    LaunchedEffect(refreshTick) {
        loading = true
        privilege = ApkManager.detectPrivilegeMode()
        apps = ApkManager.listInstalledApps(context, includeSystem = true, includeUninstalled = true)
        loading = false
    }

    val filtered = remember(apps, filter, query) {
        val q = query.trim().lowercase()
        apps.filter { app ->
            val matchFilter = when (filter) {
                AppFilter.ALL -> app.isInstalledForUser
                AppFilter.USER -> !app.isSystemApp && app.isInstalledForUser
                AppFilter.SYSTEM -> app.isSystemApp && app.isInstalledForUser
                AppFilter.DISABLED -> !app.isEnabled && app.isInstalledForUser
                AppFilter.UNINSTALLED -> !app.isInstalledForUser
            }
            val matchQuery = q.isEmpty() || app.appName.lowercase().contains(q) || app.packageName.lowercase().contains(q) || app.partitionTag.lowercase().contains(q)
            matchFilter && matchQuery
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
            com.omnivault.explorer.ui.components.CollapsibleGuideCard(
                title = "How System/Root APK Uninstaller Works",
                bullets = listOf(
                    "User 0 Uninstall (Recommended)" to "Removes ANY system bloatware for your user via Shizuku (no root) or Root. Fully reversible with 'Restore / Reinstall'!",
                    "Hard Remove (Root su only)" to "Backs up the APK to Download/OmniVault_APKs/Backups, attempts partition RW remount, and deletes the APK folder from /system, /product, or /vendor.",
                    "Freeze vs Uninstall" to "Freezing disables the app cleanly without removing it. Avoid touching red 'CORE' packages (can cause bootloops)."
                ),
                initiallyExpanded = false,
                accent = AccentAmber
            )
        }
        // Privilege status banner
        Surface(
            color = when (privilege) {
                PrivilegeMode.ROOT -> AccentGreen.copy(alpha = 0.14f)
                PrivilegeMode.SHIZUKU -> AccentCyan.copy(alpha = 0.14f)
                PrivilegeMode.STANDARD -> AccentAmber.copy(alpha = 0.12f)
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Power Mode: ${privilege.label}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = when (privilege) {
                            PrivilegeMode.ROOT -> AccentGreen
                            PrivilegeMode.SHIZUKU -> AccentCyan
                            PrivilegeMode.STANDARD -> AccentAmber
                        }
                    )
                    Text(
                        when (privilege) {
                            PrivilegeMode.ROOT -> "Full root uninstall, hard-delete system APKs, freeze, clear data & restore enabled."
                            PrivilegeMode.SHIZUKU -> "No-root ADB power: uninstall/freeze/restore ANY system app for user 0!"
                            PrivilegeMode.STANDARD -> "Authorize Shizuku (Access tab) or grant Root (su) to uninstall system APKs."
                        },
                        fontSize = 10.sp,
                        color = TextSecondary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                val f = ApkManager.exportAppsListCsv(apps)
                                Toast.makeText(
                                    context,
                                    if (f != null) "Exported ${apps.size} apps to Download/OmniVault_APKs/${f.name}" else "Export failed",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Download, "Export CSV", tint = AccentGreen, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { refreshTick++ }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = AccentCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Search & filters
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search app name, package, or partition (PRIV-APP, PRODUCT)...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") }
                    }
                }
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AppFilter.entries.forEach { f ->
                    val active = filter == f
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) AccentBlue else SurfaceCard,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (active) AccentCyan else BorderSubtle),
                        modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable { filter = f; selectedPkgs = emptySet() }
                    ) {
                        Text(
                            f.label,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) Color.White else TextSecondary,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Batch Action Bar
        if (selectedPkgs.isNotEmpty()) {
            Surface(color = Color(0xFF0C3554), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${selectedPkgs.size} selected", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Button(
                        enabled = !batchBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRose, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        onClick = {
                            batchBusy = true
                            val targets = apps.filter { it.packageName in selectedPkgs }
                            scope.launch {
                                var ok = 0
                                targets.forEach { app ->
                                    val mode = if (app.isSystemApp && ApkManager.isRootAvailable()) UninstallMode.ROOT_HARD_REMOVE else UninstallMode.USER_0
                                    if (ApkManager.uninstallApp(context, app, mode, backupBeforeUninstall).success) ok++
                                }
                                lastResultBanner = "Batch uninstall finished: $ok/${targets.size} succeeded."
                                selectedPkgs = emptySet()
                                batchBusy = false
                                refreshTick++
                            }
                        }
                    ) { Text(if (batchBusy) "Working..." else "Uninstall All", fontSize = 11.sp) }
                    OutlinedButton(
                        enabled = !batchBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        onClick = {
                            batchBusy = true
                            val targets = apps.filter { it.packageName in selectedPkgs }
                            scope.launch {
                                var ok = 0
                                targets.forEach { app ->
                                    if (ApkManager.setAppEnabled(app.packageName, enabled = false).success) ok++
                                }
                                lastResultBanner = "Froze/disabled $ok/${targets.size} app(s)."
                                selectedPkgs = emptySet()
                                batchBusy = false
                                refreshTick++
                            }
                        }
                    ) { Text("Freeze", fontSize = 11.sp) }
                    TextButton(onClick = { selectedPkgs = emptySet() }) { Text("Cancel", fontSize = 11.sp) }
                }
            }
        }

        lastResultBanner?.let { msg ->
            Surface(color = BgDeep, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), shape = RoundedCornerShape(8.dp)) {
                Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(msg, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = AccentGreen, modifier = Modifier.weight(1f))
                    IconButton(onClick = { lastResultBanner = null }, modifier = Modifier.size(22.dp)) {
                        Icon(Icons.Default.Close, null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentCyan)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val checked = app.packageName in selectedPkgs
                    AppManagerRow(
                        app = app,
                        checked = checked,
                        onToggleCheck = {
                            selectedPkgs = if (checked) selectedPkgs - app.packageName else selectedPkgs + app.packageName
                        },
                        onClick = { selectedApp = app }
                    )
                }
            }
        }
    }

    selectedApp?.let { app ->
        AppPowerDialog(
            app = app,
            privilege = privilege,
            backupBeforeUninstall = backupBeforeUninstall,
            onBackupToggle = { backupBeforeUninstall = it },
            onActionDone = { msg ->
                lastResultBanner = msg
                Toast.makeText(context, msg.take(120), Toast.LENGTH_LONG).show()
                selectedApp = null
                refreshTick++
            },
            onOpenFolder = onJumpToFolder?.let { cb ->
                {
                    val parent = File(app.apkPath).parent
                    if (!parent.isNullOrBlank()) {
                        selectedApp = null
                        cb(parent)
                    }
                }
            },
            onDismiss = { selectedApp = null }
        )
    }
}

@Composable
private fun AppManagerRow(
    app: AppInfoEntry,
    checked: Boolean,
    onToggleCheck: () -> Unit,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val iconBmp = remember(app.packageName) {
        runCatching { ApkManager.loadAppIcon(context, app.packageName)?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (checked) Color(0xFF0C3554) else SurfaceCard)
            .border(1.dp, if (checked) AccentCyan else if (app.isCriticalSystem) AccentRose.copy(alpha = 0.45f) else BorderSubtle, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggleCheck() }, modifier = Modifier.size(30.dp))
        Spacer(Modifier.width(6.dp))
        if (iconBmp != null) {
            Image(bitmap = iconBmp, contentDescription = app.appName, modifier = Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)))
        } else {
            Icon(Icons.Default.Android, null, tint = if (app.isSystemApp) AccentAmber else AccentGreen, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(app.appName, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.packageName, color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                TagBadge(app.partitionTag, if (app.isSystemApp) AccentAmber else AccentGreen)
                if (!app.isInstalledForUser) TagBadge("REMOVED", AccentRose)
                else if (!app.isEnabled) TagBadge("FROZEN", AccentViolet)
                if (app.isCriticalSystem) TagBadge("CORE", AccentRose)
                Text(FileUtils.formatBytes(app.apkSize), color = AccentCyan, fontSize = 10.sp)
            }
        }
        Icon(Icons.Default.ChevronRight, null, tint = TextSecondary)
    }
}

@Composable
private fun AppPowerDialog(
    app: AppInfoEntry,
    privilege: PrivilegeMode,
    backupBeforeUninstall: Boolean,
    onBackupToggle: (Boolean) -> Unit,
    onActionDone: (String) -> Unit,
    onOpenFolder: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.appName, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${app.packageName} • ${privilege.label}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = AccentCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (app.isCriticalSystem) {
                    Surface(color = AccentRose.copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp), border = androidx.compose.foundation.BorderStroke(1.dp, AccentRose)) {
                        Text(
                            "⚠ WARNING: Core Android system package! Removing this may cause crashes or a bootloop.",
                            color = AccentRose,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                Text("Version: ${app.versionName} (${app.versionCode}) • UID ${app.uid} • SDK ${app.minSdk}–${app.targetSdk}", fontSize = 11.sp, color = TextSecondary)
                Text("APK: ${app.apkPath}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = TextSecondary)
                Text("Size: ${FileUtils.formatBytes(app.apkSize)} • ${app.permissionsCount} permissions", fontSize = 11.sp, color = AccentCyan)

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Backup APK before uninstall", fontSize = 12.sp, color = TextPrimary)
                    Switch(checked = backupBeforeUninstall, onCheckedChange = onBackupToggle)
                }

                HorizontalDivider(color = BorderSubtle)

                if (!app.isInstalledForUser) {
                    Button(
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = ApkManager.restoreApp(app.packageName)
                                onActionDone("Restore ${app.packageName}: ${res.output.ifBlank { if (res.success) "Success" else "Failed" }}")
                            }
                        }
                    ) { Text("Restore / Reinstall System App") }
                } else {
                    Button(
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRose, contentColor = Color.White),
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = ApkManager.uninstallApp(context, app, UninstallMode.USER_0, backupBeforeUninstall)
                                onActionDone("Uninstall (${res.usedMode.label}): ${res.output.ifBlank { if (res.success) "Success" else "Failed" }}")
                            }
                        }
                    ) { Text(if (app.isSystemApp) "Uninstall System App (User 0)" else "Uninstall App") }

                    if (app.isSystemApp) {
                        OutlinedButton(
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = ApkManager.uninstallApp(context, app, UninstallMode.ROOT_HARD_REMOVE, backupBeforeUninstall)
                                    onActionDone("Hard Remove (${res.usedMode.label}): ${res.output}")
                                }
                            }
                        ) { Text("Hard Remove System APK (Root su)", color = AccentRose, fontSize = 12.sp) }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = ApkManager.setAppEnabled(app.packageName, !app.isEnabled)
                                    onActionDone("${if (app.isEnabled) "Freeze" else "Enable"}: ${res.output.ifBlank { if (res.success) "Done" else "Failed" }}")
                                }
                            }
                        ) { Text(if (app.isEnabled) "Freeze" else "Enable", fontSize = 12.sp) }
                        OutlinedButton(
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = ApkManager.forceStop(app.packageName)
                                    onActionDone("Force stop: ${res.output.ifBlank { if (res.success) "Stopped" else "Failed" }}")
                                }
                            }
                        ) { Text("Force Stop", fontSize = 12.sp) }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = ApkManager.clearAppData(app.packageName)
                                    onActionDone("Clear data: ${res.output.ifBlank { if (res.success) "Cleared" else "Failed" }}")
                                }
                            }
                        ) { Text("Clear Data", fontSize = 12.sp) }
                        OutlinedButton(
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch {
                                    val dst = ApkManager.extractApk(app)
                                    Toast.makeText(context, if (dst != null) "Saved to Download/OmniVault_APKs" else "Extract failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) { Text("Backup APK", fontSize = 12.sp) }
                    }
                    OutlinedButton(
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = SplitApkManager.extractInstalledApp(context, app.packageName)
                                busy = false
                                res.onSuccess { outFile ->
                                    Toast.makeText(context, "Extracted ${outFile.name} to Download/OmniVault_APKs", Toast.LENGTH_LONG).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, "Bundle extract failed: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    ) { Text("Extract Full Bundle (.apk / Split .apks)", fontSize = 11.sp) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (onOpenFolder != null && app.apkPath.isNotEmpty()) {
                        TextButton(modifier = Modifier.weight(1f), onClick = onOpenFolder) {
                            Text("Open APK Folder", fontSize = 11.sp)
                        }
                    }
                    TextButton(modifier = Modifier.weight(1f), onClick = { FileUtils.openAppDetailsSettings(context, app.packageName) }) {
                        Text("Android App Info", fontSize = 11.sp)
                    }
                }

                if (app.permissions.isNotEmpty()) {
                    HorizontalDivider(color = BorderSubtle)
                    Text("Permissions (${app.permissions.size}):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentAmber)
                    app.permissions.take(20).forEach { p ->
                        Text("• ${p.substringAfterLast('.')}", fontSize = 10.sp, color = TextSecondary)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun ShellConsoleTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cmd by remember { mutableStateOf("id && uname -a") }
    var useRoot by remember { mutableStateOf(ApkManager.isRootAvailable()) }
    var output by remember { mutableStateOf("Ready. Privilege: ${ApkManager.detectPrivilegeMode().label}\n") }
    var running by remember { mutableStateOf(false) }

    val presets = listOf(
        "id & OS" to "id && getprop ro.build.version.release && uname -a",
        "Disk" to "df -h",
        "Sys APKs" to "pm list packages -s | head -n 50",
        "User APKs" to "pm list packages -3",
        "Removed" to "pm list packages -u | head -n 50",
        "IP Addr" to "ip addr show",
        "Mounts" to "mount | head -n 40",
        "/system/app" to "ls -la /system/app"
    )

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Shell / Root Console", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 16.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Use su", fontSize = 11.sp, color = TextSecondary)
                Switch(checked = useRoot, onCheckedChange = { useRoot = it })
            }
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.forEach { (label, command) ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SurfaceCard,
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { cmd = command }
                ) {
                    Text(label, fontSize = 11.sp, color = AccentCyan, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = cmd,
                onValueChange = { cmd = it },
                placeholder = { Text("Enter shell command...") },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = !running && cmd.isNotBlank(),
                onClick = {
                    val toRun = cmd.trim()
                    running = true
                    scope.launch {
                        val res = ApkManager.runShellCommand(toRun, preferRoot = useRoot)
                        output += "\n$ [${res.usedMode.label}] $toRun\n${res.output.ifBlank { "(exit ${res.exitCode})" }}\n"
                        running = false
                    }
                }
            ) { Text(if (running) "..." else "Run") }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF030712), RoundedCornerShape(12.dp))
                .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                .verticalScroll(rememberScrollState())
                .padding(10.dp)
        ) {
            Text(output, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = AccentGreen)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { FileUtils.copyToClipboard(context, "Shell Output", output) }) { Text("Copy Output") }
            TextButton(onClick = { output = "Cleared.\n" }) { Text("Clear", color = AccentRose) }
        }
    }
}

@Composable
private fun EncryptedVaultTab(onJumpToFolder: ((String) -> Unit)?) {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val secStore = app.vaultSecurityStore
    val sec by secStore.state.collectAsState()
    val scope = rememberCoroutineScope()

    val bioStatus = remember { BiometricAuthHelper.availabilityStatus(context) }
    val bioReady = remember { BiometricAuthHelper.canAuthenticate(context) }

    var files by remember { mutableStateOf(FileVaultManager.listEncryptedFiles()) }
    var decryptTarget by remember { mutableStateOf<File?>(null) }
    var deleteTarget by remember { mutableStateOf<File?>(null) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    var pinEntry by remember { mutableStateOf("") }
    var lockMsg by remember { mutableStateOf<String?>(null) }
    var showPinSetup by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    DisposableEffect(sec.autoLockOnLeave) {
        onDispose {
            if (sec.autoLockOnLeave) {
                secStore.lockNow()
            }
        }
    }

    // Lock gate when PIN or biometric lock is enabled and vault is currently locked
    if (sec.isLockActive && !sec.isUnlocked) {
        val now = System.currentTimeMillis()
        val lockedOut = sec.isLockedOut(now)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDeep)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.Lock, null, tint = AccentViolet, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(10.dp))
            Text("Vault Locked", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text(
                if (sec.keystoreReady) "Protected by Android Keystore AES-256-GCM" else "Protected by salted PBKDF2 PIN",
                fontSize = 11.sp,
                color = AccentCyan
            )
            Spacer(Modifier.height(16.dp))

            if (sec.hasPin) {
                OutlinedTextField(
                    value = pinEntry,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pinEntry = it },
                    label = { Text("Enter Vault PIN (digits)") },
                    singleLine = true,
                    enabled = !lockedOut,
                    modifier = Modifier.fillMaxWidth(0.85f)
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    enabled = !lockedOut && pinEntry.length >= 4,
                    onClick = {
                        secStore.unlockWithPin(pinEntry)
                            .onSuccess {
                                pinEntry = ""
                                lockMsg = null
                                files = FileVaultManager.listEncryptedFiles()
                            }
                            .onFailure { err ->
                                pinEntry = ""
                                lockMsg = err.message
                            }
                    },
                    modifier = Modifier.fillMaxWidth(0.85f)
                ) {
                    Text(if (lockedOut) "Cooldown (${sec.remainingLockSec()}s)" else "Unlock with PIN")
                }
            }

            if (sec.biometricEnabled) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    enabled = bioReady,
                    onClick = {
                        BiometricAuthHelper.promptUnlock(
                            context = context,
                            onSuccess = {
                                secStore.markUnlockedByBiometric()
                                lockMsg = null
                                files = FileVaultManager.listEncryptedFiles()
                            },
                            onError = { lockMsg = it }
                        )
                    },
                    modifier = Modifier.fillMaxWidth(0.85f)
                ) {
                    Icon(Icons.Default.Fingerprint, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (bioReady) "Unlock with Biometric" else bioStatus, fontSize = 12.sp)
                }
            }

            lockMsg?.let { msg ->
                Spacer(Modifier.height(10.dp))
                Text(msg, color = AccentRose, fontSize = 12.sp)
            }
        }
        return
    }

    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            InfoCard("Vault Security & Lock (Phase 6)") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (sec.keystoreReady) "✓ Hardware Keystore Active" else "Software Keystore Fallback",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (sec.keystoreReady) AccentGreen else AccentAmber
                    )
                    if (sec.isLockActive) {
                        TextButton(onClick = { secStore.lockNow() }) {
                            Icon(Icons.Default.Lock, null, modifier = Modifier.size(14.dp), tint = AccentViolet)
                            Spacer(Modifier.width(4.dp))
                            Text("Lock Now", fontSize = 11.sp, color = AccentViolet)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { newPin = ""; confirmPin = ""; showPinSetup = true }
                    ) {
                        Text(if (sec.hasPin) "Change PIN" else "Set Vault PIN", fontSize = 11.sp)
                    }
                    if (sec.hasPin) {
                        OutlinedButton(onClick = {
                            secStore.clearPin()
                            Toast.makeText(context, "Vault PIN removed", Toast.LENGTH_SHORT).show()
                        }) { Text("Remove PIN", fontSize = 11.sp, color = AccentRose) }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Biometric Unlock", fontSize = 12.sp, color = TextPrimary)
                        Text(bioStatus, fontSize = 10.sp, color = if (bioReady) AccentGreen else TextSecondary)
                    }
                    Switch(
                        checked = sec.biometricEnabled,
                        enabled = bioReady || sec.biometricEnabled,
                        onCheckedChange = { secStore.setBiometricEnabled(it) }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Screen Privacy (FLAG_SECURE)", fontSize = 12.sp, color = TextPrimary)
                        Text("Blocks screenshots & screen recording app-wide", fontSize = 10.sp, color = TextSecondary)
                    }
                    Switch(checked = sec.flagSecureEnabled, onCheckedChange = { secStore.setFlagSecureEnabled(it) })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-Lock on Tab Leave", fontSize = 12.sp, color = TextPrimary)
                        Text("Re-locks Vault whenever you switch away", fontSize = 10.sp, color = TextSecondary)
                    }
                    Switch(checked = sec.autoLockOnLeave, onCheckedChange = { secStore.setAutoLockOnLeave(it) })
                }
            }
        }
        item {
            com.omnivault.explorer.ui.components.CollapsibleGuideCard(
                title = "AES-256-GCM File Vault (OVAULT2)",
                bullets = listOf(
                    "Hardened encryption" to "New files use OVAULT2 (PBKDF2-HMAC-SHA256 100k iterations + AES-256-GCM + atomic temp write). Legacy OVAULT1 files remain 100% decryptable.",
                    "Zero plaintext storage" to "Your Vault PIN is stored only as a salted PBKDF2 hash wrapped by Android Keystore when available. Failed attempts trigger automatic cooldown."
                ),
                initiallyExpanded = false,
                accent = AccentViolet
            )
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Encrypted Files (${files.size})", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 15.sp)
                Row {
                    onJumpToFolder?.let { cb ->
                        TextButton(onClick = { cb(FileVaultManager.getVaultDir().absolutePath) }) { Text("Open Folder", fontSize = 11.sp) }
                    }
                    IconButton(onClick = { files = FileVaultManager.listEncryptedFiles() }) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = AccentCyan)
                    }
                }
            }
        }
        if (files.isEmpty()) {
            item {
                Text(
                    "No encrypted files yet. Open any file in the Files tab and choose 'Encrypt (AES-256 Vault)'.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(8.dp)
                )
            }
        } else {
            items(files, key = { it.absolutePath }) { f ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceCard, RoundedCornerShape(14.dp))
                        .border(1.dp, AccentViolet.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Lock, null, tint = AccentViolet, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(f.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${FileUtils.formatBytes(f.length())} • ${FileUtils.formatDate(f.lastModified())}", color = TextSecondary, fontSize = 10.sp)
                    }
                    Button(
                        onClick = { password = ""; decryptTarget = f },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("Decrypt", fontSize = 11.sp) }
                    IconButton(onClick = { deleteTarget = f }) {
                        Icon(Icons.Default.DeleteOutline, "Delete", tint = AccentRose)
                    }
                }
            }
        }
    }

    if (showPinSetup) {
        AlertDialog(
            onDismissRequest = { showPinSetup = false },
            containerColor = SurfaceCard,
            title = { Text(if (sec.hasPin) "Change Vault PIN" else "Set Vault PIN", color = AccentViolet, fontSize = 15.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) newPin = it },
                        label = { Text("New PIN (4–12 digits)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) confirmPin = it },
                        label = { Text("Confirm PIN") },
                        singleLine = true
                    )
                }
            },
            dismissButton = { TextButton(onClick = { showPinSetup = false }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    enabled = newPin.length >= 4 && newPin == confirmPin,
                    onClick = {
                        secStore.setPin(newPin)
                            .onSuccess {
                                showPinSetup = false
                                Toast.makeText(context, "Vault PIN saved securely", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure {
                                Toast.makeText(context, it.message ?: "Invalid PIN", Toast.LENGTH_SHORT).show()
                            }
                    }
                ) { Text("Save PIN") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = SurfaceCard,
            title = { Text("Delete Encrypted File?", color = AccentRose, fontSize = 15.sp) },
            text = { Text("Permanently remove '${target.name}'? Encrypted files cannot be recovered without another copy.", fontSize = 12.sp, color = TextSecondary) },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRose),
                    onClick = {
                        runCatching { target.delete() }
                        deleteTarget = null
                        files = FileVaultManager.listEncryptedFiles()
                    }
                ) { Text("Delete") }
            }
        )
    }

    decryptTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { decryptTarget = null },
            containerColor = SurfaceCard,
            title = { Text("Decrypt ${target.name}", color = AccentViolet, fontSize = 15.sp) },
            text = {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Enter Vault Password") },
                    singleLine = true
                )
            },
            dismissButton = { TextButton(onClick = { decryptTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    enabled = !busy && password.isNotEmpty(),
                    onClick = {
                        busy = true
                        scope.launch {
                            val res = FileVaultManager.decryptFile(target, password)
                            busy = false
                            decryptTarget = null
                            res.onSuccess { out ->
                                Toast.makeText(context, "Decrypted to Downloads/${out.name}", Toast.LENGTH_LONG).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "Decrypt failed", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                ) { Text(if (busy) "..." else "Unlock") }
            }
        )
    }
}

@Composable
private fun DeviceInfoTab() {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val net = remember { FileUtils.getNetworkStatus(context) }
    val wifi = remember { FileUtils.getWifiDetails(context) }
    val priv = remember { ApkManager.detectPrivilegeMode() }
    val memInfo = remember {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }
    val batteryPct = remember {
        val bm = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bm?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bm?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        if (level >= 0 && scale > 0) (level * 100 / scale) else -1
    }
    val internalStat = remember {
        runCatching { StatFs(Environment.getExternalStorageDirectory().absolutePath) }.getOrNull()
    }
    var crashLog by remember { mutableStateOf(app.readLastCrashLog()) }
    var showDiag by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            InfoCard("Device & OS") {
                InfoRow("App Version", "${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
                InfoRow("Device", "${Build.MANUFACTURER} ${Build.MODEL}")
                InfoRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                InfoRow("Security Patch", Build.VERSION.SECURITY_PATCH)
                InfoRow("ABI", Build.SUPPORTED_ABIS.joinToString(", "))
                InfoRow("Privilege Engine", priv.label)
                InfoRow("Battery", if (batteryPct >= 0) "$batteryPct%" else "—")
            }
        }
        item {
            InfoCard("Memory & Storage") {
                InfoRow("RAM Total", FileUtils.formatBytes(memInfo.totalMem))
                InfoRow("RAM Available", FileUtils.formatBytes(memInfo.availMem))
                if (internalStat != null) {
                    InfoRow("Storage Total", FileUtils.formatBytes(internalStat.totalBytes))
                    InfoRow("Storage Free", FileUtils.formatBytes(internalStat.availableBytes))
                }
            }
        }
        item {
            InfoCard("Network & TV Tools") {
                InfoRow("Interface", net.interfaceLabel)
                InfoRow("Primary IP", net.primaryIp ?: "None")
                InfoRow("All LAN IPs", net.allIps.joinToString(", ").ifBlank { "None" })
                if (wifi.frequencyMhz > 0) {
                    InfoRow("Wi-Fi Band", "${wifi.bandLabel} (${wifi.frequencyMhz} MHz)")
                    InfoRow("Link Speed", "${wifi.linkSpeedMbps} Mbps • ${wifi.rssiDbm} dBm")
                    wifi.gatewayIp?.let { InfoRow("Router Gateway", it) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { showDiag = true }) {
                        Text("Ping / Port Scan", fontSize = 11.sp)
                    }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { showQr = true }) {
                        Text("QR Generator", fontSize = 11.sp)
                    }
                }
            }
        }
        item {
            val crashHistory = remember(crashLog) { app.readCrashHistory() }
            InfoCard("Compatibility & Diagnostics (RC)") {
                InfoRow("Scoped Storage Mode", if (Build.VERSION.SDK_INT >= 30) "API 30+ (MANAGE_EXTERNAL_STORAGE)" else "Legacy Storage")
                InfoRow("Material You Dynamic Color", if (Build.VERSION.SDK_INT >= 31) "Supported (API 31+)" else "Static Palette")
                InfoRow("Cloud Auto-Backup", "Disabled (Keystore-safe)")
                InfoRow("Recorded Crashes (Rolling)", "${crashHistory.size} / ${com.omnivault.explorer.core.CrashReportStore.MAX_ENTRIES}")
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 2.dp))
                if (crashLog == null) {
                    Text("No crashes recorded.", fontSize = 12.sp, color = AccentGreen)
                } else {
                    Text(
                        crashLog!!.take(2000),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = AccentRose,
                        modifier = Modifier.fillMaxWidth().background(BgDeep, RoundedCornerShape(8.dp)).padding(8.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { FileUtils.copyToClipboard(context, "Crash Log", crashLog!!) }) { Text("Copy Log") }
                        TextButton(onClick = { app.clearLastCrashLog(); crashLog = null }) { Text("Clear All", color = AccentRose) }
                    }
                }
            }
        }
    }

    if (showDiag) {
        val defIp = (net.primaryIp?.substringBeforeLast('.') ?: "192.168.0") + ".5"
        com.omnivault.explorer.ui.components.DeviceDiagnosticDialog(initialIp = defIp) { showDiag = false }
    }
    if (showQr) {
        com.omnivault.explorer.ui.components.QrGeneratorDialog(
            initialContent = net.primaryIp?.let { "http://$it:8080" }.orEmpty(),
            title = "Custom QR Generator"
        ) { showQr = false }
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 14.sp)
            HorizontalDivider(color = BorderSubtle)
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.sp, color = TextSecondary)
        Text(value, fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SyncAndThemeTab() {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val themeMode by app.settingsStore.themeMode.collectAsState()
    val tvModeSetting by app.settingsStore.tvModeSetting.collectAsState()
    val syncProfiles by app.folderSyncStore.profiles.collectAsState()
    val scope = rememberCoroutineScope()
    val root = android.os.Environment.getExternalStorageDirectory().absolutePath

    var showAddSync by remember { mutableStateOf(false) }
    var syncName by remember { mutableStateOf("Camera Backup") }
    var syncSrc by remember { mutableStateOf("$root/DCIM/Camera") }
    var syncDst by remember { mutableStateOf("$root/Download/OmniVault_Backup/Camera") }
    var syncHours by remember { mutableStateOf(12L) }
    var syncDeleteMissing by remember { mutableStateOf(false) }
    var syncRequireCharging by remember { mutableStateOf(false) }
    var syncRequireWifi by remember { mutableStateOf(true) }
    var syncingId by remember { mutableStateOf<String?>(null) }
    var integrityReport by remember { mutableStateOf<Pair<String, IntegrityReport>?>(null) }
    var restoreConfirm by remember { mutableStateOf<SyncProfile?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InfoCard("App Theme Switcher (5 Live Themes)") {
                Text("Switches all screens instantly:", fontSize = 11.sp, color = TextSecondary)
                com.omnivault.explorer.core.AppThemeMode.entries.forEach { mode ->
                    val selected = themeMode == mode
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AccentCyan.copy(alpha = 0.16f) else BgDeep,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle),
                        modifier = Modifier.fillMaxWidth().clickable { app.settingsStore.setThemeMode(mode) }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(mode.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (selected) AccentCyan else TextPrimary)
                                Text(mode.subtitle, fontSize = 10.sp, color = TextSecondary)
                            }
                            if (selected) Icon(Icons.Default.CheckCircle, null, tint = AccentCyan, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        item {
            InfoCard("Android TV Leanback Mode") {
                Text(
                    "Auto-enabled on Android TVs (Mi TV, Google TV). Switch ON to preview the 10-foot D-pad remote interface anytime.",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    com.omnivault.explorer.core.TvModeSetting.entries.forEach { setting ->
                        FilterChip(
                            selected = tvModeSetting == setting,
                            onClick = { app.settingsStore.setTvModeSetting(setting) },
                            label = { Text(setting.label.substringBefore(" "), fontSize = 11.sp) }
                        )
                    }
                }
            }
        }

        item {
            InfoCard("Scheduled Folder Backup & Sync") {
                Text(
                    "Automatically copies new/updated files in the background using Android WorkManager (survives reboots).",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Button(onClick = { showAddSync = !showAddSync }, modifier = Modifier.fillMaxWidth()) {
                    Icon(if (showAddSync) Icons.Default.Close else Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (showAddSync) "Cancel" else "Add Scheduled Backup Job")
                }

                if (showAddSync) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(value = syncName, onValueChange = { syncName = it }, label = { Text("Job Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = syncSrc, onValueChange = { syncSrc = it }, label = { Text("Source Folder") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = syncDst, onValueChange = { syncDst = it }, label = { Text("Destination Backup Folder") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1L, 6L, 12L, 24L).forEach { h ->
                            FilterChip(selected = syncHours == h, onClick = { syncHours = h }, label = { Text("Every ${h}h", fontSize = 10.sp) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = syncDeleteMissing, onCheckedChange = { syncDeleteMissing = it })
                        Text("Mirror mode (delete files removed from source)", fontSize = 11.sp, color = TextPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = syncRequireCharging, onCheckedChange = { syncRequireCharging = it })
                        Text("Only run while charging", fontSize = 11.sp, color = TextPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = syncRequireWifi, onCheckedChange = { syncRequireWifi = it })
                        Text("Only run on Wi-Fi / unmetered network", fontSize = 11.sp, color = TextPrimary)
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (syncSrc.isNotBlank() && syncDst.isNotBlank()) {
                                app.folderSyncStore.save(
                                    com.omnivault.explorer.tools.SyncProfile(
                                        name = syncName.ifBlank { "Folder Sync" },
                                        sourcePath = syncSrc.trim(),
                                        destPath = syncDst.trim(),
                                        intervalHours = syncHours,
                                        deleteMissing = syncDeleteMissing,
                                        requireCharging = syncRequireCharging,
                                        requireWifiOnly = syncRequireWifi
                                    )
                                )
                                showAddSync = false
                                Toast.makeText(context, "Scheduled sync job saved!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) { Text("Save Backup Job") }
                }
            }
        }

        items(syncProfiles, key = { it.id }) { p ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                            Text(
                                "Every ${p.intervalHours}h • ${p.lastStatus}",
                                fontSize = 11.sp,
                                color = when {
                                    p.lastStatus.startsWith("OK") -> AccentGreen
                                    p.lastStatus.startsWith("Error") -> AccentRose
                                    else -> AccentAmber
                                }
                            )
                        }
                        Switch(checked = p.enabled, onCheckedChange = { app.folderSyncStore.toggleEnabled(p.id, it) })
                    }
                    Text("From: ${p.sourcePath}", fontSize = 10.sp, color = TextSecondary, maxLines = 1)
                    Text("To: ${p.destPath}", fontSize = 10.sp, color = TextSecondary, maxLines = 1)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            enabled = syncingId != p.id,
                            onClick = {
                                scope.launch {
                                    syncingId = p.id
                                    val res = app.folderSyncStore.runProfileNow(p)
                                    Toast.makeText(context, "${p.name}: ${res.lastStatus}", Toast.LENGTH_SHORT).show()
                                    syncingId = null
                                }
                            }
                        ) {
                            Text(if (syncingId == p.id) "Syncing..." else "Sync Now", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            enabled = syncingId != p.id,
                            onClick = {
                                scope.launch {
                                    syncingId = p.id
                                    app.folderSyncStore.verifyProfileIntegrity(p)
                                        .onSuccess { rep -> integrityReport = p.name to rep }
                                        .onFailure { Toast.makeText(context, it.message ?: "No manifest found", Toast.LENGTH_LONG).show() }
                                    syncingId = null
                                }
                            }
                        ) { Text("Verify SHA-256", fontSize = 11.sp) }
                        OutlinedButton(
                            enabled = syncingId != p.id,
                            onClick = { restoreConfirm = p }
                        ) { Text("Restore", fontSize = 11.sp, color = AccentCyan) }
                        OutlinedButton(onClick = { app.folderSyncStore.delete(p.id) }) {
                            Text("Delete", fontSize = 11.sp, color = AccentRose)
                        }
                    }
                }
            }
        }
    }

    integrityReport?.let { (jobName, rep) ->
        AlertDialog(
            onDismissRequest = { integrityReport = null },
            containerColor = SurfaceCard,
            title = {
                Text(
                    if (rep.isHealthy) "Integrity Verified ✓" else "Integrity Issues Found",
                    color = if (rep.isHealthy) AccentGreen else AccentRose,
                    fontSize = 15.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("$jobName: ${rep.summary}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimary)
                    if (rep.corruptedFiles.isNotEmpty()) {
                        Text("Corrupted (${rep.corruptedFiles.size}):\n${rep.corruptedFiles.take(8).joinToString("\n")}", fontSize = 11.sp, color = AccentRose)
                    }
                    if (rep.missingFiles.isNotEmpty()) {
                        Text("Missing (${rep.missingFiles.size}):\n${rep.missingFiles.take(8).joinToString("\n")}", fontSize = 11.sp, color = AccentAmber)
                    }
                    if (rep.extraFiles.isNotEmpty()) {
                        Text("Extra (${rep.extraFiles.size}):\n${rep.extraFiles.take(6).joinToString("\n")}", fontSize = 11.sp, color = TextSecondary)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { integrityReport = null }) { Text("Close") } }
        )
    }

    restoreConfirm?.let { profile ->
        AlertDialog(
            onDismissRequest = { restoreConfirm = null },
            containerColor = SurfaceCard,
            title = { Text("Restore Backup?", color = AccentCyan, fontSize = 15.sp) },
            text = {
                Text(
                    "Verify SHA-256 hashes from '${profile.name}' and restore verified files back into:\n${profile.sourcePath}\n\nCorrupted or missing files will be skipped safely.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            },
            dismissButton = { TextButton(onClick = { restoreConfirm = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    val target = profile
                    restoreConfirm = null
                    scope.launch {
                        syncingId = target.id
                        app.folderSyncStore.restoreProfile(target)
                            .onSuccess { rep -> Toast.makeText(context, rep.summary, Toast.LENGTH_LONG).show() }
                            .onFailure { Toast.makeText(context, it.message ?: "Restore failed", Toast.LENGTH_LONG).show() }
                        syncingId = null
                    }
                }) { Text("Verify & Restore") }
            }
        )
    }
}

