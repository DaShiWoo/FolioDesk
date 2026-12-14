package com.example.engine

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class BlockKind { H1, H2, H3, PARAGRAPH, BULLET, NUMBERED, CHECKLIST, QUOTE, CODE, TABLE, PAGE_BREAK, IMAGE }
enum class BlockAlign { START, CENTER, END, JUSTIFY }

data class RichBlock(
    val id: String = UUID.randomUUID().toString(),
    val kind: BlockKind = BlockKind.PARAGRAPH,
    val text: String = "",
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val checked: Boolean = false,
    val align: BlockAlign = BlockAlign.START,
    val highlightTag: String = "", // "", "yellow", "mint", "rose"
    val textColorHex: String = "",
    val fontSizeDeltaSp: Int = 0,
    val indentLevel: Int = 0,
    val tableRows: List<List<String>> = emptyList(),
    val imagePath: String = "",
    val imageCaption: String = "",
    val imageRelId: String = ""
)

data class NativePivotTableInfo(
    val name: String,
    val ref: String = "",
    val sourceSheet: String = "",
    val sourceRef: String = "",
    val rowFields: List<String> = emptyList(),
    val columnFields: List<String> = emptyList(),
    val dataFields: List<String> = emptyList(),
    val pageFields: List<String> = emptyList(),
    val rowFieldIndices: List<Int> = emptyList(),
    val colFieldIndices: List<Int> = emptyList(),
    val dataFieldIndices: List<Int> = emptyList(),
    val aggregation: PivotAggregation = PivotAggregation.SUM
)

data class SheetData(
    val name: String,
    val rows: List<List<String>>,
    val boldHeader: Boolean = true,
    val cellStyles: Map<String, CellStyle> = emptyMap(), // key = "r:c"
    val freezeHeaderRow: Boolean = false,
    val freezeFirstCol: Boolean = false,
    val conditionalFormat: ConditionalFormatConfig = ConditionalFormatConfig(),
    val mergedCells: List<String> = emptyList(),
    val cachedValues: Map<String, String> = emptyMap(), // key = "r:c" -> cached evaluated result
    val cellFormulas: Map<String, String> = emptyMap(), // key = "r:c" -> raw formula when grid stores cached value
    val colWidthsPx: Map<Int, Int> = emptyMap(),
    val pivotTables: List<NativePivotTableInfo> = emptyList()
)

data class WorkbookData(
    val sheets: List<SheetData>,
    val namedRanges: Map<String, String> = emptyMap()
)

enum class SlideLayout(val labelUk: String, val labelEn: String) {
    TITLE_BODY("Заголовок + Текст", "Title & Body"),
    TITLE_ONLY("Титульний слайд", "Title Hero"),
    TWO_COLUMN("Дві колонки", "Two Columns"),
    BIG_STAT("Ключова метрика", "KPI Stat"),
    QUOTE_HERO("Цитата", "Quote")
}

enum class SlideThemePreset(val labelUk: String, val labelEn: String) {
    WARM_PAPER("Теплий папір", "Warm Paper"),
    INK_SLATE("Темна студія", "Ink Slate"),
    TERRACOTTA("Теракота", "Terracotta"),
    FOREST("Лісовий", "Forest"),
    ROYAL_NAVY("Глибокий синій", "Royal Navy")
}

enum class SlideVisualKind { TEXT_SHAPE, IMAGE, TABLE }

data class SlideVisualElement(
    val kind: SlideVisualKind = SlideVisualKind.TEXT_SHAPE,
    val xFrac: Float = 0.06f,
    val yFrac: Float = 0.08f,
    val wFrac: Float = 0.88f,
    val hFrac: Float = 0.2f,
    val text: String = "",
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val fontSizeSp: Float = 16f,
    val textColorHex: String = "",
    val fillColorHex: String = "",
    val borderColorHex: String = "",
    val shapeType: String = "rect",
    val align: BlockAlign = BlockAlign.START,
    val imagePath: String = "",
    val tableRows: List<List<String>> = emptyList()
)

data class SlideItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val notes: String = "",
    val align: BlockAlign = BlockAlign.START,
    val layout: SlideLayout = SlideLayout.TITLE_BODY,
    val themePreset: SlideThemePreset = SlideThemePreset.WARM_PAPER,
    val rightColumnBody: String = "",
    val statValue: String = "",
    val statLabel: String = "",
    val imagePath: String = "",
    val imageCaption: String = "",
    val aspectRatio: Float = 16f / 9f,
    val backgroundColorHex: String = "",
    val backgroundImagePath: String = "",
    val elements: List<SlideVisualElement> = emptyList(),
    val extraImagePaths: List<String> = emptyList(),
    val tables: List<List<List<String>>> = emptyList()
)

data class SlideDeckData(
    val slides: List<SlideItem>
)

object OfficeDocumentEngine {

    // ===================== WORD (.docx / .odt / .rtf) =====================

    private data class ZipRel(
        val id: String,
        val type: String,
        val target: String,
        val isExternal: Boolean
    )

    private data class DocxParagraphState(
        val textBuf: StringBuilder = StringBuilder(),
        var kind: BlockKind = BlockKind.PARAGRAPH,
        var bold: Boolean = false,
        var italic: Boolean = false,
        var underline: Boolean = false,
        var strike: Boolean = false,
        var align: BlockAlign = BlockAlign.START,
        var textColorHex: String = "",
        var indentLevel: Int = 0,
        var fontSizeDeltaSp: Int = 0,
        val imageRelIds: MutableList<String> = mutableListOf()
    )

