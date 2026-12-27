package com.omnivault.explorer.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PdfViewerDialog(
    file: File,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pageIndex by remember { mutableStateOf(0) }
    var pageCount by remember { mutableStateOf(0) }
    var zoom by remember { mutableStateOf(1f) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(file, pageIndex, zoom) {
        isLoading = true
        errorMsg = null
        val result = withContext(Dispatchers.IO) {
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val total = renderer.pageCount
                        if (total <= 0) return@withContext Triple(0, null, "PDF has no pages.")
                        val safeIdx = pageIndex.coerceIn(0, total - 1)
                        renderer.openPage(safeIdx).use { page ->
                            val scale = (2f * zoom).coerceIn(1.5f, 4f)
                            val w = (page.width * scale).toInt().coerceIn(400, 2600)
                            val h = (page.height * scale).toInt().coerceIn(400, 3600)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            Triple(total, bmp, null)
                        }
                    }
                }
            } catch (t: Throwable) {
                Triple(0, null, t.message ?: "Unable to render PDF (might be password-protected).")
            }
        }
        pageCount = result.first
        bitmap = result.second
        errorMsg = result.third
        isLoading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().background(BgDeep).systemBarsPadding(),
            color = BgDeep
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceCard)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Close", tint = TextPrimary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(file.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (pageCount > 0) "Page ${pageIndex + 1} of $pageCount • ${FileUtils.formatBytes(file.length())}" else FileUtils.formatBytes(file.length()),
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                    IconButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(1f) }) {
                        Icon(Icons.Default.ZoomOut, "Zoom out", tint = AccentCyan)
                    }
                    IconButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(2.5f) }) {
                        Icon(Icons.Default.ZoomIn, "Zoom in", tint = AccentCyan)
                    }
                    IconButton(onClick = { FileUtils.openFileWithSystem(context, file) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open external", tint = TextSecondary)
                    }
                }

                // Page view
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0xFF1E293B))
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        errorMsg != null -> {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, null, tint = AccentRose, modifier = Modifier.size(48.dp))
                                Text(errorMsg!!, color = AccentRose, fontSize = 13.sp)
                                Button(onClick = { FileUtils.openFileWithSystem(context, file) }) {
                                    Text("Open with External PDF App")
                                }
                            }
                        }
                        bitmap != null -> {
                            Image(
                                bitmap = bitmap!!.asImageBitmap(),
                                contentDescription = "PDF Page ${pageIndex + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .padding(12.dp)
                                    .width((360 * zoom).dp)
                            )
                        }
                        isLoading -> CircularProgressIndicator(color = AccentCyan)
                    }
                }

                // Page controls
                if (pageCount > 0) {
                    Surface(color = SurfaceCard, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            if (pageCount > 1) {
                                Slider(
                                    value = pageIndex.toFloat(),
                                    onValueChange = { pageIndex = it.toInt().coerceIn(0, pageCount - 1) },
                                    valueRange = 0f..(pageCount - 1).toFloat(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    enabled = pageIndex > 0,
                                    onClick = { pageIndex-- }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Prev")
                                }
                                Text("${(zoom * 100).toInt()}% • ${pageIndex + 1}/$pageCount", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Button(
                                    enabled = pageIndex < pageCount - 1,
                                    onClick = { pageIndex++ }
                                ) {
                                    Text("Next")
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
