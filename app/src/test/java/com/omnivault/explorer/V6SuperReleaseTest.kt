package com.omnivault.explorer

import com.omnivault.explorer.media.SubtitleParser
import com.omnivault.explorer.network.LocalHotspotInfo
import com.omnivault.explorer.network.ResumableTransferEngine
import com.omnivault.explorer.tools.BatchConverter
import com.omnivault.explorer.tools.DiffStatus
import com.omnivault.explorer.tools.FolderDiffEngine
import com.omnivault.explorer.tools.SmartOcrEngine
import com.omnivault.explorer.tools.SqliteInspector
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.Deflater

class V6SuperReleaseTest {

    @Test
    fun subtitleParser_parsesSrtAndVttAndBinarySearches() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            <i>Hello</i> OmniVault!

            2
            00:00:05,000 --> 00:00:08,000
            Second cue line
        """.trimIndent()
        val cues = SubtitleParser.parse(srt)
        assertEquals(2, cues.size)
        assertEquals("Hello OmniVault!", cues[0].text)
        assertEquals("Second cue line", SubtitleParser.findCueAt(cues, 6000L)?.text)
        assertNull(SubtitleParser.findCueAt(cues, 4000L))

        val vtt = """
            WEBVTT

            00:10.500 --> 00:12.000
            Short VTT timestamp
        """.trimIndent()
        val vttCues = SubtitleParser.parse(vtt)
        assertEquals(1, vttCues.size)
        assertEquals(10_500L, vttCues[0].startMs)
        assertEquals("01:05", SubtitleParser.formatTimestamp(65_000L))
    }

    @Test
    fun folderDiff_detectsIdenticalModifiedOnlyLeftAndOnlyRight_andCopies() {
        val tmp = Files.createTempDirectory("ov_diff").toFile()
        try {
            val left = File(tmp, "left").apply { mkdirs() }
            val right = File(tmp, "right").apply { mkdirs() }

            File(left, "same.txt").writeText("hello")
            File(right, "same.txt").writeText("hello")
            File(left, "mod.txt").writeText("aaaa")
            File(right, "mod.txt").writeText("bbbb")
            File(left, "onlyL.txt").writeText("left-only")
            File(right, "onlyR.txt").writeText("right-only")

            val report = FolderDiffEngine.compare(left, right, useSha256 = true)
            assertEquals(1, report.identicalCount)
            assertEquals(1, report.modifiedCount)
            assertEquals(1, report.onlyLeftCount)
            assertEquals(1, report.onlyRightCount)

            val onlyLeftEntry = report.entries.first { it.status == DiffStatus.ONLY_LEFT }
            val copyRes = FolderDiffEngine.copyToSide(onlyLeftEntry, leftToRight = true, leftRoot = left, rightRoot = right)
            assertTrue(copyRes.isSuccess)
            assertEquals("left-only", File(right, "onlyL.txt").readText())
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun batchConverter_convertsCsvToJson_textToHtml_andGeneratesStrongPassword() {
        val json = BatchConverter.csvToJson("name,role\nAlice,Admin\nBob,\"QA, Lead\"")
        assertTrue(json.contains("\"name\": \"Alice\""))
        assertTrue(json.contains("\"role\": \"QA, Lead\""))

        val html = BatchConverter.textToHtmlDocument("Note <1>", "# Heading\nHello **world**")
        assertTrue(html.contains("<title>Note &lt;1&gt;</title>"))
        assertTrue(html.contains("<h1>Heading</h1>"))

        val pw = BatchConverter.generatePassword(length = 20, includeSymbols = true)
        assertEquals(20, pw.length)
        val label = BatchConverter.passwordStrengthLabel(pw)
        assertTrue(label.isNotBlank())
    }

    @Test
    fun resumableTransfer_pausesResumesAndVerifiesSha256() {
        val tmp = Files.createTempDirectory("ov_resume").toFile()
        try {
            val src = File(tmp, "big.bin")
            val payload = ByteArray(600 * 1024) { i -> (i * 31 % 251).toByte() }
            src.writeBytes(payload)
            val dst = File(tmp, "out.bin")

            val paused = ResumableTransferEngine.copyWithResume(
                source = src,
                dest = dst,
                simulateStopAfterBytes = 256 * 1024L,
                verifySha256 = true
            )
            assertTrue(paused.isFailure)
            assertTrue(ResumableTransferEngine.partFile(dst).exists())
            assertTrue(ResumableTransferEngine.metaFile(dst).exists())

            val resumed = ResumableTransferEngine.copyWithResume(
                source = src,
                dest = dst,
                simulateStopAfterBytes = null,
                verifySha256 = true
            ).getOrThrow()
            assertEquals(256 * 1024L, resumed.resumedFromBytes)
            assertTrue(resumed.sha256Verified)
            assertArrayEquals(payload, dst.readBytes())
            assertFalse(ResumableTransferEngine.partFile(dst).exists())
            assertEquals(5L, ResumableTransferEngine.computeEtaSeconds(500L, 100L))
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun smartOcrEngine_extractsLiteralAndFlatePdfText() {
        val uncompressed = "(Hello Digital PDF) Tj".toByteArray(Charsets.ISO_8859_1)
        assertEquals("Hello Digital PDF", SmartOcrEngine.extractLiteralPdfText(uncompressed))

        val rawStream = "BT (Compressed Invoice 2027) Tj ET".toByteArray(Charsets.ISO_8859_1)
        val deflater = Deflater()
        deflater.setInput(rawStream)
        deflater.finish()
        val buf = ByteArray(256)
        val len = deflater.deflate(buf)
        deflater.end()
        val fakePdf = "stream\n".toByteArray(Charsets.ISO_8859_1) +
            buf.copyOf(len) +
            "\nendstream".toByteArray(Charsets.ISO_8859_1)
        assertTrue(SmartOcrEngine.extractLiteralPdfText(fakePdf).contains("Compressed Invoice 2027"))
    }

    @Test
    fun hotspotQrPayload_escapesSpecialChars() {
        val inactive = LocalHotspotInfo(active = false, ssid = "MyAP", passphrase = "pass")
        assertEquals("", inactive.wifiQrPayload())

        val active = LocalHotspotInfo(active = true, ssid = "Omni:AP;1", passphrase = "a,b\\c")
        assertEquals("WIFI:T:WPA;S:Omni\\:AP\\;1;P:a\\,b\\\\c;;", active.wifiQrPayload())
    }

    @Test
    fun sqliteInspector_allowsOnlyReadOnlyQueries() {
        assertTrue(SqliteInspector.isSafeReadOnlyQuery("SELECT * FROM users LIMIT 10;"))
        assertTrue(SqliteInspector.isSafeReadOnlyQuery("PRAGMA table_info(users)"))
        assertTrue(SqliteInspector.isSafeReadOnlyQuery("WITH t AS (SELECT 1) SELECT * FROM t"))
        assertFalse(SqliteInspector.isSafeReadOnlyQuery("DELETE FROM users"))
        assertFalse(SqliteInspector.isSafeReadOnlyQuery("DROP TABLE users"))
        assertFalse(SqliteInspector.isSafeReadOnlyQuery("SELECT 1; DROP TABLE users"))
        assertFalse(SqliteInspector.isSafeReadOnlyQuery("UPDATE users SET a=1"))
    }
}
