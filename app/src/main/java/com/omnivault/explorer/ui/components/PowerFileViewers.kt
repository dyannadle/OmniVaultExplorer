package com.omnivault.explorer.ui.components

import android.os.Environment
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.tools.*
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun PowerDialogShell(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().background(BgDeep).systemBarsPadding().imePadding().padding(8.dp),
            shape = RoundedCornerShape(18.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AccentCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    actions()
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                }
                content()
            }
        }
    }
}

@Composable
fun CodeEditorDialog(file: File, onSaved: () -> Unit = {}, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var originalText by remember { mutableStateOf("") }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var showFind by remember { mutableStateOf(false) }
    var makeBackup by remember { mutableStateOf(true) }

    LaunchedEffect(file) {
        val loaded = withContext(Dispatchers.IO) { runCatching { file.readText().take(512 * 1024) }.getOrDefault("") }
        text = loaded
        originalText = loaded
    }

    val dirty = text != originalText
    val lineCount = remember(text) { text.lines().size }

    PowerDialogShell(
        title = "${file.name}${if (dirty) " •" else ""}",
        subtitle = "$lineCount lines • ${text.length} chars • Code Editor",
        onDismiss = onDismiss,
        actions = {
            IconButton(onClick = { showFind = !showFind }) { Icon(Icons.Default.Search, "Find/Replace", tint = AccentAmber) }
            IconButton(onClick = { PrintHelperUtils.printTextDocument(context, file.name, text) }) { Icon(Icons.Default.Print, "Print", tint = AccentCyan) }
            Button(
                enabled = dirty,
                onClick = {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                if (makeBackup && file.exists()) file.copyTo(File(file.parentFile, "${file.name}.bak"), overwrite = true)
                                file.writeText(text)
                            }.isSuccess
                        }
                        if (ok) {
                            originalText = text
                            Toast.makeText(context, if (makeBackup) "Saved (+ .bak backup)" else "Saved", Toast.LENGTH_SHORT).show()
                            onSaved()
                        } else Toast.makeText(context, "Save failed (read-only?)", Toast.LENGTH_SHORT).show()
                    }
                }
            ) { Text("Save", fontSize = 11.sp) }
        }
    ) {
        if (showFind) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = findQuery, onValueChange = { findQuery = it }, placeholder = { Text("Find", fontSize = 10.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = replaceQuery, onValueChange = { replaceQuery = it }, placeholder = { Text("Replace", fontSize = 10.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                Button(enabled = findQuery.isNotEmpty(), onClick = {
                    val count = text.windowed(findQuery.length).count { it == findQuery }
                    text = text.replace(findQuery, replaceQuery)
                    Toast.makeText(context, "Replaced $count occurrence(s)", Toast.LENGTH_SHORT).show()
                }) { Text("All", fontSize = 10.sp) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = makeBackup, onCheckedChange = { makeBackup = it })
            Text("Keep .bak backup before saving", fontSize = 11.sp, color = TextSecondary)
        }
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth().background(BgDeep, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(10.dp)
        ) {
            Text(
                (1..lineCount).joinToString("\n"),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = TextSecondary,
                modifier = Modifier.padding(end = 10.dp)
            )
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp, color = TextPrimary),
                cursorBrush = SolidColor(AccentCyan),
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())
            )
        }
    }
}

