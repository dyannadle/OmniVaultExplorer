package com.omnivault.explorer.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.SharedLinkItem
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.ui.theme.*

@Composable
fun TvShareScreen() {
    val context = LocalContext.current
    val app = OmniVaultApp.instance
    val tvState by TvServerService.state.collectAsState()
    val links by app.linkBridgeStore.items.collectAsState()

    var portText by remember { mutableStateOf(tvState.port.toString()) }
    var pinEnabled by remember { mutableStateOf(tvState.pinEnabled) }
    var pinCode by remember { mutableStateOf(tvState.pinCode.ifBlank { "1234" }) }
    var allowUpload by remember { mutableStateOf(tvState.allowUpload) }
    var linkDraft by remember { mutableStateOf("") }

    val qrBitmap = remember(tvState.url, tvState.isRunning) {
        if (tvState.isRunning && tvState.url.isNotBlank()) {
            FileUtils.generateQrBitmap(tvState.url, 420)
        } else null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("TV Local Host & Link Sync", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(
                    "Open your phone's files on any smart TV, laptop, or tablet on the same Wi-Fi — and push links live both ways.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }

        // Server control card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceCard,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (tvState.isRunning) AccentGreen.copy(alpha = 0.6f) else BorderSubtle
                )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(if (tvState.isRunning) AccentGreen else AccentRose, CircleShape)
                            )
                            Text(
                                if (tvState.isRunning) "TV Server Running" else "TV Server Stopped",
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                fontSize = 16.sp
                            )
                        }
                        Button(
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (tvState.isRunning) AccentRose else AccentBlue,
                                contentColor = Color.White
                            ),
                            onClick = {
                                if (tvState.isRunning) {
                                    TvServerService.stop(context)
                                } else {
                                    val port = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 8080
                                    portText = port.toString()
                                    TvServerService.start(
                                        context = context,
                                        port = port,
                                        pinEnabled = pinEnabled,
                                        pinCode = pinCode.ifBlank { "1234" },
                                        allowUpload = allowUpload
                                    )
                                }
                            }
                        ) {
                            Icon(if (tvState.isRunning) Icons.Default.Stop else Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (tvState.isRunning) "Stop" else "Start Host")
                        }
                    }

                    if (tvState.isRunning) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BgDeep, RoundedCornerShape(14.dp))
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Type this URL into your TV browser:", fontSize = 12.sp, color = TextSecondary)
                            Text(
                                tvState.url,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = AccentCyan
                            )
                            if (tvState.pinEnabled) {
                                Text("PIN Lock: ${tvState.pinCode}", fontSize = 13.sp, color = AccentAmber, fontWeight = FontWeight.SemiBold)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { FileUtils.copyToClipboard(context, "TV URL", tvState.url) }) {
                                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy URL")
                                }
                                OutlinedButton(onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tvState.url)))
                                    } catch (_: Throwable) {
                                    }
                                }) {
                                    Icon(Icons.Default.OpenInBrowser, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Test Locally")
                                }
                            }
                            if (qrBitmap != null) {
                                Spacer(Modifier.height(4.dp))
                                Surface(shape = RoundedCornerShape(12.dp), color = Color.White) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "QR code for TV URL",
                                        modifier = Modifier.size(160.dp).padding(6.dp)
                                    )
                                }
                                Text("Scan with another phone/tablet or open URL on TV", fontSize = 11.sp, color = TextSecondary)
                            }
                            Text(tvState.lastActivity, fontSize = 11.sp, color = AccentGreen)
                        }
                    }

                    tvState.error?.let {
                        Text(it, color = AccentRose, fontSize = 12.sp)
                    }

                    // Server Settings
                    HorizontalDivider(color = BorderSubtle)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                            label = { Text("Port") },
                            singleLine = true,
                            enabled = !tvState.isRunning,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(110.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Allow TV/PC uploads", fontSize = 13.sp, color = TextPrimary)
                                Switch(checked = allowUpload, onCheckedChange = { allowUpload = it }, enabled = !tvState.isRunning)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Require 4-digit PIN", fontSize = 13.sp, color = TextPrimary)
                                Switch(checked = pinEnabled, onCheckedChange = { pinEnabled = it }, enabled = !tvState.isRunning)
                            }
                        }
                    }
                    if (pinEnabled) {
                        OutlinedTextField(
                            value = pinCode,
                            onValueChange = { pinCode = it.filter { ch -> ch.isDigit() }.take(8) },
                            label = { Text("PIN Code") },
                            singleLine = true,
                            enabled = !tvState.isRunning,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Phone -> TV Link & Clipboard Bridge
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Phone ↔ TV Link Bridge", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = AccentCyan)
                        if (links.isNotEmpty()) {
                            TextButton(onClick = { app.linkBridgeStore.clearAll() }) {
                                Text("Clear All", color = AccentRose, fontSize = 12.sp)
                            }
                        }
                    }
                    Text(
                        "Paste a link or share from YouTube/Chrome/WhatsApp directly to OmniVault — it pops up on your TV within 2 seconds.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = linkDraft,
                        onValueChange = { linkDraft = it },
                        placeholder = { Text("https://... or any text/note for your TV") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val clip = FileUtils.readClipboard(context)
                                if (clip != null) {
                                    linkDraft = clip
                                } else {
                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Icon(Icons.Default.ContentPaste, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Paste")
                        }
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val item = app.linkBridgeStore.addItem(linkDraft, "Phone")
                                if (item != null) {
                                    linkDraft = ""
                                    Toast.makeText(context, "Sent to TV!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Send to TV")
                        }
                    }
                }
            }
        }

        if (links.isEmpty()) {
            item {
                Text(
                    "No synced links yet. Send one above or share a link from any app to 'Send to TV (OmniVault)'.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        } else {
            items(links, key = { it.id }) { item ->
                SyncedLinkCard(
                    item = item,
                    onCopy = { FileUtils.copyToClipboard(context, "Link", item.content) },
                    onOpen = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.content)))
                        } catch (_: Throwable) {
                            Toast.makeText(context, "Could not open URL", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDelete = { app.linkBridgeStore.removeItem(item.id) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SyncedLinkCard(
    item: SharedLinkItem,
    onCopy: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceCard, RoundedCornerShape(14.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (item.sender == "TV") Icons.Default.Tv else Icons.Default.PhoneAndroid,
            null,
            tint = if (item.sender == "TV") AccentGreen else AccentCyan,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.content,
                color = TextPrimary,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${if (item.sender == "TV") "From TV" else "From Phone"}  •  ${FileUtils.formatDate(item.timestamp)}",
                fontSize = 11.sp,
                color = TextSecondary
            )
        }
        if (item.isUrl) {
            IconButton(onClick = onOpen, modifier = Modifier.size(34.dp)) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open", tint = AccentCyan, modifier = Modifier.size(18.dp))
            }
        }
        IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.ContentCopy, "Copy", tint = AccentGreen, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.DeleteOutline, "Delete", tint = AccentRose, modifier = Modifier.size(18.dp))
        }
    }
}
