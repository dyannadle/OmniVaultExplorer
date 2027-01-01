package com.omnivault.explorer.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.NetworkDevice
import com.omnivault.explorer.core.SharedLinkItem
import com.omnivault.explorer.network.PeerBrowserClient
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.ui.components.CastRemoteBar
import com.omnivault.explorer.ui.components.CastToDeviceDialog
import com.omnivault.explorer.ui.components.NetworkDeviceRow
import com.omnivault.explorer.ui.components.RemotePeerBrowserDialog
import com.omnivault.explorer.ui.components.VideoPlayerDialog
import com.omnivault.explorer.ui.components.AudioPlayerDialog
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun TvShareScreen() {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val tvState by TvServerService.state.collectAsState()
    val links by app.linkBridgeStore.items.collectAsState()
    val discovery = app.networkDiscovery
    val devices by discovery.devices.collectAsState()
    val isScanning by discovery.isScanning.collectAsState()
    val scanStatus by discovery.scanStatus.collectAsState()
    val scanDebugLog by discovery.scanDebugLog.collectAsState()
    val possibleApIsolation by discovery.possibleApIsolation.collectAsState()
    val castSession by discovery.castSession.collectAsState()
    val scope = rememberCoroutineScope()

    var portText by remember { mutableStateOf(tvState.port.toString()) }
    var pinEnabled by remember { mutableStateOf(tvState.pinEnabled) }
    var pinCode by remember { mutableStateOf(tvState.pinCode.ifBlank { "1234" }) }
    var allowUpload by remember { mutableStateOf(tvState.allowUpload) }
    val primaryRoot = remember { android.os.Environment.getExternalStorageDirectory().absolutePath }
    var selectedRootPath by remember { mutableStateOf(tvState.rootPath.ifBlank { primaryRoot }) }
    var linkDraft by remember { mutableStateOf("") }
    var manualIp by remember { mutableStateOf("") }
    var netStatus by remember { mutableStateOf(FileUtils.getNetworkStatus(context)) }
    var wifiDetails by remember { mutableStateOf(FileUtils.getWifiDetails(context)) }

    var browsePeerDevice by remember { mutableStateOf<NetworkDevice?>(null) }
    var castLinkItem by remember { mutableStateOf<SharedLinkItem?>(null) }
    var remoteStreamVideo by remember { mutableStateOf<Pair<String, String>?>(null) }
    var remoteStreamAudio by remember { mutableStateOf<Pair<String, String>?>(null) }
    var diagnoseIp by remember { mutableStateOf<String?>(null) }
    var qrContent by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        netStatus = FileUtils.getNetworkStatus(context)
        wifiDetails = FileUtils.getWifiDetails(context)
        if (netStatus.warning == null && devices.isEmpty() && !isScanning) {
            discovery.startScan()
        }
    }

    val qrBitmap = remember(tvState.url, tvState.isRunning) {
        if (tvState.isRunning && tvState.url.isNotBlank()) {
            FileUtils.generateQrBitmap(tvState.url, 420)
        } else null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("TV Cast, Devices & Local Host", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(
                    "Find TVs & devices on your Wi-Fi, cast videos, mirror your screen live, or host phone storage — ZERO Developer Mode, ZERO Debugging, ZERO Shizuku.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }

        // v7.0.0 Zero-Dev-Mode Live Screen Mirroring Banner
        item {
            var showMirror by remember { mutableStateOf(false) }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AccentGreen.copy(alpha = 0.14f),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentGreen.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().clickable { showMirror = true }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.ScreenShare, null, tint = AccentGreen, modifier = Modifier.size(24.dp))
                        Column {
                            Text("Mirror Phone Screen Live (No Dev Mode)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AccentGreen)
                            Text("Banking-safe MediaProjection • Opens in any TV / PC browser", fontSize = 11.sp, color = TextPrimary)
                        }
                    }
                    Button(onClick = { showMirror = true }) { Text("Start", fontSize = 11.sp) }
                }
            }
            if (showMirror) {
                com.omnivault.explorer.ui.components.ScreenMirrorDialog(onDismiss = { showMirror = false })
            }
        }

        // v3.4 Quick Hub: Wi-Fi Join QR, OmniDrop Transfer, Network Shares
        item {
            var showWifiQr by remember { mutableStateOf(false) }
            var showLanDrop by remember { mutableStateOf(false) }
            var showShares by remember { mutableStateOf(false) }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    onClick = { showLanDrop = true }
                ) {
                    Icon(Icons.Default.SwapHoriz, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("OmniDrop", fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    onClick = { showWifiQr = true }
                ) {
                    Icon(Icons.Default.QrCode2, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Wi-Fi QR", fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    onClick = { showShares = true }
                ) {
                    Icon(Icons.Default.Lan, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("SMB/FTP", fontSize = 11.sp, maxLines = 1)
                }
            }
            if (showWifiQr) com.omnivault.explorer.ui.components.WifiQrDialog { showWifiQr = false }
            if (showLanDrop) com.omnivault.explorer.ui.components.LanDropDialog { showLanDrop = false }
            if (showShares) com.omnivault.explorer.ui.components.NetworkShareBrowserDialog { showShares = false }
        }

        // Step-by-step instructions card
        item {
            com.omnivault.explorer.ui.components.CollapsibleGuideCard(
                title = "How to Connect Your TV (Read First)",
                bullets = listOf(
                    "1. Find your TV's Local IP (NOT public ISP IP)" to "On your TV go to Settings → Network & Internet → your Wi-Fi. Look for an IP starting with 192.168.x.x (for example 192.168.0.5).",
                    "2. Direct Cast vs TV Browser" to "Green 'DIRECT PLAY' devices play straight from Files → Play on TV. Any other TV can open http://<phone-ip>:8080 in its browser (tap Start Host below).",
                    "3. Router Blocking Devices?" to "If ONLY your Wi-Fi Router (192.168.0.1) responds, turn OFF 'AP Isolation / Client Isolation' in router settings, put phone & TV on the same band (2.4 GHz or 5 GHz), OR connect the TV to your phone's Mobile Hotspot.",
                    "4. Why clicking 'Router' won't cast" to "A Wi-Fi router cannot play videos — tap 'Admin' on it to open router settings, or tap 'Diagnose' on any IP to test which TV ports are open.",
                    "5. Sending APKs to Mi TV (OmniDrop)" to "Tap OmniDrop → select APK → 'Host TV Link (/d)'. Open http://<phone-ip>:8080/d in your TV browser to download & install it with one click!"
                ),
                initiallyExpanded = false
            )
        }

        // Network diagnostics banner (with Wi-Fi band, speed, signal & gateway!)
        item {
            val ok = netStatus.warning == null
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (ok) AccentGreen.copy(alpha = 0.1f) else AccentAmber.copy(alpha = 0.12f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (ok) AccentGreen.copy(alpha = 0.45f) else AccentAmber.copy(alpha = 0.6f)
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        if (ok) Icons.Default.Wifi else Icons.Default.WifiOff,
                        null,
                        tint = if (ok) AccentGreen else AccentAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (ok) "Connected: ${netStatus.interfaceLabel} • ${netStatus.primaryIp}"
                            else "Network Check Required",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = if (ok) AccentGreen else AccentAmber
                        )
                        if (ok && wifiDetails.frequencyMhz > 0) {
                            Text(
                                "Band: ${wifiDetails.bandLabel} • ${wifiDetails.linkSpeedMbps} Mbps • ${wifiDetails.rssiDbm} dBm" +
                                    (wifiDetails.gatewayIp?.let { " • Router: $it" } ?: ""),
                                fontSize = 10.sp,
                                color = AccentCyan
                            )
                        }
                        Text(
                            netStatus.warning ?: "Both phone & TV must be on the same Wi-Fi & same subnet (e.g. 192.168.0.x).",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = {
                            netStatus = FileUtils.getNetworkStatus(context)
                            wifiDetails = FileUtils.getWifiDetails(context)
                        }, contentPadding = PaddingValues(4.dp)) {
                            Text("Recheck", fontSize = 11.sp, color = AccentCyan)
                        }
                        if (!ok) {
                            TextButton(onClick = { FileUtils.openWifiSettings(context) }, contentPadding = PaddingValues(4.dp)) {
                                Text("Wi-Fi", fontSize = 11.sp, color = AccentAmber)
                            }
                        }
                    }
                }
            }
        }

        // AP / Client Isolation Alert Card when only router responds!
        if (possibleApIsolation && !isScanning && netStatus.warning == null) {
            item {
                val gw = wifiDetails.gatewayIp ?: "192.168.0.1"
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AccentRose.copy(alpha = 0.1f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AccentRose.copy(alpha = 0.55f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.WarningAmber, null, tint = AccentRose, modifier = Modifier.size(20.dp))
                            Text("Router Isolation Likely Blocking Your TV", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AccentRose)
                        }
                        Text(
                            "Your phone can reach the router ($gw), but NO TV or other device answered. You can fix it WITHOUT changing router settings or by disabling isolation:\n" +
                                "• Fastest (no router change): Tap Hotspot below → connect your TV to your phone's Hotspot.\n" +
                                "• Router fix: Open $gw → Wireless → uncheck 'Enable Wireless Isolation'.\n" +
                                "• Over internet (no router change): Install Tailscale on phone & TV (OmniVault detects 100.x.x.x mesh IPs automatically!).",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                onClick = { FileUtils.openHotspotSettings(context) }
                            ) {
                                Text("Hotspot", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                onClick = { FileUtils.openUrlInBrowser(context, "http://$gw") }
                            ) {
                                Text("Router", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                onClick = {
                                    val p = netStatus.primaryIp?.substringBeforeLast('.') ?: "192.168.0"
                                    diagnoseIp = "$p.5"
                                }
                            ) {
                                Text("Test IP", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // Active Remote Cast Control Bar
        if (castSession.device != null) {
            item {
                CastRemoteBar(
                    session = castSession,
                    onTogglePause = { discovery.togglePause() },
                    onStop = { discovery.stopCast() },
                    onSeek = { discovery.seekTo(it) },
                    onVolChange = { discovery.setVolume(it) },
                    onToggleMute = { discovery.toggleMute() }
                )
            }
        }

        // Nearby Devices on Same Network (Auto-discovery)
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentCyan.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Devices on Same Network (${devices.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = AccentCyan)
                            Text(scanStatus, fontSize = 11.sp, color = TextSecondary)
                            if (scanDebugLog.isNotBlank()) {
                                Text(scanDebugLog, fontSize = 9.sp, fontFamily = FontFamily.Monospace, color = AccentCyan.copy(alpha = 0.85f), maxLines = 2)
                            }
                        }
                        Button(
                            enabled = !isScanning,
                            onClick = {
                                netStatus = FileUtils.getNetworkStatus(context)
                                wifiDetails = FileUtils.getWifiDetails(context)
                                discovery.startScan()
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = BgDeep)
                            } else {
                                Icon(Icons.Default.Radar, null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (isScanning) "Scanning" else "Scan", fontSize = 12.sp)
                        }
                    }

                    if (devices.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BgDeep, RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Text(
                                "No devices detected yet. Tap Scan above or enter your TV's local 192.168.x.x IP below to test reachability.",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            devices.forEach { dev ->
                                val label = when {
                                    dev.supportsBrowseFiles -> "Browse"
                                    dev.supportsDirectPlay -> "Ready"
                                    dev.type == com.omnivault.explorer.core.NetworkDeviceType.ROUTER -> "Admin"
                                    else -> "Diagnose"
                                }
                                NetworkDeviceRow(
                                    device = dev,
                                    actionLabel = label,
                                    onActionClick = {
                                        when {
                                            dev.supportsBrowseFiles -> browsePeerDevice = dev
                                            dev.supportsDirectPlay -> Toast.makeText(
                                                context,
                                                "Ready! Open any video in Files tab and tap 'Play on TV' to play directly on ${dev.name}.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                            dev.type == com.omnivault.explorer.core.NetworkDeviceType.ROUTER ->
                                                FileUtils.openUrlInBrowser(context, "http://${dev.ip}")
                                            else -> diagnoseIp = dev.ip
                                        }
                                    },
                                    onBrowseClick = if (dev.supportsBrowseFiles) {
                                        { browsePeerDevice = dev }
                                    } else null
                                )
                            }
                        }
                    }

                    // Manual IP add with public IP guard!
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = manualIp,
                            onValueChange = { manualIp = it },
                            placeholder = {
                                val p = netStatus.primaryIp?.substringBeforeLast('.') ?: "192.168.0"
                                Text("Add TV local IP (e.g. $p.5)", fontSize = 12.sp)
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            enabled = manualIp.isNotBlank(),
                            onClick = {
                                val raw = manualIp.trim()
                                manualIp = ""
                                scope.launch {
                                    val (_, msg) = discovery.addDeviceByIp(raw)
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        ) { Text("Add") }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = {
                            val p = netStatus.primaryIp?.substringBeforeLast('.') ?: "192.168.0"
                            diagnoseIp = "$p.5"
                        }) {
                            Icon(Icons.Default.NetworkCheck, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ping / Port Check", fontSize = 11.sp)
                        }
                        TextButton(onClick = { FileUtils.openCastSettings(context) }) {
                            Icon(Icons.Default.CastConnected, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("System Cast", fontSize = 11.sp)
                        }
                        if (devices.isNotEmpty()) {
                            TextButton(onClick = { discovery.clearDevices() }) {
                                Text("Clear", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        // Server control card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceCard,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (tvState.isRunning) AccentGreen.copy(alpha = 0.6f) else BorderSubtle
                )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(if (tvState.isRunning) AccentGreen else AccentRose, CircleShape)
                            )
                            Text(
                                if (tvState.isRunning) "TV Server Running" else "TV Server Stopped",
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                fontSize = 16.sp
                            )
                        }
                        Button(
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (tvState.isRunning) AccentRose else AccentBlue,
                                contentColor = Color.White
                            ),
                            onClick = {
                                if (tvState.isRunning) {
                                    TvServerService.stop(context)
                                } else {
                                    netStatus = FileUtils.getNetworkStatus(context)
                                    val port = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 8080
                                    portText = port.toString()
                                    TvServerService.start(
                                        context = context,
                                        port = port,
                                        pinEnabled = pinEnabled,
                                        pinCode = pinCode.ifBlank { "1234" },
                                        allowUpload = allowUpload,
                                        rootPath = selectedRootPath
                                    )
                                }
                            }
                        ) {
                            Icon(if (tvState.isRunning) Icons.Default.Stop else Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (tvState.isRunning) "Stop" else "Start Host")
                        }
                    }

                    if (tvState.isRunning) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BgDeep, RoundedCornerShape(14.dp))
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Open on any Smart TV, PC, or another OmniVault device:", fontSize = 12.sp, color = TextSecondary)
                            Text(
                                tvState.url,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = AccentCyan
                            )
                            if (tvState.ipAddresses.size > 1) {
                                Text(
                                    "Other IPs: ${tvState.ipAddresses.drop(1).joinToString(", ")}",
                                    fontSize = 10.sp,
                                    color = TextSecondary
                                )
                            }
                            if (tvState.mDnsRegistered) {
                                Text("mDNS auto-discovery active (_omnivault._tcp)", fontSize = 10.sp, color = AccentGreen)
                            }
                            if (tvState.pinEnabled) {
                                Text("PIN Lock: ${tvState.pinCode}", fontSize = 13.sp, color = AccentAmber, fontWeight = FontWeight.SemiBold)
                            }
                            tvState.networkWarning?.let {
                                Text("⚠ $it", fontSize = 11.sp, color = AccentAmber)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { FileUtils.copyToClipboard(context, "TV URL", tvState.url) }) {
                                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy URL")
                                }
                                OutlinedButton(onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tvState.url)))
                                    } catch (_: Throwable) {
                                    }
                                }) {
                                    Icon(Icons.Default.OpenInBrowser, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Test Locally")
                                }
                            }
                            if (qrBitmap != null) {
                                Spacer(Modifier.height(4.dp))
                                Surface(shape = RoundedCornerShape(12.dp), color = Color.White) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "QR code for TV URL",
                                        modifier = Modifier.size(150.dp).padding(6.dp)
                                    )
                                }
                                Text("Scan with another phone/tablet or open URL on TV", fontSize = 11.sp, color = TextSecondary)
                            }
                            Text(tvState.lastActivity, fontSize = 11.sp, color = AccentGreen)
                            Row(
                                modifier = Modifier.fillMaxWidth().background(SurfaceCard, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                Text("Served: ${FileUtils.formatBytes(tvState.bytesServed)}", fontSize = 10.sp, color = AccentCyan, fontWeight = FontWeight.Bold)
                                Text("Requests: ${tvState.requestCount}", fontSize = 10.sp, color = TextPrimary, fontWeight = FontWeight.Bold)
                            }
                            if (tvState.recentLogs.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().background(Color(0xFF040914), RoundedCornerShape(8.dp)).padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text("Live Activity Log", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                    tvState.recentLogs.take(5).forEach { line ->
                                        Text(line, fontSize = 9.sp, fontFamily = FontFamily.Monospace, color = AccentGreen.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    tvState.error?.let {
                        Text(it, color = AccentRose, fontSize = 12.sp)
                    }

                    HorizontalDivider(color = BorderSubtle)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                            label = { Text("Port") },
                            singleLine = true,
                            enabled = !tvState.isRunning,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(110.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Allow TV/PC uploads", fontSize = 13.sp, color = TextPrimary)
                                Switch(checked = allowUpload, onCheckedChange = { allowUpload = it }, enabled = !tvState.isRunning)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Require 4-digit PIN", fontSize = 13.sp, color = TextPrimary)
                                Switch(checked = pinEnabled, onCheckedChange = { pinEnabled = it }, enabled = !tvState.isRunning)
                            }
                        }
                    }
                    if (pinEnabled) {
                        OutlinedTextField(
                            value = pinCode,
                            onValueChange = { pinCode = it.filter { ch -> ch.isDigit() }.take(8) },
                            label = { Text("PIN Code") },
                            singleLine = true,
                            enabled = !tvState.isRunning,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text("Shared Folder (visible on TV browser):", fontSize = 11.sp, color = TextSecondary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val choices = listOf(
                            "All" to primaryRoot,
                            "Movies" to "$primaryRoot/Movies",
                            "Download" to "$primaryRoot/Download",
                            "DCIM" to "$primaryRoot/DCIM"
                        )
                        choices.forEach { (label, path) ->
                            val active = selectedRootPath == path
                            FilterChip(
                                selected = active,
                                enabled = !tvState.isRunning,
                                onClick = { selectedRootPath = path },
                                label = { Text(label, fontSize = 10.sp) }
                            )
                        }
                    }
                }
            }
        }

        // Phone -> TV Link & Clipboard Bridge
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Phone ↔ TV Link Bridge", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = AccentCyan)
                        if (links.isNotEmpty()) {
                            TextButton(onClick = { app.linkBridgeStore.clearAll() }) {
                                Text("Clear All", color = AccentRose, fontSize = 12.sp)
                            }
                        }
                    }
                    Text(
                        "Paste a link or share from YouTube/Chrome/WhatsApp — it syncs live to your TV and connected OmniVault peers.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = linkDraft,
                        onValueChange = { linkDraft = it },
                        placeholder = { Text("https://... or any text/note for your TV") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val clip = FileUtils.readClipboard(context)
                                if (clip != null) linkDraft = clip
                                else Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(Icons.Default.ContentPaste, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Paste")
                        }
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val item = app.linkBridgeStore.addItem(linkDraft, "Phone")
                                if (item != null) {
                                    linkDraft = ""
                                    // Also push live to any discovered OmniVault peer devices
                                    val peers = devices.filter { it.omniVaultUrl != null }
                                    if (peers.isNotEmpty()) {
                                        scope.launch {
                                            peers.forEach { p ->
                                                PeerBrowserClient.sendLinkToPeer(p.omniVaultUrl!!, item.content, "Phone")
                                            }
                                        }
                                    }
                                    Toast.makeText(context, "Sent to TV${if (peers.isNotEmpty()) " + ${peers.size} peer(s)" else ""}!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Send to TV")
                        }
                    }
                }
            }
        }

        if (links.isEmpty()) {
            item {
                Text(
                    "No synced links yet. Send one above or share a link from any app to 'Send to TV (OmniVault)'.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        } else {
            items(links, key = { it.id }) { item ->
                SyncedLinkCard(
                    item = item,
                    onCopy = { FileUtils.copyToClipboard(context, "Link", item.content) },
                    onCast = if (item.isUrl) { { castLinkItem = item } } else null,
                    onOpen = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.content)))
                        } catch (_: Throwable) {
                            Toast.makeText(context, "Could not open URL", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDelete = { app.linkBridgeStore.removeItem(item.id) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    browsePeerDevice?.let { peer ->
        RemotePeerBrowserDialog(
            device = peer,
            onStreamMedia = { url, title ->
                if (FileUtils.isAudio(title)) remoteStreamAudio = url to title
                else remoteStreamVideo = url to title
            },
            onDismiss = { browsePeerDevice = null }
        )
    }

    castLinkItem?.let { item ->
        CastToDeviceDialog(
            urlOverride = item.content,
            titleOverride = item.content,
            onBrowsePeer = { browsePeerDevice = it },
            onDismiss = { castLinkItem = null }
        )
    }

    remoteStreamVideo?.let { (url, title) ->
        VideoPlayerDialog(urlOverride = url, titleOverride = title) { remoteStreamVideo = null }
    }

    remoteStreamAudio?.let { (url, title) ->
        AudioPlayerDialog(urlOverride = url, titleOverride = title) { remoteStreamAudio = null }
    }

    diagnoseIp?.let { ip ->
        com.omnivault.explorer.ui.components.DeviceDiagnosticDialog(initialIp = ip) { diagnoseIp = null }
    }

    qrContent?.let { content ->
        com.omnivault.explorer.ui.components.QrGeneratorDialog(initialContent = content) { qrContent = null }
    }
}

@Composable
private fun SyncedLinkCard(
    item: SharedLinkItem,
    onCopy: () -> Unit,
    onCast: (() -> Unit)?,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceCard, RoundedCornerShape(14.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (item.sender == "TV") Icons.Default.Tv else Icons.Default.PhoneAndroid,
            null,
            tint = if (item.sender == "TV") AccentGreen else AccentCyan,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.content, color = TextPrimary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${if (item.sender == "TV") "From TV" else "From Phone"}  •  ${FileUtils.formatDate(item.timestamp)}",
                fontSize = 11.sp,
                color = TextSecondary
            )
        }
        if (onCast != null) {
            IconButton(onClick = onCast, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Cast, "Cast Link", tint = AccentViolet, modifier = Modifier.size(18.dp))
            }
        }
        if (item.isUrl) {
            IconButton(onClick = onOpen, modifier = Modifier.size(34.dp)) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open", tint = AccentCyan, modifier = Modifier.size(18.dp))
            }
        }
        IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.ContentCopy, "Copy", tint = AccentGreen, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.DeleteOutline, "Delete", tint = AccentRose, modifier = Modifier.size(18.dp))
        }
    }
}