@Composable
fun SqliteViewerDialog(dbFile: File, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tables by remember { mutableStateOf<List<SqliteTableInfo>>(emptyList()) }
    var activeTable by remember { mutableStateOf<String?>(null) }
    var sqlInput by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<SqliteQueryResult?>(null) }
    var err by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(dbFile) {
        withContext(Dispatchers.IO) { SqliteInspector.listTables(dbFile) }
            .onSuccess {
                tables = it
                val first = it.firstOrNull()?.name
                if (first != null) {
                    activeTable = first
                    sqlInput = "SELECT * FROM \"$first\" LIMIT 100"
                    withContext(Dispatchers.IO) { SqliteInspector.runQuery(dbFile, sqlInput) }
                        .onSuccess { q -> result = q }
                        .onFailure { e -> err = e.message }
                }
            }
            .onFailure { err = it.message ?: "Unable to open SQLite database" }
    }

    PowerDialogShell(
        title = dbFile.name,
        subtitle = "${tables.size} table(s) • Read-Only SQLite Inspector",
        onDismiss = onDismiss,
        actions = {
            if (result != null) {
                IconButton(onClick = {
                    val out = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "${dbFile.nameWithoutExtension}_${activeTable ?: "query"}.csv")
                    runCatching { out.writeText(SqliteInspector.queryToCsv(result!!)) }
                        .onSuccess { Toast.makeText(context, "Exported ${out.name}", Toast.LENGTH_LONG).show() }
                        .onFailure { Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show() }
                }) { Icon(Icons.Default.Download, "Export CSV", tint = AccentGreen) }
            }
        }
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tables.forEach { t ->
                FilterChip(
                    selected = activeTable == t.name,
                    onClick = {
                        activeTable = t.name
                        sqlInput = "SELECT * FROM \"${t.name}\" LIMIT 100"
                        scope.launch {
                            err = null
                            withContext(Dispatchers.IO) { SqliteInspector.runQuery(dbFile, sqlInput) }
                                .onSuccess { result = it }.onFailure { err = it.message }
                        }
                    },
                    label = { Text("${t.name} (${t.rowCount})", fontSize = 10.sp) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = sqlInput, onValueChange = { sqlInput = it }, label = { Text("Read-only SQL") }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick = {
                scope.launch {
                    err = null
                    withContext(Dispatchers.IO) { SqliteInspector.runQuery(dbFile, sqlInput) }
                        .onSuccess { result = it }.onFailure { err = it.message }
                }
            }) { Text("Run", fontSize = 11.sp) }
        }
        err?.let { Text(it, color = AccentRose, fontSize = 11.sp) }
        result?.let { res ->
            Column(Modifier.weight(1f).fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Row(Modifier.background(AccentCyan.copy(alpha = 0.2f)).padding(vertical = 6.dp)) {
                    res.columns.forEach { c ->
                        Text(c, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentCyan, maxLines = 1, modifier = Modifier.width(120.dp).padding(horizontal = 6.dp))
                    }
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(res.rows) { row ->
                        Row(Modifier.padding(vertical = 4.dp)) {
                            row.forEach { cell ->
                                Text(cell, fontSize = 10.sp, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(120.dp).padding(horizontal = 6.dp))
                            }
                        }
                        HorizontalDivider(color = BorderSubtle.copy(alpha = 0.4f))
                    }
                }
            }
            if (res.truncated) Text("Showing first ${res.rows.size} rows.", fontSize = 10.sp, color = AccentAmber)
        }
    }
}

@Composable
fun WebMarkupPreviewDialog(file: File, onDismiss: () -> Unit) {
    var raw by remember { mutableStateOf("") }
    var showSource by remember { mutableStateOf(false) }

    LaunchedEffect(file) {
        raw = withContext(Dispatchers.IO) { runCatching { file.readText().take(512 * 1024) }.getOrDefault("") }
    }

    PowerDialogShell(
        title = file.name,
        subtitle = "Sandboxed HTML / XML / SVG Live Preview (JS Disabled)",
        onDismiss = onDismiss
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !showSource, onClick = { showSource = false }, label = { Text("Rendered", fontSize = 11.sp) })
            FilterChip(selected = showSource, onClick = { showSource = true }, label = { Text("Source", fontSize = 11.sp) })
        }
        if (showSource) {
            Box(Modifier.weight(1f).fillMaxWidth().background(BgDeep, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(12.dp)) {
                Text(raw, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TextPrimary)
            }
        } else {
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth().background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(12.dp)),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = false
                        settings.allowFileAccess = false
                    }
                },
                update = { wv ->
                    val mime = when (file.extension.lowercase()) {
                        "svg" -> "image/svg+xml"
                        "xml" -> "text/xml"
                        else -> "text/html"
                    }
                    wv.loadDataWithBaseURL(null, raw, mime, "UTF-8", null)
                }
            )
        }
    }
}

