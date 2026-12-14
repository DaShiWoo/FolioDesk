package com.example.engine

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.roundToLong

enum class BlockKind { H1, H2, H3, PARAGRAPH, BULLET, NUMBERED, CHECKLIST, QUOTE, CODE, TABLE, PAGE_BREAK }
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
    val tableRows: List<List<String>> = emptyList()
)

data class SheetData(
    val name: String,
    val rows: List<List<String>>,
    val boldHeader: Boolean = true,
    val cellStyles: Map<String, CellStyle> = emptyMap(), // key = "r:c"
    val freezeHeaderRow: Boolean = false,
    val freezeFirstCol: Boolean = false,
    val conditionalFormat: ConditionalFormatConfig = ConditionalFormatConfig()
)

data class WorkbookData(
    val sheets: List<SheetData>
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
    val statLabel: String = ""
)

data class SlideDeckData(
    val slides: List<SlideItem>
)

object OfficeDocumentEngine {

    // ===================== WORD (.docx / .odt / .rtf) =====================

    fun readDocx(input: InputStream): List<RichBlock> {
        val entries = unzipEntries(input)
        val xml = entries["word/document.xml"]?.toString(Charsets.UTF_8) ?: return listOf(RichBlock(text = ""))
        val blocks = mutableListOf<RichBlock>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var inParagraph = false
            val textBuf = StringBuilder()
            var kind = BlockKind.PARAGRAPH
            var bold = false
            var italic = false
            var underline = false
            var strike = false
            var align = BlockAlign.START

            var inTable = false
            val currentTableRows = mutableListOf<MutableList<String>>()
            var currentTableRow: MutableList<String>? = null
            var inTableCell = false
            val cellBuf = StringBuilder()

            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name.substringAfter(':')
                        when (name) {
                            "tbl" -> {
                                inTable = true
                                currentTableRows.clear()
                            }
                            "tr" -> if (inTable) {
                                currentTableRow = mutableListOf()
                            }
                            "tc" -> if (inTable) {
                                inTableCell = true
                                cellBuf.clear()
                            }
                            "p" -> if (!inTable) {
                                inParagraph = true
                                textBuf.clear()
                                kind = BlockKind.PARAGRAPH
                                bold = false
                                italic = false
                                underline = false
                                strike = false
                                align = BlockAlign.START
                            }
                            "pStyle" -> if (inParagraph) {
                                val styleVal = parser.getAttributeValue(null, "w:val")
                                    ?: parser.getAttributeValue(null, "val") ?: ""
                                kind = when {
                                    styleVal.contains("Heading1", true) || styleVal.equals("Title", true) -> BlockKind.H1
                                    styleVal.contains("Heading2", true) -> BlockKind.H2
                                    styleVal.contains("Heading3", true) -> BlockKind.H3
                                    styleVal.contains("List", true) -> BlockKind.BULLET
                                    styleVal.contains("Quote", true) -> BlockKind.QUOTE
                                    else -> kind
                                }
                            }
                            "numPr" -> if (inParagraph && kind == BlockKind.PARAGRAPH) kind = BlockKind.BULLET
                            "jc" -> if (inParagraph) {
                                val v = parser.getAttributeValue(null, "w:val") ?: parser.getAttributeValue(null, "val")
                                align = when (v?.lowercase()) {
                                    "center" -> BlockAlign.CENTER
                                    "right" -> BlockAlign.END
                                    "both", "justify" -> BlockAlign.JUSTIFY
                                    else -> BlockAlign.START
                                }
                            }
                            "b" -> if (inParagraph) bold = true
                            "i" -> if (inParagraph) italic = true
                            "u" -> if (inParagraph) underline = true
                            "strike" -> if (inParagraph) strike = true
                            "t" -> {
                                val txt = parser.nextText()
                                if (inTableCell) cellBuf.append(txt)
                                else if (inParagraph) textBuf.append(txt)
                            }
                            "tab" -> if (inParagraph) textBuf.append("    ")
                            "br" -> {
                                val brType = parser.getAttributeValue(null, "w:type") ?: parser.getAttributeValue(null, "type")
                                if (brType.equals("page", true) && !inTable) {
                                    blocks.add(RichBlock(kind = BlockKind.PAGE_BREAK))
                                } else if (inParagraph) {
                                    textBuf.append("\n")
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name.substringAfter(':')) {
                            "tc" -> if (inTableCell) {
                                inTableCell = false
                                currentTableRow?.add(cellBuf.toString().trim())
                            }
                            "tr" -> if (inTable && currentTableRow != null) {
                                currentTableRows.add(currentTableRow!!)
                                currentTableRow = null
                            }
                            "tbl" -> if (inTable) {
                                inTable = false
                                if (currentTableRows.isNotEmpty()) {
                                    val maxC = (currentTableRows.maxOfOrNull { it.size } ?: 2).coerceAtLeast(2)
                                    val normalized = currentTableRows.map { r -> r + List((maxC - r.size).coerceAtLeast(0)) { "" } }
                                    blocks.add(RichBlock(kind = BlockKind.TABLE, tableRows = normalized))
                                }
                            }
                            "p" -> if (inParagraph && !inTable) {
                                inParagraph = false
                                val t = textBuf.toString()
                                if (t.isNotEmpty() || blocks.isEmpty()) {
                                    blocks.add(
                                        RichBlock(
                                            kind = kind,
                                            text = t,
                                            isBold = bold,
                                            isItalic = italic,
                                            isUnderline = underline,
                                            isStrikethrough = strike,
                                            align = align
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                parser.next()
            }
        }
        return blocks.ifEmpty { listOf(RichBlock(text = "")) }
    }

    fun writeDocx(blocks: List<RichBlock>, output: OutputStream) {
        val bodyXml = buildString {
            for (b in blocks) {
                when (b.kind) {
                    BlockKind.PAGE_BREAK -> {
                        append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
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
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:body>$bodyXml<w:sectPr/></w:body>
</w:document>"""

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        ZipOutputStream(output).use { zos ->
            putZipText(zos, "[Content_Types].xml", contentTypes)
            putZipText(zos, "_rels/.rels", rels)
            putZipText(zos, "word/document.xml", documentXml)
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
            "<$tag>${escapeXml(b.text)}</$tag>"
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
            for (ch in b.text) {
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
        val sharedStrings = parseSharedStrings(entries["xl/sharedStrings.xml"]?.toString(Charsets.UTF_8))
        val sheetNames = parseWorkbookSheetNames(entries["xl/workbook.xml"]?.toString(Charsets.UTF_8))
        val sheetPaths = entries.keys.filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }.sorted()

        val sheets = sheetPaths.mapIndexed { idx, path ->
            val xml = entries[path]?.toString(Charsets.UTF_8) ?: ""
            val name = sheetNames.getOrElse(idx) { "Sheet${idx + 1}" }
            SheetData(name, parseXlsxSheet(xml, sharedStrings))
        }
        return WorkbookData(
            sheets.ifEmpty { listOf(SheetData("Sheet1", List(6) { List(4) { "" } })) }
        )
    }

    fun writeXlsx(workbook: WorkbookData, output: OutputStream) {
        val sheets = workbook.sheets.ifEmpty { listOf(SheetData("Sheet1", List(4) { List(4) { "" } })) }
        ZipOutputStream(output).use { zos ->
            val overrides = sheets.indices.joinToString("\n") { i ->
                "<Override PartName=\"/xl/worksheets/sheet${i + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
            }
            putZipText(
                zos,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
$overrides
</Types>"""
            )
            putZipText(
                zos,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            val sheetDefs = sheets.mapIndexed { i, s ->
                "<sheet name=\"${escapeXml(s.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>"
            }.joinToString("")
            putZipText(
                zos,
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets>$sheetDefs</sheets></workbook>"""
            )
            val wbRels = sheets.indices.joinToString("") { i ->
                "<Relationship Id=\"rId${i + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${i + 1}.xml\"/>"
            }
            putZipText(
                zos,
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$wbRels</Relationships>"""
            )
            sheets.forEachIndexed { idx, sheet ->
                val rowsXml = buildString {
                    sheet.rows.forEachIndexed { rIdx, row ->
                        append("<row r=\"${rIdx + 1}\">")
                        row.forEachIndexed { cIdx, rawVal ->
                            val ref = "${colIndexToName(cIdx)}${rIdx + 1}"
                            when {
                                rawVal.startsWith("=") -> {
                                    val evaluated = evaluateCell(rawVal, sheet, workbook)
                                    append("<c r=\"$ref\"><f>${escapeXml(rawVal.drop(1))}</f><v>${escapeXml(evaluated)}</v></c>")
                                }
                                rawVal.toDoubleOrNull() != null -> {
                                    append("<c r=\"$ref\"><v>$rawVal</v></c>")
                                }
                                rawVal.isNotEmpty() -> {
                                    append("<c r=\"$ref\" t=\"inlineStr\"><is><t>${escapeXml(rawVal)}</t></is></c>")
                                }
                            }
                        }
                        append("</row>")
                    }
                }
                putZipText(
                    zos,
                    "xl/worksheets/sheet${idx + 1}.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$rowsXml</sheetData></worksheet>"""
                )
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

    fun readPptx(input: InputStream): SlideDeckData {
        val entries = unzipEntries(input)
        val slideKeys = entries.keys
            .filter { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
            .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: 0 }

        val slides = slideKeys.mapIndexed { idx, key ->
            val xml = entries[key]?.toString(Charsets.UTF_8) ?: ""
            val texts = extractPptxParagraphs(xml)
            val title = texts.firstOrNull().orEmpty().ifBlank { "Slide ${idx + 1}" }
            val body = texts.drop(1).joinToString("\n")
            val noteKey = "ppt/notesSlides/notesSlide${idx + 1}.xml"
            val notes = entries[noteKey]?.toString(Charsets.UTF_8)?.let { extractPptxParagraphs(it).joinToString("\n") }.orEmpty()
            SlideItem(title = title, body = body, notes = notes)
        }
        return SlideDeckData(slides.ifEmpty { listOf(SlideItem(title = "Slide 1", body = "")) })
    }

    fun writePptx(deck: SlideDeckData, output: OutputStream) {
        val slides = deck.slides.ifEmpty { listOf(SlideItem(title = "Slide 1", body = "")) }
        ZipOutputStream(output).use { zos ->
            val slideOverrides = slides.indices.joinToString("\n") { i ->
                "<Override PartName=\"/ppt/slides/slide${i + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
            }
            putZipText(
                zos,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
$slideOverrides
</Types>"""
            )
            putZipText(
                zos,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""
            )
            val sldIds = slides.indices.joinToString("") { i -> "<p:sldId id=\"${256 + i}\" r:id=\"rId${i + 1}\"/>" }
            putZipText(
                zos,
                "ppt/presentation.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<p:sldIdLst>$sldIds</p:sldIdLst></p:presentation>"""
            )
            val presRels = slides.indices.joinToString("") { i ->
                "<Relationship Id=\"rId${i + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide${i + 1}.xml\"/>"
            }
            putZipText(
                zos,
                "ppt/_rels/presentation.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$presRels</Relationships>"""
            )
            slides.forEachIndexed { idx, slide ->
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
                putZipText(
                    zos,
                    "ppt/slides/slide${idx + 1}.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
<p:cSld><p:spTree>
<p:sp><p:txBody><a:bodyPr/><a:p><a:r><a:t>${escapeXml(slide.title)}</a:t></a:r></a:p></p:txBody></p:sp>
<p:sp><p:txBody><a:bodyPr/>$bodyParas</p:txBody></p:sp>
</p:spTree></p:cSld></p:sld>"""
                )
                if (slide.notes.isNotBlank()) {
                    putZipText(
                        zos,
                        "ppt/notesSlides/notesSlide${idx + 1}.xml",
                        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:notes xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
<p:cSld><p:spTree><p:sp><p:txBody><a:bodyPr/><a:p><a:r><a:t>${escapeXml(slide.notes)}</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:notes>"""
                    )
                }
            }
        }
    }

    // ===================== HELPERS =====================

    private fun extractPptxParagraphs(xml: String): List<String> {
        val result = mutableListOf<String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var inP = false
            val buf = StringBuilder()
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (tag == "p") { inP = true; buf.clear() }
                        else if (tag == "t" && inP) buf.append(parser.nextText())
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.substringAfter(':') == "p" && inP) {
                            inP = false
                            val s = buf.toString().trim()
                            if (s.isNotEmpty()) result.add(s)
                        }
                    }
                }
                parser.next()
            }
        }
        return result
    }

    private fun parseSharedStrings(xml: String?): List<String> {
        if (xml.isNullOrBlank()) return emptyList()
        val list = mutableListOf<String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var inSi = false
            val buf = StringBuilder()
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (tag == "si") { inSi = true; buf.clear() }
                        else if (tag == "t" && inSi) buf.append(parser.nextText())
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.substringAfter(':') == "si" && inSi) {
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

    private fun parseWorkbookSheetNames(xml: String?): List<String> {
        if (xml.isNullOrBlank()) return emptyList()
        val names = mutableListOf<String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "sheet") {
                    parser.getAttributeValue(null, "name")?.let { names.add(it) }
                }
                parser.next()
            }
        }
        return names
    }

    private fun parseXlsxSheet(xml: String, sharedStrings: List<String>): List<List<String>> {
        val grid = mutableMapOf<Int, MutableMap<Int, String>>()
        var maxRow = 5
        var maxCol = 3
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var currentRow = 0
            var currentCol = 0
            var cellType = ""
            var formula: String? = null
            var valueText: String? = null

            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.substringAfter(':')) {
                            "c" -> {
                                val ref = parser.getAttributeValue(null, "r") ?: ""
                                val m = Regex("([A-Z]+)(\\d+)").matchEntire(ref)
                                if (m != null) {
                                    currentCol = colNameToIndex(m.groupValues[1])
                                    currentRow = m.groupValues[2].toInt() - 1
                                }
                                cellType = parser.getAttributeValue(null, "t") ?: ""
                                formula = null
                                valueText = null
                            }
                            "f" -> formula = "=" + parser.nextText()
                            "v" -> valueText = parser.nextText()
                            "t" -> valueText = (valueText ?: "") + parser.nextText()
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.substringAfter(':') == "c") {
                            val resolved = when {
                                formula != null -> formula!!
                                cellType == "s" -> {
                                    val idx = valueText?.toIntOrNull()
                                    if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else valueText.orEmpty()
                                }
                                else -> valueText.orEmpty()
                            }
                            grid.getOrPut(currentRow) { mutableMapOf() }[currentCol] = resolved
                            if (currentRow > maxRow) maxRow = currentRow
                            if (currentCol > maxCol) maxCol = currentCol
                        }
                    }
                }
                parser.next()
            }
        }
        return (0..maxRow).map { r ->
            (0..maxCol).map { c -> grid[r]?.get(c).orEmpty() }
        }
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

    internal fun unzipEntries(input: InputStream): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val baos = ByteArrayOutputStream()
                    zis.copyTo(baos)
                    map[entry.name] = baos.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun putZipText(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
