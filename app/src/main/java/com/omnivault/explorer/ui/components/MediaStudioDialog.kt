package com.omnivault.explorer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.media.AudioPlaybackService
import com.omnivault.explorer.media.RepeatMode
import com.omnivault.explorer.media.SubtitleParser
import com.omnivault.explorer.ui.theme.*
import java.io.File

@Composable
fun MediaStudioDialog(
    initialFiles: List<File> = emptyList(),
    startIndex: Int = 0,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val st by AudioPlaybackService.state.collectAsState()
    var tab by remember { mutableStateOf(0) } // 0 = Player, 1 = Queue, 2 = EQ & Sleep

    LaunchedEffect(initialFiles, startIndex) {
        if (initialFiles.isNotEmpty()) {
            AudioPlaybackService.startQueue(context, initialFiles, startIndex)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().background(BgDeep).systemBarsPadding().imePadding().padding(8.dp),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, AccentViolet.copy(alpha = 0.45f))
        ) {
            Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.GraphicEq, null, tint = AccentViolet, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Audio Studio (MediaSession)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                        Text("Background play • Queue • 5-Band EQ • Sleep Timer", fontSize = 10.sp, color = TextSecondary)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                }

                TabRow(selectedTabIndex = tab, containerColor = BgDeep, contentColor = AccentViolet) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Now Playing", fontSize = 11.sp) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Queue (${st.queue.size})", fontSize = 11.sp) })
                    Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("EQ & Sleep", fontSize = 11.sp) })
                }

                st.error?.let { err ->
                    Surface(shape = RoundedCornerShape(10.dp), color = AccentRose.copy(alpha = 0.14f)) {
                        Text(err, color = AccentRose, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(10.dp))
                    }
                }

                when (tab) {
                    0 -> Column(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Box(
                            modifier = Modifier
                                .size(190.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(AccentViolet.copy(alpha = 0.65f), AccentCyan.copy(alpha = 0.45f), SurfaceElevated)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(84.dp))
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                st.currentTrack?.title ?: "No track loaded",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                buildString {
                                    append(if (st.isPlaying) "Playing in background" else "Ready / Paused")
                                    if (st.sleepMinutesRemaining > 0) append(" • Sleep ${st.sleepMinutesRemaining}m")
                                },
                                fontSize = 11.sp,
                                color = AccentCyan
                            )
                        }

                        Column(Modifier.fillMaxWidth()) {
                            Slider(
                                value = st.positionMs.toFloat().coerceIn(0f, st.durationMs.coerceAtLeast(1).toFloat()),
                                valueRange = 0f..st.durationMs.coerceAtLeast(1).toFloat(),
                                onValueChange = { AudioPlaybackService.activeInstance?.seekTo(it.toInt()) }
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(SubtitleParser.formatTimestamp(st.positionMs.toLong()), fontSize = 10.sp, color = TextSecondary)
                                Text(SubtitleParser.formatTimestamp(st.durationMs.toLong()), fontSize = 10.sp, color = TextSecondary)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { AudioPlaybackService.activeInstance?.toggleShuffle() }) {
                                Icon(Icons.Default.Shuffle, "Shuffle", tint = if (st.shuffleEnabled) AccentGreen else TextSecondary)
                            }
                            IconButton(onClick = { AudioPlaybackService.sendAction(context, AudioPlaybackService.ACTION_PREV) }) {
                                Icon(Icons.Default.SkipPrevious, "Previous", tint = TextPrimary, modifier = Modifier.size(32.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(AccentViolet, AccentCyan)))
                                    .clickable { AudioPlaybackService.sendAction(context, AudioPlaybackService.ACTION_TOGGLE) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (st.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            IconButton(onClick = { AudioPlaybackService.sendAction(context, AudioPlaybackService.ACTION_NEXT) }) {
                                Icon(Icons.Default.SkipNext, "Next", tint = TextPrimary, modifier = Modifier.size(32.dp))
                            }
                            IconButton(onClick = { AudioPlaybackService.activeInstance?.cycleRepeat() }) {
                                Icon(
                                    if (st.repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                    "Repeat",
                                    tint = if (st.repeatMode != RepeatMode.OFF) AccentGreen else TextSecondary
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { AudioPlaybackService.sendAction(context, AudioPlaybackService.ACTION_STOP) }) {
                                Text("Stop Service", fontSize = 11.sp, color = AccentRose)
                            }
                        }
                    }

                    1 -> LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (st.queue.isEmpty()) {
                            item { Text("Open any audio file from Files → 'Play in Audio Studio' to build your queue.", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(10.dp)) }
                        }
                        itemsIndexed(st.queue) { idx, track ->
                            val isCurrent = idx == st.currentIndex
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isCurrent) AccentViolet.copy(alpha = 0.2f) else BgDeep,
                                border = BorderStroke(1.dp, if (isCurrent) AccentViolet else BorderSubtle),
                                modifier = Modifier.fillMaxWidth().clickable { AudioPlaybackService.activeInstance?.playIndex(idx) }
                            ) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (isCurrent) Icons.Default.GraphicEq else Icons.Default.MusicNote, null, tint = if (isCurrent) AccentViolet else TextSecondary)
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(track.title, fontSize = 12.sp, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(FileUtils.formatBytes(track.sizeBytes), fontSize = 10.sp, color = TextSecondary)
                                    }
                                    IconButton(onClick = { AudioPlaybackService.activeInstance?.removeFromQueue(idx) }) {
                                        Icon(Icons.Default.Close, "Remove", tint = AccentRose, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    2 -> LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Surface(shape = RoundedCornerShape(14.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Sleep Timer", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 13.sp)
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(0 to "Off", 5 to "5m", 15 to "15m", 30 to "30m", 60 to "60m").forEach { (mins, label) ->
                                            FilterChip(
                                                selected = st.sleepMinutesRemaining == mins && (mins > 0 || st.sleepMinutesRemaining == 0),
                                                onClick = { AudioPlaybackService.activeInstance?.setSleepTimer(mins) },
                                                label = { Text(label, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Surface(shape = RoundedCornerShape(14.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("5-Band Equalizer", fontWeight = FontWeight.Bold, color = AccentViolet, fontSize = 13.sp)
                                        Switch(checked = st.eqEnabled, onCheckedChange = { AudioPlaybackService.activeInstance?.setEqEnabled(it) })
                                    }
                                    if (st.eqBands.isEmpty()) {
                                        Text("Start playing an audio track to unlock hardware equalizer bands.", fontSize = 11.sp, color = TextSecondary)
                                    } else {
                                        st.eqBands.forEach { b ->
                                            Column {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text(b.freqLabel, fontSize = 11.sp, color = TextPrimary)
                                                    Text("${b.levelMb / 100} dB", fontSize = 10.sp, color = AccentCyan)
                                                }
                                                Slider(
                                                    enabled = st.eqEnabled,
                                                    value = b.levelMb.toFloat(),
                                                    valueRange = b.minMb.toFloat()..b.maxMb.toFloat(),
                                                    onValueChange = { AudioPlaybackService.activeInstance?.setEqBandLevel(b.band, it.toInt().toShort()) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
