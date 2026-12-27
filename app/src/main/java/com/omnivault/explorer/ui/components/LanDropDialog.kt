package com.omnivault.explorer.ui.components

import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.NetworkDeviceType
import com.omnivault.explorer.network.LanDropManager
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun LanDropDialog(
    filesToSend: List<File> = emptyList(),
    onOpenInboxFolder: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val discovery = app.networkDiscovery
    val devices by discovery.devices.collectAsState()
    val isScanning by discovery.isScanning.collectAsState()
    val tvState by TvServerService.state.collectAsState()
    val transfers by LanDropManager.transfers.collectAsState()
    val received by LanDropManager.receivedFiles.collectAsState()
    val stagedDownloads by LanDropManager.stagedDownloads.collectAsState()
    val scope = rememberCoroutineScope()

    val candidateDevices = remember(devices) {
        devices.filter { it.type != NetworkDeviceType.ROUTER }
    }
    val selectedIps = remember { mutableStateListOf<String>() }
    var manualIp by remember { mutableStateOf("") }
    var tabIndex by remember { mutableStateOf(if (filesToSend.isNotEmpty()) 0 else 1) }

    val shortDropUrl = remember(tvState.isRunning, tvState.url) {
        if (tvState.isRunning && tvState.url.isNotBlank()) "${tvState.url.trimEnd('/')}/d" else ""
    }
    val qrBitmap = remember(shortDropUrl) {
        if (shortDropUrl.isNotBlank()) FileUtils.generateQrBitmap(shortDropUrl, 340) else null
    }
    val serverQrBitmap = remember(tvState.isRunning, tvState.url) {
        if (tvState.isRunning && tvState.url.isNotBlank()) FileUtils.generateQrBitmap(tvState.url, 260) else null
    }

    val hostAsTvLink: (List<File>) -> Unit = { files ->
        if (files.isNotEmpty()) LanDropManager.stageForTvDownload(files)
        if (!tvState.isRunning) {
            TvServerService.start(
                context, 8080, false, "", true,
                Environment.getExternalStorageDirectory().absolutePath
            )
        }
        tabIndex = 1
        Toast.makeText(context, "Ready! Open the /d link on your TV browser", Toast.LENGTH_LONG).show()
    }

    LaunchedEffect(Unit) {
        if (devices.isEmpty()) discovery.startScan()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .systemBarsPadding()
                .imePadding()
                .padding(10.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(18.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Header
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SwapHoriz, null, tint = AccentCyan, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("OmniDrop LAN Transfer", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                            Text(
                                if (filesToSend.isNotEmpty()) "${filesToSend.size} file(s) ready to beam or share via TV link"
                                else "Send & receive files across Wi-Fi / Hotspot",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                    }

                    // Collapsible instructions explaining BOTH modes clearly
                    CollapsibleGuideCard(
                        title = "How OmniDrop Works (Read This for Mi TV!)",
                        bullets = listOf(
                            "Method A — Direct Send (Green 'OmniVault Ready')" to "Works instantaneously between two phones/TVs that BOTH have OmniVault running with TV Server turned ON (port 8080).",
                            "Method B — TV / iPhone / PC WITHOUT OmniVault" to "A normal Android TV (like MiTV-AXSO0) doesn't listen on port 8080 until OmniVault is installed. Tap 'Host TV Link (/d)' to generate a short download link + QR you open in the TV browser!",
                            "First time installing OmniVault on Mi TV?" to "Pick OmniVaultExplorer.apk → tap 'Host TV Link (/d)' → open http://<phone-ip>:8080/d in your TV browser (or Downloader app) to download & install it once."
                        ),
                        initiallyExpanded = false
                    )

                    TabRow(selectedTabIndex = tabIndex, containerColor = BgDeep) {
                        Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Send", fontSize = 12.sp) })
                        Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("TV Link / Web", fontSize = 11.sp, maxLines = 1) })
                        Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("Transfers (${transfers.size})", fontSize = 11.sp, maxLines = 1) })
                    }

                    when (tabIndex) {
                        0 -> {
                            if (filesToSend.isNotEmpty()) {
                                Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                                    Text(
                                        "Queued: " + filesToSend.joinToString(", ") { "${it.name} (${FileUtils.formatBytes(it.length())})" },
                                        fontSize = 11.sp,
                                        color = AccentCyan,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth().padding(10.dp)
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = manualIp,
                                    onValueChange = { manualIp = it },
                                    placeholder = { Text("Receiver IP (e.g. 192.168.0.6)", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(onClick = { discovery.startScan() }, enabled = !isScanning) {
                                    Text(if (isScanning) "..." else "Scan", fontSize = 11.sp)
                                }
                            }

                            if (candidateDevices.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Devices on Same Network (${candidateDevices.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    TextButton(onClick = {
                                        if (selectedIps.size == candidateDevices.size) selectedIps.clear()
                                        else {
                                            selectedIps.clear()
                                            selectedIps.addAll(candidateDevices.map { it.ip })
                                        }
                                    }) {
                                        Text(if (selectedIps.size == candidateDevices.size) "Clear" else "Select All", fontSize = 11.sp)
                                    }
                                }
                            }

                            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(candidateDevices, key = { it.ip }) { dev ->
                                    val checked = selectedIps.contains(dev.ip)
                                    val ready = dev.omniVaultUrl != null
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (checked) AccentCyan.copy(alpha = 0.14f) else BgDeep,
                                        border = BorderStroke(1.dp, if (checked) AccentCyan else if (ready) AccentGreen.copy(alpha = 0.45f) else BorderSubtle),
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            if (checked) selectedIps.remove(dev.ip) else selectedIps.add(dev.ip)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Checkbox(checked = checked, onCheckedChange = {
                                                if (it && !selectedIps.contains(dev.ip)) selectedIps.add(dev.ip)
                                                if (!it) selectedIps.remove(dev.ip)
                                            })
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(dev.name, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${dev.ip} • ${dev.type.label}", fontSize = 10.sp, color = TextSecondary)
                                                Text(
                                                    if (ready) "✓ OmniVault Ready (Direct Send works)"
                                                    else "⚠ No OmniVault receiver on port 8080 — use 'Host TV Link (/d)' below",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (ready) AccentGreen else AccentAmber
                                                )
                                            }
                                        }
                                    }
                                }
                                if (candidateDevices.isEmpty()) {
                                    item {
                                        Text(
                                            "No peer devices found yet. Tap Scan, enter an IP above, or tap 'Host TV Link (/d)' below so ANY TV/phone browser can download right from this phone.",
                                            fontSize = 11.sp,
                                            color = TextSecondary,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }

                            // Sticky safe bottom action buttons (always visible above gesture bar!)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (filesToSend.isNotEmpty()) {
                                    OutlinedButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.7f)),
                                        onClick = { hostAsTvLink(filesToSend) }
                                    ) {
                                        Icon(Icons.Default.QrCode2, null, tint = AccentGreen, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Host TV Link (/d) — Best for Mi TV / Browser", fontSize = 12.sp, color = AccentGreen)
                                    }
                                }
                                Button(
                                    enabled = filesToSend.isNotEmpty() && (selectedIps.isNotEmpty() || manualIp.isNotBlank()),
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    onClick = {
                                        val targets = candidateDevices.filter { selectedIps.contains(it.ip) }
                                        val ipText = manualIp.trim()
                                        scope.launch {
                                            tabIndex = 2
                                            if (targets.isNotEmpty()) LanDropManager.sendFilesToDevices(filesToSend, targets)
                                            if (ipText.isNotEmpty() && targets.none { it.ip == ipText }) {
                                                LanDropManager.sendFilesToIp(filesToSend, ipText)
                                            }
                                        }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    val count = selectedIps.size + if (manualIp.isNotBlank() && !selectedIps.contains(manualIp.trim())) 1 else 0
                                    Text("Direct Send to $count Device(s)")
                                }
                            }
                        }

                        1 -> {
                            val inboxDir = remember { LanDropManager.dropInboxDir() }
                            Column(
                                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (filesToSend.isNotEmpty() && stagedDownloads.none { s -> filesToSend.any { it.absolutePath == s.file.absolutePath } }) {
                                    Button(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = { hostAsTvLink(filesToSend) }
                                    ) {
                                        Icon(Icons.Default.CloudUpload, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Stage ${filesToSend.size} Selected File(s) at /d")
                                    }
                                }

                                if (tvState.isRunning && qrBitmap != null) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = BgDeep,
                                        border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text("Open This Short Link on Your TV Browser:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentGreen)
                                            Text(shortDropUrl, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = AccentCyan)
                                            Box(modifier = Modifier.background(Color.White, RoundedCornerShape(10.dp)).padding(8.dp)) {
                                                Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = "Short Drop URL QR", modifier = Modifier.size(145.dp))
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(onClick = { FileUtils.copyToClipboard(context, "OmniDrop Link", shortDropUrl) }) {
                                                    Text("Copy /d Link", fontSize = 11.sp)
                                                }
                                                OutlinedButton(onClick = { FileUtils.openUrlInBrowser(context, shortDropUrl) }) {
                                                    Text("Preview", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Button(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = { hostAsTvLink(filesToSend) }
                                    ) {
                                        Text("Start Receiver & Host /d Link (Port 8080)")
                                    }
                                }

                                if (stagedDownloads.isNotEmpty()) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Files Hosted at /d (${stagedDownloads.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentCyan)
                                        TextButton(onClick = { LanDropManager.clearStagedDownloads() }) { Text("Clear", fontSize = 11.sp) }
                                    }
                                    stagedDownloads.forEach { s ->
                                        Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle), modifier = Modifier.fillMaxWidth()) {
                                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(s.file.name, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(FileUtils.formatBytes(s.file.length()), fontSize = 10.sp, color = TextSecondary)
                                                }
                                                IconButton(modifier = Modifier.size(28.dp), onClick = { LanDropManager.removeStagedDownload(s.id) }) {
                                                    Icon(Icons.Default.Close, "Remove", tint = AccentRose, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }

                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        onOpenInboxFolder(inboxDir.absolutePath)
                                        onDismiss()
                                    }
                                ) {
                                    Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open Drop Inbox (Download/OmniVault_Drop)", fontSize = 11.sp)
                                }

                                if (tvState.isRunning && serverQrBitmap != null) {
                                    Text("Full Browser Explorer: ${tvState.url}", fontSize = 10.sp, color = TextSecondary)
                                }

                                if (received.isNotEmpty()) {
                                    Text("Recently Received", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentGreen, modifier = Modifier.fillMaxWidth())
                                    received.forEach { line ->
                                        Text("• $line", fontSize = 11.sp, color = TextPrimary, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }

                        2 -> {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${transfers.size} transfer(s)", fontSize = 11.sp, color = TextSecondary)
                                Row {
                                    TextButton(onClick = { LanDropManager.clearHistory() }) { Text("Clear Finished", fontSize = 11.sp) }
                                    if (transfers.isNotEmpty()) {
                                        TextButton(onClick = { LanDropManager.clearAllHistory() }) { Text("Clear All", fontSize = 11.sp, color = AccentRose) }
                                    }
                                }
                            }
                            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(transfers, key = { it.id }) { t ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = BgDeep,
                                        border = BorderStroke(1.dp, if (t.failed) AccentRose.copy(alpha = 0.55f) else if (t.done) AccentGreen.copy(alpha = 0.5f) else BorderSubtle)
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                Text(t.fileName, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                Text("→ ${t.targetLabel}", fontSize = 10.sp, color = AccentCyan, modifier = Modifier.padding(horizontal = 6.dp))
                                                IconButton(modifier = Modifier.size(22.dp), onClick = { LanDropManager.removeTask(t.id) }) {
                                                    Icon(Icons.Default.Close, "Remove", tint = TextSecondary, modifier = Modifier.size(14.dp))
                                                }
                                            }
                                            LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth(), color = if (t.failed) AccentRose else if (t.done) AccentGreen else AccentCyan)
                                            Text(t.status, fontSize = 10.sp, color = if (t.failed) AccentRose else if (t.done) AccentGreen else TextSecondary)
                                            Text("${FileUtils.formatBytes(t.sentBytes)} / ${FileUtils.formatBytes(t.totalBytes)}", fontSize = 10.sp, color = TextSecondary)
                                            if (t.failed) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    if (t.sourcePath != null) {
                                                        Button(
                                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                            onClick = { hostAsTvLink(listOf(File(t.sourcePath))) }
                                                        ) {
                                                            Text("Host TV Link (/d)", fontSize = 10.sp)
                                                        }
                                                        OutlinedButton(
                                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                            onClick = { scope.launch { LanDropManager.retryTask(t) } }
                                                        ) {
                                                            Text("Retry Direct", fontSize = 10.sp)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (transfers.isEmpty()) {
                                    item { Text("No active or recent transfers yet.", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(12.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
