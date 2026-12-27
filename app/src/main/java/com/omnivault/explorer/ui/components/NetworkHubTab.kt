package com.omnivault.explorer.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.network.DiscoveredServiceHost
import com.omnivault.explorer.network.LanPowerTools
import com.omnivault.explorer.server.LocalFtpServer
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch

/**
 * New v3.6.0 Power Hub tab inside Tools:
 * - Embedded Phone FTP Server (port 2121) for ANY TV file manager, Kodi, VLC, or Windows Explorer
 * - LAN /24 Service Scanner (SMB 445, FTP 21/2121, SFTP 22/8022, LocalSend 53317, OmniVault 8080, ADB 5555, Cast 8009)
 * - Wake-on-LAN (WoL) Magic Packet sender for waking PCs / NAS
 * - Persistent Clipboard History Manager (pin, copy, send to TV Bridge)
 */
@Composable
fun NetworkHubTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ftpState by LocalFtpServer.state.collectAsState()
    val clips by OmniVaultApp.instance.clipboardHistoryStore.items.collectAsState()
    val netStatus = remember { FileUtils.getNetworkStatus(context) }
    val localIp = netStatus.primaryIp ?: "127.0.0.1"

    var ftpPort by remember { mutableStateOf("2121") }
    var ftpUser by remember { mutableStateOf("") }
    var ftpPass by remember { mutableStateOf("") }
    var ftpWrite by remember { mutableStateOf(true) }

    var scanningLan by remember { mutableStateOf(false) }
    var lanHosts by remember { mutableStateOf<List<DiscoveredServiceHost>>(emptyList()) }

    var wolMac by remember { mutableStateOf("") }
    var clipInput by remember { mutableStateOf("") }

    var showSharesDialog by remember { mutableStateOf(false) }
    var shareHostPreset by remember { mutableStateOf("") }
    var showDropDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CollapsibleGuideCard(
                title = "How Network Hub Works",
                bullets = listOf(
                    "Built-in FTP Server (Port 2121)" to "Turn this ON so X-Plore, MiXplorer, Solid Explorer, Kodi, VLC, or Windows File Explorer can browse your phone via ftp://$localIp:2121.",
                    "LAN Service Scanner" to "Finds every device on your Wi-Fi exposing SMB (445), FTP (21/2121), SFTP (22/8022), LocalSend (53317), OmniVault (8080), ADB (5555), or Cast (8009).",
                    "Wake-on-LAN (WoL)" to "Enter your Windows PC or NAS MAC address to wake it remotely with a UDP Magic Packet.",
                    "Clipboard History" to "Save, pin, copy, or send snippets/links straight to your TV Link Bridge."
                ),
                initiallyExpanded = false
            )
        }

        // 1. Embedded Phone FTP Server
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, if (ftpState.isRunning) AccentGreen.copy(alpha = 0.6f) else BorderSubtle)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Built-in Phone FTP Server", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 14.sp)
                            Text(
                                if (ftpState.isRunning) "LIVE: ftp://$localIp:${ftpState.port}" else "Turn phone into an FTP server for TV / PC apps",
                                fontSize = 11.sp,
                                color = if (ftpState.isRunning) AccentGreen else TextSecondary
                            )
                        }
                        Switch(
                            checked = ftpState.isRunning,
                            onCheckedChange = { on ->
                                if (on) {
                                    LocalFtpServer.start(
                                        port = ftpPort.toIntOrNull() ?: 2121,
                                        user = ftpUser.trim(),
                                        pass = ftpPass,
                                        allowWrite = ftpWrite
                                    )
                                } else {
                                    LocalFtpServer.stop()
                                }
                            }
                        )
                    }
                    if (!ftpState.isRunning) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = ftpPort, onValueChange = { ftpPort = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true, modifier = Modifier.width(88.dp))
                            OutlinedTextField(value = ftpUser, onValueChange = { ftpUser = it }, label = { Text("User (blank=anon)") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        if (ftpUser.isNotBlank()) {
                            OutlinedTextField(value = ftpPass, onValueChange = { ftpPass = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = ftpWrite, onCheckedChange = { ftpWrite = it })
                            Text("Allow uploads / delete / mkdir", fontSize = 11.sp, color = TextPrimary)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { FileUtils.copyToClipboard(context, "FTP URL", "ftp://$localIp:${ftpState.port}") }) {
                                Text("Copy FTP URL", fontSize = 11.sp)
                            }
                            Text(ftpState.status, fontSize = 11.sp, color = AccentGreen, modifier = Modifier.align(Alignment.CenterVertically))
                        }
                    }
                    ftpState.error?.let { Text(it, fontSize = 11.sp, color = AccentRose) }
                }
            }
        }

        // 2. LAN Service Scanner
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("LAN Service Scanner (/24)", fontWeight = FontWeight.Bold, color = AccentGreen, fontSize = 14.sp)
                        Button(
                            enabled = !scanningLan && netStatus.primaryIp != null,
                            onClick = {
                                scanningLan = true
                                scope.launch {
                                    lanHosts = LanPowerTools.scanLanForServices(localIp)
                                    scanningLan = false
                                }
                            }
                        ) { Text(if (scanningLan) "Scanning..." else "Scan Wi-Fi", fontSize = 11.sp) }
                    }
                    Text("Phone IP: $localIp • Probes SMB, FTP, SFTP, LocalSend (53317), OmniVault (8080), ADB (5555), Cast (8009).", fontSize = 10.sp, color = TextSecondary)
                    if (lanHosts.isNotEmpty()) {
                        lanHosts.forEach { h ->
                            Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(h.ip, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = AccentCyan)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        items(h.openPorts.zip(h.services)) { (port, lbl) ->
                                            Surface(shape = RoundedCornerShape(6.dp), color = AccentGreen.copy(alpha = 0.14f)) {
                                                Text("$lbl ($port)", fontSize = 9.sp, color = AccentGreen, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (445 in h.openPorts || 21 in h.openPorts || 22 in h.openPorts || 8022 in h.openPorts) {
                                            OutlinedButton(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), onClick = {
                                                shareHostPreset = h.ip
                                                showSharesDialog = true
                                            }) { Text("Connect Share", fontSize = 10.sp) }
                                        }
                                        if (53317 in h.openPorts || 8080 in h.openPorts) {
                                            OutlinedButton(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), onClick = {
                                                showDropDialog = true
                                            }) { Text("OmniDrop / LocalSend", fontSize = 10.sp) }
                                        }
                                        if (80 in h.openPorts || 8080 in h.openPorts) {
                                            OutlinedButton(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), onClick = {
                                                val p = if (8080 in h.openPorts) 8080 else 80
                                                FileUtils.openUrlInBrowser(context, "http://${h.ip}:$p")
                                            }) { Text("Open HTTP", fontSize = 10.sp) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Wake-on-LAN
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Wake-on-LAN (Wake PC / NAS)", fontWeight = FontWeight.Bold, color = AccentAmber, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = wolMac, onValueChange = { wolMac = it }, label = { Text("MAC (AA:BB:CC:DD:EE:FF)") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = {
                            scope.launch {
                                LanPowerTools.sendWakeOnLan(wolMac)
                                    .onSuccess { Toast.makeText(context, "Magic Packet sent!", Toast.LENGTH_SHORT).show() }
                                    .onFailure { Toast.makeText(context, it.message ?: "Invalid MAC", Toast.LENGTH_LONG).show() }
                            }
                        }) { Text("Wake") }
                    }
                }
            }
        }

        // 4. Clipboard History Manager
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Clipboard History (${clips.size})", fontWeight = FontWeight.Bold, color = AccentViolet, fontSize = 14.sp)
                        TextButton(onClick = { OmniVaultApp.instance.clipboardHistoryStore.clearUnpinned() }) { Text("Clear Unpinned", fontSize = 10.sp) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = clipInput, onValueChange = { clipInput = it }, placeholder = { Text("Save link, snippet, or command...", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = {
                            if (clipInput.isNotBlank()) {
                                OmniVaultApp.instance.clipboardHistoryStore.add(clipInput)
                                clipInput = ""
                            }
                        }) { Text("Save", fontSize = 11.sp) }
                    }
                    clips.take(10).forEach { c ->
                        Row(
                            modifier = Modifier.fillMaxWidth().background(BgDeep, RoundedCornerShape(8.dp)).clickable { FileUtils.copyToClipboard(context, "Saved Clip", c.text) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(c.text, fontSize = 11.sp, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            IconButton(modifier = Modifier.size(26.dp), onClick = { OmniVaultApp.instance.clipboardHistoryStore.togglePin(c.id) }) {
                                Icon(if (c.pinned) Icons.Default.PushPin else Icons.Default.StarBorder, "Pin", tint = if (c.pinned) AccentAmber else TextSecondary, modifier = Modifier.size(15.dp))
                            }
                            IconButton(modifier = Modifier.size(26.dp), onClick = {
                                OmniVaultApp.instance.linkBridgeStore.addItem(c.text, "Phone Clip")
                                Toast.makeText(context, "Sent to TV Bridge!", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Default.Tv, "Send to TV", tint = AccentCyan, modifier = Modifier.size(15.dp))
                            }
                            IconButton(modifier = Modifier.size(26.dp), onClick = { OmniVaultApp.instance.clipboardHistoryStore.remove(c.id) }) {
                                Icon(Icons.Default.Close, "Delete", tint = AccentRose, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSharesDialog) {
        NetworkShareBrowserDialog(initialHost = shareHostPreset) { showSharesDialog = false }
    }
    if (showDropDialog) {
        LanDropDialog { showDropDialog = false }
    }
}
