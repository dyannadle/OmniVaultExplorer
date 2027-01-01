package com.omnivault.explorer.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.tools.*
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun ProUtilityHubTab() {
    val context = LocalContext.current
    var snap by remember { mutableStateOf<LiveNetAndMemSnapshot?>(null) }
    var battery by remember { mutableStateOf(SystemMonitorEngine.readBatteryHealth(context)) }
    val sensorReadings by SystemMonitorEngine.observeLiveSensors(context).collectAsState(initial = emptyMap())
    val sensorCatalog = remember { SystemMonitorEngine.listHardwareSensors(context) }

    // Extra tools: Password Generator & Byte/Base Converter
    var pwLen by remember { mutableStateOf(16f) }
    var pwSymbols by remember { mutableStateOf(true) }
    var generatedPw by remember { mutableStateOf(BatchConverter.generatePassword(16, true)) }
    var byteInput by remember { mutableStateOf("1024") }
    var baseInput by remember { mutableStateOf("255") }

    LaunchedEffect(Unit) {
        var prevRx = SystemMonitorEngine.readTotalRxBytes()
        var prevTx = SystemMonitorEngine.readTotalTxBytes()
        while (true) {
            delay(1000L)
            val mem = SystemMonitorEngine.readMemorySnapshot(context)
            val rx = SystemMonitorEngine.readTotalRxBytes()
            val tx = SystemMonitorEngine.readTotalTxBytes()
            val (heapUsed, heapMax) = SystemMonitorEngine.readHeapUsage()
            snap = LiveNetAndMemSnapshot(
                ramUsedBytes = (mem.totalMem - mem.availMem).coerceAtLeast(0L),
                ramTotalBytes = mem.totalMem.coerceAtLeast(1L),
                rxBytesPerSec = (rx - prevRx).coerceAtLeast(0L),
                txBytesPerSec = (tx - prevTx).coerceAtLeast(0L),
                appHeapUsedBytes = heapUsed,
                appHeapMaxBytes = heapMax
            )
            prevRx = rx
            prevTx = tx
            battery = SystemMonitorEngine.readBatteryHealth(context)
        }
    }

    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Speed, null, tint = AccentCyan)
                        Text("Live RAM, Heap & Network Monitor", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 14.sp)
                    }
                    Text("CPU: ${SystemMonitorEngine.cpuSummary()}", fontSize = 11.sp, color = TextSecondary)
                    snap?.let { s ->
                        val ramFrac = (s.ramUsedBytes.toFloat() / s.ramTotalBytes.toFloat()).coerceIn(0f, 1f)
                        val heapFrac = (s.appHeapUsedBytes.toFloat() / s.appHeapMaxBytes.toFloat()).coerceIn(0f, 1f)
                        MetricBar("System RAM", "${FileUtils.formatBytes(s.ramUsedBytes)} / ${FileUtils.formatBytes(s.ramTotalBytes)}", ramFrac, if (ramFrac > 0.85f) AccentRose else AccentCyan)
                        MetricBar("OmniVault Heap", "${FileUtils.formatBytes(s.appHeapUsedBytes)} / ${FileUtils.formatBytes(s.appHeapMaxBytes)}", heapFrac, AccentViolet)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            MiniStatPill("↓ Down", "${FileUtils.formatBytes(s.rxBytesPerSec)}/s", AccentGreen)
                            MiniStatPill("↑ Up", "${FileUtils.formatBytes(s.txBytesPerSec)}/s", AccentAmber)
                        }
                    } ?: LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentCyan)
                }
            }
        }

        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.4f))) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.BatteryChargingFull, null, tint = AccentGreen)
                        Text("Battery & Thermal Health", fontWeight = FontWeight.Bold, color = AccentGreen, fontSize = 14.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MiniStatPill("Level", "${battery.levelPct}%", AccentGreen)
                        MiniStatPill("Temp", "${battery.temperatureC}°C", if (battery.temperatureC > 42f) AccentRose else AccentAmber)
                        MiniStatPill("Voltage", "${battery.voltageMv} mV", AccentCyan)
                    }
                    Text("Health: ${battery.healthLabel} • Source: ${battery.chargingSource} • Tech: ${battery.technology}", fontSize = 11.sp, color = TextSecondary)
                }
            }
        }

        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, AccentViolet.copy(alpha = 0.4f))) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Sensors, null, tint = AccentViolet)
                        Text("Live Hardware Sensors (${sensorCatalog.size})", fontWeight = FontWeight.Bold, color = AccentViolet, fontSize = 14.sp)
                    }
                    if (sensorReadings.isEmpty()) {
                        Text("Waiting for sensor updates...", fontSize = 11.sp, color = TextSecondary)
                    } else {
                        sensorReadings.values.forEach { r ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(r.name, fontSize = 11.sp, color = TextPrimary)
                                Text(r.valueText, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = AccentCyan)
                            }
                        }
                    }
                }
            }
        }

        // Password Generator
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Password Generator", fontWeight = FontWeight.Bold, color = AccentAmber, fontSize = 14.sp)
                        Text(BatchConverter.passwordStrengthLabel(generatedPw), fontSize = 11.sp, color = AccentGreen, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        generatedPw,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        color = TextPrimary,
                        modifier = Modifier.fillMaxWidth().background(BgDeep, RoundedCornerShape(10.dp)).padding(10.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Len ${pwLen.toInt()}", fontSize = 11.sp, color = TextSecondary)
                        Slider(value = pwLen, onValueChange = { pwLen = it }, valueRange = 8f..32f, modifier = Modifier.weight(1f))
                        Checkbox(checked = pwSymbols, onCheckedChange = { pwSymbols = it })
                        Text("Sym", fontSize = 11.sp, color = TextSecondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { generatedPw = BatchConverter.generatePassword(pwLen.toInt(), pwSymbols) }) { Text("Generate", fontSize = 11.sp) }
                        OutlinedButton(onClick = { FileUtils.copyToClipboard(context, "Password", generatedPw) }) { Text("Copy", fontSize = 11.sp) }
                    }
                }
            }
        }

        // Unit & Number Base Converter
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceCard, border = BorderStroke(1.dp, BorderSubtle)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Byte Size & Number Base Converter", fontWeight = FontWeight.Bold, color = AccentCyan, fontSize = 14.sp)
                    OutlinedTextField(value = byteInput, onValueChange = { byteInput = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Megabytes (MB)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    val mbVal = byteInput.toDoubleOrNull() ?: 0.0
                    Text(
                        String.format(Locale.US, "%.2f MiB  •  %.4f GB  •  %.4f GiB  •  %,.0f KB", mbVal * 1_000_000.0 / 1_048_576.0, mbVal / 1000.0, mbVal / 1024.0, mbVal * 1000.0),
                        fontSize = 11.sp,
                        color = AccentGreen
                    )
                    OutlinedTextField(value = baseInput, onValueChange = { baseInput = it.filter(Char::isDigit) }, label = { Text("Decimal Integer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    val decVal = baseInput.toLongOrNull() ?: 0L
                    Text("HEX: 0x${decVal.toString(16).uppercase()}  •  BIN: ${decVal.toString(2)}  •  OCT: ${decVal.toString(8)}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = TextPrimary)
                }
            }
        }

        item {
            CollapsibleGuideCard(
                title = "Quick Settings Tile & Home-Screen Widget",
                bullets = listOf(
                    "Quick Settings Tile" to "Swipe down twice on your notification shade → tap Edit (pencil) → drag 'OmniVault' into your active tiles for 1-tap launch anywhere!",
                    "Home-Screen Widget" to "Long-press your Android home screen → Widgets → OmniVault Explorer → drag the Storage & Quick Action widget onto your desktop!",
                    "Split-APK Installer" to "Tap any .apks, .xapk, or .apkm file in Files → 'Install Split-APK Bundle', or extract installed apps from Tools → Root/System APKs!"
                ),
                initiallyExpanded = true,
                accent = AccentCyan
            )
        }
    }
}

@Composable
private fun MetricBar(label: String, value: String, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 11.sp, color = TextPrimary)
            Text(value, fontSize = 11.sp, color = color, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)).background(BgDeep)) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(color, RoundedCornerShape(999.dp)))
        }
    }
}

@Composable
private fun MiniStatPill(label: String, value: String, accent: Color) {
    Surface(shape = RoundedCornerShape(10.dp), color = accent.copy(alpha = 0.14f), border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 9.sp, color = TextSecondary)
            Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}
