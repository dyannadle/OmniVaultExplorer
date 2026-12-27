package com.omnivault.explorer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.DeviceDiagnosticReport
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch

/** Reusable collapsible instruction card so every screen clearly explains how each tool works. */
@Composable
fun CollapsibleGuideCard(
    title: String,
    bullets: List<Pair<String, String>>,
    initiallyExpanded: Boolean = false,
    accent: Color = AccentCyan
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = accent)
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    "Toggle guide",
                    tint = TextSecondary
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = BorderSubtle)
                    bullets.forEach { (heading, body) ->
                        Column {
                            Text("• $heading", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(body, fontSize = 11.sp, color = TextSecondary, modifier = Modifier.padding(start = 10.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Live Ping + TV Port Scanner diagnostic dialog for troubleshooting router AP isolation & cast connectivity. */
@Composable
fun DeviceDiagnosticDialog(
    initialIp: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val discovery = OmniVaultApp.instance.networkDiscovery
    val scope = rememberCoroutineScope()
    var ipInput by remember { mutableStateOf(initialIp) }
    var report by remember { mutableStateOf<DeviceDiagnosticReport?>(null) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(initialIp) {
        if (initialIp.isNotBlank()) {
            loading = true
            report = discovery.diagnoseDevice(initialIp)
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Device & Router Diagnostics", color = AccentCyan, fontSize = 17.sp) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = ipInput,
                        onValueChange = { ipInput = it },
                        label = { Text("Target IP (e.g. 192.168.0.5)", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = !loading && ipInput.isNotBlank(),
                        onClick = {
                            loading = true
                            scope.launch {
                                report = discovery.diagnoseDevice(ipInput.trim())
                                loading = false
                            }
                        }
                    ) { Text("Test") }
                }

                if (loading) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentCyan)
                        Text("Pinging & checking 10 TV/LAN ports...", fontSize = 12.sp, color = TextSecondary)
                    }
                }

                report?.let { rep ->
                    Surface(
                        color = BgDeep,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (rep.ports.any { it.open }) AccentGreen.copy(alpha = 0.5f) else AccentAmber.copy(alpha = 0.5f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(rep.summary, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (rep.ports.any { it.open }) AccentGreen else AccentAmber)
                            Text(
                                "Ping: ${if (rep.reachablePing) "OK (${rep.latencyMs} ms)" else "Blocked / No reply"}",
                                fontSize = 11.sp,
                                color = if (rep.reachablePing) AccentGreen else AccentRose
                            )
                            Text(rep.advice, fontSize = 11.sp, color = TextSecondary)
                        }
                    }

                    Text("Port Scan (${rep.ip}):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentCyan)
                    rep.ports.forEach { p ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${p.port} — ${p.label}", fontSize = 11.sp, color = TextPrimary, modifier = Modifier.weight(1f))
                            Text(
                                if (p.open) "OPEN" else "closed",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (p.open) AccentGreen else TextSecondary
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                val gw = FileUtils.getWifiDetails(context).gatewayIp ?: "192.168.0.1"
                FileUtils.openUrlInBrowser(context, "http://$gw")
            }) { Text("Open Router") }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

/** Generate a scannable QR code for any link, note, file URL, or Wi-Fi password. */
@Composable
fun QrGeneratorDialog(
    initialContent: String = "",
    title: String = "Share as QR Code",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(initialContent) }
    val qr = remember(text) {
        if (text.isNotBlank()) FileUtils.generateQrBitmap(text.trim(), 420) else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text(title, color = AccentCyan, fontSize = 17.sp) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Paste any link, note, or text...") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                if (qr != null) {
                    Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                        Image(
                            bitmap = qr.asImageBitmap(),
                            contentDescription = "Generated QR code",
                            modifier = Modifier.size(200.dp).padding(8.dp)
                        )
                    }
                    Text("Scan with any phone/tablet camera", fontSize = 11.sp, color = TextSecondary)
                }
            }
        },
        dismissButton = {
            if (text.isNotBlank()) {
                TextButton(onClick = { FileUtils.copyToClipboard(context, "QR Text", text) }) { Text("Copy") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

/** Complete built-in searchable guide explaining every feature in OmniVault Explorer v3.5.0. */
@Composable
fun FileManagerHelpDialog(onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val guides = remember {
        listOf(
            "1. Shared Storage, Tabs & Smart Library" to "Grant 'All Files Access' in Access tab. Use '+' on the tab strip to open up to 6 folders. Use Smart Library chips (All Videos, All Photos, Large >100MB, All APKs) and toggle Global Search (All Storage).",
            "2. Android/data & Android/obb (No Root)" to "Enable Developer Options → Wireless Debugging, install & start Shizuku, then tap Authorize in Access tab. If an OEM ROM blocks delete inside Android/data, use 'Truncate to 0 B' to reclaim space.",
            "3. Play Video Directly on TV" to "Tap any video → 'Play on TV (Direct Cast)' for Google Cast V2 / DLNA TVs (like MiTV-AXSO0). Or start the phone TV Server, open http://<phone-ip>:8080 in the TV browser, and tap 'Push to TV Browser (Auto-Play)'.",
            "4. Sending APKs & Files to Mi TV (3 Ways!)" to "A) LocalSend (port 53317): Open LocalSend on Mi TV and OmniVault detects & beams directly! B) Direct OmniDrop (port 8080): works between two OmniVault apps. C) TV Link (/d): Tap 'Host TV Link (/d)' → open http://<phone-ip>:8080/d in TV browser (works for download AND upload back to phone!).",
            "5. SMB / FTP / SFTP (PC, Router & NAS — NOT TV)" to "Connects to a Windows PC shared folder (SMB 445), Router USB drive (445/21), another phone running OmniVault's FTP Server (2121), or Linux/Termux (SFTP 22/8022). Tap 'Scan Wi-Fi' inside to autofill detected shares.",
            "6. Wi-Fi / Hotspot Join QR & AP Isolation" to "TV Share → Wi-Fi QR generates a camera-scannable join QR for your Hotspot or Wi-Fi plus a Step-2 server QR. If router isolation blocks phone↔TV traffic, use Hotspot, Tailscale (100.x.x.x), or disable Wireless Isolation in router settings.",
            "7. Dual-Pane Split View" to "Tap the ViewColumn icon in Files header to open two independent folders side-by-side (or stacked on phones). Supports Android/data ↔ Movies copy/move in 1 tap.",
            "8. Built-in PDF Viewer & ZIP Browser" to "Tap any .pdf to read with zoom (1x–2.5x) & page slider. Tap any .zip to browse, search, preview text/code files inside, or extract a single file without extracting everything.",
            "9. Image Compressor & Folder Organizer" to "Tap any photo → 'Compress & Resize Image' (JPEG/WEBP, quality slider, exact % saved). On any folder (e.g. Download) → 'Auto-Organize Folder' to sort loose files into Videos, Images, Audio, APKs, Documents & Archives.",
            "10. Root / System APK Uninstaller" to "Tools → Root/System APKs (or tap any .apk in Files for APK Inspector). Supports Shizuku (no root) & Root (su) uninstall, freeze, restore, backup, batch actions & CSV export.",
            "11. AES-256 Vault, Checksums & Recovery" to "Encrypt any file with AES-256-GCM (.ovault) from Files or decrypt in Tools → Vault. Use Recovery tab for Recycle Bin, MediaStore Trash & residual junk cleanup.",
            "12. Scheduled Backup / Sync, Themes & TV Mode" to "Tools → Sync & Theme: switch live between Slate Dark, AMOLED Black & Light Material You; enable Android TV Leanback 10-foot UI; create WorkManager backup jobs (1h/6h/12h/24h).",
            "13. Utilities (Notes→PDF, Speed Test, Hash, Diff)" to "Tools → Utilities: persistent Scratchpad with A4 PDF export & Send-to-TV, real LAN Wi-Fi speed test (/api/speedtest), Base64/URL/MD5/SHA-1/SHA-256 tool, and line-by-line Text Diff checker.",
            "14. Network Hub (FTP Server, WoL, Clipboard, Scanner)" to "Tools → Network Hub: turn your phone into an FTP server (ftp://<ip>:2121) for Kodi/VLC/X-Plore/Windows, scan your /24 Wi-Fi for open ports, wake PCs with Wake-on-LAN, and manage pinned Clipboard History."
        )
    }
    val filtered = remember(query) {
        if (query.isBlank()) guides else guides.filter { it.first.contains(query, true) || it.second.contains(query, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Complete OmniVault Guide (v3.6)", color = AccentCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search any feature (e.g. Mi TV, SMB, PDF)...", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(
                    modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filtered.forEach { (h, b) -> HelpRow(h, b) }
                    if (filtered.isEmpty()) Text("No matching guide topic.", fontSize = 12.sp, color = TextSecondary)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got It") } }
    )
}

@Composable
private fun HelpRow(title: String, body: String) {
    Column(modifier = Modifier.fillMaxWidth().background(BgDeep, RoundedCornerShape(10.dp)).padding(10.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentCyan)
        Text(body, fontSize = 11.sp, color = TextSecondary)
    }
}
