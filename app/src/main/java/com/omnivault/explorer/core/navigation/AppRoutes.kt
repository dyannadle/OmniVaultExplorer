package com.omnivault.explorer.core.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.ui.graphics.vector.ImageVector

object AppRoutes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val FILES = "files"
    const val TRANSFER = "transfer"
    const val STORAGE = "storage"
    const val MORE = "more"
    const val TOOLS = "tools"
    const val ACCESS = "access"
    const val SETTINGS = "settings"

    val primaryRoutes = listOf(HOME, FILES, TRANSFER, STORAGE, MORE)
    val allRoutes = listOf(ONBOARDING, HOME, FILES, TRANSFER, STORAGE, MORE, TOOLS, ACCESS, SETTINGS)
}

enum class PrimaryNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HOME(AppRoutes.HOME, "Home", Icons.Default.Home),
    FILES(AppRoutes.FILES, "Files", Icons.Default.Folder),
    TRANSFER(AppRoutes.TRANSFER, "Transfer", Icons.Default.SwapHoriz),
    STORAGE(AppRoutes.STORAGE, "Storage", Icons.Default.PieChart),
    MORE(AppRoutes.MORE, "More", Icons.Default.MoreHoriz)
}
