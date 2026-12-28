package com.omnivault.explorer.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.tools.DocumentParsers
import com.omnivault.explorer.tools.PrintHelperUtils
import com.omnivault.explorer.tools.TarEntryInfo
import com.omnivault.explorer.tools.TarGzipManager
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun EdgeToEdgeViewerShell(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    extraActions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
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
                .padding(8.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(18.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AccentCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(subtitle, fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        extraActions()
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                    }
                    content()
                }
            }
        }
    }
}

@Composable
fun TarGzipBrowserDialog(
    archiveFile: File,
    onExtracted: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isGzOnly = remember(archiveFile) { TarGzipManager.isGzipOnly(archiveFile.name) }
    var entries by remember { mutableStateOf<List<TarEntryInfo>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var extracting by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }

    LaunchedEffect(archiveFile) {
        loading = true
        errorMsg = null
        if (isGzOnly) {
            entries = listOf(TarEntryInfo(archiveFile.name.removeSuffix(".gz").ifBlank { "file" }, archiveFile.length(), false))
        } else {
            TarGzipManager.inspectArchive(archiveFile)
                .onSuccess { entries = it }
                .onFailure { errorMsg = it.message ?: "Corrupt or unsupported TAR/GZIP archive" }
        }
        loading = false
    }

    val shown = remember(entries, filter) {
        if (filter.isBlank()) entries else entries.filter { it.name.contains(filter, true) }
    }
    val destDir = remember(archiveFile) {
        val base = archiveFile.name.removeSuffix(".tar.gz").removeSuffix(".tgz").removeSuffix(".tar").removeSuffix(".gz")
        File(archiveFile.parentFile, base.ifBlank { "extracted" })
    }

    EdgeToEdgeViewerShell(
        title = archiveFile.name,
        subtitle = if (isGzOnly) "GZIP single-file archive • ${FileUtils.formatBytes(archiveFile.length())}" else "${entries.size} entry/entries • ${FileUtils.formatBytes(archiveFile.length())}",
        onDismiss = onDismiss
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text("Filter archive...", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = !extracting && errorMsg == null,
                onClick = {
                    extracting = true
                    scope.launch {
                        TarGzipManager.extractArchive(archiveFile, destDir)
                            .onSuccess { count ->
                                Toast.makeText(context, "Extracted $count item(s) to ${destDir.name}/", Toast.LENGTH_LONG).show()
                                onExtracted()
                            }
                            .onFailure {
                                errorMsg = it.message ?: "Extraction failed"
                            }
                        extracting = false
                    }
                }
            ) { Text(if (extracting) "..." else "Extract All", fontSize = 11.sp) }
        }

        when {
            loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccentCyan) }
            errorMsg != null -> Surface(shape = RoundedCornerShape(10.dp), color = AccentRose.copy(alpha = 0.14f), border = BorderStroke(1.dp, AccentRose.copy(alpha = 0.5f))) {
                Text(errorMsg!!, color = AccentRose, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(12.dp))
            }
            else -> LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(shown, key = { it.name }) { e ->
                    Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(if (e.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = if (e.isDirectory) AccentAmber else AccentCyan, modifier = Modifier.size(18.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.name, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!e.isDirectory) Text(FileUtils.formatBytes(e.size), fontSize = 10.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CsvViewerDialog(file: File, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var rawText by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(file) {
        loading = true
        val loaded = withContext(Dispatchers.IO) {
            runCatching { file.readText().take(512 * 1024) }.getOrDefault("")
        }
        rawText = loaded
        rows = withContext(Dispatchers.Default) { DocumentParsers.parseCsv(loaded) }
        loading = false
    }

    val header = rows.firstOrNull().orEmpty()
    val dataRows = remember(rows, query) {
        val body = if (rows.size > 1) rows.drop(1) else emptyList()
        if (query.isBlank()) body else body.filter { r -> r.any { it.contains(query, true) } }
    }

    EdgeToEdgeViewerShell(
        title = file.name,
        subtitle = "${rows.size} rows × ${header.size} columns • CSV Table Viewer",
        onDismiss = onDismiss,
        extraActions = {
            IconButton(onClick = { PrintHelperUtils.printTextDocument(context, file.name, rawText) }) {
                Icon(Icons.Default.Print, "Print", tint = AccentCyan)
            }
        }
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Filter rows...", fontSize = 11.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (loading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccentCyan) }
        } else {
            val hScroll = rememberScrollState()
            Column(modifier = Modifier.weight(1f).fillMaxWidth().horizontalScroll(hScroll)) {
                if (header.isNotEmpty()) {
                    Row(modifier = Modifier.background(AccentCyan.copy(alpha = 0.2f)).padding(vertical = 6.dp)) {
                        header.forEach { cell ->
                            Text(cell, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentCyan, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(130.dp).padding(horizontal = 6.dp))
                        }
                    }
                }
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(dataRows) { row ->
                        Row(modifier = Modifier.padding(vertical = 5.dp)) {
                            val cols = maxOf(header.size, row.size)
                            for (c in 0 until cols) {
                                Text(row.getOrNull(c).orEmpty(), fontSize = 11.sp, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(130.dp).padding(horizontal = 6.dp))
                            }
                        }
                        HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))
                    }
                }
            }
        }
    }
}

