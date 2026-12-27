package com.omnivault.explorer.ui.components

import android.os.Environment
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.network.clients.NetworkShareConfig
import com.omnivault.explorer.network.clients.RemoteShareClient
import com.omnivault.explorer.network.clients.RemoteShareEntry
import com.omnivault.explorer.network.clients.ShareProtocol
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun NetworkShareBrowserDialog(
    initialHost: String = "",
    uploadLocalFile: File? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val store = OmniVaultApp.instance.networkSharesStore
    val shares by store.shares.collectAsState()
    val scope = rememberCoroutineScope()

    var activeShare by remember { mutableStateOf<NetworkShareConfig?>(null) }
    var currentPath by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<RemoteShareEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showAddForm by remember { mutableStateOf(initialHost.isNotBlank() || shares.isEmpty()) }
    var showMkdirDialog by remember { mutableStateOf(false) }
    var mkdirName by remember { mutableStateOf("") }

    var formName by remember { mutableStateOf(if (initialHost.isNotBlank()) "Share $initialHost" else "") }
    var formProtocol by remember { mutableStateOf(ShareProtocol.SMB) }
    var formHost by remember { mutableStateOf(initialHost) }
    var formPort by remember { mutableStateOf(ShareProtocol.SMB.defaultPort.toString()) }
    var formShareName by remember { mutableStateOf("") }
    var formUser by remember { mutableStateOf("") }
    var formPass by remember { mutableStateOf("") }
    var formAnon by remember { mutableStateOf(true) }

    val loadDir: (NetworkShareConfig, String) -> Unit = { cfg, path ->
        scope.launch {
            isLoading = true
            errorMsg = null
            RemoteShareClient.list(cfg, path)
                .onSuccess {
                    activeShare = cfg
                    currentPath = path
                    entries = it
                }
                .onFailure {
                    errorMsg = it.message ?: "Connection failed"
                }
            isLoading = false
        }
    }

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
            Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (activeShare != null) {
                        IconButton(onClick = {
                            if (currentPath.isBlank() || currentPath == "/" || currentPath == "\\") {
                                activeShare = null
                                entries = emptyList()
                            } else {
                                val sep = if (activeShare!!.protocol == ShareProtocol.SMB) '\\' else '/'
                                val parent = currentPath.trimEnd(sep).substringBeforeLast(sep, "")
                                loadDir(activeShare!!, if (activeShare!!.protocol == ShareProtocol.SMB) parent else parent.ifBlank { "/" })
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = AccentCyan)
                        }
                    } else {
                        Icon(Icons.Default.Lan, null, tint = AccentCyan, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            activeShare?.let { "${it.name} (${it.protocol.name})" } ?: "SMB / FTP / SFTP Shares",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            activeShare?.let { "${it.host}:${it.port} ${if (it.shareName.isNotBlank()) "/${it.shareName}" else ""}${currentPath}" }
                                ?: "Browse PC shares, routers, and NAS drives",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (activeShare == null) {
                        IconButton(onClick = { showAddForm = !showAddForm }) {
                            Icon(if (showAddForm) Icons.Default.Storage else Icons.Default.Add, "Add share", tint = AccentCyan)
                        }
                    } else {
                        IconButton(onClick = { showMkdirDialog = true }) {
                            Icon(Icons.Default.CreateNewFolder, "New folder", tint = AccentAmber)
                        }
                        IconButton(onClick = { loadDir(activeShare!!, currentPath) }) {
                            Icon(Icons.Default.Refresh, "Refresh", tint = AccentCyan)
                        }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                }

                if (activeShare == null) {
                    CollapsibleGuideCard(
                        title = "How to Connect PC / Router / NAS",
                        bullets = listOf(
                            "Windows PC (SMB Port 445)" to "Right-click folder → Properties → Sharing → Share. Enter PC's LAN IP (ipconfig), Share Name (e.g. Users or Movies), and Windows username/password.",
                            "Router USB Drive (SMB / FTP)" to "Plug a pen drive into your router USB port, enable SMB/FTP in router admin (192.168.0.1), and connect with port 445 (SMB) or 21 (FTP).",
                            "Linux / Mac / Termux (SFTP Port 22)" to "Enable SSH/sshd, select SFTP, enter IP, port 22 (or 8022 for Termux), username & password."
                        ),
                        initiallyExpanded = false
                    )
                }

                if (uploadLocalFile != null && activeShare != null) {
                    Surface(shape = RoundedCornerShape(10.dp), color = AccentGreen.copy(alpha = 0.14f), border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f))) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Ready to upload: ${uploadLocalFile.name}", fontSize = 11.sp, color = AccentGreen, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Button(onClick = {
                                scope.launch {
                                    isLoading = true
                                    RemoteShareClient.upload(activeShare!!, uploadLocalFile, currentPath)
                                        .onSuccess {
                                            Toast.makeText(context, "Uploaded ${uploadLocalFile.name}!", Toast.LENGTH_SHORT).show()
                                            loadDir(activeShare!!, currentPath)
                                        }
                                        .onFailure { errorMsg = it.message ?: "Upload failed" }
                                    isLoading = false
                                }
                            }) { Text("Upload Here", fontSize = 11.sp) }
                        }
                    }
                }

                errorMsg?.let { err ->
                    Surface(shape = RoundedCornerShape(10.dp), color = AccentRose.copy(alpha = 0.14f), border = BorderStroke(1.dp, AccentRose.copy(alpha = 0.5f))) {
                        Text(err, fontSize = 11.sp, color = AccentRose, modifier = Modifier.fillMaxWidth().padding(10.dp))
                    }
                }

                if (activeShare == null && showAddForm) {
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Connect to PC / Router / NAS", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AccentCyan)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ShareProtocol.entries.forEach { p ->
                                FilterChip(
                                    selected = formProtocol == p,
                                    onClick = {
                                        formProtocol = p
                                        formPort = p.defaultPort.toString()
                                    },
                                    label = { Text(p.name, fontSize = 11.sp) }
                                )
                            }
                        }
                        OutlinedTextField(value = formName, onValueChange = { formName = it }, label = { Text("Display name (e.g. Home PC)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = formHost, onValueChange = { formHost = it }, label = { Text("IP / Hostname") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = formPort, onValueChange = { formPort = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true, modifier = Modifier.width(92.dp))
                        }
                        if (formProtocol == ShareProtocol.SMB) {
                            OutlinedTextField(value = formShareName, onValueChange = { formShareName = it }, label = { Text("SMB Share Name (e.g. Movies, Users, Public)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = formAnon, onCheckedChange = { formAnon = it })
                            Text("Anonymous / Guest login", fontSize = 12.sp, color = TextPrimary)
                        }
                        if (!formAnon) {
                            OutlinedTextField(value = formUser, onValueChange = { formUser = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = formPass, onValueChange = { formPass = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (formHost.isBlank()) {
                                        errorMsg = "Enter a host IP address"
                                        return@Button
                                    }
                                    val cfg = NetworkShareConfig(
                                        name = formName.ifBlank { formHost.trim() },
                                        protocol = formProtocol,
                                        host = formHost.trim(),
                                        port = formPort.toIntOrNull() ?: formProtocol.defaultPort,
                                        shareName = formShareName.trim(),
                                        username = formUser.trim(),
                                        password = formPass,
                                        anonymous = formAnon
                                    )
                                    store.save(cfg)
                                    showAddForm = false
                                    loadDir(cfg, if (cfg.protocol == ShareProtocol.SMB) "" else "/")
                                }
                            ) { Text("Save & Connect") }
                        }
                        Text(
                            "Tip: For Windows PC, enable File Sharing and use share name like Users or Public. For routers/NAS with USB drives, check the router's SMB/FTP page.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                } else if (activeShare == null) {
                    if (shares.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Button(onClick = { showAddForm = true }) { Text("Add SMB / FTP / SFTP Share") }
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(shares, key = { it.id }) { s ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = BgDeep,
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        loadDir(s, if (s.protocol == ShareProtocol.SMB) s.startPath else s.startPath.ifBlank { "/" })
                                    }
                                ) {
                                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Default.Storage, null, tint = AccentCyan)
                                        Column(Modifier.weight(1f)) {
                                            Text(s.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                            Text("${s.protocol.name} • ${s.host}:${s.port}${if (s.shareName.isNotBlank()) " /${s.shareName}" else ""}", fontSize = 11.sp, color = TextSecondary)
                                        }
                                        IconButton(onClick = { store.delete(s.id) }) {
                                            Icon(Icons.Default.Delete, "Remove", tint = AccentRose, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (isLoading) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentCyan)
                    }
                } else {
                    val downloadDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OmniVault_Remote")
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(entries, key = { it.fullPath }) { e ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgDeep,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.fillMaxWidth().clickable(enabled = e.isDirectory) {
                                    loadDir(activeShare!!, e.fullPath)
                                }
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        if (e.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                        null,
                                        tint = if (e.isDirectory) AccentAmber else AccentCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(e.name, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(if (e.isDirectory) "Folder" else FileUtils.formatBytes(e.size), fontSize = 10.sp, color = TextSecondary)
                                    }
                                    if (!e.isDirectory) {
                                        IconButton(
                                            modifier = Modifier.size(30.dp),
                                            onClick = {
                                                scope.launch {
                                                    val dst = File(downloadDir, e.name)
                                                    Toast.makeText(context, "Downloading ${e.name}...", Toast.LENGTH_SHORT).show()
                                                    RemoteShareClient.download(activeShare!!, e.fullPath, dst)
                                                        .onSuccess {
                                                            Toast.makeText(context, "Saved to Download/OmniVault_Remote/${it.name}", Toast.LENGTH_LONG).show()
                                                        }
                                                        .onFailure {
                                                            errorMsg = it.message ?: "Download failed"
                                                        }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Default.Download, "Download", tint = AccentGreen, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    IconButton(
                                        modifier = Modifier.size(30.dp),
                                        onClick = {
                                            scope.launch {
                                                RemoteShareClient.delete(activeShare!!, e.fullPath, e.isDirectory)
                                                    .onSuccess { loadDir(activeShare!!, currentPath) }
                                                    .onFailure { errorMsg = it.message ?: "Delete failed" }
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Delete, "Delete", tint = AccentRose, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMkdirDialog && activeShare != null) {
        AlertDialog(
            onDismissRequest = { showMkdirDialog = false },
            containerColor = SurfaceCard,
            title = { Text("New Remote Folder") },
            text = {
                OutlinedTextField(value = mkdirName, onValueChange = { mkdirName = it }, label = { Text("Folder name") }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        RemoteShareClient.mkdir(activeShare!!, currentPath, mkdirName)
                            .onSuccess {
                                mkdirName = ""
                                showMkdirDialog = false
                                loadDir(activeShare!!, currentPath)
                            }
                            .onFailure { errorMsg = it.message ?: "mkdir failed" }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showMkdirDialog = false }) { Text("Cancel") } }
        )
    }
}
