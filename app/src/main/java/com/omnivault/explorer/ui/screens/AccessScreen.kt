package com.omnivault.explorer.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.shizuku.ShizukuStatus
import com.omnivault.explorer.ui.theme.*

@Composable
fun AccessScreen() {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val shizukuState by app.shizukuBridge.state.collectAsState()
    var allFilesGranted by remember { mutableStateOf(FileUtils.hasAllFilesAccess()) }
    val rootDetected = remember { app.storageRepository.isRootAvailable() }

    LaunchedEffect(Unit) {
        allFilesGranted = FileUtils.hasAllFilesAccess()
        app.shizukuBridge.refreshState()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BgDeep),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Permissions & Access Engine", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(
                    "Running on Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) — ${Build.MANUFACTURER} ${Build.MODEL}",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }

        // All Files Access
        item {
            StatusCard(
                title = "1. All Files Access (Shared Storage + Hidden)",
                statusText = if (allFilesGranted) "GRANTED" else "ACTION NEEDED",
                statusColor = if (allFilesGranted) AccentGreen else AccentAmber,
                description = "Unlocks full browsing, editing, ZIP, analyzer, and all hidden .dotfiles across internal storage, SD cards, and USB OTG."
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { FileUtils.openAllFilesSettings(context) }) {
                        Text(if (allFilesGranted) "Manage" else "Grant Access")
                    }
                    OutlinedButton(onClick = { allFilesGranted = FileUtils.hasAllFilesAccess() }) {
                        Text("Refresh")
                    }
                }
            }
        }

        // Shizuku / Developer Options
        item {
            val color = when (shizukuState.status) {
                ShizukuStatus.CONNECTED -> AccentGreen
                ShizukuStatus.PERMISSION_REQUIRED, ShizukuStatus.CONNECTING -> AccentCyan
                ShizukuStatus.NOT_RUNNING -> AccentAmber
                ShizukuStatus.NOT_INSTALLED -> AccentAmber
            }
            StatusCard(
                title = "2. Developer Options + Shizuku (Android/data & obb)",
                statusText = shizukuState.status.name.replace('_', ' '),
                statusColor = color,
                description = shizukuState.detail
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "One-time setup (No Root):\n" +
                            "1) Settings → About phone → tap Build number 7×\n" +
                            "2) Settings → Developer options → enable Wireless debugging\n" +
                            "3) Install & open Shizuku → pair with Wireless debugging → Start\n" +
                            "4) Return here and tap Authorize Shizuku",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BgDeep, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(modifier = Modifier.weight(1f), onClick = { FileUtils.openDeveloperOptions(context) }) {
                            Text("Dev Options", fontSize = 12.sp)
                        }
                        OutlinedButton(modifier = Modifier.weight(1f), onClick = { FileUtils.openShizukuApp(context) }) {
                            Text("Open Shizuku", fontSize = 12.sp)
                        }
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { app.shizukuBridge.requestPermissionOrBind() }
                    ) {
                        Text(if (shizukuState.status == ShizukuStatus.CONNECTED) "Reconnect / Refresh Shizuku" else "Authorize Shizuku")
                    }
                }
            }
        }

        // System DocumentsUI fallback
        item {
            StatusCard(
                title = "3. System Files Shortcut (DocumentsUI)",
                statusText = "FALLBACK",
                statusColor = AccentCyan,
                description = "Opens Android's built-in DocumentsUI file browser where supported (some Android 14–17 builds hide/restrict it)."
            ) {
                OutlinedButton(onClick = { FileUtils.openSystemDocumentsUi(context) }) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open System Files")
                }
            }
        }

        // Root status (honest)
        item {
            StatusCard(
                title = "4. Optional Root (su) Status",
                statusText = if (rootDetected) "SU DETECTED" else "NOT ROOTED",
                statusColor = if (rootDetected) AccentGreen else TextSecondary,
                description = if (rootDetected) {
                    "su binary found. OmniVault can list root directories when you tap 'Root /'."
                } else {
                    "Not rooted — completely fine! Only private /data/data, /system, and raw disk undelete strictly require root."
                }
            ) {}
        }

        // Capability matrix
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Android 16 / 17 Capability Matrix", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 15.sp)
                    MatrixRow("Hidden files (.dotfiles, .nomedia)", "Works", AccentGreen)
                    MatrixRow("TV Local Host & Phone↔TV Link Sync", "Works", AccentGreen)
                    MatrixRow("Same-Network Device Scan & DLNA Cast", "Works", AccentGreen)
                    MatrixRow("Recycle Bin, MediaStore Trash & Cache Scan", "Works", AccentGreen)
                    MatrixRow("Storage Analyzer, Duplicates, ZIP, APK, Hex", "Works", AccentGreen)
                    MatrixRow("Uninstall / Freeze System APKs", "Shizuku / Root", AccentCyan)
                    MatrixRow("Android/data & Android/obb", "Via Shizuku*", AccentAmber)
                    MatrixRow("/system, /data/data & hard APK delete", "Root only", AccentRose)
                    Text(
                        "*Some OEM Android 16/17 updates restrict writing inside specific Android/data subfolders even via ADB shell.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun StatusCard(
    title: String,
    statusText: String,
    statusColor: Color,
    description: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary, modifier = Modifier.weight(1f))
                Text(
                    statusText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor,
                    modifier = Modifier
                        .background(statusColor.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .border(1.dp, statusColor.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Text(description, fontSize = 12.sp, color = TextSecondary)
            content()
        }
    }
}

@Composable
private fun MatrixRow(feature: String, status: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(feature, fontSize = 12.sp, color = TextPrimary, modifier = Modifier.weight(1f))
        Text(status, fontSize = 12.sp, color = color, fontWeight = FontWeight.Bold)
    }
}