@Composable
fun FolderDiffDialog(
    initialLeft: String = Environment.getExternalStorageDirectory().absolutePath + "/Download",
    initialRight: String = Environment.getExternalStorageDirectory().absolutePath + "/Documents",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var leftPath by remember { mutableStateOf(initialLeft) }
    var rightPath by remember { mutableStateOf(initialRight) }
    var useSha by remember { mutableStateOf(false) }
    var filterMode by remember { mutableStateOf<DiffStatus?>(null) }
    var report by remember { mutableStateOf<FolderDiffReport?>(null) }
    var busy by remember { mutableStateOf(false) }

    val shown = remember(report, filterMode) {
        val list = report?.entries.orEmpty()
        if (filterMode == null) list else list.filter { it.status == filterMode }
    }

    PowerDialogShell(
        title = "Folder Diff & Sync Compare",
        subtitle = report?.let { "${it.identicalCount} same • ${it.modifiedCount} mod • ${it.onlyLeftCount} L • ${it.onlyRightCount} R" } ?: "Compare any two folders by size or SHA-256",
        onDismiss = onDismiss
    ) {
        OutlinedTextField(value = leftPath, onValueChange = { leftPath = it }, label = { Text("Left Folder") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = rightPath, onValueChange = { rightPath = it }, label = { Text("Right Folder") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = useSha, onCheckedChange = { useSha = it })
                Text("Verify SHA-256", fontSize = 11.sp, color = TextPrimary)
            }
            Button(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    report = withContext(Dispatchers.IO) { FolderDiffEngine.compare(File(leftPath), File(rightPath), useSha) }
                    busy = false
                }
            }) { Text(if (busy) "Comparing..." else "Compare", fontSize = 11.sp) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = filterMode == null, onClick = { filterMode = null }, label = { Text("All", fontSize = 10.sp) })
            DiffStatus.entries.forEach { st ->
                FilterChip(selected = filterMode == st, onClick = { filterMode = st }, label = { Text(st.label, fontSize = 10.sp) })
            }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(shown, key = { it.relativePath }) { e ->
                val badge = when (e.status) {
                    DiffStatus.IDENTICAL -> AccentGreen
                    DiffStatus.MODIFIED -> AccentAmber
                    DiffStatus.ONLY_LEFT -> AccentCyan
                    DiffStatus.ONLY_RIGHT -> AccentViolet
                }
                Surface(shape = RoundedCornerShape(10.dp), color = BgDeep, border = BorderStroke(1.dp, badge.copy(alpha = 0.4f))) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(e.relativePath, fontSize = 11.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${e.status.label} • L: ${if (e.leftSize >= 0) FileUtils.formatBytes(e.leftSize) else "—"} • R: ${if (e.rightSize >= 0) FileUtils.formatBytes(e.rightSize) else "—"}", fontSize = 9.sp, color = badge)
                        }
                        if (e.leftFile != null && e.status != DiffStatus.IDENTICAL) {
                            TextButton(onClick = {
                                scope.launch {
                                    FolderDiffEngine.copyToSide(e, leftToRight = true, File(leftPath), File(rightPath))
                                        .onSuccess { Toast.makeText(context, "Synced → Right", Toast.LENGTH_SHORT).show() }
                                    report = withContext(Dispatchers.IO) { FolderDiffEngine.compare(File(leftPath), File(rightPath), useSha) }
                                }
                            }) { Text("L→R", fontSize = 10.sp, color = AccentCyan) }
                        }
                        if (e.rightFile != null && e.status != DiffStatus.IDENTICAL) {
                            TextButton(onClick = {
                                scope.launch {
                                    FolderDiffEngine.copyToSide(e, leftToRight = false, File(leftPath), File(rightPath))
                                        .onSuccess { Toast.makeText(context, "Synced ← Left", Toast.LENGTH_SHORT).show() }
                                    report = withContext(Dispatchers.IO) { FolderDiffEngine.compare(File(leftPath), File(rightPath), useSha) }
                                }
                            }) { Text("R→L", fontSize = 10.sp, color = AccentViolet) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BatchConverterDialog(files: List<File>, onDone: () -> Unit = {}, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(if (files.any { FileUtils.isImage(it.name) }) BatchConvertMode.IMG_TO_WEBP else BatchConvertMode.TXT_TO_HTML) }
    var quality by remember { mutableStateOf(85f) }
    var prefix by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }

    PowerDialogShell(
        title = "Batch File Converter (${files.size})",
        subtitle = "Outputs saved safely to Download/OmniVault_Converted/",
        onDismiss = onDismiss
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BatchConvertMode.entries.forEach { m ->
                FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label, fontSize = 10.sp) })
            }
        }
        OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("Optional filename prefix") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (mode.name.startsWith("IMG_")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Quality ${quality.toInt()}%", fontSize = 11.sp, color = TextSecondary, modifier = Modifier.width(86.dp))
                Slider(value = quality, onValueChange = { quality = it }, valueRange = 20f..100f, modifier = Modifier.weight(1f))
            }
        }
        if (statusText.isNotEmpty()) Text(statusText, fontSize = 11.sp, color = AccentGreen)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(files, key = { it.absolutePath }) { f ->
                Text("• ${f.name} (${FileUtils.formatBytes(f.length())})", fontSize = 11.sp, color = TextPrimary)
            }
        }
        Button(
            enabled = !busy && files.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                busy = true
                scope.launch {
                    val outDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OmniVault_Converted")
                    var ok = 0
                    var fail = 0
                    withContext(Dispatchers.IO) {
                        files.forEach { f ->
                            if (BatchConverter.convertFile(f, outDir, mode, quality.toInt(), 1920, prefix).isSuccess) ok++ else fail++
                        }
                    }
                    busy = false
                    statusText = "Converted $ok file(s)" + if (fail > 0) ", $fail failed" else "!"
                    Toast.makeText(context, statusText, Toast.LENGTH_LONG).show()
                    onDone()
                }
            }
        ) { Text(if (busy) "Converting..." else "Convert All (${files.size})") }
    }
}
