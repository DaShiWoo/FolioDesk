package com.example.engine

import org.apache.poi.hssf.usermodel.HSSFCellStyle
import org.apache.poi.hssf.usermodel.HSSFFormulaEvaluator
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.hssf.util.HSSFColor
import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.hwpf.HWPFOldDocument
import org.apache.poi.hwpf.OldWordFileFormatException
import org.apache.poi.hwpf.usermodel.Paragraph
import org.apache.poi.hwpf.usermodel.Range
import org.apache.poi.hwpf.usermodel.TableIterator
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.HorizontalAlignment
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale

/**
 * Industrial Apache POI 3.17 engine for legacy binary Microsoft Office (.doc, .xls).
 * Supports Word 97-2003 (HWPFDocument), Word 6.0/95 (HWPFOldDocument),
 * tables, inline run styles, embedded pictures, and Excel 97-2003 (HSSFWorkbook).
 */
object ApachePoiLegacyEngine {

    fun detectOle2StreamFormat(file: File): com.example.domain.DocumentFormat? {
        if (!file.exists() || file.length() < 512) return null
        return runCatching {
            file.inputStream().use { ins ->
                val poifs = POIFSFileSystem(ins)
                try {
                    val root = poifs.root
                    when {
                        root.hasEntry("Workbook") || root.hasEntry("Book") -> com.example.domain.DocumentFormat.XLS
                        root.hasEntry("PowerPoint Document") -> com.example.domain.DocumentFormat.PPT
                        root.hasEntry("WordDocument") -> com.example.domain.DocumentFormat.DOC
                        else -> null
                    }
                } finally {
                    poifs.close()
                }
            }
        }.getOrNull()
    }

    fun readDocBlocks(file: File, mediaOutputDir: File? = null): List<RichBlock>? {
        if (!file.exists() || file.length() < 128) return null
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        var encryptedDetected = false

        // 1. Try Word 97-2003 (HWPFDocument)
        runCatching {
            val poifs = POIFSFileSystem(ByteArrayInputStream(raw))
            val doc = HWPFDocument(poifs)
            try {
                val blocks = extractHwpfBlocks(doc, mediaOutputDir)
                if (blocks.any { it.text.isNotBlank() || it.kind == BlockKind.IMAGE || it.kind == BlockKind.TABLE }) {
                    return blocks
                }
                // Secondary fallback using POI WordExtractor if structured range iteration missed text
                val extractor = org.apache.poi.hwpf.extractor.WordExtractor(doc)
                val paras = extractor.paragraphText
                    .map { cleanWordText(it) }
                    .filter { it.isNotBlank() }
                if (paras.isNotEmpty()) {
                    return paras.mapIndexed { i, p ->
                        RichBlock(kind = if (i == 0 && p.length < 90) BlockKind.H1 else BlockKind.PARAGRAPH, text = p)
                    }
                }
            } finally {
                doc.close()
            }
        }.onFailure { err ->
            val msg = (err.message.orEmpty() + " " + err.cause?.message.orEmpty()).lowercase()
            if ("encrypt" in msg || "password" in msg || err is org.apache.poi.EncryptedDocumentException) {
                encryptedDetected = true
            }
        }

        if (encryptedDetected) {
            return listOf(
                RichBlock(
                    kind = BlockKind.PARAGRAPH,
                    text = "Цей документ .doc захищено паролем або шифруванням. Зніміть захист перед імпортом."
                )
            )
        }

        // 2. Try Word 6.0 / Word 95 (HWPFOldDocument + Word6Extractor)
        runCatching {
            val poifs = POIFSFileSystem(ByteArrayInputStream(raw))
            val oldDoc = HWPFOldDocument(poifs)
            try {
                val range = oldDoc.range
                val out = mutableListOf<RichBlock>()
                for (i in 0 until range.numParagraphs()) {
                    val clean = cleanWordText(range.getParagraph(i).text())
                    if (clean.isNotBlank()) {
                        out.add(RichBlock(kind = if (i == 0 && clean.length < 90) BlockKind.H1 else BlockKind.PARAGRAPH, text = clean))
                    }
                }
                if (out.isNotEmpty()) return out
                val oldText = cleanWordText(org.apache.poi.hwpf.extractor.Word6Extractor(oldDoc).text)
                val split = oldText.split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }
                if (split.isNotEmpty()) {
                    return split.mapIndexed { i, p ->
                        RichBlock(kind = if (i == 0 && p.length < 90) BlockKind.H1 else BlockKind.PARAGRAPH, text = p)
                    }
                }
            } finally {
                oldDoc.close()
            }
        }

