package com.example.ai

import com.example.domain.CodeLanguage
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.math.ln
import kotlin.math.sqrt

enum class SummaryLength(val sentenceCount: Int) {
    SHORT(3),
    MEDIUM(5),
    DETAILED(8)
}

data class KeyInfoReport(
    val wordCount: Int,
    val sentenceCount: Int,
    val estimatedReadMinutes: Int,
    val keywords: List<String>,
    val dates: List<String>,
    val numbersAndAmounts: List<String>,
    val linksAndEmails: List<String>,
    val headings: List<String>,
    val actionItems: List<String>,
    val codeStructure: List<String> = emptyList()
)

data class QaEvidence(
    val paragraphIndex: Int,
    val excerpt: String,
    val confidencePercent: Int
)

data class OfflineQaAnswer(
    val question: String,
    val answerText: String,
    val evidences: List<QaEvidence>,
    val fromCloud: Boolean = false
)

data class TextCleanResult(
    val cleanedText: String,
    val removedSpaces: Int,
    val joinedLines: Int,
    val strippedTags: Int
)

object LocalDocumentAiEngine {

    private val STOP_WORDS = setOf(
        // Ukrainian
        "і", "й", "та", "в", "у", "на", "до", "з", "зі", "із", "за", "по", "від", "про", "при",
        "для", "над", "під", "між", "через", "без", "як", "що", "щоб", "але", "або", "чи",
        "не", "ні", "це", "цей", "ця", "ці", "той", "та", "те", "ті", "він", "вона", "воно",
        "вони", "ми", "ви", "я", "ти", "його", "її", "їх", "наш", "ваш", "свій", "який",
        "яка", "яке", "які", "бути", "був", "була", "було", "були", "буде", "є", "вже", "ще",
        "тут", "там", "коли", "якщо", "тому", "тільки", "дуже", "може", "можна", "треба",
        "також", "після", "перед", "більш", "менш", "усі", "всі", "кожний", "саме",
        // English
        "the", "and", "for", "that", "this", "with", "from", "are", "was", "were", "have",
        "has", "had", "not", "but", "you", "your", "can", "will", "just", "into", "about",
        "over", "under", "between", "after", "before", "more", "most", "some", "such", "only",
        "also", "than", "then", "when", "where", "which", "what", "who", "how", "why", "all",
        "any", "both", "each", "few", "other", "their", "there", "these", "those", "been",
        "being", "does", "did", "done", "very", "here", "should", "could", "would", "they", "them"
    )

    fun summarize(
        text: String,
        fileName: String,
        length: SummaryLength,
        isUk: Boolean
    ): String {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return if (isUk) "Документ порожній — немає тексту для аналізу." else "Document is empty — nothing to summarize."
        }

        val detectedLang = CodeLanguage.detect(fileName, clean)
        if (detectedLang == CodeLanguage.JSON) {
            summarizeJson(clean, isUk)?.let { return it }
        }
        if (detectedLang !in setOf(CodeLanguage.PLAIN, CodeLanguage.MARKDOWN)) {
            return summarizeCode(clean, detectedLang, isUk)
        }

        val sentences = splitSentences(clean)
        if (sentences.size <= length.sentenceCount) {
            return sentences.joinToString("\n• ", prefix = "• ")
        }

        val tokenized = sentences.map { tokenizeNormalized(it) }
        val df = mutableMapOf<String, Int>()
        tokenized.forEach { tokens ->
            tokens.toSet().forEach { t -> df[t] = (df[t] ?: 0) + 1 }
        }
        val n = sentences.size.toDouble()
        val idf = df.mapValues { (_, count) -> ln((n + 1.0) / (count + 1.0)) + 1.0 }

        // TF-IDF vectors
        val vectors = tokenized.map { tokens ->
            val tf = tokens.groupingBy { it }.eachCount()
            tf.mapValues { (term, cnt) -> cnt.toDouble() * (idf[term] ?: 1.0) }
        }

