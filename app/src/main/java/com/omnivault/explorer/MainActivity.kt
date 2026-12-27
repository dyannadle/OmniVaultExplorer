package com.omnivault.explorer

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.ui.components.AudioPlayerDialog
import com.omnivault.explorer.ui.components.VideoPlayerDialog
import com.omnivault.explorer.ui.screens.*
import com.omnivault.explorer.ui.theme.*

enum class NavTab(val label: String, val icon: ImageVector) {
    FILES("Files", Icons.Default.Folder),
    TV("TV Share", Icons.Default.Tv),
    RECOVERY("Recovery", Icons.Default.RestoreFromTrash),
    TOOLS("Tools", Icons.Default.Build),
    ACCESS("Access", Icons.Default.Security)
}

class MainActivity : ComponentActivity() {

    private var openTvRequested = mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestRuntimePermissionsIfNeeded()
        handleIncomingShare(intent)

        setContent {
            val app = OmniVaultApp.instance
            val themeMode by app.settingsStore.themeMode.collectAsState()
            val tvModeActive by app.settingsStore.tvModeActive.collectAsState()
            OmniVaultTheme(mode = themeMode) {
                var currentTab by remember { mutableStateOf(NavTab.FILES) }
                var toolsInitialTab by remember { mutableStateOf(0) }
                var pendingFolderJump by remember { mutableStateOf<String?>(null) }
                var tvShowShares by remember { mutableStateOf(false) }
                var tvShowDrop by remember { mutableStateOf(false) }

                val incomingRemotePlay by app.incomingRemotePlay.collectAsState()

                LaunchedEffect(openTvRequested.value) {
                    if (openTvRequested.value) {
                        currentTab = NavTab.TV
                        openTvRequested.value = false
                    }
                }

                if (tvModeActive) {
                    TvLeanbackScreen(
                        onOpenNetworkShares = { tvShowShares = true },
                        onOpenLanDrop = { tvShowDrop = true },
                        onExitTvMode = { currentTab = NavTab.FILES }
                    )
                    if (tvShowShares) {
                        com.omnivault.explorer.ui.components.NetworkShareBrowserDialog(onDismiss = { tvShowShares = false })
                    }
                    if (tvShowDrop) {
                        com.omnivault.explorer.ui.components.LanDropDialog(
                            onOpenInboxFolder = {
                                app.settingsStore.setTvModeSetting(com.omnivault.explorer.core.TvModeSetting.OFF)
                                pendingFolderJump = it
                                currentTab = NavTab.FILES
                            },
                            onDismiss = { tvShowDrop = false }
                        )
                    }
                } else {
                    Scaffold(
                        containerColor = BgDeep,
                        bottomBar = {
                            NavigationBar(containerColor = SurfaceCard) {
                                NavTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = currentTab == tab,
                                        onClick = { currentTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label, maxLines = 1) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = AccentCyan,
                                            selectedTextColor = AccentCyan,
                                            indicatorColor = AccentCyan.copy(alpha = 0.14f),
                                            unselectedIconColor = TextSecondary,
                                            unselectedTextColor = TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    ) { padding ->
                        Box(modifier = Modifier.padding(padding)) {
                            when (currentTab) {
                                NavTab.FILES -> FilesScreen(
                                    onOpenAccessTab = { currentTab = NavTab.ACCESS },
                                    onOpenTvTab = { currentTab = NavTab.TV },
                                    onOpenAppsManager = {
                                        toolsInitialTab = 1
                                        currentTab = NavTab.TOOLS
                                    },
                                    externalPathToOpen = pendingFolderJump,
                                    onExternalPathConsumed = { pendingFolderJump = null }
                                )
                                NavTab.TV -> TvShareScreen()
                                NavTab.RECOVERY -> RecoveryScreen()
                                NavTab.TOOLS -> ToolsScreen(
                                    initialTab = toolsInitialTab,
                                    onJumpToFolder = { folder ->
                                        pendingFolderJump = folder
                                        currentTab = NavTab.FILES
                                    }
                                )
                                NavTab.ACCESS -> AccessScreen()
                            }
                        }
                    }
                }

                // Hands-free incoming cast receiver: auto-plays when another OmniVault device pushes media
                incomingRemotePlay?.let { req ->
                    val isAudio = req.mimeType.startsWith("audio/") || FileUtils.isAudio(req.title)
                    if (isAudio) {
                        AudioPlayerDialog(
                            urlOverride = req.url,
                            titleOverride = "${req.title} (from ${req.sender})",
                            onDismiss = { app.consumeRemotePlay() }
                        )
                    } else {
                        VideoPlayerDialog(
                            urlOverride = req.url,
                            titleOverride = "${req.title} (from ${req.sender})",
                            onDismiss = { app.consumeRemotePlay() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShare(intent)
    }

    private fun handleIncomingShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                OmniVaultApp.instance.linkBridgeStore.addItem(sharedText, "Phone")
                Toast.makeText(this, "Sent link to TV Bridge!", Toast.LENGTH_LONG).show()
                openTvRequested.value = true
            }
        }
    }

    private fun requestRuntimePermissionsIfNeeded() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
            perms.add(Manifest.permission.READ_MEDIA_IMAGES)
            perms.add(Manifest.permission.READ_MEDIA_VIDEO)
            perms.add(Manifest.permission.READ_MEDIA_AUDIO)
            perms.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        permissionLauncher.launch(perms.toTypedArray())
    }
}
