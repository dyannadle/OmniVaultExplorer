package com.omnivault.explorer.tools

import java.util.Locale

enum class AiProviderStatus {
    READY_OFFLINE,
    REQUIRES_API_KEY,
    REQUIRES_ENDPOINT,
    NOT_BUNDLED
}

data class AiProviderDescriptor(
    val id: String,
    val name: String,
    val status: AiProviderStatus,
    val description: String
)

data class DocumentSummaryResult(
    val summarySentences: List<String>,
    val wordCount: Int,
    val estimatedReadMinutes: Int,
    val topKeywords: List<String>,
    val providerName: String
)

data class QaAnswerResult(
    val question: String,
    val matchingExcerpts: List<String>,
    val confidenceNote: String,
    val providerName: String
)

data class SuggestedMetadata(
    val suggestedTags: List<String>,
    val suggestedCleanName: String,
    val reason: String
)

/** Formal provider contract so cloud LLMs or LAN Ollama can be plugged in cleanly later. */
interface AiProvider {
    val descriptor: AiProviderDescriptor
    fun summarize(text: String, maxSentences: Int = 3): DocumentSummaryResult
    fun answerQuestion(text: String, question: String, maxExcerpts: Int = 3): QaAnswerResult
    fun suggestMetadata(fileName: String, parentFolder: String, contentSnippet: String = ""): SuggestedMetadata
}

/**
 * Pure-Kotlin, zero-network, zero-telemetry offline intelligence provider.
 * Uses deterministic extractive scoring and keyword heuristics — never hallucinates.
 */
object LocalOfflineAiProvider : AiProvider {

    override val descriptor = AiProviderDescriptor(
        id = "local_offline",
        name = "On-Device Heuristic Assistant",
        status = AiProviderStatus.READY_OFFLINE,
        description = "Runs 100% offline with zero API keys: extractive summaries, grounded Q&A excerpts, tag & rename suggestions."
    )

    private val STOP_WORDS = setOf(
        "the", "and", "for", "that", "this", "with", "from", "your", "have", "are", "was", "were",
        "will", "would", "could", "should", "about", "into", "over", "after", "before", "what",
        "when", "where", "which", "who", "how", "why", "does", "did", "can", "all", "any", "not",
        "but", "you", "they", "them", "their", "our", "out", "use", "using", "used", "also", "more",
        "than", "then", "just", "been", "being", "some", "such", "only", "very", "here", "there"
    )

    private val TAG_RULES: List<Pair<String, Set<String>>> = listOf(
        "finance" to setOf("invoice", "receipt", "bill", "tax", "bank", "salary", "gst", "payment", "statement", "upi"),
        "work" to setOf("resume", "cv", "offer", "contract", "report", "proposal", "meeting", "slides", "project", "nda"),
        "education" to setOf("notes", "syllabus", "exam", "assignment", "lecture", "chapter", "study", "thesis", "course"),
        "travel" to setOf("ticket", "boarding", "flight", "hotel", "passport", "visa", "itinerary", "booking", "train"),
        "medical" to setOf("prescription", "lab", "blood", "doctor", "hospital", "health", "insurance", "report"),
        "backup" to setOf("backup", "export", "dump", "archive", "snapshot", "manifest"),
        "screenshot" to setOf("screenshot", "screen_shot", "screencap", "capture"),
        "media" to setOf("movie", "clip", "trailer", "episode", "podcast", "recording", "song")
    )

    override fun summarize(text: String, maxSentences: Int): DocumentSummaryResult {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) {
            return DocumentSummaryResult(emptyList(), 0, 0, emptyList(), descriptor.name)
        }
        val words = tokenize(cleaned)
        val wordCount = words.size
        val readMins = ((wordCount + 199) / 200).coerceAtLeast(1)

        val freq = mutableMapOf<String, Int>()
        words.filter { it.length >= 3 && it !in STOP_WORDS }.forEach { w ->
            freq[w] = (freq[w] ?: 0) + 1
        }
        val topKeywords = freq.entries.sortedByDescending { it.value }.take(6).map { it.key }

        val rawSentences = splitSentences(cleaned)
        val ranked = rawSentences.mapIndexed { idx, sentence ->
            val sTokens = tokenize(sentence).filter { it.length >= 3 && it !in STOP_WORDS }
            val tfScore = if (sTokens.isEmpty()) 0.0 else sTokens.sumOf { (freq[it] ?: 0).toDouble() } / kotlin.math.sqrt(sTokens.size.toDouble())
            val posBoost = if (idx == 0) 1.25 else if (idx == 1) 1.1 else 1.0
            val numBoost = if (sentence.any(Char::isDigit)) 1.08 else 1.0
            Triple(idx, sentence, tfScore * posBoost * numBoost)
        }
        val chosen = ranked
            .sortedByDescending { it.third }
            .take(maxSentences.coerceAtLeast(1))
            .sortedBy { it.first }
            .map { it.second }