        // TextRank centrality + TF-IDF magnitude + positional bias
        val scores = DoubleArray(sentences.size)
        for (i in sentences.indices) {
            var centrality = 0.0
            for (j in sentences.indices) {
                if (i != j) centrality += cosineSim(vectors[i], vectors[j])
            }
            val tfidfSum = vectors[i].values.sum() / (tokenized[i].size.coerceAtLeast(1))
            val posBoost = when {
                i == 0 -> 1.35
                i < sentences.size * 0.15 -> 1.18
                i > sentences.size * 0.85 -> 1.10
                else -> 1.0
            }
            val lengthPenalty = if (sentences[i].length < 25) 0.55 else if (sentences[i].length > 340) 0.85 else 1.0
            scores[i] = (centrality * 0.65 + tfidfSum * 0.35) * posBoost * lengthPenalty
        }

        // Greedily pick top non-redundant sentences
        val rankedIndices = sentences.indices.sortedByDescending { scores[it] }
        val chosen = mutableListOf<Int>()
        for (idx in rankedIndices) {
            if (chosen.size >= length.sentenceCount) break
            val tooSimilar = chosen.any { existing -> cosineSim(vectors[idx], vectors[existing]) > 0.72 }
            if (!tooSimilar) chosen.add(idx)
        }
        chosen.sort()

