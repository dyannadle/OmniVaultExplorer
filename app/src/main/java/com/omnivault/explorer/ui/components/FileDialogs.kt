package com.omnivault.explorer.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.*
import com.omnivault.explorer.tools.ArchiveManager
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

@Composable
fun TextEditorDialog(
    file: File,
    titleOverride: String? = null,
    onSaveOverride: (suspend (File) -> Boolean)? = null,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    var content by remember { mutableStateOf("Loading...") }
    var loaded by remember { mutableStateOf(false) }
    var truncated by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            try {
                val max = 128 * 1024L
                truncated = file.length() > max
                val bytes = if (truncated) {
                    RandomAccessFile(file, "r").use { raf ->
                        val b = ByteArray(max.toInt())
                        val n = raf.read(b)
                        if (n > 0) b.copyOf(n) else ByteArray(0)
                    }
                } else {
                    file.readBytes()
                }
                content = bytes.toString(Charsets.UTF_8)
                loaded = true
            } catch (t: Throwable) {
                content = "Error reading file: ${t.message}"
                loaded = true
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            color = SurfaceCard
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(titleOverride ?: file.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = AccentCyan)
                Text(
                    if (truncated) "Showing first 128 KB (read-only preview)" else "${FileUtils.formatBytes(file.length())} • ${content.lines().size} lines",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = content,
                    onValueChange = { if (!truncated) content = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    readOnly = truncated || !loaded,
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = TextPrimary
                    )
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                    if (!truncated && loaded) {
                        Spacer(Modifier.width(8.dp))
                        Button(
                            enabled = !saving,
                            onClick = {
                                saving = true
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        try {
                                            file.writeText(content)
                                        } catch (_: Throwable) {
                                        }
                                    }
                                    if (onSaveOverride != null) {
                                        onSaveOverride(file)
                                    }
                                    saving = false
                                    onSaved()
                                    onDismiss()
                                }
                            }
                        ) {
                            Text(if (saving) "Saving..." else "Save")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HexViewerDialog(file: File, titleOverride: String? = null, onDismiss: () -> Unit) {
    var hexDump by remember { mutableStateOf("Reading bytes...") }
    LaunchedEffect(file.absolutePath) {
        hexDump = withContext(Dispatchers.IO) {
            try {
                val max = 4096
                val bytes = RandomAccessFile(file, "r").use { raf ->
                    val len = minOf(max.toLong(), raf.length()).toInt()
                    val buf = ByteArray(len)
                    val n = raf.read(buf)
                    if (n > 0) buf.copyOf(n) else ByteArray(0)
                }
                buildString {
                    var offset = 0
                    while (offset < bytes.size) {
                        append("%06X  ".format(offset))
                        val end = minOf(offset + 8, bytes.size)
                        for (i in offset until offset + 8) {
                            if (i < end) append("%02X ".format(bytes[i])) else append("   ")
                        }
                        append(" ")
                        for (i in offset until end) {
                            val c = bytes[i].toInt() and 0xFF
                            append(if (c in 32..126) c.toChar() else '.')
                        }
                        append('\n')
                        offset += 8
                    }
                    if (file.length() > max) append("\n... (truncated to first 4 KB)")
                }
            } catch (t: Throwable) {
                "Error: ${t.message}"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Hex Viewer — ${titleOverride ?: file.name}", fontSize = 16.sp, color = AccentCyan) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .background(BgDeep, RoundedCornerShape(10.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp)
            ) {
                Text(
                    hexDump,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = TextPrimary
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun ImagePreviewDialog(file: File, titleOverride: String? = null, onDismiss: () -> Unit) {
    val bmp = remember(file.absolutePath) {
        try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            color = BgDeep
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        titleOverride ?: file.name,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = file.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Text("Could not decode image", color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
fun VideoPlayerDialog(
    file: File? = null,
    urlOverride: String? = null,
    titleOverride: String? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableStateOf(0) }
    var durationMs by remember { mutableStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var speed by remember { mutableStateOf(1f) }
    var showCastPicker by remember { mutableStateOf(false) }
    var prepared by remember { mutableStateOf(false) }

    val displayTitle = titleOverride ?: file?.name ?: urlOverride ?: "Video"
    val subtitleCues = remember(file) {
        if (file == null) emptyList()
        else {
            val subFile = com.omnivault.explorer.media.SubtitleParser.findCompanionSubtitle(file)
            if (subFile != null && subFile.isFile) {
                runCatching {
                    com.omnivault.explorer.media.SubtitleParser.parse(subFile.readText())
                }.getOrDefault(emptyList())
            } else emptyList()
        }
    }
    var subtitlesEnabled by remember { mutableStateOf(true) }
    val activeCue = remember(positionMs, subtitleCues, subtitlesEnabled) {
        if (subtitlesEnabled && subtitleCues.isNotEmpty()) {
            com.omnivault.explorer.media.SubtitleParser.findCueAt(subtitleCues, positionMs.toLong())
        } else null
    }

    LaunchedEffect(isPlaying, prepared) {
        while (prepared) {
            runCatching {
                videoViewRef?.let { vv ->
                    positionMs = vv.currentPosition
                    if (durationMs <= 0 && vv.duration > 0) durationMs = vv.duration
                    isPlaying = vv.isPlaying
                }
            }
            kotlinx.coroutines.delay(300)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            mediaPlayerRef = null
            videoViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            shape = RoundedCornerShape(20.dp),
            color = BgDeep
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        displayTitle,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (subtitleCues.isNotEmpty()) {
                        IconButton(onClick = { subtitlesEnabled = !subtitlesEnabled }) {
                            Icon(
                                Icons.Default.ClosedCaption,
                                "Toggle subtitles",
                                tint = if (subtitlesEnabled) AccentCyan else TextSecondary
                            )
                        }
                    }
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        IconButton(onClick = {
                            val act = context as? android.app.Activity
                            if (act != null) {
                                runCatching {
                                    val params = android.app.PictureInPictureParams.Builder()
                                        .setAspectRatio(android.util.Rational(16, 9))
                                        .build()
                                    act.enterPictureInPictureMode(params)
                                }.onFailure {
                                    android.widget.Toast.makeText(context, "PiP unavailable: ${it.message}", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        }) {
                            Icon(Icons.Default.PictureInPictureAlt, "Picture-in-Picture", tint = AccentViolet)
                        }
                    }
                    IconButton(onClick = {
                        runCatching { videoViewRef?.pause() }
                        isPlaying = false
                        showCastPicker = true
                    }) {
                        Icon(Icons.Default.Cast, "Cast to TV", tint = AccentGreen)
                    }
                    if (file != null) {
                        IconButton(onClick = { FileUtils.openExternalVideoPlayer(context, file) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, "External Player", tint = AccentAmber)
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(androidx.compose.ui.graphics.Color.Black, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (errorMessage != null) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, null, tint = AccentAmber, modifier = Modifier.size(44.dp))
                            Text(errorMessage!!, color = TextPrimary, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (file != null) {
                                    Button(onClick = { FileUtils.openExternalVideoPlayer(context, file) }) {
                                        Text("Open in VLC / MX Player")
                                    }
                                }
                                OutlinedButton(onClick = { showCastPicker = true }) {
                                    Icon(Icons.Default.Cast, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play on TV")
                                }
                            }
                        }
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    videoViewRef = this
                                    val targetUri = when {
                                        !urlOverride.isNullOrBlank() -> Uri.parse(urlOverride)
                                        file != null -> FileUtils.getSafeUriForFile(ctx, file)
                                        else -> null
                                    }
                                    if (targetUri == null) {
                                        errorMessage = "Missing video source."
                                        return@apply
                                    }
                                    setOnPreparedListener { mp ->
                                        mediaPlayerRef = mp
                                        mp.isLooping = false
                                        durationMs = runCatching { mp.duration }.getOrDefault(0)
                                        prepared = true
                                        isPlaying = true
                                        runCatching { start() }
                                    }
                                    setOnCompletionListener { isPlaying = false }
                                    setOnErrorListener { _, what, extra ->
                                        prepared = false
                                        isPlaying = false
                                        errorMessage = "This video codec/format couldn't be played by the built-in player (err $what/$extra). Try VLC/MX Player or Cast directly to your Smart TV."
                                        true
                                    }
                                    try {
                                        setVideoURI(targetUri)
                                    } catch (t: Throwable) {
                                        errorMessage = "Could not open video: ${t.message}"
                                    }
                                }
                            }
                        )
                        if (!prepared && errorMessage == null) {
                            CircularProgressIndicator(color = AccentCyan)
                        }
                        activeCue?.let { cue ->
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    cue.text,
                                    color = androidx.compose.ui.graphics.Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Custom crash-safe transport controls
                if (errorMessage == null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceCard, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        if (durationMs > 0) {
                            Slider(
                                value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                                onValueChange = { pos ->
                                    positionMs = pos.toInt()
                                    runCatching { videoViewRef?.seekTo(positionMs) }
                                },
                                valueRange = 0f..durationMs.toFloat(),
                                modifier = Modifier.height(22.dp)
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(FileUtils.formatDuration(positionMs / 1000), fontSize = 10.sp, color = TextSecondary)
                                Text(FileUtils.formatDuration(durationMs / 1000), fontSize = 10.sp, color = TextSecondary)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = {
                                val next = when {
                                    speed < 1f -> 1f
                                    speed == 1f -> 1.25f
                                    speed == 1.25f -> 1.5f
                                    speed == 1.5f -> 2f
                                    else -> 0.75f
                                }
                                speed = next
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                                    runCatching {
                                        mediaPlayerRef?.playbackParams = mediaPlayerRef!!.playbackParams.setSpeed(next)
                                    }
                                }
                            }) {
                                Text("${speed}x", color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            IconButton(onClick = {
                                val target = (positionMs - 10_000).coerceAtLeast(0)
                                positionMs = target
                                runCatching { videoViewRef?.seekTo(target) }
                            }) {
                                Icon(Icons.Default.Replay10, "Back 10s", tint = TextPrimary)
                            }
                            FilledIconButton(
                                onClick = {
                                    runCatching {
                                        videoViewRef?.let { vv ->
                                            if (vv.isPlaying) { vv.pause(); isPlaying = false }
                                            else { vv.start(); isPlaying = true }
                                        }
                                    }
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = AccentCyan, contentColor = BgDeep)
                            ) {
                                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause")
                            }
                            IconButton(onClick = {
                                val target = if (durationMs > 0) (positionMs + 10_000).coerceAtMost(durationMs) else positionMs + 10_000
                                positionMs = target
                                runCatching { videoViewRef?.seekTo(target) }
                            }) {
                                Icon(Icons.Default.Forward10, "Forward 10s", tint = TextPrimary)
                            }
                            IconButton(onClick = {
                                runCatching { videoViewRef?.pause() }
                                isPlaying = false
                                showCastPicker = true
                            }) {
                                Icon(Icons.Default.Tv, "Cast to TV", tint = AccentGreen)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCastPicker) {
        CastToDeviceDialog(
            file = file,
            urlOverride = urlOverride,
            titleOverride = displayTitle,
            onDismiss = { showCastPicker = false }
        )
    }
}

@Composable
fun AudioPlayerDialog(
    file: File? = null,
    urlOverride: String? = null,
    titleOverride: String? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var player by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableStateOf(0) }
    var durationMs by remember { mutableStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showCastPicker by remember { mutableStateOf(false) }
    val displayTitle = titleOverride ?: file?.name ?: "Audio"

    DisposableEffect(file?.absolutePath, urlOverride) {
        val mp = android.media.MediaPlayer()
        player = mp
        try {
            if (!urlOverride.isNullOrBlank()) {
                mp.setDataSource(urlOverride)
            } else if (file != null) {
                mp.setDataSource(context, FileUtils.getSafeUriForFile(context, file))
            }
            mp.setOnPreparedListener {
                durationMs = it.duration
                it.start()
                isPlaying = true
            }
            mp.setOnCompletionListener { isPlaying = false }
            mp.setOnErrorListener { _, _, _ ->
                errorMsg = "Could not decode this audio format."
                isPlaying = false
                true
            }
            mp.prepareAsync()
        } catch (t: Throwable) {
            errorMsg = t.message ?: "Audio playback error"
        }
        onDispose {
            runCatching { mp.stop() }
            runCatching { mp.release() }
            player = null
        }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            runCatching { positionMs = player?.currentPosition ?: 0 }
            kotlinx.coroutines.delay(500)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(displayTitle, color = AccentCyan, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = { showCastPicker = true }) {
                    Icon(Icons.Default.Cast, "Cast to TV", tint = AccentGreen)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(AccentViolet.copy(alpha = 0.16f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.MusicNote, null, tint = AccentViolet, modifier = Modifier.size(38.dp))
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, color = AccentRose, fontSize = 12.sp)
                } else {
                    if (durationMs > 0) {
                        Slider(
                            value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                            onValueChange = {
                                positionMs = it.toInt()
                                runCatching { player?.seekTo(positionMs) }
                            },
                            valueRange = 0f..durationMs.toFloat()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(FileUtils.formatDuration(positionMs / 1000), fontSize = 11.sp, color = TextSecondary)
                            Text(FileUtils.formatDuration(durationMs / 1000), fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            val t = (positionMs - 10_000).coerceAtLeast(0)
                            positionMs = t
                            runCatching { player?.seekTo(t) }
                        }) { Icon(Icons.Default.Replay10, "Back 10s", tint = TextPrimary) }
                        FilledIconButton(
                            onClick = {
                                runCatching {
                                    player?.let { mp ->
                                        if (mp.isPlaying) { mp.pause(); isPlaying = false }
                                        else { mp.start(); isPlaying = true }
                                    }
                                }
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = AccentCyan, contentColor = BgDeep)
                        ) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause") }
                        IconButton(onClick = {
                            val t = if (durationMs > 0) (positionMs + 10_000).coerceAtMost(durationMs) else positionMs + 10_000
                            positionMs = t
                            runCatching { player?.seekTo(t) }
                        }) { Icon(Icons.Default.Forward10, "Forward 10s", tint = TextPrimary) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )

    if (showCastPicker) {
        CastToDeviceDialog(
            file = file,
            urlOverride = urlOverride,
            titleOverride = displayTitle,
            onDismiss = { showCastPicker = false }
        )
    }
}

@Composable
fun ChecksumsDialog(entry: FileEntry, localFileOverride: File? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var md5 by remember { mutableStateOf("Calculating...") }
    var sha1 by remember { mutableStateOf("Calculating...") }
    var sha256 by remember { mutableStateOf("Calculating...") }
    var expected by remember { mutableStateOf("") }

    LaunchedEffect(entry.path, localFileOverride?.absolutePath) {
        val f = localFileOverride ?: File(entry.path)
        withContext(Dispatchers.IO) {
            try {
                md5 = FileUtils.computeDigest(f, "MD5")
                sha1 = FileUtils.computeDigest(f, "SHA-1")
                sha256 = FileUtils.computeDigest(f, "SHA-256")
            } catch (t: Throwable) {
                md5 = "Error: ${t.message}"
                sha1 = "—"
                sha256 = "—"
            }
        }
    }

    val cleanExp = expected.trim().lowercase()
    val matchKind = when {
        cleanExp.isEmpty() -> null
        cleanExp == md5.lowercase() -> "MD5 MATCH ✓"
        cleanExp == sha1.lowercase() -> "SHA-1 MATCH ✓"
        cleanExp == sha256.lowercase() -> "SHA-256 MATCH ✓"
        else -> "MISMATCH ✕"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Details & Checksums", color = AccentCyan, fontSize = 17.sp) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(entry.name, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("Path: ${entry.path}", fontSize = 11.sp, color = TextSecondary)
                Text(
                    "Size: ${FileUtils.formatBytes(entry.size)}  •  ${FileUtils.formatDate(entry.lastModified)}",
                    fontSize = 12.sp, color = TextSecondary
                )
                HorizontalDivider(color = BorderSubtle)
                HashRow("MD5", md5) { FileUtils.copyToClipboard(context, "MD5", md5) }
                HashRow("SHA-1", sha1) { FileUtils.copyToClipboard(context, "SHA-1", sha1) }
                HashRow("SHA-256", sha256) { FileUtils.copyToClipboard(context, "SHA-256", sha256) }
                HorizontalDivider(color = BorderSubtle)
                OutlinedTextField(
                    value = expected,
                    onValueChange = { expected = it },
                    label = { Text("Paste expected hash to verify", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (matchKind != null) {
                    Text(
                        matchKind,
                        color = if (matchKind.contains("MATCH")) AccentGreen else AccentRose,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun HashRow(label: String, value: String, onCopy: () -> Unit) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = AccentGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onCopy, contentPadding = PaddingValues(4.dp)) {
                Text("Copy", fontSize = 11.sp)
            }
        }
        Text(value, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TextPrimary)
    }
}

@Composable
fun PathStatsDialog(entry: FileEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repo = OmniVaultApp.instance.storageRepository
    var stats by remember { mutableStateOf<FolderStats?>(null) }

    LaunchedEffect(entry.path) {
        stats = repo.getPathStats(entry)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Properties", color = AccentCyan, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(entry.name, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 15.sp)
                Text(entry.path, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TextSecondary)
                HorizontalDivider(color = BorderSubtle)
                if (stats == null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentCyan)
                        Text("Calculating recursive size...", fontSize = 12.sp, color = TextSecondary)
                    }
                } else {
                    val s = stats!!
                    StatLine("Total Size", FileUtils.formatBytes(s.totalBytes))
                    StatLine("Files", s.fileCount.toString())
                    StatLine("Subfolders", s.folderCount.toString())
                    StatLine("Permissions", s.permissions)
                    StatLine("Source", entry.source.name)
                    StatLine("Hidden", if (entry.isHidden) "Yes" else "No")
                    StatLine("Modified", FileUtils.formatDate(entry.lastModified))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { FileUtils.copyToClipboard(context, "Path", entry.path) }) {
                Text("Copy Path")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 13.sp, color = TextSecondary)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
    }
}

@Composable
fun BatchRenameDialog(
    entries: List<FileEntry>,
    onApply: (List<Pair<FileEntry, String>>) -> Unit,
    onDismiss: () -> Unit
) {
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var numbered by remember { mutableStateOf(false) }

    val plan = remember(entries, prefix, suffix, findText, replaceText, numbered) {
        entries.mapIndexed { idx, entry ->
            val name = entry.name
            val dot = if (!entry.isDirectory) name.lastIndexOf('.') else -1
            var base = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            if (findText.isNotEmpty()) base = base.replace(findText, replaceText)
            val numPart = if (numbered) "_${(idx + 1).toString().padStart(3, '0')}" else ""
            val newName = "$prefix$base$suffix$numPart$ext"
            entry to newName
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Batch Rename (${entries.size} items)", color = AccentCyan, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = prefix,
                        onValueChange = { prefix = it },
                        label = { Text("Prefix", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = suffix,
                        onValueChange = { suffix = it },
                        label = { Text("Suffix", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = findText,
                        onValueChange = { findText = it },
                        label = { Text("Find", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = { replaceText = it },
                        label = { Text("Replace", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Append numbering (_001, _002...)", fontSize = 12.sp, color = TextPrimary)
                    Switch(checked = numbered, onCheckedChange = { numbered = it })
                }
                HorizontalDivider(color = BorderSubtle)
                Text("Preview:", fontSize = 11.sp, color = AccentAmber, fontWeight = FontWeight.Bold)
                LazyColumn(modifier = Modifier.heightIn(max = 140.dp)) {
                    items(plan.take(20)) { (orig, target) ->
                        Text(
                            "${orig.name} → $target",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (orig.name != target) AccentGreen else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(onClick = { onApply(plan.filter { it.first.name != it.second }); onDismiss() }) {
                Text("Rename All")
            }
        }
    )
}

@Composable
fun BookmarksSheetDialog(
    currentPath: String,
    onJump: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val store = OmniVaultApp.instance.bookmarksStore
    val bookmarks by store.bookmarks.collectAsState()
    val recents by store.recents.collectAsState()
    var tab by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (tab == 0) "Bookmarks" else "Recent Files", color = AccentCyan, fontSize = 17.sp)
                TextButton(onClick = { store.toggleBookmark(currentPath) }) {
                    val saved = store.isBookmarked(currentPath)
                    Icon(if (saved) Icons.Default.Star else Icons.Default.StarBorder, null, tint = AccentAmber, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (saved) "Saved" else "Star Here", fontSize = 12.sp, color = AccentAmber)
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TabRow(selectedTabIndex = tab, containerColor = BgDeep, contentColor = AccentCyan) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Favorites (${bookmarks.size})", fontSize = 12.sp) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Recent (${recents.size})", fontSize = 12.sp) })
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (tab == 0) {
                        items(bookmarks, key = { it.path }) { bm ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BgDeep)
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                    .clickable { onJump(bm.path); onDismiss() }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Star, null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bm.label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(bm.path, color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { store.removeBookmark(bm.path) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Close, "Remove", tint = TextSecondary, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    } else {
                        if (recents.isEmpty()) {
                            item {
                                Text("Open any file and it will appear here for quick access.", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                            }
                        } else {
                            item {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { store.clearRecents() }) {
                                        Text("Clear History", fontSize = 11.sp, color = AccentRose)
                                    }
                                }
                            }
                            items(recents, key = { it.path }) { rec ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(BgDeep)
                                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                        .clickable {
                                            val parent = File(rec.path).parent
                                            if (parent != null) onJump(parent)
                                            onDismiss()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.History, null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(rec.name, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${rec.path} • ${FileUtils.formatDate(rec.openedAt)}", color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun ZipContentsDialog(file: File, onExtract: () -> Unit, onDismiss: () -> Unit) {
    var entries by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(file.absolutePath) {
        entries = ArchiveManager.listZipContents(file)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Archive: ${file.name}", color = AccentCyan, fontSize = 16.sp) },
        text = {
            if (entries == null) {
                Text("Reading archive...", color = TextSecondary)
            } else if (entries!!.isEmpty()) {
                Text("Empty or unreadable archive.", color = TextSecondary)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(entries!!) { name ->
                        Text(
                            name,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextPrimary,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        confirmButton = {
            Button(onClick = { onExtract(); onDismiss() }) { Text("Extract Here") }
        }
    )
}
