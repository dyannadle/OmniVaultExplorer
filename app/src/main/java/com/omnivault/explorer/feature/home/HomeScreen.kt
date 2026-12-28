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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.server.LocalFtpServer
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.ui.theme.*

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
    val ui by viewModel.uiState.collectAsState()
    val prefs by viewModel.userPreferences.collectAsState()
    val roomFavs by viewModel.roomFavorites.collectAsState()
    val tvState by TvServerService.state.collectAsState()
    val ftpState by LocalFtpServer.state.collectAsState()
    val shizukuState by OmniVaultApp.instance.shizukuBridge.state.collectAsState()
    val bookmarks by OmniVaultApp.instance.bookmarksStore.bookmarks.collectAsState()
    val rootDetected = remember { OmniVaultApp.instance.storageRepository.isRootAvailable() }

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
                        Text("OmniVault Explorer", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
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

        // Storage Overview Card (real StatFs!)
        item {
            val pct = (ui.usedFraction * 100).toInt()
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth().clickable { onOpenStorage() }
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Storage, null, tint = AccentCyan)
                            Text("Internal Storage", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                        }
                        Text("$pct% used", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (pct > 85) AccentRose else AccentCyan)
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)).background(SurfaceElevated)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ui.usedFraction)
                                .fillMaxHeight()
                                .background(if (pct > 85) AccentRose else if (pct > 70) AccentAmber else AccentCyan, RoundedCornerShape(999.dp))
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Used: ${FileUtils.formatBytes(ui.usedBytes)} / ${FileUtils.formatBytes(ui.totalBytes)}", fontSize = 11.sp, color = TextSecondary)
                        Text("${FileUtils.formatBytes(ui.freeBytes)} free", fontSize = 11.sp, color = AccentGreen, fontWeight = FontWeight.SemiBold)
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

        // Suggested Tools
        if (prefs.homeShowSuggestedTools) {
            item {
                Text("Suggested Tools", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestedToolCard("Network Hub", "FTP, Scan, WoL", Icons.Default.Lan, AccentGreen, Modifier.weight(1f)) { onOpenToolsTab(7) }
                    SuggestedToolCard("Utilities", "PDF, Speed, Hash", Icons.Default.Build, AccentCyan, Modifier.weight(1f)) { onOpenToolsTab(6) }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestedToolCard("Private Vault", "AES-256 lock", Icons.Default.Lock, AccentViolet, Modifier.weight(1f)) { onOpenToolsTab(3) }
                    SuggestedToolCard("Backup & Sync", "Scheduled jobs", Icons.Default.Sync, AccentAmber, Modifier.weight(1f)) { onOpenToolsTab(5) }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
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
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier.clickable { onClick() }
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
            Column {
                Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
                Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1)
            }
        }
    }
}
