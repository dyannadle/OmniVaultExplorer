package com.omnivault.explorer.feature.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.permissions.PermissionState
import com.omnivault.explorer.core.permissions.PermissionStatusItem
import com.omnivault.explorer.ui.theme.*

@Composable
fun OnboardingScreen(
    permissions: List<PermissionStatusItem>,
    onRefreshPermissions: () -> Unit,
    onContinue: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(AccentCyan.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(30.dp))
            }
            Column {
                Text("OmniVault Explorer", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("Local-first, privacy-conscious file manager", fontSize = 12.sp, color = TextSecondary)
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(22.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Your files stay on your device", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                    Text(
                        "Core browsing, sorting, search, archive viewing, and previews work completely offline. Broad storage access is optional — you can continue in limited mode anytime.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }
        }

        Text("Permission Transparency", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)

        permissions.forEach { item ->
            val granted = item.state == PermissionState.GRANTED
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, if (granted) AccentGreen.copy(alpha = 0.5f) else BorderSubtle)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            Icon(
                                if (granted) Icons.Default.CheckCircle else Icons.Default.Security,
                                contentDescription = null,
                                tint = if (granted) AccentGreen else AccentAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(item.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                        }
                        Text(
                            if (granted) "GRANTED" else "OPTIONAL",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (granted) AccentGreen else AccentAmber
                        )
                    }
                    Text(item.whyNeeded, fontSize = 11.sp, color = TextPrimary)
                    Text("If declined: ${item.fallbackIfDeclined}", fontSize = 10.sp, color = TextSecondary)
                    if (!granted && item.id == "all_files") {
                        OutlinedButton(onClick = { FileUtils.openAllFilesSettings(context) }) {
                            Text("Open All Files Setting", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onRefreshPermissions, modifier = Modifier.weight(1f)) {
                Text("Refresh Status")
            }
            Button(onClick = onContinue, modifier = Modifier.weight(1f)) {
                Text("Enter App")
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
