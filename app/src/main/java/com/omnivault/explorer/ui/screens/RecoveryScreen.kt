package com.omnivault.explorer.ui.screens

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.*
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun RecoveryScreen() {
    val context = LocalContext.current
    val recovery = OmniVaultApp.instance.recoveryManager
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(0) }
    val trashEntries by recovery.trashEntries.collectAsState()
    var mediaTrash by remember { mutableStateOf<List<MediaTrashItem>>(emptyList()) }
    var loadingMedia by remember { mutableStateOf(false) }
    var residuals by remember { mutableStateOf<List<ResidualItem>>(emptyList()) }
    var scanningResiduals by remember { mutableStateOf(false) }
    var hasScanned by remember { mutableStateOf(false) }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            Toast.makeText(context, "Restored from System Trash!", Toast.LENGTH_SHORT).show()
            scope.launch {
                loadingMedia = true
                mediaTrash = recovery.queryMediaStoreTrash()
                loadingMedia = false
            }
        }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 1) {
            loadingMedia = true
            mediaTrash = recovery.queryMediaStoreTrash()
            loadingMedia = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(BgDeep)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("Deleted Files & Recovery", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AccentAmber.copy(alpha = 0.1f),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber.copy(alpha = 0.35f))
            ) {
                Text(
                    "Note: Android encrypts deleted blocks (FBE + TRIM), so no unrooted app can undelete permanently wiped files from raw disk. This hub recovers Recycle Bin items, Android MediaStore Trash, and cached thumbnails / hidden media.",
                    fontSize = 11.sp,
                    color = AccentAmber,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            TabRow(selectedTabIndex = selectedTab, containerColor = SurfaceCard, contentColor = AccentCyan) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Recycle Bin (${trashEntries.size})", fontSize = 12.sp) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("System Trash", fontSize = 12.sp) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Deep Scan", fontSize = 12.sp) })
            }
        }

        when (selectedTab) {
            0 -> {
                if (trashEntries.isEmpty()) {
                    EmptyRecovery("Recycle Bin is empty", "Files you move to trash from OmniVault appear here for instant restore.")
                } else {
                    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { scope.launch { recovery.emptyTrash(); Toast.makeText(context, "Trash emptied", Toast.LENGTH_SHORT).show() } }) {
                                    Text("Empty Recycle Bin", color = AccentRose)
                                }
                            }
                        }
                        items(trashEntries, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceCard, RoundedCornerShape(14.dp))
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.DeleteOutline, null, tint = AccentAmber)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, color = TextPrimary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${FileUtils.formatBytes(item.size)}  •  ${FileUtils.formatDate(item.deletedAt)}" +
                                            if (item.source == FileSource.SHIZUKU) "  •  SHIZUKU" else "",
                                        fontSize = 11.sp,
                                        color = if (item.source == FileSource.SHIZUKU) AccentGreen else TextSecondary
                                    )
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        val ok = recovery.restoreFromTrash(item)
                                        Toast.makeText(context, if (ok) "Restored ${item.name}" else "Restore failed", Toast.LENGTH_SHORT).show()
                                    }
                                }) {
                                    Icon(Icons.Default.RestoreFromTrash, "Restore", tint = AccentGreen)
                                }
                                IconButton(onClick = {
                                    scope.launch { recovery.deleteTrashItemPermanently(item) }
                                }) {
                                    Icon(Icons.Default.DeleteForever, "Delete", tint = AccentRose)
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                if (loadingMedia) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentCyan)
                    }
                } else if (mediaTrash.isEmpty()) {
                    EmptyRecovery("No trashed Gallery media found", "Deleted photos/videos still inside Android's 30-day MediaStore trash show up here.")
                } else {
                    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(mediaTrash, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceCard, RoundedCornerShape(14.dp))
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(if (item.isVideo) Icons.Default.Movie else Icons.Default.Image, null, tint = AccentCyan)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.displayName, color = TextPrimary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${FileUtils.formatBytes(item.size)}  •  ${item.relativePath}", fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(onClick = {
                                    val pi = recovery.createRestoreMediaIntent(item)
                                    if (pi != null) {
                                        restoreLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                                    } else {
                                        Toast.makeText(context, "Restore unsupported on this Android version", Toast.LENGTH_SHORT).show()
                                    }
                                }) {
                                    Text("Restore", color = AccentGreen)
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (hasScanned) "Found ${residuals.size} residual/cache items" else "Scan thumbnails, hidden media & temp files",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                        Button(
                            enabled = !scanningResiduals,
                            onClick = {
                                scope.launch {
                                    scanningResiduals = true
                                    residuals = recovery.scanResidualFiles()
                                    hasScanned = true
                                    scanningResiduals = false
                                }
                            }
                        ) {
                            Text(if (scanningResiduals) "Scanning..." else "Scan Now")
                        }
                    }

                    if (scanningResiduals) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp), color = AccentCyan)
                    }

                    if (!hasScanned && !scanningResiduals) {
                        EmptyRecovery(
                            "Tap Scan Now",
                            "Searches DCIM/Pictures .thumbnails, WhatsApp .Statuses/Sent, .tmp/.bak files, and empty folders across shared storage."
                        )
                    } else if (residuals.isEmpty() && !scanningResiduals) {
                        EmptyRecovery("Clean!", "No residual caches or recoverable temp items found.")
                    } else {
                        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(residuals, key = { it.path }) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(SurfaceCard, RoundedCornerShape(14.dp))
                                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, color = TextPrimary, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${item.category.label}  •  ${FileUtils.formatBytes(item.size)}  •  ${item.note}", fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (item.category != ResidualCategory.EMPTY_FOLDER) {
                                        IconButton(onClick = {
                                            scope.launch {
                                                val dst = recovery.recoverResidualCopy(item)
                                                Toast.makeText(context, if (dst != null) "Saved to Download/OmniVault_Recovered" else "Failed", Toast.LENGTH_SHORT).show()
                                            }
                                        }) {
                                            Icon(Icons.Default.Download, "Recover", tint = AccentGreen)
                                        }
                                    }
                                    IconButton(onClick = {
                                        File(item.path).deleteRecursively()
                                        residuals = residuals.filterNot { it.path == item.path }
                                    }) {
                                        Icon(Icons.Default.DeleteOutline, "Clean", tint = AccentRose)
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

@Composable
private fun EmptyRecovery(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Restore, null, tint = TextSecondary, modifier = Modifier.size(52.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = TextSecondary, fontSize = 12.sp)
    }
}
