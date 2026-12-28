package com.omnivault.explorer

import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.navigation.AppRoutes
import com.omnivault.explorer.core.navigation.PrimaryNavTab
import com.omnivault.explorer.core.permissions.PermissionStatusManager
import com.omnivault.explorer.tools.PowerUtilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1FoundationTest {

    @Test
    fun primaryNavigationTabsMatchSpec() {
        val labels = PrimaryNavTab.entries.map { it.label }
        assertEquals(listOf("Home", "Files", "Transfer", "Storage", "More"), labels)
        assertEquals(AppRoutes.primaryRoutes.size, PrimaryNavTab.entries.size)
        assertEquals(AppRoutes.primaryRoutes.distinct().size, AppRoutes.primaryRoutes.size)
        assertTrue(AppRoutes.allRoutes.containsAll(AppRoutes.primaryRoutes))
        assertTrue(AppRoutes.allRoutes.contains(AppRoutes.ONBOARDING))
        assertTrue(AppRoutes.allRoutes.contains(AppRoutes.SETTINGS))
    }

    @Test
    fun permissionSummaryNeverFakesFullAccess() {
        assertEquals(
            "Limited (SAF / App Storage)",
            PermissionStatusManager.summarizeAccessMode(allFilesGranted = false, hasShizuku = false, hasRoot = false)
        )
        assertEquals(
            "Limited (SAF / App Storage)",
            PermissionStatusManager.summarizeAccessMode(allFilesGranted = false, hasShizuku = true, hasRoot = false)
        )
        assertEquals(
            "Shared Storage Ready",
            PermissionStatusManager.summarizeAccessMode(allFilesGranted = true, hasShizuku = false, hasRoot = false)
        )
        assertEquals(
            "Full Storage + Shizuku",
            PermissionStatusManager.summarizeAccessMode(allFilesGranted = true, hasShizuku = true, hasRoot = false)
        )
        assertEquals(
            "Full Storage + Root",
            PermissionStatusManager.summarizeAccessMode(allFilesGranted = true, hasShizuku = true, hasRoot = true)
        )
    }

    @Test
    fun privateLanAndTailscaleIpValidation() {
        assertTrue(FileUtils.isPrivateLanIp("192.168.0.6"))
        assertTrue(FileUtils.isPrivateLanIp("10.0.0.15"))
        assertTrue(FileUtils.isPrivateLanIp("172.16.5.2"))
        assertTrue(FileUtils.isPrivateLanIp("100.64.12.34"))
        assertFalse(FileUtils.isPrivateLanIp("103.189.221.240"))
        assertFalse(FileUtils.isPrivateLanIp("8.8.8.8"))
        assertFalse(FileUtils.isPrivateLanIp("not-an-ip"))
    }

    @Test
    fun fileTypeDetectionHandlesUnicodeAndCase() {
        assertTrue(FileUtils.isVideo("movie_हिंदी.MKV"))
        assertTrue(FileUtils.isImage("vacation_2026.WebP"))
        assertTrue(FileUtils.isPdf("report.PDF"))
        assertTrue(FileUtils.isArchive("backup.zip"))
        assertTrue(FileUtils.isApk("OmniVaultExplorer-v4.0.apk"))
        assertFalse(FileUtils.isVideo("notes.txt"))
    }

    @Test
    fun powerUtilitiesHashAndDiffWork() {
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            PowerUtilities.hashText("hello", "SHA-256")
        )
        val diff = PowerUtilities.diffLines("a\nb", "a\nc")
        assertTrue(diff.any { it.first == '=' && it.second.contains("a") })
        assertTrue(diff.any { it.first == '-' && it.second.contains("b") })
        assertTrue(diff.any { it.first == '+' && it.second.contains("c") })
    }
}
