package com.omnivault.explorer.feature.storage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnivault.explorer.ui.screens.RecoveryScreen
import com.omnivault.explorer.ui.screens.ToolsScreen
import com.omnivault.explorer.ui.theme.*

/**
 * Primary "Storage" tab combining the real Storage Analyzer (Tools tab 0) and
 * the Recycle Bin / Recovery Hub so users get both from one clean top bar.
 */
@Composable
fun StorageHubScreen(onJumpToFolder: (String) -> Unit) {
    var mode by remember { mutableStateOf(0) }
    Column(modifier = Modifier.fillMaxSize().background(BgDeep)) {
        TabRow(selectedTabIndex = mode, containerColor = SurfaceCard, contentColor = AccentCyan) {
            Tab(selected = mode == 0, onClick = { mode = 0 }, text = { Text("Recovery & Trash", fontSize = 12.sp) })
            Tab(selected = mode == 1, onClick = { mode = 1 }, text = { Text("Storage Analyzer & Tools", fontSize = 12.sp) })
        }
        Box(modifier = Modifier.weight(1f)) {
            if (mode == 0) RecoveryScreen()
            else ToolsScreen(initialTab = 0, onJumpToFolder = onJumpToFolder)
        }
    }
}