        return DocumentSummaryResult(
            summarySentences = chosen,
            wordCount = wordCount,
            estimatedReadMinutes = readMins,
            topKeywords = topKeywords,
            providerName = descriptor.name
        )
    }

    override fun answerQuestion(text: String, question: String, maxExcerpts: Int): QaAnswerResult {
        val qTokens = tokenize(question).filter { it.length >= 2 && it !in STOP_WORDS }.toSet()
        if (text.isBlank() || qTokens.isEmpty()) {
            return QaAnswerResult(
                question = question,
                matchingExcerpts = emptyList(),
                confidenceNote = "Enter a document and specific question keywords.",
                providerName = descriptor.name
            )
        }
        val qPhrase = question.trim().lowercase(Locale.ROOT)
        val segments = splitSentences(text).ifEmpty { text.lines().map { it.trim() }.filter { it.isNotEmpty() } }
        val scored = segments.mapNotNull { seg ->
            val lower = seg.lowercase(Locale.ROOT)
            val sTokens = tokenize(seg).toSet()
            val overlap = qTokens.count { it in sTokens }
            val phraseBoost = if (qPhrase.length >= 4 && lower.contains(qPhrase)) 3.0 else 0.0
            val score = overlap.toDouble() + phraseBoost
            if (score > 0.0) seg to score else null
        }.sortedByDescending { it.second }.take(maxExcerpts.coerceAtLeast(1))

        val note = if (scored.isEmpty()) {
            "No matching excerpts found in document (offline grounded lookup does not guess)."
        } else {
            "Matched ${scored.size} grounded excerpt(s) directly from the document."
        }
        return QaAnswerResult(
            question = question,
            matchingExcerpts = scored.map { it.first },
            confidenceNote = note,
            providerName = descriptor.name
        )
    }

    override fun suggestMetadata(fileName: String, parentFolder: String, contentSnippet: String): SuggestedMetadata {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val baseName = if (fileName.contains('.')) fileName.substringBeforeLast('.') else fileName
        val corpus = "$baseName $parentFolder ${contentSnippet.take(1500)}".lowercase(Locale.ROOT)
        val corpusTokens = tokenize(corpus).toSet()

        val tags = linkedSetOf<String>()
        for ((tag, keywords) in TAG_RULES) {
            if (keywords.any { it in corpusTokens || corpus.contains(it) }) {
                tags.add(tag)
            }
        }
        when (ext) {
            "pdf" -> tags.add("pdf")
            "apk" -> tags.add("installer")
            "csv", "xlsx", "xls" -> tags.add("spreadsheet")
            "json", "xml", "yaml", "yml" -> tags.add("data")
            "md", "txt" -> tags.add("notes")
            "zip", "tar", "gz", "tgz", "7z" -> tags.add("archive")
            "mp4", "mkv", "mov", "webm" -> tags.add("video")
            "jpg", "jpeg", "png", "webp" -> tags.add("photo")
        }

        // Produce a clean human-readable filename preserving extension
        var cleanBase = baseName
            .replace(Regex("^(IMG|VID|AUD|DOC|Screenshot)[_-]+", RegexOption.IGNORE_CASE)) { m ->
                when (m.groupValues[1].lowercase(Locale.ROOT)) {
                    "screenshot" -> "Screenshot "
                    else -> ""
                }
            }
            .replace(Regex("\\s*\\(\\d+\\)$"), "") // strip duplicate suffix like " (1)"
            .replace(Regex("[_\\-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanBase.isBlank()) cleanBase = baseName.trim().ifBlank { "file" }
        val cleanName = if (ext.isNotEmpty()) "$cleanBase.$ext" else cleanBase

        val reason = if (tags.isEmpty()) {
            "Basic filename cleanup suggested."
        } else {
            "Inferred from filename, folder, extension, and text keywords."
        }
        return SuggestedMetadata(
            suggestedTags = tags.take(5).toList(),
            suggestedCleanName = cleanName,
            reason = reason
        )
    }

    private fun tokenize(text: String): List<String> =
        text.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }

    private fun splitSentences(text: String): List<String> =
        text.replace("\r\n", "\n")
            .split(Regex("(?<=[.!?])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.length >= 12 }
}

/** Honest registry of AI and OCR providers without fake API keys or fake model claims. */
object AiProviderRegistry {
    fun listProviders(): List<AiProviderDescriptor> = listOf(
        LocalOfflineAiProvider.descriptor,
        AiProviderDescriptor(
            id = "on_device_ocr",
            name = "On-Device OCR (Bundled ML Kit Latin)",
            status = AiProviderStatus.READY_OFFLINE,
            description = "Bundled directly inside OmniVault — recognizes text in photos, screenshots, receipts & scanned PDFs 100% offline with zero Play Services download."
        ),
        AiProviderDescriptor(
            id = "cloud_llm",
            name = "Pluggable Cloud LLM (Gemini / OpenAI-compatible)",
            status = AiProviderStatus.REQUIRES_API_KEY,
            description = "Provider boundary ready. No API keys are bundled or transmitted in this offline-first build."
        ),
        AiProviderDescriptor(
            id = "ollama_lan",
            name = "Self-Hosted Ollama / Local LLM on Wi-Fi",
            status = AiProviderStatus.REQUIRES_ENDPOINT,
            description = "Adapter slot ready for connecting to your own LAN LLM endpoint in a future plugin."
        )
    )
}