    fun isZipArchive(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        return runCatching {
            file.inputStream().use { ins ->
                val sig = ByteArray(4)
                ins.read(sig) == 4 && sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    fun detectFormatFromFileContent(file: File): com.example.domain.DocumentFormat? {
        if (!file.exists() || file.length() == 0L) return null
        val head = ByteArray(minOf(file.length(), 512L).toInt())
        runCatching { file.inputStream().use { it.read(head) } }
        val headAscii = String(head, Charsets.ISO_8859_1).trimStart()
        if (headAscii.startsWith("%PDF-")) return com.example.domain.DocumentFormat.PDF
        if (headAscii.startsWith("{\\rtf")) return com.example.domain.DocumentFormat.RTF

        if (LegacyAndArchiveFormatEngine.isOle2Binary(file)) {
            return LegacyAndArchiveFormatEngine.detectOle2Format(file)
        }

        if (isZipArchive(file)) {
            return runCatching {
                var mime = ""
                var contentTypes = ""
                var hasWord = false
                var hasXl = false
                var hasPpt = false
                var hasEpub = false
                var hasContentXml = false
                var imageCount = 0
                ZipInputStream(file.inputStream().buffered()).use { zis ->
                    var entry = zis.nextEntry
                    var inspected = 0
                    while (entry != null && inspected < 400) {
                        val norm = entry.name.replace('\\', '/').trimStart('/').lowercase()
                        when {
                            norm == "mimetype" -> {
                                mime = zis.readBytes().toString(Charsets.UTF_8).trim().lowercase()
                            }
                            norm == "[content_types].xml" -> {
                                contentTypes = zis.readBytes().toString(Charsets.UTF_8).lowercase()
                            }
                            norm == "meta-inf/container.xml" || norm.endsWith(".opf") -> hasEpub = true
                            norm.startsWith("word/") -> hasWord = true
                            norm.startsWith("xl/") -> hasXl = true
                            norm.startsWith("ppt/") -> hasPpt = true
                            norm == "content.xml" -> hasContentXml = true
                            isImagePath(norm) && !norm.contains("__macosx") -> imageCount++
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                        inspected++
                    }
                }
                when {
                    mime == "application/vnd.oasis.opendocument.spreadsheet" -> com.example.domain.DocumentFormat.ODS
                    mime == "application/vnd.oasis.opendocument.text" -> com.example.domain.DocumentFormat.ODT
                    mime == "application/epub+zip" || hasEpub -> com.example.domain.DocumentFormat.EPUB
                    hasWord || "wordprocessingml" in contentTypes -> com.example.domain.DocumentFormat.DOCX
                    hasXl || "spreadsheetml" in contentTypes -> com.example.domain.DocumentFormat.XLSX
                    hasPpt || "presentationml" in contentTypes -> com.example.domain.DocumentFormat.PPTX
                    hasContentXml -> com.example.domain.DocumentFormat.ODT
                    imageCount > 0 -> com.example.domain.DocumentFormat.CBZ
                    else -> null
                }
            }.getOrNull()
        }
        return null
    }

    fun readDocxFile(file: File, mediaOutputDir: File? = null): List<RichBlock> {
        if (!file.exists() || file.length() == 0L) return listOf(RichBlock(text = ""))
        if (LegacyAndArchiveFormatEngine.isOle2Binary(file)) {
            return LegacyAndArchiveFormatEngine.readLegacyDoc(file, mediaOutputDir)
        }
        if (isZipArchive(file)) {
            val entries = unzipFileEntries(file)
            if (entries.isNotEmpty()) {
                return readDocxFromEntries(entries, mediaOutputDir)
            }
        }
        val bytes = runCatching { file.readBytes() }.getOrElse { return listOf(RichBlock(text = "")) }
        return readNonZipDocumentBytes(bytes, mediaOutputDir)
    }

    fun readDocx(input: InputStream, mediaOutputDir: File? = null): List<RichBlock> {
        val rawBytes = runCatching { input.readBytes() }.getOrElse { return listOf(RichBlock(text = "")) }
        if (rawBytes.isEmpty()) return listOf(RichBlock(text = ""))
        val entries = unzipEntries(rawBytes.inputStream())
        if (entries.isNotEmpty()) {
            return readDocxFromEntries(entries, mediaOutputDir)
        }
        return readNonZipDocumentBytes(rawBytes, mediaOutputDir)
    }

    private fun readNonZipDocumentBytes(rawBytes: ByteArray, mediaOutputDir: File? = null): List<RichBlock> {
        if (rawBytes.size >= 8) {
            val oleMagic = byteArrayOf(
                0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
                0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
            )
            if (rawBytes.copyOfRange(0, 8).contentEquals(oleMagic)) {
                val tmp = runCatching { File.createTempFile("doc_ole_", ".doc").apply { writeBytes(rawBytes) } }.getOrNull()
                if (tmp != null) {
                    return try {
                        LegacyAndArchiveFormatEngine.readLegacyDoc(tmp, mediaOutputDir)
                    } finally {
                        tmp.delete()
                    }
                }
            }
        }
        val text = decodeTextBytes(rawBytes)
        val sample = text.trimStart().take(1500).lowercase()
        return when {
            sample.startsWith("{\\rtf") -> readRtf(text)
            "<w:worddocument" in sample || "progid=\"word.document\"" in sample || "wordprocessingml" in sample -> {
                val paras = extractXmlParagraphRuns(text).ifEmpty { extractXmlTextRegexFallback(text) }
                if (paras.isNotEmpty()) paras.map { RichBlock(text = it) } else listOf(RichBlock(text = ""))
            }
            "<html" in sample || "<!doctype html" in sample || "<body" in sample || "content-type: text/html" in sample -> {
                parseHtmlToRichBlocks(text)
            }
            text.isNotBlank() -> {
                text.replace("\r\n", "\n").replace('\r', '\n')
                    .split(Regex("\n+"))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .map { RichBlock(text = it) }
                    .ifEmpty { listOf(RichBlock(text = "")) }
            }
            else -> listOf(RichBlock(text = ""))
        }
    }

    internal fun readDocxFromEntries(entries: Map<String, ByteArray>, mediaOutputDir: File? = null): List<RichBlock> {
        val rootRels = parseRelationshipsFull(findTextEntry(entries, "_rels/.rels"))
        val contentTypesXml = findTextEntry(entries, "[Content_Types].xml").orEmpty()
        val mainDocFromCt = Regex(
            """PartName=["']/?([^"']+)["'][^>]*ContentType=["'][^"']*wordprocessingml\.(?:document|template)\.main""",
            RegexOption.IGNORE_CASE
        ).find(contentTypesXml)?.groupValues?.get(1)?.trimStart('/')

        val mainDocPath = rootRels.firstOrNull {
            !it.isExternal && it.type.contains("officeDocument", ignoreCase = true)
        }?.let { resolveZipTarget("", it.target) }
            ?.let { findEntryKey(entries, it) }
            ?: mainDocFromCt?.let { findEntryKey(entries, it) }
            ?: listOf("word/document.xml", "word/document2.xml").firstNotNullOfOrNull { findEntryKey(entries, it) }
            ?: entries.keys.firstOrNull { it.lowercase().matches(Regex("word/document\\d*\\.xml")) }
            ?: entries.keys.firstOrNull { k ->
                val l = k.lowercase()
                l.startsWith("word/") && l.endsWith(".xml") && !l.contains("_rels") &&
                    (decodeXmlBytes(entries[k] ?: ByteArray(0)).contains("<w:body", ignoreCase = true))
            }

        if (mainDocPath == null) {
            val afChunkBlocks = extractAfChunkBlocks(entries)
            return if (afChunkBlocks.isNotEmpty()) afChunkBlocks else listOf(RichBlock(text = ""))
        }

        val xml = findTextEntry(entries, mainDocPath) ?: return listOf(RichBlock(text = ""))
        val docDir = mainDocPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val docFileName = mainDocPath.substringAfterLast('/')
        val relsPath = "${docDir}_rels/$docFileName.rels"
        val relMap = parseRelationships(findTextEntry(entries, relsPath))

        // Extract embedded images to local cache if mediaOutputDir provided
        val extractedMediaByRelId = mutableMapOf<String, String>()
        if (mediaOutputDir != null) {
            mediaOutputDir.mkdirs()
            relMap.forEach { (rId, target) ->
                val resolved = resolveZipTarget(docDir, target)
                val fallbackMedia = "word/media/${target.substringAfterLast('/')}"
                val actualKey = findEntryKey(entries, resolved) ?: findEntryKey(entries, fallbackMedia)
                val bytes = actualKey?.let { entries[it] }
                val pathForExt = actualKey ?: resolved
                if (bytes != null && isImagePath(pathForExt) && bytes.size in 64..18_000_000) {
                    val ext = pathForExt.substringAfterLast('.', "png").lowercase()
                    val outFile = File(mediaOutputDir, "docx_${rId}_${bytes.size}.$ext")
                    runCatching {
                        if (!outFile.exists()) outFile.writeBytes(bytes)
                        extractedMediaByRelId[rId] = outFile.absolutePath
                    }
                }
            }
        }

        val blocks = mutableListOf<RichBlock>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(sanitizeXmlForPullParser(xml)))

            val pStack = ArrayDeque<DocxParagraphState>()
            var skipDepth = 0
            var inTextTag = false

            var tableDepth = 0
            val currentTableRows = mutableListOf<MutableList<String>>()
            var currentTableRow: MutableList<String>? = null
            var inTableCell = false
            val cellBuf = StringBuilder()

            fun flushParagraphState(p: DocxParagraphState) {
                val t = p.textBuf.toString()
                var emittedImageCount = 0
                p.imageRelIds.forEach { rId ->
                    val path = extractedMediaByRelId[rId]
                    if (!path.isNullOrBlank()) {
                        emittedImageCount++
                        blocks.add(
                            RichBlock(
                                kind = BlockKind.IMAGE,
                                imagePath = path,
                                imageCaption = if (t.length <= 120) t.trim() else "",
                                imageRelId = rId,
                                align = p.align
                            )
                        )
                    }
                }
                val shouldEmitText = if (emittedImageCount > 0) {
                    t.trim().length > 120
                } else {
                    t.isNotEmpty()
                }
                if (shouldEmitText) {
                    blocks.add(
                        RichBlock(
                            kind = p.kind,
                            text = t,
                            isBold = p.bold,
                            isItalic = p.italic,
                            isUnderline = p.underline,
                            isStrikethrough = p.strike,
                            align = p.align,
                            textColorHex = p.textColorHex,
                            indentLevel = p.indentLevel,
                            fontSizeDeltaSp = p.fontSizeDeltaSp
                        )
                    )
                }
            }

            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name.substringAfter(':')
                        if (skipDepth > 0) {
                            skipDepth++
                        } else if (name == "Fallback" || name == "instrText" || name == "del" || name == "delText") {
                            skipDepth = 1
                        } else {
                            when (name) {
                                "tbl" -> {
                                    tableDepth++
                                    if (tableDepth == 1) {
                                        currentTableRows.clear()
                                    }
                                }
                                "tr" -> if (tableDepth == 1) {
                                    currentTableRow = mutableListOf()
                                }
                                "tc" -> if (tableDepth == 1) {
                                    inTableCell = true
                                    cellBuf.clear()
                                }
                                "p" -> {
                                    if (!inTableCell || tableDepth == 0) {
                                        pStack.addLast(DocxParagraphState())
                                    }
                                }
                                "pStyle" -> pStack.lastOrNull()?.let { p ->
                                    val styleVal = attr(parser, "val")
                                    p.kind = when {
                                        styleVal.contains("Heading1", true) || styleVal.contains("Heading 1", true) || styleVal.equals("Title", true) -> BlockKind.H1
                                        styleVal.contains("Heading2", true) || styleVal.contains("Heading 2", true) || styleVal.equals("Subtitle", true) -> BlockKind.H2
                                        styleVal.contains("Heading3", true) || styleVal.contains("Heading 3", true) -> BlockKind.H3
                                        styleVal.contains("List", true) -> BlockKind.BULLET
                                        styleVal.contains("Quote", true) -> BlockKind.QUOTE
                                        else -> p.kind
                                    }
                                }
                                "numPr" -> pStack.lastOrNull()?.let { p ->
                                    if (p.kind == BlockKind.PARAGRAPH) p.kind = BlockKind.BULLET
                                }
                                "ind" -> pStack.lastOrNull()?.let { p ->
                                    val leftTwips = attr(parser, "left").toIntOrNull() ?: 0
                                    p.indentLevel = (leftTwips / 480).coerceIn(0, 4)
                                }
                                "jc" -> pStack.lastOrNull()?.let { p ->
                                    p.align = when (attr(parser, "val").lowercase()) {
                                        "center" -> BlockAlign.CENTER
                                        "right", "end" -> BlockAlign.END
                                        "both", "justify" -> BlockAlign.JUSTIFY
                                        else -> BlockAlign.START
                                    }
                                }
                                "color" -> pStack.lastOrNull()?.let { p ->
                                    val cVal = attr(parser, "val")
                                    if (cVal.length == 6 && cVal.all { it in "0123456789abcdefABCDEF" } && !cVal.equals("000000", true)) {
                                        p.textColorHex = "#$cVal"
                                    }
                                }
                                "sz" -> pStack.lastOrNull()?.let { p ->
                                    val halfPts = attr(parser, "val").toIntOrNull()
                                    if (halfPts != null && halfPts in 12..80) {
                                        val baseHalfPts = when (p.kind) {
                                            BlockKind.H1 -> 40
                                            BlockKind.H2 -> 32
                                            BlockKind.H3 -> 26
                                            else -> 22
                                        }
                                        p.fontSizeDeltaSp = ((halfPts - baseHalfPts) / 2).coerceIn(-4, 12)
                                    }
                                }
                                "b" -> pStack.lastOrNull()?.let { p ->
                                    val v = attr(parser, "val")
                                    if (v != "0" && v != "false") p.bold = true
                                }
                                "i" -> pStack.lastOrNull()?.let { p ->
                                    val v = attr(parser, "val")
                                    if (v != "0" && v != "false") p.italic = true
                                }
                                "u" -> pStack.lastOrNull()?.let { p ->
                                    val v = attr(parser, "val")
                                    if (v != "none" && v != "0" && v != "false") p.underline = true
                                }
                                "strike" -> pStack.lastOrNull()?.let { p ->
                                    val v = attr(parser, "val")
                                    if (v != "0" && v != "false") p.strike = true
                                }
                                "blip" -> {
                                    val rId = attr(parser, "embed").ifBlank { attr(parser, "link") }
                                    if (rId.isNotBlank()) pStack.lastOrNull()?.imageRelIds?.add(rId)
                                }
                                "imagedata" -> {
                                    val rId = attr(parser, "id")
                                    if (rId.isNotBlank()) pStack.lastOrNull()?.imageRelIds?.add(rId)
                                }
                                "t" -> inTextTag = true
                                "tab" -> {
                                    if (inTableCell) cellBuf.append(" ")
                                    else pStack.lastOrNull()?.textBuf?.append("    ")
                                }
                                "br" -> {
                                    val brType = attr(parser, "type")
                                    if (brType.equals("page", true) && tableDepth == 0 && pStack.size <= 1) {
                                        blocks.add(RichBlock(kind = BlockKind.PAGE_BREAK))
                                    } else if (inTableCell) {
                                        cellBuf.append("\n")
                                    } else {
                                        pStack.lastOrNull()?.textBuf?.append("\n")
                                    }
                                }
                                "altChunk" -> {
                                    val rId = attr(parser, "id")
                                    val target = relMap[rId]
                                    if (!target.isNullOrBlank()) {
                                        val resolved = resolveZipTarget(docDir, target)
                                        val chunkKey = findEntryKey(entries, resolved)
                                        val chunkBytes = chunkKey?.let { entries[it] }
                                        if (chunkBytes != null) {
                                            blocks.addAll(parseAltChunkBytes(chunkKey, chunkBytes))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (skipDepth == 0 && inTextTag) {
                            val txt = parser.text.orEmpty()
                            if (inTableCell) cellBuf.append(txt)
                            else pStack.lastOrNull()?.textBuf?.append(txt)
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val name = parser.name.substringAfter(':')
                        if (skipDepth > 0) {
                            skipDepth--
                        } else {
                            when (name) {
                                "t" -> inTextTag = false
                                "p" -> {
                                    if (inTableCell && tableDepth >= 1) {
                                        if (cellBuf.isNotEmpty() && !cellBuf.endsWith("\n")) {
                                            cellBuf.append("\n")
                                        }
                                    } else if (pStack.isNotEmpty()) {
                                        val finished = pStack.removeLast()
                                        flushParagraphState(finished)
                                    }
                                }
                                "tc" -> if (tableDepth == 1 && inTableCell) {
                                    inTableCell = false
                                    currentTableRow?.add(cellBuf.toString().trim())
                                }
                                "tr" -> if (tableDepth == 1 && currentTableRow != null) {
                                    currentTableRows.add(currentTableRow!!)
                                    currentTableRow = null
                                }
                                "tbl" -> if (tableDepth > 0) {
                                    if (tableDepth == 1 && currentTableRows.isNotEmpty()) {
                                        val maxC = (currentTableRows.maxOfOrNull { it.size } ?: 2).coerceAtLeast(2)
                                        val normalized = currentTableRows.map { r -> r + List((maxC - r.size).coerceAtLeast(0)) { "" } }
                                        blocks.add(RichBlock(kind = BlockKind.TABLE, tableRows = normalized))
                                    }
                                    tableDepth--
                                }
                            }
                        }
                    }
                }
                parser.next()
            }
            while (pStack.isNotEmpty()) {
                flushParagraphState(pStack.removeFirst())
            }
        }

        // Emergency fallback: if structured parsing missed text (e.g., BOM, malformed XML, text in Fallback/altChunk/headers/diagrams),
        // extract visible runs using pull parser AND pure-regex fallback so a non-empty DOCX never shows 0 chars.
        val hasContent = blocks.any {
            it.kind == BlockKind.IMAGE ||
                (it.kind == BlockKind.TABLE && it.tableRows.any { r -> r.any { c -> c.isNotBlank() } }) ||
                it.text.isNotBlank()
        }
        if (!hasContent) {
            val afChunks = extractAfChunkBlocks(entries)
            if (afChunks.isNotEmpty()) return afChunks

            val fallbackXmls = buildList {
                add(xml)
                entries.entries
                    .filter { (k, _) ->
                        val l = k.lowercase()
                        l.startsWith("word/header") || l.startsWith("word/footer") ||
                            l.startsWith("word/footnotes") || l.startsWith("word/endnotes") ||
                            l.startsWith("word/comments") || l.startsWith("word/diagrams/")
                    }
                    .sortedBy { it.key }
                    .forEach { add(decodeXmlBytes(it.value)) }
            }
            val extracted = fallbackXmls.flatMap { rawXml ->
                extractXmlParagraphRuns(rawXml).ifEmpty { extractXmlTextRegexFallback(rawXml) }
            }
            if (extracted.isNotEmpty()) {
                return extracted.map { RichBlock(text = it) }
            }
        }
        return blocks.ifEmpty { listOf(RichBlock(text = "")) }
    }

    /**
     * Round-trip preserving DOCX writer:
     * When [existingFile] is a valid third-party OOXML .docx archive, preserves original styles, themes,
     * headers, footers, footnotes, comments, numbering, fonts, docProps, original <w:sectPr> page setup,
     * and existing relationships while embedding any newly inserted images as standard OOXML <w:drawing>.
     */
    fun writeDocx(blocks: List<RichBlock>, output: OutputStream, existingFile: File? = null) {
        val originalEntries: Map<String, ByteArray> = if (existingFile != null && isZipArchive(existingFile)) {
            runCatching { existingFile.inputStream().use { unzipEntries(it) } }
                .getOrDefault(emptyMap())
                .takeIf { it.keys.any { k -> k.startsWith("word/", ignoreCase = true) } }
                .orEmpty()
        } else {
            emptyMap()
        }

        // Preserve <w:sectPr> (margins, headers/footers links, orientation) from original document.xml
        val originalDocXml = originalEntries["word/document.xml"]?.toString(Charsets.UTF_8)
        val preservedSectPr = originalDocXml?.let { xml ->
            Regex("""<w:sectPr\b[\s\S]*?</w:sectPr>""").find(xml)?.value
        } ?: "<w:sectPr/>"

        val existingRelsXml = originalEntries["word/_rels/document.xml.rels"]?.toString(Charsets.UTF_8)
        val existingRelIds = existingRelsXml?.let {
            Regex("""Id=["'](rId\d+)["']""").findAll(it).map { m -> m.groupValues[1] }.toSet()
        }.orEmpty()

        var nextRelNum = (existingRelIds.mapNotNull { it.removePrefix("rId").toIntOrNull() }.maxOrNull() ?: 10) + 1
        val newMediaEntries = LinkedHashMap<String, ByteArray>()
        val addedRelTags = mutableListOf<String>()
        val neededImageExts = mutableSetOf<String>()
        var drawingIdCounter = 100

        val bodyXml = buildString {
            for (b in blocks) {
                when (b.kind) {
                    BlockKind.PAGE_BREAK -> {
                        append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                    }
                    BlockKind.IMAGE -> {
                        val imgFile = File(b.imagePath)
                        if (imgFile.exists() && imgFile.length() in 64..18_000_000L) {
                            val ext = imgFile.extension.lowercase().ifBlank { "png" }.let {
                                if (it in setOf("png", "jpg", "jpeg", "webp", "gif")) it else "png"
                            }
                            neededImageExts.add(ext)
                            val rId = "rId${nextRelNum++}"
                            val mediaName = "media/foliodesk_img_${drawingIdCounter}.$ext"
                            newMediaEntries["word/$mediaName"] = imgFile.readBytes()
                            addedRelTags.add(
                                "<Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"$mediaName\"/>"
                            )
                            val docPrId = drawingIdCounter++
                            val cx = 5200000L // ~14.4 cm width in EMU
                            val cy = 3400000L // ~9.4 cm height in EMU
                            val jc = when (b.align) {
                                BlockAlign.END -> "right"
                                BlockAlign.START -> "left"
                                else -> "center"
                            }
                            append(
                                """<w:p><w:pPr><w:jc w:val="$jc"/></w:pPr><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0"><wp:extent cx="$cx" cy="$cy"/><wp:docPr id="$docPrId" name="Image $docPrId"/><a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:nvPicPr><pic:cNvPr id="$docPrId" name="img_$docPrId.$ext"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed="$rId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""
                            )
                            if (b.imageCaption.isNotBlank()) {
                                append("<w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr><w:r><w:rPr><w:i/><w:sz w:val=\"18\"/></w:rPr><w:t xml:space=\"preserve\">${escapeXml(b.imageCaption)}</w:t></w:r></w:p>")
                            }
                        }
                    }
                    BlockKind.TABLE -> {
                        val rows = b.tableRows.ifEmpty { listOf(listOf("", ""), listOf("", "")) }
                        append("<w:tbl><w:tblPr><w:tblBorders><w:top w:val=\"single\" w:sz=\"4\" w:color=\"B0A89B\"/><w:left w:val=\"single\" w:sz=\"4\" w:color=\"B0A89B\"/><w:bottom w:val=\"single\" w:sz=\"4\" w:color=\"B0A89B\"/><w:right w:val=\"single\" w:sz=\"4\" w:color=\"B0A89B\"/><w:insideH w:val=\"single\" w:sz=\"4\" w:color=\"B0A89B\"/><w:insideV w:val=\"single\" w:sz=\"4\" w:color=\"B0A89B\"/></w:tblBorders></w:tblPr>")
                        rows.forEachIndexed { rIdx, row ->
                            append("<w:tr>")
                            row.forEach { cell ->
                                append("<w:tc><w:p><w:r>")
                                if (rIdx == 0) append("<w:rPr><w:b/></w:rPr>")
                                append("<w:t xml:space=\"preserve\">${escapeXml(cell)}</w:t></w:r></w:p></w:tc>")
                            }
                            append("</w:tr>")
                        }
                        append("</w:tbl>")
                    }
                    else -> {
                        append("<w:p><w:pPr>")
                        when (b.kind) {
                            BlockKind.H1 -> append("<w:pStyle w:val=\"Heading1\"/>")
                            BlockKind.H2 -> append("<w:pStyle w:val=\"Heading2\"/>")
                            BlockKind.H3 -> append("<w:pStyle w:val=\"Heading3\"/>")
                            BlockKind.QUOTE -> append("<w:pStyle w:val=\"Quote\"/>")
                            else -> Unit
                        }
                        if (b.indentLevel > 0) {
                            append("<w:ind w:left=\"${b.indentLevel * 480}\"/>")
                        }
                        val jc = when (b.align) {
                            BlockAlign.CENTER -> "center"
                            BlockAlign.END -> "right"
                            BlockAlign.JUSTIFY -> "both"
                            BlockAlign.START -> "left"
                        }
                        append("<w:jc w:val=\"$jc\"/></w:pPr>")
                        val prefix = when (b.kind) {
                            BlockKind.BULLET -> "• "
                            BlockKind.CHECKLIST -> if (b.checked) "☑ " else "☐ "
                            else -> ""
                        }
                        append("<w:r><w:rPr>")
                        if (b.isBold || b.kind in setOf(BlockKind.H1, BlockKind.H2, BlockKind.H3)) append("<w:b/>")
                        if (b.isItalic || b.kind == BlockKind.QUOTE) append("<w:i/>")
                        if (b.isUnderline) append("<w:u w:val=\"single\"/>")
                        if (b.isStrikethrough) append("<w:strike/>")
                        if (b.textColorHex.isNotBlank()) {
                            append("<w:color w:val=\"${b.textColorHex.removePrefix("#")}\"/>")
                        }
                        val baseSz = when (b.kind) {
                            BlockKind.H1 -> 40
                            BlockKind.H2 -> 32
                            BlockKind.H3 -> 26
                            else -> 22
                        }
                        append("<w:sz w:val=\"${(baseSz + b.fontSizeDeltaSp * 2).coerceIn(14, 72)}\"/>")
                        append("</w:rPr><w:t xml:space=\"preserve\">${escapeXml(prefix + b.text)}</w:t></w:r></w:p>")
                    }
                }
            }
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
<w:body>$bodyXml$preservedSectPr</w:body>
</w:document>"""

        val mergedDocRels = mergeRelationshipsXml(existingRelsXml, addedRelTags)
        val mergedContentTypes = ensureContentTypesForImages(
            originalEntries["[Content_Types].xml"]?.toString(Charsets.UTF_8) ?: """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""",
            neededImageExts
        )

        val rootRels = originalEntries["_rels/.rels"]?.toString(Charsets.UTF_8) ?: """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val replacedKeys = setOf("[Content_Types].xml", "_rels/.rels", "word/document.xml", "word/_rels/document.xml.rels") + newMediaEntries.keys

        ZipOutputStream(output).use { zos ->
            putZipText(zos, "[Content_Types].xml", mergedContentTypes)
            putZipText(zos, "_rels/.rels", rootRels)
            putZipText(zos, "word/document.xml", documentXml)
            if (mergedDocRels != null) {
                putZipText(zos, "word/_rels/document.xml.rels", mergedDocRels)
            }
            newMediaEntries.forEach { (k, bytes) -> putZipBytes(zos, k, bytes) }
            // Copy every untouched original entry (styles, headers, footers, themes, fonts, comments, docProps, existing media)
            originalEntries.forEach { (k, bytes) ->
                if (k !in replacedKeys) {
                    putZipBytes(zos, k, bytes)
                }
            }
        }
    }

    fun readOdt(input: InputStream): List<RichBlock> {
        val entries = unzipEntries(input)
        val xml = entries["content.xml"]?.toString(Charsets.UTF_8) ?: return listOf(RichBlock(text = ""))
        val blocks = mutableListOf<RichBlock>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG) {
                    val tag = parser.name.substringAfter(':')
                    if (tag == "h" || tag == "p") {
                        val text = readInnerText(parser, parser.name)
                        if (text.isNotBlank()) {
                            blocks.add(RichBlock(kind = if (tag == "h") BlockKind.H1 else BlockKind.PARAGRAPH, text = text))
                        }
                    }
                }
                parser.next()
            }
        }
        return blocks.ifEmpty { listOf(RichBlock(text = "")) }
    }

    fun writeOdt(blocks: List<RichBlock>, output: OutputStream) {
        val body = blocks.joinToString("\n") { b ->
            val tag = if (b.kind in setOf(BlockKind.H1, BlockKind.H2, BlockKind.H3)) "text:h" else "text:p"
            "<$tag>${escapeXml(b.text.ifBlank { b.imageCaption })}</$tag>"
        }
        val contentXml = """<?xml version="1.0" encoding="UTF-8"?>
<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" office:version="1.2">
<office:body><office:text>$body</office:text></office:body></office:document-content>"""
        ZipOutputStream(output).use { zos ->
            putZipText(zos, "mimetype", "application/vnd.oasis.opendocument.text")
            putZipText(zos, "content.xml", contentXml)
        }
    }

    fun readRtf(raw: String): List<RichBlock> {
        val cleaned = raw
            .replace(Regex("""\\par\b"""), "\n")
            .replace(Regex("""\\line\b"""), "\n")
            .replace(Regex("""\\tab\b"""), "    ")
            .replace(Regex("""\\'([0-9a-fA-F]{2})""")) {
                it.groupValues[1].toInt(16).toChar().toString()
            }
            .replace(Regex("""\\[a-zA-Z]+-?\d* ?"""), "")
            .replace("{", "")
            .replace("}", "")
            .trim()
        return cleaned.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            .map { RichBlock(text = it) }
            .ifEmpty { listOf(RichBlock(text = "")) }
    }

    fun writeRtf(blocks: List<RichBlock>): String = buildString {
        append("{\\rtf1\\ansi\\deff0\n")
        for (b in blocks) {
            if (b.isBold || b.kind in setOf(BlockKind.H1, BlockKind.H2)) append("\\b ")
            if (b.isItalic) append("\\i ")
            for (ch in b.text.ifBlank { b.imageCaption }) {
                if (ch.code > 127) append("\\u${ch.code}?")
                else if (ch == '\\' || ch == '{' || ch == '}') append("\\$ch")
                else append(ch)
            }
            if (b.isItalic) append("\\i0 ")
            if (b.isBold || b.kind in setOf(BlockKind.H1, BlockKind.H2)) append("\\b0 ")
            append("\\par\n")
        }
        append("}")
    }

    fun blocksToPlainText(blocks: List<RichBlock>): String = blocks.joinToString("\n\n") { b ->
        when (b.kind) {
            BlockKind.BULLET -> "• ${b.text}"
            BlockKind.CHECKLIST -> "${if (b.checked) "[x]" else "[ ]"} ${b.text}"
            BlockKind.TABLE -> b.tableRows.joinToString("\n") { r -> r.joinToString(" | ") }
            BlockKind.PAGE_BREAK -> "---"
            BlockKind.IMAGE -> if (b.imageCaption.isNotBlank()) "[Image: ${b.imageCaption}]" else "[Image]"
            else -> b.text
        }
    }

    fun blocksToMarkdown(blocks: List<RichBlock>): String = blocks.joinToString("\n\n") { b ->
        var body = b.text
        if (b.isBold) body = "**$body**"
        if (b.isItalic) body = "*$body*"
        if (b.isStrikethrough) body = "~~$body~~"
        when (b.kind) {
            BlockKind.H1 -> "# $body"
            BlockKind.H2 -> "## $body"
            BlockKind.H3 -> "### $body"
            BlockKind.BULLET -> "- $body"
            BlockKind.NUMBERED -> "1. $body"
            BlockKind.CHECKLIST -> "- [${if (b.checked) "x" else " "}] $body"
            BlockKind.QUOTE -> "> $body"
            BlockKind.CODE -> "```\n${b.text}\n```"
            BlockKind.TABLE -> {
                val rows = b.tableRows
                if (rows.isEmpty()) ""
                else buildString {
                    append("| ").append(rows.first().joinToString(" | ")).append(" |\n")
                    append("| ").append(rows.first().joinToString(" | ") { "---" }).append(" |")
                    rows.drop(1).forEach { r ->
                        append("\n| ").append(r.joinToString(" | ")).append(" |")
                    }
                }
            }
            BlockKind.PAGE_BREAK -> "---"
            BlockKind.IMAGE -> "![${b.imageCaption.ifBlank { "Image" }}](${b.imagePath})"
            BlockKind.PARAGRAPH -> body
        }
    }

    // ===================== SPREADSHEETS (.xlsx / .csv) =====================

    fun readCsv(raw: String, delimiter: Char = ','): WorkbookData {
        val actualDelim = if (!raw.contains(',') && raw.contains(';')) ';'
        else if (!raw.contains(',') && raw.contains('\t')) '\t'
        else delimiter

        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            when {
                inQuotes -> {
                    if (ch == '"' && i + 1 < raw.length && raw[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else if (ch == '"') {
                        inQuotes = false
                    } else {
                        cell.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == actualDelim -> {
                    currentRow.add(cell.toString())
                    cell.clear()
                }
                ch == '\n' -> {
                    currentRow.add(cell.toString())
                    cell.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                ch == '\r' -> Unit
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            rows.add(currentRow.toList())
        }
        val maxCols = (rows.maxOfOrNull { it.size } ?: 4).coerceAtLeast(4)
        val normalized = rows.map { r -> r + List((maxCols - r.size).coerceAtLeast(0)) { "" } }
            .ifEmpty { List(6) { List(4) { "" } } }
        return WorkbookData(listOf(SheetData("Sheet1", normalized)))
    }

    fun writeCsv(sheet: SheetData): String = sheet.rows.joinToString("\n") { row ->
        row.joinToString(",") { cell ->
            if (cell.contains(',') || cell.contains('"') || cell.contains('\n')) {
                "\"${cell.replace("\"", "\"\"")}\""
            } else cell
        }
    }

    fun readXlsx(input: InputStream): WorkbookData {
        val entries = unzipEntries(input)
        val wbRels = parseRelationshipsFull(findTextEntry(entries, "xl/_rels/workbook.xml.rels"))

        val sharedStringsPath = wbRels.firstOrNull {
            !it.isExternal && it.type.contains("sharedStrings", ignoreCase = true)
        }?.let { resolveZipTarget("xl/", it.target) } ?: "xl/sharedStrings.xml"
        val sharedStrings = parseSharedStrings(findTextEntry(entries, sharedStringsPath))

        val stylesPath = wbRels.firstOrNull {
            !it.isExternal && it.type.contains("styles", ignoreCase = true)
        }?.let { resolveZipTarget("xl/", it.target) } ?: "xl/styles.xml"
        val (parsedStyles, dateStyleFlags) = parseXlsxStylesWithDates(findTextEntry(entries, stylesPath))

        val workbookXml = findTextEntry(entries, "xl/workbook.xml")
        val sheetDefs = parseWorkbookSheets(workbookXml)
        val namedRanges = parseWorkbookDefinedNames(workbookXml)
        val relById = wbRels.filter { !it.isExternal }.associateBy { it.id }

        val resolvedSheets = mutableListOf<Pair<String, String>>() // (sheetName, zipPath)
        if (sheetDefs.isNotEmpty()) {
            sheetDefs.forEachIndexed { idx, (name, relId) ->
                val relTarget = relId?.let { relById[it]?.target }
                val candidate = if (!relTarget.isNullOrBlank()) {
                    resolveZipTarget("xl/", relTarget)
                } else {
                    "xl/worksheets/sheet${idx + 1}.xml"
                }
                val matchedKey = findEntryKey(entries, candidate)
                if (matchedKey != null) {
                    resolvedSheets.add(name.ifBlank { "Sheet${idx + 1}" } to matchedKey)
                }
            }
        }

        if (resolvedSheets.isEmpty()) {
            val fallbackKeys = entries.keys
                .filter { it.lowercase().startsWith("xl/worksheets/") && it.lowercase().endsWith(".xml") }
                .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: Int.MAX_VALUE }
            val names = sheetDefs.map { it.first }
            fallbackKeys.forEachIndexed { idx, path ->
                resolvedSheets.add(names.getOrElse(idx) { "Sheet${idx + 1}" } to path)
            }
        }

        val parsedSheets = resolvedSheets.map { (name, path) ->
            val xml = entries[path]?.toString(Charsets.UTF_8) ?: ""
            val pivots = parseXlsxPivotTablesForSheet(path, entries)
            parseXlsxSheetFull(name, xml, sharedStrings, parsedStyles, dateStyleFlags, pivots)
        }
        val intermediateWb = WorkbookData(
            sheets = parsedSheets.ifEmpty { listOf(SheetData("Sheet1", List(6) { List(4) { "" } })) },
            namedRanges = namedRanges
        )
        // Materialize empty native PivotTable target cells from source sheet when XLSX left sheet grid blank
        val finalSheets = intermediateWb.sheets.map { sheet ->
            if (sheet.pivotTables.isEmpty()) sheet
            else materializeEmptyPivotRegions(sheet, intermediateWb)
        }
        return intermediateWb.copy(sheets = finalSheets)
    }

    fun readOds(input: InputStream): WorkbookData {
        val entries = unzipEntries(input)
        val xml = findTextEntry(entries, "content.xml")
            ?: return WorkbookData(listOf(SheetData("Sheet1", List(6) { List(4) { "" } })))

        val sheets = mutableListOf<SheetData>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))

            var currentTableName = "Sheet1"
            val tableRows = mutableListOf<List<String>>()
            var currentRowCells = mutableListOf<String>()
            var rowRepeat = 1
            var inTable = false
            var inRow = false
            var inCell = false
            var inTextP = false
            var colRepeat = 1
            var cellFormula = ""
            var cellValueAttr = ""
            var cellValueType = ""
            val cellTextBuf = StringBuilder()

            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when (tag) {
                            "table" -> {
                                inTable = true
                                currentTableName = attr(parser, "name").ifBlank { "Sheet${sheets.size + 1}" }
                                tableRows.clear()
                            }
                            "table-row" -> if (inTable) {
                                inRow = true
                                currentRowCells = mutableListOf()
                                rowRepeat = (attr(parser, "number-rows-repeated").toIntOrNull() ?: 1).coerceIn(1, 200)
                            }
                            "table-cell", "covered-table-cell" -> if (inRow) {
                                inCell = true
                                colRepeat = (attr(parser, "number-columns-repeated").toIntOrNull() ?: 1).coerceIn(1, 64)
                                cellFormula = attr(parser, "formula")
                                cellValueType = attr(parser, "value-type")
                                cellValueAttr = when (cellValueType.lowercase()) {
                                    "boolean" -> attr(parser, "boolean-value").uppercase()
                                    "date" -> attr(parser, "date-value")
                                    else -> attr(parser, "value")
                                }
                                cellTextBuf.clear()
                            }
                            "p", "span" -> if (inCell) {
                                if (tag == "p" && cellTextBuf.isNotEmpty()) cellTextBuf.append("\n")
                                inTextP = true
                            }
                            "s" -> if (inCell && inTextP) cellTextBuf.append(" ")
                            "tab" -> if (inCell && inTextP) cellTextBuf.append("\t")
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inCell && inTextP) cellTextBuf.append(parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name.substringAfter(':')) {
                            "p" -> inTextP = false
                            "table-cell", "covered-table-cell" -> if (inCell) {
                                inCell = false
                                inTextP = false
                                val displayText = cellTextBuf.toString().trim().ifBlank { cellValueAttr }
                                val convertedFormula = convertOpenFormula(cellFormula)
                                val finalVal = when {
                                    convertedFormula != null && ExcelProEngine.canEvaluateFormula(convertedFormula) -> convertedFormula
                                    displayText.isNotEmpty() -> displayText
                                    else -> ""
                                }
                                // Skip massive trailing empty cell repeats unless non-empty
                                val effectiveRepeat = if (finalVal.isEmpty() && colRepeat > 8) 1 else colRepeat
                                repeat(effectiveRepeat) {
                                    if (currentRowCells.size < 64) currentRowCells.add(finalVal)
                                }
                            }
                            "table-row" -> if (inRow) {
                                inRow = false
                                val trimmedRow = trimTrailingEmptyCells(currentRowCells)
                                val hasAnyData = trimmedRow.any { it.isNotEmpty() }
                                val effectiveRowRepeat = if (!hasAnyData && rowRepeat > 4) 0 else rowRepeat
                                repeat(effectiveRowRepeat) {
                                    if (tableRows.size < 2500) tableRows.add(trimmedRow)
                                }
                            }
                            "table" -> if (inTable) {
                                inTable = false
                                val nonEmptyRows = trimTrailingEmptyRows(tableRows)
                                val maxC = (nonEmptyRows.maxOfOrNull { it.size } ?: 4).coerceIn(4, 64)
                                val padded = nonEmptyRows.map { r -> r + List((maxC - r.size).coerceAtLeast(0)) { "" } }
                                    .let { if (it.size < 6) it + List(6 - it.size) { List(maxC) { "" } } else it }
                                sheets.add(SheetData(currentTableName, padded))
                            }
                        }
                    }
                }
                parser.next()
            }
        }
        return WorkbookData(sheets.ifEmpty { listOf(SheetData("Sheet1", List(6) { List(4) { "" } })) })
    }

    fun writeOds(workbook: WorkbookData, output: OutputStream) {
        val sheets = workbook.sheets.ifEmpty { listOf(SheetData("Sheet1", List(4) { List(4) { "" } })) }
        val tablesXml = buildString {
            sheets.forEach { sheet ->
                append("<table:table table:name=\"${escapeXml(sheet.name)}\">")
                sheet.rows.forEach { row ->
                    append("<table:table-row>")
                    row.forEach { rawVal ->
                        val trimmed = rawVal.trim()
                        when {
                            trimmed.startsWith("=") -> {
                                val evaluated = evaluateCell(trimmed, sheet, workbook)
                                val num = evaluated.toDoubleOrNull()
                                if (num != null) {
                                    append("<table:table-cell office:value-type=\"float\" office:value=\"$evaluated\" table:formula=\"of:${escapeXml(trimmed)}\"><text:p>${escapeXml(evaluated)}</text:p></table:table-cell>")
                                } else {
                                    append("<table:table-cell office:value-type=\"string\" table:formula=\"of:${escapeXml(trimmed)}\"><text:p>${escapeXml(evaluated)}</text:p></table:table-cell>")
                                }
                            }
                            trimmed.toDoubleOrNull() != null -> {
                                append("<table:table-cell office:value-type=\"float\" office:value=\"$trimmed\"><text:p>${escapeXml(trimmed)}</text:p></table:table-cell>")
                            }
                            else -> {
                                append("<table:table-cell office:value-type=\"string\"><text:p>${escapeXml(rawVal)}</text:p></table:table-cell>")
                            }
                        }
                    }
                    append("</table:table-row>")
                }
                append("</table:table>")
            }
        }
        val contentXml = """<?xml version="1.0" encoding="UTF-8"?>
<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" office:version="1.2">
<office:body><office:spreadsheet>$tablesXml</office:spreadsheet></office:body>
</office:document-content>"""
        val manifestXml = """<?xml version="1.0" encoding="UTF-8"?>
<manifest:manifest xmlns:manifest="urn:oasis:names:tc:opendocument:xmlns:manifest:1.0" manifest:version="1.2">
<manifest:file-entry manifest:full-path="/" manifest:media-type="application/vnd.oasis.opendocument.spreadsheet"/>
<manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/>
</manifest:manifest>"""
        ZipOutputStream(output).use { zos ->
            val mimeEntry = ZipEntry("mimetype").apply { method = ZipEntry.STORED }
            val mimeBytes = "application/vnd.oasis.opendocument.spreadsheet".toByteArray(Charsets.US_ASCII)
            mimeEntry.size = mimeBytes.size.toLong()
            mimeEntry.compressedSize = mimeBytes.size.toLong()
            val crc = java.util.zip.CRC32().apply { update(mimeBytes) }
            mimeEntry.crc = crc.value
            zos.putNextEntry(mimeEntry)
            zos.write(mimeBytes)
            zos.closeEntry()
            putZipText(zos, "content.xml", contentXml)
            putZipText(zos, "META-INF/manifest.xml", manifestXml)
        }
    }

    /**
     * Round-trip preserving XLSX writer:
     * Preserves untouched OOXML parts from [existingFile] (themes, charts, drawings, pivotCaches,
     * docProps) while serializing formulas, cached values, cell styling (bold, italic, fills, alignments,
     * number formats in xl/styles.xml), frozen panes, and merged cells.
     */
    fun writeXlsx(workbook: WorkbookData, output: OutputStream, existingFile: File? = null) {
        val originalEntries: Map<String, ByteArray> = if (existingFile != null && isZipArchive(existingFile)) {
            runCatching { existingFile.inputStream().use { unzipEntries(it) } }
                .getOrDefault(emptyMap())
                .takeIf { it.keys.any { k -> k.startsWith("xl/", ignoreCase = true) } }
                .orEmpty()
        } else {
            emptyMap()
        }

        val sheets = workbook.sheets.ifEmpty { listOf(SheetData("Sheet1", List(4) { List(4) { "" } })) }

        // Build deduplicated xl/styles.xml for all CellStyle instances across all sheets
        val styleList = mutableListOf(CellStyle()) // index 0 = default
        val styleToIndex = mutableMapOf(CellStyle() to 0)
        sheets.forEach { sh ->
            sh.cellStyles.values.forEach { st ->
                if (st !in styleToIndex) {
                    styleToIndex[st] = styleList.size
                    styleList.add(st)
                }
            }
        }
        val stylesXml = buildXlsxStylesXml(styleList)

        val generatedFiles = LinkedHashMap<String, String>()
        val sheetOverrides = sheets.indices.joinToString("\n") { i ->
            "<Override PartName=\"/xl/worksheets/sheet${i + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
        }

        val baseContentTypes = originalEntries["[Content_Types].xml"]?.toString(Charsets.UTF_8)
        val contentTypes = if (baseContentTypes != null) {
            var ct = baseContentTypes
                .replace(Regex("""<Override[^>]*PartName="/xl/worksheets/sheet\d+\.xml"[^>]*/?>"""), "")
                .replace(Regex("""<Override[^>]*PartName="/xl/calcChain\.xml"[^>]*/?>"""), "")
            if ("/xl/styles.xml" !in ct) {
                ct = ct.replace("</Types>", "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>\n</Types>")
            }
            ct.replace("</Types>", "$sheetOverrides\n</Types>")
        } else {
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
$sheetOverrides
</Types>"""
        }

        val rootRels = originalEntries["_rels/.rels"]?.toString(Charsets.UTF_8) ?: """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val sheetDefs = sheets.mapIndexed { i, s ->
            "<sheet name=\"${escapeXml(s.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>"
        }.joinToString("")
        val definedNamesXml = if (workbook.namedRanges.isNotEmpty()) {
            val items = workbook.namedRanges.entries.joinToString("") { (k, v) ->
                "<definedName name=\"${escapeXml(k)}\">${escapeXml(v.removePrefix("="))}</definedName>"
            }
            "<definedNames>$items</definedNames>"
        } else ""
        val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets>$sheetDefs</sheets>$definedNamesXml</workbook>"""

        val stylesRelId = "rId${sheets.size + 1}"
        val wbRels = buildString {
            sheets.indices.forEach { i ->
                append("<Relationship Id=\"rId${i + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${i + 1}.xml\"/>")
            }
            append("<Relationship Id=\"$stylesRelId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
        }
        val wbRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$wbRels</Relationships>"""

        generatedFiles["[Content_Types].xml"] = contentTypes
        generatedFiles["_rels/.rels"] = rootRels
        generatedFiles["xl/workbook.xml"] = workbookXml
        generatedFiles["xl/_rels/workbook.xml.rels"] = wbRelsXml
        generatedFiles["xl/styles.xml"] = stylesXml

        sheets.forEachIndexed { idx, sheet ->
            val sheetViewsXml = if (sheet.freezeHeaderRow || sheet.freezeFirstCol) {
                val xSplit = if (sheet.freezeFirstCol) " xSplit=\"1\"" else ""
                val ySplit = if (sheet.freezeHeaderRow) " ySplit=\"1\"" else ""
                val topLeft = "${if (sheet.freezeFirstCol) "B" else "A"}${if (sheet.freezeHeaderRow) "2" else "1"}"
                "<sheetViews><sheetView workbookViewId=\"0\"><pane$xSplit$ySplit topLeftCell=\"$topLeft\" state=\"frozen\"/></sheetView></sheetViews>"
            } else ""

            val colsXml = if (sheet.colWidthsPx.isNotEmpty()) {
                val colTags = sheet.colWidthsPx.entries.sortedBy { it.key }.joinToString("") { (cIdx, px) ->
                    val excelWidth = ((px - 12).coerceAtLeast(36) / 7.5).coerceIn(5.0, 48.0)
                    "<col min=\"${cIdx + 1}\" max=\"${cIdx + 1}\" width=\"${String.format(java.util.Locale.US, "%.2f", excelWidth)}\" customWidth=\"1\"/>"
                }
                "<cols>$colTags</cols>"
            } else ""

            val rowsXml = buildString {
                sheet.rows.forEachIndexed { rIdx, row ->
                    append("<row r=\"${rIdx + 1}\">")
                    row.forEachIndexed { cIdx, rawVal ->
                        val ref = "${colIndexToName(cIdx)}${rIdx + 1}"
                        val stIdx = sheet.cellStyles["$rIdx:$cIdx"]?.let { styleToIndex[it] } ?: 0
                        val sAttr = if (stIdx > 0) " s=\"$stIdx\"" else ""
                        val preservedFormula = sheet.cellFormulas["$rIdx:$cIdx"]
                        when {
                            rawVal.startsWith("=") -> {
                                val evaluated = ExcelProEngine.evaluateCell(rawVal, sheet, workbook, 0, rIdx, cIdx)
                                val numVal = evaluated.toDoubleOrNull()
                                if (numVal != null) {
                                    append("<c r=\"$ref\"$sAttr><f>${escapeXml(rawVal.drop(1))}</f><v>$evaluated</v></c>")
                                } else {
                                    append("<c r=\"$ref\"$sAttr t=\"str\"><f>${escapeXml(rawVal.drop(1))}</f><v>${escapeXml(evaluated)}</v></c>")
                                }
                            }
                            preservedFormula != null && preservedFormula.startsWith("=") -> {
                                val numVal = rawVal.toDoubleOrNull()
                                if (numVal != null) {
                                    append("<c r=\"$ref\"$sAttr><f>${escapeXml(preservedFormula.drop(1))}</f><v>$rawVal</v></c>")
                                } else {
                                    append("<c r=\"$ref\"$sAttr t=\"str\"><f>${escapeXml(preservedFormula.drop(1))}</f><v>${escapeXml(rawVal)}</v></c>")
                                }
                            }
                            rawVal.toDoubleOrNull() != null -> {
                                append("<c r=\"$ref\"$sAttr><v>$rawVal</v></c>")
                            }
                            rawVal.isNotEmpty() || stIdx > 0 -> {
                                append("<c r=\"$ref\"$sAttr t=\"inlineStr\"><is><t>${escapeXml(rawVal)}</t></is></c>")
                            }
                        }
                    }
                    append("</row>")
                }
            }

            val mergeXml = if (sheet.mergedCells.isNotEmpty()) {
                val merges = sheet.mergedCells.joinToString("") { "<mergeCell ref=\"${escapeXml(it)}\"/>" }
                "<mergeCells count=\"${sheet.mergedCells.size}\">$merges</mergeCells>"
            } else ""

            generatedFiles["xl/worksheets/sheet${idx + 1}.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">$sheetViewsXml$colsXml<sheetData>$rowsXml</sheetData>$mergeXml</worksheet>"""
        }

        ZipOutputStream(output).use { zos ->
            generatedFiles.forEach { (k, v) -> putZipText(zos, k, v) }
            // Preserve untouched auxiliary OOXML entries (themes, charts, drawings, pivotCaches, docProps)
            originalEntries.forEach { (k, bytes) ->
                val isObsoleteSheet = k.matches(Regex("xl/worksheets/sheet\\d+\\.xml"))
                val isCalcChain = k == "xl/calcChain.xml" || k == "xl/sharedStrings.xml"
                if (k !in generatedFiles && !isObsoleteSheet && !isCalcChain) {
                    putZipBytes(zos, k, bytes)
                }
            }
        }
    }

    fun evaluateCell(
        rawValue: String,
        sheet: SheetData,
        workbook: WorkbookData? = null,
        depth: Int = 0
    ): String = ExcelProEngine.evaluateCell(rawValue, sheet, workbook, depth)

    fun colIndexToName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        do {
            sb.insert(0, ('A' + (n % 26)))
            n = n / 26 - 1
        } while (n >= 0)
        return sb.toString()
    }

    fun colNameToIndex(name: String): Int {
        var result = 0
        for (ch in name.uppercase()) {
            if (ch in 'A'..'Z') result = result * 26 + (ch - 'A' + 1)
        }
        return (result - 1).coerceAtLeast(0)
    }

    // ===================== PRESENTATIONS (.pptx) =====================

    fun readPptxFile(file: File, mediaOutputDir: File? = null): SlideDeckData {
        if (!file.exists() || file.length() == 0L) return SlideDeckData(listOf(SlideItem(title = "Slide 1", body = "")))
        if (LegacyAndArchiveFormatEngine.isOle2Binary(file)) {
            return LegacyAndArchiveFormatEngine.readLegacyPpt(file, mediaOutputDir)
        }
        if (isZipArchive(file)) {
            val entries = unzipFileEntries(file)
            if (entries.isNotEmpty()) {
                return PptxVisualEngine.readPptxFromEntries(entries, mediaOutputDir)
            }
        }
        return file.inputStream().use { readPptx(it, mediaOutputDir) }
    }

    fun readPptx(input: InputStream, mediaOutputDir: File? = null): SlideDeckData {
        val entries = unzipEntries(input)
        return PptxVisualEngine.readPptxFromEntries(entries, mediaOutputDir)
    }

    /**
     * Round-trip preserving PPTX writer:
     * Preserves untouched parts from [existingFile] (themes, slideMasters, slideLayouts, docProps)
     * and writes real DrawingML <p:pic> embedded images + speaker notes for every slide.
     */
    fun writePptx(deck: SlideDeckData, output: OutputStream, existingFile: File? = null) {
        val originalEntries: Map<String, ByteArray> = if (existingFile != null && isZipArchive(existingFile)) {
            runCatching { existingFile.inputStream().use { unzipEntries(it) } }
                .getOrDefault(emptyMap())
                .takeIf { it.keys.any { k -> k.startsWith("ppt/", ignoreCase = true) } }
                .orEmpty()
        } else {
            emptyMap()
        }

        val slides = deck.slides.ifEmpty { listOf(SlideItem(title = "Slide 1", body = "")) }
        val neededImageExts = mutableSetOf<String>()
        val generatedTextEntries = LinkedHashMap<String, String>()
        val generatedMediaEntries = LinkedHashMap<String, ByteArray>()

        val slideOverrides = slides.indices.joinToString("\n") { i ->
            "<Override PartName=\"/ppt/slides/slide${i + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
        }

        val sldIds = slides.indices.joinToString("") { i -> "<p:sldId id=\"${256 + i}\" r:id=\"rId${i + 1}\"/>" }
        generatedTextEntries["ppt/presentation.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<p:sldIdLst>$sldIds</p:sldIdLst></p:presentation>"""

        val presRels = slides.indices.joinToString("") { i ->
            "<Relationship Id=\"rId${i + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide${i + 1}.xml\"/>"
        }
        generatedTextEntries["ppt/_rels/presentation.xml.rels"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$presRels</Relationships>"""

        slides.forEachIndexed { idx, slide ->
            val slideNum = idx + 1
            val combinedBody = buildString {
                if (slide.layout == SlideLayout.BIG_STAT && (slide.statValue.isNotBlank() || slide.statLabel.isNotBlank())) {
                    append(slide.statValue).append(" — ").append(slide.statLabel).append("\n")
                }
                append(slide.body)
                if (slide.layout == SlideLayout.TWO_COLUMN && slide.rightColumnBody.isNotBlank()) {
                    append("\n\n").append(slide.rightColumnBody)
                }
            }
            val bodyParas = combinedBody.lines().joinToString("") { line ->
                "<a:p><a:r><a:t>${escapeXml(line)}</a:t></a:r></a:p>"
            }

            val slideRelTags = mutableListOf<String>()
            var picXml = ""
            if (slide.imagePath.isNotBlank()) {
                val imgFile = File(slide.imagePath)
                if (imgFile.exists() && imgFile.length() in 64..18_000_000L) {
                    val ext = imgFile.extension.lowercase().ifBlank { "png" }.let {
                        if (it in setOf("png", "jpg", "jpeg", "webp", "gif")) it else "png"
                    }
                    neededImageExts.add(ext)
                    val mediaFileName = "foliodesk_slide_${slideNum}.$ext"
                    generatedMediaEntries["ppt/media/$mediaFileName"] = imgFile.readBytes()
                    slideRelTags.add(
                        "<Relationship Id=\"rIdImg1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/$mediaFileName\"/>"
                    )
                    picXml = """<p:pic><p:nvPicPr><p:cNvPr id="${10 + slideNum}" name="SlideImage$slideNum"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed="rIdImg1"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x="4800000" y="1400000"/><a:ext x="3800000" y="2800000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr></p:pic>"""
                }
            }

            generatedTextEntries["ppt/slides/slide$slideNum.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<p:cSld><p:spTree>
<p:sp><p:txBody><a:bodyPr/><a:p><a:r><a:t>${escapeXml(slide.title)}</a:t></a:r></a:p></p:txBody></p:sp>
<p:sp><p:txBody><a:bodyPr/>$bodyParas</p:txBody></p:sp>
$picXml
</p:spTree></p:cSld></p:sld>"""

            if (slideRelTags.isNotEmpty()) {
                generatedTextEntries["ppt/slides/_rels/slide$slideNum.xml.rels"] =
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${slideRelTags.joinToString("")}</Relationships>"""
            }

            if (slide.notes.isNotBlank()) {
                generatedTextEntries["ppt/notesSlides/notesSlide$slideNum.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:notes xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
<p:cSld><p:spTree><p:sp><p:txBody><a:bodyPr/><a:p><a:r><a:t>${escapeXml(slide.notes)}</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:notes>"""
            }
        }

        val contentTypes = ensureContentTypesForImages(
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
$slideOverrides
</Types>""",
            neededImageExts
        )
        generatedTextEntries["[Content_Types].xml"] = contentTypes
        generatedTextEntries["_rels/.rels"] = originalEntries["_rels/.rels"]?.toString(Charsets.UTF_8) ?: """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""

        ZipOutputStream(output).use { zos ->
            generatedTextEntries.forEach { (k, v) -> putZipText(zos, k, v) }
            generatedMediaEntries.forEach { (k, bytes) -> putZipBytes(zos, k, bytes) }
            originalEntries.forEach { (k, bytes) ->
                val isReplacedSlide = k.matches(Regex("ppt/slides/slide\\d+\\.xml")) ||
                    k.matches(Regex("ppt/slides/_rels/slide\\d+\\.xml\\.rels")) ||
                    k.matches(Regex("ppt/notesSlides/notesSlide\\d+\\.xml"))
                if (k !in generatedTextEntries && k !in generatedMediaEntries && !isReplacedSlide) {
                    putZipBytes(zos, k, bytes)
                }
            }
        }
    }

    // ===================== HELPERS =====================

    internal fun attr(parser: XmlPullParser, localName: String): String {
        for (i in 0 until parser.attributeCount) {
            val aName = parser.getAttributeName(i)
            if (aName == localName || aName.substringAfter(':') == localName) {
                return parser.getAttributeValue(i) ?: ""
            }
        }
        return ""
    }

    internal fun findEntryKey(entries: Map<String, ByteArray>, path: String): String? {
        val clean = path.replace('\\', '/').trimStart('/')
        if (entries.containsKey(clean)) return clean
        return entries.keys.firstOrNull { it.equals(clean, ignoreCase = true) }
    }

    internal fun findEntry(entries: Map<String, ByteArray>, path: String): ByteArray? =
        findEntryKey(entries, path)?.let { entries[it] }

    internal fun findTextEntry(entries: Map<String, ByteArray>, path: String): String? =
        findEntry(entries, path)?.let { decodeXmlBytes(it) }

    internal fun decodeTextBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        return when {
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        }
    }

    internal fun decodeXmlBytes(bytes: ByteArray): String = sanitizeXmlForPullParser(decodeTextBytes(bytes))

    internal fun sanitizeXmlForPullParser(xml: String): String {
        val clean = xml.removePrefix("\uFEFF").trimStart { it == '\uFEFF' || it.isWhitespace() || it.code < 0x20 }
        val firstLt = clean.indexOf('<')
        return if (firstLt > 0) clean.substring(firstLt) else clean
    }

    internal fun resolveZipTarget(baseDir: String, rawTarget: String): String {
        val target = rawTarget.replace('\\', '/').trim()
        val combined = if (target.startsWith("/")) {
            target.trimStart('/')
        } else {
            val prefix = if (baseDir.isEmpty() || baseDir.endsWith("/")) baseDir else "$baseDir/"
            prefix + target
        }
        val stack = ArrayDeque<String>()
        for (seg in combined.split('/')) {
            when {
                seg.isEmpty() || seg == "." -> Unit
                seg == ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(seg)
            }
        }
        return stack.joinToString("/")
    }

    private fun convertOpenFormula(raw: String): String? {
        val clean = raw.trim().removePrefix("of:").trim()
        if (!clean.startsWith("=")) return null
        // Convert [.B2:.B5] or [.B2]:[.B5] OpenFormula cell refs to Excel B2:B5
        val converted = clean
            .replace(Regex("""\[\.([A-Za-z]+\d+):\.([A-Za-z]+\d+)\]"""), "$1:$2")
            .replace(Regex("""\[\.([A-Za-z]+\d+)\]"""), "$1")
            .replace(';', ',')
        return converted
    }

    private fun trimTrailingEmptyCells(row: List<String>): List<String> {
        val lastNonEmpty = row.indexOfLast { it.isNotEmpty() }
        return if (lastNonEmpty < 0) emptyList() else row.subList(0, lastNonEmpty + 1)
    }

    private fun trimTrailingEmptyRows(rows: List<List<String>>): List<List<String>> {
        val lastNonEmpty = rows.indexOfLast { r -> r.any { it.isNotEmpty() } }
        return if (lastNonEmpty < 0) emptyList() else rows.subList(0, lastNonEmpty + 1)
    }

    internal fun extractXmlParagraphRuns(xml: String): List<String> {
        val sanitized = sanitizeXmlForPullParser(xml)
        val result = mutableListOf<String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(sanitized))
            var skipDepth = 0
            var inP = false
            var inT = false
            val buf = StringBuilder()
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (skipDepth > 0) skipDepth++
                        else if (tag == "instrText" || tag == "del" || tag == "delText") skipDepth = 1
                        else if (tag == "p") { inP = true; buf.clear() }
                        else if (tag == "t") inT = true
                        else if (tag == "br" && inP) buf.append('\n')
                    }
                    XmlPullParser.TEXT -> {
                        if (skipDepth == 0 && inT) {
                            if (inP) buf.append(parser.text.orEmpty())
                            else {
                                val t = parser.text.orEmpty().trim()
                                if (t.isNotEmpty()) result.add(t)
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (skipDepth > 0) skipDepth--
                        else if (tag == "t") inT = false
                        else if (tag == "p" && inP) {
                            inP = false
                            val s = buf.toString().trim()
                            if (s.isNotEmpty()) result.add(s)
                        }
                    }
                }
                parser.next()
            }
        }
        return if (result.isNotEmpty()) result else extractXmlTextRegexFallback(sanitized)
    }

    internal fun extractXmlTextRegexFallback(xml: String): List<String> {
        if (xml.isBlank()) return emptyList()
        val pRegex = Regex("""<(?:\w+:)?p\b[^>]*>([\s\S]*?)</(?:\w+:)?p>""", RegexOption.IGNORE_CASE)
        val tRegex = Regex("""<(?:\w+:)?t\b[^>]*>([\s\S]*?)</(?:\w+:)?t>""", RegexOption.IGNORE_CASE)
        val paragraphs = mutableListOf<String>()
        pRegex.findAll(xml).forEach { pm ->
            val pInner = pm.groupValues[1]
            val tRuns = tRegex.findAll(pInner).map { decodeXmlEntities(it.groupValues[1]) }.joinToString("")
            val cleaned = tRuns.trim()
            if (cleaned.isNotEmpty()) paragraphs.add(cleaned)
        }
        if (paragraphs.isNotEmpty()) return paragraphs
        return tRegex.findAll(xml)
            .map { decodeXmlEntities(it.groupValues[1]).trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    private fun decodeXmlEntities(raw: String): String {
        if ('&' !in raw) return raw
        return raw
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("&#x([0-9a-fA-F]+);")) {
                it.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: it.value
            }
            .replace(Regex("&#(\\d+);")) {
                it.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: it.value
            }
    }

    private fun extractAfChunkBlocks(entries: Map<String, ByteArray>): List<RichBlock> {
        val out = mutableListOf<RichBlock>()
        entries.entries
            .filter { (k, _) ->
                val l = k.lowercase()
                l.contains("afchunk") || (l.startsWith("word/") && (l.endsWith(".htm") || l.endsWith(".html") || l.endsWith(".mht") || l.endsWith(".rtf")))
            }
            .sortedBy { it.key }
            .forEach { (k, bytes) ->
                out.addAll(parseAltChunkBytes(k, bytes))
            }
        return out
    }

    private fun parseAltChunkBytes(path: String, bytes: ByteArray): List<RichBlock> {
        val text = decodeTextBytes(bytes)
        val lower = path.lowercase()
        return when {
            lower.endsWith(".rtf") || text.trimStart().startsWith("{\\rtf") -> readRtf(text)
            lower.endsWith(".htm") || lower.endsWith(".html") || lower.endsWith(".mht") ||
                "<html" in text.take(1500).lowercase() || "<p" in text.take(1500).lowercase() -> parseHtmlToRichBlocks(text)
            else -> text.split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }.map { RichBlock(text = it) }
        }
    }

    internal fun parseHtmlToRichBlocks(rawHtml: String): List<RichBlock> {
        val withoutStyles = rawHtml
            .replace(Regex("""<style\b[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<head\b[^>]*>[\s\S]*?</head>""", RegexOption.IGNORE_CASE), "")
        val blocks = mutableListOf<RichBlock>()
        val blockRegex = Regex("""<(h[1-6]|p|li|div|blockquote)\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
        val tagRegex = Regex("""<[^>]+>""")
        blockRegex.findAll(withoutStyles).forEach { m ->
            val tag = m.groupValues[1].lowercase()
            val txt = decodeXmlEntities(
                tagRegex.replace(m.groupValues[2].replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n"), " ")
            ).replace(Regex("[ \\t]+"), " ").trim()
            if (txt.isNotEmpty()) {
                val kind = when (tag) {
                    "h1" -> BlockKind.H1
                    "h2" -> BlockKind.H2
                    "h3", "h4", "h5", "h6" -> BlockKind.H3
                    "li" -> BlockKind.BULLET
                    "blockquote" -> BlockKind.QUOTE
                    else -> BlockKind.PARAGRAPH
                }
                blocks.add(RichBlock(kind = kind, text = txt))
            }
        }
        if (blocks.isNotEmpty()) return blocks
        val fallback = decodeXmlEntities(
            tagRegex.replace(withoutStyles.replace(Regex("""<(br|p|div|tr|li)\b[^>]*>""", RegexOption.IGNORE_CASE), "\n"), " ")
        )
        return fallback.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { RichBlock(text = it) }
            .ifEmpty { listOf(RichBlock(text = "")) }
    }

    internal fun isImagePath(path: String): Boolean {
        val l = path.lowercase()
        return l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") ||
            l.endsWith(".webp") || l.endsWith(".gif") || l.endsWith(".bmp")
    }

    private fun parseRelationships(xml: String?): Map<String, String> =
        parseRelationshipsFull(xml).filter { !it.isExternal }.associate { it.id to it.target }

    internal data class PptZipRel(
        val id: String,
        val type: String,
        val target: String,
        val isExternal: Boolean
    )

    internal fun parseRelationshipsForPpt(xml: String?): List<PptZipRel> =
        parseRelationshipsFull(xml).map { PptZipRel(it.id, it.type, it.target, it.isExternal) }

    private fun parseRelationshipsFull(xml: String?): List<ZipRel> {
        if (xml.isNullOrBlank()) return emptyList()
        val list = mutableListOf<ZipRel>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(sanitizeXmlForPullParser(xml)))
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "Relationship") {
                    val id = attr(parser, "Id")
                    val type = attr(parser, "Type")
                    val target = attr(parser, "Target")
                    val mode = attr(parser, "TargetMode")
                    if (id.isNotBlank() && target.isNotBlank()) {
                        list.add(ZipRel(id, type, target, mode.equals("External", ignoreCase = true)))
                    }
                }
                parser.next()
            }
        }
        return list
    }

    private fun mergeRelationshipsXml(existingXml: String?, addedRelTags: List<String>): String? {
        if (addedRelTags.isEmpty()) return existingXml
        if (existingXml.isNullOrBlank()) {
            return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${addedRelTags.joinToString("")}</Relationships>"""
        }
        return existingXml.replace("</Relationships>", "${addedRelTags.joinToString("")}</Relationships>")
    }

    private fun ensureContentTypesForImages(xml: String, exts: Set<String>): String {
        var result = xml
        exts.forEach { ext ->
            val mime = when (ext.lowercase()) {
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                else -> "image/png"
            }
            if (!result.contains("Extension=\"$ext\"", ignoreCase = true)) {
                result = result.replace("</Types>", "<Default Extension=\"$ext\" ContentType=\"$mime\"/>\n</Types>")
            }
        }
        return result
    }

    private fun parseXlsxStyles(xml: String?): List<CellStyle> = parseXlsxStylesWithDates(xml).first

    private fun parseXlsxStylesWithDates(xml: String?): Pair<List<CellStyle>, List<Boolean>> {
        if (xml.isNullOrBlank()) return emptyList<CellStyle>() to emptyList()
        val fontsBold = mutableListOf<Boolean>()
        val fontsItalic = mutableListOf<Boolean>()
        val fillsHex = mutableListOf<String>()
        val numFmtCodes = mutableMapOf<Int, String>()
        val styles = mutableListOf<CellStyle>()
        val dateFlags = mutableListOf<Boolean>()

        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var section = ""
            var curFontBold = false
            var curFontItalic = false
            var curFillHex = ""
            var inCellXfs = false
            var curXfFontId = 0
            var curXfFillId = 0
            var curXfNumFmtId = 0
            var curXfAlign = CellHorizontalAlign.AUTO

            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when (tag) {
                            "numFmt" -> {
                                val id = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull()
                                val code = parser.getAttributeValue(null, "formatCode").orEmpty()
                                if (id != null) numFmtCodes[id] = code
                            }
                            "fonts" -> section = "fonts"
                            "fills" -> section = "fills"
                            "cellXfs" -> { section = "cellXfs"; inCellXfs = true }
                            "font" -> if (section == "fonts") { curFontBold = false; curFontItalic = false }
                            "b" -> if (section == "fonts") curFontBold = true
                            "i" -> if (section == "fonts") curFontItalic = true
                            "fill" -> if (section == "fills") curFillHex = ""
                            "fgColor" -> if (section == "fills") {
                                val rgb = parser.getAttributeValue(null, "rgb").orEmpty()
                                if (rgb.length == 8 && !rgb.equals("00000000", true)) {
                                    curFillHex = "#${rgb.takeLast(6)}"
                                } else if (rgb.length == 6) {
                                    curFillHex = "#$rgb"
                                }
                            }
                            "xf" -> if (inCellXfs) {
                                curXfFontId = parser.getAttributeValue(null, "fontId")?.toIntOrNull() ?: 0
                                curXfFillId = parser.getAttributeValue(null, "fillId")?.toIntOrNull() ?: 0
                                curXfNumFmtId = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: 0
                                curXfAlign = CellHorizontalAlign.AUTO
                            }
                            "alignment" -> if (inCellXfs) {
                                curXfAlign = when (parser.getAttributeValue(null, "horizontal")?.lowercase()) {
                                    "left" -> CellHorizontalAlign.LEFT
                                    "center" -> CellHorizontalAlign.CENTER
                                    "right" -> CellHorizontalAlign.RIGHT
                                    else -> CellHorizontalAlign.AUTO
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name.substringAfter(':')) {
                            "font" -> if (section == "fonts") {
                                fontsBold.add(curFontBold)
                                fontsItalic.add(curFontItalic)
                            }
                            "fill" -> if (section == "fills") {
                                fillsHex.add(curFillHex)
                            }
                            "xf" -> if (inCellXfs) {
                                val code = numFmtCodes[curXfNumFmtId].orEmpty()
                                val cleanCode = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\[[^\\]]*]"), "").lowercase()
                                val isDate = curXfNumFmtId in 14..22 || curXfNumFmtId in 45..47 ||
                                    (cleanCode.isNotEmpty() && !cleanCode.contains("#") && !cleanCode.contains("0.00") &&
                                        (cleanCode.contains("yy") || (cleanCode.contains("dd") && cleanCode.contains("mm"))))
                                val fmt = when {
                                    curXfNumFmtId == 9 || curXfNumFmtId == 10 || "%" in code -> CellNumberFormat.PERCENT
                                    "₴" in code || "UAH" in code -> CellNumberFormat.CURRENCY_UAH
                                    "$" in code || "USD" in code -> CellNumberFormat.CURRENCY_USD
                                    curXfNumFmtId == 1 || curXfNumFmtId == 3 -> CellNumberFormat.INTEGER
                                    curXfNumFmtId == 2 || curXfNumFmtId == 4 || "0.00" in code -> CellNumberFormat.NUMBER
                                    else -> CellNumberFormat.AUTO
                                }
                                styles.add(
                                    CellStyle(
                                        bold = fontsBold.getOrElse(curXfFontId) { false },
                                        italic = fontsItalic.getOrElse(curXfFontId) { false },
                                        fillColorHex = fillsHex.getOrElse(curXfFillId) { "" },
                                        align = curXfAlign,
                                        numberFormat = fmt
                                    )
                                )
                                dateFlags.add(isDate)
                            }
                            "cellXfs" -> inCellXfs = false
                        }
                    }
                }
                parser.next()
            }
        }
        return styles to dateFlags
    }

    private fun buildXlsxStylesXml(styles: List<CellStyle>): String {
        val fonts = mutableListOf(false to false)
        val fills = mutableListOf("", "GRAY125") // OOXML requires index 0=none, 1=gray125
        val xfs = StringBuilder()

        styles.forEach { st ->
            val fPair = st.bold to st.italic
            val fontId = fonts.indexOf(fPair).takeIf { it >= 0 } ?: run { fonts.add(fPair); fonts.lastIndex }
            val fillKey = st.fillColorHex.removePrefix("#").uppercase()
            val fillId = if (fillKey.length == 6) {
                fills.indexOf(fillKey).takeIf { it >= 0 } ?: run { fills.add(fillKey); fills.lastIndex }
            } else 0
            val numFmtId = when (st.numberFormat) {
                CellNumberFormat.AUTO -> 0
                CellNumberFormat.NUMBER -> 2
                CellNumberFormat.INTEGER -> 3
                CellNumberFormat.PERCENT -> 10
                CellNumberFormat.CURRENCY_UAH -> 164
                CellNumberFormat.CURRENCY_USD -> 165
            }
            val alignXml = when (st.align) {
                CellHorizontalAlign.LEFT -> "<alignment horizontal=\"left\"/>"
                CellHorizontalAlign.CENTER -> "<alignment horizontal=\"center\"/>"
                CellHorizontalAlign.RIGHT -> "<alignment horizontal=\"right\"/>"
                CellHorizontalAlign.AUTO -> ""
            }
            val applyFont = if (fontId > 0) " applyFont=\"1\"" else ""
            val applyFill = if (fillId > 0) " applyFill=\"1\"" else ""
            val applyNum = if (numFmtId > 0) " applyNumberFormat=\"1\"" else ""
            val applyAlign = if (alignXml.isNotEmpty()) " applyAlignment=\"1\"" else ""
            xfs.append("<xf numFmtId=\"$numFmtId\" fontId=\"$fontId\" fillId=\"$fillId\" borderId=\"0\" xfId=\"0\"$applyFont$applyFill$applyNum$applyAlign>$alignXml</xf>")
        }

        val fontsXml = fonts.joinToString("") { (b, i) ->
            "<font>${if (b) "<b/>" else ""}${if (i) "<i/>" else ""}<sz val=\"11\"/><name val=\"Calibri\"/></font>"
        }
        val fillsXml = fills.mapIndexed { idx, hex ->
            when (idx) {
                0 -> "<fill><patternFill patternType=\"none\"/></fill>"
                1 -> "<fill><patternFill patternType=\"gray125\"/></fill>"
                else -> "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF$hex\"/><bgColor indexed=\"64\"/></patternFill></fill>"
            }
        }.joinToString("")

        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<numFmts count="2">
<numFmt numFmtId="164" formatCode="#,##0.00 &quot;₴&quot;"/>
<numFmt numFmtId="165" formatCode="&quot;$&quot;#,##0.00"/>
</numFmts>
<fonts count="${fonts.size}">$fontsXml</fonts>
<fills count="${fills.size}">$fillsXml</fills>
<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="${styles.size}">$xfs</cellXfs>
</styleSheet>"""
    }



    private fun parseSharedStrings(xml: String?): List<String> {
        if (xml.isNullOrBlank()) return emptyList()
        val list = mutableListOf<String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var inSi = false
            var inT = false
            var skipDepth = 0
            val buf = StringBuilder()
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (skipDepth > 0) skipDepth++
                        else if (tag == "rPh" || tag == "phoneticPr") skipDepth = 1
                        else if (tag == "si") { inSi = true; buf.clear() }
                        else if (tag == "t" && inSi) inT = true
                    }
                    XmlPullParser.TEXT -> {
                        if (skipDepth == 0 && inSi && inT) buf.append(parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (skipDepth > 0) skipDepth--
                        else if (tag == "t") inT = false
                        else if (tag == "si" && inSi) {
                            inSi = false
                            list.add(buf.toString())
                        }
                    }
                }
                parser.next()
            }
        }
        return list
    }

    private fun parseWorkbookSheets(xml: String?): List<Pair<String, String?>> {
        if (xml.isNullOrBlank()) return emptyList()
        val sheets = mutableListOf<Pair<String, String?>>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "sheet") {
                    val name = attr(parser, "name")
                    val relId = parser.getAttributeValue(null, "r:id")?.takeIf { it.isNotBlank() }
                        ?: (0 until parser.attributeCount)
                            .firstOrNull { parser.getAttributeName(it).endsWith(":id") }
                            ?.let { parser.getAttributeValue(it) }
                    sheets.add(name to relId)
                }
                parser.next()
            }
        }
        return sheets
    }

    private fun parseWorkbookDefinedNames(xml: String?): Map<String, String> {
        if (xml.isNullOrBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var curName: String? = null
            var curHidden = false
            val buf = StringBuilder()
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name.substringAfter(':') == "definedName") {
                            val nameAttr = attr(parser, "name").trim()
                            curHidden = attr(parser, "hidden") == "1"
                            if (nameAttr.isNotEmpty() && !nameAttr.startsWith("_xlnm.", true)) {
                                curName = nameAttr
                                buf.clear()
                            } else {
                                curName = null
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (curName != null) buf.append(parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.substringAfter(':') == "definedName" && curName != null) {
                            val expr = buf.toString().trim()
                            if (!curHidden && expr.isNotEmpty() && !expr.startsWith("#REF!", true)) {
                                map[curName!!] = expr
                            }
                            curName = null
                        }
                    }
                }
                parser.next()
            }
        }
        return map
    }

