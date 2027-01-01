package com.omnivault.explorer.feature.more

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.BuildConfig
import com.omnivault.explorer.ui.components.FileManagerHelpDialog
import com.omnivault.explorer.ui.components.LanDropDialog
import com.omnivault.explorer.ui.components.NetworkShareBrowserDialog
import com.omnivault.explorer.ui.theme.*

@Composable
fun MoreScreen(
    onOpenToolsTab: (Int) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenRecovery: () -> Unit
) {
    var showGuide by remember { mutableStateOf(false) }
    var showShares by remember { mutableStateOf(false) }
    var showDrop by remember { mutableStateOf(false) }
    var showCollections by remember { mutableStateOf(false) }
    var showMirror by remember { mutableStateOf(false) }
    var showCloud by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BgDeep),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column {
                Text("More Tools & Settings", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("OmniVault Explorer v${BuildConfig.VERSION_NAME} (Zero-Debug Pro)", fontSize = 12.sp, color = TextSecondary)
            }
        }

        item { SectionHeader("Explorer & Organization") }
        item {
            MoreMenuRow("Collections, Tags & Saved Searches", "Group file references, tag items & view recents", Icons.Default.CollectionsBookmark, AccentCyan) { showCollections = true }
        }

        item { SectionHeader("Storage & Recovery") }
        item {
            MoreMenuRow("Storage Analyzer", "Category breakdown, large files, empty folders", Icons.Default.PieChart, AccentCyan) { onOpenToolsTab(0) }
        }
        item {
            MoreMenuRow("Recycle Bin & Recovery", "Deleted items, MediaStore Trash & residual scan", Icons.Default.RestoreFromTrash, AccentAmber) { onOpenRecovery() }
        }
        item {
            MoreMenuRow("Private AES-256 Vault", "Encrypt & decrypt private .ovault files", Icons.Default.Lock, AccentViolet) { onOpenToolsTab(3) }
        }

        item { SectionHeader("Network, Cloud & Transfer") }
        item {
            MoreMenuRow("Live Screen Mirror (No Dev Mode)", "Mirror phone screen live to TV browser • Banking-Safe", Icons.Default.ScreenShare, AccentGreen) { showMirror = true }
        }
        item {
            MoreMenuRow("Cloud Drives (Drive / Dropbox / OneDrive)", "Full REST v2/v3 + PKCE OAuth • Keystore-encrypted tokens", Icons.Default.CloudQueue, AccentCyan) { showCloud = true }
        }
        item {
            MoreMenuRow("OmniDrop & LocalSend", "Beam files to TVs, phones & /d short browser link", Icons.Default.SwapHoriz, AccentCyan) { showDrop = true }
        }
        item {
            MoreMenuRow("SMB / FTP / SFTP / WebDAV Shares", "Connect PC shares, Router USB drives & NAS", Icons.Default.Lan, AccentGreen) { showShares = true }
        }
        item {
            MoreMenuRow("Network Hub", "Phone FTP Server (2121), LAN Scanner, WoL, Clips", Icons.Default.Router, AccentGreen) { onOpenToolsTab(7) }
        }

        item { SectionHeader("Power Tools & Apps") }
        item {
            MoreMenuRow("Root / System APK Manager", "Uninstall, freeze, backup & export CSV", Icons.Default.Android, AccentRose) { onOpenToolsTab(1) }
        }
        item {
            MoreMenuRow("Shell Console", "Execute Shizuku / Root commands", Icons.Default.Terminal, AccentAmber) { onOpenToolsTab(2) }
        }
        item {
            MoreMenuRow("Backup & Sync", "Scheduled WorkManager folder backup jobs", Icons.Default.Sync, AccentCyan) { onOpenToolsTab(5) }
        }
        item {
            MoreMenuRow("Studio & Diff (v6.0)", "Audio EQ, Photo Editor, Folder Diff, Batch Convert, TV Slideshow, QR & PDF Text", Icons.Default.Equalizer, AccentViolet) { onOpenToolsTab(10) }
        }
        item {
            MoreMenuRow("Pro System Monitor", "Live RAM/Heap/Net speeds, Battery Health, Sensors, Password Gen", Icons.Default.Speed, AccentGreen) { onOpenToolsTab(9) }
        }
        item {
            MoreMenuRow("AI & Automation", "NL search, doc summary/Q&A, tag suggestions & approval rules", Icons.Default.AutoAwesome, AccentCyan) { onOpenToolsTab(8) }
        }
        item {
            MoreMenuRow("Utilities", "Notes→PDF, LAN Speed Test, Hash/Base64, Diff", Icons.Default.Build, AccentViolet) { onOpenToolsTab(6) }
        }
        item {
            MoreMenuRow("Device Info & Crash Log", "RAM, storage, battery, Wi-Fi & diagnostics", Icons.Default.Info, TextSecondary) { onOpenToolsTab(4) }
        }

        item { SectionHeader("App & Help") }
        item {
            MoreMenuRow("Permissions & Access Engine", "Storage, Media, Shizuku, Root & Capability Matrix", Icons.Default.Security, AccentGreen) { onOpenPermissions() }
        }
        item {
            MoreMenuRow("Settings & Appearance", "Slate Dark, AMOLED, Ocean Midnight, Cyber Emerald, Light Material You & TV Mode", Icons.Default.Settings, AccentCyan) { onOpenSettings() }
        }
        item {
            MoreMenuRow("Complete Feature Guide (14 Topics)", "Searchable step-by-step instructions", Icons.AutoMirrored.Filled.MenuBook, AccentAmber) { showGuide = true }
        }
        item {
            MoreMenuRow("Replay Onboarding", "Review permission transparency & offline mode", Icons.Default.VerifiedUser, TextSecondary) { onOpenOnboarding() }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showGuide) FileManagerHelpDialog { showGuide = false }
    if (showShares) NetworkShareBrowserDialog { showShares = false }
    if (showDrop) LanDropDialog { showDrop = false }
    if (showMirror) com.omnivault.explorer.ui.components.ScreenMirrorDialog { showMirror = false }
    if (showCloud) com.omnivault.explorer.ui.components.CloudAccountsDialog { showCloud = false }
    if (showCollections) {
        com.omnivault.explorer.ui.components.CollectionsAndTagsDialog(
            onJumpToFolder = { onOpenRecovery() },
            onDismiss = { showCollections = false }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentCyan, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
}

@Composable
private fun MoreMenuRow(title: String, subtitle: String, icon: ImageVector, accent: Color, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier.size(38.dp).background(accent.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                Text(subtitle, fontSize = 11.sp, color = TextSecondary)
            }
            Icon(Icons.Default.ChevronRight, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
        }
    }
}
