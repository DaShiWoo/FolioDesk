package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAiService"
private const val LITE_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val RETRY_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class CloudDocSummary(
    val summary: String,
    val keyPoints: List<String>,
    val actionItems: List<String>,
    val category: String
)

data class CloudJunkAdvice(
    val overview: String,
    val safeToDelete: List<String>,
    val cautionWarnings: List<String>,
    val organizationTips: List<String>
)

class GeminiAiService {

    // Ultra-lightweight, lowest-cost Gemini Flash-Lite model (free-tier eligible, ThinkingLevel.MINIMAL)
    private val liteGeneralModel by lazy {
        Firebase.ai.generativeModel(
            modelName = LITE_MODEL_NAME,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private val docSummarySchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "Concise executive summary of the document"),
            "keyPoints" to Schema.array(items = Schema.string(), description = "3 to 5 key takeaways"),
            "actionItems" to Schema.array(items = Schema.string(), description = "Detected action items or tasks"),
            "category" to Schema.string(description = "Short document category label")
        )
    )

    private val liteDocSummaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = LITE_MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = docSummarySchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val junkAdviceSchema = Schema.obj(
        properties = mapOf(
            "overview" to Schema.string(description = "Short storage health assessment"),
            "safeToDelete" to Schema.array(items = Schema.string(), description = "Categories or file patterns safe to purge"),
            "cautionWarnings" to Schema.array(items = Schema.string(), description = "Files to double-check before deleting"),
            "organizationTips" to Schema.array(items = Schema.string(), description = "Practical folder organization suggestions")
        )
    )

    private val liteJunkModel by lazy {
        Firebase.ai.generativeModel(
            modelName = LITE_MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = junkAdviceSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithLiteRetry(
        model: GenerativeModel = liteGeneralModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(model) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "$LITE_MODEL_NAME timed out; retrying once", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "$LITE_MODEL_NAME hit transient error; retrying once", e)
        }
        return withTimeout(RETRY_TIMEOUT_MS) { block(model) }
    }

    suspend fun generateStructuredDocSummary(
        title: String,
        text: String,
        isUk: Boolean
    ): CloudDocSummary {
        val langPrompt = if (isUk) "Відповідай виключно українською мовою." else "Respond strictly in English."
        val prompt = """
            $langPrompt
            Analyze this document titled "$title". Return a concise summary, key takeaways, any action items/tasks, and a short category label.
            
            Document content:
            ${text.take(12_000)}
        """.trimIndent()

        val jsonStr = runWithLiteRetry(liteDocSummaryModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }
        if (jsonStr.isBlank()) error("Empty response from Gemini")
        val json = JSONObject(jsonStr)
        val kpArr = json.optJSONArray("keyPoints")
        val aiArr = json.optJSONArray("actionItems")
        return CloudDocSummary(
            summary = json.optString("summary", ""),
            keyPoints = if (kpArr != null) (0 until kpArr.length()).map { kpArr.getString(it) } else emptyList(),
            actionItems = if (aiArr != null) (0 until aiArr.length()).map { aiArr.getString(it) } else emptyList(),
            category = json.optString("category", "")
        )
    }

    suspend fun streamAnswer(
        prompt: String,
        onChunk: (String) -> Unit
    ): String {
        return runWithLiteRetry { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buf.append(delta)
                    onChunk(buf.toString())
                }
            }
            buf.toString()
        }
    }

    suspend fun streamMultimodalPdfAnalysis(
        pageBitmap: Bitmap,
        question: String,
        isUk: Boolean,
        onChunk: (String) -> Unit
    ): String {
        val lang = if (isUk) "Відповідай українською мовою." else "Respond in English."
        val input: Content = content {
            image(pageBitmap)
            text("$lang\n$question")
        }
        return runWithLiteRetry { model ->
            val buf = StringBuilder()
            model.generateContentStream(input).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buf.append(delta)
                    onChunk(buf.toString())
                }
            }
            buf.toString()
        }
    }

    suspend fun generateJunkCleanupAdvice(
        folderMetadataSummary: String,
        isUk: Boolean
    ): CloudJunkAdvice {
        val langPrompt = if (isUk) "Відповідай українською мовою." else "Respond in English."
        val prompt = """
            $langPrompt
            You are a storage hygiene advisor. Review this anonymized file audit summary (no private content included) and give practical cleanup recommendations, caution warnings, and folder organization tips.
            
            Audit summary:
            ${folderMetadataSummary.take(6_000)}
        """.trimIndent()

        val jsonStr = runWithLiteRetry(liteJunkModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }
        if (jsonStr.isBlank()) error("Empty response from Gemini")
        val json = JSONObject(jsonStr)
        fun readList(key: String): List<String> {
            val arr = json.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).map { arr.getString(it) }
        }
        return CloudJunkAdvice(
            overview = json.optString("overview", ""),
            safeToDelete = readList("safeToDelete"),
            cautionWarnings = readList("cautionWarnings"),
            organizationTips = readList("organizationTips")
        )
    }
}
