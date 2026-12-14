package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.AiAnalysisCacheEntity
import com.example.data.local.BookmarkNoteEntity
import com.example.data.local.DocumentEntity
import com.example.data.local.FolioDao
import com.example.data.local.JunkScanReportEntity
import com.example.data.local.ReadingProgressEntity
import com.example.domain.CodeLanguage
import com.example.domain.DocumentFormat
import com.example.engine.BlockKind
import com.example.engine.BookContent
import com.example.engine.EbookAndPdfEngine
import com.example.engine.OfficeDocumentEngine
import com.example.engine.RichBlock
import com.example.engine.SheetData
import com.example.engine.SlideDeckData
import com.example.engine.SlideItem
import com.example.engine.WorkbookData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class WorkspaceRepository(
    private val context: Context,
    private val dao: FolioDao
) {
    private val workspaceDir: File
        get() = File(context.filesDir, "workspace").apply { if (!exists()) mkdirs() }

    val allDocuments: Flow<List<DocumentEntity>> = dao.observeAllDocuments()
    val allReadingProgress: Flow<List<ReadingProgressEntity>> = dao.observeAllReadingProgress()
    val scanReports: Flow<List<JunkScanReportEntity>> = dao.observeScanReports()

    fun observeBookmarks(docId: String): Flow<List<BookmarkNoteEntity>> = dao.observeBookmarks(docId)
    fun observeAiCache(docId: String): Flow<AiAnalysisCacheEntity?> = dao.observeAiCache(docId)

    suspend fun getDocument(id: String): DocumentEntity? = dao.getDocumentById(id)

    suspend fun toggleFavorite(doc: DocumentEntity) {
        dao.setFavorite(doc.id, !doc.isFavorite)
    }

    suspend fun deleteDocument(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        runCatching { File(doc.localPath).delete() }
        dao.deleteDocument(doc.id)
    }

    suspend fun saveReadingProgress(progress: ReadingProgressEntity) {
        dao.upsertReadingProgress(progress)
    }

    suspend fun getReadingProgress(docId: String): ReadingProgressEntity? = dao.getReadingProgress(docId)

    suspend fun addBookmark(bookmark: BookmarkNoteEntity) {
        dao.insertBookmark(bookmark)
    }

    suspend fun deleteBookmark(id: Long) {
        dao.deleteBookmark(id)
    }

    suspend fun saveAiCache(cache: AiAnalysisCacheEntity) {
        dao.upsertAiCache(cache)
    }

    suspend fun saveScanReport(report: JunkScanReportEntity): Long = dao.insertScanReport(report)

    suspend fun updateScanReportAdvice(id: Long, advice: String) = dao.updateScanReportAdvice(id, advice)

    suspend fun createNewDocument(
        baseName: String,
        format: DocumentFormat,
        isUk: Boolean
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val sanitized = baseName.trim().ifEmpty { if (isUk) "Новий_документ" else "New_Document" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val ext = if (format == DocumentFormat.CODE) "kt" else format.ext
        val fileName = if (sanitized.endsWith(".$ext", ignoreCase = true)) sanitized else "$sanitized.$ext"
        val targetFile = File(workspaceDir, "${id}_$fileName")

        var snippet = ""
        var codeLang = CodeLanguage.PLAIN

        when (format) {
            DocumentFormat.MARKDOWN -> {
                val content = if (isUk) {
                    """# ${sanitized.substringBeforeLast('.')}

Короткий опис документа у форматі **Markdown** із підтримкою коду, списків та таблиць.

## План дій
- [x] Створити документ у FolioDesk
- [ ] Додати нотатки або фрагменти коду
- [ ] Запустити Офлайн AI-аналіз

## Приклад коду
```json
{
  "project": "FolioDesk",
  "offlineReady": true,
  "formats": ["md", "json", "pdf", "docx", "xlsx", "epub", "fb2"]
}
```
"""
                } else {
                    """# ${sanitized.substringBeforeLast('.')}

A clean **Markdown** document with live preview, interactive checklists, and syntax-highlighted code blocks.

## Action Items
- [x] Create document in FolioDesk
- [ ] Add notes or code snippets
- [ ] Run Offline AI analysis

## Code Example
```json
{
  "project": "FolioDesk",
  "offlineReady": true,
  "formats": ["md", "json", "pdf", "docx", "xlsx", "epub", "fb2"]
}
```
"""
                }
                targetFile.writeText(content)
                snippet = content.take(160)
                codeLang = CodeLanguage.MARKDOWN
            }
            DocumentFormat.JSON -> {
                val content = """{
  "name": "${sanitized.substringBeforeLast('.')}",
  "version": "1.0.0",
  "offline": true,
  "tags": ["document", "data", "foliodesk"],
  "settings": {
    "theme": "paper_light",
    "indent": 2
  }
}"""
                targetFile.writeText(content)
                snippet = content.take(160)
                codeLang = CodeLanguage.JSON
            }
            DocumentFormat.XML -> {
                val content = """<?xml version="1.0" encoding="UTF-8"?>
<document name="${sanitized.substringBeforeLast('.')}">
  <meta offline="true" />
  <content>XML document ready for editing.</content>
</document>"""
                targetFile.writeText(content)
                snippet = content.take(160)
                codeLang = CodeLanguage.XML
            }
            DocumentFormat.YAML -> {
                val content = """name: ${sanitized.substringBeforeLast('.')}
version: 1.0
offline: true
features:
  - editor
  - syntax_highlight
  - offline_ai
"""
                targetFile.writeText(content)
                snippet = content.take(160)
                codeLang = CodeLanguage.YAML
            }
            DocumentFormat.HTML -> {
                val content = """<!DOCTYPE html>
<html lang="uk">
<head>
  <meta charset="UTF-8" />
  <title>${sanitized.substringBeforeLast('.')}</title>
</head>
<body>
  <h1>${sanitized.substringBeforeLast('.')}</h1>
  <p>HTML document ready for editing and preview.</p>
</body>
</html>"""
                targetFile.writeText(content)
                snippet = content.take(160)
                codeLang = CodeLanguage.HTML
            }
            DocumentFormat.CODE -> {
                val content = """package app

fun main() {
    val greeting = "Hello from FolioDesk"
    println(greeting)
}
"""
                targetFile.writeText(content)
                snippet = content.take(160)
                codeLang = CodeLanguage.KOTLIN
            }
            DocumentFormat.DOCX -> {
                val blocks = listOf(
                    RichBlock(kind = BlockKind.H1, text = sanitized.substringBeforeLast('.')),
                    RichBlock(
                        kind = BlockKind.PARAGRAPH,
                        text = if (isUk) "Почніть редагувати документ Word (.docx). Підтримуються заголовки, списки, стилі тексту та експорт у PDF."
                        else "Start editing your Word (.docx) document. Headings, checklists, text styling, and PDF export are supported offline."
                    )
                )
                targetFile.outputStream().use { OfficeDocumentEngine.writeDocx(blocks, it) }
                snippet = blocks.last().text
            }
            DocumentFormat.ODT -> {
                val blocks = listOf(
                    RichBlock(kind = BlockKind.H1, text = sanitized.substringBeforeLast('.')),
                    RichBlock(kind = BlockKind.PARAGRAPH, text = "")
                )
                targetFile.outputStream().use { OfficeDocumentEngine.writeOdt(blocks, it) }
                snippet = sanitized
            }
            DocumentFormat.RTF -> {
                val blocks = listOf(
                    RichBlock(kind = BlockKind.H1, text = sanitized.substringBeforeLast('.')),
                    RichBlock(kind = BlockKind.PARAGRAPH, text = "")
                )
                targetFile.writeText(OfficeDocumentEngine.writeRtf(blocks))
                snippet = sanitized
            }
            DocumentFormat.XLSX -> {
                val wb = WorkbookData(
                    listOf(
                        SheetData(
                            name = if (isUk) "Аркуш 1" else "Sheet 1",
                            rows = listOf(
                                listOf(if (isUk) "Позиція" else "Item", if (isUk) "Кількість" else "Qty", if (isUk) "Ціна" else "Price", if (isUk) "Разом" else "Total"),
                                listOf(if (isUk) "Пункт А" else "Item A", "2", "150", "=B2*C2"),
                                listOf(if (isUk) "Пункт Б" else "Item B", "3", "240", "=B3*C3"),
                                listOf(if (isUk) "Всього" else "Sum", "=SUM(B2:B3)", "", "=SUM(D2:D3)"),
                                listOf("", "", "", ""),
                                listOf("", "", "", "")
                            )
                        )
                    )
                )
                targetFile.outputStream().use { OfficeDocumentEngine.writeXlsx(wb, it) }
                snippet = "XLSX • =SUM(D2:D3)"
            }
            DocumentFormat.CSV -> {
                val csv = if (isUk) {
                    "Назва,Категорія,Сума\nПриклад 1,Офіс,450\nПриклад 2,Книги,320\nРазом,,=SUM(C2:C3)"
                } else {
                    "Name,Category,Amount\nSample 1,Office,450\nSample 2,Books,320\nTotal,,=SUM(C2:C3)"
                }
                targetFile.writeText(csv)
                snippet = csv.take(120)
            }
            DocumentFormat.PPTX -> {
                val deck = SlideDeckData(
                    listOf(
                        SlideItem(
                            title = sanitized.substringBeforeLast('.'),
                            body = if (isUk) "• Головна ідея презентації\n• Ключові аргументи та дані\n• Підсумки та наступні кроки"
                            else "• Core presentation thesis\n• Key insights and metrics\n• Takeaways and next steps",
                            notes = if (isUk) "Нотатки доповідача до першого слайда." else "Speaker notes for slide 1."
                        )
                    )
                )
                targetFile.outputStream().use { OfficeDocumentEngine.writePptx(deck, it) }
                snippet = deck.slides.first().body.take(120)
            }
            DocumentFormat.PDF -> {
                val body = if (isUk) {
                    "Документ PDF створено офлайн у FolioDesk.\n\nВи можете додавати анотації, маркери, нотатки та аналізувати сторінки за допомогою AI."
                } else {
                    "PDF document created offline in FolioDesk.\n\nYou can annotate with ink or text callouts and analyze pages with AI."
                }
                EbookAndPdfEngine.exportTextToPdfFile(sanitized.substringBeforeLast('.'), body, targetFile)
                snippet = body.take(120)
            }
            DocumentFormat.EPUB, DocumentFormat.FB2, DocumentFormat.TXT -> {
                val txt = if (isUk) "${sanitized.substringBeforeLast('.')}\n\n" else "${sanitized.substringBeforeLast('.')}\n\n"
                targetFile.writeText(txt)
                snippet = txt.trim()
            }
        }

        val entity = DocumentEntity(
            id = id,
            title = fileName,
            formatName = format.name,
            localPath = targetFile.absolutePath,
            sizeBytes = targetFile.length(),
            updatedAt = System.currentTimeMillis(),
            snippet = snippet.replace("\n", " ").take(140),
            detectedCodeLanguage = codeLang.name
        )
        dao.upsertDocument(entity)
        entity
    }

    suspend fun importDocumentFromUri(uri: Uri): Result<DocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val displayName = queryDisplayName(uri) ?: "imported_${System.currentTimeMillis()}.txt"
            val id = UUID.randomUUID().toString()
            val safeName = displayName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val localFile = File(workspaceDir, "${id}_$safeName")

            val inputStream = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                File(uri.path!!).inputStream()
            } else {
                context.contentResolver.openInputStream(uri)
            }
            inputStream?.use { input ->
                localFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Cannot open selected file")

            val headText = runCatching {
                if (localFile.length() < 2_000_000L) {
                    val buf = ByteArray(2048)
                    val count = localFile.inputStream().use { it.read(buf) }
                    if (count > 0) {
                        val slice = buf.copyOf(count)
                        if (slice.none { it == 0.toByte() }) String(slice, Charsets.UTF_8) else null
                    } else null
                } else null
            }.getOrNull()

            val format = DocumentFormat.fromFileName(displayName, headText)
            val codeLang = if (format.isCodeFormat || format == DocumentFormat.MARKDOWN || format == DocumentFormat.TXT) {
                CodeLanguage.detect(displayName, headText.orEmpty())
            } else {
                CodeLanguage.PLAIN
            }
            val finalFormat = if (format == DocumentFormat.TXT && codeLang != CodeLanguage.PLAIN) {
                when (codeLang) {
                    CodeLanguage.JSON -> DocumentFormat.JSON
                    CodeLanguage.XML -> DocumentFormat.XML
                    CodeLanguage.HTML -> DocumentFormat.HTML
                    CodeLanguage.YAML -> DocumentFormat.YAML
                    CodeLanguage.MARKDOWN -> DocumentFormat.MARKDOWN
                    else -> DocumentFormat.CODE
                }
            } else format

            val snippet = extractPlainText(localFile, finalFormat).replace(Regex("\\s+"), " ").take(140)

            val entity = DocumentEntity(
                id = id,
                title = displayName,
                formatName = finalFormat.name,
                localPath = localFile.absolutePath,
                sourceUri = uri.toString(),
                sizeBytes = localFile.length(),
                updatedAt = System.currentTimeMillis(),
                snippet = snippet,
                detectedCodeLanguage = codeLang.name
            )
            dao.upsertDocument(entity)
            entity
        }
    }

    suspend fun readRawText(doc: DocumentEntity): String = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        if (!file.exists()) return@withContext ""
        runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
    }

    suspend fun saveRawText(doc: DocumentEntity, text: String, codeLang: CodeLanguage? = null) = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        file.writeText(text, Charsets.UTF_8)
        syncBackToSourceUriIfPossible(doc.sourceUri, file)
        val lang = codeLang ?: CodeLanguage.detect(doc.title, text)
        dao.updateDocumentMeta(
            id = doc.id,
            updatedAt = System.currentTimeMillis(),
            sizeBytes = file.length(),
            snippet = text.replace(Regex("\\s+"), " ").take(140),
            codeLang = lang.name
        )
    }

    suspend fun loadRichBlocks(doc: DocumentEntity): List<RichBlock> = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        if (!file.exists()) return@withContext listOf(RichBlock(text = ""))
        when (DocumentFormat.fromId(doc.formatName)) {
            DocumentFormat.DOCX -> file.inputStream().use { OfficeDocumentEngine.readDocx(it) }
            DocumentFormat.ODT -> file.inputStream().use { OfficeDocumentEngine.readOdt(it) }
            DocumentFormat.RTF -> OfficeDocumentEngine.readRtf(file.readText(Charsets.UTF_8))
            else -> file.readText(Charsets.UTF_8).split("\n\n").map { RichBlock(text = it) }
        }
    }

    suspend fun saveRichBlocks(doc: DocumentEntity, blocks: List<RichBlock>) = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        when (DocumentFormat.fromId(doc.formatName)) {
            DocumentFormat.DOCX -> file.outputStream().use { OfficeDocumentEngine.writeDocx(blocks, it) }
            DocumentFormat.ODT -> file.outputStream().use { OfficeDocumentEngine.writeOdt(blocks, it) }
            DocumentFormat.RTF -> file.writeText(OfficeDocumentEngine.writeRtf(blocks))
            else -> file.writeText(OfficeDocumentEngine.blocksToPlainText(blocks))
        }
        syncBackToSourceUriIfPossible(doc.sourceUri, file)
        val snippet = OfficeDocumentEngine.blocksToPlainText(blocks).replace(Regex("\\s+"), " ").take(140)
        dao.updateDocumentMeta(doc.id, System.currentTimeMillis(), file.length(), snippet, CodeLanguage.PLAIN.name)
    }

    suspend fun loadWorkbook(doc: DocumentEntity): WorkbookData = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        if (!file.exists()) return@withContext WorkbookData(listOf(SheetData("Sheet1", List(6) { List(4) { "" } })))
        when (DocumentFormat.fromId(doc.formatName)) {
            DocumentFormat.XLSX -> file.inputStream().use { OfficeDocumentEngine.readXlsx(it) }
            else -> OfficeDocumentEngine.readCsv(file.readText(Charsets.UTF_8))
        }
    }

    suspend fun saveWorkbook(doc: DocumentEntity, workbook: WorkbookData) = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        when (DocumentFormat.fromId(doc.formatName)) {
            DocumentFormat.XLSX -> file.outputStream().use { OfficeDocumentEngine.writeXlsx(workbook, it) }
            else -> file.writeText(OfficeDocumentEngine.writeCsv(workbook.sheets.first()))
        }
        syncBackToSourceUriIfPossible(doc.sourceUri, file)
        val firstRow = workbook.sheets.firstOrNull()?.rows?.firstOrNull()?.joinToString(" • ").orEmpty().take(140)
        dao.updateDocumentMeta(doc.id, System.currentTimeMillis(), file.length(), firstRow, CodeLanguage.PLAIN.name)
    }

    suspend fun loadSlideDeck(doc: DocumentEntity): SlideDeckData = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        if (!file.exists()) return@withContext SlideDeckData(listOf(SlideItem(title = "Slide 1", body = "")))
        file.inputStream().use { OfficeDocumentEngine.readPptx(it) }
    }

    suspend fun saveSlideDeck(doc: DocumentEntity, deck: SlideDeckData) = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        file.outputStream().use { OfficeDocumentEngine.writePptx(deck, it) }
        syncBackToSourceUriIfPossible(doc.sourceUri, file)
        val snippet = deck.slides.firstOrNull()?.let { "${it.title}: ${it.body}" }.orEmpty().replace("\n", " ").take(140)
        dao.updateDocumentMeta(doc.id, System.currentTimeMillis(), file.length(), snippet, CodeLanguage.PLAIN.name)
    }

    fun getBookCoverFile(docId: String): File {
        val dir = File(context.filesDir, "book_covers").apply { if (!exists()) mkdirs() }
        return File(dir, "$docId.img")
    }

    suspend fun loadDocumentFontProfile(doc: DocumentEntity): com.example.engine.DocumentFontProfile =
        withContext(Dispatchers.IO) {
            com.example.engine.DocumentFontManager.inspectDocumentFonts(
                context = context,
                docId = doc.id,
                localFile = File(doc.localPath),
                format = DocumentFormat.fromId(doc.formatName)
            )
        }

    suspend fun exportHighlightsToMarkdownDoc(
        bookTitle: String,
        bookmarks: List<BookmarkNoteEntity>,
        isUk: Boolean
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val cleanTitle = bookTitle.substringBeforeLast('.')
        val suffix = if (isUk) "Нотатки" else "Highlights"
        val fileName = "${cleanTitle.replace(Regex("[\\\\/:*?\"<>|]"), "_")}_$suffix.md"
        val targetFile = File(workspaceDir, "${id}_$fileName")

        val md = buildString {
            appendLine("# $cleanTitle — $suffix")
            appendLine()
            bookmarks.forEachIndexed { idx, bm ->
                appendLine("### ${idx + 1}. ${bm.chapterTitle}")
                appendLine("> ${bm.quoteSnippet}")
                if (bm.noteText.isNotBlank()) {
                    appendLine()
                    appendLine("**${if (isUk) "Нотатка" else "Note"}:** ${bm.noteText}")
                }
                appendLine()
            }
        }
        targetFile.writeText(md, Charsets.UTF_8)
        val entity = DocumentEntity(
            id = id,
            title = fileName,
            formatName = DocumentFormat.MARKDOWN.name,
            localPath = targetFile.absolutePath,
            sizeBytes = targetFile.length(),
            updatedAt = System.currentTimeMillis(),
            snippet = md.replace("\n", " ").take(140),
            detectedCodeLanguage = CodeLanguage.MARKDOWN.name
        )
        dao.upsertDocument(entity)
        entity
    }

    suspend fun loadBookContent(doc: DocumentEntity): BookContent = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        val format = DocumentFormat.fromId(doc.formatName)
        if (!file.exists()) {
            return@withContext EbookAndPdfEngine.fromTextOrMarkdown(doc.title, DocumentFormat.TXT, "")
        }
        val coverFile = getBookCoverFile(doc.id)
        when (format) {
            DocumentFormat.EPUB -> file.inputStream().use { EbookAndPdfEngine.parseEpub(it, doc.title, coverFile) }
            DocumentFormat.FB2 -> EbookAndPdfEngine.parseFb2(file.readText(Charsets.UTF_8), doc.title, coverFile)
            DocumentFormat.DOCX -> EbookAndPdfEngine.fromRichBlocks(doc.title, file.inputStream().use { OfficeDocumentEngine.readDocx(it) })
            DocumentFormat.ODT -> EbookAndPdfEngine.fromRichBlocks(doc.title, file.inputStream().use { OfficeDocumentEngine.readOdt(it) })
            DocumentFormat.RTF -> EbookAndPdfEngine.fromRichBlocks(doc.title, OfficeDocumentEngine.readRtf(file.readText(Charsets.UTF_8)))
            else -> EbookAndPdfEngine.fromTextOrMarkdown(doc.title, format, file.readText(Charsets.UTF_8))
        }
    }

    suspend fun extractPlainTextForAi(doc: DocumentEntity): String = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        if (!file.exists()) return@withContext ""
        extractPlainText(file, DocumentFormat.fromId(doc.formatName))
    }

    suspend fun exportToUri(doc: DocumentEntity, targetUri: Uri, targetExt: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(doc.localPath)
            val format = DocumentFormat.fromId(doc.formatName)
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                when (targetExt.lowercase()) {
                    "pdf" -> {
                        if (format == DocumentFormat.PDF) {
                            file.inputStream().use { it.copyTo(out) }
                        } else {
                            val text = extractPlainText(file, format)
                            EbookAndPdfEngine.exportTextToPdf(doc.title.substringBeforeLast('.'), text, out)
                        }
                    }
                    "md" -> {
                        val md = when (format) {
                            DocumentFormat.DOCX -> OfficeDocumentEngine.blocksToMarkdown(file.inputStream().use { OfficeDocumentEngine.readDocx(it) })
                            DocumentFormat.ODT -> OfficeDocumentEngine.blocksToMarkdown(file.inputStream().use { OfficeDocumentEngine.readOdt(it) })
                            else -> extractPlainText(file, format)
                        }
                        out.write(md.toByteArray(Charsets.UTF_8))
                    }
                    "html" -> {
                        val html = com.example.engine.MarkdownParser.toHtml(extractPlainText(file, format), doc.title)
                        out.write(html.toByteArray(Charsets.UTF_8))
                    }
                    "txt" -> {
                        out.write(extractPlainText(file, format).toByteArray(Charsets.UTF_8))
                    }
                    "csv" -> {
                        if (format == DocumentFormat.CSV) {
                            file.inputStream().use { it.copyTo(out) }
                        } else if (format == DocumentFormat.XLSX) {
                            val wb = file.inputStream().use { OfficeDocumentEngine.readXlsx(it) }
                            val csvText = OfficeDocumentEngine.writeCsv(wb.sheets.first())
                            out.write(csvText.toByteArray(Charsets.UTF_8))
                        } else {
                            file.inputStream().use { it.copyTo(out) }
                        }
                    }
                    "xlsx" -> {
                        if (format == DocumentFormat.XLSX) {
                            file.inputStream().use { it.copyTo(out) }
                        } else if (format == DocumentFormat.CSV) {
                            val wb = OfficeDocumentEngine.readCsv(file.readText(Charsets.UTF_8))
                            OfficeDocumentEngine.writeXlsx(wb, out)
                        } else {
                            file.inputStream().use { it.copyTo(out) }
                        }
                    }
                    else -> {
                        file.inputStream().use { it.copyTo(out) }
                    }
                }
            } ?: error("Cannot write to export URI")
            Unit
        }
    }

    private fun extractPlainText(file: File, format: DocumentFormat): String = runCatching {
        when (format) {
            DocumentFormat.DOCX -> OfficeDocumentEngine.blocksToPlainText(file.inputStream().use { OfficeDocumentEngine.readDocx(it) })
            DocumentFormat.ODT -> OfficeDocumentEngine.blocksToPlainText(file.inputStream().use { OfficeDocumentEngine.readOdt(it) })
            DocumentFormat.RTF -> OfficeDocumentEngine.blocksToPlainText(OfficeDocumentEngine.readRtf(file.readText(Charsets.UTF_8)))
            DocumentFormat.XLSX -> {
                val wb = file.inputStream().use { OfficeDocumentEngine.readXlsx(it) }
                wb.sheets.joinToString("\n\n") { s ->
                    "${s.name}:\n" + s.rows.joinToString("\n") { r -> r.joinToString(" | ") }
                }
            }
            DocumentFormat.PPTX -> {
                val deck = file.inputStream().use { OfficeDocumentEngine.readPptx(it) }
                deck.slides.mapIndexed { i, s -> "Slide ${i + 1}: ${s.title}\n${s.body}\n${s.notes}" }.joinToString("\n\n")
            }
            DocumentFormat.EPUB -> file.inputStream().use { EbookAndPdfEngine.parseEpub(it, file.name).plainText }
            DocumentFormat.FB2 -> EbookAndPdfEngine.parseFb2(file.readText(Charsets.UTF_8), file.name).plainText
            DocumentFormat.PDF -> {
                val paras = com.example.engine.PdfSmartEngine.extractReflowTextParagraphs(file)
                if (paras.isNotEmpty()) paras.joinToString("\n\n") else "PDF document (${file.name})"
            }
            else -> file.readText(Charsets.UTF_8)
        }
    }.getOrDefault("")

    private fun syncBackToSourceUriIfPossible(sourceUri: String?, file: File) {
        if (sourceUri.isNullOrBlank()) return
        runCatching {
            val uri = Uri.parse(sourceUri)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
