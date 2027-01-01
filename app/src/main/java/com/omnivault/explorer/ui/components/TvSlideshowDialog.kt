package com.omnivault.explorer.ui.components

import android.graphics.BitmapFactory
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.network.HotspotP2pHelper
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.delay
import java.io.File

/**
 * Photo Slideshow to TV Browser + Router-Free Hotspot P2P Instant Share Dialog.
 */
@Composable
fun TvSlideshowDialog(
    folderPath: String = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).absolutePath,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hotspot by HotspotP2pHelper.state.collectAsState()
    val tvState by TvServerService.state.collectAsState()

    val photos = remember(folderPath) {
        val dir = File(folderPath)
        dir.walkTopDown().maxDepth(2)
            .filter { it.isFile && FileUtils.isImage(it.name) && !it.name.startsWith(".") }
            .sortedByDescending { it.lastModified() }
            .take(60)
            .toList()
    }
    var index by remember { mutableStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var intervalSec by remember { mutableStateOf(5) }
    var pushToTv by remember { mutableStateOf(true) }

    val currentPhoto = photos.getOrNull(index)
    val previewBmp = remember(currentPhoto) {
        currentPhoto?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
    }

    LaunchedEffect(playing, intervalSec, index, pushToTv, tvState.isRunning) {
        if (currentPhoto != null && pushToTv && tvState.isRunning) {
            runCatching {
                TvServerService.pushLocalFileToTvBrowser(context, currentPhoto)
            }
        }
        if (playing && photos.size > 1) {
            delay(intervalSec * 1000L)
            index = (index + 1) % photos.size
        }
    }

    val hotspotQr = remember(hotspot.active, hotspot.ssid, hotspot.passphrase) {
        val payload = hotspot.wifiQrPayload()
        if (payload.isNotBlank()) FileUtils.generateQrBitmap(payload, 240) else null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().background(BgDeep).systemBarsPadding().imePadding().padding(8.dp),
            shape = RoundedCornerShape(20.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))
        ) {
            Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Slideshow, null, tint = AccentCyan)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("TV Slideshow & P2P Hotspot", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                        Text("${photos.size} photos • ${if (tvState.isRunning) "TV Server ON" else "Start TV Server to mirror"}", fontSize = 10.sp, color = TextSecondary)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                }

                Box(Modifier.weight(1f).fillMaxWidth().background(BgDeep, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    if (previewBmp != null) {
                        Image(bitmap = previewBmp.asImageBitmap(), contentDescription = currentPhoto?.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(6.dp))
                    } else {
                        Text("No photos found in $folderPath", color = TextSecondary, fontSize = 12.sp)
                    }
                }

                currentPhoto?.let {
                    Text("${index + 1}/${photos.size} • ${it.name}", fontSize = 11.sp, color = AccentCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = photos.isNotEmpty(), onClick = { index = if (index > 0) index - 1 else photos.lastIndex }) { Icon(Icons.Default.SkipPrevious, "Prev", tint = TextPrimary) }
                    Button(onClick = { playing = !playing }) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (playing) "Pause" else "Play", fontSize = 11.sp)
                    }
                    IconButton(enabled = photos.isNotEmpty(), onClick = { index = (index + 1) % photos.size }) { Icon(Icons.Default.SkipNext, "Next", tint = TextPrimary) }
                }

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(3, 5, 10, 15).forEach { s ->
                        FilterChip(selected = intervalSec == s, onClick = { intervalSec = s }, label = { Text("${s}s", fontSize = 10.sp) })
                    }
                    FilterChip(selected = pushToTv, onClick = { pushToTv = !pushToTv }, label = { Text("Sync TV Browser", fontSize = 10.sp) })
                }

                // Instant Router-Free Hotspot P2P Share
                Surface(shape = RoundedCornerShape(12.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Router-Free P2P Hotspot", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AccentGreen)
                            Text(if (hotspot.active) "SSID: ${hotspot.ssid}\nPass: ${hotspot.passphrase}" else hotspot.status, fontSize = 10.sp, color = TextSecondary)
                            Button(onClick = {
                                if (hotspot.active) HotspotP2pHelper.stop() else HotspotP2pHelper.start(context)
                                Toast.makeText(context, if (hotspot.active) "Stopping hotspot" else "Starting Local-Only Hotspot...", Toast.LENGTH_SHORT).show()
                            }) { Text(if (hotspot.active) "Stop Hotspot" else "Start P2P Hotspot", fontSize = 10.sp) }
                        }
                        hotspotQr?.let { qr ->
                            Image(bitmap = qr.asImageBitmap(), contentDescription = "Join Hotspot QR", modifier = Modifier.size(84.dp))
                        }
                    }
                }
            }
        }
    }
}
