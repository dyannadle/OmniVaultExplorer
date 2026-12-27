package com.omnivault.explorer.ui.screens

import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.AppThemeMode
import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.TvModeSetting
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.ui.components.AudioPlayerDialog
import com.omnivault.explorer.ui.components.VideoPlayerDialog
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

private data class TvTileItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit
)

/**
 * 10-foot Android TV Leanback UI mode with large D-pad–focusable tiles,
 * crisp focus rings, remote-friendly browsing, and instant video playback.
 */
@Composable
fun TvLeanbackScreen(
    onOpenNetworkShares: () -> Unit,
    onOpenLanDrop: () -> Unit,
    onExitTvMode: () -> Unit
) {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val tvState by TvServerService.state.collectAsState()
    val themeMode by app.settingsStore.themeMode.collectAsState()
    val scope = rememberCoroutineScope()
    val root = Environment.getExternalStorageDirectory().absolutePath

    var browserPath by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var playVideo by remember { mutableStateOf<File?>(null) }
    var playAudio by remember { mutableStateOf<File?>(null) }
    val netStatus = remember { FileUtils.getNetworkStatus(context) }

    LaunchedEffect(browserPath) {
        val p = browserPath ?: return@LaunchedEffect
        entries = app.storageRepository.listDirectory(p, showHidden = false).entries
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep)
            .padding(horizontal = 32.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top TV status strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (browserPath != null) {
                    TvFocusableButton(
                        label = "Back",
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        onClick = {
                            val cur = browserPath ?: return@TvFocusableButton
                            if (cur == root) {
                                browserPath = null
                            } else {
                                val parent = File(cur).parentFile?.absolutePath
                                browserPath = if (parent != null && parent.startsWith(root)) parent else null
                            }
                        }
                    )
                }
                Icon(Icons.Default.Tv, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(32.dp))
                Column {
                    Text("OmniVault Explorer TV", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text(
                        if (tvState.isRunning) "Server LIVE • ${tvState.url}" else "IP: ${netStatus.primaryIp ?: "Offline"} • Use D-Pad & OK",
                        fontSize = 12.sp,
                        color = if (tvState.isRunning) AccentGreen else TextSecondary
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvFocusableButton(
                    label = themeMode.label.substringBefore(" "),
                    icon = Icons.Default.Palette,
                    onClick = {
                        val next = AppThemeMode.entries[(themeMode.ordinal + 1) % AppThemeMode.entries.size]
                        app.settingsStore.setThemeMode(next)
                    }
                )
                TvFocusableButton(
                    label = "Phone UI",
                    icon = Icons.Default.Smartphone,
                    onClick = {
                        app.settingsStore.setTvModeSetting(TvModeSetting.OFF)
                        onExitTvMode()
                    }
                )
            }
        }

        if (browserPath == null) {
            val tiles = listOf(
                TvTileItem("Browse Files", "Internal storage & folders", Icons.Default.Folder, AccentCyan) {
                    browserPath = root
                },
                TvTileItem("Movies & Videos", "Play videos with remote", Icons.Default.Movie, AccentViolet) {
                    val m = File(root, "Movies")
                    browserPath = if (m.exists()) m.absolutePath else root
                },
                TvTileItem("Downloads", "APKs, media & dropped files", Icons.Default.Download, AccentGreen) {
                    val d = File(root, "Download")
                    browserPath = if (d.exists()) d.absolutePath else root
                },
                TvTileItem(
                    if (tvState.isRunning) "Stop TV Server" else "Start TV Server",
                    if (tvState.isRunning) "Running at ${tvState.url}" else "Receive files & casts from phone",
                    Icons.Default.WifiTethering,
                    if (tvState.isRunning) AccentRose else AccentBlue
                ) {
                    if (tvState.isRunning) {
                        TvServerService.stop(context)
                    } else {
                        TvServerService.start(context, 8080, false, "", true, root)
                        Toast.makeText(context, "TV Server & Drop Receiver started!", Toast.LENGTH_SHORT).show()
                    }
                },
                TvTileItem("OmniDrop Transfer", "Send/receive across LAN", Icons.Default.SwapHoriz, AccentAmber) {
                    onOpenLanDrop()
                },
                TvTileItem("Network Shares", "SMB / FTP / SFTP / NAS", Icons.Default.Lan, AccentCyan) {
                    onOpenNetworkShares()
                }
            )

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(tiles) { tile ->
                    TvDashboardTile(tile)
                }
            }
        } else {
            Text(
                browserPath!!.removePrefix(root).ifBlank { "/Internal Storage" },
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AccentCyan
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries, key = { it.path }) { entry ->
                    var focused by remember { mutableStateOf(false) }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (focused) SurfaceElevated else SurfaceCard,
                        border = BorderStroke(if (focused) 2.5.dp else 1.dp, if (focused) AccentCyan else BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focused = it.isFocused }
                            .focusable()
                            .clickable {
                                if (entry.isDirectory) {
                                    browserPath = entry.path
                                } else if (FileUtils.isVideo(entry.name)) {
                                    playVideo = File(entry.path)
                                } else if (FileUtils.isAudio(entry.name)) {
                                    playAudio = File(entry.path)
                                } else {
                                    scope.launch { FileUtils.openFileWithSystem(context, File(entry.path)) }
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                when {
                                    entry.isDirectory -> Icons.Default.Folder
                                    FileUtils.isVideo(entry.name) -> Icons.Default.Movie
                                    FileUtils.isAudio(entry.name) -> Icons.Default.MusicNote
                                    FileUtils.isImage(entry.name) -> Icons.Default.Image
                                    else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                },
                                contentDescription = null,
                                tint = if (entry.isDirectory) AccentAmber else AccentCyan,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(entry.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (entry.isDirectory) "Folder" else FileUtils.formatBytes(entry.size),
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                            if (focused) {
                                Text("OK", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentCyan)
                            }
                        }
                    }
                }
            }
        }
    }

    playVideo?.let { VideoPlayerDialog(file = it, onDismiss = { playVideo = null }) }
    playAudio?.let { AudioPlayerDialog(file = it, onDismiss = { playAudio = null }) }
}

@Composable
private fun TvDashboardTile(tile: TvTileItem) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (focused) SurfaceElevated else SurfaceCard,
        border = BorderStroke(if (focused) 3.dp else 1.dp, if (focused) tile.accent else BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .height(145.dp)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { tile.onClick() }
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(tile.accent.copy(alpha = if (focused) 0.25f else 0.14f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(tile.icon, contentDescription = tile.title, tint = tile.accent, modifier = Modifier.size(26.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tile.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tile.subtitle, fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TvFocusableButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (focused) AccentCyan.copy(alpha = 0.22f) else SurfaceCard,
        border = BorderStroke(if (focused) 2.dp else 1.dp, if (focused) AccentCyan else BorderSubtle),
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = label, tint = if (focused) AccentCyan else TextPrimary, modifier = Modifier.size(18.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (focused) AccentCyan else TextPrimary)
        }
    }
}
