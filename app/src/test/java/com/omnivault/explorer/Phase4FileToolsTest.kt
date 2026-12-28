package com.omnivault.explorer

import com.omnivault.explorer.tools.DocumentParsers
import com.omnivault.explorer.tools.TarGzipManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Phase4FileToolsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun tarGzipRoundTripCreateInspectAndExtract() = runBlocking {
        val srcDir = tempFolder.newFolder("src_pack")
        val nestedDir = File(srcDir, "sub").apply { mkdirs() }
        val fileA = File(srcDir, "notes.txt").apply { writeText("Hello Phase 4!") }
        val fileB = File(nestedDir, "data.json").apply { writeText("""{"ok":true,"n":42}""") }
        val unicodeFile = File(srcDir, "résumé.txt").apply { writeText("café") }

        val archive = File(tempFolder.root, "bundle.tar.gz")
        val createRes = TarGzipManager.createTarGzip(listOf(srcDir), archive)
        assertTrue("Expected TAR.GZ creation success: ${createRes.exceptionOrNull()}", createRes.isSuccess)
        assertTrue(archive.exists() && archive.length() > 0L)

        val inspectRes = TarGzipManager.inspectArchive(archive)
        assertTrue("Expected inspect success: ${inspectRes.exceptionOrNull()}", inspectRes.isSuccess)
        val names = inspectRes.getOrThrow().map { it.name }
        assertTrue("Missing notes.txt in $names", names.any { it.endsWith("src_pack/notes.txt") })
        assertTrue("Missing sub/data.json in $names", names.any { it.endsWith("src_pack/sub/data.json") })
        assertTrue("Missing unicode file in $names", names.any { it.endsWith("résumé.txt") })

        val outDir = tempFolder.newFolder("extracted")
        val extractRes = TarGzipManager.extractArchive(archive, outDir)
        assertTrue("Expected extract success: ${extractRes.exceptionOrNull()}", extractRes.isSuccess)
        assertEquals(3, extractRes.getOrThrow())
        assertEquals("Hello Phase 4!", File(outDir, "src_pack/notes.txt").readText())
        assertEquals(fileB.readText(), File(outDir, "src_pack/sub/data.json").readText())
        assertEquals("café", File(outDir, "src_pack/${unicodeFile.name}").readText())
    }

    @Test
    fun tarSlipPathTraversalRejected() {
        val destDir = tempFolder.newFolder("safe_dest")
        assertNull(TarGzipManager.safeResolve(destDir, "../../evil.txt"))
        assertNull(TarGzipManager.safeResolve(destDir, "sub/../../../outside.sh"))
        assertNull(TarGzipManager.safeResolve(destDir, "bad\u0000name.txt"))
        assertNull(TarGzipManager.safeResolve(destDir, ""))

        // Leading slashes are stripped so absolute-looking entries stay confined to destDir
        val confined = TarGzipManager.safeResolve(destDir, "/etc/passwd")
        assertNotNull(confined)
        assertTrue(confined!!.canonicalPath.startsWith(destDir.canonicalPath + File.separator))

        val normal = TarGzipManager.safeResolve(destDir, "folder/file.txt")
        assertNotNull(normal)
        assertEquals(File(destDir, "folder/file.txt").canonicalPath, normal!!.canonicalPath)
    }

    @Test
    fun gzipSingleFileRoundTrip() = runBlocking {
        val orig = File(tempFolder.root, "log.txt").apply {
            writeText("OmniVault line\n".repeat(120))
        }
        val gzFile = File(tempFolder.root, "log.txt.gz")
        val gzRes = TarGzipManager.gzipSingleFile(orig, gzFile)
        assertTrue(gzRes.isSuccess)
        assertTrue(gzFile.length() < orig.length())
        assertTrue(TarGzipManager.isGzipOnly(gzFile.name))
        assertFalse(TarGzipManager.isTarLike(gzFile.name))

        val outDir = tempFolder.newFolder("gz_out")
        val extractRes = TarGzipManager.extractArchive(gzFile, outDir)
        assertTrue(extractRes.isSuccess)
        assertEquals(1, extractRes.getOrThrow())
        assertEquals(orig.readText(), File(outDir, "log.txt").readText())
    }

    @Test
    fun corruptArchiveReturnsFailureCleanly() = runBlocking {
        val corrupt = File(tempFolder.root, "broken.tar.gz").apply {
            writeBytes(byteArrayOf(0x12, 0x34, 0x56, 0x78, 0x00))
        }
        assertTrue(TarGzipManager.inspectArchive(corrupt).isFailure)
        assertTrue(TarGzipManager.extractArchive(corrupt, tempFolder.newFolder("broken_out")).isFailure)
        assertTrue(TarGzipManager.inspectArchive(File(tempFolder.root, "missing.tar.gz")).isFailure)
    }

    @Test
    fun csvParserHandlesQuotedCommasEscapedQuotesAndCrlf() {
        val csv = "name,role,note\r\n\"Doe, Jane\",\"Lead\",\"She said \"\"hello\"\"\"\r\nBob,Dev,plain\n"
        val rows = DocumentParsers.parseCsv(csv)
        assertEquals(3, rows.size)
        assertEquals(listOf("name", "role", "note"), rows[0])
        assertEquals(listOf("Doe, Jane", "Lead", "She said \"hello\""), rows[1])
        assertEquals(listOf("Bob", "Dev", "plain"), rows[2])
    }

    @Test
    fun jsonValidatorPrettyPrintAndMinify() {
        val compact = """{"app":"OmniVault","phase":4,"tags":["tar","csv","md"],"nested":{"ok":true,"empty":{},"arr":[]},"nothing":null}"""
        val pretty = DocumentParsers.formatJson(compact)
        assertTrue("Pretty print failed: ${pretty.exceptionOrNull()}", pretty.isSuccess)
        assertTrue(pretty.getOrThrow().contains("\n  \"app\": \"OmniVault\""))
        assertTrue(pretty.getOrThrow().contains("\"empty\": {}"))

        val minified = DocumentParsers.minifyJson(pretty.getOrThrow())
        assertTrue(minified.isSuccess)
        assertEquals(compact, minified.getOrThrow())

        assertTrue(DocumentParsers.formatJson("""{"broken": [1, 2,}""").isFailure)
        assertTrue(DocumentParsers.formatJson("   ").isFailure)
        assertTrue(DocumentParsers.formatJson("""{"a":1} trailing""").isFailure)
    }

    @Test
    fun markdownParserExtractsHeadingsBulletsQuotesCodeAndDivider() {
        val md = """
            # Title
            ## Subtitle
            ### Small Heading
            - First item
            * Second item
            > Quoted text
            ---
            ```kotlin
            val x = 1
            ```
            Plain paragraph line.
        """.trimIndent()

        val blocks = DocumentParsers.parseMarkdown(md)
        assertEquals(9, blocks.size)
        assertEquals(DocumentParsers.MdBlock.Heading(1, "Title"), blocks[0])
        assertEquals(DocumentParsers.MdBlock.Heading(2, "Subtitle"), blocks[1])
        assertEquals(DocumentParsers.MdBlock.Heading(3, "Small Heading"), blocks[2])
        assertEquals(DocumentParsers.MdBlock.Bullet("First item"), blocks[3])
        assertEquals(DocumentParsers.MdBlock.Bullet("Second item"), blocks[4])
        assertEquals(DocumentParsers.MdBlock.Quote("Quoted text"), blocks[5])
        assertEquals(DocumentParsers.MdBlock.Divider, blocks[6])
        assertEquals(DocumentParsers.MdBlock.Code("val x = 1"), blocks[7])
        assertEquals(DocumentParsers.MdBlock.Paragraph("Plain paragraph line."), blocks[8])
    }
}
