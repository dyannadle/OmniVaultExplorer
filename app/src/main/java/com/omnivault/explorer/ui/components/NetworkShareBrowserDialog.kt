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
    var formUseTls by remember { mutableStateOf(true) }
    var testingBusy by remember { mutableStateOf(false) }
    var testResultMsg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val loadDir: (NetworkShareConfig, String) -> Unit = { cfg, path ->
        scope.launch {
            isLoading = true
            errorMsg = null
            RemoteShareClient.list(cfg, path, store.sshHostKeyStore)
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
                            activeShare?.let { "${it.name} (${it.protocol.name})" } ?: "SMB / FTP / SFTP / WebDAV",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            activeShare?.let { "${it.host}:${it.port} ${if (it.shareName.isNotBlank()) "/${it.shareName}" else ""}${currentPath}" }
                                ?: if (store.isCredentialEncryptionActive) "Keystore-encrypted credentials • SSH TOFU pinning" else "Browse PC shares, NAS, router & WebDAV",
                            fontSize = 11.sp,
                            color = if (activeShare == null && store.isCredentialEncryptionActive) AccentGreen else TextSecondary,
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
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AccentAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("What is SMB / FTP / SFTP? (Read First)", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentAmber)
                            Text(
                                "This connects to a Windows PC shared folder, Router USB pen drive, or NAS drive — NOT a normal Android TV! To send APKs or videos to your Mi TV, use OmniDrop or LocalSend instead.",
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                            var openDrop by remember { mutableStateOf(false) }
                            var scanningShares by remember { mutableStateOf(false) }
                            var foundHosts by remember { mutableStateOf<List<com.omnivault.explorer.network.DiscoveredServiceHost>>(emptyList()) }
                            val localIp = remember { FileUtils.getLocalIpAddresses().firstOrNull() ?: "127.0.0.1" }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    onClick = { openDrop = true }
                                ) { Text("Open OmniDrop (For TV)", fontSize = 10.sp) }
                                OutlinedButton(
                                    enabled = !scanningShares,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    onClick = {
                                        scanningShares = true
                                        scope.launch {
                                            foundHosts = com.omnivault.explorer.network.LanPowerTools.scanLanForServices(localIp)
                                                .filter { h -> h.openPorts.any { it in listOf(445, 21, 2121, 22, 8022) } }
                                            scanningShares = false
                                            if (foundHosts.isEmpty()) {
                                                Toast.makeText(context, "No PC/Router SMB, FTP, or SFTP servers found on Wi-Fi", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                ) { Text(if (scanningShares) "Scanning..." else "Scan Wi-Fi", fontSize = 10.sp) }
                            }
                            if (foundHosts.isNotEmpty()) {
                                Text("Detected Shares (tap to autofill):", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = AccentGreen)
                                foundHosts.forEach { h ->
                                    TextButton(
                                        contentPadding = PaddingValues(0.dp),
                                        onClick = {
                                            formHost = h.ip
                                            when {
                                                445 in h.openPorts -> { formProtocol = ShareProtocol.SMB; formPort = "445" }
                                                21 in h.openPorts -> { formProtocol = ShareProtocol.FTP; formPort = "21" }
                                                2121 in h.openPorts -> { formProtocol = ShareProtocol.FTP; formPort = "2121" }
                                                8022 in h.openPorts -> { formProtocol = ShareProtocol.SFTP; formPort = "8022" }
                                                else -> { formProtocol = ShareProtocol.SFTP; formPort = "22" }
                                            }
                                            formName = "Host ${h.ip}"
                                            showAddForm = true
                                        }
                                    ) {
                                        Text("• ${h.ip} (${h.services.joinToString(", ")})", fontSize = 11.sp, color = AccentCyan)
                                    }
                                }
                            }
                            if (openDrop) {
                                LanDropDialog(onDismiss = { openDrop = false })
                            }
                        }
                    }
                    CollapsibleGuideCard(
                        title = "Step-by-Step Examples (PC, Router, Phone FTP, WebDAV, Termux)",
                        bullets = listOf(
                            "Windows PC (SMB 445)" to "On PC: Right-click folder → Properties → Sharing → Share. Select SMB, enter PC IP, Port 445, Share Name (e.g. Movies or Users), and Windows login.",
                            "Router USB Drive (SMB 445 / FTP 21)" to "Plug a pen drive into your router USB port and enable SMB or FTP inside http://192.168.0.1.",
                            "Another Phone running OmniVault (FTP 2121)" to "On the other phone: Tools → Network Hub → turn ON 'Built-in Phone FTP Server'. Connect here with FTP, Port 2121, Anonymous checked!",
                            "Nextcloud / ownCloud / NAS (WebDAV 443)" to "Select WEBDAV, host (e.g. cloud.example.com), Port 443, Base Path (e.g. remote.php/webdav), and toggle HTTPS.",
                            "Termux / Linux / Mac (SFTP 22 or 8022)" to "Select SFTP, IP, Port 22 (8022 for Termux), username & password. Host keys are TOFU-pinned with SHA-256!"
                        ),
                        initiallyExpanded = false
                    )
                    CollapsibleGuideCard(
                        title = "Cloud Provider Adapters (Honest Status)",
                        bullets = com.omnivault.explorer.network.clients.CloudProviderRegistry.listAdapters(
                            OmniVaultApp.instance.cloudAccountStore.accounts.value
                                .filterValues { it.isConfigured }
                                .keys
                        ).map { a ->
                            val badge = if (a.status == com.omnivault.explorer.network.clients.CloudAdapterStatus.READY) "✓ READY" else "OAuth Needed"
                            "${a.type.displayName} [$badge]" to a.detail
                        },
                        initiallyExpanded = false,
                        accent = AccentViolet
                    )
                }

                if (uploadLocalFile != null && activeShare != null) {
                    Surface(shape = RoundedCornerShape(10.dp), color = AccentGreen.copy(alpha = 0.14f), border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f))) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Ready to upload: ${uploadLocalFile.name}", fontSize = 11.sp, color = AccentGreen, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Button(onClick = {
                                scope.launch {
                                    isLoading = true
                                    RemoteShareClient.upload(activeShare!!, uploadLocalFile, currentPath, store.sshHostKeyStore)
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

                testResultMsg?.let { (ok, msg) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = (if (ok) AccentGreen else AccentRose).copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, (if (ok) AccentGreen else AccentRose).copy(alpha = 0.55f))
                    ) {
                        Text(msg, fontSize = 11.sp, color = if (ok) AccentGreen else AccentRose, modifier = Modifier.fillMaxWidth().padding(10.dp))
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
                        Text("Connect to PC / Router / NAS / WebDAV", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AccentCyan)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ShareProtocol.entries.forEach { p ->
                                FilterChip(
                                    selected = formProtocol == p,
                                    onClick = {
                                        formProtocol = p
                                        formPort = p.defaultPort.toString()
                                        if (p == ShareProtocol.WEBDAV) formUseTls = true
                                    },
                                    label = { Text(p.name, fontSize = 10.sp) }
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
                        if (formProtocol == ShareProtocol.WEBDAV) {
                            OutlinedTextField(value = formShareName, onValueChange = { formShareName = it }, label = { Text("WebDAV Base Path (e.g. remote.php/webdav)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = formUseTls, onCheckedChange = {
                                    formUseTls = it
                                    if (formPort == "443" && !it) formPort = "80"
                                    else if (formPort == "80" && it) formPort = "443"
                                })
                                Text("Use HTTPS (TLS encrypted)", fontSize = 12.sp, color = TextPrimary)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = formAnon, onCheckedChange = { formAnon = it })
                            Text("Anonymous / Guest login", fontSize = 12.sp, color = TextPrimary)
                        }
                        if (!formAnon) {
                            OutlinedTextField(value = formUser, onValueChange = { formUser = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = formPass, onValueChange = { formPass = it }, label = { Text("Password (Keystore encrypted)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                enabled = !testingBusy && formHost.isNotBlank(),
                                onClick = {
                                    val cfg = NetworkShareConfig(
                                        name = formName.ifBlank { formHost.trim() },
                                        protocol = formProtocol,
                                        host = formHost.trim(),
                                        port = formPort.toIntOrNull() ?: formProtocol.defaultPort,
                                        shareName = formShareName.trim(),
                                        username = formUser.trim(),
                                        password = formPass,
                                        anonymous = formAnon,
                                        useTls = formUseTls
                                    )
                                    testingBusy = true
                                    testResultMsg = null
                                    scope.launch {
                                        val res = RemoteShareClient.testConnection(cfg, store.sshHostKeyStore)
                                        testResultMsg = res.ok to res.message
                                        testingBusy = false
                                    }
                                }
                            ) { Text(if (testingBusy) "Testing..." else "Test", fontSize = 11.sp) }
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
                                        anonymous = formAnon,
                                        useTls = formUseTls
                                    )
                                    store.save(cfg)
                                    showAddForm = false
                                    testResultMsg = null
                                    loadDir(cfg, if (cfg.protocol == ShareProtocol.SMB) "" else "/")
                                }
                            ) { Text("Save & Connect") }
                        }
                        Text(
                            "Tip: Passwords are encrypted with Android Keystore AES-256-GCM. SFTP pins server host keys on first connect to warn against MITM swaps.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                } else if (activeShare == null) {
                    if (shares.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Button(onClick = { showAddForm = true }) { Text("Add SMB / FTP / SFTP / WebDAV") }
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(shares, key = { it.id }) { s ->
                                val isPinned = s.protocol == ShareProtocol.SFTP && store.sshHostKeyStore.hasPin(s.host, s.port)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = BgDeep,
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        testResultMsg = null
                                        loadDir(s, if (s.protocol == ShareProtocol.SMB) s.startPath else s.startPath.ifBlank { "/" })
                                    }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Default.Storage, null, tint = AccentCyan)
                                            Column(Modifier.weight(1f)) {
                                                Text(s.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                                Text(
                                                    "${s.protocol.name} • ${s.host}:${s.port}${if (s.shareName.isNotBlank()) " /${s.shareName}" else ""}" +
                                                        if (isPinned) " • SSH pinned" else "",
                                                    fontSize = 11.sp,
                                                    color = TextSecondary
                                                )
                                            }
                                            IconButton(onClick = { store.delete(s.id) }) {
                                                Icon(Icons.Default.Delete, "Remove", tint = AccentRose, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TextButton(
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                onClick = {
                                                    testingBusy = true
                                                    scope.launch {
                                                        val res = RemoteShareClient.testConnection(s, store.sshHostKeyStore)
                                                        testResultMsg = res.ok to "${s.name}: ${res.message}"
                                                        testingBusy = false
                                                    }
                                                }
                                            ) { Text("Test Connection", fontSize = 10.sp, color = AccentCyan) }
                                            if (isPinned) {
                                                TextButton(
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    onClick = {
                                                        store.sshHostKeyStore.resetPin(s.host, s.port)
                                                        Toast.makeText(context, "SSH pin reset for ${s.host}:${s.port}", Toast.LENGTH_SHORT).show()
                                                    }
                                                ) { Text("Reset SSH Pin", fontSize = 10.sp, color = AccentAmber) }
                                            }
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
                                                    RemoteShareClient.download(activeShare!!, e.fullPath, dst, store.sshHostKeyStore)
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
                                                RemoteShareClient.delete(activeShare!!, e.fullPath, e.isDirectory, store.sshHostKeyStore)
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
                        RemoteShareClient.mkdir(activeShare!!, currentPath, mkdirName, store.sshHostKeyStore)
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
