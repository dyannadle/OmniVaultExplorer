package com.omnivault.explorer

import com.omnivault.explorer.core.CrashReportStore
import com.omnivault.explorer.core.ResponsiveLayout
import com.omnivault.explorer.core.WindowWidthClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Phase9PolishTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun crashReportSanitizesSecretsAndCapsSize() {
        val raw = "GET http://192.168.0.5:8080/api?password=MySecret123&token=abc999&pin=1234\n" +
            "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig\n" +
            "x".repeat(12_000)

        val cleaned = CrashReportStore.sanitize(raw)
        assertFalse("Password must be redacted", cleaned.contains("MySecret123"))
        assertFalse("Token must be redacted", cleaned.contains("abc999"))
        assertFalse("PIN must be redacted", cleaned.contains("1234"))
        assertFalse("Bearer token must be redacted", cleaned.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertTrue(cleaned.contains("[REDACTED]"))
        assertTrue(cleaned.endsWith("...[truncated]"))
        assertTrue(cleaned.length <= CrashReportStore.MAX_TRACE_CHARS + 32)
    }

    @Test
    fun crashReportRollingHistoryRetainsLatestFiveEntries() {
        val logFile = File(tempFolder.root, "crash_history.log")
        for (i in 1..8) {
            val entry = CrashReportStore.formatEntry(
                timestamp = "2026-12-28 12:0$i:00",
                versionName = "4.8.0-phase9-rc1",
                versionCode = 18,
                apiLevel = 35,
                threadName = "main",
                stackTrace = "IllegalStateException: crash #$i"
            )
            CrashReportStore.appendRolling(logFile, entry)
        }
        val entries = CrashReportStore.readEntries(logFile)
        assertEquals(CrashReportStore.MAX_ENTRIES, entries.size)
        assertTrue("Newest crash should be first", entries.first().contains("crash #8"))
        assertTrue("Oldest retained crash should be #4", entries.last().contains("crash #4"))
        assertFalse(entries.any { it.contains("crash #3") })
    }

    @Test
    fun responsiveLayoutBreakpointsAndGridColumns() {
        assertEquals(WindowWidthClass.COMPACT, ResponsiveLayout.widthClass(360))
        assertEquals(WindowWidthClass.COMPACT, ResponsiveLayout.widthClass(599))
        assertEquals(WindowWidthClass.MEDIUM, ResponsiveLayout.widthClass(600))
        assertEquals(WindowWidthClass.MEDIUM, ResponsiveLayout.widthClass(839))
        assertEquals(WindowWidthClass.EXPANDED, ResponsiveLayout.widthClass(840))
        assertEquals(WindowWidthClass.EXPANDED, ResponsiveLayout.widthClass(1280))

        assertEquals(2, ResponsiveLayout.gridColumns(400))
        assertEquals(3, ResponsiveLayout.gridColumns(700))
        assertEquals(4, ResponsiveLayout.gridColumns(1024))
        assertTrue(ResponsiveLayout.MIN_TOUCH_TARGET_DP >= 48)
        assertTrue(ResponsiveLayout.STREAMING_BUFFER_BYTES in 16_384..131_072)
    }

    @Test
    fun responsivePaddingScalesCleanlyAcrossFormFactors() {
        assertTrue(ResponsiveLayout.contentHorizontalPaddingDp(360) < ResponsiveLayout.contentHorizontalPaddingDp(720))
        assertTrue(ResponsiveLayout.contentHorizontalPaddingDp(720) < ResponsiveLayout.contentHorizontalPaddingDp(1080))
    }
}
