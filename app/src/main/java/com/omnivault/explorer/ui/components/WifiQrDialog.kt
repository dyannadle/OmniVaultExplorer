package com.omnivault.explorer.ui.components

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.ui.theme.*

/**
 * Generates standard Android/iOS camera-scannable Wi-Fi / Hotspot Join QR:
 * WIFI:T:WPA;S:<ssid>;P:<password>;;
 * plus a companion OmniVault Server QR so another device can scan once to join Hotspot
 * and scan/tap once to open your local server.
 */
@Composable
fun WifiQrDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val tvState by TvServerService.state.collectAsState()
    val detectedSsid = remember {
        runCatching {
            val fromCaps = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                val net = cm?.activeNetwork
                val info = net?.let { cm.getNetworkCapabilities(it)?.transportInfo as? android.net.wifi.WifiInfo }
                info?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
            } else null
            if (!fromCaps.isNullOrBlank()) fromCaps
            else {
                @Suppress("DEPRECATION")
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                wm?.connectionInfo?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" } ?: ""
            }
        }.getOrDefault("")
    }

    var ssid by remember { mutableStateOf(detectedSsid) }
    var password by remember { mutableStateOf("") }
    var security by remember { mutableStateOf("WPA") }

    val wifiPayload = remember(ssid, password, security) {
        if (ssid.isBlank()) ""
        else {
            fun esc(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")
            if (security == "nopass") "WIFI:T:nopass;S:${esc(ssid)};;"
            else "WIFI:T:$security;S:${esc(ssid)};P:${esc(password)};;"
        }
    }

    val wifiQr = remember(wifiPayload) {
        if (wifiPayload.isNotBlank()) FileUtils.generateQrBitmap(wifiPayload, 360) else null
    }
    val serverQr = remember(tvState.isRunning, tvState.url) {
        if (tvState.isRunning && tvState.url.isNotBlank()) FileUtils.generateQrBitmap(tvState.url, 260) else null
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.QrCode2, null, tint = AccentCyan)
                        Text("Wi-Fi / Hotspot Join QR", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
                }

                Text(
                    "Step 1: Enter your Hotspot or Wi-Fi name & password so any phone/tablet camera joins in 1 scan.",
                    fontSize = 11.sp,
                    color = TextSecondary
                )

                OutlinedTextField(value = ssid, onValueChange = { ssid = it }, label = { Text("Wi-Fi / Hotspot Name (SSID)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (security != "nopass") {
                    OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("WPA" to "WPA/WPA2", "WEP" to "WEP", "nopass" to "Open").forEach { (k, lbl) ->
                        FilterChip(selected = security == k, onClick = { security = k }, label = { Text(lbl, fontSize = 11.sp) })
                    }
                }

                if (wifiQr != null) {
                    Box(modifier = Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp)) {
                        Image(bitmap = wifiQr.asImageBitmap(), contentDescription = "Wi-Fi Join QR", modifier = Modifier.size(180.dp))
                    }
                    Text("Scan with camera to join \"$ssid\"", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AccentGreen)
                }

                if (serverQr != null) {
                    HorizontalDivider(color = BorderSubtle)
                    Text("Step 2: Open OmniVault Server", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AccentCyan)
                    Box(modifier = Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(6.dp)) {
                        Image(bitmap = serverQr.asImageBitmap(), contentDescription = "Server QR", modifier = Modifier.size(120.dp))
                    }
                    Text(tvState.url, fontSize = 11.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
