package com.omnivault.explorer.ui.components

import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.server.TvServerService
import com.omnivault.explorer.service.ScreenMirrorService
import com.omnivault.explorer.ui.theme.*
import kotlinx.coroutines.launch

/**
 * Live Screen Mirroring dialog using native Android MediaProjection.
 * ZERO Developer Mode • ZERO USB/Wi-Fi Debugging • ZERO Shizuku • Banking Safe!
 */
@Composable
fun ScreenMirrorDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val mirrorState by ScreenMirrorService.state.collectAsState()
    val tvState by TvServerService.state.collectAsState()

    var quality by remember { mutableStateOf(60f) }
    var fps by remember { mutableStateOf(6f) }

    val mirrorUrl = if (tvState.isRunning) "${tvState.url.trimEnd('/')}/mirror" else ""
    val qrBmp = remember(mirrorUrl) {
        if (mirrorUrl.isNotBlank()) runCatching { FileUtils.generateQrBitmap(mirrorUrl, 420) }.getOrNull() else null
    }

    val captureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            scope.launch {
                TvServerService.startAndWait(context)
                ScreenMirrorService.start(
                    context = context,
                    resultCode = res.resultCode,
                    data = res.data!!,
                    quality = quality.toInt(),
                    fps = fps.toInt()
                )
            }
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
                .padding(12.dp),
            shape = RoundedCornerShape(22.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.ScreenShare, null, tint = AccentGreen)
                        Text("Live Screen Mirror (TV Browser)", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrimary)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextPrimary) }
                }

                // Banking-Safe Reassurance Banner
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AccentGreen.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f))
                ) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.VerifiedUser, null, tint = AccentGreen, modifier = Modifier.size(24.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("100% Banking-Safe • Zero Dev Mode", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AccentGreen)
                            Text(
                                "Uses standard Android MediaProjection. NO Developer Options, NO USB/Wi-Fi Debugging, NO Shizuku, NO external app needed on your TV.",
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                        }
                    }
                }

                // Controls
                Surface(shape = RoundedCornerShape(14.dp), color = BgDeep, border = BorderStroke(1.dp, BorderSubtle)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Status: ${mirrorState.status}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (mirrorState.isMirroring) AccentGreen else AccentAmber)
                        if (mirrorState.isMirroring) {
                            Text("Frames streamed: ${mirrorState.framesSent}", fontSize = 11.sp, color = TextSecondary)
                        }
                        Text("JPEG Quality: ${quality.toInt()}%", fontSize = 11.sp, color = TextSecondary)
                        Slider(value = quality, onValueChange = { quality = it }, valueRange = 30f..90f, enabled = !mirrorState.isMirroring)
                        Text("Target Frame Rate: ${fps.toInt()} FPS", fontSize = 11.sp, color = TextSecondary)
                        Slider(value = fps, onValueChange = { fps = it }, valueRange = 2f..12f, enabled = !mirrorState.isMirroring)

                        if (!mirrorState.isMirroring) {
                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                    captureLauncher.launch(mpm.createScreenCaptureIntent())
                                }
                            ) {
                                Icon(Icons.Default.PlayArrow, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Start Live Screen Mirror")
                            }
                        } else {
                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentRose),
                                onClick = { ScreenMirrorService.stop(context) }
                            ) {
                                Icon(Icons.Default.Stop, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Stop Screen Mirroring")
                            }
                        }
                    }
                }

                // URL & QR code for TV Browser
                Surface(shape = RoundedCornerShape(14.dp), color = BgDeep, border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))) {
                    Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Open this address in your TV / PC browser:", fontSize = 12.sp, color = TextSecondary)
                        if (mirrorUrl.isNotBlank()) {
                            Text(mirrorUrl, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AccentCyan)
                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(mirrorUrl)) }) {
                                Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy Mirror URL")
                            }
                            qrBmp?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Mirror QR",
                                    modifier = Modifier.size(180.dp).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(10.dp)).padding(8.dp)
                                )
                            }
                        } else {
                            Text("Tap Start above — OmniVault will start the local server automatically.", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                }

                Text(
                    "Note: Android automatically blacks out protected screens (e.g. banking PIN screens, DRM videos like Netflix) during screen capture for your security.",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }
    }
}
