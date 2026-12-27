package com.omnivault.explorer.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.tools.ImageCompressResult
import com.omnivault.explorer.tools.OrganizePreview
import com.omnivault.explorer.tools.PowerUtilities
import com.omnivault.explorer.tools.SpeedTestResult
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ImageCompressorDialog(
    imageFile: File,
    onDone: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var quality by remember { mutableStateOf(78f) }
    var maxWidth by remember { mutableStateOf(1440) }
    var useWebp by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ImageCompressResult?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(18.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Compress & Resize Image", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AccentCyan)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                }
                Text("${imageFile.name} • Original: ${FileUtils.formatBytes(imageFile.length())}", fontSize = 12.sp, color = TextPrimary)
                Text("Saves a copy to Download/OmniVault_Compressed/ (never overwrites original).", fontSize = 10.sp, color = TextSecondary)

                Text("Quality: ${quality.toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Slider(value = quality, onValueChange = { quality = it }, valueRange = 25f..95f)

                Text("Max Width:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(720 to "720p", 1080 to "1080p", 1440 to "1440p", 0 to "Orig").forEach { (w, lbl) ->
                        FilterChip(selected = maxWidth == w, onClick = { maxWidth = w }, label = { Text(lbl, fontSize = 10.sp) })
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !useWebp, onClick = { useWebp = false }, label = { Text("JPEG", fontSize = 11.sp) })
                    FilterChip(selected = useWebp, onClick = { useWebp = true }, label = { Text("WEBP (smaller)", fontSize = 11.sp) })
                }

                result?.let { r ->
                    Surface(shape = RoundedCornerShape(10.dp), color = AccentGreen.copy(alpha = 0.14f), border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f))) {
                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Saved ${r.savedPercent}%!", fontWeight = FontWeight.Bold, color = AccentGreen, fontSize = 13.sp)
                            Text("${FileUtils.formatBytes(r.originalBytes)} → ${FileUtils.formatBytes(r.compressedBytes)} (${r.width}×${r.height})", fontSize = 11.sp, color = TextPrimary)
                            Text(r.outputFile.name, fontSize = 10.sp, color = TextSecondary)
                        }
                    }
                }

                Button(
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true
                        scope.launch {
                            PowerUtilities.compressImage(imageFile, quality.toInt(), maxWidth, useWebp)
                                .onSuccess {
                                    result = it
                                    Toast.makeText(context, "Compressed! Saved ${it.savedPercent}%", Toast.LENGTH_SHORT).show()
                                    onDone()
                                }
                                .onFailure {
                                    Toast.makeText(context, it.message ?: "Compress failed", Toast.LENGTH_LONG).show()
                                }
                            busy = false
                        }
                    }
                ) {
                    Text(if (busy) "Compressing..." else "Compress Image Now")
                }
            }
        }
    }
}

