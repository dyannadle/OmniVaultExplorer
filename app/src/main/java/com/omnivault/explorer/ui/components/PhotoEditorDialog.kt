package com.omnivault.explorer.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class PhotoFilterPreset(val label: String) {
    ORIGINAL("Original"),
    BW("B&W"),
    SEPIA("Sepia"),
    VIVID("Vivid"),
    COOL("Cool"),
    VINTAGE("Vintage"),
    INVERT("Invert")
}

enum class CropAspect(val label: String, val ratio: Float?) {
    FREE("Full", null),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", 16f / 9f)
}

/**
 * Real offline Photo Editor with live preview:
 * Rotate 90° L/R, Flip H/V, Crop ratio presets, 7 ColorMatrix filters,
 * Brightness/Contrast sliders, and Save-As-Copy (JPEG / PNG / WEBP).
 */
@Composable
fun PhotoEditorDialog(
    imageFile: File,
    onSaved: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var baseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rotationDeg by remember { mutableStateOf(0) }
    var flipH by remember { mutableStateOf(false) }
    var flipV by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(PhotoFilterPreset.ORIGINAL) }
    var crop by remember { mutableStateOf(CropAspect.FREE) }
    var brightness by remember { mutableStateOf(0f) } // -80..80
    var contrast by remember { mutableStateOf(1f) }   // 0.5..1.8
    var outFormat by remember { mutableStateOf("jpg") }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(imageFile) {
        baseBitmap = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
                val b = BitmapFactory.decodeFile(imageFile.absolutePath, opts) ?: return@runCatching null
                if (maxOf(b.width, b.height) > 1600) {
                    val scale = 1600f / maxOf(b.width, b.height)
                    Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true)
                } else b
            }.getOrNull()
        }
    }

    val previewBitmap = remember(baseBitmap, rotationDeg, flipH, flipV, filter, crop, brightness, contrast) {
        val src = baseBitmap ?: return@remember null
        renderEditedBitmap(src, rotationDeg, flipH, flipV, filter, crop, brightness, contrast)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().background(BgDeep).systemBarsPadding().imePadding().padding(8.dp),
            shape = RoundedCornerShape(20.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoFixHigh, null, tint = AccentCyan)
                    Spacer(Modifier.width(8.dp))
                    Text("Photo Editor • ${imageFile.name}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                    Button(
                        enabled = previewBitmap != null && !saving,
                        onClick = {
                            val bmp = previewBitmap ?: return@Button
                            saving = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val outFile = File(imageFile.parentFile, "${imageFile.nameWithoutExtension}_edited_${System.currentTimeMillis() % 10000}.$outFormat")
                                        val comp = when (outFormat) {
                                            "png" -> Bitmap.CompressFormat.PNG
                                            "webp" -> if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                                            else -> Bitmap.CompressFormat.JPEG
                                        }
                                        FileOutputStream(outFile).use { bmp.compress(comp, 92, it) }
                                        outFile
                                    }
                                }
                                saving = false
                                res.onSuccess {
                                    Toast.makeText(context, "Saved copy: ${it.name}", Toast.LENGTH_LONG).show()
                                    onSaved(it)
                                    onDismiss()
                                }.onFailure { Toast.makeText(context, "Save failed: ${it.message}", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    ) { Text(if (saving) "..." else "Save Copy", fontSize = 11.sp) }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                }

                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().background(BgDeep, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Edited preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(8.dp)
                        )
                    } else {
                        CircularProgressIndicator(color = AccentCyan)
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        OutlinedButton(onClick = { rotationDeg = (rotationDeg - 90) % 360 }) { Icon(Icons.AutoMirrored.Filled.RotateLeft, "Rotate Left", modifier = Modifier.size(16.dp)) }
                        OutlinedButton(onClick = { rotationDeg = (rotationDeg + 90) % 360 }) { Icon(Icons.AutoMirrored.Filled.RotateRight, "Rotate Right", modifier = Modifier.size(16.dp)) }
                        OutlinedButton(onClick = { flipH = !flipH }) { Text("Flip H", fontSize = 10.sp) }
                        OutlinedButton(onClick = { flipV = !flipV }) { Text("Flip V", fontSize = 10.sp) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PhotoFilterPreset.entries.forEach { p ->
                            FilterChip(selected = filter == p, onClick = { filter = p }, label = { Text(p.label, fontSize = 10.sp) })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CropAspect.entries.forEach { c ->
                            FilterChip(selected = crop == c, onClick = { crop = c }, label = { Text(c.label, fontSize = 10.sp) })
                        }
                        Spacer(Modifier.width(8.dp))
                        listOf("jpg", "png", "webp").forEach { fmt ->
                            FilterChip(selected = outFormat == fmt, onClick = { outFormat = fmt }, label = { Text(fmt.uppercase(), fontSize = 10.sp) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Bright", fontSize = 10.sp, color = TextSecondary, modifier = Modifier.width(46.dp))
                        Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -80f..80f, modifier = Modifier.weight(1f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Contrast", fontSize = 10.sp, color = TextSecondary, modifier = Modifier.width(46.dp))
                        Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.5f..1.8f, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun renderEditedBitmap(
    src: Bitmap,
    rotDeg: Int,
    flipH: Boolean,
    flipV: Boolean,
    filter: PhotoFilterPreset,
    crop: CropAspect,
    brightness: Float,
    contrast: Float
): Bitmap {
    val matrix = Matrix().apply {
        postRotate(rotDeg.toFloat())
        postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
    }
    val transformed = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)

    val cropped = crop.ratio?.let { targetRatio ->
        val curRatio = transformed.width.toFloat() / transformed.height.toFloat()
        val (cw, ch) = if (curRatio > targetRatio) {
            (transformed.height * targetRatio).toInt() to transformed.height
        } else {
            transformed.width to (transformed.width / targetRatio).toInt()
        }
        val x = ((transformed.width - cw) / 2).coerceAtLeast(0)
        val y = ((transformed.height - ch) / 2).coerceAtLeast(0)
        Bitmap.createBitmap(transformed, x, y, cw.coerceAtLeast(1), ch.coerceAtLeast(1))
    } ?: transformed

    val out = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val cm = ColorMatrix()
    when (filter) {
        PhotoFilterPreset.ORIGINAL -> {}
        PhotoFilterPreset.BW -> cm.setSaturation(0f)
        PhotoFilterPreset.SEPIA -> cm.set(
            floatArrayOf(
                0.393f, 0.769f, 0.189f, 0f, 0f,
                0.349f, 0.686f, 0.168f, 0f, 0f,
                0.272f, 0.534f, 0.131f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        PhotoFilterPreset.VIVID -> cm.setSaturation(1.65f)
        PhotoFilterPreset.COOL -> cm.set(
            floatArrayOf(
                0.9f, 0f, 0f, 0f, 0f,
                0f, 1.0f, 0f, 0f, 0f,
                0f, 0f, 1.25f, 0f, 12f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        PhotoFilterPreset.VINTAGE -> cm.set(
            floatArrayOf(
                0.9f, 0.2f, 0.1f, 0f, 15f,
                0.1f, 0.85f, 0.1f, 0f, 10f,
                0.05f, 0.1f, 0.7f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        PhotoFilterPreset.INVERT -> cm.set(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }
    val offset = (-0.5f * contrast + 0.5f) * 255f + brightness
    val bc = ColorMatrix(
        floatArrayOf(
            contrast, 0f, 0f, 0f, offset,
            0f, contrast, 0f, 0f, offset,
            0f, 0f, contrast, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.postConcat(bc)
    val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
    canvas.drawBitmap(cropped, 0f, 0f, paint)
    return out
}
