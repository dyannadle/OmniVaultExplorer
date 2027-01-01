package com.omnivault.explorer

import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileSource
import com.omnivault.explorer.tools.AiProviderRegistry
import com.omnivault.explorer.tools.AiProviderStatus
import com.omnivault.explorer.tools.AutomationActionType
import com.omnivault.explorer.tools.AutomationRule
import com.omnivault.explorer.tools.AutomationRulesEngine
import com.omnivault.explorer.tools.LocalOfflineAiProvider
import com.omnivault.explorer.tools.NaturalLanguageSearch
import com.omnivault.explorer.tools.SearchMediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Phase8AiAutomationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun nlSearchParsesTypesSizesDatesLocationsAndKeywords() {
        val f1 = NaturalLanguageSearch.parse("large PDFs over 5mb from last 7 days in Download invoice")
        assertEquals(SearchMediaKind.PDF, f1.mediaKind)
        assertEquals(5L * 1024L * 1024L, f1.minSizeBytes)
        assertEquals(7, f1.modifiedWithinDays)
        assertEquals("download", f1.folderHint)
        assertTrue("Expected 'invoice' keyword in ${f1.keywords}", f1.keywords.contains("invoice"))
        assertTrue(f1.describeChips().any { it.contains("PDFs") })

        val f2 = NaturalLanguageSearch.parse("APKs older than 30 days under 200mb")
        assertEquals(SearchMediaKind.APK, f2.mediaKind)
        assertEquals(30, f2.olderThanDays)
        assertEquals(200L * 1024L * 1024L, f2.maxSizeBytes)
    }

    @Test
    fun nlSearchMatcherFiltersFilesAccurately() {
        val now = 1_800_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L
        val filter = NaturalLanguageSearch.parse("PDFs over 1mb last 10 days in Download invoice")

        val match = FileEntry(
            name = "march_invoice.pdf",
            path = "/sd/Download/march_invoice.pdf",
            isDirectory = false,
            size = 3L * 1024L * 1024L,
            lastModified = now - 2 * dayMs,
            isHidden = false,
            source = FileSource.LOCAL
        )
        val tooSmall = match.copy(size = 200_000L)
        val tooOld = match.copy(lastModified = now - 25 * dayMs)
        val wrongFolder = match.copy(path = "/sd/Documents/march_invoice.pdf")
        val wrongType = match.copy(name = "march_invoice.txt")

        assertTrue(NaturalLanguageSearch.matches(match, filter, now))
        assertFalse(NaturalLanguageSearch.matches(tooSmall, filter, now))
        assertFalse(NaturalLanguageSearch.matches(tooOld, filter, now))
        assertFalse(NaturalLanguageSearch.matches(wrongFolder, filter, now))
        assertFalse(NaturalLanguageSearch.matches(wrongType, filter, now))
    }

    @Test
    fun localAiSummarizerAndQaReturnGroundedExcerpts() {
        val doc = "Quarterly invoice summary for March 2026. " +
            "Total bill amount is INR 14,500 paid via UPI. " +
            "Next renewal is scheduled for June 2026. " +
            "Keep this receipt for annual tax filing."
        val summary = LocalOfflineAiProvider.summarize(doc, maxSentences = 2)
        assertEquals(2, summary.summarySentences.size)
        assertTrue(summary.wordCount > 20)
        assertTrue(summary.topKeywords.isNotEmpty())

        val qa = LocalOfflineAiProvider.answerQuestion(doc, "renewal June 2026", maxExcerpts = 2)
        assertTrue(qa.matchingExcerpts.any { it.contains("June 2026") })

        val noMatch = LocalOfflineAiProvider.answerQuestion(doc, "spaceship mars orbit", maxExcerpts = 2)
        assertTrue(noMatch.matchingExcerpts.isEmpty())
    }

    @Test
    fun suggestedTagsAndCleanNamesNormalizeCorrectly() {
        val meta = LocalOfflineAiProvider.suggestMetadata(
            fileName = "IMG_tax_invoice_2026 (1).pdf",
            parentFolder = "Download",
            contentSnippet = "Monthly payment receipt"
        )
        assertTrue(meta.suggestedTags.contains("finance"))
        assertTrue(meta.suggestedTags.contains("pdf"))
        assertEquals("tax invoice 2026.pdf", meta.suggestedCleanName)
    }

    @Test
    fun automationPlanDryRunNeverMutatesAndExecuteMovesSafely() {
        val srcDir = tempFolder.newFolder("dl")
        val dstDir = tempFolder.newFolder("apks")
        val oldTime = System.currentTimeMillis() - 45L * 24L * 60L * 60L * 1000L
        val oldApk = File(srcDir, "old_tool.apk").apply {
            writeText("apkbytes")
            setLastModified(oldTime)
        }
        val freshApk = File(srcDir, "fresh.apk").apply {
            writeText("newbytes")
            setLastModified(System.currentTimeMillis())
        }

        val rule = AutomationRule(
            name = "Move old APKs",
            sourceFolder = srcDir.absolutePath,
            queryFilter = "apks older than 30 days",
            actionType = AutomationActionType.MOVE_TO_FOLDER,
            targetValue = dstDir.absolutePath
        )

        // Dry-run plan must NOT mutate filesystem
        val plan = AutomationRulesEngine.buildPlan(rule)
        assertEquals(1, plan.items.size)
        assertEquals("old_tool.apk", plan.items[0].sourceFile.name)
        assertTrue(oldApk.exists())
        assertFalse(File(dstDir, "old_tool.apk").exists())

        // Execute after explicit approval
        val exec = AutomationRulesEngine.executeApprovedPlan(plan)
        assertEquals(1, exec.succeeded)
        assertEquals(0, exec.failed)
        assertFalse(oldApk.exists())
        assertTrue(File(dstDir, "old_tool.apk").exists())
        assertTrue(freshApk.exists())
    }

    @Test
    fun aiProviderRegistryAndOcrReportHonestStatus() {
        val providers = AiProviderRegistry.listProviders()
        val offline = providers.first { it.id == "local_offline" }
        val ocr = providers.first { it.id == "on_device_ocr" }
        val cloud = providers.first { it.id == "cloud_llm" }
        val ollama = providers.first { it.id == "ollama_lan" }

        assertEquals(AiProviderStatus.READY_OFFLINE, offline.status)
        assertEquals(AiProviderStatus.READY_OFFLINE, ocr.status)
        assertEquals(AiProviderStatus.REQUIRES_API_KEY, cloud.status)
        assertEquals(AiProviderStatus.REQUIRES_ENDPOINT, ollama.status)
    }
}
