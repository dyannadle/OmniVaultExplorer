package com.omnivault.explorer

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.TvModeSetting
import com.omnivault.explorer.core.datastore.PreferencesDataStore
import com.omnivault.explorer.core.navigation.AppRoutes
import com.omnivault.explorer.core.navigation.PrimaryNavTab
import com.omnivault.explorer.core.permissions.PermissionStatusManager
import com.omnivault.explorer.feature.home.HomeScreen
import com.omnivault.explorer.feature.more.MoreScreen
import com.omnivault.explorer.feature.onboarding.OnboardingScreen
import com.omnivault.explorer.feature.settings.SettingsScreen
import com.omnivault.explorer.feature.storage.StorageHubScreen
import com.omnivault.explorer.ui.components.AudioPlayerDialog
import com.omnivault.explorer.ui.components.LanDropDialog
import com.omnivault.explorer.ui.components.NetworkShareBrowserDialog
import com.omnivault.explorer.ui.components.VideoPlayerDialog
import com.omnivault.explorer.ui.screens.AccessScreen
import com.omnivault.explorer.ui.screens.FilesScreen
import com.omnivault.explorer.ui.screens.ToolsScreen
import com.omnivault.explorer.ui.screens.TvLeanbackScreen
import com.omnivault.explorer.ui.screens.TvShareScreen
import com.omnivault.explorer.ui.theme.*
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var preferencesDataStore: PreferencesDataStore
    @Inject lateinit var permissionStatusManager: PermissionStatusManager

    private var openTvRequested = mutableStateOf(false)
    private var openToolsTabRequested = mutableStateOf<Int?>(null)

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
            val vaultSec by app.vaultSecurityStore.state.collectAsState()
            val userPrefs by preferencesDataStore.preferences.collectAsState(initial = null)
            val incomingRemotePlay by app.incomingRemotePlay.collectAsState()
            val scope = rememberCoroutineScope()

            LaunchedEffect(vaultSec.flagSecureEnabled) {
                if (vaultSec.flagSecureEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            OmniVaultTheme(mode = themeMode) {
                var toolsInitialTab by remember { mutableStateOf(0) }
                var pendingFolderJump by remember { mutableStateOf<String?>(null) }
                var tvShowShares by remember { mutableStateOf(false) }
                var tvShowDrop by remember { mutableStateOf(false) }
                var permStatuses by remember { mutableStateOf(permissionStatusManager.getAllStatuses()) }

                if (tvModeActive) {
                    TvLeanbackScreen(
                        onOpenNetworkShares = { tvShowShares = true },
                        onOpenLanDrop = { tvShowDrop = true },
                        onExitTvMode = { app.settingsStore.setTvModeSetting(TvModeSetting.OFF) }
                    )
                    if (tvShowShares) {
                        NetworkShareBrowserDialog(onDismiss = { tvShowShares = false })
                    }
                    if (tvShowDrop) {
                        LanDropDialog(
                            onOpenInboxFolder = {
                                app.settingsStore.setTvModeSetting(TvModeSetting.OFF)
                                pendingFolderJump = it
                            },
                            onDismiss = { tvShowDrop = false }
                        )
                    }
                } else {
                    val navController = rememberNavController()
                    val drawerState = rememberDrawerState(DrawerValue.Closed)
                    val navBackStack by navController.currentBackStackEntryAsState()
                    val currentRoute = navBackStack?.destination?.route ?: AppRoutes.HOME
                    val showBottomBar = currentRoute in AppRoutes.primaryRoutes

                    LaunchedEffect(openTvRequested.value) {
                        if (openTvRequested.value) {
                            navController.navigate(AppRoutes.TRANSFER) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                            openTvRequested.value = false
                        }
                    }

                    LaunchedEffect(openToolsTabRequested.value) {
                        val targetTab = openToolsTabRequested.value
                        if (targetTab != null) {
                            toolsInitialTab = targetTab
                            navController.navigate(AppRoutes.TOOLS) { launchSingleTop = true }
                            openToolsTabRequested.value = null
                        }
                    }

                    val navigatePrimary: (String) -> Unit = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }

                    val openFolder: (String) -> Unit = { path ->
                        pendingFolderJump = path
                        navigatePrimary(AppRoutes.FILES)
                    }

                    val openTools: (Int) -> Unit = { tabIdx ->
                        toolsInitialTab = tabIdx
                        navController.navigate(AppRoutes.TOOLS) { launchSingleTop = true }
                    }

                    val rootPath = remember { Environment.getExternalStorageDirectory().absolutePath }

                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        gesturesEnabled = currentRoute != AppRoutes.ONBOARDING,
                        drawerContent = {
                            ModalDrawerSheet(
                                drawerContainerColor = SurfaceCard,
                                modifier = Modifier.width(280.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState())
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text("OmniVault Explorer", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AccentCyan, modifier = Modifier.padding(12.dp))
                                    HorizontalDivider(color = BorderSubtle)
                                    DrawerNavEntry("Home Dashboard", Icons.Default.Home) { scope.launch { drawerState.close() }; navigatePrimary(AppRoutes.HOME) }
                                    DrawerNavEntry("Internal Storage", Icons.Default.Storage) { scope.launch { drawerState.close() }; openFolder(rootPath) }
                                    DrawerNavEntry("Downloads", Icons.Default.Download) { scope.launch { drawerState.close() }; openFolder("$rootPath/Download") }
                                    DrawerNavEntry("Images (DCIM)", Icons.Default.Image) { scope.launch { drawerState.close() }; openFolder("$rootPath/DCIM") }
                                    DrawerNavEntry("Videos (Movies)", Icons.Default.Movie) { scope.launch { drawerState.close() }; openFolder("$rootPath/Movies") }
                                    DrawerNavEntry("Audio (Music)", Icons.Default.MusicNote) { scope.launch { drawerState.close() }; openFolder("$rootPath/Music") }
                                    DrawerNavEntry("Documents", Icons.Default.Description) { scope.launch { drawerState.close() }; openFolder("$rootPath/Documents") }
                                    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                                    DrawerNavEntry("Transfer & TV Cast", Icons.Default.SwapHoriz) { scope.launch { drawerState.close() }; navigatePrimary(AppRoutes.TRANSFER) }
                                    DrawerNavEntry("Storage & Recycle Bin", Icons.Default.PieChart) { scope.launch { drawerState.close() }; navigatePrimary(AppRoutes.STORAGE) }
                                    DrawerNavEntry("Private Vault", Icons.Default.Lock) { scope.launch { drawerState.close() }; openTools(3) }
                                    DrawerNavEntry("System / Root APKs", Icons.Default.Android) { scope.launch { drawerState.close() }; openTools(1) }
                                    DrawerNavEntry("Backup & Sync", Icons.Default.Sync) { scope.launch { drawerState.close() }; openTools(5) }
                                    DrawerNavEntry("Studio & Diff (v6.0)", Icons.Default.Equalizer) { scope.launch { drawerState.close() }; openTools(10) }
                                    DrawerNavEntry("Pro System Monitor", Icons.Default.Speed) { scope.launch { drawerState.close() }; openTools(9) }
                                    DrawerNavEntry("Network Hub (FTP/Scan)", Icons.Default.Lan) { scope.launch { drawerState.close() }; openTools(7) }
                                    DrawerNavEntry("Utilities", Icons.Default.Build) { scope.launch { drawerState.close() }; openTools(6) }
                                    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                                    DrawerNavEntry("Permissions & Access", Icons.Default.Security) { scope.launch { drawerState.close() }; navController.navigate(AppRoutes.ACCESS) }
                                    DrawerNavEntry("Settings & Theme", Icons.Default.Settings) { scope.launch { drawerState.close() }; navController.navigate(AppRoutes.SETTINGS) }
                                }
                            }
                        }
                    ) {
                        Scaffold(
                            containerColor = BgDeep,
                            bottomBar = {
                                if (showBottomBar) {
                                    NavigationBar(containerColor = SurfaceCard) {
                                        PrimaryNavTab.entries.forEach { tab ->
                                            NavigationBarItem(
                                                selected = currentRoute == tab.route,
                                                onClick = { navigatePrimary(tab.route) },
                                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                                label = { Text(tab.label, maxLines = 1, fontSize = 11.sp) },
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
                            }
                        ) { padding ->
                            val startDest = when {
                                userPrefs == null -> AppRoutes.HOME
                                !userPrefs!!.onboardingCompleted -> AppRoutes.ONBOARDING
                                else -> AppRoutes.HOME
                            }
                            Box(modifier = Modifier.fillMaxSize().background(BgDeep).padding(padding)) {
                                NavHost(
                                    navController = navController,
                                    startDestination = startDest
                                ) {
                                    composable(AppRoutes.ONBOARDING) {
                                        OnboardingScreen(
                                            permissions = permStatuses,
                                            onRefreshPermissions = { permStatuses = permissionStatusManager.getAllStatuses() },
                                            onContinue = {
                                                scope.launch { preferencesDataStore.setOnboardingCompleted(true) }
                                                navController.navigate(AppRoutes.HOME) {
                                                    popUpTo(AppRoutes.ONBOARDING) { inclusive = true }
                                                }
                                            }
                                        )
                                    }
                                    composable(AppRoutes.HOME) {
                                        HomeScreen(
                                            onOpenDrawer = { scope.launch { drawerState.open() } },
                                            onOpenFolder = openFolder,
                                            onOpenTransfer = { navigatePrimary(AppRoutes.TRANSFER) },
                                            onOpenStorage = { navigatePrimary(AppRoutes.STORAGE) },
                                            onOpenToolsTab = openTools,
                                            onOpenPermissions = { navController.navigate(AppRoutes.ACCESS) },
                                            onOpenSettings = { navController.navigate(AppRoutes.SETTINGS) }
                                        )
                                    }
                                    composable(AppRoutes.FILES) {
                                        FilesScreen(
                                            onOpenAccessTab = { navController.navigate(AppRoutes.ACCESS) },
                                            onOpenTvTab = { navigatePrimary(AppRoutes.TRANSFER) },
                                            onOpenAppsManager = { openTools(1) },
                                            externalPathToOpen = pendingFolderJump,
                                            onExternalPathConsumed = { pendingFolderJump = null }
                                        )
                                    }
                                    composable(AppRoutes.TRANSFER) {
                                        TvShareScreen()
                                    }
                                    composable(AppRoutes.STORAGE) {
                                        StorageHubScreen(onJumpToFolder = openFolder)
                                    }
                                    composable(AppRoutes.MORE) {
                                        MoreScreen(
                                            onOpenToolsTab = openTools,
                                            onOpenPermissions = { navController.navigate(AppRoutes.ACCESS) },
                                            onOpenSettings = { navController.navigate(AppRoutes.SETTINGS) },
                                            onOpenOnboarding = {
                                                permStatuses = permissionStatusManager.getAllStatuses()
                                                navController.navigate(AppRoutes.ONBOARDING)
                                            },
                                            onOpenRecovery = { navigatePrimary(AppRoutes.STORAGE) }
                                        )
                                    }
                                    composable(AppRoutes.TOOLS) {
                                        ToolsScreen(
                                            initialTab = toolsInitialTab,
                                            onJumpToFolder = openFolder
                                        )
                                    }
                                    composable(AppRoutes.ACCESS) {
                                        AccessScreen()
                                    }
                                    composable(AppRoutes.SETTINGS) {
                                        SettingsScreen(
                                            onBack = { navController.popBackStack() },
                                            onReplayOnboarding = {
                                                permStatuses = permissionStatusManager.getAllStatuses()
                                                navController.navigate(AppRoutes.ONBOARDING)
                                            }
                                        )
                                    }
                                }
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
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                OmniVaultApp.instance.linkBridgeStore.addItem(sharedText, "Phone")
                Toast.makeText(this, "Sent link to TV Bridge!", Toast.LENGTH_LONG).show()
                openTvRequested.value = true
            }
        }
        val openDrop = intent.getBooleanExtra("extra_open_tv_drop", false) ||
            intent.extras?.get("extra_open_tv_drop")?.toString()?.equals("true", ignoreCase = true) == true
        if (openDrop) {
            openTvRequested.value = true
        }
        val targetTab = intent.extras?.get("extra_open_tools_tab")?.toString()?.toIntOrNull()
        if (targetTab != null && targetTab in 0..10) {
            openToolsTabRequested.value = targetTab
        }
        val data = intent.data
        if (data != null && data.scheme == "omnivault" && data.host == "oauth" && data.path == "/callback") {
            val code = data.getQueryParameter("code")
            val state = data.getQueryParameter("state")
            val err = data.getQueryParameter("error")
            if (!err.isNullOrBlank()) {
                Toast.makeText(this, "Cloud sign-in cancelled/failed: $err", Toast.LENGTH_LONG).show()
            } else if (!code.isNullOrBlank()) {
                val store = OmniVaultApp.instance.cloudAccountStore
                val session = store.consumePendingSession(state)
                if (session != null) {
                    val client = com.omnivault.explorer.network.clients.CloudStorageClient(store)
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                        val res = client.exchangeAuthCode(session, code)
                        res.onSuccess {
                            Toast.makeText(this@MainActivity, "Connected ${session.provider.displayName}!", Toast.LENGTH_LONG).show()
                        }.onFailure { e ->
                            Toast.makeText(this@MainActivity, "OAuth token error: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    Toast.makeText(this, "OAuth session expired or state mismatch", Toast.LENGTH_LONG).show()
                }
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

@Composable
private fun DrawerNavEntry(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        label = { Text(label, fontSize = 13.sp, color = TextPrimary) },
        icon = { Icon(icon, contentDescription = label, tint = AccentCyan, modifier = Modifier.size(20.dp)) },
        selected = false,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}
