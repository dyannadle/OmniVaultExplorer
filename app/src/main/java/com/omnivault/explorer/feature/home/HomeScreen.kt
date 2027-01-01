package com.omnivault.explorer.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.media.AudioPlaybackService
import com.omnivault.explorer.server.LocalFtpServer
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.tools.SystemMonitorEngine
import com.omnivault.explorer.ui.components.MediaStudioDialog
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    onOpenDrawer: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenTransfer: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenToolsTab: (Int) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val ui by viewModel.uiState.collectAsState()
    val prefs by viewModel.userPreferences.collectAsState()
    val roomFavs by viewModel.roomFavorites.collectAsState()
    val tvState by TvServerService.state.collectAsState()
    val ftpState by LocalFtpServer.state.collectAsState()
    val audioState by AudioPlaybackService.state.collectAsState()
    val shizukuState by OmniVaultApp.instance.shizukuBridge.state.collectAsState()
    val bookmarks by OmniVaultApp.instance.bookmarksStore.bookmarks.collectAsState()
    val rootDetected = remember { OmniVaultApp.instance.storageRepository.isRootAvailable() }

    var showMiniPlayerDialog by remember { mutableStateOf(false) }
    var showMirrorDialog by remember { mutableStateOf(false) }
    var showCloudDialog by remember { mutableStateOf(false) }
    var ramSummary by remember { mutableStateOf("RAM --") }
    var batterySummary by remember { mutableStateOf("Battery --") }
    var batteryPct by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            val mem = SystemMonitorEngine.readMemorySnapshot(context)
            val usedRam = (mem.totalMem - mem.availMem).coerceAtLeast(0L)
            val ramPct = if (mem.totalMem > 0L) ((usedRam * 100L) / mem.totalMem).toInt() else 0
            ramSummary = "$ramPct% (${FileUtils.formatBytes(mem.availMem)} free)"
            val bat = SystemMonitorEngine.readBatteryHealth(context)
            batteryPct = bat.levelPct
            batterySummary = "${bat.levelPct}% • ${bat.temperatureC}°C"
            delay(4000L)
        }
    }

    LaunchedEffect(shizukuState.status) {
        viewModel.refresh(
            hasShizuku = shizukuState.status.name == "CONNECTED",
            hasRoot = rootDetected
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BgDeep),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // App Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Open drawer", tint = TextPrimary)
                    }
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("OmniVault Explorer", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Surface(
                                color = AccentGreen.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text("v7", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = AccentGreen, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                            }
                        }
                        Text(ui.accessSummary, fontSize = 11.sp, color = if (ui.hasAllFilesAccess) AccentGreen else AccentAmber)
                    }
                }
                Row {
                    IconButton(onClick = { viewModel.refresh(shizukuState.status.name == "CONNECTED", rootDetected) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = TextSecondary)
                    }
                    IconButton(onClick = onOpenPermissions) {
                        Icon(Icons.Default.Security, contentDescription = "Permissions", tint = AccentCyan)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = TextSecondary)
                    }
                }
            }
        }

        // Live Mini Audio Player (appears whenever AudioPlaybackService holds a track)
        audioState.currentTrack?.let { track ->
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, AccentViolet.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth().clickable { showMiniPlayerDialog = true }
                ) {
                    Row(
                        modifier = Modifier
                            .background(Brush.horizontalGradient(listOf(AccentViolet.copy(alpha = 0.18f), Color.Transparent)))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp).background(AccentViolet.copy(alpha = 0.25f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.MusicNote, null, tint = AccentViolet, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(track.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Audio Studio • Tap for 5-band EQ & Queue", fontSize = 10.sp, color = TextSecondary, maxLines = 1)
                        }
                        IconButton(onClick = { AudioPlaybackService.sendAction(context, AudioPlaybackService.ACTION_TOGGLE) }) {
                            Icon(
                                if (audioState.isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                                contentDescription = "Play or pause",
                                tint = AccentViolet,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        IconButton(onClick = { AudioPlaybackService.sendAction(context, AudioPlaybackService.ACTION_NEXT) }) {
                            Icon(Icons.Default.SkipNext, contentDescription = "Next track", tint = TextPrimary)
                        }
                    }
                }
            }
        }

        // Ongoing Operations / Servers Banner (live!)
        if (tvState.isRunning || ftpState.isRunning) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AccentGreen.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth().clickable { onOpenTransfer() }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Active Local Services", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentGreen)
                        if (tvState.isRunning) {
                            Text("HTTP / TV Server: ${tvState.url} (${FileUtils.formatBytes(tvState.bytesServed)} served)", fontSize = 11.sp, color = TextPrimary)
                        }
                        if (ftpState.isRunning) {
                            Text("FTP Server: port ${ftpState.port} — ${ftpState.status}", fontSize = 11.sp, color = TextPrimary)
                        }
                    }
                }
            }
        }

        // Flagship Gradient Hero Storage Card (real StatFs!)
        item {
            val pct = (ui.usedFraction * 100).toInt()
            val accentBar = if (pct > 85) AccentRose else if (pct > 70) AccentAmber else AccentCyan
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, accentBar.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().clickable { onOpenStorage() }
            ) {
                Box(
                    modifier = Modifier.background(
                        Brush.linearGradient(
                            listOf(accentBar.copy(alpha = 0.18f), AccentViolet.copy(alpha = 0.10f), Color.Transparent)
                        )
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier.size(36.dp).background(accentBar.copy(alpha = 0.18f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Storage, null, tint = accentBar, modifier = Modifier.size(20.dp))
                                }
                                Column {
                                    Text("Internal Storage", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                    Text("${FileUtils.formatBytes(ui.usedBytes)} of ${FileUtils.formatBytes(ui.totalBytes)} used", fontSize = 11.sp, color = TextSecondary)
                                }
                            }
                            Surface(color = accentBar.copy(alpha = 0.18f), shape = RoundedCornerShape(999.dp)) {
                                Text("$pct%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accentBar, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(999.dp)).background(SurfaceElevated)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(ui.usedFraction)
                                    .fillMaxHeight()
                                    .background(Brush.horizontalGradient(listOf(accentBar, AccentViolet)), RoundedCornerShape(999.dp))
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            HeroPill("Free", FileUtils.formatBytes(ui.freeBytes), AccentGreen)
                            HeroPill("RAM", ramSummary, AccentCyan)
                            HeroPill("Battery", batterySummary, if (batteryPct < 20) AccentRose else AccentAmber)
                        }
                    }
                }
            }
        }

        // Permission banner when limited mode
        if (!ui.hasAllFilesAccess) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AccentAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Limited Storage Mode", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AccentAmber)
                            Text("Grant All Files Access to show recent files and full browsing.", fontSize = 11.sp, color = TextSecondary)
                        }
                        Button(onClick = onOpenPermissions) { Text("Setup", fontSize = 11.sp) }
                    }
                }
            }
        }

        // Category Shortcuts
        item {
            Text("Categories", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            val cats = listOf(
                Triple("Videos", Icons.Default.Movie, AccentViolet) to "Movies",
                Triple("Photos", Icons.Default.Image, AccentCyan) to "DCIM",
                Triple("Downloads", Icons.Default.Download, AccentGreen) to "Download",
                Triple("Documents", Icons.Default.Description, AccentAmber) to "Documents",
                Triple("Music", Icons.Default.MusicNote, AccentRose) to "Music",
                Triple("System APKs", Icons.Default.Android, AccentGreen) to "__APKS__"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(cats) { (meta, target) ->
                    val (label, icon, tint) = meta
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.width(92.dp).clickable {
                            if (target == "__APKS__") onOpenToolsTab(1)
                            else {
                                val root = android.os.Environment.getExternalStorageDirectory().absolutePath
                                onOpenFolder("$root/$target")
                            }
                        }
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Quick Access Folders
        if (ui.quickFolders.isNotEmpty()) {
            item {
                Text("Quick Access", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ui.quickFolders) { (name, path) ->
                        AssistChip(
                            onClick = { onOpenFolder(path) },
                            label = { Text(name, fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.Folder, null, tint = AccentAmber, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }

        // Favorites (Room + BookmarksStore)
        if (prefs.homeShowFavorites && (roomFavs.isNotEmpty() || bookmarks.isNotEmpty())) {
            item {
                Text("Favorites & Bookmarks", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
            }
            val combinedFavs = (roomFavs.map { it.label to it.uri } + bookmarks.map { it.label to it.path }).distinctBy { it.second }.take(5)
            items(combinedFavs) { (label, path) ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth().clickable { onOpenFolder(path) }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.Star, null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(path, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Power Studio Quick-Launch Grid (v7.0.0)
        if (prefs.homeShowSuggestedTools) {
            item {
                Text("Power Studio & Super Tools", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestedToolCard("Live Mirror", "TV • No Dev Mode", Icons.Default.ScreenShare, AccentGreen, Modifier.weight(1f)) { showMirrorDialog = true }
                    SuggestedToolCard("Cloud Drives", "Drive, DBX, OneDrive", Icons.Default.CloudQueue, AccentCyan, Modifier.weight(1f)) { showCloudDialog = true }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestedToolCard("Audio Studio", "EQ, Queue, Sleep", Icons.Default.Equalizer, AccentViolet, Modifier.weight(1f)) { onOpenToolsTab(10) }
                    SuggestedToolCard("Pro Monitor", "RAM, Net, Sensors", Icons.Default.Speed, AccentGreen, Modifier.weight(1f)) { onOpenToolsTab(9) }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestedToolCard("Folder Diff", "Compare & Convert", Icons.Default.CompareArrows, AccentAmber, Modifier.weight(1f)) { onOpenToolsTab(10) }
                    SuggestedToolCard("AI & OCR", "ML Kit, Search, Q&A", Icons.Default.AutoAwesome, AccentCyan, Modifier.weight(1f)) { onOpenToolsTab(8) }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestedToolCard("Network Hub", "FTP, Scan, WoL", Icons.Default.Lan, AccentGreen, Modifier.weight(1f)) { onOpenToolsTab(7) }
                    SuggestedToolCard("Private Vault", "AES-256 lock", Icons.Default.Lock, AccentViolet, Modifier.weight(1f)) { onOpenToolsTab(3) }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestedToolCard("Utilities", "PDF, Speed, Hash", Icons.Default.Build, AccentCyan, Modifier.weight(1f)) { onOpenToolsTab(6) }
                    SuggestedToolCard("Backup & Sync", "Scheduled jobs", Icons.Default.Sync, AccentAmber, Modifier.weight(1f)) { onOpenToolsTab(5) }
                }
            }
        }

        // Recent Files (real accessible files; private vault excluded!)
        if (prefs.homeShowRecents) {
            item {
                Text("Recent Files (Vault Excluded)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
            }
            if (ui.isLoading) {
                item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccentCyan) } }
            } else if (ui.recentFiles.isEmpty()) {
                item {
                    Text(
                        if (ui.hasAllFilesAccess) "No recent files found in standard folders yet." else "Grant storage access to list recent files here.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            } else {
                items(ui.recentFiles.take(8), key = { it.path }) { rf ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth().clickable {
                            onOpenFolder(java.io.File(rf.path).parent ?: rf.path)
                        }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                when {
                                    FileUtils.isVideo(rf.name) -> Icons.Default.Movie
                                    FileUtils.isImage(rf.name) -> Icons.Default.Image
                                    FileUtils.isAudio(rf.name) -> Icons.Default.MusicNote
                                    FileUtils.isPdf(rf.name) -> Icons.Default.PictureAsPdf
                                    else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                },
                                null,
                                tint = AccentCyan,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(rf.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(FileUtils.formatBytes(rf.sizeBytes), fontSize = 10.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showMiniPlayerDialog) {
        MediaStudioDialog(onDismiss = { showMiniPlayerDialog = false })
    }
    if (showMirrorDialog) {
        com.omnivault.explorer.ui.components.ScreenMirrorDialog(onDismiss = { showMirrorDialog = false })
    }
    if (showCloudDialog) {
        com.omnivault.explorer.ui.components.CloudAccountsDialog(onDismiss = { showCloudDialog = false })
    }
}

@Composable
private fun HeroPill(label: String, value: String, color: Color) {
    Column {
        Text(label, fontSize = 9.sp, color = TextSecondary)
        Text(value, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SuggestedToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        modifier = modifier.clickable { onClick() }
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier.size(32.dp).background(accent.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Column {
                Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
                Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1)
            }
        }
    }
}
