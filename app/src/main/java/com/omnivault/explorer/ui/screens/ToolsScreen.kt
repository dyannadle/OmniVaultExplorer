package com.omnivault.explorer.ui.screens

import android.widget.Toast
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.*
import com.omnivault.explorer.tools.ApkManager
import com.omnivault.explorer.tools.StorageAnalyzer
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun ToolsScreen() {
    val context = LocalContext.current
    val recovery = OmniVaultApp.instance.recoveryManager
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(0) }
    var analysis by remember { mutableStateOf<StorageAnalysis?>(null) }
    var analyzing by remember { mutableStateOf(false) }

    var apps by remember { mutableStateOf<List<AppInfoEntry>>(emptyList()) }
    var loadingApps by remember { mutableStateOf(false) }
    var includeSystemApps by remember { mutableStateOf(false) }
    var appQuery by remember { mutableStateOf("") }

    LaunchedEffect(selectedTab, includeSystemApps) {
        if (selectedTab == 1) {
            loadingApps = true
            apps = ApkManager.listInstalledApps(context, includeSystemApps)
            loadingApps = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(BgDeep)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("Power Tools", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(10.dp))
            TabRow(selectedTabIndex = selectedTab, containerColor = SurfaceCard, contentColor = AccentCyan) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Storage & Duplicates") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("APK Manager") })
            }
        }

        if (selectedTab == 0) {
            LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Storage Analyzer", fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text(
                                    analysis?.let { "${it.totalFiles} files • ${FileUtils.formatBytes(it.totalScannedBytes)}" }
                                        ?: "Breakdown, largest files & SHA-256 duplicates",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                            Button(
                                enabled = !analyzing,
                                onClick = {
                                    scope.launch {
                                        analyzing = true
                                        analysis = StorageAnalyzer.analyze()
                                        analyzing = false
                                    }
                                }
                            ) {
                                Text(if (analyzing) "Scanning..." else "Analyze")
                            }
                        }
                    }
                }

                if (analyzing) {
                    item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentCyan) }
                }

                analysis?.let { data ->
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = SurfaceCard,
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Usage by Category", fontWeight = FontWeight.Bold, color = AccentCyan)
                                data.categories.forEach { cat ->
                                    val frac = if (data.totalScannedBytes > 0) (cat.bytes.toFloat() / data.totalScannedBytes).coerceIn(0f, 1f) else 0f
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${cat.label} (${cat.count})", fontSize = 13.sp, color = TextPrimary)
                                            Text(FileUtils.formatBytes(cat.bytes), fontSize = 12.sp, color = TextSecondary)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(8.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(BgDeep)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(frac)
                                                    .fillMaxHeight()
                                                    .background(Color(cat.colorHex), RoundedCornerShape(999.dp))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (data.duplicates.isNotEmpty()) {
                        item {
                            Text("Duplicate Files (${data.duplicates.size} groups)", fontWeight = FontWeight.Bold, color = AccentAmber, fontSize = 15.sp)
                        }
                        items(data.duplicates.take(20), key = { it.hash }) { group ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = SurfaceCard,
                                border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber.copy(alpha = 0.35f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "${group.files.size} identical copies • ${FileUtils.formatBytes(group.sizeEach)} each",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AccentAmber
                                    )
                                    group.files.forEachIndexed { idx, file ->
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(file.name, fontSize = 13.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(file.path, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            if (idx > 0) {
                                                TextButton(onClick = {
                                                    scope.launch {
                                                        val ok = recovery.moveToTrash(file)
                                                        Toast.makeText(context, if (ok) "Moved duplicate to Recycle Bin" else "Failed", Toast.LENGTH_SHORT).show()
                                                        analysis = StorageAnalyzer.analyze()
                                                    }
                                                }) {
                                                    Text("Trash", color = AccentRose, fontSize = 12.sp)
                                                }
                                            } else {
                                                Text("Keep", color = AccentGreen, fontSize = 11.sp, modifier = Modifier.padding(end = 8.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text("Largest Files", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 15.sp)
                    }
                    items(data.largestFiles, key = { it.path }) { f ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SurfaceCard, RoundedCornerShape(12.dp))
                                .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(f.path, color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(FileUtils.formatBytes(f.size), color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        } else {
            val filtered = remember(apps, appQuery) {
                val q = appQuery.trim().lowercase()
                if (q.isEmpty()) apps else apps.filter { it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            }
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = appQuery,
                        onValueChange = { appQuery = it },
                        placeholder = { Text("Search apps...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("System", fontSize = 10.sp, color = TextSecondary)
                        Switch(checked = includeSystemApps, onCheckedChange = { includeSystemApps = it })
                    }
                }
                if (loadingApps) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentCyan)
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceCard, RoundedCornerShape(14.dp))
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Android, null, tint = if (app.isSystemApp) AccentAmber else AccentGreen)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.appName, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${app.packageName} • v${app.versionName}", color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${FileUtils.formatBytes(app.apkSize)} • SDK ${app.targetSdk} • ${app.permissionsCount} perms", color = AccentCyan, fontSize = 10.sp)
                                }
                                TextButton(onClick = {
                                    scope.launch {
                                        val dst = ApkManager.extractApk(app)
                                        Toast.makeText(context, if (dst != null) "Saved to Download/OmniVault_APKs" else "Extract failed", Toast.LENGTH_SHORT).show()
                                    }
                                }) {
                                    Text("Extract", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
