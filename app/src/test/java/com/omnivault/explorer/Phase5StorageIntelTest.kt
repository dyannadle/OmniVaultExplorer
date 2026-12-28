package com.omnivault.explorer

import com.omnivault.explorer.core.CategoryBreakdown
import com.omnivault.explorer.core.DuplicateGroup
import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileSource
import com.omnivault.explorer.core.StorageAnalysis
import com.omnivault.explorer.core.database.OmniVaultDatabase
import com.omnivault.explorer.tools.CleanupActionType
import com.omnivault.explorer.tools.DocumentParsers
import com.omnivault.explorer.tools.FolderUsage
import com.omnivault.explorer.tools.RecommendationSeverity
import com.omnivault.explorer.tools.StorageAnalyzer
import com.omnivault.explorer.tools.StorageIntelligence
import com.omnivault.explorer.tools.TreemapNode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Phase5StorageIntelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun treemapLayoutCoversBoundsAndHandlesEdgeCases() {
        assertTrue(StorageIntelligence.computeTreemapLayout(emptyList(), 360f, 200f).isEmpty())
        assertTrue(StorageIntelligence.computeTreemapLayout(listOf(TreemapNode("Zero", null, 0L, 0xFF000000, false)), 360f, 200f).isEmpty())
        assertTrue(StorageIntelligence.computeTreemapLayout(listOf(TreemapNode("A", null, 100L, 0xFF38BDF8, false)), 0f, 200f).isEmpty())

        val single = StorageIntelligence.computeTreemapLayout(
            listOf(TreemapNode("Only", "/tmp/only", 500L, 0xFF38BDF8, true)),
            300f,
            180f
        )
        assertEquals(1, single.size)
        assertEquals(300f, single[0].w, 0.01f)
        assertEquals(180f, single[0].h, 0.01f)

        val nodes = listOf(
            TreemapNode("Movies", "/sd/Movies", 600L, 0xFF38BDF8, true),
            TreemapNode("DCIM", "/sd/DCIM", 300L, 0xFF34D399, true),
            TreemapNode("Download", "/sd/Download", 150L, 0xFFA78BFA, true),
            TreemapNode("Docs", "/sd/Docs", 50L, 0xFFFBBF24, true),
            TreemapNode("IgnoredZero", "/sd/Empty", 0L, 0xFF94A3B8, true)
        )
        val rects = StorageIntelligence.computeTreemapLayout(nodes, 400f, 200f)
        assertEquals(4, rects.size)
        val totalArea = rects.sumOf { (it.w * it.h).toDouble() }
        assertEquals(400.0 * 200.0, totalArea, 0.5)
        for (r in rects) {
            assertTrue("Width must be positive: $r", r.w > 0f)
            assertTrue("Height must be positive: $r", r.h > 0f)
            assertTrue("X out of bounds: $r", r.x >= -0.01f && r.x + r.w <= 400.01f)
            assertTrue("Y out of bounds: $r", r.y >= -0.01f && r.y + r.h <= 200.01f)
        }
    }

    @Test
    fun cleanupRecommendationsSurfaceDuplicatesApksEmptyAndLarge() {
        val now = 1_800_000_000_000L
        val thirtyDaysAgo = now - 30L * 24L * 60L * 60L * 1000L
        val analysis = StorageAnalysis(
            totalScannedBytes = 800L * 1024L * 1024L,
            totalFiles = 12,
            categories = listOf(CategoryBreakdown("Videos", 500L * 1024L * 1024L, 2, 0xFF38BDF8)),
            largestFiles = listOf(
                FileEntry("big_movie.mp4", "/sd/Movies/big_movie.mp4", false, 300L * 1024L * 1024L, now, false, source = FileSource.LOCAL),
                FileEntry("old_app.apk", "/sd/Download/old_app.apk", false, 80L * 1024L * 1024L, thirtyDaysAgo, false, source = FileSource.LOCAL)
            ),
            duplicates = listOf(
                DuplicateGroup(
                    hash = "abc123",
                    sizeEach = 120L * 1024L * 1024L,
                    files = listOf(
                        FileEntry("copy1.mp4", "/sd/DCIM/copy1.mp4", false, 120L * 1024L * 1024L, now, false, source = FileSource.LOCAL),
                        FileEntry("copy2.mp4", "/sd/Download/copy2.mp4", false, 120L * 1024L * 1024L, now, false, source = FileSource.LOCAL)
                    )
                )
            ),
            scannedAt = now,
            folders = listOf(FolderUsage("Download", "/sd/Download", 250L * 1024L * 1024L, 8, 0xFFA78BFA)),
            emptyFolders = listOf("/sd/TempEmpty"),
            reclaimableDuplicateBytes = 120L * 1024L * 1024L,
            rootPath = "/sd"
        )

        val recs = StorageIntelligence.buildCleanupRecommendations(analysis, now)
        assertTrue(recs.any { it.actionType == CleanupActionType.REVIEW_DUPLICATES && it.severity == RecommendationSeverity.HIGH })
        assertTrue(recs.any { it.id == "old_apks" && it.actionType == CleanupActionType.OPEN_FOLDER })
        assertTrue(recs.any { it.id == "large_files" && it.actionType == CleanupActionType.REVIEW_LARGE_FILES })
        assertTrue(recs.any { it.id == "downloads_bloat" })
        assertTrue(recs.any { it.actionType == CleanupActionType.CLEAN_EMPTY_FOLDERS })
        assertEquals("duplicates", recs.first().id)
    }

    @Test
    fun folderAggregationAndEmptyFolderDetection() = runBlocking {
        val root = tempFolder.newFolder("mock_sd")
        val movies = File(root, "Movies").apply { mkdirs() }
        val docs = File(root, "Documents/nested").apply { mkdirs() }
        val emptyDir = File(root, "LeftoverEmpty").apply { mkdirs() }
        File(movies, "clip.mp4").writeBytes(ByteArray(2048))
        File(docs, "report.txt").writeBytes(ByteArray(512))
        File(root, "root_note.md").writeBytes(ByteArray(128))

        val res = StorageAnalyzer.analyze(root.absolutePath)
        assertEquals(3, res.totalFiles)
        assertEquals(2048L + 512L + 128L, res.totalScannedBytes)
        assertEquals("Movies", res.folders.first().name)
        assertEquals(2048L, res.folders.first().bytes)
        assertTrue("Expected empty folder ${emptyDir.absolutePath} in ${res.emptyFolders}", res.emptyFolders.contains(emptyDir.absolutePath))
        assertTrue(res.recommendations.any { it.actionType == CleanupActionType.CLEAN_EMPTY_FOLDERS })
    }

    @Test
    fun csvAndJsonReportExportRoundTripWithPhase4Parsers() {
        val analysis = StorageAnalysis(
            totalScannedBytes = 10_000L,
            totalFiles = 3,
            categories = listOf(CategoryBreakdown("Documents", 10_000L, 3, 0xFFFBBF24)),
            largestFiles = listOf(
                FileEntry("Q4, \"Summary\".pdf", "/sd/Docs/Q4, \"Summary\".pdf", false, 8_000L, 1_700_000_000_000L, false, source = FileSource.LOCAL)
            ),
            duplicates = emptyList(),
            scannedAt = 1_700_000_000_000L,
            folders = listOf(FolderUsage("Docs", "/sd/Docs", 10_000L, 3, 0xFF38BDF8)),
            emptyFolders = emptyList(),
            durationMs = 42L,
            rootPath = "/sd"
        )

        val csv = StorageIntelligence.exportCsv(analysis)
        val rows = DocumentParsers.parseCsv(csv)
        assertTrue(rows.size >= 4)
        assertEquals(listOf("Section", "Name", "PathOrDetail", "Count", "Bytes", "SharePct"), rows[0])
        assertTrue(rows.any { it[0] == "LargeFile" && it[1] == "Q4, \"Summary\".pdf" })

        val json = StorageIntelligence.exportJson(analysis)
        val validated = DocumentParsers.formatJson(json)
        assertTrue("Exported JSON must be strictly valid: ${validated.exceptionOrNull()}\n$json", validated.isSuccess)
        assertTrue(json.contains("\"durationMs\": 42"))
        assertTrue(json.contains("\\\"Summary\\\""))
    }

    @Test
    fun migration2To3CreatesStorageScanHistoryTable() {
        val sql = OmniVaultDatabase.SQL_CREATE_STORAGE_SCAN_HISTORY
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS `storage_scan_history`"))
        assertTrue(sql.contains("`totalScannedBytes` INTEGER NOT NULL"))
        assertTrue(sql.contains("`reclaimableBytes` INTEGER NOT NULL"))
        assertTrue(sql.contains("`durationMs` INTEGER NOT NULL"))
    }

    @Test
    fun storageDeltaComputesGrowthAndSavingsAccurately() {
        assertNull(StorageIntelligence.computeStorageDeltaBytes(500L, null))
        assertEquals(200L, StorageIntelligence.computeStorageDeltaBytes(700L, 500L))
        assertEquals(-150L, StorageIntelligence.computeStorageDeltaBytes(350L, 500L))
        assertEquals("+2.0 MB", StorageIntelligence.formatDeltaCompact(2L * 1024L * 1024L))
        assertEquals("-512 B", StorageIntelligence.formatDeltaCompact(-512L))
        assertEquals("Movies", StorageIntelligence.topLevelFolderName("/storage/emulated/0", "/storage/emulated/0/Movies/a.mp4"))
        assertEquals("(Root files)", StorageIntelligence.topLevelFolderName("/storage/emulated/0", "/storage/emulated/0/note.txt"))
    }
}
