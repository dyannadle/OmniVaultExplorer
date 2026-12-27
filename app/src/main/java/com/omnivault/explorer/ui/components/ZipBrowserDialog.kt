package com.omnivault.explorer.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.tools.ArchiveManager
import com.omnivault.explorer.tools.ZipEntryInfo
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ZipBrowserDialog(
    zipFile: File,
    onExtracted: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<ZipEntryInfo>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    var previewTitle by remember { mutableStateOf<String?>(null) }
    var previewText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(zipFile) {
        isLoading = true
        entries = ArchiveManager.inspectZipEntries(zipFile)
        isLoading = false
    }

    val filtered = remember(entries, search) {
        if (search.isBlank()) entries else entries.filter { it.name.contains(search, ignoreCase = true) }
    }
    val totalUncompressed = remember(entries) { entries.sumOf { it.size } }
    val extractFolder = remember(zipFile) { File(zipFile.parentFile, zipFile.nameWithoutExtension) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().background(BgDeep).systemBarsPadding().imePadding().padding(10.dp),
            shape = RoundedCornerShape(18.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FolderZip, null, tint = AccentAmber, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(zipFile.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${entries.size} entries • ${FileUtils.formatBytes(zipFile.length())} → ${FileUtils.formatBytes(totalUncompressed)}",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Filter inside archive...", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                val ok = ArchiveManager.extractZip(zipFile, extractFolder)
                                Toast.makeText(
                                    context,
                                    if (ok) "Extracted to ${extractFolder.name}/" else "Extract failed",
                                    Toast.LENGTH_LONG
                                ).show()
                                if (ok) onExtracted()
                            }
                        }
                    ) {
                        Text("Extract All", fontSize = 11.sp)
                    }
                }

                if (isLoading) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentCyan)
                    }
                } else if (filtered.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Archive is empty or unsupported format.", color = TextSecondary, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(filtered, key = { it.name }) { entry ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgDeep,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !entry.isDirectory) {
                                        if (FileUtils.isTextLike(entry.name) || entry.name.endsWith(".json", true) || entry.name.endsWith(".xml", true) || entry.name.endsWith(".md", true)) {
                                            scope.launch {
                                                val txt = ArchiveManager.readZipEntryText(zipFile, entry.name)
                                                previewTitle = entry.name
                                                previewText = txt ?: "(Binary or unreadable)"
                                            }
                                        } else {
                                            scope.launch {
                                                val out = ArchiveManager.extractSingleEntry(zipFile, entry.name, File(context.cacheDir, "zip_preview"))
                                                if (out != null) FileUtils.openFileWithSystem(context, out)
                                                else Toast.makeText(context, "Could not preview entry", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        if (entry.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                        null,
                                        tint = if (entry.isDirectory) AccentAmber else AccentCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(entry.name, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (!entry.isDirectory) {
                                            Text(
                                                "${FileUtils.formatBytes(entry.size)} (compressed ${FileUtils.formatBytes(entry.compressedSize)})",
                                                fontSize = 10.sp,
                                                color = TextSecondary
                                            )
                                        }
                                    }
                                    if (!entry.isDirectory) {
                                        IconButton(
                                            modifier = Modifier.size(30.dp),
                                            onClick = {
                                                scope.launch {
                                                    val out = ArchiveManager.extractSingleEntry(zipFile, entry.name, extractFolder)
                                                    Toast.makeText(
                                                        context,
                                                        if (out != null) "Extracted ${out.name}" else "Extract failed",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                    if (out != null) onExtracted()
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Default.Download, "Extract file", tint = AccentGreen, modifier = Modifier.size(18.dp))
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

    if (previewTitle != null && previewText != null) {
        AlertDialog(
            onDismissRequest = { previewTitle = null; previewText = null },
            containerColor = SurfaceCard,
            title = { Text(previewTitle!!, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .background(BgDeep, RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(previewText!!, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = TextPrimary)
                }
            },
            confirmButton = {
                TextButton(onClick = { previewTitle = null; previewText = null }) { Text("Close") }
            }
        )
    }
}
