package com.omnivault.explorer.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.*
import com.omnivault.explorer.network.PeerBrowserClient
import com.omnivault.explorer.network.PeerFileItem
import com.omnivault.explorer.tools.ApkFileInfo
import com.omnivault.explorer.tools.ApkManager
import com.omnivault.explorer.tools.PrivilegeMode
import com.omnivault.explorer.tools.UninstallMode
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

/**
 * Dialog listing all devices on the same Wi-Fi network so the user can directly play
 * a phone video/audio/photo on a TV WITHOUT touching the TV remote.
 */
@Composable
fun CastToDeviceDialog(
    file: File? = null,
    urlOverride: String? = null,
    titleOverride: String? = null,
    onBrowsePeer: ((NetworkDevice) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val discovery = OmniVaultApp.instance.networkDiscovery
    val devices by discovery.devices.collectAsState()
    val isScanning by discovery.isScanning.collectAsState()
    val scanStatus by discovery.scanStatus.collectAsState()
    val scanDebugLog by discovery.scanDebugLog.collectAsState()
    val castSession by discovery.castSession.collectAsState()
    val scope = rememberCoroutineScope()
    var manualIp by remember { mutableStateOf("") }
    var castingDeviceId by remember { mutableStateOf<String?>(null) }
    var statusFeedback by remember { mutableStateOf<String?>(null) }
    var diagnoseIp by remember { mutableStateOf<String?>(null) }

    val mediaTitle = titleOverride ?: file?.name ?: "Media"
    val netStatus = remember(isScanning) { FileUtils.getNetworkStatus(context) }
    val subnetHint = remember(netStatus.primaryIp) {
        val p = netStatus.primaryIp?.substringBeforeLast('.') ?: "192.168.0"
        "Add TV/device IP (e.g. $p.x)"
    }

    LaunchedEffect(Unit) {
        if (devices.isEmpty() && !isScanning) {
            discovery.startScan()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .imePadding()
                .padding(14.dp)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceCard,
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Play on TV / Network Device", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AccentCyan)
                        Text(
                            "Playing: $mediaTitle",
                            fontSize = 12.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Close", tint = TextSecondary)
                    }
                }

                netStatus.warning?.let { warn ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AccentAmber.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .border(1.dp, AccentAmber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.WifiOff, null, tint = AccentAmber, modifier = Modifier.size(20.dp))
                        Text(warn, color = AccentAmber, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { FileUtils.openWifiSettings(context) }) {
                            Text("Wi-Fi", fontSize = 11.sp, color = AccentCyan)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentCyan)
                        } else {
                            Icon(Icons.Default.Radar, null, tint = AccentGreen, modifier = Modifier.size(16.dp))
                        }
                        Column {
                            Text(scanStatus, fontSize = 12.sp, color = TextSecondary, maxLines = 2)
                            if (scanDebugLog.isNotBlank()) {
                                Text(scanDebugLog, fontSize = 9.sp, fontFamily = FontFamily.Monospace, color = AccentCyan.copy(alpha = 0.8f), maxLines = 2)
                            }
                        }
                    }
                    OutlinedButton(
                        enabled = !isScanning,
                        onClick = { discovery.startScan() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isScanning) "Scanning" else "Rescan", fontSize = 12.sp)
                    }
                }

                statusFeedback?.let { fb ->
                    Text(
                        fb,
                        fontSize = 12.sp,
                        color = if (fb.contains("Playing") || fb.contains("Sent")) AccentGreen else AccentAmber,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BgDeep, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    )
                }

                // Active remote playback mini bar if casting
                if (castSession.device != null && castSession.isPlaying) {
                    CastRemoteBar(
                        session = castSession,
                        onTogglePause = { discovery.togglePause() },
                        onStop = { discovery.stopCast() },
                        onSeek = { discovery.seekTo(it) },
                        onVolChange = { discovery.setVolume(it) },
                        onToggleMute = { discovery.toggleMute() }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(min = 120.dp, max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (devices.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(BgDeep, RoundedCornerShape(14.dp))
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (isScanning) "Searching for Smart TVs, DLNA renderers, Chromecast & OmniVault devices..."
                                    else "No devices found yet.\nMake sure TV & phone are on the same Wi-Fi, turn TV ON, or enter its IP below.",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    } else {
                        items(devices, key = { it.id }) { dev ->
                            val busy = castingDeviceId == dev.id
                            val btnLabel = when {
                                dev.supportsDirectPlay -> "Play Now"
                                dev.type == NetworkDeviceType.ROUTER -> "Admin"
                                dev.supportsBrowseFiles -> "Browse"
                                else -> "Diagnose"
                            }
                            NetworkDeviceRow(
                                device = dev,
                                isBusy = busy,
                                actionLabel = btnLabel,
                                onActionClick = {
                                    when {
                                        dev.supportsDirectPlay && (file != null || urlOverride != null) -> {
                                            castingDeviceId = dev.id
                                            statusFeedback = "Connecting to ${dev.name}..."
                                            scope.launch {
                                                val res = if (file != null) {
                                                    discovery.castFileToDevice(dev, file)
                                                } else {
                                                    discovery.castUrlToDevice(dev, urlOverride!!, mediaTitle)
                                                }
                                                castingDeviceId = null
                                                statusFeedback = res.message
                                                Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                        dev.type == NetworkDeviceType.ROUTER -> {
                                            FileUtils.openUrlInBrowser(context, "http://${dev.ip}")
                                        }
                                        dev.supportsBrowseFiles && onBrowsePeer != null -> {
                                            onDismiss()
                                            onBrowsePeer(dev)
                                        }
                                        else -> {
                                            diagnoseIp = dev.ip
                                        }
                                    }
                                },
                                onBrowseClick = if (dev.supportsBrowseFiles && onBrowsePeer != null) {
                                    { onDismiss(); onBrowsePeer(dev) }
                                } else null
                            )
                        }
                    }
                }

                // Manual IP entry fallback
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        placeholder = { Text(subnetHint, fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = manualIp.isNotBlank(),
                        onClick = {
                            val ip = manualIp.trim()
                            manualIp = ""
                            scope.launch {
                                val (_, msg) = discovery.addDeviceByIp(ip)
                                statusFeedback = msg
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        }
                    ) { Text("Add") }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (file != null) {
                        TextButton(onClick = {
                            scope.launch {
                                val url = com.omnivault.explorer.server.TvServerService.pushLocalFileToTvBrowser(context, file)
                                if (url != null) {
                                    statusFeedback = "Pushed to TV Browser! Keep http://${FileUtils.getNetworkStatus(context).primaryIp}:8080 open on your TV."
                                    Toast.makeText(context, "Pushed to TV Browser!", Toast.LENGTH_SHORT).show()
                                } else {
                                    statusFeedback = "Start TV Server in TV Share tab first."
                                }
                            }
                        }) {
                            Icon(Icons.Default.OpenInBrowser, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Push to Browser", fontSize = 11.sp)
                        }
                    }
                    TextButton(onClick = { FileUtils.openCastSettings(context) }) {
                        Icon(Icons.Default.CastConnected, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("System Cast", fontSize = 11.sp)
                    }
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            }
        }
    }

    diagnoseIp?.let { ip ->
        DeviceDiagnosticDialog(initialIp = ip) { diagnoseIp = null }
    }
}

@Composable
fun NetworkDeviceRow(
    device: NetworkDevice,
    isBusy: Boolean = false,
    actionLabel: String = "Play",
    onActionClick: () -> Unit,
    onBrowseClick: (() -> Unit)? = null
) {
    val icon = when (device.type) {
        NetworkDeviceType.DLNA_TV, NetworkDeviceType.ROKU_TV, NetworkDeviceType.WEB_TV -> Icons.Default.Tv
        NetworkDeviceType.OMNIVAULT_PEER -> Icons.Default.Devices
        NetworkDeviceType.CAST_DEVICE -> Icons.Default.Cast
        NetworkDeviceType.PC_SHARE -> Icons.Default.Computer
        NetworkDeviceType.ROUTER -> Icons.Default.Router
        NetworkDeviceType.UNKNOWN -> Icons.Default.DeviceUnknown
    }
    val accent = when {
        device.supportsDirectPlay -> AccentGreen
        device.supportsBrowseFiles -> AccentCyan
        device.type == NetworkDeviceType.CAST_DEVICE -> AccentViolet
        device.type == NetworkDeviceType.ROUTER -> AccentAmber
        else -> TextSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgDeep, RoundedCornerShape(14.dp))
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(accent.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(device.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${device.ip}${if (device.port > 0) ":${device.port}" else ""} • ${device.discoverySource}",
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(top = 3.dp)) {
                if (device.supportsDirectPlay) {
                    TagBadge("DIRECT PLAY", AccentGreen)
                }
                if (device.supportsBrowseFiles) {
                    TagBadge("FILES", AccentCyan)
                }
                if (!device.supportsDirectPlay && !device.supportsBrowseFiles) {
                    TagBadge(device.type.label.uppercase(), accent)
                }
            }
        }
        if (onBrowseClick != null) {
            IconButton(onClick = onBrowseClick, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.FolderShared, "Browse Files", tint = AccentCyan, modifier = Modifier.size(20.dp))
            }
        }
        Button(
            enabled = !isBusy,
            onClick = onActionClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (device.supportsDirectPlay) AccentGreen else AccentBlue,
                contentColor = if (device.supportsDirectPlay) BgDeep else Color.White
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = BgDeep)
            } else {
                Text(actionLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun CastRemoteBar(
    session: CastSessionState,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    onSeek: (Int) -> Unit,
    onVolChange: (Int) -> Unit,
    onToggleMute: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0A2A43),
        border = androidx.compose.foundation.BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Casting to ${session.device?.name ?: "TV"}",
                        color = AccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        session.title,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row {
                    IconButton(onClick = onTogglePause, modifier = Modifier.size(34.dp)) {
                        Icon(if (session.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause", tint = Color.White)
                    }
                    IconButton(onClick = onToggleMute, modifier = Modifier.size(34.dp)) {
                        Icon(
                            if (session.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            "Mute",
                            tint = AccentAmber
                        )
                    }
                    IconButton(onClick = onStop, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Stop, "Stop", tint = AccentRose)
                    }
                }
            }
            if (session.durationSec > 0) {
                Slider(
                    value = session.positionSec.toFloat().coerceIn(0f, session.durationSec.toFloat()),
                    onValueChange = { onSeek(it.toInt()) },
                    valueRange = 0f..session.durationSec.toFloat(),
                    modifier = Modifier.height(20.dp)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(FileUtils.formatDuration(session.positionSec), fontSize = 10.sp, color = TextSecondary)
                    Text(FileUtils.formatDuration(session.durationSec), fontSize = 10.sp, color = TextSecondary)
                }
            }
            if (session.device?.renderingControlUrl != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.AutoMirrored.Filled.VolumeDown, "Volume", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    Slider(
                        value = session.volume.toFloat(),
                        onValueChange = { onVolChange(it.toInt()) },
                        valueRange = 0f..100f,
                        modifier = Modifier.weight(1f).height(20.dp)
                    )
                    Text("${session.volume}%", fontSize = 10.sp, color = TextSecondary)
                }
            }
        }
    }
}

/** Browse, play/stream, and download ALL files from another OmniVault device on the same Wi-Fi. */
@Composable
fun RemotePeerBrowserDialog(
    device: NetworkDevice,
    onStreamMedia: (url: String, title: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val baseUrl = device.omniVaultUrl ?: "http://${device.ip}:${device.port.takeIf { it > 0 } ?: 8080}"
    var relPath by remember { mutableStateOf("") }
    var showHidden by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var needsPin by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<PeerFileItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun load(path: String, pin: String?) {
        loading = true
        errorMsg = null
        scope.launch {
            val res = PeerBrowserClient.listRemoteDir(baseUrl, path, showHidden, pin)
            res.onSuccess {
                needsPin = false
                items = it
            }.onFailure { err ->
                if (err is SecurityException) {
                    needsPin = true
                    errorMsg = "PIN required by ${device.name}"
                } else {
                    errorMsg = err.message ?: "Could not connect to ${device.name}"
                }
            }
            loading = false
        }
    }

    LaunchedEffect(relPath, showHidden) {
        load(relPath, pinInput.takeIf { it.isNotBlank() })
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(14.dp),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceCard
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        if (relPath.isNotEmpty()) {
                            IconButton(onClick = {
                                val parts = relPath.split('/').filter { it.isNotBlank() }.dropLast(1)
                                relPath = parts.joinToString("/")
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up", tint = AccentCyan)
                            }
                        }
                        Column {
                            Text(device.name, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("/${relPath}", color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    IconButton(onClick = { showHidden = !showHidden }) {
                        Icon(if (showHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Hidden", tint = if (showHidden) AccentAmber else TextSecondary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Close", tint = TextSecondary)
                    }
                }

                if (needsPin) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { pinInput = it },
                            placeholder = { Text("Enter 4-digit PIN") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { load(relPath, pinInput) }) { Text("Unlock") }
                    }
                }

                errorMsg?.let { Text(it, color = AccentRose, fontSize = 12.sp) }

                if (loading) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentCyan)
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (items.isEmpty()) {
                            item {
                                Text("Empty folder on remote device.", color = TextSecondary, modifier = Modifier.padding(16.dp))
                            }
                        }
                        items(items, key = { it.relPath }) { f ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(BgDeep)
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (f.isDir) {
                                            relPath = f.relPath
                                        } else {
                                            val url = PeerBrowserClient.buildRemoteFileUrl(
                                                baseUrl,
                                                f.relPath,
                                                pinInput.takeIf { it.isNotBlank() }
                                            )
                                            if (FileUtils.isVideo(f.name) || FileUtils.isAudio(f.name)) {
                                                onStreamMedia(url, f.name)
                                            } else {
                                                scope.launch {
                                                    val saved = PeerBrowserClient.downloadRemoteFile(baseUrl, f, pinInput.takeIf { it.isNotBlank() })
                                                    Toast.makeText(
                                                        context,
                                                        if (saved != null) "Saved to Downloads/OmniVault_Received/${f.name}" else "Download failed",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        }
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    when {
                                        f.isDir -> Icons.Default.Folder
                                        FileUtils.isVideo(f.name) -> Icons.Default.Movie
                                        FileUtils.isAudio(f.name) -> Icons.Default.AudioFile
                                        FileUtils.isImage(f.name) -> Icons.Default.Image
                                        else -> Icons.Default.Description
                                    },
                                    null,
                                    tint = if (f.isDir) AccentCyan else AccentGreen
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(f.name, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (f.isDir) "Folder" else FileUtils.formatBytes(f.size), color = TextSecondary, fontSize = 10.sp)
                                }
                                if (!f.isDir) {
                                    IconButton(onClick = {
                                        scope.launch {
                                            val saved = PeerBrowserClient.downloadRemoteFile(baseUrl, f, pinInput.takeIf { it.isNotBlank() })
                                            Toast.makeText(
                                                context,
                                                if (saved != null) "Downloaded ${f.name}" else "Download failed",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }) {
                                        Icon(Icons.Default.Download, "Download", tint = AccentCyan)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Inspect any .apk file directly from File Manager, install silently via root/Shizuku, or uninstall if installed. */
@Composable
fun ApkInspectorDialog(
    apkFile: File,
    onDone: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<ApkFileInfo?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf<String?>(null) }
    val priv = remember { ApkManager.detectPrivilegeMode() }

    LaunchedEffect(apkFile.absolutePath) {
        info = ApkManager.inspectApkFile(context, apkFile)
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("APK Inspector (${priv.label})", color = AccentCyan, fontSize = 16.sp) },
        text = {
            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentCyan)
                    Text("Parsing APK metadata...", color = TextSecondary, fontSize = 13.sp)
                }
            } else if (info == null) {
                Text("Could not parse ${apkFile.name} (corrupt or split APK).", color = AccentRose, fontSize = 13.sp)
            } else {
                val apk = info!!
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(apk.appName, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                    Text(apk.packageName, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = AccentCyan)
                    Text("Version: ${apk.versionName} (${apk.versionCode}) • Target SDK ${apk.targetSdk}", fontSize = 12.sp, color = TextSecondary)
                    Text("Size: ${FileUtils.formatBytes(apkFile.length())} • ${apk.permissions.size} permissions", fontSize = 12.sp, color = TextSecondary)
                    if (apk.isAlreadyInstalled) {
                        TagBadge(
                            if (apk.installedIsSystem) "INSTALLED (SYSTEM APP)" else "INSTALLED",
                            if (apk.installedIsSystem) AccentAmber else AccentGreen
                        )
                    }
                    resultText?.let {
                        Text(it, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = AccentGreen, modifier = Modifier.background(BgDeep, RoundedCornerShape(8.dp)).padding(8.dp))
                    }
                    if (apk.permissions.isNotEmpty()) {
                        HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                        Text("Permissions (${apk.permissions.size}):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentAmber)
                        apk.permissions.take(15).forEach { p ->
                            Text("• ${p.substringAfterLast('.')}", fontSize = 10.sp, color = TextSecondary)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (priv != PrivilegeMode.STANDARD) {
                                    busy = true
                                    scope.launch {
                                        val res = ApkManager.installApkSilently(apkFile)
                                        resultText = res.output.ifBlank { if (res.success) "Installed!" else "Install failed" }
                                        busy = false
                                        onDone()
                                    }
                                } else {
                                    FileUtils.openFileWithSystem(context, apkFile)
                                }
                            }
                        ) { Text(if (priv != PrivilegeMode.STANDARD) "Silent Install" else "Install", fontSize = 12.sp) }
                        if (apk.isAlreadyInstalled) {
                            Button(
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentRose, contentColor = Color.White),
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        val apps = ApkManager.listInstalledApps(context, includeSystem = true)
                                        val match = apps.firstOrNull { it.packageName == apk.packageName }
                                        if (match != null) {
                                            val mode = if (match.isSystemApp && ApkManager.isRootAvailable()) UninstallMode.ROOT_HARD_REMOVE else UninstallMode.USER_0
                                            val res = ApkManager.uninstallApp(context, match, mode, backupFirst = true)
                                            resultText = res.output
                                        } else {
                                            FileUtils.launchUninstallIntent(context, apk.packageName)
                                        }
                                        busy = false
                                        onDone()
                                    }
                                }
                            ) { Text("Uninstall App", fontSize = 12.sp) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun TagBadge(label: String, color: Color) {
    Text(
        label,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
