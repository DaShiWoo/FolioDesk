package com.example.engine

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.font.FontFamily
import com.example.domain.DocumentFormat
import com.example.ui.theme.AppFontChoice
import java.io.File
import java.util.zip.ZipInputStream

data class LoadedFontInfo(
    val id: String,
    val displayName: String,
    val fontFamily: FontFamily,
    val isEmbeddedInDocument: Boolean = false,
    val isCustomImported: Boolean = false,
    val sourceFilePath: String? = null
)

data class DocumentFontProfile(
    val primaryFont: LoadedFontInfo?,
    val embeddedFonts: List<LoadedFontInfo>,
    val declaredFamilyName: String?
)

/**
 * Extracts and loads real embedded .ttf/.otf fonts from EPUB, DOCX, ODT, PPTX archives,
 * detects declared document font families (CSS @font-face / font-family, Word w:rFonts, RTF \fonttbl),
 * and manages user-imported .ttf/.otf custom fonts in private app storage.
 */
object DocumentFontManager {

    private fun docFontsDir(context: Context, docId: String): File =
        File(File(context.filesDir, "doc_fonts"), docId).apply { if (!exists()) mkdirs() }

    private fun customFontsDir(context: Context): File =
        File(context.filesDir, "custom_fonts").apply { if (!exists()) mkdirs() }

    fun loadCustomImportedFonts(context: Context): List<LoadedFontInfo> {
        val dir = customFontsDir(context)
        val files = dir.listFiles()?.filter {
            it.isFile && (it.name.endsWith(".ttf", true) || it.name.endsWith(".otf", true))
        }?.sortedBy { it.name.lowercase() }.orEmpty()

        return files.mapNotNull { file ->
            runCatching {
                val tf = Typeface.createFromFile(file)
                LoadedFontInfo(
                    id = "custom:${file.name}",
                    displayName = cleanFontName(file.name),
                    fontFamily = FontFamily(tf),
                    isCustomImported = true,
                    sourceFilePath = file.absolutePath
                )
            }.getOrNull()
        }
    }

