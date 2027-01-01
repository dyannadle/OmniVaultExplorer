package com.omnivault.explorer.ui.screens

import android.graphics.Bitmap
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.*
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.shizuku.ShizukuStatus
import com.omnivault.explorer.tools.ArchiveManager
import com.omnivault.explorer.tools.BatchConverter
import com.omnivault.explorer.tools.SmartOcrEngine
import com.omnivault.explorer.tools.SplitApkManager
import com.omnivault.explorer.tools.TarGzipManager
import com.omnivault.explorer.ui.components.*
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import java.util.UUID

@Composable
fun FilesScreen(
    onOpenAccessTab: () -> Unit,
    onOpenTvTab: () -> Unit,
    onOpenAppsManager: () -> Unit = {},
    externalPathToOpen: String? = null,
    onExternalPathConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val repo = app.storageRepository
    val recovery = app.recoveryManager
    val bookmarksStore = app.bookmarksStore
    val shizukuState by app.shizukuBridge.state.collectAsState()
    val bookmarks by bookmarksStore.bookmarks.collectAsState()
    val tvState by TvServerService.state.collectAsState()
    val scope = rememberCoroutineScope()

    val primaryRoot = remember { repo.getPrimaryStoragePath() }
    var tabs by remember { mutableStateOf(listOf(ExplorerTab(UUID.randomUUID().toString(), primaryRoot))) }
    var activeTabIdx by remember { mutableStateOf(0) }
    val safeTabIdx = activeTabIdx.coerceIn(0, tabs.lastIndex)
    val currentPath = tabs[safeTabIdx].path

    fun navigateTo(path: String) {
        tabs = tabs.mapIndexed { i, t -> if (i == safeTabIdx) t.copy(path = path) else t }
    }

    LaunchedEffect(externalPathToOpen) {
        if (!externalPathToOpen.isNullOrBlank()) {
            navigateTo(externalPathToOpen)
            onExternalPathConsumed()
        }
    }

    var showHidden by remember { mutableStateOf(true) }
    var isGridView by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(SortMode.NAME) }
    var sortAscending by remember { mutableStateOf(true) }
    var activeFilter by remember { mutableStateOf(FileFilter.ALL) }
    var showSortMenu by remember { mutableStateOf(false) }
    var fabExpanded by remember { mutableStateOf(false) }

    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<FileEntry>?>(null) }
    var globalSearch by remember { mutableStateOf(false) }
    var activeLibraryLabel by remember { mutableStateOf<String?>(null) }

    var listing by remember { mutableStateOf(DirectoryListingResult(emptyList(), FileSource.LOCAL)) }
    var isLoading by remember { mutableStateOf(true) }
    var isBusyMessage by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableStateOf(0) }

    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    var clipboardEntries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var clipboardIsCut by remember { mutableStateOf(false) }

    // Dialog states
    var actionEntry by remember { mutableStateOf<FileEntry?>(null) }
    var showNewDialog by remember { mutableStateOf<String?>(null) }
    var newNameInput by remember { mutableStateOf("") }
    var renameEntry by remember { mutableStateOf<FileEntry?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var batchRenameEntries by remember { mutableStateOf<List<FileEntry>?>(null) }
    var confirmDeleteEntries by remember { mutableStateOf<List<FileEntry>?>(null) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showHelpGuide by remember { mutableStateOf(false) }
    var showDualPane by remember { mutableStateOf(false) }
    var showNetworkShares by remember { mutableStateOf(false) }
    var shareUploadTarget by remember { mutableStateOf<File?>(null) }
    var dropFilesTarget by remember { mutableStateOf<List<File>?>(null) }
    var pdfViewTarget by remember { mutableStateOf<File?>(null) }
    var zipBrowseTarget by remember { mutableStateOf<File?>(null) }
    var tarBrowseTarget by remember { mutableStateOf<File?>(null) }
    var csvViewTarget by remember { mutableStateOf<File?>(null) }
    var jsonViewTarget by remember { mutableStateOf<File?>(null) }
    var markdownViewTarget by remember { mutableStateOf<File?>(null) }
    var compressImageTarget by remember { mutableStateOf<File?>(null) }
    var organizeFolderTarget by remember { mutableStateOf<String?>(null) }
    var showOperationQueue by remember { mutableStateOf(false) }
    var showCollectionsHub by remember { mutableStateOf(false) }
    var organizeTargetEntries by remember { mutableStateOf<List<FileEntry>?>(null) }
    var pendingConflictPaste by remember { mutableStateOf<Triple<List<FileEntry>, Boolean, List<FileEntry>>?>(null) }
    val activeOps by app.fileOperationEngine.activeOperations.collectAsState()
    val opHistory by app.metadataDatabase.operationHistoryDao().observeHistory(30).collectAsState(initial = emptyList())
    var encryptTarget by remember { mutableStateOf<File?>(null) }
    var encryptPassword by remember { mutableStateOf("") }
    var encryptDeleteOrig by remember { mutableStateOf(false) }
    var qrShareText by remember { mutableStateOf<String?>(null) }

    var textEditTarget by remember { mutableStateOf<Triple<File, String?, (suspend (File) -> Boolean)? >?>(null) }
    var hexViewTarget by remember { mutableStateOf<Pair<File, String?>?>(null) }
    var imageViewTarget by remember { mutableStateOf<Pair<File, String?>?>(null) }
    var videoViewTarget by remember { mutableStateOf<Pair<File, String?>?>(null) }
    var audioViewTarget by remember { mutableStateOf<Pair<File, String?>?>(null) }
    var castFileTarget by remember { mutableStateOf<Pair<File, String?>?>(null) }
    var apkInspectTarget by remember { mutableStateOf<File?>(null) }
    var deleteFailureInfo by remember { mutableStateOf<Pair<FileEntry?, String>?>(null) }
    var checksumTarget by remember { mutableStateOf<Pair<FileEntry, File?>?>(null) }
    var statsEntry by remember { mutableStateOf<FileEntry?>(null) }
    var zipViewFile by remember { mutableStateOf<File?>(null) }
    var audioStudioTarget by remember { mutableStateOf<Pair<List<File>, Int>?>(null) }
    var photoEditTarget by remember { mutableStateOf<File?>(null) }
    var codeEditTarget by remember { mutableStateOf<File?>(null) }
    var sqliteViewTarget by remember { mutableStateOf<File?>(null) }
    var markupViewTarget by remember { mutableStateOf<File?>(null) }
    var batchConvertTarget by remember { mutableStateOf<List<File>?>(null) }
    var extractedInfoDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var cloudUploadTarget by remember { mutableStateOf<File?>(null) }

    val volumes = remember(refreshTick) { repo.getStorageVolumes() }
    val isCurrentBookmarked = bookmarks.any { it.path == currentPath }

    // Smart Android Back button handling
    BackHandler(enabled = selectedPaths.isNotEmpty() || searchOpen || (currentPath != primaryRoot && currentPath != "/")) {
        when {
            selectedPaths.isNotEmpty() -> selectedPaths = emptySet()
            searchOpen -> { searchOpen = false; searchQuery = ""; searchResults = null }
            else -> {
                val parent = File(currentPath).parent ?: primaryRoot
                navigateTo(if (parent.isBlank()) "/" else parent)
                activeFilter = FileFilter.ALL
            }
        }
    }

    LaunchedEffect(currentPath, showHidden, sortMode, sortAscending, refreshTick, shizukuState.status) {
        isLoading = true
        searchResults = null
        listing = repo.listDirectory(currentPath, showHidden, sortMode, sortAscending)
        isLoading = false
    }

    val rawEntries = searchResults ?: listing.entries
    val displayedEntries = remember(rawEntries, activeFilter) {
        when (activeFilter) {
            FileFilter.ALL -> rawEntries
            FileFilter.FOLDERS -> rawEntries.filter { it.isDirectory }
            FileFilter.IMAGES -> rawEntries.filter { !it.isDirectory && FileUtils.isImage(it.name) }
            FileFilter.VIDEOS -> rawEntries.filter { !it.isDirectory && FileUtils.isVideo(it.name) }
            FileFilter.AUDIO -> rawEntries.filter { !it.isDirectory && FileUtils.isAudio(it.name) }
            FileFilter.DOCS -> rawEntries.filter { !it.isDirectory && FileUtils.isDoc(it.name) }
            FileFilter.APKS -> rawEntries.filter { !it.isDirectory && FileUtils.isApk(it.name) }
            FileFilter.ARCHIVES -> rawEntries.filter { !it.isDirectory && FileUtils.isArchive(it.name) }
            FileFilter.HIDDEN -> rawEntries.filter { it.isHidden }
        }
    }

    fun stageEntryForLocalAction(entry: FileEntry, onReady: (File) -> Unit) {
        if (entry.source == FileSource.SHIZUKU) {
            scope.launch {
                isBusyMessage = "Loading ${entry.name}..."
                val staged = app.shizukuBridge.stageToCache(entry.path, entry.name)
                isBusyMessage = null
                if (staged != null) {
                    bookmarksStore.recordRecent(entry)
                    onReady(staged)
                } else {
                    Toast.makeText(context, "Could not read ${entry.name} via Shizuku", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            bookmarksStore.recordRecent(entry)
            onReady(File(entry.path))
        }
    }

    fun runBatchTrash(targets: List<FileEntry>) {
        scope.launch {
            isBusyMessage = "Moving ${targets.size} item(s) to Recycle Bin..."
            var okCount = 0
            var lastError = ""
            for (item in targets) {
                val res = recovery.moveToTrashWithDetail(item)
                if (res.success) okCount++ else lastError = res.message
            }
            isBusyMessage = null
            selectedPaths = emptySet()
            val msg = if (okCount == targets.size) {
                "Moved $okCount item(s) to Recycle Bin"
            } else if (okCount > 0) {
                "Moved $okCount/${targets.size}. Error: $lastError"
            } else {
                "Failed: $lastError"
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            refreshTick++
        }
    }

    fun runBatchDeletePermanent(targets: List<FileEntry>) {
        scope.launch {
            isBusyMessage = "Deleting ${targets.size} item(s)..."
            var okCount = 0
            var lastError = ""
            var failedEntry: FileEntry? = null
            for (item in targets) {
                val (ok, err) = repo.deleteWithDetail(item)
                if (ok) okCount++ else {
                    lastError = err
                    failedEntry = item
                }
            }
            isBusyMessage = null
            selectedPaths = emptySet()
            if (okCount == targets.size) {
                Toast.makeText(context, "Deleted $okCount item(s) permanently", Toast.LENGTH_SHORT).show()
            } else {
                val header = if (okCount > 0) "Deleted $okCount/${targets.size}.\n\n" else ""
                deleteFailureInfo = failedEntry to "${header}$lastError"
            }
            refreshTick++
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(BgDeep)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Header
            Surface(color = SurfaceCard, tonalElevation = 2.dp) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            if (currentPath != primaryRoot && currentPath != "/") {
                                IconButton(
                                    onClick = {
                                        val parent = File(currentPath).parent ?: primaryRoot
                                        navigateTo(if (parent.isBlank()) "/" else parent)
                                        selectedPaths = emptySet()
                                        activeFilter = FileFilter.ALL
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up", tint = AccentCyan)
                                }
                                Spacer(Modifier.width(4.dp))
                            }
                            Column {
                                Text("OmniVault", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text(
                                    text = buildString {
                                        when (listing.source) {
                                            FileSource.SHIZUKU -> append("Shizuku (Android/data)")
                                            FileSource.ROOT -> append("Root mode (su)")
                                            FileSource.LOCAL -> append("Shared Storage")
                                        }
                                        append(" • ${displayedEntries.size} items")
                                    },
                                    fontSize = 11.sp,
                                    color = when (listing.source) {
                                        FileSource.SHIZUKU -> AccentGreen
                                        FileSource.ROOT -> AccentAmber
                                        FileSource.LOCAL -> TextSecondary
                                    }
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { showDualPane = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.ViewColumn, "Dual-Pane Split View", tint = AccentCyan, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { showNetworkShares = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Lan, "SMB / FTP / SFTP Shares", tint = AccentGreen, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { dropFilesTarget = emptyList() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.SwapHoriz, "OmniDrop LAN Transfer", tint = AccentAmber, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { showOperationQueue = true }, modifier = Modifier.size(32.dp)) {
                                val hasRunning = activeOps.any { it.status == com.omnivault.explorer.domain.model.OperationStatus.RUNNING }
                                Icon(Icons.Default.SwapVert, "Operation Queue", tint = if (hasRunning) AccentGreen else TextSecondary, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { showCollectionsHub = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.CollectionsBookmark, "Collections & Tags", tint = AccentViolet, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { showHelpGuide = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.AutoMirrored.Filled.HelpOutline, "Help Guide", tint = AccentCyan, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { showBookmarks = true }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    if (isCurrentBookmarked) Icons.Default.Star else Icons.Default.Bookmarks,
                                    "Bookmarks",
                                    tint = if (isCurrentBookmarked) AccentAmber else TextSecondary
                                )
                            }
                            IconButton(onClick = { isGridView = !isGridView }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                                    "View Mode",
                                    tint = TextSecondary
                                )
                            }
                            IconButton(
                                onClick = {
                                    searchOpen = !searchOpen
                                    if (!searchOpen) { searchQuery = ""; searchResults = null }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Search, "Search", tint = if (searchOpen) AccentCyan else TextSecondary)
                            }
                            IconButton(onClick = { showHidden = !showHidden }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    if (showHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    "Toggle Hidden",
                                    tint = if (showHidden) AccentAmber else TextSecondary
                                )
                            }
                            Box {
                                IconButton(onClick = { showSortMenu = true }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.Sort, "Menu", tint = TextSecondary)
                                }
                                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                    SortMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = { Text("${mode.label}${if (sortMode == mode) (if (sortAscending) " ↑" else " ↓") else ""}") },
                                            onClick = {
                                                if (sortMode == mode) sortAscending = !sortAscending
                                                else { sortMode = mode; sortAscending = true }
                                                showSortMenu = false
                                            }
                                        )
                                    }
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(if (isCurrentBookmarked) "Remove Bookmark" else "Bookmark This Folder") },
                                        leadingIcon = { Icon(if (isCurrentBookmarked) Icons.Default.Star else Icons.Default.StarBorder, null) },
                                        onClick = { bookmarksStore.toggleBookmark(currentPath); showSortMenu = false }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Select All (${displayedEntries.size})") },
                                        leadingIcon = { Icon(Icons.Default.SelectAll, null) },
                                        onClick = { selectedPaths = displayedEntries.map { it.path }.toSet(); showSortMenu = false }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("New Folder") },
                                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, null) },
                                        onClick = { showSortMenu = false; newNameInput = ""; showNewDialog = "folder" }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("New Text File") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, null) },
                                        onClick = { showSortMenu = false; newNameInput = ""; showNewDialog = "file" }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Refresh") },
                                        leadingIcon = { Icon(Icons.Default.Refresh, null) },
                                        onClick = { showSortMenu = false; refreshTick++ }
                                    )
                                }
                            }
                        }
                    }

                    // Multi-Tab Strip
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabs.forEachIndexed { idx, tab ->
                            val active = idx == safeTabIdx
                            val tabLabel = if (tab.path == primaryRoot) "Internal"
                            else if (tab.path == "/") "Root /"
                            else File(tab.path).name.ifBlank { tab.path }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) AccentCyan.copy(alpha = 0.18f) else BgDeep,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp, if (active) AccentCyan else BorderSubtle
                                ),
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                    activeTabIdx = idx; selectedPaths = emptySet(); activeFilter = FileFilter.ALL
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Folder, null, tint = if (active) AccentCyan else TextSecondary, modifier = Modifier.size(13.dp))
                                    Text(
                                        tabLabel,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        color = if (active) AccentCyan else TextSecondary,
                                        maxLines = 1
                                    )
                                    if (tabs.size > 1) {
                                        Icon(
                                            Icons.Default.Close,
                                            "Close tab",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(13.dp).clickable {
                                                val newTabs = tabs.filterIndexed { i, _ -> i != idx }
                                                tabs = newTabs
                                                activeTabIdx = safeTabIdx.coerceAtMost(newTabs.lastIndex)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        if (tabs.size < 6) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgDeep,
                                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                    tabs = tabs + ExplorerTab(UUID.randomUUID().toString(), primaryRoot)
                                    activeTabIdx = tabs.lastIndex
                                }
                            ) {
                                Icon(Icons.Default.Add, "New Tab", tint = AccentCyan, modifier = Modifier.padding(5.dp).size(15.dp))
                            }
                        }
                    }

                    // Compact Live Storage Usage Hero Bar
                    val primaryVol = volumes.firstOrNull { it.isPrimary }
                    if (primaryVol != null && primaryVol.totalBytes > 0L) {
                        val usedBytes = (primaryVol.totalBytes - primaryVol.freeBytes).coerceAtLeast(0L)
                        val frac = (usedBytes.toFloat() / primaryVol.totalBytes.toFloat()).coerceIn(0f, 1f)
                        val pct = (frac * 100).toInt()
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgDeep,
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Storage: ${FileUtils.formatBytes(usedBytes)} / ${FileUtils.formatBytes(primaryVol.totalBytes)} ($pct%)", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    Text("${FileUtils.formatBytes(primaryVol.freeBytes)} free", fontSize = 10.sp, color = if (pct > 85) AccentRose else AccentGreen, fontWeight = FontWeight.Bold)
                                }
                                Box(modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)).background(SurfaceElevated)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .fillMaxHeight()
                                            .background(if (pct > 85) AccentRose else if (pct > 70) AccentAmber else AccentCyan, RoundedCornerShape(999.dp))
                                    )
                                }
                            }
                        }
                    }

                    // Search bar with Global Storage toggle
                    if (searchOpen) {
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = {
                                        Text(
                                            if (globalSearch) "Search ALL internal storage..." else "Search inside current folder...",
                                            fontSize = 12.sp
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Button(
                                    onClick = {
                                        scope.launch {
                                            isLoading = true
                                            activeLibraryLabel = null
                                            val searchRoot = if (globalSearch) primaryRoot else currentPath
                                            searchResults = repo.searchFiles(searchRoot, searchQuery, showHidden)
                                            isLoading = false
                                        }
                                    }
                                ) { Text("Find") }
                                IconButton(
                                    enabled = searchQuery.isNotBlank(),
                                    onClick = {
                                        scope.launch {
                                            val searchScope = if (globalSearch) null else currentPath
                                            val ok = app.organizationRepository.saveSearch(searchQuery, searchScope)
                                            Toast.makeText(context, if (ok) "Search saved!" else "Enter a search query", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.BookmarkAdd, "Save search", tint = AccentAmber)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(selected = !globalSearch, onClick = { globalSearch = false }, label = { Text("Current Folder", fontSize = 10.sp) })
                                FilterChip(selected = globalSearch, onClick = { globalSearch = true }, label = { Text("All Storage", fontSize = 10.sp) })
                            }
                        }
                    }

                    // Active Smart Library indicator bar
                    activeLibraryLabel?.let { label ->
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AccentViolet.copy(alpha = 0.16f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, AccentViolet.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Smart Library: $label (${searchResults?.size ?: 0})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentViolet)
                                TextButton(
                                    contentPadding = PaddingValues(4.dp),
                                    onClick = { activeLibraryLabel = null; searchResults = null }
                                ) { Text("Exit", fontSize = 11.sp, color = AccentCyan) }
                            }
                        }
                    }

                    // Quick Jump + Smart Library Chips
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QuickChip("Internal") { activeLibraryLabel = null; navigateTo(primaryRoot); selectedPaths = emptySet(); activeFilter = FileFilter.ALL }
                        QuickChip("All Videos", accent = AccentViolet) {
                            scope.launch {
                                isLoading = true; activeLibraryLabel = "All Videos"
                                searchResults = com.omnivault.explorer.tools.StorageAnalyzer.scanSmartCategory("VIDEOS")
                                isLoading = false
                            }
                        }
                        QuickChip("All Photos", accent = AccentViolet) {
                            scope.launch {
                                isLoading = true; activeLibraryLabel = "All Photos"
                                searchResults = com.omnivault.explorer.tools.StorageAnalyzer.scanSmartCategory("IMAGES")
                                isLoading = false
                            }
                        }
                        QuickChip("Large >100MB", accent = AccentAmber) {
                            scope.launch {
                                isLoading = true; activeLibraryLabel = "Large >100 MB"
                                searchResults = com.omnivault.explorer.tools.StorageAnalyzer.scanSmartCategory("LARGE")
                                isLoading = false
                            }
                        }
                        QuickChip("All APKs", accent = AccentGreen) {
                            scope.launch {
                                isLoading = true; activeLibraryLabel = "All APKs"
                                searchResults = com.omnivault.explorer.tools.StorageAnalyzer.scanSmartCategory("APKS")
                                isLoading = false
                            }
                        }
                        QuickChip("Downloads") { activeLibraryLabel = null; navigateTo("$primaryRoot/Download"); selectedPaths = emptySet(); activeFilter = FileFilter.ALL }
                        QuickChip("Movies") { activeLibraryLabel = null; navigateTo("$primaryRoot/Movies"); selectedPaths = emptySet(); activeFilter = FileFilter.ALL }
                        QuickChip("Android/data", accent = AccentAmber) {
                            activeLibraryLabel = null; navigateTo("$primaryRoot/Android/data"); selectedPaths = emptySet(); activeFilter = FileFilter.ALL
                        }
                        QuickChip("Android/obb", accent = AccentAmber) {
                            activeLibraryLabel = null; navigateTo("$primaryRoot/Android/obb"); selectedPaths = emptySet(); activeFilter = FileFilter.ALL
                        }
                        QuickChip("Root /", accent = AccentRose) {
                            activeLibraryLabel = null; navigateTo("/"); selectedPaths = emptySet(); activeFilter = FileFilter.ALL
                        }
                        QuickChip("System APKs", accent = AccentRose) { onOpenAppsManager() }
                        QuickChip("TV Devices", accent = AccentGreen) { onOpenTvTab() }
                        volumes.filter { !it.isPrimary }.forEach { vol ->
                            QuickChip(vol.label, accent = AccentGreen) {
                                activeLibraryLabel = null; navigateTo(vol.path); selectedPaths = emptySet(); activeFilter = FileFilter.ALL
                            }
                        }
                    }

                    // Interactive Clickable Breadcrumbs
                    Spacer(Modifier.height(6.dp))
                    ClickableBreadcrumbs(
                        currentPath = currentPath,
                        primaryRoot = primaryRoot,
                        onNavigate = { target ->
                            navigateTo(target)
                            selectedPaths = emptySet()
                            activeFilter = FileFilter.ALL
                        }
                    )

                    // Category Filter Row
                    Spacer(Modifier.height(5.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        FileFilter.entries.forEach { filter ->
                            val selected = activeFilter == filter
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) AccentBlue else Color.Transparent,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp, if (selected) AccentCyan else BorderSubtle
                                ),
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                    activeFilter = filter
                                }
                            ) {
                                Text(
                                    filter.label,
                                    fontSize = 11.sp,
                                    color = if (selected) Color.White else TextSecondary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Busy progress bar
            if (isBusyMessage != null) {
                Surface(color = Color(0xFF0C3554)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = AccentCyan)
                        Text(isBusyMessage!!, fontSize = 12.sp, color = TextPrimary)
                    }
                }
            }

            // Upgraded Batch Selection Toolbar
            if (selectedPaths.isNotEmpty()) {
                val picked = displayedEntries.filter { it.path in selectedPaths }
                Surface(color = Color(0xFF0C3554)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("${selectedPaths.size}", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp))
                        BatchActionChip(Icons.Default.SelectAll, "All") {
                            selectedPaths = if (selectedPaths.size == displayedEntries.size) emptySet()
                            else displayedEntries.map { it.path }.toSet()
                        }
                        BatchActionChip(Icons.Default.ContentCopy, "Copy") {
                            clipboardEntries = picked; clipboardIsCut = false; selectedPaths = emptySet()
                            Toast.makeText(context, "Copied ${picked.size} item(s)", Toast.LENGTH_SHORT).show()
                        }
                        BatchActionChip(Icons.Default.ContentCut, "Cut") {
                            clipboardEntries = picked; clipboardIsCut = true; selectedPaths = emptySet()
                            Toast.makeText(context, "Cut ${picked.size} item(s)", Toast.LENGTH_SHORT).show()
                        }
                        BatchActionChip(Icons.Default.DriveFileRenameOutline, "Rename") {
                            if (picked.size == 1) { renameInput = picked.first().name; renameEntry = picked.first() }
                            else batchRenameEntries = picked
                        }
                        BatchActionChip(Icons.Default.FolderZip, "ZIP") {
                            scope.launch {
                                val zipFile = File(currentPath, "archive_${System.currentTimeMillis()}.zip")
                                val ok = ArchiveManager.createZip(picked.map { File(it.path) }, zipFile)
                                Toast.makeText(context, if (ok) "Created ${zipFile.name}" else "ZIP failed (local only)", Toast.LENGTH_SHORT).show()
                                selectedPaths = emptySet(); refreshTick++
                            }
                        }
                        BatchActionChip(Icons.Default.Archive, "TGZ", tint = AccentCyan) {
                            scope.launch {
                                val tgzFile = File(currentPath, "archive_${System.currentTimeMillis()}.tar.gz")
                                val res = TarGzipManager.createTarGzip(picked.map { File(it.path) }, tgzFile)
                                Toast.makeText(
                                    context,
                                    if (res.isSuccess) "Created ${tgzFile.name}" else "TAR.GZ failed: ${res.exceptionOrNull()?.message ?: "local only"}",
                                    Toast.LENGTH_SHORT
                                ).show()
                                selectedPaths = emptySet(); refreshTick++
                            }
                        }
                        BatchActionChip(Icons.Default.CollectionsBookmark, "Tag", tint = AccentViolet) {
                            organizeTargetEntries = picked
                        }
                        BatchActionChip(Icons.Default.Transform, "Convert", tint = AccentGreen) {
                            val localFiles = picked.filter { !it.isDirectory && it.source == FileSource.LOCAL }.map { File(it.path) }
                            if (localFiles.isNotEmpty()) {
                                batchConvertTarget = localFiles
                                selectedPaths = emptySet()
                            } else {
                                Toast.makeText(context, "Select local files to batch convert", Toast.LENGTH_SHORT).show()
                            }
                        }
                        BatchActionChip(Icons.Default.DeleteOutline, "Trash", tint = AccentAmber) {
                            runBatchTrash(picked)
                        }
                        BatchActionChip(Icons.Default.DeleteForever, "Delete", tint = AccentRose) {
                            confirmDeleteEntries = picked
                        }
                        IconButton(onClick = { selectedPaths = emptySet() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, "Clear", tint = TextPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Main File List / Grid
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = AccentCyan)
                    listing.restrictedReason != null -> RestrictedBanner(
                        reason = listing.restrictedReason!!,
                        needsShizuku = listing.needsShizukuPrompt,
                        shizukuStatus = shizukuState.status,
                        onSetupShizuku = onOpenAccessTab,
                        onAuthorizeShizuku = { app.shizukuBridge.requestPermissionOrBind() },
                        onOpenSystemFiles = { FileUtils.openSystemDocumentsUi(context) }
                    )
                    displayedEntries.isEmpty() -> Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.FolderOpen, null, tint = TextSecondary, modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            when {
                                searchResults != null -> "No matching files found"
                                activeFilter != FileFilter.ALL -> "No ${activeFilter.label.lowercase()} items in this folder"
                                else -> "Folder is empty"
                            },
                            color = TextSecondary
                        )
                    }
                    isGridView -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(112.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        gridItems(displayedEntries, key = { it.path }) { entry ->
                            val isSelected = entry.path in selectedPaths
                            FileGridCard(
                                entry = entry,
                                selected = isSelected,
                                onClick = {
                                    if (selectedPaths.isNotEmpty()) {
                                        selectedPaths = if (isSelected) selectedPaths - entry.path else selectedPaths + entry.path
                                    } else if (entry.isDirectory) {
                                        navigateTo(entry.path); activeFilter = FileFilter.ALL
                                    } else {
                                        actionEntry = entry
                                    }
                                },
                                onLongClick = {
                                    selectedPaths = if (isSelected) selectedPaths - entry.path else selectedPaths + entry.path
                                }
                            )
                        }
                        item { Spacer(Modifier.height(84.dp)) }
                    }
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        items(displayedEntries, key = { it.path }) { entry ->
                            val isSelected = entry.path in selectedPaths
                            FileRow(
                                entry = entry,
                                selected = isSelected,
                                onClick = {
                                    if (selectedPaths.isNotEmpty()) {
                                        selectedPaths = if (isSelected) selectedPaths - entry.path else selectedPaths + entry.path
                                    } else if (entry.isDirectory) {
                                        navigateTo(entry.path); activeFilter = FileFilter.ALL
                                    } else {
                                        actionEntry = entry
                                    }
                                },
                                onLongClick = {
                                    selectedPaths = if (isSelected) selectedPaths - entry.path else selectedPaths + entry.path
                                },
                                onMoreClick = { actionEntry = entry }
                            )
                        }
                        item { Spacer(Modifier.height(84.dp)) }
                    }
                }

                // Paste bar when clipboard has items
                if (clipboardEntries.isNotEmpty()) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = AccentBlue,
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${if (clipboardIsCut) "Move" else "Paste"} ${clipboardEntries.size} item(s) here",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Row {
                                TextButton(onClick = { clipboardEntries = emptyList() }) {
                                    Text("Cancel", color = Color.White.copy(alpha = 0.85f))
                                }
                                Button(
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = BgDeep),
                                    onClick = {
                                        val itemsToPaste = clipboardEntries
                                        val cut = clipboardIsCut
                                        val allLocal = itemsToPaste.all { it.source == FileSource.LOCAL } && !currentPath.contains("/Android/data") && !currentPath.contains("/Android/obb")
                                        if (allLocal) {
                                            val conflicts = itemsToPaste.filter { File(currentPath, it.name).exists() }
                                            if (conflicts.isNotEmpty()) {
                                                pendingConflictPaste = Triple(itemsToPaste, cut, conflicts)
                                            } else {
                                                clipboardEntries = emptyList()
                                                showOperationQueue = true
                                                scope.launch {
                                                    val domain = itemsToPaste.map { e ->
                                                        com.omnivault.explorer.domain.model.DomainFileEntry(
                                                            id = e.path,
                                                            name = e.name,
                                                            uri = e.path,
                                                            mimeType = if (e.isDirectory) null else FileUtils.getMimeType(e.name),
                                                            size = if (e.isDirectory) null else e.size,
                                                            isDirectory = e.isDirectory,
                                                            modifiedAt = e.lastModified.takeIf { it > 0L },
                                                            isHidden = e.isHidden,
                                                            canRead = true,
                                                            canWrite = true,
                                                            providerType = com.omnivault.explorer.domain.model.StorageProviderType.LOCAL
                                                        )
                                                    }
                                                    val res = if (cut) {
                                                        app.fileOperationEngine.move(domain, currentPath, com.omnivault.explorer.domain.model.ConflictPolicy.KEEP_BOTH)
                                                    } else {
                                                        app.fileOperationEngine.copy(domain, currentPath, com.omnivault.explorer.domain.model.ConflictPolicy.KEEP_BOTH)
                                                    }
                                                    Toast.makeText(context, res.summary, Toast.LENGTH_SHORT).show()
                                                    refreshTick++
                                                }
                                            }
                                        } else {
                                            clipboardEntries = emptyList()
                                            scope.launch {
                                                isBusyMessage = "${if (cut) "Moving" else "Copying"} ${itemsToPaste.size} item(s)..."
                                                var okCount = 0
                                                itemsToPaste.forEach {
                                                    val ok = if (cut) repo.moveEntry(it, currentPath) else repo.copyEntry(it, currentPath)
                                                    if (ok) okCount++
                                                }
                                                isBusyMessage = null
                                                Toast.makeText(context, "${if (cut) "Moved" else "Copied"} $okCount/${itemsToPaste.size}", Toast.LENGTH_SHORT).show()
                                                refreshTick++
                                            }
                                        }
                                    }
                                ) { Text("Paste") }
                            }
                        }
                    }
                }
            }
        }

        // Expandable Floating Action Button
        if (clipboardEntries.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (fabExpanded) {
                    SmallFabItem(Icons.Default.CreateNewFolder, "New Folder") {
                        fabExpanded = false; newNameInput = ""; showNewDialog = "folder"
                    }
                    SmallFabItem(Icons.AutoMirrored.Filled.NoteAdd, "New File") {
                        fabExpanded = false; newNameInput = ""; showNewDialog = "file"
                    }
                    SmallFabItem(Icons.Default.Bookmarks, "Bookmarks") {
                        fabExpanded = false; showBookmarks = true
                    }
                    SmallFabItem(Icons.Default.Refresh, "Refresh") {
                        fabExpanded = false; refreshTick++
                    }
                }
                FloatingActionButton(
                    onClick = { fabExpanded = !fabExpanded },
                    containerColor = AccentCyan,
                    contentColor = BgDeep
                ) {
                    Icon(if (fabExpanded) Icons.Default.Close else Icons.Default.Add, "Actions")
                }
            }
        }
    }

    // File actions dialog (NOW supports Shizuku Android/data preview, open, edit, hex, hash, video, share, trash, delete!)
    actionEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { actionEntry = null },
            containerColor = SurfaceCard,
            title = { Text(entry.name, color = AccentCyan, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "${FileUtils.formatBytes(entry.size)}  •  ${FileUtils.formatDate(entry.lastModified)}" +
                            if (entry.source == FileSource.SHIZUKU) "  •  Shizuku" else "",
                        fontSize = 11.sp, color = TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    if (!entry.isDirectory) {
                        ActionRow(Icons.AutoMirrored.Filled.OpenInNew, "Open with system app") {
                            actionEntry = null
                            stageEntryForLocalAction(entry) { FileUtils.openFileWithSystem(context, it) }
                        }
                        if (FileUtils.isVideo(entry.name)) {
                            ActionRow(Icons.Default.PlayCircle, "Play Video (in-app)", tint = AccentCyan) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { videoViewTarget = it to entry.name }
                            }
                            ActionRow(Icons.Default.Cast, "Play on TV (Direct Cast)", tint = AccentGreen) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { castFileTarget = it to entry.name }
                            }
                            ActionRow(Icons.Default.OpenInBrowser, "Push to TV Browser (Auto-Play)", tint = AccentCyan) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { staged ->
                                    scope.launch {
                                        val url = TvServerService.pushLocalFileToTvBrowser(context, staged)
                                        if (url != null) {
                                            Toast.makeText(context, "Pushed! Will auto-play on your open TV browser.", Toast.LENGTH_LONG).show()
                                        } else {
                                            Toast.makeText(context, "Start TV Server in TV Share tab first", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                            ActionRow(Icons.Default.OndemandVideo, "Open in External Player (VLC / MX)", tint = AccentAmber) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { FileUtils.openExternalVideoPlayer(context, it) }
                            }
                        }
                        if (FileUtils.isAudio(entry.name)) {
                            ActionRow(Icons.Default.Equalizer, "Play in Audio Studio (Queue + 5-band EQ)", tint = AccentViolet) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { staged ->
                                    val siblings = displayedEntries
                                        .filter { !it.isDirectory && it.source == FileSource.LOCAL && FileUtils.isAudio(it.name) }
                                        .map { File(it.path) }
                                    val queue = if (siblings.any { it.absolutePath == staged.absolutePath }) siblings else listOf(staged)
                                    val idx = queue.indexOfFirst { it.absolutePath == staged.absolutePath }.coerceAtLeast(0)
                                    audioStudioTarget = queue to idx
                                }
                            }
                            ActionRow(Icons.Default.MusicNote, "Play Audio (in-app)", tint = AccentViolet) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { audioViewTarget = it to entry.name }
                            }
                            ActionRow(Icons.Default.Cast, "Play Audio on TV (Direct Cast)", tint = AccentGreen) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { castFileTarget = it to entry.name }
                            }
                        }
                        if (FileUtils.isImage(entry.name)) {
                            ActionRow(Icons.Default.Image, "Preview Image") {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { imageViewTarget = it to entry.name }
                            }
                            ActionRow(Icons.Default.Tune, "Photo Editor (Crop, 7 Filters, Rotate)", tint = AccentGreen) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { photoEditTarget = it }
                            }
                            ActionRow(Icons.Default.DocumentScanner, "OCR Extract Text (Offline ML Kit)", tint = AccentGreen) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { staged ->
                                    scope.launch {
                                        isBusyMessage = "Running offline ML Kit OCR..."
                                        val res = SmartOcrEngine.recognizeTextFromImage(staged)
                                        isBusyMessage = null
                                        res.onSuccess { text ->
                                            extractedInfoDialog = "OCR: ${entry.name}" to text.ifBlank { "No text detected." }
                                        }.onFailure { err ->
                                            Toast.makeText(context, "OCR failed: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                            ActionRow(Icons.Default.QrCodeScanner, "Scan QR / Barcode in Image (Offline)", tint = AccentCyan) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { staged ->
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) { SmartOcrEngine.decodeBarcodeOrQrFromImage(staged) }
                                        res.onSuccess { text ->
                                            extractedInfoDialog = "QR / Barcode: ${entry.name}" to text
                                        }.onFailure { err ->
                                            Toast.makeText(context, "No QR/barcode found: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                            ActionRow(Icons.Default.Cast, "Cast Image to TV", tint = AccentGreen) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { castFileTarget = it to entry.name }
                            }
                        }
                        if (FileUtils.isApk(entry.name)) {
                            ActionRow(Icons.Default.Android, "Inspect / Install / Uninstall APK", tint = AccentGreen) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { apkInspectTarget = it }
                            }
                        }
                        if (SplitApkManager.isSplitBundle(entry.name)) {
                            ActionRow(Icons.Default.Inventory2, "Install Split-APK Bundle (.apks/.xapk)", tint = AccentGreen) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { staged ->
                                    scope.launch {
                                        val res = SplitApkManager.installSplitBundle(context, staged)
                                        res.onSuccess { msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }.onFailure { err ->
                                            Toast.makeText(context, "Split-APK install failed: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                        val lowName = entry.name.lowercase()
                        if (lowName.endsWith(".db") || lowName.endsWith(".sqlite") || lowName.endsWith(".sqlite3")) {
                            ActionRow(Icons.Default.Storage, "SQLite Inspector (Read-Only)", tint = AccentCyan) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { sqliteViewTarget = it }
                            }
                        }
                        if (BatchConverter.isMarkupPreviewable(entry.name)) {
                            ActionRow(Icons.Default.Web, "Live HTML / XML / SVG Preview", tint = AccentAmber) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { markupViewTarget = it }
                            }
                        }
                        if (BatchConverter.isCodeOrMarkup(entry.name)) {
                            ActionRow(Icons.Default.Code, "Code Editor (Find/Replace, .bak, Print)", tint = AccentCyan) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { codeEditTarget = it }
                            }
                        }
                        if (FileUtils.isTextLike(entry.name)) {
                            ActionRow(Icons.Default.EditNote, "Open Text / Code Editor") {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { staged ->
                                    val saveCb: (suspend (File) -> Boolean)? = if (entry.source == FileSource.SHIZUKU) {
                                        { edited -> app.shizukuBridge.copyLocalToRemote(edited, entry.path) }
                                    } else null
                                    textEditTarget = Triple(staged, entry.name, saveCb)
                                }
                            }
                        }
                        if (FileUtils.getExtension(entry.name) == "zip") {
                            ActionRow(Icons.Default.FolderZip, "Inspect / Extract ZIP") {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { zipViewFile = it }
                            }
                        }
                        if (entry.source == FileSource.LOCAL) {
                            ActionRow(Icons.Default.Tv, "Send stream link to TV") {
                                val rel = File(entry.path).absolutePath.removePrefix(primaryRoot).trimStart('/')
                                if (!tvState.isRunning) {
                                    Toast.makeText(context, "Start TV Server in the TV Share tab first", Toast.LENGTH_SHORT).show()
                                    onOpenTvTab()
                                } else {
                                    val encoded = URLEncoder.encode(rel, "UTF-8")
                                    app.linkBridgeStore.addItem("${tvState.url}/api/file?path=$encoded", "Phone")
                                    Toast.makeText(context, "Sent stream link to TV!", Toast.LENGTH_SHORT).show()
                                }
                                actionEntry = null
                            }
                        } else {
                            ActionRow(Icons.Default.Download, "Copy to Downloads") {
                                actionEntry = null
                                scope.launch {
                                    isBusyMessage = "Copying ${entry.name} to Downloads..."
                                    val dst = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), entry.name)
                                    val ok = app.shizukuBridge.copyOutToLocal(entry.path, dst)
                                    isBusyMessage = null
                                    Toast.makeText(context, if (ok) "Saved to Downloads/${entry.name}" else "Copy failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        ActionRow(Icons.Default.Code, "Hex Viewer (first 4 KB)") {
                            actionEntry = null
                            stageEntryForLocalAction(entry) { hexViewTarget = it to entry.name }
                        }
                        ActionRow(Icons.Default.Fingerprint, "Checksums & Verify Hash") {
                            actionEntry = null
                            stageEntryForLocalAction(entry) { checksumTarget = entry to it }
                        }
                        if (FileUtils.isPdf(entry.name)) {
                            ActionRow(Icons.Default.PictureAsPdf, "Open in Built-in PDF Viewer", tint = AccentRose) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { pdfViewTarget = it }
                            }
                            ActionRow(Icons.Default.TextSnippet, "Smart Extract / OCR PDF Text (ML Kit)", tint = AccentAmber) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { staged ->
                                    scope.launch {
                                        isBusyMessage = "Extracting / OCR PDF text offline..."
                                        val res = SmartOcrEngine.extractTextFromPdfSmart(staged, maxPages = 8)
                                        isBusyMessage = null
                                        res.onSuccess { txt ->
                                            extractedInfoDialog = "PDF Text: ${entry.name}" to txt.ifBlank { "No text found in ${entry.name}." }
                                        }.onFailure { err ->
                                            Toast.makeText(context, "PDF OCR failed: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                        if (entry.name.endsWith(".zip", ignoreCase = true)) {
                            ActionRow(Icons.Default.FolderZip, "Browse ZIP Contents (No Extract)", tint = AccentAmber) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { zipBrowseTarget = it }
                            }
                        }
                        if (TarGzipManager.isTarLike(entry.name) || TarGzipManager.isGzipOnly(entry.name)) {
                            ActionRow(Icons.Default.Archive, "Browse / Extract TAR/GZIP", tint = AccentCyan) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { tarBrowseTarget = it }
                            }
                        }
                        if (entry.name.endsWith(".csv", ignoreCase = true)) {
                            ActionRow(Icons.Default.TableChart, "Open CSV Table Viewer", tint = AccentGreen) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { csvViewTarget = it }
                            }
                        }
                        if (entry.name.endsWith(".json", ignoreCase = true)) {
                            ActionRow(Icons.Default.DataObject, "JSON Viewer & Formatter", tint = AccentCyan) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { jsonViewTarget = it }
                            }
                        }
                        if (entry.name.endsWith(".md", ignoreCase = true)) {
                            ActionRow(Icons.AutoMirrored.Filled.Article, "Markdown Previewer", tint = AccentViolet) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { markdownViewTarget = it }
                            }
                        }
                        if (FileUtils.isImage(entry.name)) {
                            ActionRow(Icons.Default.PhotoSizeSelectLarge, "Compress & Resize Image", tint = AccentGreen) {
                                actionEntry = null
                                stageEntryForLocalAction(entry) { compressImageTarget = it }
                            }
                        }
                        ActionRow(Icons.Default.SwapHoriz, "Send via OmniDrop (TV Link / LAN)", tint = AccentCyan) {
                            actionEntry = null
                            stageEntryForLocalAction(entry) { dropFilesTarget = listOf(it) }
                        }
                        ActionRow(Icons.Default.Lan, "Upload to SMB / FTP / SFTP Share", tint = AccentGreen) {
                            actionEntry = null
                            stageEntryForLocalAction(entry) {
                                shareUploadTarget = it
                                showNetworkShares = true
                            }
                        }
                        ActionRow(Icons.Default.CloudUpload, "Upload to Cloud Drive (Drive / Dropbox / OneDrive)", tint = AccentCyan) {
                            actionEntry = null
                            stageEntryForLocalAction(entry) { staged ->
                                cloudUploadTarget = staged
                            }
                        }
                        ActionRow(Icons.Default.Lock, "Encrypt (AES-256 Vault)", tint = AccentViolet) {
                            actionEntry = null
                            stageEntryForLocalAction(entry) { encryptPassword = ""; encryptDeleteOrig = false; encryptTarget = it }
                        }
                        ActionRow(Icons.Default.QrCode, "Share Stream URL as QR", tint = AccentCyan) {
                            val rel = File(entry.path).absolutePath.removePrefix(primaryRoot).trimStart('/')
                            if (tvState.isRunning && entry.source == FileSource.LOCAL) {
                                val encoded = URLEncoder.encode(rel, "UTF-8")
                                qrShareText = "${tvState.url}/api/file?path=$encoded"
                            } else {
                                Toast.makeText(context, "Start TV Server in TV Share tab first to generate stream QR", Toast.LENGTH_SHORT).show()
                            }
                            actionEntry = null
                        }
                        ActionRow(Icons.Default.Share, "Share file") {
                            actionEntry = null
                            stageEntryForLocalAction(entry) { FileUtils.shareFile(context, it) }
                        }
                    } else {
                        ActionRow(Icons.Default.AutoFixHigh, "Auto-Organize Folder", tint = AccentCyan) {
                            organizeFolderTarget = entry.path; actionEntry = null
                        }
                        ActionRow(Icons.Default.Info, "Folder Properties & Size") {
                            statsEntry = entry; actionEntry = null
                        }
                        ActionRow(Icons.Default.StarBorder, "Bookmark this folder") {
                            bookmarksStore.toggleBookmark(entry.path)
                            Toast.makeText(context, "Updated bookmarks", Toast.LENGTH_SHORT).show()
                            actionEntry = null
                        }
                    }
                    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                    ActionRow(Icons.Default.CollectionsBookmark, "Collect / Tag / Favorite (Room)", tint = AccentViolet) {
                        organizeTargetEntries = listOf(entry); actionEntry = null
                        scope.launch { app.organizationRepository.recordRecentOpen(entry.path, entry.name, if (entry.isDirectory) null else entry.size) }
                    }
                    ActionRow(Icons.Default.ContentCopy, "Copy") { clipboardEntries = listOf(entry); clipboardIsCut = false; actionEntry = null }
                    ActionRow(Icons.Default.ContentCut, "Cut / Move") { clipboardEntries = listOf(entry); clipboardIsCut = true; actionEntry = null }
                    ActionRow(Icons.Default.DriveFileRenameOutline, "Rename") { renameInput = entry.name; renameEntry = entry; actionEntry = null }
                    ActionRow(Icons.Default.Info, "Properties") { statsEntry = entry; actionEntry = null }
                    ActionRow(Icons.Default.DeleteOutline, "Move to Recycle Bin", tint = AccentAmber) {
                        actionEntry = null
                        runBatchTrash(listOf(entry))
                    }
                    ActionRow(Icons.Default.DeleteForever, "Delete permanently", tint = AccentRose) {
                        actionEntry = null
                        confirmDeleteEntries = listOf(entry)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionEntry = null }) { Text("Close") } }
        )
    }

    // Confirm Permanent Delete dialog
    confirmDeleteEntries?.let { targets ->
        AlertDialog(
            onDismissRequest = { confirmDeleteEntries = null },
            containerColor = SurfaceCard,
            title = { Text("Delete Permanently?", color = AccentRose) },
            text = {
                Text(
                    "This will permanently delete ${targets.size} item(s)" +
                        (if (targets.any { it.source == FileSource.SHIZUKU }) " from Android/data (using Shizuku + rm -rf fallback)." else ".") +
                        "\n\nTip: Use Recycle Bin if you want to restore later.",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmDeleteEntries = null }) { Text("Cancel") }
                    TextButton(onClick = { val t = targets; confirmDeleteEntries = null; runBatchTrash(t) }) {
                        Text("Trash Instead", color = AccentAmber)
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRose, contentColor = Color.White),
                    onClick = { val t = targets; confirmDeleteEntries = null; runBatchDeletePermanent(t) }
                ) { Text("Delete Forever") }
            }
        )
    }

    // Create Folder / File dialog
    showNewDialog?.let { kind ->
        AlertDialog(
            onDismissRequest = { showNewDialog = null },
            containerColor = SurfaceCard,
            title = { Text(if (kind == "folder") "New Folder" else "New Text File", color = AccentCyan) },
            text = {
                OutlinedTextField(
                    value = newNameInput,
                    onValueChange = { newNameInput = it },
                    placeholder = { Text(if (kind == "folder") "Folder name" else "notes.txt") },
                    singleLine = true
                )
            },
            dismissButton = { TextButton(onClick = { showNewDialog = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    val name = newNameInput.trim()
                    if (name.isNotEmpty()) {
                        scope.launch {
                            val ok = if (kind == "folder") repo.createFolder(currentPath, name) else repo.createFile(currentPath, name)
                            Toast.makeText(context, if (ok) "Created $name" else "Failed", Toast.LENGTH_SHORT).show()
                            refreshTick++
                        }
                    }
                    showNewDialog = null
                }) { Text("Create") }
            }
        )
    }

    // Rename single
    renameEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { renameEntry = null },
            containerColor = SurfaceCard,
            title = { Text("Rename", color = AccentCyan) },
            text = { OutlinedTextField(value = renameInput, onValueChange = { renameInput = it }, singleLine = true) },
            dismissButton = { TextButton(onClick = { renameEntry = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    val newName = renameInput.trim()
                    if (newName.isNotEmpty() && newName != entry.name) {
                        scope.launch {
                            val ok = repo.rename(entry, newName)
                            Toast.makeText(context, if (ok) "Renamed" else "Rename failed", Toast.LENGTH_SHORT).show()
                            selectedPaths = emptySet()
                            refreshTick++
                        }
                    }
                    renameEntry = null
                }) { Text("Save") }
            }
        )
    }

    // Batch Rename
    batchRenameEntries?.let { itemsToRename ->
        BatchRenameDialog(
            entries = itemsToRename,
            onApply = { pairs ->
                scope.launch {
                    isBusyMessage = "Renaming ${pairs.size} item(s)..."
                    var okCount = 0
                    pairs.forEach { (e, targetName) -> if (repo.rename(e, targetName)) okCount++ }
                    isBusyMessage = null
                    selectedPaths = emptySet()
                    Toast.makeText(context, "Renamed $okCount/${pairs.size} item(s)", Toast.LENGTH_SHORT).show()
                    refreshTick++
                }
            },
            onDismiss = { batchRenameEntries = null }
        )
    }

    if (showHelpGuide) {
        FileManagerHelpDialog { showHelpGuide = false }
    }
    if (showDualPane) {
        DualPaneBrowserDialog(
            initialLeftPath = currentPath,
            onDone = { refreshTick++ },
            onDismiss = { showDualPane = false }
        )
    }
    if (showNetworkShares) {
        NetworkShareBrowserDialog(
            uploadLocalFile = shareUploadTarget,
            onDismiss = {
                showNetworkShares = false
                shareUploadTarget = null
            }
        )
    }
    dropFilesTarget?.let { files ->
        LanDropDialog(
            filesToSend = files,
            onOpenInboxFolder = { navigateTo(it) },
            onDismiss = { dropFilesTarget = null }
        )
    }
    pdfViewTarget?.let { pdf ->
        PdfViewerDialog(file = pdf, onDismiss = { pdfViewTarget = null })
    }
    zipBrowseTarget?.let { zip ->
        ZipBrowserDialog(
            zipFile = zip,
            onExtracted = { refreshTick++ },
            onDismiss = { zipBrowseTarget = null }
        )
    }
    tarBrowseTarget?.let { tar ->
        TarGzipBrowserDialog(
            archiveFile = tar,
            onExtracted = { refreshTick++ },
            onDismiss = { tarBrowseTarget = null }
        )
    }
    csvViewTarget?.let { csv ->
        CsvViewerDialog(file = csv, onDismiss = { csvViewTarget = null })
    }
    jsonViewTarget?.let { js ->
        JsonViewerDialog(file = js, onSaved = { refreshTick++ }, onDismiss = { jsonViewTarget = null })
    }
    markdownViewTarget?.let { md ->
        MarkdownViewerDialog(file = md, onDismiss = { markdownViewTarget = null })
    }
    compressImageTarget?.let { img ->
        ImageCompressorDialog(
            imageFile = img,
            onDone = { refreshTick++ },
            onDismiss = { compressImageTarget = null }
        )
    }
    organizeFolderTarget?.let { folder ->
        FolderOrganizerDialog(
            folderPath = folder,
            onOrganized = { refreshTick++ },
            onDismiss = { organizeFolderTarget = null }
        )
    }
    pendingConflictPaste?.let { (itemsToPaste, cut, conflicts) ->
        val sample = conflicts.first()
        val destSample = File(currentPath, sample.name)
        FileConflictDialog(
            conflictCount = conflicts.size,
            sampleName = sample.name,
            sourceSize = if (sample.isDirectory) null else sample.size,
            destSize = if (destSample.isFile) destSample.length() else null,
            onSelectPolicy = { policy ->
                pendingConflictPaste = null
                clipboardEntries = emptyList()
                showOperationQueue = true
                scope.launch {
                    val domain = itemsToPaste.map { e ->
                        com.omnivault.explorer.domain.model.DomainFileEntry(
                            id = e.path,
                            name = e.name,
                            uri = e.path,
                            mimeType = if (e.isDirectory) null else FileUtils.getMimeType(e.name),
                            size = if (e.isDirectory) null else e.size,
                            isDirectory = e.isDirectory,
                            modifiedAt = e.lastModified.takeIf { it > 0L },
                            isHidden = e.isHidden,
                            canRead = true,
                            canWrite = true,
                            providerType = com.omnivault.explorer.domain.model.StorageProviderType.LOCAL
                        )
                    }
                    val res = if (cut) app.fileOperationEngine.move(domain, currentPath, policy)
                    else app.fileOperationEngine.copy(domain, currentPath, policy)
                    Toast.makeText(context, res.summary, Toast.LENGTH_SHORT).show()
                    refreshTick++
                }
            },
            onDismiss = { pendingConflictPaste = null }
        )
    }
    if (showOperationQueue) {
        OperationQueueSheetDialog(
            activeOps = activeOps,
            history = opHistory,
            onCancelOp = { app.fileOperationEngine.cancel(it) },
            onDismissCompleted = { app.fileOperationEngine.dismissCompleted() },
            onDismiss = { showOperationQueue = false }
        )
    }
    if (showCollectionsHub) {
        CollectionsAndTagsDialog(
            onJumpToFolder = { navigateTo(it) },
            onRunSavedSearch = { q, scopePath ->
                searchOpen = true
                searchQuery = q
                globalSearch = scopePath == null
                scope.launch {
                    isLoading = true
                    activeLibraryLabel = null
                    searchResults = repo.searchFiles(scopePath ?: primaryRoot, q, showHidden)
                    isLoading = false
                }
            },
            onDismiss = { showCollectionsHub = false }
        )
    }
    organizeTargetEntries?.let { targets ->
        AddToCollectionAndTagDialog(
            entries = targets,
            onDismiss = {
                organizeTargetEntries = null
                selectedPaths = emptySet()
            }
        )
    }
    LaunchedEffect(
        videoViewTarget,
        audioViewTarget,
        imageViewTarget,
        pdfViewTarget,
        zipBrowseTarget,
        tarBrowseTarget,
        csvViewTarget,
        jsonViewTarget,
        markdownViewTarget
    ) {
        val opened = videoViewTarget?.first
            ?: audioViewTarget?.first
            ?: imageViewTarget?.first
            ?: pdfViewTarget
            ?: zipBrowseTarget
            ?: tarBrowseTarget
            ?: csvViewTarget
            ?: jsonViewTarget
            ?: markdownViewTarget
        if (opened != null) {
            app.organizationRepository.recordRecentOpen(opened.absolutePath, opened.name, opened.length())
        }
    }
    qrShareText?.let { txt ->
        QrGeneratorDialog(initialContent = txt, title = "Stream / Share QR Code") { qrShareText = null }
    }
    encryptTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { encryptTarget = null },
            containerColor = SurfaceCard,
            title = { Text("Encrypt with AES-256 Vault", color = AccentViolet, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.name, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)
                    Text("Saves encrypted .ovault file to Download/OmniVault_Vault. Decrypt anytime in Tools → Vault.", fontSize = 11.sp, color = TextSecondary)
                    OutlinedTextField(
                        value = encryptPassword,
                        onValueChange = { encryptPassword = it },
                        label = { Text("Password (min 4 chars)") },
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Delete original after encrypt", fontSize = 12.sp, color = TextPrimary)
                        Switch(checked = encryptDeleteOrig, onCheckedChange = { encryptDeleteOrig = it })
                    }
                }
            },
            dismissButton = { TextButton(onClick = { encryptTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    enabled = encryptPassword.length >= 4,
                    onClick = {
                        val pw = encryptPassword
                        val del = encryptDeleteOrig
                        encryptTarget = null
                        scope.launch {
                            isBusyMessage = "Encrypting ${target.name}..."
                            val res = com.omnivault.explorer.tools.FileVaultManager.encryptFile(target, pw, del)
                            isBusyMessage = null
                            res.onSuccess {
                                Toast.makeText(context, "Encrypted to Download/OmniVault_Vault/${it.name}", Toast.LENGTH_LONG).show()
                                refreshTick++
                            }.onFailure {
                                Toast.makeText(context, "Encrypt failed: ${it.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                ) { Text("Encrypt") }
            }
        )
    }
    if (showBookmarks) {
        BookmarksSheetDialog(
            currentPath = currentPath,
            onJump = { target -> navigateTo(target); selectedPaths = emptySet(); activeFilter = FileFilter.ALL },
            onDismiss = { showBookmarks = false }
        )
    }

    textEditTarget?.let { (f, title, saveCb) ->
        TextEditorDialog(f, title, saveCb, { textEditTarget = null }, { refreshTick++ })
    }
    hexViewTarget?.let { (f, title) -> HexViewerDialog(f, title) { hexViewTarget = null } }
    imageViewTarget?.let { (f, title) -> ImagePreviewDialog(f, title) { imageViewTarget = null } }
    videoViewTarget?.let { (f, title) -> VideoPlayerDialog(file = f, titleOverride = title) { videoViewTarget = null } }
    audioViewTarget?.let { (f, title) -> AudioPlayerDialog(file = f, titleOverride = title) { audioViewTarget = null } }
    audioStudioTarget?.let { (queue, idx) ->
        MediaStudioDialog(initialFiles = queue, startIndex = idx, onDismiss = { audioStudioTarget = null })
    }
    photoEditTarget?.let { img ->
        PhotoEditorDialog(
            imageFile = img,
            onSaved = { saved ->
                Toast.makeText(context, "Saved copy: ${saved.name}", Toast.LENGTH_LONG).show()
                refreshTick++
            },
            onDismiss = { photoEditTarget = null }
        )
    }
    codeEditTarget?.let { file ->
        CodeEditorDialog(file = file, onSaved = { refreshTick++ }, onDismiss = { codeEditTarget = null })
    }
    sqliteViewTarget?.let { db ->
        SqliteViewerDialog(dbFile = db, onDismiss = { sqliteViewTarget = null })
    }
    markupViewTarget?.let { file ->
        WebMarkupPreviewDialog(file = file, onDismiss = { markupViewTarget = null })
    }
    batchConvertTarget?.let { files ->
        BatchConverterDialog(files = files, onDone = { refreshTick++ }, onDismiss = { batchConvertTarget = null })
    }
    extractedInfoDialog?.let { (title, body) ->
        val clip = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { extractedInfoDialog = null },
            containerColor = SurfaceCard,
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Text(
                    body,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = TextPrimary,
                    modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        val outDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OmniVault_OCR").apply { mkdirs() }
                        val clean = title.replace(Regex("[^a-zA-Z0-9._-]+"), "_").take(36)
                        val pdfOut = File(outDir, "${clean}_${System.currentTimeMillis()}.pdf")
                        val res = SmartOcrEngine.saveTextAsPdf(body, title, pdfOut)
                        res.onSuccess {
                            Toast.makeText(context, "Saved PDF: Download/OmniVault_OCR/${it.name}", Toast.LENGTH_LONG).show()
                            refreshTick++
                        }.onFailure {
                            Toast.makeText(context, "PDF save failed: ${it.message}", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Save PDF") }
                    TextButton(onClick = {
                        clip.setText(androidx.compose.ui.text.AnnotatedString(body))
                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                    }) { Text("Copy") }
                }
            },
            dismissButton = {
                TextButton(onClick = { extractedInfoDialog = null }) { Text("Close") }
            }
        )
    }
    cloudUploadTarget?.let { file ->
        CloudAccountsDialog(uploadFile = file, onDismiss = { cloudUploadTarget = null })
    }
    castFileTarget?.let { (f, title) -> CastToDeviceDialog(file = f, titleOverride = title, onDismiss = { castFileTarget = null }) }
    apkInspectTarget?.let { apk -> ApkInspectorDialog(apkFile = apk, onDone = { refreshTick++ }, onDismiss = { apkInspectTarget = null }) }
    deleteFailureInfo?.let { (failedEntry, details) ->
        AlertDialog(
            onDismissRequest = { deleteFailureInfo = null },
            containerColor = SurfaceCard,
            title = { Text("Delete Blocked by Android", color = AccentRose, fontSize = 17.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    failedEntry?.let {
                        Text(it.name, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)
                    }
                    Text(
                        details,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = AccentAmber,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BgDeep, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    )
                    Text(
                        "On some Android 14–16 OEM ROMs (OxygenOS/ColorOS/OneUI), even Shizuku (uid=2000) can be denied unlink() inside another app's Android/data folder. You can try reclaiming space by truncating the file to 0 B, open System Files, or delete from inside the source app (e.g. Telegram X).",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    if (failedEntry != null && !failedEntry.isDirectory) {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = BgDeep),
                            onClick = {
                                val target = failedEntry
                                deleteFailureInfo = null
                                scope.launch {
                                    isBusyMessage = "Truncating ${target.name} to 0 B..."
                                    val (ok, msg) = repo.truncateFileToZero(target)
                                    isBusyMessage = null
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    if (ok) refreshTick++
                                }
                            }
                        ) { Text("Truncate to 0 B (Reclaim Space)", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { FileUtils.copyToClipboard(context, "Delete Error", details) }) {
                        Text("Copy Error", fontSize = 12.sp)
                    }
                    TextButton(onClick = { FileUtils.openSystemDocumentsUi(context) }) {
                        Text("System Files", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { deleteFailureInfo = null }) { Text("Close") }
            }
        )
    }
    checksumTarget?.let { (entry, local) -> ChecksumsDialog(entry, local) { checksumTarget = null } }
    statsEntry?.let { entry -> PathStatsDialog(entry) { statsEntry = null } }
    zipViewFile?.let { f ->
        ZipContentsDialog(
            file = f,
            onExtract = {
                scope.launch {
                    val dest = File(currentPath, f.nameWithoutExtension)
                    val ok = ArchiveManager.extractZip(f, dest)
                    Toast.makeText(context, if (ok) "Extracted to ${dest.name}" else "Extract failed", Toast.LENGTH_SHORT).show()
                    refreshTick++
                }
            },
            onDismiss = { zipViewFile = null }
        )
    }
}

@Composable
private fun ClickableBreadcrumbs(
    currentPath: String,
    primaryRoot: String,
    onNavigate: (String) -> Unit
) {
    val segments = remember(currentPath, primaryRoot) {
        if (currentPath.startsWith(primaryRoot)) {
            val rel = currentPath.removePrefix(primaryRoot).trim('/')
            val list = mutableListOf("Internal" to primaryRoot)
            if (rel.isNotEmpty()) {
                var acc = primaryRoot
                for (part in rel.split('/')) {
                    acc = "$acc/$part"
                    list.add(part to acc)
                }
            }
            list
        } else {
            val list = mutableListOf("/" to "/")
            var acc = ""
            for (part in currentPath.trim('/').split('/').filter { it.isNotEmpty() }) {
                acc = "$acc/$part"
                list.add(part to acc)
            }
            list
        }
    }

    val scroll = rememberScrollState()
    LaunchedEffect(currentPath) { scroll.animateScrollTo(scroll.maxValue) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgDeep, RoundedCornerShape(8.dp))
            .horizontalScroll(scroll)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { idx, (label, path) ->
            val isLast = idx == segments.lastIndex
            Text(
                label,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = if (isLast) FontWeight.Bold else FontWeight.Normal,
                color = if (isLast) AccentCyan else TextSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onNavigate(path) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
            if (!isLast) {
                Text("›", color = BorderSubtle, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun QuickChip(label: String, accent: Color = AccentCyan, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = BgDeep,
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Text(
            label,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun BatchActionChip(
    icon: ImageVector,
    label: String,
    tint: Color = TextPrimary,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = BgDeep.copy(alpha = 0.6f),
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(16.dp))
            Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SmallFabItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = SurfaceCard,
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.clickable(onClick = onClick)
        ) {
            Text(label, fontSize = 12.sp, color = TextPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
        }
        SmallFloatingActionButton(
            onClick = onClick,
            containerColor = SurfaceElevated,
            contentColor = AccentCyan
        ) {
            Icon(icon, label, modifier = Modifier.size(18.dp))
        }
    }
}

private fun iconAndColorFor(entry: FileEntry): Pair<ImageVector, Color> = when {
    entry.isDirectory -> Icons.Default.Folder to (if (entry.isHidden) AccentAmber else AccentCyan)
    FileUtils.isApk(entry.name) -> Icons.Default.Android to AccentGreen
    FileUtils.isPdf(entry.name) -> Icons.Default.PictureAsPdf to AccentRose
    FileUtils.isVideo(entry.name) -> Icons.Default.Movie to Color(0xFF60A5FA)
    FileUtils.isImage(entry.name) -> Icons.Default.Image to Color(0xFF2DD4BF)
    FileUtils.isAudio(entry.name) -> Icons.Default.AudioFile to AccentViolet
    FileUtils.isArchive(entry.name) -> Icons.Default.FolderZip to Color(0xFFFB923C)
    FileUtils.isDoc(entry.name) -> Icons.Default.Description to AccentCyan
    entry.isHidden -> Icons.AutoMirrored.Filled.InsertDriveFile to AccentAmber
    else -> Icons.AutoMirrored.Filled.InsertDriveFile to TextSecondary
}

@Composable
private fun EntryThumbnailBox(entry: FileEntry, sizeDp: Int) {
    val (icon, tint) = iconAndColorFor(entry)
    val canThumb = entry.source == FileSource.LOCAL && !entry.isDirectory &&
        (FileUtils.isImage(entry.name) || FileUtils.isVideo(entry.name))
    var thumb by remember(entry.path) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.path, canThumb) {
        if (canThumb) {
            thumb = ThumbnailLoader.load(entry.path, FileUtils.isVideo(entry.name), sizeDp * 3)
        }
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb!!.asImageBitmap(),
                contentDescription = entry.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            if (FileUtils.isVideo(entry.name)) {
                Icon(Icons.Default.PlayCircle, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size((sizeDp * 0.48f).dp))
            }
        } else {
            Icon(icon, null, tint = tint, modifier = Modifier.size((sizeDp * 0.56f).dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    entry: FileEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color(0xFF0C3554) else SurfaceCard)
            .border(1.dp, if (selected) AccentCyan else BorderSubtle, RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EntryThumbnailBox(entry, sizeDp = 42)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.name,
                color = if (entry.isHidden) AccentAmber else TextPrimary,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (entry.isDirectory) {
                        if (entry.childCount != null) "${entry.childCount} items" else "Folder"
                    } else FileUtils.formatBytes(entry.size),
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                if (entry.isHidden) {
                    Text("• HIDDEN", fontSize = 10.sp, color = AccentAmber, fontWeight = FontWeight.Bold)
                }
                if (entry.source == FileSource.SHIZUKU) {
                    Text("• SHIZUKU", fontSize = 10.sp, color = AccentGreen, fontWeight = FontWeight.Bold)
                }
            }
        }
        IconButton(onClick = onMoreClick, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.MoreVert, "More", tint = TextSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    entry: FileEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color(0xFF0C3554) else SurfaceCard)
            .border(1.dp, if (selected) AccentCyan else BorderSubtle, RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        EntryThumbnailBox(entry, sizeDp = 56)
        Text(
            entry.name,
            color = if (entry.isHidden) AccentAmber else TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            if (entry.isDirectory) "Folder" else FileUtils.formatBytes(entry.size),
            fontSize = 10.sp,
            color = TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = TextPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = tint, fontSize = 13.sp)
    }
}

@Composable
private fun RestrictedBanner(
    reason: String,
    needsShizuku: Boolean,
    shizukuStatus: ShizukuStatus,
    onSetupShizuku: () -> Unit,
    onAuthorizeShizuku: () -> Unit,
    onOpenSystemFiles: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.Lock, null, tint = AccentAmber, modifier = Modifier.size(54.dp))
        Spacer(Modifier.height(12.dp))
        Text("Restricted by Android", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(8.dp))
        Text(reason, fontSize = 13.sp, color = TextSecondary)
        Spacer(Modifier.height(18.dp))
        if (needsShizuku) {
            if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                Button(onClick = onAuthorizeShizuku) { Text("Authorize Shizuku Now") }
            } else {
                Button(onClick = onSetupShizuku) { Text("Open Developer Options / Shizuku Guide") }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onOpenSystemFiles) { Text("Try System Files App (DocumentsUI)") }
        }
    }
}
