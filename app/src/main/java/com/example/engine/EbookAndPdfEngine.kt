package com.example.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.domain.CodeLanguage
import com.example.domain.DocumentFormat
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader

enum class ReaderBlockKind { CHAPTER_TITLE, HEADING, PARAGRAPH, QUOTE, EPIGRAPH, CODE, DIVIDER }

data class BookChapter(
    val index: Int,
    val title: String,
    val startBlockIndex: Int
)

data class ReaderBlock(
    val index: Int,
    val chapterIndex: Int,
    val chapterTitle: String,
    val kind: ReaderBlockKind,
    val text: String,
    val codeLanguage: CodeLanguage = CodeLanguage.PLAIN
)

data class BookContent(
    val title: String,
    val author: String,
    val chapters: List<BookChapter>,
    val blocks: List<ReaderBlock>,
    val coverImagePath: String? = null
) {
    val plainText: String
        get() = blocks.joinToString("\n\n") { it.text }

    val totalWords: Int
        get() = blocks.sumOf { blk ->
            if (blk.text.isBlank()) 0 else blk.text.trim().split(Regex("\\s+")).size
        }
}

object EbookAndPdfEngine {

    fun parseEpub(input: InputStream, fallbackTitle: String, coverTargetFile: File? = null): BookContent {
        val entries = OfficeDocumentEngine.unzipEntries(input)
        val containerXml = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8)
        val opfPath = containerXml?.let {
            Regex("""full-path=["']([^"']+)["']""").find(it)?.groupValues?.get(1)
        } ?: entries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }

        val opfXml = opfPath?.let { entries[it]?.toString(Charsets.UTF_8) }
        val opfDir = opfPath?.substringBeforeLast('/', "")?.let { if (it.isEmpty()) "" else "$it/" } ?: ""

        var title = fallbackTitle.substringBeforeLast('.')
        var author = ""
        val manifest = mutableMapOf<String, String>()
        val spineIds = mutableListOf<String>()
        var coverManifestId: String? = null
        var coverHref: String? = null

        if (opfXml != null) {
            runCatching {
                val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
                parser.setInput(StringReader(opfXml))
                while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType == XmlPullParser.START_TAG) {
                        when (parser.name.substringAfter(':').lowercase()) {
                            "title" -> {
                                val t = parser.nextText().trim()
                                if (t.isNotEmpty()) title = t
                            }
                            "creator" -> {
                                val a = parser.nextText().trim()
                                if (a.isNotEmpty() && author.isEmpty()) author = a
                            }
                            "meta" -> {
                                val metaName = parser.getAttributeValue(null, "name")
                                val metaContent = parser.getAttributeValue(null, "content")
                                if (metaName.equals("cover", ignoreCase = true) && !metaContent.isNullOrBlank()) {
                                    coverManifestId = metaContent
                                }
                            }
                            "item" -> {
                                val id = parser.getAttributeValue(null, "id")
                                val href = parser.getAttributeValue(null, "href")
                                val props = parser.getAttributeValue(null, "properties").orEmpty()
                                val media = parser.getAttributeValue(null, "media-type").orEmpty()
                                if (id != null && href != null) {
                                    manifest[id] = href
                                    if ("cover-image" in props.lowercase() || (media.startsWith("image/") && "cover" in id.lowercase() && coverHref == null)) {
                                        coverHref = href
                                    }
                                }
                            }
                            "itemref" -> {
                                parser.getAttributeValue(null, "idref")?.let { spineIds.add(it) }
                            }
                        }
                    }
                    parser.next()
                }
            }
        }

        // Extract cover image to local cache if available
        var savedCoverPath: String? = null
        if (coverTargetFile != null) {
            val resolvedCoverHref = coverHref ?: coverManifestId?.let { manifest[it] }
            val coverBytes = resolvedCoverHref?.let { href ->
                entries["$opfDir$href"] ?: entries[href] ?: entries[href.removePrefix("./")]
            } ?: entries.entries.firstOrNull { (k, _) ->
                val l = k.lowercase()
                "cover" in l && (l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".png") || l.endsWith(".webp"))
            }?.value
            if (coverBytes != null && coverBytes.size in 512..6_000_000) {
                runCatching {
                    coverTargetFile.parentFile?.mkdirs()
                    coverTargetFile.writeBytes(coverBytes)
                    savedCoverPath = coverTargetFile.absolutePath
                }
            }
        }

        val chapterPaths = if (spineIds.isNotEmpty()) {
            spineIds.mapNotNull { id -> manifest[id]?.let { "$opfDir$it" } }
        } else {
            entries.keys.filter {
                it.endsWith(".xhtml", true) || it.endsWith(".html", true) || it.endsWith(".htm", true)
            }.sorted()
        }

        val chapters = mutableListOf<BookChapter>()
        val blocks = mutableListOf<ReaderBlock>()

        chapterPaths.forEachIndexed { cIdx, path ->
            val rawHtml = (entries[path] ?: entries[path.removePrefix("./")])?.toString(Charsets.UTF_8) ?: return@forEachIndexed
            val extracted = extractHtmlBlocks(rawHtml)
            if (extracted.isEmpty()) return@forEachIndexed
            val chapterTitle = extracted.firstOrNull { it.first in setOf(ReaderBlockKind.CHAPTER_TITLE, ReaderBlockKind.HEADING) }?.second
                ?: "Chapter ${cIdx + 1}"
            chapters.add(BookChapter(cIdx, chapterTitle, blocks.size))
            extracted.forEach { (kind, txt) ->
                blocks.add(
                    ReaderBlock(
                        index = blocks.size,
                        chapterIndex = cIdx,
                        chapterTitle = chapterTitle,
                        kind = kind,
                        text = txt
                    )
                )
            }
        }

        if (blocks.isEmpty()) {
            blocks.add(ReaderBlock(0, 0, title, ReaderBlockKind.PARAGRAPH, "(Empty EPUB)"))
            chapters.add(BookChapter(0, title, 0))
        }
        return BookContent(title, author, chapters, blocks, savedCoverPath)
    }

    fun parseFb2(rawXml: String, fallbackTitle: String, coverTargetFile: File? = null): BookContent {
        var title = fallbackTitle.substringBeforeLast('.')
        var authorFirst = ""
        var authorLast = ""
        val chapters = mutableListOf<BookChapter>()
        val blocks = mutableListOf<ReaderBlock>()
        var savedCoverPath: String? = null

        // Extract base64 cover image from <binary> if present
        if (coverTargetFile != null) {
            runCatching {
                val binMatch = Regex("""<binary[^>]*content-type=["']image/[^"']+["'][^>]*>([\s\S]*?)</binary>""", RegexOption.IGNORE_CASE)
                    .find(rawXml)
                val b64 = binMatch?.groupValues?.get(1)?.replace(Regex("\\s+"), "")
                if (!b64.isNullOrBlank()) {
                    val decoded = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    if (decoded.size in 512..6_000_000) {
                        coverTargetFile.parentFile?.mkdirs()
                        coverTargetFile.writeBytes(decoded)
                        savedCoverPath = coverTargetFile.absolutePath
                    }
                }
            }
        }

        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(rawXml))
            var inBody = false
            var inTitle = false
            var inEpigraph = false
            var inCite = false
            var currentChapterIdx = 0
            var currentChapterTitle = title

            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.substringAfter(':').lowercase()) {
                            "book-title" -> if (!inBody) title = parser.nextText().trim().ifEmpty { title }
                            "first-name" -> if (!inBody && authorFirst.isEmpty()) authorFirst = parser.nextText().trim()
                            "last-name" -> if (!inBody && authorLast.isEmpty()) authorLast = parser.nextText().trim()
                            "body" -> inBody = true
                            "section" -> if (inBody) {
                                currentChapterIdx = chapters.size
                                currentChapterTitle = "Section ${currentChapterIdx + 1}"
                                chapters.add(BookChapter(currentChapterIdx, currentChapterTitle, blocks.size))
                            }
                            "title" -> if (inBody) inTitle = true
                            "epigraph" -> if (inBody) inEpigraph = true
                            "cite" -> if (inBody) inCite = true
                            "p", "v" -> if (inBody) {
                                val txt = collectNestedText(parser, parser.name).trim()
                                if (txt.isNotEmpty()) {
                                    val kind = when {
                                        inTitle -> ReaderBlockKind.CHAPTER_TITLE
                                        inEpigraph -> ReaderBlockKind.EPIGRAPH
                                        inCite -> ReaderBlockKind.QUOTE
                                        else -> ReaderBlockKind.PARAGRAPH
                                    }
                                    if (inTitle && chapters.isNotEmpty()) {
                                        currentChapterTitle = txt
                                        val last = chapters.last()
                                        chapters[chapters.lastIndex] = last.copy(title = txt)
                                    }
                                    blocks.add(
                                        ReaderBlock(
                                            index = blocks.size,
                                            chapterIndex = currentChapterIdx,
                                            chapterTitle = currentChapterTitle,
                                            kind = kind,
                                            text = txt
                                        )
                                    )
                                }
                            }
                            "empty-line" -> if (inBody && blocks.isNotEmpty()) {
                                blocks.add(ReaderBlock(blocks.size, currentChapterIdx, currentChapterTitle, ReaderBlockKind.DIVIDER, ""))
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name.substringAfter(':').lowercase()) {
                            "body" -> inBody = false
                            "title" -> inTitle = false
                            "epigraph" -> inEpigraph = false
                            "cite" -> inCite = false
                        }
                    }
                }
                parser.next()
            }
        }

        val author = listOf(authorFirst, authorLast).filter { it.isNotBlank() }.joinToString(" ")
        if (chapters.isEmpty()) chapters.add(BookChapter(0, title, 0))
        if (blocks.isEmpty()) {
            blocks.add(ReaderBlock(0, 0, title, ReaderBlockKind.PARAGRAPH, rawXml.take(4000)))
        }
        return BookContent(title, author, chapters, blocks, savedCoverPath)
    }

    fun fromTextOrMarkdown(title: String, format: DocumentFormat, rawText: String): BookContent {
        val cleanTitle = title.substringBeforeLast('.')
        val chapters = mutableListOf<BookChapter>()
        val blocks = mutableListOf<ReaderBlock>()

        when (format) {
            DocumentFormat.MARKDOWN -> {
                val mdBlocks = MarkdownParser.parse(rawText)
                var chIdx = 0
                var chTitle = cleanTitle
                chapters.add(BookChapter(0, cleanTitle, 0))
                mdBlocks.forEach { b ->
                    when (b) {
                        is MdBlock.Heading -> {
                            if (b.level <= 2) {
                                chIdx = chapters.size
                                chTitle = b.text
                                chapters.add(BookChapter(chIdx, b.text, blocks.size))
                            }
                            blocks.add(
                                ReaderBlock(
                                    blocks.size, chIdx, chTitle,
                                    if (b.level == 1) ReaderBlockKind.CHAPTER_TITLE else ReaderBlockKind.HEADING,
                                    b.text
                                )
                            )
                        }
                        is MdBlock.CodeFence -> blocks.add(
                            ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.CODE, b.code, b.language)
                        )
                        is MdBlock.Quote -> blocks.add(
                            ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.QUOTE, b.text)
                        )
                        is MdBlock.Checklist -> blocks.add(
                            ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.PARAGRAPH, "${if (b.checked) "☑" else "☐"} ${b.text}")
                        )
                        is MdBlock.BulletItem -> blocks.add(
                            ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.PARAGRAPH, "• ${b.text}")
                        )
                        is MdBlock.OrderedItem -> blocks.add(
                            ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.PARAGRAPH, "${b.number}. ${b.text}")
                        )
                        is MdBlock.Table -> {
                            val rendered = (listOf(b.headers) + b.rows).joinToString("\n") { it.joinToString(" | ") }
                            blocks.add(ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.CODE, rendered, CodeLanguage.PLAIN))
                        }
                        is MdBlock.Paragraph -> blocks.add(
                            ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.PARAGRAPH, b.text)
                        )
                        is MdBlock.Divider -> blocks.add(
                            ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.DIVIDER, "")
                        )
                    }
                }
            }
            DocumentFormat.HTML -> {
                val extracted = extractHtmlBlocks(rawText)
                chapters.add(BookChapter(0, cleanTitle, 0))
                extracted.forEach { (k, txt) ->
                    blocks.add(ReaderBlock(blocks.size, 0, cleanTitle, k, txt))
                }
            }
            else -> {
                chapters.add(BookChapter(0, cleanTitle, 0))
                val paras = rawText.replace("\r\n", "\n").split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
                if (format.isCodeFormat) {
                    val lang = CodeLanguage.detect(title, rawText)
                    blocks.add(ReaderBlock(0, 0, cleanTitle, ReaderBlockKind.CODE, rawText, lang))
                } else {
                    paras.forEachIndexed { idx, p ->
                        val isHeading = p.length < 75 && !p.endsWith('.') && (p.startsWith("Розділ", true) || p.startsWith("Chapter", true) || idx == 0 && p.length < 50)
                        if (isHeading && idx > 0) {
                            chapters.add(BookChapter(chapters.size, p, blocks.size))
                        }
                        blocks.add(
                            ReaderBlock(
                                blocks.size,
                                (chapters.size - 1).coerceAtLeast(0),
                                chapters.last().title,
                                if (isHeading) ReaderBlockKind.CHAPTER_TITLE else ReaderBlockKind.PARAGRAPH,
                                p
                            )
                        )
                    }
                }
            }
        }

        if (blocks.isEmpty()) {
            blocks.add(ReaderBlock(0, 0, cleanTitle, ReaderBlockKind.PARAGRAPH, rawText))
        }
        return BookContent(cleanTitle, "", chapters, blocks)
    }

    fun fromRichBlocks(title: String, richBlocks: List<RichBlock>): BookContent {
        val cleanTitle = title.substringBeforeLast('.')
        val chapters = mutableListOf(BookChapter(0, cleanTitle, 0))
        val blocks = richBlocks.mapIndexed { idx, rb ->
            val kind = when (rb.kind) {
                BlockKind.H1 -> {
                    if (idx > 0) chapters.add(BookChapter(chapters.size, rb.text, idx))
                    ReaderBlockKind.CHAPTER_TITLE
                }
                BlockKind.H2, BlockKind.H3 -> ReaderBlockKind.HEADING
                BlockKind.QUOTE -> ReaderBlockKind.QUOTE
                BlockKind.CODE -> ReaderBlockKind.CODE
                else -> ReaderBlockKind.PARAGRAPH
            }
            val text = when (rb.kind) {
                BlockKind.BULLET -> "• ${rb.text}"
                BlockKind.CHECKLIST -> "${if (rb.checked) "☑" else "☐"} ${rb.text}"
                else -> rb.text
            }
            ReaderBlock(idx, chapters.last().index, chapters.last().title, kind, text)
        }
        return BookContent(cleanTitle, "", chapters, blocks)
    }

    fun exportTextToPdf(title: String, bodyText: String, output: OutputStream) {
        val pdf = PdfDocument()
        val pageWidth = 595 // A4 pt
        val pageHeight = 842
        val margin = 48f
        val maxWidth = pageWidth - margin * 2

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 27, 24)
            textSize = 20f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(42, 38, 34)
            textSize = 12f
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 112, 102)
            textSize = 9f
        }

        val wrappedLines = mutableListOf<String>()
        for (rawLine in bodyText.replace("\r\n", "\n").split("\n")) {
            if (rawLine.isEmpty()) {
                wrappedLines.add("")
                continue
            }
            var remaining = rawLine
            while (remaining.isNotEmpty()) {
                val count = bodyPaint.breakText(remaining, true, maxWidth, null).coerceAtLeast(1)
                if (count < remaining.length) {
                    val spaceIdx = remaining.lastIndexOf(' ', count)
                    val cut = if (spaceIdx > 10) spaceIdx else count
                    wrappedLines.add(remaining.substring(0, cut).trimEnd())
                    remaining = remaining.substring(cut).trimStart()
                } else {
                    wrappedLines.add(remaining)
                    remaining = ""
                }
            }
        }

        var pageNum = 1
        var lineIndex = 0
        do {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
            val page = pdf.startPage(pageInfo)
            val canvas: Canvas = page.canvas
            canvas.drawColor(Color.rgb(250, 247, 242))

            var y = margin + 16f
            if (pageNum == 1) {
                canvas.drawText(title.take(60), margin, y, titlePaint)
                y += 30f
            }

            val lineHeight = 18f
            while (lineIndex < wrappedLines.size && y + lineHeight < pageHeight - margin - 20f) {
                canvas.drawText(wrappedLines[lineIndex], margin, y, bodyPaint)
                y += lineHeight
                lineIndex++
            }
            canvas.drawText("FolioDesk  •  $pageNum", margin, pageHeight - 24f, footerPaint)
            pdf.finishPage(page)
            pageNum++
        } while (lineIndex < wrappedLines.size)

        pdf.writeTo(output)
        pdf.close()
    }

    fun exportTextToPdfFile(title: String, bodyText: String, targetFile: File) {
        targetFile.outputStream().use { exportTextToPdf(title, bodyText, it) }
    }

    private fun extractHtmlBlocks(html: String): List<Pair<ReaderBlockKind, String>> {
        val noScripts = html
            .replace(Regex("<(script|style|head)[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")

        val results = mutableListOf<Pair<ReaderBlockKind, String>>()
        val tagRegex = Regex("<(h[1-6]|p|blockquote|pre|li|div)[^>]*>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE)
        for (m in tagRegex.findAll(noScripts)) {
            val tag = m.groupValues[1].lowercase()
            val inner = decodeHtmlEntities(m.groupValues[2].replace(Regex("<[^>]+>"), " "))
                .replace(Regex("[ \\t]+"), " ")
                .trim()
            if (inner.isEmpty()) continue
            val kind = when {
                tag == "h1" -> ReaderBlockKind.CHAPTER_TITLE
                tag.startsWith("h") -> ReaderBlockKind.HEADING
                tag == "blockquote" -> ReaderBlockKind.QUOTE
                tag == "pre" -> ReaderBlockKind.CODE
                else -> ReaderBlockKind.PARAGRAPH
            }
            results.add(kind to inner)
        }
        if (results.isEmpty()) {
            val stripped = decodeHtmlEntities(noScripts.replace(Regex("<[^>]+>"), "\n"))
                .split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }
            stripped.forEach { results.add(ReaderBlockKind.PARAGRAPH to it) }
        }
        return results
    }

    private fun collectNestedText(parser: XmlPullParser, tagName: String): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> {
                    depth--
                    if (parser.name == tagName && depth == 0) break
                }
                XmlPullParser.TEXT -> sb.append(parser.text)
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return sb.toString()
    }

    private fun decodeHtmlEntities(input: String): String = input
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")
        .replace("&laquo;", "«")
        .replace("&raquo;", "»")
}