        val header = if (isUk) {
            "Локальне саммарі (${chosen.size} із ${sentences.size} речень):"
        } else {
            "Offline Summary (${chosen.size} of ${sentences.size} sentences):"
        }
        return buildString {
            appendLine(header)
            appendLine()
            chosen.forEach { idx ->
                appendLine("• ${sentences[idx]}")
            }
        }.trim()
    }

    fun extractKeyInfo(text: String, fileName: String, isUk: Boolean): KeyInfoReport {
        val clean = text.trim()
        val words = Regex("[\\p{L}\\p{N}_-]+").findAll(clean).count()
        val sentences = splitSentences(clean)
        val readMin = (words / 190).coerceAtLeast(1)

        // Keywords via TF frequency (excluding stopwords)
        val rawTokens = Regex("[\\p{L}]{4,}").findAll(clean.lowercase())
            .map { it.value }
            .filter { it !in STOP_WORDS }
            .toList()
        val keywords = rawTokens.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(10)
            .map { it.key }

        val dates = Regex(
            """\b(\d{1,2}[./-]\d{1,2}[./-]\d{2,4}|\d{4}-\d{2}-\d{2}|\d{1,2}\s+(?:січня|лютого|березня|квітня|травня|червня|липня|серпня|вересня|жовтня|листопада|грудня|Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-zа-яіїє]*\s*\d{0,4})\b""",
            RegexOption.IGNORE_CASE
        ).findAll(clean).map { it.value.trim() }.distinct().take(10).toList()

        val numbers = Regex(
            """(\$|€|₴|£)?\b\d+(?:[., ]\d+)*\s?(%|грн|UAH|USD|EUR|MB|GB|KB|МБ|ГБ|шт|хв|год|days|ms)?\b"""
        ).findAll(clean)
            .map { it.value.trim() }
            .filter { it.any { ch -> ch.isDigit() } && (it.length >= 3 || it.contains('%') || it.any { c -> c in "$€₴£" }) }
            .distinct()
            .take(12)
            .toList()

        val linksAndEmails = Regex("""(https?://[^\s)\]]+|[\w.+-]+@[\w-]+\.[\w.-]+)""")
            .findAll(clean).map { it.value }.distinct().take(10).toList()

        val headings = clean.lines()
            .map { it.trim() }
            .filter {
                it.startsWith("#") ||
                    (it.length in 4..70 && !it.endsWith('.') && (it.startsWith("Розділ", true) || it.startsWith("Chapter", true)))
            }
            .map { it.trimStart('#', ' ') }
            .distinct()
            .take(12)

        val actionItems = clean.lines()
            .map { it.trim() }
            .filter {
                it.startsWith("- [ ]") ||
                    Regex("""\b(TODO|FIXME|треба|потрібно|необхідно|дедлайн|виконати|зробити|deadline|action item|must|need to)\b""", RegexOption.IGNORE_CASE)
                        .containsMatchIn(it)
            }
            .map { it.removePrefix("- [ ]").trim().take(140) }
            .distinct()
            .take(10)

        val detectedLang = CodeLanguage.detect(fileName, clean)
        val codeStructure = extractCodeStructure(clean, detectedLang, isUk)

        return KeyInfoReport(
            wordCount = words,
            sentenceCount = sentences.size,
            estimatedReadMinutes = readMin,
            keywords = keywords,
            dates = dates,
            numbersAndAmounts = numbers,
            linksAndEmails = linksAndEmails,
            headings = headings,
            actionItems = actionItems,
            codeStructure = codeStructure
        )
    }

    fun answerQuestion(documentText: String, question: String, isUk: Boolean): OfflineQaAnswer {
        val qClean = question.trim()
        if (documentText.isBlank() || qClean.isBlank()) {
            return OfflineQaAnswer(
                question = qClean,
                answerText = if (isUk) "Введіть запитання для пошуку по документу." else "Enter a question to search the document.",
                evidences = emptyList()
            )
        }

        val paragraphs = documentText.replace("\r\n", "\n")
            .split(Regex("\n\\s*\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { documentText.lines().filter { it.isNotBlank() } }

        val qTokens = tokenizeNormalized(qClean)
        val qRawLower = qClean.lowercase()

        if (qTokens.isEmpty()) {
            return OfflineQaAnswer(
                question = qClean,
                answerText = if (isUk) "Спробуйте сформулювати запитання з ключовими словами." else "Try asking with more specific keywords.",
                evidences = emptyList()
            )
        }

        val paraTokens = paragraphs.map { tokenizeNormalized(it) }
        val avgLen = paraTokens.map { it.size }.average().coerceAtLeast(1.0)
        val nDocs = paragraphs.size.toDouble()
        val k1 = 1.5
        val b = 0.75

        val df = qTokens.toSet().associateWith { qt ->
            paraTokens.count { pt -> pt.any { it == qt || it.startsWith(qt) || qt.startsWith(it) } }
        }

        val scored = paragraphs.indices.map { idx ->
            val tokens = paraTokens[idx]
            val docLen = tokens.size.toDouble().coerceAtLeast(1.0)
            var score = 0.0
            for (qt in qTokens.toSet()) {
                val tf = tokens.count { it == qt || (qt.length >= 4 && (it.startsWith(qt) || qt.startsWith(it))) }.toDouble()
                if (tf > 0.0) {
                    val docFreq = (df[qt] ?: 0).toDouble()
                    val idf = ln(((nDocs - docFreq + 0.5) / (docFreq + 0.5)) + 1.0).coerceAtLeast(0.2)
                    score += idf * ((tf * (k1 + 1.0)) / (tf + k1 * (1.0 - b + b * (docLen / avgLen))))
                }
            }
            if (paragraphs[idx].lowercase().contains(qRawLower)) {
                score += 4.5
            }
            idx to score
        }.filter { it.second > 0.0 }.sortedByDescending { it.second }

        if (scored.isEmpty()) {
            return OfflineQaAnswer(
                question = qClean,
                answerText = if (isUk) {
                    "У відкритому документі не знайдено прямих збігів за цим запитом. Спробуйте інші ключові слова або перемкніть режим на Gemini Cloud."
                } else {
                    "No direct matches found in this document. Try alternate keywords or switch to Gemini Cloud mode."
                },
                evidences = emptyList()
            )
        }

        val topScore = scored.first().second.coerceAtLeast(0.01)
        val topMatches = scored.take(3)
        val evidences = topMatches.map { (idx, s) ->
            val pct = ((s / topScore) * 95.0).toInt().coerceIn(35, 98)
            QaEvidence(
                paragraphIndex = idx,
                excerpt = paragraphs[idx].take(260),
                confidencePercent = pct
            )
        }

        // Best sentence synthesis from top paragraphs
        val bestSentences = topMatches.flatMap { (idx, _) ->
            splitSentences(paragraphs[idx]).map { sent ->
                val st = tokenizeNormalized(sent)
                val overlap = qTokens.count { qt -> st.any { it == qt || (qt.length >= 4 && it.startsWith(qt)) } }
                sent to overlap
            }
        }.sortedByDescending { it.second }.take(2).map { it.first }

        val synthesized = if (bestSentences.isNotEmpty()) {
            bestSentences.joinToString(" ")
        } else {
            evidences.first().excerpt
        }

        val answerPrefix = if (isUk) "Знайдено у документі (офлайн BM25):\n\n" else "Found in document (offline BM25):\n\n"
        return OfflineQaAnswer(
            question = qClean,
            answerText = answerPrefix + synthesized,
            evidences = evidences,
            fromCloud = false
        )
    }

    fun cleanMessyText(rawText: String): TextCleanResult {
        var text = rawText.replace("\r\n", "\n").replace("\r", "\n")
        val tagMatches = Regex("<[^>]{1,120}>").findAll(text).count()
        if (tagMatches > 0 && !text.trimStart().startsWith("<?xml") && !text.trimStart().startsWith("<!DOCTYPE")) {
            text = text.replace(Regex("<[^>]{1,120}>"), " ")
        }
        val beforeSpaces = text.length
        text = text.lines().joinToString("\n") { it.trimEnd().replace(Regex("[ \\t]{2,}"), " ") }
        val removedSpaces = (beforeSpaces - text.length).coerceAtLeast(0)

        // Join broken single line-wraps typical of copied PDF text while keeping paragraph breaks
        val lines = text.split("\n")
        val joined = StringBuilder()
        var joinedCount = 0
        for (i in lines.indices) {
            val curr = lines[i]
            val next = lines.getOrNull(i + 1)
            if (curr.isNotBlank() && next != null && next.isNotBlank() &&
                !curr.endsWith('.') && !curr.endsWith('!') && !curr.endsWith('?') && !curr.endsWith(':') &&
                !curr.startsWith('#') && !curr.startsWith('-') && !curr.startsWith('*') &&
                !next.startsWith('#') && !next.startsWith('-') && !next.startsWith('*') &&
                next.first().isLowerCase()
            ) {
                joined.append(curr.removeSuffix("-")).append(if (curr.endsWith("-")) "" else " ")
                joinedCount++
            } else {
                joined.append(curr)
                if (i < lines.lastIndex) joined.append('\n')
            }
        }
        val finalClean = joined.toString().replace(Regex("\n{3,}"), "\n\n").trim()
        return TextCleanResult(finalClean, removedSpaces, joinedCount, tagMatches)
    }

    private fun summarizeJson(raw: String, isUk: Boolean): String? = runCatching {
        val parsed = JSONTokener(raw).nextValue()
        when (parsed) {
            is JSONObject -> {
                val keys = parsed.keys().asSequence().toList()
                val preview = keys.take(10).joinToString(", ")
                if (isUk) {
                    "Локальний аналіз JSON-об’єкта:\n• Кореневих ключів: ${keys.size}\n• Основні поля: $preview\n• Розмір: ${raw.lines().size} рядків (${raw.length} символів)."
                } else {
                    "Offline JSON Object Summary:\n• Root keys: ${keys.size}\n• Primary fields: $preview\n• Size: ${raw.lines().size} lines (${raw.length} chars)."
                }
            }
            is JSONArray -> {
                if (isUk) {
                    "Локальний аналіз JSON-масиву:\n• Кількість елементів: ${parsed.length()}\n• Розмір: ${raw.lines().size} рядків (${raw.length} символів)."
                } else {
                    "Offline JSON Array Summary:\n• Total elements: ${parsed.length()}\n• Size: ${raw.lines().size} lines (${raw.length} chars)."
                }
            }
            else -> null
        }
    }.getOrNull()

    private fun summarizeCode(code: String, lang: CodeLanguage, isUk: Boolean): String {
        val lines = code.lines()
        val structure = extractCodeStructure(code, lang, isUk)
        val nonBlank = lines.count { it.isNotBlank() }
        return if (isUk) {
            buildString {
                appendLine("Локальний аналіз коду (${lang.label}):")
                appendLine("• Рядків: ${lines.size} (активних: $nonBlank)")
                if (structure.isNotEmpty()) {
                    appendLine("• Знайдені елементи:")
                    structure.take(8).forEach { appendLine("  - $it") }
                }
            }.trim()
        } else {
            buildString {
                appendLine("Offline Code Summary (${lang.label}):")
                appendLine("• Lines: ${lines.size} (non-empty: $nonBlank)")
                if (structure.isNotEmpty()) {
                    appendLine("• Detected symbols:")
                    structure.take(8).forEach { appendLine("  - $it") }
                }
            }.trim()
        }
    }

    private fun extractCodeStructure(text: String, lang: CodeLanguage, isUk: Boolean): List<String> {
        if (lang == CodeLanguage.JSON) {
            return runCatching {
                val parsed = JSONTokener(text.trim()).nextValue()
                if (parsed is JSONObject) {
                    parsed.keys().asSequence().take(12).map { k ->
                        val v = parsed.opt(k)
                        val kind = when (v) {
                            is JSONObject -> "{${v.length()} keys}"
                            is JSONArray -> "[${v.length()} items]"
                            else -> v?.toString()?.take(30) ?: "null"
                        }
                        "$k → $kind"
                    }.toList()
                } else emptyList()
            }.getOrDefault(emptyList())
        }
        val symbolRegex = Regex(
            """(?:^|\s)(?:fun|class|interface|object|def|function|struct|enum|CREATE\s+TABLE)\s+([A-Za-z_]\w*)""",
            RegexOption.IGNORE_CASE
        )
        return symbolRegex.findAll(text).map { it.value.trim() }.distinct().take(12).toList()
    }

    private fun splitSentences(text: String): List<String> {
        return text.replace(Regex("\\s+"), " ")
            .split(Regex("(?<=[.!?])\\s+"))
            .map { it.trim() }
            .filter { it.length >= 12 }
    }

    private fun tokenizeNormalized(text: String): List<String> {
        return Regex("[\\p{L}\\p{N}]{3,}").findAll(text.lowercase())
            .map { it.value }
            .filter { it !in STOP_WORDS }
            .map { stemLight(it) }
            .toList()
    }

    private fun stemLight(word: String): String {
        if (word.length <= 4) return word
        // Light UA/EN suffix normalization for better local BM25/TextRank recall
        val suffixes = listOf(
            "ами", "ями", "ого", "ему", "ими", "іми", "ої", "ій", "ів", "ов", "ам", "ям", "ах", "ях",
            "ing", "tion", "ment", "ness", "ed", "es", "ly", "а", "я", "и", "і", "у", "ю", "е", "о", "s"
        )
        for (suf in suffixes) {
            if (word.length - suf.length >= 4 && word.endsWith(suf)) {
                return word.dropLast(suf.length)
            }
        }
        return word
    }

    private fun cosineSim(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        for ((k, v) in a) {
            val bv = b[k]
            if (bv != null) dot += v * bv
        }
        if (dot == 0.0) return 0.0
        val normA = sqrt(a.values.sumOf { it * it })
        val normB = sqrt(b.values.sumOf { it * it })
        return if (normA > 0 && normB > 0) dot / (normA * normB) else 0.0
    }
}
