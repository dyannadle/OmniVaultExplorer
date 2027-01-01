package com.omnivault.explorer.ui.components

import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.media.AudioPlaybackService
import com.omnivault.explorer.network.HotspotP2pHelper
import com.omnivault.explorer.tools.BatchConverter
import com.omnivault.explorer.tools.SmartOcrEngine
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Unified v6.0.0 Studio & Power Extras Hub inside Power Tools (Tab 10).
 * Gives direct 1-tap access to Media Studio, Photo Editor, Folder Diff,
 * Batch Converter, TV Slideshow & Hotspot P2P, Code/SQLite/HTML viewers,
 * Offline QR/Barcode image decoder, and Digital PDF text extractor.
 */
@Composable
fun StudioAndExtrasTab(onJumpToFolder: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val rootPath = remember { Environment.getExternalStorageDirectory().absolutePath }
    val audioState by AudioPlaybackService.state.collectAsState()
    val hotspotState by HotspotP2pHelper.state.collectAsState()

    // Dialog states
    var showAudioStudio by remember { mutableStateOf(false) }
    var audioSeedFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var showFolderDiff by remember { mutableStateOf(false) }
    var showTvSlideshow by remember { mutableStateOf(false) }
    var showBatchConverter by remember { mutableStateOf(false) }
    var batchFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var photoEditTarget by remember { mutableStateOf<File?>(null) }
    var codeEditTarget by remember { mutableStateOf<File?>(null) }
    var sqliteTarget by remember { mutableStateOf<File?>(null) }
    var markupTarget by remember { mutableStateOf<File?>(null) }
    var extractedTextDialog by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Manual / quick path input for single-file scanners & viewers
    var targetPath by remember { mutableStateOf("$rootPath/Download") }
    var scanBusy by remember { mutableStateOf(false) }

    // Quick discovery of media/doc files in standard folders
    var recentAudio by remember { mutableStateOf<List<File>>(emptyList()) }
    var recentImages by remember { mutableStateOf<List<File>>(emptyList()) }
    var recentPdfs by remember { mutableStateOf<List<File>>(emptyList()) }
    var recentDocsOrDb by remember { mutableStateOf<List<File>>(emptyList()) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val scanDirs = listOf(
                File("$rootPath/Music"),
                File("$rootPath/Download"),
                File("$rootPath/DCIM"),
                File("$rootPath/Pictures"),
                File("$rootPath/Documents")
            ).filter { it.exists() && it.isDirectory }
            val audio = mutableListOf<File>()
            val imgs = mutableListOf<File>()
            val pdfs = mutableListOf<File>()
            val codeOrDb = mutableListOf<File>()
            scanDirs.forEach { dir ->
                runCatching {
                    dir.walkTopDown().maxDepth(2).filter { it.isFile && !it.name.startsWith(".") }.forEach { f ->
                        val low = f.name.lowercase()
                        when {
                            FileUtils.isAudio(f.name) && audio.size < 30 -> audio.add(f)
                            FileUtils.isImage(f.name) && imgs.size < 20 -> imgs.add(f)
                            FileUtils.isPdf(f.name) && pdfs.size < 12 -> pdfs.add(f)
                            (low.endsWith(".db") || low.endsWith(".sqlite") || low.endsWith(".sqlite3") ||
                                BatchConverter.isCodeOrMarkup(f.name)) && codeOrDb.size < 16 -> codeOrDb.add(f)
                        }
                    }
                }
            }
            recentAudio = audio.sortedByDescending { it.lastModified() }
            recentImages = imgs.sortedByDescending { it.lastModified() }
            recentPdfs = pdfs.sortedByDescending { it.lastModified() }
            recentDocsOrDb = codeOrDb.sortedByDescending { it.lastModified() }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(AccentViolet.copy(alpha = 0.25f), AccentCyan.copy(alpha = 0.18f), SurfaceCard)
                        ),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.AutoAwesome, null, tint = AccentCyan)
                        Text("OmniVault Studio v6.0", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                    Text(
                        "Audio EQ Studio, Photo Editor, Folder Diff, Batch Converter, TV Slideshow & Hotspot P2P, Code/SQLite/HTML viewers, QR/Barcode Decoder & Digital PDF Text Extractor — 100% offline.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    if (audioState.currentTrack != null || hotspotState.active) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (audioState.currentTrack != null) {
                                AssistChip(
                                    onClick = { audioSeedFiles = emptyList(); showAudioStudio = true },
                                    label = { Text("♪ ${audioState.currentTrack?.title ?: "Playing"}", maxLines = 1, fontSize = 10.sp) }
                                )
                            }
                            if (hotspotState.active) {
                                AssistChip(
                                    onClick = { showTvSlideshow = true },
                                    label = { Text("Hotspot ON: ${hotspotState.ssid}", maxLines = 1, fontSize = 10.sp) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Media & TV Studio Grid
        item {
            Text("Media & Cast Studio", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AccentCyan)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioTile(
                    title = "Audio Studio",
                    subtitle = "${recentAudio.size} tracks • 5-band EQ",
                    icon = Icons.Default.Equalizer,
                    accent = AccentViolet,
                    modifier = Modifier.weight(1f)
                ) {
                    audioSeedFiles = recentAudio
                    showAudioStudio = true
                }
                StudioTile(
                    title = "TV Slideshow",
                    subtitle = "Photos + P2P Hotspot QR",
                    icon = Icons.Default.Slideshow,
                    accent = AccentCyan,
                    modifier = Modifier.weight(1f)
                ) {
                    showTvSlideshow = true
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioTile(
                    title = "Photo Editor",
                    subtitle = if (recentImages.isNotEmpty()) "Edit latest photo" else "Crop, 7 filters, export",
                    icon = Icons.Default.Tune,
                    accent = AccentGreen,
                    modifier = Modifier.weight(1f)
                ) {
                    val img = recentImages.firstOrNull()
                    if (img != null) photoEditTarget = img
                    else Toast.makeText(context, "No images found in DCIM/Pictures/Download", Toast.LENGTH_SHORT).show()
                }
                StudioTile(
                    title = "Batch Convert",
                    subtitle = "${recentImages.size} images ready",
                    icon = Icons.Default.Transform,
                    accent = AccentAmber,
                    modifier = Modifier.weight(1f)
                ) {
                    batchFiles = recentImages.take(12)
                    if (batchFiles.isNotEmpty()) showBatchConverter = true
                    else Toast.makeText(context, "Select files in Files tab → Convert or add images", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Power File Tools Grid
        item {
            Text("Power File Tools & Viewers", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AccentAmber)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioTile(
                    title = "Folder Diff",
                    subtitle = "Compare & SHA-256 sync",
                    icon = Icons.Default.CompareArrows,
                    accent = AccentAmber,
                    modifier = Modifier.weight(1f)
                ) {
                    showFolderDiff = true
                }
                StudioTile(
                    title = "Code / SQL / Web",
                    subtitle = "${recentDocsOrDb.size} local files found",
                    icon = Icons.Default.Code,
                    accent = AccentCyan,
                    modifier = Modifier.weight(1f)
                ) {
                    val first = recentDocsOrDb.firstOrNull()
                    if (first != null) {
                        openPowerViewer(first, { sqliteTarget = it }, { markupTarget = it }, { codeEditTarget = it })
                    } else {
                        Toast.makeText(context, "Enter a file path below or open from Files tab", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        // Quick Path Launcher (QR/Barcode Scanner, PDF Text Extractor, Code/SQLite/HTML)
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.QrCodeScanner, null, tint = AccentGreen)
                        Text("Offline QR/Barcode & Digital PDF Extractor", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                    }
                    Text(
                        "Pick a quick file chip or enter any path to decode QR/barcodes offline (ZXing), extract digital PDF text, edit code, inspect SQLite, or preview HTML/XML.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = targetPath,
                        onValueChange = { targetPath = it },
                        label = { Text("Target file path") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        recentImages.take(3).forEach { f ->
                            AssistChip(onClick = { targetPath = f.absolutePath }, label = { Text("IMG: ${f.name.take(14)}", fontSize = 10.sp) })
                        }
                        recentPdfs.take(3).forEach { f ->
                            AssistChip(onClick = { targetPath = f.absolutePath }, label = { Text("PDF: ${f.name.take(14)}", fontSize = 10.sp) })
                        }
                        recentDocsOrDb.take(3).forEach { f ->
                            AssistChip(onClick = { targetPath = f.absolutePath }, label = { Text(f.name.take(16), fontSize = 10.sp) })
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            enabled = !scanBusy,
                            onClick = {
                                val file = File(targetPath.trim())
                                if (!file.isFile || !FileUtils.isImage(file.name)) {
                                    Toast.makeText(context, "Pick a valid image file first", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                scanBusy = true
                                scope.launch {
                                    val res = SmartOcrEngine.recognizeTextFromImage(file)
                                    scanBusy = false
                                    res.onSuccess { text ->
                                        val msg = text.ifBlank { "No text detected in ${file.name}." }
                                        extractedTextDialog = "ML Kit OCR: ${file.name}" to msg
                                    }.onFailure { err ->
                                        Toast.makeText(context, "OCR failed: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        ) { Text("OCR Photo (ML Kit)", fontSize = 11.sp) }

                        OutlinedButton(
                            enabled = !scanBusy,
                            onClick = {
                                val file = File(targetPath.trim())
                                if (!file.isFile) {
                                    Toast.makeText(context, "Pick a valid image file first", Toast.LENGTH_SHORT).show()
                                    return@OutlinedButton
                                }
                                scanBusy = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { SmartOcrEngine.decodeBarcodeOrQrFromImage(file) }
                                    scanBusy = false
                                    res.onSuccess { text ->
                                        extractedTextDialog = "QR / Barcode: ${file.name}" to text
                                    }.onFailure { err ->
                                        Toast.makeText(context, "No QR/barcode decoded: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        ) { Text("Decode QR/Barcode", fontSize = 11.sp) }

                        OutlinedButton(
                            enabled = !scanBusy,
                            onClick = {
                                val file = File(targetPath.trim())
                                if (!file.isFile || !FileUtils.isPdf(file.name)) {
                                    Toast.makeText(context, "Pick a valid .pdf file first", Toast.LENGTH_SHORT).show()
                                    return@OutlinedButton
                                }
                                scanBusy = true
                                scope.launch {
                                    val res = SmartOcrEngine.extractTextFromPdfSmart(file, maxPages = 8)
                                    scanBusy = false
                                    res.onSuccess { text ->
                                        val msg = text.ifBlank { "No text found in ${file.name}." }
                                        extractedTextDialog = "Smart PDF OCR: ${file.name}" to msg
                                    }.onFailure { err ->
                                        Toast.makeText(context, "PDF OCR failed: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        ) { Text("Smart PDF OCR", fontSize = 11.sp) }

                        OutlinedButton(
                            onClick = {
                                val file = File(targetPath.trim())
                                if (!file.isFile) {
                                    Toast.makeText(context, "Enter a valid file path", Toast.LENGTH_SHORT).show()
                                    return@OutlinedButton
                                }
                                when {
                                    FileUtils.isImage(file.name) -> photoEditTarget = file
                                    else -> openPowerViewer(file, { sqliteTarget = it }, { markupTarget = it }, { codeEditTarget = it })
                                }
                            }
                        ) { Text("Open Viewer", fontSize = 11.sp) }
                    }
                    if (scanBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentCyan)
                }
            }
        }

        // Quick browse folders for Studio items
        if (onJumpToFolder != null) {
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Quick Open Folders", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextSecondary)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "Edited Photos" to "$rootPath/Pictures/OmniVault_Edited",
                                "Converted" to "$rootPath/Download/OmniVault_Converted",
                                "Extracted APKs" to "$rootPath/Download/OmniVault_APKs",
                                "Music" to "$rootPath/Music",
                                "DCIM" to "$rootPath/DCIM"
                            ).forEach { (label, path) ->
                                AssistChip(
                                    onClick = { File(path).mkdirs(); onJumpToFolder(path) },
                                    label = { Text(label, fontSize = 11.sp) },
                                    leadingIcon = { Icon(Icons.Default.FolderOpen, null, tint = AccentAmber, modifier = Modifier.size(15.dp)) }
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }

    // Dialogs
    if (showAudioStudio) {
        MediaStudioDialog(
            initialFiles = audioSeedFiles,
            startIndex = 0,
            onDismiss = { showAudioStudio = false }
        )
    }
    if (showFolderDiff) {
        FolderDiffDialog(onDismiss = { showFolderDiff = false })
    }
    if (showTvSlideshow) {
        TvSlideshowDialog(onDismiss = { showTvSlideshow = false })
    }
    if (showBatchConverter) {
        BatchConverterDialog(
            files = batchFiles,
            onDone = { showBatchConverter = false },
            onDismiss = { showBatchConverter = false }
        )
    }
    photoEditTarget?.let { img ->
        PhotoEditorDialog(
            imageFile = img,
            onSaved = { saved ->
                Toast.makeText(context, "Saved copy: ${saved.name}", Toast.LENGTH_LONG).show()
            },
            onDismiss = { photoEditTarget = null }
        )
    }
    codeEditTarget?.let { file ->
        CodeEditorDialog(file = file, onDismiss = { codeEditTarget = null })
    }
    sqliteTarget?.let { db ->
        SqliteViewerDialog(dbFile = db, onDismiss = { sqliteTarget = null })
    }
    markupTarget?.let { html ->
        WebMarkupPreviewDialog(file = html, onDismiss = { markupTarget = null })
    }
    extractedTextDialog?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { extractedTextDialog = null },
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    body,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = TextPrimary,
                    modifier = Modifier.heightIn(max = 320.dp)
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        val outDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OmniVault_OCR").apply { mkdirs() }
                        val clean = title.replace(Regex("[^a-zA-Z0-9._-]+"), "_").take(36)
                        val pdfOut = File(outDir, "${clean}_${System.currentTimeMillis()}.pdf")
                        val res = SmartOcrEngine.saveTextAsPdf(body, title, pdfOut)
                        res.onSuccess {
                            Toast.makeText(context, "Saved PDF: Download/OmniVault_OCR/${it.name}", Toast.LENGTH_LONG).show()
                        }.onFailure {
                            Toast.makeText(context, "PDF save failed: ${it.message}", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Save PDF") }
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(body))
                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                    }) { Text("Copy") }
                }
            },
            dismissButton = {
                TextButton(onClick = { extractedTextDialog = null }) { Text("Close") }
            }
        )
    }
}

private fun openPowerViewer(
    file: File,
    onSqlite: (File) -> Unit,
    onMarkup: (File) -> Unit,
    onCode: (File) -> Unit
) {
    val low = file.name.lowercase()
    when {
        low.endsWith(".db") || low.endsWith(".sqlite") || low.endsWith(".sqlite3") -> onSqlite(file)
        BatchConverter.isMarkupPreviewable(file.name) -> onMarkup(file)
        else -> onCode(file)
    }
}

@Composable
private fun StudioTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier.clickable { onClick() }
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier.size(34.dp).background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(19.dp))
            }
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
            Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
