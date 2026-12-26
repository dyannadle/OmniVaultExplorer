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
                    Icon(Icons.Default.HelpOutline, null, tint = accent, modifier = Modifier.size(18.dp))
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

/** Complete built-in visual guide for the File Manager tab. */
@Composable
fun FileManagerHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("OmniVault File Manager Guide", color = AccentCyan, fontSize = 17.sp) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HelpRow("Shared Storage & Hidden Files", "Grant 'All Files Access' in the Access tab to browse internal storage, SD cards, USB OTG, and toggle hidden .dotfiles (eye icon).")
                HelpRow("Android/data & Android/obb", "Requires Developer Options → Wireless Debugging + Shizuku (no root). Tap Authorize in the Access tab.")
                HelpRow("Delete Blocked in Android/data?", "Some Android 14–16 OEM ROMs block unlink() even via Shizuku. OmniVault shows the full error and offers 'Truncate to 0 B' to still reclaim storage space.")
                HelpRow("Play Video on TV", "Tap any video → 'Play on TV (Direct Cast)' for Cast V2/DLNA TVs, or 'Push to TV Browser (Auto-Play)' when your TV browser is open on http://<phone-ip>:8080.")
                HelpRow("Root / System APKs", "Tap the 'System APKs' chip (or Tools → Root/System APKs) to uninstall, freeze, restore, or backup system apps. Tapping any .apk file opens APK Inspector.")
                HelpRow("Multi-Tab & Batch Actions", "Use '+' on the tab strip to open up to 6 folders at once. Long-press any file to batch Copy, Cut, ZIP, Rename, Trash, or Delete.")
                HelpRow("AES-256 Encrypt Vault", "Tap any file → 'Encrypt (AES-256 Vault)' or open Tools → Vault to lock/unlock private files with a password.")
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