@Composable
fun FolderOrganizerDialog(
    folderPath: String,
    onOrganized: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val folder = remember(folderPath) { File(folderPath) }
    var preview by remember { mutableStateOf<OrganizePreview?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(folderPath) {
        preview = PowerUtilities.previewOrganizeFolder(folder)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Auto-Organize Folder", color = AccentCyan, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(folder.name, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)
                Text("Sorts top-level files into clean subfolders (Videos, Images, Audio, APKs, Documents, Archives, Other).", fontSize = 11.sp, color = TextSecondary)
                preview?.let { p ->
                    if (p.totalMovable == 0) {
                        Text("No loose files to organize in this folder.", color = AccentAmber, fontSize = 12.sp)
                    } else {
                        Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                p.categoryCounts.forEach { (cat, cnt) ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("$cat/", fontSize = 12.sp, color = AccentCyan, fontWeight = FontWeight.SemiBold)
                                        Text("$cnt file(s)", fontSize = 12.sp, color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                enabled = !busy && (preview?.totalMovable ?: 0) > 0,
                onClick = {
                    busy = true
                    scope.launch {
                        val moved = PowerUtilities.organizeFolder(folder)
                        Toast.makeText(context, "Organized $moved file(s)!", Toast.LENGTH_LONG).show()
                        onOrganized()
                        onDismiss()
                    }
                }
            ) { Text(if (busy) "Sorting..." else "Organize Now") }
        }
    )
}

/** Embedded tab inside Power Tools with Scratchpad → PDF, LAN Speed Test, Base64/URL/Hash & Text Diff. */
@Composable
fun UtilitiesPowerTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("omnivault_notes", Context.MODE_PRIVATE) }
    val localIp = remember { FileUtils.getLocalIpAddresses().firstOrNull() ?: "127.0.0.1" }

    var noteTitle by remember { mutableStateOf(prefs.getString("note_title", "Quick Note") ?: "Quick Note") }
    var noteBody by remember { mutableStateOf(prefs.getString("note_body", "") ?: "") }
    var speedTargetIp by remember { mutableStateOf(localIp) }
    var speedResult by remember { mutableStateOf<SpeedTestResult?>(null) }
    var testingSpeed by remember { mutableStateOf(false) }

    var cryptoInput by remember { mutableStateOf("") }
    var cryptoOutput by remember { mutableStateOf("") }

    var diffLeft by remember { mutableStateOf("") }
    var diffRight by remember { mutableStateOf("") }
    var diffResult by remember { mutableStateOf<List<Pair<Char, String>>>(emptyList()) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CollapsibleGuideCard(
            title = "How to Use Utilities",
            bullets = listOf(
                "Notes → Export PDF / Send to TV" to "Keep persistent notes & links. Export cleanly to A4 PDF (Download/OmniVault_Docs/) or push straight to the TV Link Bridge.",
                "LAN Speed Test" to "Tests real Wi-Fi / Hotspot speed against any phone or TV running OmniVault TV Server (port 8080). Use 127.0.0.1 to benchmark local server speed.",
                "Hash / Base64 / URL & Text Diff" to "Verify text checksums (MD5/SHA-1/SHA-256), encode/decode strings, or compare two configs/scripts line by line."
            ),
            initiallyExpanded = false
        )

        // 1. Scratchpad + PDF Exporter
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Notes Scratchpad → Export PDF / Send to TV", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 14.sp)
                OutlinedTextField(value = noteTitle, onValueChange = { noteTitle = it; prefs.edit().putString("note_title", it).apply() }, label = { Text("Note / PDF Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = noteBody, onValueChange = { noteBody = it; prefs.edit().putString("note_body", it).apply() }, placeholder = { Text("Write notes, URLs, passwords, checklists...") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = noteBody.isNotBlank(),
                        onClick = {
                            scope.launch {
                                PowerUtilities.exportTextToPdf(noteTitle, noteBody)
                                    .onSuccess { Toast.makeText(context, "Saved PDF: Download/OmniVault_Docs/${it.name}", Toast.LENGTH_LONG).show() }
                                    .onFailure { Toast.makeText(context, it.message ?: "PDF export failed", Toast.LENGTH_LONG).show() }
                            }
                        }
                    ) { Text("Export PDF", fontSize = 11.sp) }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = noteBody.isNotBlank(),
                        onClick = {
                            OmniVaultApp.instance.linkBridgeStore.addItem(noteBody, "Phone Note")
                            Toast.makeText(context, "Sent note to TV Link Bridge!", Toast.LENGTH_SHORT).show()
                        }
                    ) { Text("Send to TV", fontSize = 11.sp) }
                }
            }
        }

        // 2. LAN Speed Test
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LAN Wi-Fi Speed Test (Port 8080)", fontWeight = FontWeight.Bold, color = AccentGreen, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = speedTargetIp, onValueChange = { speedTargetIp = it }, label = { Text("Peer IP running TV Server") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(
                        enabled = !testingSpeed && speedTargetIp.isNotBlank(),
                        onClick = {
                            testingSpeed = true
                            scope.launch {
                                speedResult = PowerUtilities.runLanSpeedTest(speedTargetIp.trim())
                                testingSpeed = false
                            }
                        }
                    ) { Text(if (testingSpeed) "..." else "Run") }
                }
                speedResult?.let { r ->
                    if (r.error != null) {
                        Text(r.error, fontSize = 11.sp, color = AccentRose)
                    } else {
                        Text(
                            "%.1f MB/s  (%.0f Mbps) • Ping %d ms • %d ms for %.1f MB".format(r.mbPerSec, r.mbps, r.latencyMs, r.elapsedMs, r.mbTransferred),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentGreen
                        )
                    }
                }
            }
        }

        // 3. Hash / Base64 / URL encoder
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hash, Base64 & URL Encoder", fontWeight = FontWeight.Bold, color = AccentViolet, fontSize = 14.sp)
                OutlinedTextField(value = cryptoInput, onValueChange = { cryptoInput = it }, placeholder = { Text("Enter text or encoded string...") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp), onClick = { cryptoOutput = PowerUtilities.base64Encode(cryptoInput) }) { Text("B64 Enc", fontSize = 10.sp) }
                    OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp), onClick = { cryptoOutput = PowerUtilities.base64Decode(cryptoInput) }) { Text("B64 Dec", fontSize = 10.sp) }
                    OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp), onClick = { cryptoOutput = PowerUtilities.urlEncode(cryptoInput) }) { Text("URL Enc", fontSize = 10.sp) }
                    OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp), onClick = { cryptoOutput = PowerUtilities.urlDecode(cryptoInput) }) { Text("URL Dec", fontSize = 10.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp), onClick = { cryptoOutput = PowerUtilities.hashText(cryptoInput, "MD5") }) { Text("MD5", fontSize = 10.sp) }
                    OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp), onClick = { cryptoOutput = PowerUtilities.hashText(cryptoInput, "SHA-1") }) { Text("SHA-1", fontSize = 10.sp) }
                    OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp), onClick = { cryptoOutput = PowerUtilities.hashText(cryptoInput, "SHA-256") }) { Text("SHA-256", fontSize = 10.sp) }
                }
                if (cryptoOutput.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().background(BgDeep, RoundedCornerShape(8.dp)).padding(8.dp)) {
                        Text(cryptoOutput, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = AccentCyan)
                    }
                    TextButton(onClick = { FileUtils.copyToClipboard(context, "Output", cryptoOutput) }) { Text("Copy Output", fontSize = 11.sp) }
                }
            }
        }

        // 4. Quick Text Diff Checker
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Text / Config Diff Checker", fontWeight = FontWeight.Bold, color = AccentAmber, fontSize = 14.sp)
                OutlinedTextField(value = diffLeft, onValueChange = { diffLeft = it }, placeholder = { Text("Original text (A)...") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = diffRight, onValueChange = { diffRight = it }, placeholder = { Text("Modified text (B)...") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                Button(onClick = { diffResult = PowerUtilities.diffLines(diffLeft, diffRight) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Compare Line by Line", fontSize = 11.sp)
                }
                if (diffResult.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth().background(BgDeep, RoundedCornerShape(8.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        diffResult.take(60).forEach { (kind, text) ->
                            Text(
                                "$kind $text",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = when (kind) {
                                    '+' -> AccentGreen
                                    '-' -> AccentRose
                                    else -> TextSecondary
                                }
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
