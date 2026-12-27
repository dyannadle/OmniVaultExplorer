package com.omnivault.explorer.ui.components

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
import com.omnivault.explorer.network.LanPowerTools
import com.omnivault.explorer.network.LocalSendClient
import com.omnivault.explorer.network.LocalSendPeerInfo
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
    val localSendPeers = remember { mutableStateMapOf<String, LocalSendPeerInfo>() }
    val selectedIps = remember { mutableStateListOf<String>() }
    var manualIp by remember { mutableStateOf("") }
    var tabIndex by remember { mutableStateOf(if (filesToSend.isNotEmpty()) 0 else 1) }
    var serverSelfTest by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var startingServer by remember { mutableStateOf(false) }

    val netStatus = remember { FileUtils.getNetworkStatus(context) }
    val liveIp = netStatus.primaryIp ?: tvState.ipAddresses.firstOrNull() ?: "127.0.0.1"
    val shortDropUrl = remember(tvState.isRunning, tvState.port, liveIp) {
        if (tvState.isRunning) "http://$liveIp:${tvState.port}/d" else ""
    }
    val qrBitmap = remember(shortDropUrl) {
        if (shortDropUrl.isNotBlank()) FileUtils.generateQrBitmap(shortDropUrl, 340) else null
    }

    val hostAsTvLink: (List<File>) -> Unit = { files ->
        scope.launch {
            startingServer = true
            if (files.isNotEmpty()) LanDropManager.stageForTvDownload(files)
            val ok = TvServerService.startAndWait(context, 8080)
            tabIndex = 1
            if (ok) {
                serverSelfTest = LanPowerTools.selfTestLocalServer(liveIp, 8080)
                Toast.makeText(context, "Ready! Open http://$liveIp:8080/d on TV browser", Toast.LENGTH_LONG).show()
            } else {
                serverSelfTest = false to (TvServerService.state.value.error ?: "Could not start HTTP server on port 8080")
            }
            startingServer = false
        }
    }

    // Automatically discover devices + check if any device (like Mi TV!) is running LocalSend (port 53317)
    LaunchedEffect(Unit) {
        if (devices.isEmpty()) discovery.startScan()
        if (tvState.isRunning) {
            TvServerService.refreshActiveUrl(context)
            serverSelfTest = LanPowerTools.selfTestLocalServer(liveIp, tvState.port)
        }
    }
    LaunchedEffect(candidateDevices) {
        candidateDevices.forEach { dev ->
            if (!localSendPeers.containsKey(dev.ip)) {
                launch {
                    LocalSendClient.probePeer(dev.ip)?.let { peer ->
                        localSendPeers[dev.ip] = peer
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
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
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SwapHoriz, null, tint = AccentCyan, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("OmniDrop + LocalSend Transfer", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                            Text(
                                "Phone IP: $liveIp • Direct Send, LocalSend (53317), or TV Link (/d)",
                                fontSize = 10.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                    }

                    CollapsibleGuideCard(
                        title = "3 Ways to Send Files to Your Mi TV (Guaranteed)",
                        bullets = listOf(
                            "1. LocalSend (Port 53317 — Zero typing!)" to "If you open LocalSend on your Mi TV, OmniVault automatically detects it and beams APKs/videos straight into LocalSend!",
                            "2. Direct OmniDrop (Port 8080)" to "Works instantaneously between devices that BOTH run OmniVault TV Server.",
                            "3. TV Browser Link (/d) — No app needed!" to "Tap 'Host TV Link (/d)' below. Wait for the green '✓ Server LIVE' badge, then open http://$liveIp:8080/d in your TV browser (or TV Bro / Downloader). You can also upload files BACK from TV to phone on the exact same page!"
                        ),
                        initiallyExpanded = false
                    )

                    TabRow(selectedTabIndex = tabIndex, containerColor = BgDeep) {
                        Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Send", fontSize = 12.sp) })
                        Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("TV Link /d", fontSize = 11.sp, maxLines = 1) })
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
                                    placeholder = { Text("IP (e.g. 192.168.0.6)", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(onClick = {
                                    localSendPeers.clear()
                                    discovery.startScan()
                                }, enabled = !isScanning) {
                                    Text(if (isScanning) "..." else "Scan", fontSize = 11.sp)
                                }
                            }

                            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(candidateDevices, key = { it.ip }) { dev ->
                                    val checked = selectedIps.contains(dev.ip)
                                    val omniReady = dev.omniVaultUrl != null
                                    val lsPeer = localSendPeers[dev.ip]
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (checked) AccentCyan.copy(alpha = 0.14f) else BgDeep,
                                        border = BorderStroke(
                                            1.dp,
                                            when {
                                                lsPeer != null -> AccentGreen
                                                omniReady -> AccentGreen.copy(alpha = 0.6f)
                                                checked -> AccentCyan
                                                else -> BorderSubtle
                                            }
                                        ),
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            if (checked) selectedIps.remove(dev.ip) else selectedIps.add(dev.ip)
                                        }
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Checkbox(checked = checked, onCheckedChange = {
                                                    if (it && !selectedIps.contains(dev.ip)) selectedIps.add(dev.ip)
                                                    if (!it) selectedIps.remove(dev.ip)
                                                })
                                                Column(Modifier.weight(1f)) {
                                                    Text(dev.name, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("${dev.ip} • ${dev.type.label}", fontSize = 10.sp, color = TextSecondary)
                                                    Text(
                                                        when {
                                                            lsPeer != null -> "⚡ LocalSend Detected (${lsPeer.alias}) — Direct Send Ready!"
                                                            omniReady -> "✓ OmniVault Ready (Direct Send works)"
                                                            else -> "No receiver on 8080/53317 yet — open LocalSend on TV OR use Host TV Link (/d)"
                                                        },
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (lsPeer != null || omniReady) AccentGreen else AccentAmber
                                                    )
                                                }
                                            }
                                            if (lsPeer != null && filesToSend.isNotEmpty()) {
                                                Button(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    onClick = {
                                                        scope.launch {
                                                            tabIndex = 2
                                                            LanDropManager.sendFilesViaLocalSend(filesToSend, lsPeer)
                                                        }
                                                    }
                                                ) {
                                                    Text("Send Directly via LocalSend → ${lsPeer.alias}", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (candidateDevices.isEmpty()) {
                                    item {
                                        Text(
                                            "No devices discovered yet. Tap Scan, enter your TV IP above (e.g. 192.168.0.6), or tap 'Host TV Link (/d)' below.",
                                            fontSize = 11.sp,
                                            color = TextSecondary,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (filesToSend.isNotEmpty()) {
                                    Button(
                                        modifier = Modifier.fillMaxWidth().height(46.dp),
                                        enabled = !startingServer,
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color(0xFF052018)),
                                        onClick = { hostAsTvLink(filesToSend) }
                                    ) {
                                        Icon(Icons.Default.QrCode2, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (startingServer) "Starting Server..." else "Host TV Link (/d) — Works on Every TV!", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        enabled = filesToSend.isNotEmpty() && manualIp.isNotBlank(),
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val ip = manualIp.trim()
                                            scope.launch {
                                                val peer = LocalSendClient.probePeer(ip)
                                                if (peer != null) {
                                                    tabIndex = 2
                                                    LanDropManager.sendFilesViaLocalSend(filesToSend, peer)
                                                } else {
                                                    Toast.makeText(context, "LocalSend not open on $ip:53317. Open LocalSend on TV first!", Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        }
                                    ) { Text("Try LocalSend", fontSize = 11.sp) }
                                    OutlinedButton(
                                        enabled = filesToSend.isNotEmpty() && (selectedIps.isNotEmpty() || manualIp.isNotBlank()),
                                        modifier = Modifier.weight(1f),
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
                                        Icon(Icons.AutoMirrored.Filled.Send, null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("OmniDrop", fontSize = 11.sp)
                                    }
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
                                serverSelfTest?.let { (ok, msg) ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = (if (ok) AccentGreen else AccentRose).copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, (if (ok) AccentGreen else AccentRose).copy(alpha = 0.6f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(msg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (ok) AccentGreen else AccentRose, modifier = Modifier.padding(10.dp))
                                    }
                                }

                                if (filesToSend.isNotEmpty() && stagedDownloads.none { s -> filesToSend.any { it.absolutePath == s.file.absolutePath } }) {
                                    Button(modifier = Modifier.fillMaxWidth(), onClick = { hostAsTvLink(filesToSend) }) {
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
                                            Text(shortDropUrl, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = AccentCyan)
                                            Box(modifier = Modifier.background(Color.White, RoundedCornerShape(10.dp)).padding(8.dp)) {
                                                Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = "Short Drop URL QR", modifier = Modifier.size(145.dp))
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                OutlinedButton(onClick = { FileUtils.copyToClipboard(context, "OmniDrop Link", shortDropUrl) }) {
                                                    Text("Copy Link", fontSize = 11.sp)
                                                }
                                                OutlinedButton(onClick = {
                                                    scope.launch { serverSelfTest = LanPowerTools.selfTestLocalServer(liveIp, tvState.port) }
                                                }) { Text("Re-Test", fontSize = 11.sp) }
                                                OutlinedButton(onClick = { FileUtils.openUrlInBrowser(context, shortDropUrl) }) {
                                                    Text("Preview", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Button(modifier = Modifier.fillMaxWidth(), onClick = { hostAsTvLink(filesToSend) }) {
                                        Text(if (startingServer) "Starting..." else "Start Server & Host /d Link")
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
                                    Text("Open Inbox (Download/OmniVault_Drop)", fontSize = 11.sp)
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
                                            if (t.failed && t.sourcePath != null) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                        onClick = { hostAsTvLink(listOf(File(t.sourcePath))) }
                                                    ) { Text("Host TV Link (/d)", fontSize = 10.sp) }
                                                    OutlinedButton(
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                        onClick = { scope.launch { LanDropManager.retryTask(t) } }
                                                    ) { Text("Retry Direct", fontSize = 10.sp) }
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
