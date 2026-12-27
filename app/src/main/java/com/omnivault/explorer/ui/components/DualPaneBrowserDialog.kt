package com.omnivault.explorer.ui.components

import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun DualPaneBrowserDialog(
    initialLeftPath: String,
    onDone: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val repo = OmniVaultApp.instance.storageRepository
    val scope = rememberCoroutineScope()
    val root = Environment.getExternalStorageDirectory().absolutePath

    var leftPath by remember { mutableStateOf(initialLeftPath) }
    var rightPath by remember { mutableStateOf(File(root, "Movies").takeIf { it.exists() }?.absolutePath ?: root) }
    var leftEntries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var rightEntries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var sideBySide by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Tap Copy or Move on any item to send it to the opposite pane.") }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(leftPath, refreshTick) {
        leftEntries = repo.listDirectory(leftPath, showHidden = true).entries
    }
    LaunchedEffect(rightPath, refreshTick) {
        rightEntries = repo.listDirectory(rightPath, showHidden = true).entries
    }

    val quickPaths = remember(root) {
        listOf(
            "Internal" to root,
            "Download" to "$root/Download",
            "Movies" to "$root/Movies",
            "DCIM" to "$root/DCIM",
            "Android/data" to "$root/Android/data"
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize().background(BgDeep).systemBarsPadding().imePadding().padding(6.dp), shape = RoundedCornerShape(16.dp), color = BgDeep) {
            Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.ViewColumn, null, tint = AccentCyan, modifier = Modifier.size(22.dp))
                        Text("Dual-Pane Split View", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                    }
                    Row {
                        IconButton(onClick = { sideBySide = !sideBySide }) {
                            Icon(if (sideBySide) Icons.Default.ViewAgenda else Icons.Default.ViewColumn, "Toggle layout", tint = AccentCyan)
                        }
                        IconButton(onClick = { refreshTick++ }) {
                            Icon(Icons.Default.Refresh, "Refresh", tint = TextSecondary)
                        }
                        IconButton(onClick = { onDone(); onDismiss() }) {
                            Icon(Icons.Default.Close, "Close", tint = TextSecondary)
                        }
                    }
                }

                Text(statusText, fontSize = 11.sp, color = AccentGreen, maxLines = 2, overflow = TextOverflow.Ellipsis)

                val transfer: (FileEntry, String, Boolean) -> Unit = { entry, targetDir, isMove ->
                    scope.launch {
                        statusText = "${if (isMove) "Moving" else "Copying"} ${entry.name}..."
                        val ok = if (isMove) {
                            repo.moveEntry(entry, targetDir)
                        } else {
                            repo.copyEntry(entry, targetDir)
                        }
                        statusText = if (ok) {
                            "${if (isMove) "Moved" else "Copied"} ${entry.name} → ${targetDir.substringAfterLast('/')}"
                        } else {
                            "Failed to ${if (isMove) "move" else "copy"} ${entry.name}"
                        }
                        Toast.makeText(context, statusText, Toast.LENGTH_SHORT).show()
                        refreshTick++
                    }
                }

                if (sideBySide) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaneCard(
                            label = "PANE A",
                            accent = AccentCyan,
                            path = leftPath,
                            root = root,
                            entries = leftEntries,
                            quickPaths = quickPaths,
                            onNavigate = { leftPath = it },
                            onCopyToOther = { transfer(it, rightPath, false) },
                            onMoveToOther = { transfer(it, rightPath, true) },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        PaneCard(
                            label = "PANE B",
                            accent = AccentViolet,
                            path = rightPath,
                            root = root,
                            entries = rightEntries,
                            quickPaths = quickPaths,
                            onNavigate = { rightPath = it },
                            onCopyToOther = { transfer(it, leftPath, false) },
                            onMoveToOther = { transfer(it, leftPath, true) },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                } else {
                    Column(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaneCard(
                            label = "PANE A",
                            accent = AccentCyan,
                            path = leftPath,
                            root = root,
                            entries = leftEntries,
                            quickPaths = quickPaths,
                            onNavigate = { leftPath = it },
                            onCopyToOther = { transfer(it, rightPath, false) },
                            onMoveToOther = { transfer(it, rightPath, true) },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                        PaneCard(
                            label = "PANE B",
                            accent = AccentViolet,
                            path = rightPath,
                            root = root,
                            entries = rightEntries,
                            quickPaths = quickPaths,
                            onNavigate = { rightPath = it },
                            onCopyToOther = { transfer(it, leftPath, false) },
                            onMoveToOther = { transfer(it, leftPath, true) },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaneCard(
    label: String,
    accent: androidx.compose.ui.graphics.Color,
    path: String,
    root: String,
    entries: List<FileEntry>,
    quickPaths: List<Pair<String, String>>,
    onNavigate: (String) -> Unit,
    onCopyToOther: (FileEntry) -> Unit,
    onMoveToOther: (FileEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.background(accent.copy(alpha = 0.14f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                IconButton(
                    modifier = Modifier.size(24.dp),
                    onClick = {
                        val parent = File(path).parentFile?.absolutePath
                        if (parent != null && parent.length >= root.length) onNavigate(parent)
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up", tint = TextSecondary, modifier = Modifier.size(16.dp))
                }
                Text(path.removePrefix(root).ifBlank { "/" }, fontSize = 11.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(quickPaths) { (lbl, p) ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (path == p) accent.copy(alpha = 0.22f) else BgDeep,
                        modifier = Modifier.clickable { onNavigate(p) }
                    ) {
                        Text(lbl, fontSize = 9.sp, color = if (path == p) accent else TextSecondary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                    }
                }
            }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(entries, key = { it.path }) { e ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BgDeep, RoundedCornerShape(8.dp))
                            .clickable(enabled = e.isDirectory) { onNavigate(e.path) }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            if (e.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                            null,
                            tint = if (e.isDirectory) AccentAmber else accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(e.name, fontSize = 11.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!e.isDirectory) Text(FileUtils.formatBytes(e.size), fontSize = 9.sp, color = TextSecondary)
                        }
                        IconButton(modifier = Modifier.size(26.dp), onClick = { onCopyToOther(e) }) {
                            Icon(Icons.Default.ContentCopy, "Copy to other pane", tint = AccentCyan, modifier = Modifier.size(15.dp))
                        }
                        IconButton(modifier = Modifier.size(26.dp), onClick = { onMoveToOther(e) }) {
                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, "Move to other pane", tint = AccentAmber, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    }
}
