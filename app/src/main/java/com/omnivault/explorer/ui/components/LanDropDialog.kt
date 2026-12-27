package com.omnivault.explorer.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
    val scope = rememberCoroutineScope()

    val candidateDevices = remember(devices) {
        devices.filter { it.type != NetworkDeviceType.ROUTER }
    }
    val selectedIps = remember { mutableStateListOf<String>() }
    var manualIp by remember { mutableStateOf("") }
    var tabIndex by remember { mutableStateOf(if (filesToSend.isNotEmpty()) 0 else 1) }

    val qrBitmap = remember(tvState.url) {
        if (tvState.isRunning && tvState.url.isNotBlank()) FileUtils.generateQrBitmap(tvState.url, 320) else null
    }

    LaunchedEffect(Unit) {
        if (devices.isEmpty()) discovery.startScan()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            shape = RoundedCornerShape(18.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SwapHoriz, null, tint = AccentCyan, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("OmniDrop LAN Transfer", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                        Text(
                            if (filesToSend.isNotEmpty()) "${filesToSend.size} file(s) ready to beam across same network"
                            else "Send & receive files across all devices on Wi-Fi / Hotspot",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                }

                TabRow(selectedTabIndex = tabIndex, containerColor = BgDeep) {
                    Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Send", fontSize = 12.sp) })
                    Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Receive / Web", fontSize = 12.sp) })
                    Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("Transfers (${transfers.size})", fontSize = 12.sp) })
                }

                when (tabIndex) {
                    0 -> {
                        if (filesToSend.isNotEmpty()) {
                            Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                                Text(
                                    "Sending: " + filesToSend.joinToString(", ") { "${it.name} (${FileUtils.formatBytes(it.length())})" },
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
                                placeholder = { Text("Or enter receiver IP (e.g. 192.168.0.5)", fontSize = 11.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = { discovery.startScan() }, enabled = !isScanning) {
                                Text(if (isScanning) "..." else "Scan", fontSize = 11.sp)
                            }
                        }

                        if (candidateDevices.isNotEmpty()) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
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
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (checked) AccentCyan.copy(alpha = 0.14f) else BgDeep,
                                    border = BorderStroke(1.dp, if (checked) AccentCyan else BorderSubtle),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        if (checked) selectedIps.remove(dev.ip) else selectedIps.add(dev.ip)
                                    }
                                ) {
                                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Checkbox(checked = checked, onCheckedChange = {
                                            if (it && !selectedIps.contains(dev.ip)) selectedIps.add(dev.ip)
                                            if (!it) selectedIps.remove(dev.ip)
                                        })
                                        Column(Modifier.weight(1f)) {
                                            Text(dev.name, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = TextPrimary)
                                            Text("${dev.ip} • ${if (dev.omniVaultUrl != null) "OmniVault Ready" else dev.type.label}", fontSize = 10.sp, color = if (dev.omniVaultUrl != null) AccentGreen else TextSecondary)
                                        }
                                    }
                                }
                            }
                            if (candidateDevices.isEmpty()) {
                                item {
                                    Text(
                                        "No peer devices found yet. Make sure OmniVault TV Server is running on the other phone/TV, or type its IP above.",
                                        fontSize = 11.sp,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }

                        Button(
                            enabled = filesToSend.isNotEmpty() && (selectedIps.isNotEmpty() || manualIp.isNotBlank()),
                            modifier = Modifier.fillMaxWidth(),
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
                            Icon(Icons.Default.Send, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            val count = selectedIps.size + if (manualIp.isNotBlank() && !selectedIps.contains(manualIp.trim())) 1 else 0
                            Text("Send to $count Device(s)")
                        }
                    }

                    1 -> {
                        val inboxDir = remember { LanDropManager.dropInboxDir() }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "Other devices WITHOUT OmniVault (iPhone, PC, TV browser) can scan or open this URL to download/upload files directly:",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                            if (tvState.isRunning && qrBitmap != null) {
                                Box(modifier = Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp)) {
                                    Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = "Drop URL QR", modifier = Modifier.size(150.dp))
                                }
                                Text(tvState.url, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AccentCyan)
                            } else {
                                Button(onClick = {
                                    TvServerService.start(context, 8080, false, "", true, android.os.Environment.getExternalStorageDirectory().absolutePath)
                                    Toast.makeText(context, "OmniDrop Receiver Started!", Toast.LENGTH_SHORT).show()
                                }) {
                                    Text("Start Receiver Server (Port 8080)")
                                }
                            }

                            OutlinedButton(onClick = {
                                onOpenInboxFolder(inboxDir.absolutePath)
                                onDismiss()
                            }) {
                                Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Drop Inbox (Download/OmniVault_Drop)")
                            }

                            if (received.isNotEmpty()) {
                                Text("Recently Received", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentGreen, modifier = Modifier.fillMaxWidth())
                                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    items(received) { line ->
                                        Text("• $line", fontSize = 11.sp, color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { LanDropManager.clearHistory() }) { Text("Clear Finished", fontSize = 11.sp) }
                        }
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(transfers, key = { it.id }) { t ->
                                Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(t.fileName, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            Text("→ ${t.targetLabel}", fontSize = 10.sp, color = AccentCyan)
                                        }
                                        LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth(), color = if (t.failed) AccentRose else if (t.done) AccentGreen else AccentCyan)
                                        Text("${t.status} • ${FileUtils.formatBytes(t.sentBytes)} / ${FileUtils.formatBytes(t.totalBytes)}", fontSize = 10.sp, color = if (t.failed) AccentRose else if (t.done) AccentGreen else TextSecondary)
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