    fun importCustomFontFromUri(context: Context, uri: Uri): Result<LoadedFontInfo> = runCatching {
        val rawName = queryDisplayName(context, uri) ?: "CustomFont_${System.currentTimeMillis()}.ttf"
        val ext = rawName.substringAfterLast('.', "ttf").lowercase().let {
            if (it == "otf" || it == "ttf") it else "ttf"
        }
        val safeBase = rawName.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9_\\- ]"), "_").trim().ifEmpty { "Font" }
        val target = File(customFontsDir(context), "$safeBase.$ext")

        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { out -> input.copyTo(out) }
        } ?: error("Unable to read selected font file")

        val tf = Typeface.createFromFile(target)
        LoadedFontInfo(
            id = "custom:${target.name}",
            displayName = cleanFontName(target.name),
            fontFamily = FontFamily(tf),
            isCustomImported = true,
            sourceFilePath = target.absolutePath
        )
    }

    fun deleteCustomFont(filePath: String) {
        runCatching { File(filePath).delete() }
    }

    fun loadCustomFontByPath(filePath: String?): LoadedFontInfo? {
        if (filePath.isNullOrBlank()) return null
        val file = File(filePath)
        if (!file.exists()) return null
        return runCatching {
            val tf = Typeface.createFromFile(file)
            LoadedFontInfo(
                id = "custom:${file.name}",
                displayName = cleanFontName(file.name),
                fontFamily = FontFamily(tf),
                isCustomImported = true,
                sourceFilePath = file.absolutePath
            )
        }.getOrNull()
    }

    /**
     * Extracts embedded fonts & inspects declared font families for any supported document.
     */
    fun inspectDocumentFonts(
        context: Context,
        docId: String,
        localFile: File,
        format: DocumentFormat
    ): DocumentFontProfile {
        if (!localFile.exists()) return DocumentFontProfile(null, emptyList(), null)

        val cacheDir = docFontsDir(context, docId)
        val embeddedLoaded = mutableListOf<LoadedFontInfo>()
        var declaredFamily: String? = null

        when (format) {
            DocumentFormat.EPUB, DocumentFormat.DOCX, DocumentFormat.ODT, DocumentFormat.PPTX -> {
                runCatching {
                    val cssTexts = StringBuilder()
                    val xmlTexts = StringBuilder()
                    ZipInputStream(localFile.inputStream().buffered()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val name = entry.name
                            val lower = name.lowercase()
                            if (!entry.isDirectory) {
                                when {
                                    lower.endsWith(".ttf") || lower.endsWith(".otf") -> {
                                        val fileName = name.substringAfterLast('/')
                                            .replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
                                        val outFile = File(cacheDir, fileName)
                                        if (!outFile.exists() || outFile.length() == 0L) {
                                            outFile.outputStream().use { zis.copyTo(it) }
                                        }
                                        runCatching {
                                            val tf = Typeface.createFromFile(outFile)
                                            embeddedLoaded.add(
                                                LoadedFontInfo(
                                                    id = "doc:$docId:$fileName",
                                                    displayName = cleanFontName(fileName),
                                                    fontFamily = FontFamily(tf),
                                                    isEmbeddedInDocument = true,
                                                    sourceFilePath = outFile.absolutePath
                                                )
                                            )
                                        }
                                    }
                                    lower.endsWith(".css") -> {
                                        if (cssTexts.length < 60_000) {
                                            cssTexts.append(zis.readBytes().toString(Charsets.UTF_8)).append('\n')
                                        }
                                    }
                                    lower == "word/styles.xml" || lower == "word/document.xml" ||
                                        lower == "content.xml" || lower == "styles.xml" -> {
                                        if (xmlTexts.length < 80_000) {
                                            xmlTexts.append(zis.readBytes().toString(Charsets.UTF_8).take(40_000)).append('\n')
                                        }
                                    }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }

                    declaredFamily = extractCssFontFamily(cssTexts.toString())
                        ?: extractOfficeXmlFontFamily(xmlTexts.toString())
                }
            }
            DocumentFormat.RTF -> {
                runCatching {
                    val head = localFile.readText(Charsets.UTF_8).take(12_000)
                    val match = Regex("""\\f0[^;{}]*\s+([A-Za-z][A-Za-z0-9 \-]{2,32});""").find(head)
                    declaredFamily = match?.groupValues?.get(1)?.trim()
                }
            }
            DocumentFormat.HTML -> {
                runCatching {
                    val head = localFile.readText(Charsets.UTF_8).take(24_000)
                    declaredFamily = extractCssFontFamily(head)
                }
            }
            else -> Unit
        }

        // Prefer regular/book embedded font over bold/italic variants when picking primary font
        val regularEmbedded = embeddedLoaded.firstOrNull { font ->
            val l = font.displayName.lowercase()
            "bold" !in l && "italic" !in l && "oblique" !in l
        } ?: embeddedLoaded.firstOrNull()

        val resolvedPrimary: LoadedFontInfo? = regularEmbedded ?: declaredFamily?.let { fam ->
            val matched = matchSystemOrBundledFont(fam)
            LoadedFontInfo(
                id = "declared:$fam",
                displayName = "$fam (${matched.displayName})",
                fontFamily = matched.fontFamily,
                isEmbeddedInDocument = true
            )
        }

        return DocumentFontProfile(
            primaryFont = resolvedPrimary,
            embeddedFonts = embeddedLoaded.distinctBy { it.displayName },
            declaredFamilyName = declaredFamily
        )
    }

    private fun extractCssFontFamily(css: String): String? {
        if (css.isBlank()) return null
        val match = Regex("""font-family\s*:\s*["']?([^;"',\r\n{}]+)""", RegexOption.IGNORE_CASE).find(css)
        val raw = match?.groupValues?.get(1)?.trim()?.trim('"', '\'')
        return raw?.takeIf { it.isNotBlank() && it.lowercase() !in setOf("inherit", "initial", "unset") }
    }

    private fun extractOfficeXmlFontFamily(xml: String): String? {
        if (xml.isBlank()) return null
        val wordMatch = Regex("""w:ascii="([^"]+)"""").find(xml)
        if (wordMatch != null) return wordMatch.groupValues[1].trim()
        val odtMatch = Regex("""style:font-name="([^"]+)"""").find(xml)
        if (odtMatch != null) return odtMatch.groupValues[1].trim()
        return null
    }

    fun matchSystemOrBundledFont(declaredName: String): AppFontChoice {
        val l = declaredName.lowercase()
        return when {
            "mono" in l || "code" in l || "courier" in l || "consolas" in l || "menlo" in l -> {
                if ("fira" in l) AppFontChoice.FIRA_CODE else AppFontChoice.JETBRAINS_MONO
            }
            "merriweather" in l || "book" in l || "palatino" in l || "cambria" in l -> AppFontChoice.MERRIWEATHER
            "lora" in l || "georgia" in l || "garamond" in l || "baskerville" in l -> AppFontChoice.LORA
            "serif" in l || "times" in l || "minion" in l || "charter" in l -> AppFontChoice.NEWSREADER
            "pt sans" in l || "trebuchet" in l || "tahoma" in l || "verdana" in l -> AppFontChoice.PT_SANS
            "inter" in l || "roboto" in l || "helvetica" in l || "arial" in l || "calibri" in l || "segoe" in l -> AppFontChoice.INTER
            "sans" in l || "jakarta" in l || "montserrat" in l || "open sans" in l -> AppFontChoice.PLUS_JAKARTA
            else -> AppFontChoice.NEWSREADER
        }
    }

    private fun cleanFontName(fileName: String): String =
        fileName.substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
