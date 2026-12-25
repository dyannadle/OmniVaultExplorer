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
            OmniVaultTheme {
                var currentTab by remember { mutableStateOf(NavTab.FILES) }

                LaunchedEffect(openTvRequested.value) {
                    if (openTvRequested.value) {
                        currentTab = NavTab.TV
                        openTvRequested.value = false
                    }
                }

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
                                onOpenTvTab = { currentTab = NavTab.TV }
                            )
                            NavTab.TV -> TvShareScreen()
                            NavTab.RECOVERY -> RecoveryScreen()
                            NavTab.TOOLS -> ToolsScreen()
                            NavTab.ACCESS -> AccessScreen()
                        }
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
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        permissionLauncher.launch(perms.toTypedArray())
    }
}