        return null
    }

    fun readDocOriginalHtml(file: File, mediaOutputDir: File? = null): String? {
        if (!file.exists() || file.length() < 128) return null
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        var encryptedDetected = false

        // 1. Word 97-2003 HWPFDocument -> full fidelity styled HTML
        runCatching {
            val poifs = POIFSFileSystem(ByteArrayInputStream(raw))
            val doc = HWPFDocument(poifs)
            try {
                val html = buildHwpfHtmlBody(doc, mediaOutputDir)
                if (html.isNotBlank()) return html
            } finally {
                doc.close()
            }
        }.onFailure { err ->
            val msg = (err.message.orEmpty() + " " + err.cause?.message.orEmpty()).lowercase()
            if ("encrypt" in msg || "password" in msg || err is org.apache.poi.EncryptedDocumentException) {
                encryptedDetected = true
            }
        }

        if (encryptedDetected) {
            return "<p><strong>Документ захищено паролем або шифруванням (.doc).</strong></p>"
        }

        // 2. Word 6.0 / Word 95 HWPFOldDocument
        runCatching {
            val poifs = POIFSFileSystem(ByteArrayInputStream(raw))
            val oldDoc = HWPFOldDocument(poifs)
            try {
                val body = buildString {
                    val range = oldDoc.range
                    for (i in 0 until range.numParagraphs()) {
                        val clean = cleanWordText(range.getParagraph(i).text())
                        if (clean.isNotBlank()) {
                            val tag = if (i == 0 && clean.length < 90) "h1" else "p"
                            append("<$tag>${escapeHtml(clean)}</$tag>")
                        }
                    }
                }
                if (body.isNotBlank()) return body
            } finally {
                oldDoc.close()
            }
        }

        return null
    }

    private fun extractHwpfBlocks(doc: HWPFDocument, mediaOutputDir: File?): List<RichBlock> {
        val blocks = mutableListOf<RichBlock>()
        val extractedPicPaths = mutableListOf<String>()
        if (mediaOutputDir != null) {
            runCatching {
                mediaOutputDir.mkdirs()
                doc.picturesTable?.allPictures?.forEachIndexed { idx, pic ->
                    val content = pic.content
                    if (content != null && content.size in 64..18_000_000) {
                        val ext = pic.suggestFileExtension().ifBlank { "png" }.lowercase()
                        val outFile = File(mediaOutputDir, "doc_pic_${idx}_${content.size}.$ext")
                        if (!outFile.exists()) outFile.writeBytes(content)
                        extractedPicPaths.add(outFile.absolutePath)
                    }
                }
            }
        }

        val range: Range = doc.range
        val styleSheet = doc.styleSheet
        val numParas = range.numParagraphs()
        var pIdx = 0
        val tableIterator = TableIterator(range)

        while (pIdx < numParas) {
            val para = range.getParagraph(pIdx)
            if (para.isInTable && tableIterator.hasNext()) {
                val tbl = runCatching { tableIterator.next() }.getOrNull()
                if (tbl != null) {
                    val rows = mutableListOf<List<String>>()
                    for (r in 0 until tbl.numRows()) {
                        val tr = tbl.getRow(r)
                        val rowCells = mutableListOf<String>()
                        for (c in 0 until tr.numCells()) {
                            val tc = tr.getCell(c)
                            rowCells.add(cleanWordText(tc.text()))
                        }
                        if (rowCells.any { it.isNotBlank() }) rows.add(rowCells)
                    }
                    if (rows.isNotEmpty()) {
                        val maxCols = (rows.maxOfOrNull { it.size } ?: 2).coerceAtLeast(2)
                        val normalized = rows.map { r -> r + List((maxCols - r.size).coerceAtLeast(0)) { "" } }
                        blocks.add(RichBlock(kind = BlockKind.TABLE, tableRows = normalized))
                    }
                    // Advance past all paragraphs belonging to this table
                    pIdx += tbl.numParagraphs().coerceAtLeast(1)
                    continue
                }
            }

            val text = cleanWordText(para.text())
            if (text.isNotEmpty()) {
                val styleName = runCatching {
                    styleSheet?.getStyleDescription(para.styleIndex.toInt())?.name.orEmpty()
                }.getOrDefault("")
                val kind = detectParagraphKind(para, styleName, text)
                val align = when (para.justification) {
                    1 -> BlockAlign.CENTER
                    2 -> BlockAlign.END
                    3 -> BlockAlign.JUSTIFY
                    else -> BlockAlign.START
                }
                val runCount = para.numCharacterRuns()
                var boldCount = 0
                var italicCount = 0
                var underlineCount = 0
                var strikeCount = 0
                var maxFontHalfPt = 0
                var colorHex = ""
                for (r in 0 until runCount) {
                    val run = para.getCharacterRun(r)
                    if (run.isBold) boldCount++
                    if (run.isItalic) italicCount++
                    if (run.underlineCode != 0) underlineCount++
                    if (run.isStrikeThrough) strikeCount++
                    if (run.fontSize > maxFontHalfPt) maxFontHalfPt = run.fontSize
                    if (colorHex.isEmpty()) {
                        colorHex = icoColorToHex(run.color)
                    }
                }
                val baseHalfPt = when (kind) {
                    BlockKind.H1 -> 40
                    BlockKind.H2 -> 32
                    BlockKind.H3 -> 26
                    else -> 22
                }
                val deltaSp = if (maxFontHalfPt in 12..80) ((maxFontHalfPt - baseHalfPt) / 2).coerceIn(-4, 12) else 0
                val indentLvl = (para.indentFromLeft / 480).coerceIn(0, 4)

                blocks.add(
                    RichBlock(
                        kind = kind,
                        text = text,
                        isBold = runCount > 0 && boldCount * 2 >= runCount,
                        isItalic = runCount > 0 && italicCount * 2 >= runCount,
                        isUnderline = runCount > 0 && underlineCount * 2 >= runCount,
                        isStrikethrough = runCount > 0 && strikeCount * 2 >= runCount,
                        align = align,
                        textColorHex = colorHex,
                        fontSizeDeltaSp = deltaSp,
                        indentLevel = indentLvl
                    )
                )
            }
            pIdx++
        }

        // Attach extracted embedded pictures if any weren't already emitted
        extractedPicPaths.forEach { path ->
            blocks.add(RichBlock(kind = BlockKind.IMAGE, imagePath = path, align = BlockAlign.CENTER))
        }

        return blocks
    }

    private fun buildHwpfHtmlBody(doc: HWPFDocument, mediaOutputDir: File?): String {
        val picFiles = mutableListOf<String>()
        if (mediaOutputDir != null) {
            runCatching {
                mediaOutputDir.mkdirs()
                doc.picturesTable?.allPictures?.forEachIndexed { idx, pic ->
                    val content = pic.content
                    if (content != null && content.size in 64..18_000_000) {
                        val ext = pic.suggestFileExtension().ifBlank { "png" }.lowercase()
                        val outFile = File(mediaOutputDir, "doc_pic_${idx}_${content.size}.$ext")
                        if (!outFile.exists()) outFile.writeBytes(content)
                        picFiles.add(outFile.toURI().toString())
                    }
                }
            }
        }

        val sb = StringBuilder()
        val range = doc.range
        val styleSheet = doc.styleSheet
        val numParas = range.numParagraphs()
        var pIdx = 0
        val tableIterator = TableIterator(range)

        while (pIdx < numParas) {
            val para = range.getParagraph(pIdx)
            if (para.isInTable && tableIterator.hasNext()) {
                val tbl = runCatching { tableIterator.next() }.getOrNull()
                if (tbl != null) {
                    sb.append("<table class=\"doc-table\">")
                    for (r in 0 until tbl.numRows()) {
                        val tr = tbl.getRow(r)
                        sb.append("<tr>")
                        for (c in 0 until tr.numCells()) {
                            val tc = tr.getCell(c)
                            val tag = if (r == 0 && tr.isTableHeader) "th" else "td"
                            sb.append("<$tag>")
                            for (cp in 0 until tc.numParagraphs()) {
                                val cellPara = tc.getParagraph(cp)
                                val cellStyleName = runCatching {
                                    styleSheet?.getStyleDescription(cellPara.styleIndex.toInt())?.name.orEmpty()
                                }.getOrDefault("")
                                appendParagraphHtml(sb, cellPara, cellStyleName, insideTable = true)
                            }
                            sb.append("</$tag>")
                        }
                        sb.append("</tr>")
                    }
                    sb.append("</table>")
                    pIdx += tbl.numParagraphs().coerceAtLeast(1)
                    continue
                }
            }

            val styleName = runCatching {
                styleSheet?.getStyleDescription(para.styleIndex.toInt())?.name.orEmpty()
            }.getOrDefault("")
            appendParagraphHtml(sb, para, styleName, insideTable = false)
            pIdx++
        }

        picFiles.forEach { uriStr ->
            sb.append("<div class=\"doc-img-wrap\"><img src=\"${escapeHtml(uriStr)}\" alt=\"Document image\"/></div>")
        }

        return sb.toString()
    }

    private fun appendParagraphHtml(sb: StringBuilder, para: Paragraph, styleName: String, insideTable: Boolean) {
        val plain = cleanWordText(para.text())
        if (plain.isEmpty()) {
            if (!insideTable) sb.append("<p class=\"doc-empty\">&nbsp;</p>")
            return
        }
        val kind = detectParagraphKind(para, styleName, plain)
        val tag = when (kind) {
            BlockKind.H1 -> "h1"
            BlockKind.H2 -> "h2"
            BlockKind.H3 -> "h3"
            BlockKind.QUOTE -> "blockquote"
            else -> "p"
        }
        val alignCss = when (para.justification) {
            1 -> "center"
            2 -> "right"
            3 -> "justify"
            else -> "left"
        }
        val leftPt = (para.indentFromLeft / 20f).coerceIn(0f, 180f)
        val firstPt = (para.firstLineIndent / 20f).coerceIn(-36f, 72f)
        val spaceBefPt = (para.spacingBefore / 20f).coerceIn(0f, 48f)
        val spaceAftPt = (para.spacingAfter / 20f).coerceIn(2f, 48f)

        sb.append("<$tag style=\"text-align:$alignCss;margin-left:${leftPt}pt;text-indent:${firstPt}pt;margin-top:${spaceBefPt}pt;margin-bottom:${spaceAftPt}pt;\">")
        if (kind == BlockKind.BULLET) sb.append("• ")

        for (r in 0 until para.numCharacterRuns()) {
            val run = para.getCharacterRun(r)
            val runTxt = cleanWordText(run.text(), trimEnds = false)
            if (runTxt.isEmpty()) continue
            val styles = mutableListOf<String>()
            if (run.isBold) styles.add("font-weight:700")
            if (run.isItalic) styles.add("font-style:italic")
            val decos = mutableListOf<String>()
            if (run.underlineCode != 0) decos.add("underline")
            if (run.isStrikeThrough) decos.add("line-through")
            if (decos.isNotEmpty()) styles.add("text-decoration:${decos.joinToString(" ")}")
            if (run.fontSize in 12..144 && kind == BlockKind.PARAGRAPH) {
                styles.add("font-size:${run.fontSize / 2f}pt")
            }
            val hex = icoColorToHex(run.color)
            if (hex.isNotEmpty()) styles.add("color:$hex")
            if (run.fontName.isNotBlank()) {
                styles.add("font-family:'${escapeHtml(run.fontName)}',sans-serif")
            }
            if (styles.isEmpty()) {
                sb.append(escapeHtml(runTxt))
            } else {
                sb.append("<span style=\"${styles.joinToString(";")}\">${escapeHtml(runTxt)}</span>")
            }
        }
        sb.append("</$tag>")
    }

    private fun detectParagraphKind(para: Paragraph, styleName: String, text: String): BlockKind = when {
        styleName.contains("Heading 1", true) || styleName.contains("Заголовок 1", true) || styleName.equals("Title", true) -> BlockKind.H1
        styleName.contains("Heading 2", true) || styleName.contains("Заголовок 2", true) || styleName.equals("Subtitle", true) -> BlockKind.H2
        styleName.contains("Heading 3", true) || styleName.contains("Заголовок 3", true) -> BlockKind.H3
        styleName.contains("Quote", true) || styleName.contains("Цитата", true) -> BlockKind.QUOTE
        para.isInList || styleName.contains("List", true) -> BlockKind.BULLET
        text.startsWith("• ") || text.startsWith("- ") -> BlockKind.BULLET
        else -> BlockKind.PARAGRAPH
    }

    private fun icoColorToHex(ico: Int): String = when (ico) {
        2 -> "#1565C0" // Blue
        3 -> "#00838F" // Cyan
        4 -> "#2E7D32" // Green
        5 -> "#AD1457" // Magenta
        6 -> "#C62828" // Red
        7 -> "#F9A825" // Yellow
        8 -> "#FFFFFF" // White
        9 -> "#0D47A1" // Dark Blue
        10 -> "#00695C" // Dark Cyan
        11 -> "#1B5E20" // Dark Green
        12 -> "#6A1B9A" // Dark Magenta
        13 -> "#8E0000" // Dark Red
        14 -> "#827717" // Dark Yellow
        15 -> "#424242" // Dark Gray
        16 -> "#757575" // Light Gray
        else -> "" // 0=Auto, 1=Black -> inherit paper ink color
    }

    fun cleanWordText(raw: String, trimEnds: Boolean = true): String {
        if (raw.isEmpty()) return ""
        // Strip MS-DOC field codes: \u0013 <instruction> \u0014 <display> \u0015
        val sb = StringBuilder(raw.length)
        var i = 0
        var fieldDepth = 0
        var seenSeparator = false
        while (i < raw.length) {
            val ch = raw[i]
            when (ch) {
                '\u0013' -> {
                    fieldDepth++
                    seenSeparator = false
                }
                '\u0014' -> {
                    if (fieldDepth > 0) seenSeparator = true
                }
                '\u0015' -> {
                    if (fieldDepth > 0) fieldDepth--
                    seenSeparator = false
                }
                '\r' -> sb.append('\n')
                '\u0007' -> sb.append(" ")
                '\u000B' -> sb.append('\n')
                '\u0001', '\u0002', '\u0003', '\u0004', '\u0005', '\u0006',
                '\u0008', '\u000C', '\u000E', '\u000F', '\u0010', '\u0011',
                '\u0012', '\u0016', '\u0017', '\u0018', '\u0019', '\u001A',
                '\u001B', '\u001C', '\u001D', '\u001E', '\u001F', '\u0000' -> Unit
                else -> {
                    if (fieldDepth == 0 || seenSeparator) sb.append(ch)
                }
            }
            i++
        }
        val out = sb.toString()
        return if (trimEnds) out.trim() else out
    }

    // =========================================================================
    // EXCEL 97-2003 (.xls) VIA APACHE POI HSSFWorkbook
    // =========================================================================

    fun readXlsWorkbook(file: File): WorkbookData? {
        if (!file.exists() || file.length() < 128) return null
        return runCatching {
            file.inputStream().use { ins ->
                val wb = HSSFWorkbook(ins)
                val formatter = DataFormatter(Locale.US)
                val evaluator: HSSFFormulaEvaluator = wb.creationHelper.createFormulaEvaluator()
                val palette = wb.customPalette
                val sheets = mutableListOf<SheetData>()

                for (sIdx in 0 until wb.numberOfSheets) {
                    val sheet = wb.getSheetAt(sIdx)
                    val lastRow = (sheet.lastRowNum).coerceIn(5, 2500)
                    var maxCols = 4
                    for (r in 0..lastRow) {
                        val row = sheet.getRow(r) ?: continue
                        val lc = row.lastCellNum.toInt()
                        if (lc > maxCols) maxCols = lc
                    }
                    maxCols = maxCols.coerceIn(4, 64)

                    val grid = MutableList(lastRow + 1) { MutableList(maxCols) { "" } }
                    val styles = LinkedHashMap<String, CellStyle>()

                    for (r in 0..lastRow) {
                        val row = sheet.getRow(r) ?: continue
                        for (c in 0 until maxCols) {
                            val cell = row.getCell(c) ?: continue
                            val valStr = when (cell.cellTypeEnum) {
                                CellType.FORMULA -> {
                                    // Preserve formula string if simple, or evaluated formatted value
                                    runCatching { formatter.formatCellValue(cell, evaluator) }
                                        .getOrElse { "=" + cell.cellFormula }
                                }
                                else -> formatter.formatCellValue(cell)
                            }
                            grid[r][c] = valStr

                            val cs = cell.cellStyle
                            if (cs != null) {
                                val font = wb.getFontAt(cs.fontIndex)
                                val bgColor = resolveHssfColor(palette, cs.fillForegroundColorColor)
                                val txtColor = resolveHssfColor(palette, font?.getHSSFColor(wb))
                                val align = when (cs.alignmentEnum) {
                                    HorizontalAlignment.CENTER -> CellHorizontalAlign.CENTER
                                    HorizontalAlignment.RIGHT -> CellHorizontalAlign.RIGHT
                                    else -> CellHorizontalAlign.LEFT
                                }
                                val isBold = font?.bold == true
                                if (isBold || bgColor.isNotEmpty() || txtColor.isNotEmpty() || align != CellHorizontalAlign.LEFT) {
                                    styles["$r:$c"] = CellStyle(
                                        bold = isBold,
                                        textColorHex = txtColor,
                                        fillColorHex = bgColor,
                                        align = align
                                    )
                                }
                            }
                        }
                    }

                    val merged = (0 until sheet.numMergedRegions).mapNotNull { mIdx ->
                        runCatching { sheet.getMergedRegion(mIdx).formatAsString() }.getOrNull()
                    }
                    val pane = runCatching { sheet.paneInformation }.getOrNull()
                    sheets.add(
                        SheetData(
                            name = sheet.sheetName.ifBlank { "Sheet${sIdx + 1}" },
                            rows = grid,
                            boldHeader = true,
                            cellStyles = styles,
                            freezeHeaderRow = pane?.isFreezePane == true && pane.horizontalSplitTopRow > 0,
                            freezeFirstCol = pane?.isFreezePane == true && pane.verticalSplitLeftColumn > 0,
                            mergedCells = merged
                        )
                    )
                }
                wb.close()
                WorkbookData(sheets.ifEmpty { listOf(SheetData("Sheet1", List(6) { List(4) { "" } })) })
            }
        }.getOrNull()
    }

    private fun resolveHssfColor(palette: org.apache.poi.hssf.usermodel.HSSFPalette?, color: HSSFColor?): String {
        if (color == null) return ""
        val triplet = color.triplet ?: return ""
        if (triplet.size < 3) return ""
        val r = triplet[0].toInt() and 0xFF
        val g = triplet[1].toInt() and 0xFF
        val b = triplet[2].toInt() and 0xFF
        if (r == 0 && g == 0 && b == 0 && color.index.toInt() == 64) return "" // Automatic black/white index
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
