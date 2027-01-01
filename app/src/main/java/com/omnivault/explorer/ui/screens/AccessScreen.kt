package com.omnivault.explorer.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import com.omnivault.explorer.core.BankingSafetyChecker
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.shizuku.ShizukuStatus
import com.omnivault.explorer.ui.theme.*

@Composable
fun AccessScreen() {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val shizukuState by app.shizukuBridge.state.collectAsState()
    var allFilesGranted by remember { mutableStateOf(FileUtils.hasAllFilesAccess()) }
    var bankingReport by remember { mutableStateOf(BankingSafetyChecker.inspect(context)) }
    var showOptionalPower by remember { mutableStateOf(false) }
    var safMessage by remember { mutableStateOf<String?>(null) }
    val rootDetected = remember { app.storageRepository.isRootAvailable() }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            safMessage = "Granted native folder access: ${uri.lastPathSegment ?: uri.toString()}"
            Toast.makeText(context, "Folder access saved (no Shizuku needed!)", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        allFilesGranted = FileUtils.hasAllFilesAccess()
        bankingReport = BankingSafetyChecker.inspect(context)
        app.shizukuBridge.refreshState()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BgDeep),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Permissions & Banking Safety", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(
                    "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) — ${Build.MANUFACTURER} ${Build.MODEL}",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }

        // Banking-Safe Compatibility Guard (v7.0.0)
        item {
            val safe = bankingReport.isBankingSafe
            val accent = if (safe) AccentGreen else AccentAmber
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(if (safe) Icons.Default.VerifiedUser else Icons.Default.Shield, null, tint = accent)
                        Text(bankingReport.headline, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = accent)
                    }
                    Text(
                        "Screen Casting, Live Screen Mirroring (MediaProjection), TV File Transfer, Cloud Drives, Offline ML Kit OCR, Audio/Photo Studio & normal file management require ZERO Developer Mode, ZERO USB/Wi-Fi Debugging, and ZERO Shizuku app!",
                        fontSize = 11.sp,
                        color = TextPrimary
                    )
                    if (!safe) {
                        Text(
                            "Currently ON: " + listOfNotNull(
                                if (bankingReport.developerOptionsEnabled) "Developer Options" else null,
                                if (bankingReport.usbDebuggingEnabled) "USB Debugging" else null,
                                if (bankingReport.wifiDebuggingEnabled) "Wireless Debugging" else null
                            ).joinToString(", ") + ". You can safely turn them OFF so banking/UPI apps work normally.",
                            fontSize = 11.sp,
                            color = AccentAmber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!safe) {
                            Button(onClick = { FileUtils.openDeveloperOptions(context) }) {
                                Text("Open Dev Settings", fontSize = 11.sp)
                            }
                        }
                        OutlinedButton(onClick = {
                            bankingReport = BankingSafetyChecker.inspect(context)
                            allFilesGranted = FileUtils.hasAllFilesAccess()
                        }) { Text("Re-check", fontSize = 11.sp) }
                    }
                }
            }
        }

        // 1. All Files Access (No external app!)
        item {
            StatusCard(
                title = "1. All Files Access (No External App Needed)",
                statusText = if (allFilesGranted) "GRANTED" else "ACTION NEEDED",
                statusColor = if (allFilesGranted) AccentGreen else AccentAmber,
                description = "Unlocks internal storage, Downloads, SD cards, hidden .dotfiles, ZIP/TAR, Vault, Backup, OCR & editing with zero external apps."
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

        // 2. Native Android SAF Folder Picker (No Shizuku!)
        item {
            StatusCard(
                title = "2. Native Folder Picker (SD / USB / SAF)",
                statusText = "NO SHIZUKU",
                statusColor = AccentCyan,
                description = "Grant persistent read/write access to SD cards, USB OTG drives, or specific app folders using Android's built-in Storage Access Framework."
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(modifier = Modifier.weight(1f), onClick = { safTreeLauncher.launch(null) }) {
                            Text("Pick Folder (SAF)", fontSize = 12.sp)
                        }
                        OutlinedButton(modifier = Modifier.weight(1f), onClick = { FileUtils.openSystemDocumentsUi(context) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("System Files", fontSize = 12.sp)
                        }
                    }
                    safMessage?.let { Text(it, fontSize = 11.sp, color = AccentGreen) }
                }
            }
        }

        // Capability matrix
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Zero-Debug Capability Matrix", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 15.sp)
                    MatrixRow("Live Screen Mirroring (MediaProjection)", "No Dev Mode", AccentGreen)
                    MatrixRow("TV File Transfer, LocalSend & Cast", "No Dev Mode", AccentGreen)
                    MatrixRow("Offline ML Kit OCR & Scanned PDF OCR", "Bundled Offline", AccentGreen)
                    MatrixRow("Google Drive, Dropbox & OneDrive", "OAuth PKCE", AccentGreen)
                    MatrixRow("SMB / FTP / SFTP / WebDAV Shares", "Works", AccentGreen)
                    MatrixRow("Files, Hidden, ZIP/TAR, Vault, Sync", "No Shizuku", AccentGreen)
                    MatrixRow("User App Uninstall & Split-APK Install", "No Shizuku", AccentGreen)
                    MatrixRow("Silent system-APK uninstall / global Android/data*", "OS Locked", AccentAmber)
                    Text(
                        "*Android 11–15+ strictly blocks non-system apps from touching system APKs or all Android/data subfolders at once unless you explicitly opt into optional ADB/Root below.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }
        }

        // Optional collapsed Power Mode (Shizuku / Root — NOT required!)
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth().clickable { showOptionalPower = !showOptionalPower }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Optional Advanced Mode (Not Required)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextSecondary)
                            Text("Only for power users who want system-APK removal or restricted Android/data access.", fontSize = 10.sp, color = TextSecondary)
                        }
                        Icon(if (showOptionalPower) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = TextSecondary)
                    }
                    if (showOptionalPower) {
                        HorizontalDivider(color = BorderSubtle)
                        Text(
                            "Note: Enabling Wireless Debugging may trigger warnings in some banking/UPI apps. Leave this OFF unless you specifically need it.",
                            fontSize = 11.sp,
                            color = AccentAmber
                        )
                        Text("Shizuku status: ${shizukuState.status.name.replace('_', ' ')} • Root (su): ${if (rootDetected) "Detected" else "Not rooted"}", fontSize = 11.sp, color = TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(modifier = Modifier.weight(1f), onClick = { FileUtils.openShizukuApp(context) }) { Text("Shizuku", fontSize = 11.sp) }
                            Button(modifier = Modifier.weight(1f), onClick = { app.shizukuBridge.requestPermissionOrBind() }) { Text("Authorize", fontSize = 11.sp) }
                        }
                    }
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
        border = BorderStroke(1.dp, BorderSubtle)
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