@Composable
fun JsonViewerDialog(file: File, onSaved: () -> Unit = {}, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rawText by remember { mutableStateOf("") }
    var displayText by remember { mutableStateOf("") }
    var validMsg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var minified by remember { mutableStateOf(false) }

    LaunchedEffect(file) {
        val loaded = withContext(Dispatchers.IO) { runCatching { file.readText().take(512 * 1024) }.getOrDefault("") }
        rawText = loaded
        DocumentParsers.formatJson(loaded)
            .onSuccess {
                displayText = it
                validMsg = true to "✓ Valid JSON"
            }
            .onFailure {
                displayText = loaded
                validMsg = false to "Invalid JSON: ${it.message}"
            }
    }

    EdgeToEdgeViewerShell(
        title = file.name,
        subtitle = validMsg?.second ?: "Loading JSON...",
        onDismiss = onDismiss,
        extraActions = {
            IconButton(onClick = { FileUtils.copyToClipboard(context, file.name, displayText) }) {
                Icon(Icons.Default.ContentCopy, "Copy", tint = AccentCyan)
            }
            IconButton(onClick = { PrintHelperUtils.printTextDocument(context, file.name, displayText) }) {
                Icon(Icons.Default.Print, "Print", tint = AccentCyan)
            }
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !minified, onClick = {
                minified = false
                DocumentParsers.formatJson(rawText).onSuccess { displayText = it }
            }, label = { Text("Pretty Print", fontSize = 11.sp) })
            FilterChip(selected = minified, onClick = {
                minified = true
                DocumentParsers.minifyJson(rawText).onSuccess { displayText = it }
            }, label = { Text("Minify", fontSize = 11.sp) })
            Spacer(Modifier.weight(1f))
            if (validMsg?.first == true) {
                Button(onClick = {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { file.writeText(displayText) }.isSuccess }
                        Toast.makeText(context, if (ok) "Saved formatted JSON" else "Read-only file", Toast.LENGTH_SHORT).show()
                        if (ok) onSaved()
                    }
                }) { Text("Save", fontSize = 11.sp) }
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(BgDeep, RoundedCornerShape(12.dp))
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Text(
                displayText,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = if (validMsg?.first == false) AccentRose else TextPrimary
            )
        }
    }
}

@Composable
fun MarkdownViewerDialog(file: File, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var raw by remember { mutableStateOf("") }
    var showRaw by remember { mutableStateOf(false) }

    LaunchedEffect(file) {
        raw = withContext(Dispatchers.IO) { runCatching { file.readText().take(512 * 1024) }.getOrDefault("") }
    }

    val blocks = remember(raw) { DocumentParsers.parseMarkdown(raw) }

    EdgeToEdgeViewerShell(
        title = file.name,
        subtitle = "${blocks.size} blocks • Markdown Previewer",
        onDismiss = onDismiss,
        extraActions = {
            IconButton(onClick = { PrintHelperUtils.printTextDocument(context, file.name, raw) }) {
                Icon(Icons.Default.Print, "Print", tint = AccentCyan)
            }
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !showRaw, onClick = { showRaw = false }, label = { Text("Preview", fontSize = 11.sp) })
            FilterChip(selected = showRaw, onClick = { showRaw = true }, label = { Text("Raw Markdown", fontSize = 11.sp) })
        }
        if (showRaw) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().background(BgDeep, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(12.dp)
            ) {
                Text(raw, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TextPrimary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().background(BgDeep, RoundedCornerShape(12.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(blocks) { b ->
                    when (b) {
                        is DocumentParsers.MdBlock.Heading -> Text(
                            b.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = when (b.level) { 1 -> 20.sp; 2 -> 17.sp; else -> 14.sp },
                            color = if (b.level == 1) AccentCyan else TextPrimary
                        )
                        is DocumentParsers.MdBlock.Bullet -> Text("• ${b.text}", fontSize = 12.sp, color = TextPrimary, modifier = Modifier.padding(start = 8.dp))
                        is DocumentParsers.MdBlock.Quote -> Surface(shape = RoundedCornerShape(8.dp), color = SurfaceCard, border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))) {
                            Text(b.text, fontSize = 12.sp, fontStyle = FontStyle.Italic, color = TextSecondary, modifier = Modifier.fillMaxWidth().padding(10.dp))
                        }
                        is DocumentParsers.MdBlock.Code -> Surface(shape = RoundedCornerShape(8.dp), color = SurfaceCard) {
                            Text(b.code, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = AccentGreen, modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(10.dp))
                        }
                        DocumentParsers.MdBlock.Divider -> HorizontalDivider(color = BorderSubtle)
                        is DocumentParsers.MdBlock.Paragraph -> Text(b.text, fontSize = 12.sp, color = TextPrimary)
                    }
                }
            }
        }
    }
}