    private fun parseXlsxPivotTablesForSheet(
        sheetPath: String,
        entries: Map<String, ByteArray>
    ): List<NativePivotTableInfo> {
        val dir = sheetPath.substringBeforeLast('/', "")
        val fileName = sheetPath.substringAfterLast('/')
        val relPath = if (dir.isNotEmpty()) "$dir/_rels/$fileName.rels" else "_rels/$fileName.rels"
        val sheetRels = parseRelationshipsFull(findTextEntry(entries, relPath))
        val pivotRelTargets = sheetRels.filter {
            !it.isExternal && (it.type.contains("pivotTable", ignoreCase = true) ||
                it.target.contains("pivotTable", ignoreCase = true))
        }
        if (pivotRelTargets.isEmpty()) return emptyList()

        val result = mutableListOf<NativePivotTableInfo>()
        pivotRelTargets.forEach { rel ->
            val baseDir = if (dir.isNotEmpty()) "$dir/" else ""
            val ptPath = resolveZipTarget(baseDir, rel.target)
            val ptXml = findTextEntry(entries, ptPath) ?: return@forEach

            // Follow pivotTable rels -> pivotCacheDefinition for source sheet/range + cache field names
            val ptDir = ptPath.substringBeforeLast('/', "")
            val ptFile = ptPath.substringAfterLast('/')
            val ptRelPath = if (ptDir.isNotEmpty()) "$ptDir/_rels/$ptFile.rels" else "_rels/$ptFile.rels"
            val ptRels = parseRelationshipsFull(findTextEntry(entries, ptRelPath))
            val cacheDefTarget = ptRels.firstOrNull {
                !it.isExternal && (it.type.contains("pivotCacheDefinition", ignoreCase = true) ||
                    it.target.contains("pivotCacheDefinition", ignoreCase = true))
            }?.target

            var sourceSheet = ""
            var sourceRef = ""
            val cacheFieldNames = mutableListOf<String>()
            if (!cacheDefTarget.isNullOrBlank()) {
                val cachePath = resolveZipTarget(if (ptDir.isNotEmpty()) "$ptDir/" else "", cacheDefTarget)
                val cacheXml = findTextEntry(entries, cachePath)
                if (!cacheXml.isNullOrBlank()) {
                    runCatching {
                        val cp = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
                        cp.setInput(StringReader(cacheXml))
                        while (cp.eventType != XmlPullParser.END_DOCUMENT) {
                            if (cp.eventType == XmlPullParser.START_TAG) {
                                when (cp.name.substringAfter(':')) {
                                    "worksheetSource" -> {
                                        sourceSheet = attr(cp, "sheet").ifBlank { sourceSheet }
                                        sourceRef = attr(cp, "ref").ifBlank { sourceRef }
                                    }
                                    "cacheField" -> {
                                        cacheFieldNames.add(attr(cp, "name"))
                                    }
                                }
                            }
                            cp.next()
                        }
                    }
                }
            }

            var ptName = "PivotTable"
            var locationRef = ""
            val rowIdxList = mutableListOf<Int>()
            val colIdxList = mutableListOf<Int>()
            val dataIdxList = mutableListOf<Int>()
            val pageIdxList = mutableListOf<Int>()
            val dataLabels = mutableListOf<String>()
            var agg = PivotAggregation.SUM

            runCatching {
                val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
                parser.setInput(StringReader(ptXml))
                var section = ""
                while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                    when (parser.eventType) {
                        XmlPullParser.START_TAG -> {
                            when (val tag = parser.name.substringAfter(':')) {
                                "pivotTableDefinition" -> {
                                    ptName = attr(parser, "name").ifBlank { ptName }
                                }
                                "location" -> {
                                    locationRef = attr(parser, "ref").ifBlank { locationRef }
                                }
                                "rowFields", "colFields", "pageFields", "dataFields" -> section = tag
                                "field" -> {
                                    val x = attr(parser, "x").toIntOrNull()
                                    if (x != null && x >= 0) {
                                        when (section) {
                                            "rowFields" -> rowIdxList.add(x)
                                            "colFields" -> colIdxList.add(x)
                                        }
                                    }
                                }
                                "pageField" -> {
                                    val fld = attr(parser, "fld").toIntOrNull()
                                    if (fld != null && fld >= 0) pageIdxList.add(fld)
                                }
                                "dataField" -> {
                                    val fld = attr(parser, "fld").toIntOrNull()
                                    if (fld != null && fld >= 0) dataIdxList.add(fld)
                                    attr(parser, "name").takeIf { it.isNotBlank() }?.let { dataLabels.add(it) }
                                    val sub = attr(parser, "subtotal").lowercase()
                                    agg = when (sub) {
                                        "count", "countnums" -> PivotAggregation.COUNT
                                        "average" -> PivotAggregation.AVERAGE
                                        "min" -> PivotAggregation.MIN
                                        "max" -> PivotAggregation.MAX
                                        else -> PivotAggregation.SUM
                                    }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            when (parser.name.substringAfter(':')) {
                                "rowFields", "colFields", "pageFields", "dataFields" -> section = ""
                            }
                        }
                    }
                    parser.next()
                }
            }

            fun resolveNames(indices: List<Int>): List<String> =
                indices.map { idx -> cacheFieldNames.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: colIndexToName(idx) }

            val fullSourceRef = if (sourceSheet.isNotBlank() && sourceRef.isNotBlank()) {
                "$sourceSheet!$sourceRef"
            } else sourceRef

            result.add(
                NativePivotTableInfo(
                    name = ptName,
                    ref = locationRef,
                    sourceSheet = sourceSheet,
                    sourceRef = fullSourceRef,
                    rowFields = resolveNames(rowIdxList),
                    columnFields = resolveNames(colIdxList),
                    dataFields = if (dataLabels.isNotEmpty() && dataIdxList.isEmpty()) dataLabels else resolveNames(dataIdxList),
                    pageFields = resolveNames(pageIdxList),
                    rowFieldIndices = rowIdxList,
                    colFieldIndices = colIdxList,
                    dataFieldIndices = dataIdxList,
                    aggregation = agg
                )
            )
        }
        return result
    }

    private fun materializeEmptyPivotRegions(sheet: SheetData, workbook: WorkbookData): SheetData {
        var mutableGrid: MutableList<MutableList<String>>? = null
        var mutableStyles: MutableMap<String, CellStyle>? = null

        sheet.pivotTables.forEach { pivot ->
            val topLeft = pivot.ref.substringBefore(':').ifBlank { "A1" }
            val m = Regex("^\\$?([A-Za-z]+)\\$?(\\d+)$").matchEntire(topLeft.trim()) ?: return@forEach
            val startCol = colNameToIndex(m.groupValues[1])
            val startRow = (m.groupValues[2].toIntOrNull()?.minus(1) ?: 0).coerceAtLeast(0)

            val endCell = pivot.ref.substringAfter(':', topLeft)
            val mEnd = Regex("^\\$?([A-Za-z]+)\\$?(\\d+)$").matchEntire(endCell.trim())
            val endCol = mEnd?.let { colNameToIndex(it.groupValues[1]) } ?: (startCol + 3)
            val endRow = mEnd?.let { (it.groupValues[2].toIntOrNull()?.minus(1) ?: startRow) } ?: (startRow + 5)

            var hasAnyValue = false
            for (r in startRow..minOf(endRow, sheet.rows.lastIndex)) {
                for (c in startCol..endCol) {
                    if (sheet.rows.getOrNull(r)?.getOrNull(c)?.isNotBlank() == true) {
                        hasAnyValue = true
                        break
                    }
                }
                if (hasAnyValue) break
            }
            if (!hasAnyValue) {
                val computed = ExcelProEngine.buildPivotFromNativeMeta(pivot, workbook, sheet, isUk = false)
                if (computed.rows.isNotEmpty()) {
                    val grid = mutableGrid ?: sheet.rows.map { it.toMutableList() }.toMutableList().also { mutableGrid = it }
                    val st = mutableStyles ?: sheet.cellStyles.toMutableMap().also { mutableStyles = it }
                    val allRows = buildList {
                        add(computed.headers)
                        addAll(computed.rows)
                        if (computed.grandTotalRow.isNotEmpty()) add(computed.grandTotalRow)
                    }
                    val neededRows = startRow + allRows.size
                    val neededCols = maxOf(
                        grid.maxOfOrNull { it.size } ?: 4,
                        startCol + (allRows.maxOfOrNull { it.size } ?: 1)
                    )
                    while (grid.size < neededRows) grid.add(MutableList(neededCols) { "" })
                    grid.forEach { r -> while (r.size < neededCols) r.add("") }
                    allRows.forEachIndexed { rOff, pRow ->
                        val rr = startRow + rOff
                        pRow.forEachIndexed { cOff, valStr ->
                            val cc = startCol + cOff
                            grid[rr][cc] = valStr
                            if (rOff == 0) {
                                st["$rr:$cc"] = CellStyle(bold = true, fillColorHex = "#E8DFD1")
                            } else if (rOff == allRows.lastIndex && computed.grandTotalRow.isNotEmpty()) {
                                st["$rr:$cc"] = CellStyle(bold = true, fillColorHex = "#F3E5D8")
                            }
                        }
                    }
                }
            }
        }
        return if (mutableGrid != null) {
            sheet.copy(rows = mutableGrid!!, cellStyles = mutableStyles ?: sheet.cellStyles)
        } else sheet
    }

    private fun parseXlsxSheetFull(
        name: String,
        xml: String,
        sharedStrings: List<String>,
        parsedStyles: List<CellStyle>,
        dateStyleFlags: List<Boolean> = emptyList(),
        pivotTables: List<NativePivotTableInfo> = emptyList()
    ): SheetData {
        val grid = mutableMapOf<Int, MutableMap<Int, String>>()
        val cellStyles = mutableMapOf<String, CellStyle>()
        val cachedValues = mutableMapOf<String, String>()
        val cellFormulas = mutableMapOf<String, String>()
        val colWidthsPx = mutableMapOf<Int, Int>()
        val mergedCells = mutableListOf<String>()
        val sharedFormulaMasters = mutableMapOf<Int, Triple<Int, Int, String>>() // si -> (masterRow, masterCol, formulaBody)
        var freezeRow = false
        var freezeCol = false
        var maxDataRow = 5
        var maxDataCol = 3

        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var currentRow = 0
            var currentCol = 0
            var nextColInRow = 0
            var cellType = ""
            var cellStyleIdx = -1
            var inCell = false
            var inFormula = false
            var formulaType = ""
            var formulaSi: Int? = null
            var inVal = false
            var inInlineText = false
            var skipDepth = 0
            val formulaBuf = StringBuilder()
            val valueBuf = StringBuilder()

            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (skipDepth > 0) {
                            skipDepth++
                        } else if (tag == "rPh") {
                            skipDepth = 1
                        } else {
                            when (tag) {
                                "col" -> {
                                    val minC = (attr(parser, "min").toIntOrNull()?.minus(1) ?: -1)
                                    val maxC = (attr(parser, "max").toIntOrNull()?.minus(1) ?: minC)
                                    val w = attr(parser, "width").toDoubleOrNull()
                                    if (minC in 0..255 && w != null && w > 0.5) {
                                        val px = (w * 7.5 + 12.0).toInt().coerceIn(72, 260)
                                        for (cIdx in minC..maxC.coerceAtMost(255)) {
                                            colWidthsPx[cIdx] = px
                                        }
                                    }
                                }
                                "pane" -> {
                                    val ys = attr(parser, "ySplit").toDoubleOrNull() ?: 0.0
                                    val xs = attr(parser, "xSplit").toDoubleOrNull() ?: 0.0
                                    if (ys >= 1.0) freezeRow = true
                                    if (xs >= 1.0) freezeCol = true
                                }
                                "mergeCell" -> {
                                    attr(parser, "ref").takeIf { it.isNotBlank() }?.let { mergedCells.add(it) }
                                }
                                "row" -> {
                                    val rAttr = attr(parser, "r").toIntOrNull()
                                    currentRow = if (rAttr != null && rAttr > 0) rAttr - 1 else currentRow + 1
                                    nextColInRow = 0
                                }
                                "c" -> {
                                    inCell = true
                                    val ref = attr(parser, "r").trim()
                                    val m = Regex("([A-Za-z]+)(\\d+)").matchEntire(ref)
                                    if (m != null) {
                                        currentCol = colNameToIndex(m.groupValues[1])
                                        currentRow = (m.groupValues[2].toInt() - 1).coerceAtLeast(0)
                                    } else {
                                        currentCol = nextColInRow
                                    }
                                    nextColInRow = currentCol + 1
                                    cellType = attr(parser, "t")
                                    cellStyleIdx = attr(parser, "s").toIntOrNull() ?: -1
                                    formulaType = ""
                                    formulaSi = null
                                    formulaBuf.clear()
                                    valueBuf.clear()
                                }
                                "f" -> if (inCell) {
                                    inFormula = true
                                    formulaType = attr(parser, "t")
                                    formulaSi = attr(parser, "si").toIntOrNull()
                                }
                                "v" -> if (inCell) inVal = true
                                "t" -> if (inCell) inInlineText = true
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (skipDepth == 0 && inCell) {
                            val txt = parser.text.orEmpty()
                            when {
                                inFormula -> formulaBuf.append(txt)
                                inVal || inInlineText -> valueBuf.append(txt)
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (skipDepth > 0) {
                            skipDepth--
                        } else {
                            when (tag) {
                                "f" -> inFormula = false
                                "v" -> inVal = false
                                "t" -> inInlineText = false
                                "c" -> if (inCell) {
                                    inCell = false
                                    var rawFormulaText = formulaBuf.toString().trim()
                                    val si = formulaSi
                                    if (formulaType.equals("shared", true) && si != null) {
                                        if (rawFormulaText.isNotEmpty()) {
                                            sharedFormulaMasters[si] = Triple(currentRow, currentCol, rawFormulaText)
                                        } else {
                                            sharedFormulaMasters[si]?.let { (mr, mc, baseExpr) ->
                                                rawFormulaText = ExcelProEngine.shiftFormulaReferences(
                                                    baseExpr,
                                                    currentRow - mr,
                                                    currentCol - mc
                                                )
                                            }
                                        }
                                    }
                                    val rawValText = valueBuf.toString()
                                    val isDateStyled = cellStyleIdx in dateStyleFlags.indices && dateStyleFlags[cellStyleIdx]
                                    val cachedDisplay = when (cellType) {
                                        "s" -> {
                                            val idx = rawValText.trim().toIntOrNull()
                                            if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else rawValText
                                        }
                                        "b" -> when (rawValText.trim()) {
                                            "1", "true", "TRUE" -> "TRUE"
                                            "0", "false", "FALSE" -> "FALSE"
                                            else -> rawValText
                                        }
                                        "inlineStr", "str", "e" -> rawValText
                                        else -> {
                                            val serialNum = if (isDateStyled) rawValText.trim().toDoubleOrNull() else null
                                            if (serialNum != null) ExcelProEngine.excelSerialToIsoDate(serialNum) else rawValText
                                        }
                                    }
                                    val formulaCandidate = if (rawFormulaText.isNotEmpty()) "=$rawFormulaText" else null
                                    val canEval = formulaCandidate != null && ExcelProEngine.canEvaluateFormula(formulaCandidate)
                                    val resolved = when {
                                        canEval -> formulaCandidate!!
                                        formulaCandidate != null && cachedDisplay.isNotEmpty() -> cachedDisplay
                                        formulaCandidate != null -> formulaCandidate
                                        else -> cachedDisplay
                                    }
                                    if (currentRow in 0..10_000 && currentCol in 0..255) {
                                        if (formulaCandidate != null && cachedDisplay.isNotEmpty()) {
                                            cachedValues["$currentRow:$currentCol"] = cachedDisplay
                                        }
                                        if (formulaCandidate != null && !canEval && cachedDisplay.isNotEmpty()) {
                                            cellFormulas["$currentRow:$currentCol"] = formulaCandidate
                                        }
                                        if (resolved.isNotEmpty()) {
                                            grid.getOrPut(currentRow) { mutableMapOf() }[currentCol] = resolved
                                            if (currentRow > maxDataRow) maxDataRow = currentRow
                                            if (currentCol > maxDataCol) maxDataCol = currentCol
                                        }
                                        if (cellStyleIdx in parsedStyles.indices) {
                                            val st = parsedStyles[cellStyleIdx]
                                            if (st != CellStyle()) {
                                                cellStyles["$currentRow:$currentCol"] = st
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                parser.next()
            }
        }
        val rows = (0..maxDataRow).map { r ->
            (0..maxDataCol).map { c -> grid[r]?.get(c).orEmpty() }
        }
        return SheetData(
            name = name,
            rows = rows,
            cellStyles = cellStyles,
            freezeHeaderRow = freezeRow,
            freezeFirstCol = freezeCol,
            mergedCells = mergedCells,
            cachedValues = cachedValues,
            cellFormulas = cellFormulas,
            colWidthsPx = colWidthsPx,
            pivotTables = pivotTables
        )
    }

    private fun readInnerText(parser: XmlPullParser, endTag: String): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> if (parser.name == endTag) depth-- else depth--
                XmlPullParser.TEXT -> sb.append(parser.text)
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return sb.toString().trim()
    }

    internal fun unzipFileEntries(file: File): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        val zipOk = runCatching {
            java.util.zip.ZipFile(file).use { zf ->
                val en = zf.entries()
                while (en.hasMoreElements()) {
                    val entry = en.nextElement()
                    if (!entry.isDirectory) {
                        val norm = entry.name.replace('\\', '/').trimStart('/')
                        runCatching {
                            zf.getInputStream(entry).use { ins ->
                                map[norm] = ins.readBytes()
                            }
                        }
                    }
                }
            }
            true
        }.getOrDefault(false)
        if (zipOk && map.isNotEmpty()) return map
        return runCatching { file.inputStream().use { unzipEntries(it) } }.getOrDefault(emptyMap())
    }

    internal fun unzipEntries(input: InputStream): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        runCatching {
            ZipInputStream(input).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val norm = entry.name.replace('\\', '/').trimStart('/')
                        runCatching {
                            val baos = ByteArrayOutputStream()
                            zis.copyTo(baos)
                            map[norm] = baos.toByteArray()
                        }
                    }
                    runCatching { zis.closeEntry() }
                    entry = runCatching { zis.nextEntry }.getOrNull()
                }
            }
        }
        return map
    }

    private fun putZipText(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun putZipBytes(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
