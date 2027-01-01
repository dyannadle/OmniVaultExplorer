package com.omnivault.explorer.ui.components

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.network.clients.*
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

/**
 * Full interactive Cloud Drives Manager (Google Drive v3, Dropbox v2, OneDrive Graph v1.0).
 * Uses user-supplied OAuth Client IDs + RFC 7636 PKCE browser sign-in + Keystore-encrypted tokens.
 */
@Composable
fun CloudAccountsDialog(
    uploadFile: File? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val store = remember { OmniVaultApp.instance.cloudAccountStore }
    val client = remember { CloudStorageClient(store) }
    val accounts by store.accounts.collectAsState()

    val oauthProviders = remember {
        listOf(CloudProviderType.GOOGLE_DRIVE, CloudProviderType.DROPBOX, CloudProviderType.ONEDRIVE)
    }
    var selectedProvider by remember { mutableStateOf(CloudProviderType.GOOGLE_DRIVE) }
    val acct = accounts[selectedProvider] ?: CloudAccountState(selectedProvider)

    var clientIdInput by remember(selectedProvider, acct.clientId) { mutableStateOf(acct.clientId) }
    var redirectInput by remember(selectedProvider, acct.redirectUri) { mutableStateOf(acct.redirectUri) }
    var showSetupGuide by remember { mutableStateOf(false) }
    var browsing by remember { mutableStateOf(false) }
    var folderStack by remember(selectedProvider) { mutableStateOf(listOf("root")) }
    var items by remember(selectedProvider) { mutableStateOf<List<CloudRemoteItem>>(emptyList()) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    val currentFolder = folderStack.lastOrNull() ?: "root"

    fun loadCurrentFolder() {
        busy = true
        statusMsg = null
        scope.launch {
            val res = client.listFolder(selectedProvider, currentFolder)
            busy = false
            res.onSuccess {
                items = it
                browsing = true
            }.onFailure { err ->
                statusMsg = err.message ?: "Failed to load folder"
            }
        }
    }

    LaunchedEffect(selectedProvider, acct.isConnected, currentFolder) {
        if (browsing && acct.isConnected) {
            loadCurrentFolder()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDeep)
                .systemBarsPadding()
                .imePadding()
                .padding(10.dp),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CloudQueue, null, tint = AccentCyan)
                        Text("Cloud Drives (OAuth PKCE)", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrimary)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextPrimary) }
                }

                // Provider Selector Chips
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    oauthProviders.forEach { p ->
                        val pAcct = accounts[p]
                        FilterChip(
                            selected = selectedProvider == p,
                            onClick = { selectedProvider = p; browsing = false; items = emptyList(); statusMsg = null },
                            label = {
                                val badge = when {
                                    pAcct?.isConnected == true -> " ✓"
                                    pAcct?.isConfigured == true -> " •"
                                    else -> ""
                                }
                                Text("${p.displayName}$badge", fontSize = 11.sp)
                            }
                        )
                    }
                }

                if (!browsing || !acct.isConnected) {
                    // OAuth Config & Sign-In Panel
                    Surface(shape = RoundedCornerShape(14.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val statusText = when {
                                acct.isConnected -> "CONNECTED (Keystore-Encrypted Token)"
                                acct.isConfigured -> "CLIENT ID SAVED — READY TO SIGN IN"
                                else -> "REQUIRES YOUR OAUTH CLIENT ID"
                            }
                            val statusColor = when {
                                acct.isConnected -> AccentGreen
                                acct.isConfigured -> AccentCyan
                                else -> AccentAmber
                            }
                            Text(statusText, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = statusColor)

                            OutlinedTextField(
                                value = clientIdInput,
                                onValueChange = { clientIdInput = it },
                                label = { Text(if (selectedProvider == CloudProviderType.DROPBOX) "Dropbox App Key" else "OAuth 2.0 Client ID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = redirectInput,
                                onValueChange = { redirectInput = it },
                                label = { Text("Redirect URI (register this exact value)") },
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(onClick = {
                                        clipboard.setText(AnnotatedString(redirectInput))
                                        Toast.makeText(context, "Copied redirect URI", Toast.LENGTH_SHORT).show()
                                    }) { Icon(Icons.Default.ContentCopy, "Copy", modifier = Modifier.size(18.dp)) }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )

                            TextButton(onClick = { showSetupGuide = !showSetupGuide }) {
                                Text(if (showSetupGuide) "Hide Setup Steps" else "Where do I get a free Client ID / App Key?", fontSize = 11.sp)
                            }
                            if (showSetupGuide) {
                                val guide = when (selectedProvider) {
                                    CloudProviderType.GOOGLE_DRIVE ->
                                        "1. Open console.cloud.google.com → New Project\n2. Enable Google Drive API\n3. OAuth Consent Screen → External (add your email as Test user)\n4. Credentials → Create OAuth Client ID → Android or Desktop/Web\n5. Add redirect URI: omnivault://oauth/callback and paste Client ID above."
                                    CloudProviderType.DROPBOX ->
                                        "1. Open dropbox.com/developers/apps → Create app\n2. Scoped access → Full Dropbox (or App Folder)\n3. Add Redirect URI: omnivault://oauth/callback\n4. Paste the App Key above and enable files.content.write/read scopes."
                                    CloudProviderType.ONEDRIVE ->
                                        "1. Open portal.azure.com → Microsoft Entra ID → App registrations → New\n2. Supported accounts: Personal + Work\n3. Add Mobile/Desktop Redirect URI: omnivault://oauth/callback\n4. Paste Application (client) ID above."
                                    else -> ""
                                }
                                Text(guide, fontSize = 11.sp, color = TextSecondary, fontFamily = FontFamily.Monospace)
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        store.saveClientConfig(selectedProvider, clientIdInput, redirectInput)
                                        Toast.makeText(context, "Saved Client ID for ${selectedProvider.displayName}", Toast.LENGTH_SHORT).show()
                                    }
                                ) { Text("Save ID", fontSize = 12.sp) }

                                Button(
                                    modifier = Modifier.weight(1f),
                                    enabled = clientIdInput.isNotBlank(),
                                    onClick = {
                                        val session = store.beginOAuthSession(selectedProvider, clientIdInput, redirectInput)
                                        val authUrl = CloudOAuthEngine.buildAuthorizationUrl(session)
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)))
                                            statusMsg = "Complete sign-in in your browser — you will return automatically to OmniVault."
                                        }.onFailure {
                                            statusMsg = "Could not open browser: ${it.message}"
                                        }
                                    }
                                ) { Text(if (acct.isConnected) "Re-Sign In" else "Sign In (PKCE)", fontSize = 12.sp) }
                            }

                            if (acct.isConnected) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(modifier = Modifier.weight(1f), onClick = { browsing = true; loadCurrentFolder() }) {
                                        Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Browse Files", fontSize = 12.sp)
                                    }
                                    OutlinedButton(onClick = {
                                        store.disconnect(selectedProvider)
                                        browsing = false
                                        items = emptyList()
                                    }) { Text("Disconnect", color = AccentRose, fontSize = 12.sp) }
                                }
                            }
                        }
                    }

                    Text(
                        "Security: All OAuth tokens are encrypted locally via Android Keystore AES-256-GCM. OmniVault has zero backend servers — your device speaks directly to Google / Dropbox / Microsoft.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                } else {
                    // Remote Browser Mode
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                if (folderStack.size > 1) folderStack = folderStack.dropLast(1)
                                else browsing = false
                            }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary) }
                            Text(
                                if (currentFolder == "root") "${selectedProvider.displayName} / Root" else "Folder",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = AccentCyan
                            )
                        }
                        Row {
                            IconButton(onClick = { showNewFolder = true }) { Icon(Icons.Default.CreateNewFolder, "New folder", tint = AccentAmber) }
                            IconButton(onClick = { loadCurrentFolder() }) { Icon(Icons.Default.Refresh, "Refresh", tint = TextSecondary) }
                        }
                    }

                    uploadFile?.let { f ->
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = client.uploadFile(selectedProvider, currentFolder, f)
                                    busy = false
                                    res.onSuccess {
                                        Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                                        loadCurrentFolder()
                                    }.onFailure { statusMsg = it.message }
                                }
                            }
                        ) { Text("Upload ${f.name} Here") }
                    }

                    if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentCyan)
                    statusMsg?.let { Text(it, color = AccentAmber, fontSize = 11.sp) }

                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(items, key = { it.id + it.name }) { item ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = BgDeep,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (item.isDirectory) {
                                        folderStack = folderStack + item.pathOrId
                                    } else {
                                        val dstDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OmniVault_Cloud").apply { mkdirs() }
                                        val dst = File(dstDir, item.name)
                                        busy = true
                                        scope.launch {
                                            val res = client.downloadFile(selectedProvider, item, dst)
                                            busy = false
                                            res.onSuccess {
                                                Toast.makeText(context, "Downloaded to Download/OmniVault_Cloud/${it.name}", Toast.LENGTH_LONG).show()
                                            }.onFailure { statusMsg = it.message }
                                        }
                                    }
                                }
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(
                                        if (item.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                        null,
                                        tint = if (item.isDirectory) AccentAmber else AccentCyan
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (item.isDirectory) "Folder" else FileUtils.formatBytes(item.sizeBytes),
                                            fontSize = 10.sp,
                                            color = TextSecondary
                                        )
                                    }
                                    IconButton(onClick = {
                                        busy = true
                                        scope.launch {
                                            val res = client.deleteItem(selectedProvider, item)
                                            busy = false
                                            res.onSuccess {
                                                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                                                loadCurrentFolder()
                                            }.onFailure { statusMsg = it.message }
                                        }
                                    }) { Icon(Icons.Default.DeleteOutline, "Delete", tint = AccentRose, modifier = Modifier.size(18.dp)) }
                                }
                            }
                        }
                    }
                }
                statusMsg?.let {
                    if (!browsing) Text(it, color = AccentAmber, fontSize = 11.sp)
                }
            }
        }
    }

    if (showNewFolder) {
        AlertDialog(
            onDismissRequest = { showNewFolder = false },
            containerColor = SurfaceCard,
            title = { Text("New Cloud Folder") },
            text = {
                OutlinedTextField(value = newFolderName, onValueChange = { newFolderName = it }, label = { Text("Folder name") }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newFolderName.trim()
                    if (name.isNotBlank()) {
                        showNewFolder = false
                        newFolderName = ""
                        busy = true
                        scope.launch {
                            val res = client.createFolder(selectedProvider, currentFolder, name)
                            busy = false
                            res.onSuccess { loadCurrentFolder() }.onFailure { statusMsg = it.message }
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolder = false }) { Text("Cancel") } }
        )
    }
}
