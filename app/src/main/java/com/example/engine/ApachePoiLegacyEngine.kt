package com.example.engine

import org.apache.poi.hssf.record.BOFRecord
import org.apache.poi.hssf.record.Record
import org.apache.poi.hssf.record.RecordFactory
import org.apache.poi.hssf.record.pivottable.DataItemRecord
import org.apache.poi.hssf.record.pivottable.PageItemRecord
import org.apache.poi.hssf.record.pivottable.ViewDefinitionRecord
import org.apache.poi.hssf.record.pivottable.ViewFieldsRecord
import org.apache.poi.hssf.usermodel.HSSFDateUtil
import org.apache.poi.hssf.usermodel.HSSFFormulaEvaluator
import org.apache.poi.hssf.usermodel.HSSFPalette
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.hssf.util.HSSFColor
import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.hwpf.HWPFOldDocument
import org.apache.poi.hwpf.extractor.Word6Extractor
import org.apache.poi.hwpf.extractor.WordExtractor
import org.apache.poi.hwpf.model.Colorref
import org.apache.poi.hwpf.model.ListTables
import org.apache.poi.hwpf.model.PicturesTable
import org.apache.poi.hwpf.model.StyleSheet
import org.apache.poi.hwpf.usermodel.BorderCode
import org.apache.poi.hwpf.usermodel.CharacterRun
import org.apache.poi.hwpf.usermodel.HeaderStories
import org.apache.poi.hwpf.usermodel.OfficeDrawings
import org.apache.poi.hwpf.usermodel.Paragraph
import org.apache.poi.hwpf.usermodel.Picture
import org.apache.poi.hwpf.usermodel.Range
import org.apache.poi.hwpf.usermodel.ShadingDescriptor
import org.apache.poi.hwpf.usermodel.Table
import org.apache.poi.hwpf.usermodel.TableCell
import org.apache.poi.hwpf.usermodel.TableIterator
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.DateUtil
import org.apache.poi.ss.usermodel.HorizontalAlignment
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.Calendar
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full Apache POI 3.17 engine for native binary Microsoft Office (.doc, .xls).
 * - Word 97-2003 (HWPFDocument): page geometry & margins, headers/footers (HeaderStories),
 *   footnotes/endnotes/textboxes/comments, inline pictures (PicturesTable + OfficeDrawingsMain),
 *   merged tables (colspan/rowspan/borders/shading/widths), ListTables numbering, 24-bit colors,
 *   highlights, super/subscript, and hyperlink fields with zero text loss.
 * - Word 6.0 / 95 (HWPFOldDocument + Word6Extractor) fallback.
 * - Excel 97-2003 (HSSFWorkbook): evaluated formulas, alignments, colors, merged regions, freeze panes.
 */
object ApachePoiLegacyEngine {

    data class DocRenderResult(
        val bodyHtml: String,
        val pageWidthPt: Double = 595.0,
        val isLandscape: Boolean = false,
        val marginCss: String = "36.0pt 32.0pt 36.0pt 36.0pt"
    )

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

    // =========================================================================
    // WORD (.doc) -> STRUCTURED RICH BLOCKS (EDITOR & SEARCH/AI EXTRACTION)
    // =========================================================================

    fun readDocBlocks(file: File, mediaOutputDir: File? = null): List<RichBlock>? {
        if (!file.exists() || file.length() < 128) return null
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        var encryptedDetected = false

        // 1. Word 97-2003 (HWPFDocument)
        runCatching {
            val poifs = POIFSFileSystem(ByteArrayInputStream(raw))
            val doc = HWPFDocument(poifs)
            try {
                val blocks = extractHwpfBlocks(doc, mediaOutputDir)
                if (blocks.any { it.text.isNotBlank() || it.kind == BlockKind.IMAGE || it.kind == BlockKind.TABLE }) {
                    return blocks
                }
                val extractor = WordExtractor(doc)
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

        // 2. Word 6.0 / Word 95 (HWPFOldDocument + Word6Extractor)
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
                val oldText = cleanWordText(Word6Extractor(oldDoc).text)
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

    // =========================================================================
    // WORD (.doc) -> FULL-FIDELITY HTML5/CSS3 FOR CHROMIUM WEBVIEW
    // =========================================================================

    fun readDocOriginalHtml(file: File, mediaOutputDir: File? = null): String? =
        readDocOriginalDocument(file, mediaOutputDir)?.bodyHtml

    fun readDocOriginalDocument(file: File, mediaOutputDir: File? = null): DocRenderResult? {
        if (!file.exists() || file.length() < 128) return null
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        var encryptedDetected = false

        // 1. Word 97-2003 HWPFDocument -> full fidelity styled HTML with exact geometry
        runCatching {
            val poifs = POIFSFileSystem(ByteArrayInputStream(raw))
            val doc = HWPFDocument(poifs)
            try {
                val result = buildHwpfHtmlDocument(doc, mediaOutputDir)
                if (result.bodyHtml.isNotBlank()) return result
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
            return DocRenderResult("<p><strong>Документ захищено паролем або шифруванням (.doc).</strong></p>")
        }

        // 2. Word 6.0 / Word 95 HWPFOldDocument
        runCatching {
            val poifs = POIFSFileSystem(ByteArrayInputStream(raw))
            val oldDoc = HWPFOldDocument(poifs)
            try {
                val body = buildString {
                    val range = oldDoc.range
                    for (i in 0 until range.numParagraphs()) {
                        val para = range.getParagraph(i)
                        val clean = cleanWordText(para.text())
                        if (clean.isNotBlank()) {
                            val tag = if (i == 0 && clean.length < 90) "h1" else "p"
                            val alignCss = when (para.justification) {
                                1 -> "center"
                                2 -> "right"
                                3 -> "justify"
                                else -> "left"
                            }
                            append("<$tag style=\"text-align:$alignCss;\">${escapeHtml(clean)}</$tag>")
                        }
                    }
                    if (isEmpty()) {
                        val oldText = cleanWordText(Word6Extractor(oldDoc).text)
                        oldText.split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { idx, line ->
                            val tag = if (idx == 0 && line.length < 90) "h1" else "p"
                            append("<$tag>${escapeHtml(line)}</$tag>")
                        }
                    }
                }
                if (body.isNotBlank()) return DocRenderResult(body)
            } finally {
                oldDoc.close()
            }
        }

        return null
    }

    private class HwpfRenderContext(
        val doc: HWPFDocument,
        val mediaOutputDir: File?,
        val listCounters: MutableMap<Pair<Int, Int>, Int> = HashMap(),
        val emittedImageHashes: MutableSet<String> = HashSet()
    ) {
        val styleSheet: StyleSheet? = runCatching { doc.styleSheet }.getOrNull()
        val picturesTable: PicturesTable? = runCatching { doc.picturesTable }.getOrNull()
        val listTables: ListTables? = runCatching { doc.listTables }.getOrNull()
        val officeDrawingsMain: OfficeDrawings? = runCatching { doc.officeDrawingsMain }.getOrNull()

        fun savePictureBytes(bytes: ByteArray, ext: String, prefix: String): String? {
            val outDir = mediaOutputDir ?: return null
            if (bytes.size !in 32..24_000_000) return null
            return runCatching {
                outDir.mkdirs()
                val hash = sha1Short(bytes)
                emittedImageHashes.add(hash)
                val safeExt = ext.ifBlank { "png" }.lowercase().let { if (it == "wmf" || it == "emf") return null else it }
                val outFile = File(outDir, "${prefix}_${hash}.$safeExt")
                if (!outFile.exists()) outFile.writeBytes(bytes)
                outFile.toURI().toString()
            }.getOrNull()
        }

        fun savePicturePath(bytes: ByteArray, ext: String, prefix: String): String? {
            val outDir = mediaOutputDir ?: return null
            if (bytes.size !in 32..24_000_000) return null
            return runCatching {
                outDir.mkdirs()
                val hash = sha1Short(bytes)
                emittedImageHashes.add(hash)
                val safeExt = ext.ifBlank { "png" }.lowercase().let { if (it == "wmf" || it == "emf") return null else it }
                val outFile = File(outDir, "${prefix}_${hash}.$safeExt")
                if (!outFile.exists()) outFile.writeBytes(bytes)
                outFile.absolutePath
            }.getOrNull()
        }

        fun nextListMarker(para: Paragraph): String {
            val ilfo = para.ilfo
            val ilvl = para.ilvl.coerceIn(0, 8)
            val lvlDef = runCatching { listTables?.getLevel(ilfo, ilvl) }.getOrNull()
            if (lvlDef == null) return "• "
            val nfc = lvlDef.numberFormat
            // nfc == 23 is bullet; 255 is no number
            if (nfc == 255) return ""
            if (nfc == 23) {
                val txt = lvlDef.numberText.orEmpty().trim()
                val glyph = when {
                    txt.isEmpty() || txt.first().code in 0xF000..0xF0FF -> when (ilvl % 3) {
                        0 -> "•"
                        1 -> "◦"
                        else -> "▪"
                    }
                    else -> txt
                }
                return "$glyph "
            }
            // Reset deeper sublevels when parent level increments
            listCounters.keys.filter { it.first == ilfo && it.second > ilvl }.toList().forEach {
                listCounters.remove(it)
            }
            val key = ilfo to ilvl
            val startAt = lvlDef.startAt.coerceAtLeast(1)
            val next = (listCounters[key] ?: (startAt - 1)) + 1
            listCounters[key] = next
            val formatted = when (nfc) {
                1 -> toRoman(next)
                2 -> toRoman(next).lowercase()
                3 -> toAlpha(next, upper = true)
                4 -> toAlpha(next, upper = false)
                else -> next.toString()
            }
            return "$formatted. "
        }

        private fun sha1Short(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-1").digest(bytes)
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }
    }

    private fun extractHwpfBlocks(doc: HWPFDocument, mediaOutputDir: File?): List<RichBlock> {
        val ctx = HwpfRenderContext(doc, mediaOutputDir)
        val blocks = mutableListOf<RichBlock>()

        fun processRangeForBlocks(range: Range?, prefixLabel: String = "") {
            if (range == null) return
            val numParas = range.numParagraphs()
            var pIdx = 0
            val tableIterator = runCatching { TableIterator(range) }.getOrNull()

            while (pIdx < numParas) {
                val para = range.getParagraph(pIdx)
                if (para.isInTable && tableIterator != null && tableIterator.hasNext()) {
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
                        var nextIdx = pIdx + 1
                        while (nextIdx < numParas && range.getParagraph(nextIdx).startOffset < tbl.endOffset) {
                            nextIdx++
                        }
                        pIdx = nextIdx
                        continue
                    }
                }

                if (para.pageBreakBefore()) {
                    blocks.add(RichBlock(kind = BlockKind.PAGE_BREAK))
                }

                // Extract inline pictures inside this paragraph at exact block position
                val runCount = para.numCharacterRuns()
                for (r in 0 until runCount) {
                    val run = para.getCharacterRun(r)
                    extractRunPicturePath(run, ctx, "doc_blk")?.let { picPath ->
                        blocks.add(RichBlock(kind = BlockKind.IMAGE, imagePath = picPath, align = BlockAlign.CENTER))
                    }
                }

                val text = cleanWordText(para.text())
                if (text.isNotEmpty()) {
                    val styleName = runCatching {
                        ctx.styleSheet?.getStyleDescription(para.styleIndex.toInt())?.name.orEmpty()
                    }.getOrDefault("")
                    val kind = detectParagraphKind(para, styleName, text)
                    val align = when (para.justification) {
                        1 -> BlockAlign.CENTER
                        2 -> BlockAlign.END
                        3 -> BlockAlign.JUSTIFY
                        else -> BlockAlign.START
                    }
                    var boldCount = 0
                    var italicCount = 0
                    var underlineCount = 0
                    var strikeCount = 0
                    var maxFontHalfPt = 0
                    var colorHex = ""
                    for (r in 0 until runCount) {
                        val run = para.getCharacterRun(r)
                        if (run.isVanished || run.isMarkedDeleted) continue
                        if (run.isBold) boldCount++
                        if (run.isItalic) italicCount++
                        if (run.underlineCode != 0) underlineCount++
                        if (run.isStrikeThrough || run.isDoubleStrikeThrough) strikeCount++
                        if (run.fontSize > maxFontHalfPt) maxFontHalfPt = run.fontSize
                        if (colorHex.isEmpty()) colorHex = resolveRunColorCss(run)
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
                            text = if (prefixLabel.isNotEmpty()) "$prefixLabel$text" else text,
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
        }

        // Main document story
        processRangeForBlocks(doc.range)

        // Textboxes, Footnotes, Endnotes, Comments so zero text is lost
        runCatching { doc.mainTextboxRange }.getOrNull()?.takeIf { it.text().isNotBlank() }?.let {
            processRangeForBlocks(it)
        }
        runCatching { doc.footnoteRange }.getOrNull()?.takeIf { it.text().isNotBlank() }?.let {
            processRangeForBlocks(it, "[Footnote] ")
        }
        runCatching { doc.endnoteRange }.getOrNull()?.takeIf { it.text().isNotBlank() }?.let {
            processRangeForBlocks(it, "[Endnote] ")
        }
        runCatching { doc.commentsRange }.getOrNull()?.takeIf { it.text().isNotBlank() }?.let {
            processRangeForBlocks(it, "[Comment] ")
        }

        // Fallback for unattached embedded pictures not bound to any CharacterRun
        if (mediaOutputDir != null) {
            runCatching {
                ctx.picturesTable?.allPictures?.forEachIndexed { idx, pic ->
                    val content = pic.content
                    if (content != null && content.size in 64..18_000_000) {
                        val hash = sha1ShortStatic(content)
                        if (hash !in ctx.emittedImageHashes) {
                            ctx.savePicturePath(content, pic.suggestFileExtension(), "doc_unmatched_$idx")?.let { path ->
                                blocks.add(RichBlock(kind = BlockKind.IMAGE, imagePath = path, align = BlockAlign.CENTER))
                            }
                        }
                    }
                }
            }
        }

        return blocks
    }

    private fun buildHwpfHtmlDocument(doc: HWPFDocument, mediaOutputDir: File?): DocRenderResult {
        val ctx = HwpfRenderContext(doc, mediaOutputDir)
        val sb = StringBuilder()

        // Extract exact page dimensions & margins from first Section
        var pageWidthPt = 595.0
        var isLandscape = false
        var marginCss = "36.0pt 32.0pt 36.0pt 36.0pt"
        runCatching {
            val mainRange = doc.range
            if (mainRange.numSections() > 0) {
                val sec = mainRange.getSection(0)
                val pwPt = (sec.pageWidth / 20.0).coerceIn(420.0, 1200.0)
                val phPt = (sec.pageHeight / 20.0).coerceIn(420.0, 1400.0)
                pageWidthPt = pwPt
                isLandscape = pwPt > phPt
                val mt = (sec.marginTop / 20.0).coerceIn(18.0, 110.0)
                val mr = (sec.marginRight / 20.0).coerceIn(18.0, 110.0)
                val mb = (sec.marginBottom / 20.0).coerceIn(18.0, 110.0)
                val ml = (sec.marginLeft / 20.0).coerceIn(18.0, 110.0)
                marginCss = String.format(Locale.US, "%.1fpt %.1fpt %.1fpt %.1fpt", mt, mr, mb, ml)
            }
        }

        // Running Header via HeaderStories
        val headers = runCatching { HeaderStories(doc) }.getOrNull()
        val headerSubrange = headers?.let {
            it.firstHeaderSubrange?.takeIf { r -> cleanWordText(r.text()).isNotBlank() }
                ?: it.oddHeaderSubrange?.takeIf { r -> cleanWordText(r.text()).isNotBlank() }
                ?: it.evenHeaderSubrange?.takeIf { r -> cleanWordText(r.text()).isNotBlank() }
        }
        if (headerSubrange != null) {
            val hdrSb = StringBuilder()
            renderHwpfRangeHtml(headerSubrange, ctx, hdrSb, insideTable = false)
            if (hdrSb.isNotBlank()) {
                sb.append("<div class=\"doc-running-header\">$hdrSb</div>")
            }
        }

        // Main document range
        renderHwpfRangeHtml(doc.range, ctx, sb, insideTable = false)

        // Floating Textboxes (doc.mainTextboxRange)
        runCatching { doc.mainTextboxRange }.getOrNull()?.takeIf { cleanWordText(it.text()).isNotBlank() }?.let { tbRange ->
            val tbSb = StringBuilder()
            renderHwpfRangeHtml(tbRange, ctx, tbSb, insideTable = false)
            if (tbSb.isNotBlank()) {
                sb.append("<div class=\"doc-textbox\">$tbSb</div>")
            }
        }

        // Fallback for any floating Escher OfficeDrawings not linked inline
        runCatching {
            ctx.officeDrawingsMain?.officeDrawings?.forEachIndexed { idx, drawing ->
                val picBytes = drawing.pictureData
                if (picBytes != null && picBytes.size in 64..18_000_000) {
                    val hash = sha1ShortStatic(picBytes)
                    if (hash !in ctx.emittedImageHashes) {
                        val ext = guessImageExtension(picBytes)
                        ctx.savePictureBytes(picBytes, ext, "doc_escher_$idx")?.let { uri ->
                            sb.append("<div class=\"doc-img-wrap\"><img src=\"${escapeHtml(uri)}\" alt=\"Document drawing\"/></div>")
                        }
                    }
                }
            }
        }

        // Fallback for any unattached pictures in PicturesTable
        runCatching {
            ctx.picturesTable?.allPictures?.forEachIndexed { idx, pic ->
                val content = pic.content
                if (content != null && content.size in 64..18_000_000) {
                    val hash = sha1ShortStatic(content)
                    if (hash !in ctx.emittedImageHashes) {
                        ctx.savePictureBytes(content, pic.suggestFileExtension(), "doc_pic_$idx")?.let { uri ->
                            sb.append("<div class=\"doc-img-wrap\"><img src=\"${escapeHtml(uri)}\" alt=\"Document image\"/></div>")
                        }
                    }
                }
            }
        }

        // Footnotes & Endnotes & Comments
        val footnotesSb = StringBuilder()
        runCatching { doc.footnoteRange }.getOrNull()?.takeIf { cleanWordText(it.text()).isNotBlank() }?.let {
            renderHwpfRangeHtml(it, ctx, footnotesSb, insideTable = false)
        }
        runCatching { doc.endnoteRange }.getOrNull()?.takeIf { cleanWordText(it.text()).isNotBlank() }?.let {
            renderHwpfRangeHtml(it, ctx, footnotesSb, insideTable = false)
        }
        runCatching { doc.commentsRange }.getOrNull()?.takeIf { cleanWordText(it.text()).isNotBlank() }?.let {
            renderHwpfRangeHtml(it, ctx, footnotesSb, insideTable = false)
        }
        if (footnotesSb.isNotBlank()) {
            sb.append("<div class=\"doc-notes-section\"><div class=\"doc-notes-title\">Виноски та примітки</div>$footnotesSb</div>")
        }

        // Running Footer via HeaderStories
        val footerSubrange = headers?.let {
            it.firstFooterSubrange?.takeIf { r -> cleanWordText(r.text()).isNotBlank() }
                ?: it.oddFooterSubrange?.takeIf { r -> cleanWordText(r.text()).isNotBlank() }
                ?: it.evenFooterSubrange?.takeIf { r -> cleanWordText(r.text()).isNotBlank() }
        }
        if (footerSubrange != null) {
            val ftrSb = StringBuilder()
            renderHwpfRangeHtml(footerSubrange, ctx, ftrSb, insideTable = false)
            if (ftrSb.isNotBlank()) {
                sb.append("<div class=\"doc-running-footer\">$ftrSb</div>")
            }
        }

        return DocRenderResult(
            bodyHtml = sb.toString(),
            pageWidthPt = pageWidthPt,
            isLandscape = isLandscape,
            marginCss = marginCss
        )
    }

    private fun renderHwpfRangeHtml(
        range: Range,
        ctx: HwpfRenderContext,
        sb: StringBuilder,
        insideTable: Boolean
    ) {
        val numParas = range.numParagraphs()
        var pIdx = 0
        val tableIterator = runCatching { TableIterator(range) }.getOrNull()

        while (pIdx < numParas) {
            val para = range.getParagraph(pIdx)
            if (para.isInTable && tableIterator != null && tableIterator.hasNext()) {
                val tbl = runCatching { tableIterator.next() }.getOrNull()
                if (tbl != null) {
                    renderHwpfTableHtml(tbl, ctx, sb)
                    // Offset-safe advance so trailing paragraphs and nested tables never get skipped or duplicated
                    var nextIdx = pIdx + 1
                    while (nextIdx < numParas && range.getParagraph(nextIdx).startOffset < tbl.endOffset) {
                        nextIdx++
                    }
                    pIdx = nextIdx
                    continue
                }
            }

            if (para.pageBreakBefore() && !insideTable) {
                sb.append("<div class=\"doc-page-break\"><span>Нова сторінка</span></div>")
            }

            val styleName = runCatching {
                ctx.styleSheet?.getStyleDescription(para.styleIndex.toInt())?.name.orEmpty()
            }.getOrDefault("")
            appendParagraphHtml(sb, para, styleName, ctx, insideTable = insideTable)
            pIdx++
        }
    }

    private fun renderHwpfTableHtml(tbl: Table, ctx: HwpfRenderContext, sb: StringBuilder) {
        val rowCount = tbl.numRows()
        if (rowCount <= 0) return

        // Pre-compute vertical merge rowspans across rows
        val rowsCells = ArrayList<List<TableCell>>(rowCount)
        var maxWidthRowIdx = 0
        var maxColsCount = 0
        for (r in 0 until rowCount) {
            val tr = tbl.getRow(r)
            val list = (0 until tr.numCells()).map { c -> tr.getCell(c) }
            rowsCells.add(list)
            if (list.size > maxColsCount) {
                maxColsCount = list.size
                maxWidthRowIdx = r
            }
        }

        // Compute column widths from the widest row
        val colWidthsPt = rowsCells.getOrNull(maxWidthRowIdx)?.map { tc ->
            (tc.width / 20.0).coerceAtLeast(24.0)
        }.orEmpty()
        val totalW = colWidthsPt.sum()

        sb.append("<div class=\"doc-table-scroll\"><table class=\"doc-table\">")
        if (colWidthsPt.isNotEmpty() && totalW > 20.0) {
            sb.append("<colgroup>")
            colWidthsPt.forEach { w ->
                val pct = (w / totalW * 100.0).coerceIn(3.0, 95.0)
                sb.append(String.format(Locale.US, "<col style=\"width:%.2f%%;\"/>", pct))
            }
            sb.append("</colgroup>")
        }

        for (r in 0 until rowCount) {
            val tr = tbl.getRow(r)
            val cells = rowsCells[r]
            val rowHPt = (tr.rowHeight / 20.0).takeIf { it > 4.0 }
            val trStyle = if (rowHPt != null) String.format(Locale.US, " style=\"min-height:%.1fpt;\"", rowHPt) else ""
            sb.append("<tr$trStyle>")

            var c = 0
            while (c < cells.size) {
                val tc = cells[c]
                // Skip horizontal merge continuation cells
                if (tc.isMerged && !tc.isFirstMerged) {
                    c++
                    continue
                }
                // Skip vertical merge continuation cells
                if (tc.isVerticallyMerged && !tc.isFirstVerticallyMerged) {
                    c++
                    continue
                }

                // Compute horizontal colspan
                var colSpan = 1
                if (tc.isFirstMerged) {
                    var nextC = c + 1
                    while (nextC < cells.size && cells[nextC].isMerged && !cells[nextC].isFirstMerged) {
                        colSpan++
                        nextC++
                    }
                }

                // Compute vertical rowspan (match by leftEdge if available, else column index)
                var rowSpan = 1
                if (tc.isFirstVerticallyMerged) {
                    val leftEdge = tc.leftEdge
                    var nextR = r + 1
                    while (nextR < rowCount) {
                        val candidate = rowsCells[nextR].firstOrNull { kotlin.math.abs(it.leftEdge - leftEdge) < 40 }
                            ?: rowsCells[nextR].getOrNull(c)
                        if (candidate != null && candidate.isVerticallyMerged && !candidate.isFirstVerticallyMerged) {
                            rowSpan++
                            nextR++
                        } else {
                            break
                        }
                    }
                }

                val cCss = StringBuilder()
                val vAlignCss = when (tc.vertAlign.toInt()) {
                    1 -> "middle"
                    2 -> "bottom"
                    else -> "top"
                }
                cCss.append("vertical-align:$vAlignCss;")

                // Cell shading
                val cellBg = resolveShadingColorCss(runCatching { tc.descriptor?.shd }.getOrNull())
                if (!cellBg.isNullOrEmpty()) {
                    cCss.append("background-color:$cellBg;")
                }

                // Cell borders
                appendBorderCss(cCss, "top", tc.brcTop ?: tr.topBorder)
                appendBorderCss(cCss, "right", tc.brcRight ?: tr.rightBorder)
                appendBorderCss(cCss, "bottom", tc.brcBottom ?: tr.bottomBorder)
                appendBorderCss(cCss, "left", tc.brcLeft ?: tr.leftBorder)

                // Cell padding
                val desc = runCatching { tc.descriptor }.getOrNull()
                if (desc != null) {
                    val padT = (desc.wCellPaddingTop / 20.0).takeIf { it in 1.0..24.0 }
                    val padR = (desc.wCellPaddingRight / 20.0).takeIf { it in 1.0..24.0 }
                    val padB = (desc.wCellPaddingBottom / 20.0).takeIf { it in 1.0..24.0 }
                    val padL = (desc.wCellPaddingLeft / 20.0).takeIf { it in 1.0..24.0 }
                    if (padT != null || padR != null || padB != null || padL != null) {
                        cCss.append(
                            String.format(
                                Locale.US,
                                "padding:%.1fpt %.1fpt %.1fpt %.1fpt;",
                                padT ?: 4.0, padR ?: 6.0, padB ?: 4.0, padL ?: 6.0
                            )
                        )
                    }
                }

                val tag = if (r == 0 && tr.isTableHeader) "th" else "td"
                val spanAttrs = buildString {
                    if (colSpan > 1) append(" colspan=\"$colSpan\"")
                    if (rowSpan > 1) append(" rowspan=\"$rowSpan\"")
                }
                sb.append("<$tag$spanAttrs style=\"$cCss\">")
                for (cp in 0 until tc.numParagraphs()) {
                    val cellPara = tc.getParagraph(cp)
                    val cellStyleName = runCatching {
                        ctx.styleSheet?.getStyleDescription(cellPara.styleIndex.toInt())?.name.orEmpty()
                    }.getOrDefault("")
                    appendParagraphHtml(sb, cellPara, cellStyleName, ctx, insideTable = true)
                }
                sb.append("</$tag>")
                c++
            }
            sb.append("</tr>")
        }
        sb.append("</table></div>")
    }

    private fun appendParagraphHtml(
        sb: StringBuilder,
        para: Paragraph,
        styleName: String,
        ctx: HwpfRenderContext,
        insideTable: Boolean
    ) {
        val rawParaText = para.text()
        val hasExplicitPageBreak = rawParaText.contains('\u000C')
        val plain = cleanWordText(rawParaText)

        // Check if paragraph contains inline images or drawings even when plain text is empty
        val runCount = para.numCharacterRuns()
        var hasInlineImage = false
        for (r in 0 until runCount) {
            val run = para.getCharacterRun(r)
            if (ctx.picturesTable?.hasPicture(run) == true || ctx.picturesTable?.hasEscherPicture(run) == true) {
                hasInlineImage = true
                break
            }
        }

        if (plain.isEmpty() && !hasInlineImage) {
            if (hasExplicitPageBreak && !insideTable) {
                sb.append("<div class=\"doc-page-break\"><span>Розрив сторінки</span></div>")
            } else if (!insideTable) {
                sb.append("<p class=\"doc-empty\">&nbsp;</p>")
            }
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
        val leftPt = (para.indentFromLeft / 20.0).coerceIn(0.0, 180.0)
        val rightPt = (para.indentFromRight / 20.0).coerceIn(0.0, 140.0)
        val firstPt = (para.firstLineIndent / 20.0).coerceIn(-36.0, 72.0)
        val spaceBefPt = (para.spacingBefore / 20.0).coerceIn(0.0, 48.0)
        val spaceAftPt = (para.spacingAfter / 20.0).coerceIn(2.0, 48.0)

        val pCss = StringBuilder()
        pCss.append("text-align:$alignCss;")
        if (leftPt > 0.5) pCss.append(String.format(Locale.US, "margin-left:%.1fpt;", leftPt))
        if (rightPt > 0.5) pCss.append(String.format(Locale.US, "margin-right:%.1fpt;", rightPt))
        if (kotlin.math.abs(firstPt) > 0.5 && !para.isInList) pCss.append(String.format(Locale.US, "text-indent:%.1fpt;", firstPt))
        if (spaceBefPt > 0.5) pCss.append(String.format(Locale.US, "margin-top:%.1fpt;", spaceBefPt))
        pCss.append(String.format(Locale.US, "margin-bottom:%.1fpt;", spaceAftPt))

        resolveShadingColorCss(runCatching { para.shading }.getOrNull())?.let { bg ->
            pCss.append("background-color:$bg;padding:5pt 8pt;border-radius:4pt;")
        }
        para.leftBorder?.takeIf { !it.isEmpty && it.borderType != 0 }?.let { b ->
            appendBorderCss(pCss, "left", b)
            pCss.append("padding-left:8pt;")
        }
        para.bottomBorder?.takeIf { !it.isEmpty && it.borderType != 0 }?.let { b ->
            appendBorderCss(pCss, "bottom", b)
            pCss.append("padding-bottom:3pt;")
        }

        val isList = para.isInList || kind == BlockKind.BULLET
        val marker = if (para.isInList) ctx.nextListMarker(para) else if (kind == BlockKind.BULLET) "• " else ""
        val clsAttr = if (isList) " class=\"doc-list-p\"" else ""

        sb.append("<$tag$clsAttr style=\"$pCss\">")
        if (marker.isNotEmpty() && !plain.startsWith(marker.trim())) {
            sb.append("<span class=\"doc-list-marker\">${escapeHtml(marker.trim())}</span>")
        }

        // State machine for Word HYPERLINK / field sequences across CharacterRuns
        var fieldDepth = 0
        var inFieldInstruction = false
        var seenFieldSeparator = false
        val fieldInstrBuf = StringBuilder()
        var currentHyperlinkUrl: String? = null

        for (r in 0 until runCount) {
            val run = para.getCharacterRun(r)

            // Emit inline image at exact run position
            extractRunPictureHtml(run, ctx)?.let { imgHtml ->
                sb.append(imgHtml)
            }

            if (run.isVanished || run.isMarkedDeleted) continue

            // Handle Word symbol character (<w:sym> equivalent)
            if (run.isSymbol) {
                val symCh = run.symbolCharacter
                if (symCh.code >= 0x20) {
                    sb.append(escapeHtml(symCh.toString()))
                }
                continue
            }

            val rawRunTxt = run.text()
            val cleanedBuf = StringBuilder()
            var i = 0
            while (i < rawRunTxt.length) {
                val ch = rawRunTxt[i]
                when (ch) {
                    '\u0013' -> {
                        // Flush any text before field starts
                        if (cleanedBuf.isNotEmpty()) {
                            appendStyledRunSpan(sb, cleanedBuf.toString(), run, kind, currentHyperlinkUrl)
                            cleanedBuf.clear()
                        }
                        fieldDepth++
                        inFieldInstruction = true
                        seenFieldSeparator = false
                        fieldInstrBuf.clear()
                    }
                    '\u0014' -> {
                        if (fieldDepth > 0) {
                            inFieldInstruction = false
                            seenFieldSeparator = true
                            val instr = fieldInstrBuf.toString().trim()
                            val hrefMatch = Regex("HYPERLINK\\s+\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(instr)
                            if (hrefMatch != null) {
                                currentHyperlinkUrl = hrefMatch.groupValues[1]
                            }
                        }
                    }
                    '\u0015' -> {
                        if (cleanedBuf.isNotEmpty()) {
                            appendStyledRunSpan(sb, cleanedBuf.toString(), run, kind, currentHyperlinkUrl)
                            cleanedBuf.clear()
                        }
                        if (fieldDepth > 0) fieldDepth--
                        if (fieldDepth == 0) {
                            inFieldInstruction = false
                            seenFieldSeparator = false
                            currentHyperlinkUrl = null
                        }
                    }
                    '\r', '\u0007', '\u000C' -> Unit
                    '\u000B' -> cleanedBuf.append('\n')
                    else -> {
                        if (ch.code >= 0x20 || ch == '\t') {
                            if (inFieldInstruction) {
                                fieldInstrBuf.append(ch)
                            } else if (fieldDepth == 0 || seenFieldSeparator) {
                                cleanedBuf.append(ch)
                            }
                        }
                    }
                }
                i++
            }
            if (cleanedBuf.isNotEmpty()) {
                appendStyledRunSpan(sb, cleanedBuf.toString(), run, kind, currentHyperlinkUrl)
            }
        }
        sb.append("</$tag>")

        if (hasExplicitPageBreak && !insideTable) {
            sb.append("<div class=\"doc-page-break\"><span>Розрив сторінки</span></div>")
        }
    }

    private fun appendStyledRunSpan(
        sb: StringBuilder,
        text: String,
        run: CharacterRun,
        kind: BlockKind,
        hyperlinkUrl: String?
    ) {
        if (text.isEmpty()) return
        val styles = mutableListOf<String>()
        if (run.isBold) styles.add("font-weight:700")
        if (run.isItalic) styles.add("font-style:italic")
        val decos = mutableListOf<String>()
        if (run.underlineCode != 0 || !hyperlinkUrl.isNullOrBlank()) decos.add("underline")
        if (run.isStrikeThrough || run.isDoubleStrikeThrough) decos.add("line-through")
        if (decos.isNotEmpty()) styles.add("text-decoration:${decos.joinToString(" ")}")
        if (run.isCapitalized) styles.add("text-transform:uppercase")
        if (run.isSmallCaps) styles.add("font-variant:small-caps")

        if (run.fontSize in 12..144 && (kind == BlockKind.PARAGRAPH || run.fontSize >= 28)) {
            styles.add(String.format(Locale.US, "font-size:%.1fpt", run.fontSize / 2.0))
        }

        val hex = resolveRunColorCss(run)
        if (hex.isNotEmpty()) {
            styles.add("color:$hex")
        } else if (!hyperlinkUrl.isNullOrBlank()) {
            styles.add("color:#1565C0")
        }

        if (run.isHighlighted) {
            val hiHex = icoHighlightToCss(run.highlightedColor.toInt() and 0xFF)
            if (hiHex.isNotEmpty()) {
                styles.add("background-color:$hiHex;padding:0 2px;border-radius:2px")
            }
        }

        if (run.fontName.isNotBlank()) {
            styles.add("font-family:'${escapeHtml(run.fontName)}',var(--doc-font),sans-serif")
        }

        val escaped = escapeHtml(text).replace("\n", "<br/>").replace("\t", "&emsp;&emsp;")
        val wrappedVert = when (run.subSuperScriptIndex.toInt()) {
            1 -> "<sup>$escaped</sup>"
            2 -> "<sub>$escaped</sub>"
            else -> escaped
        }
        val span = if (styles.isEmpty()) {
            wrappedVert
        } else {
            "<span style=\"${styles.joinToString(";")}\">$wrappedVert</span>"
        }
        if (!hyperlinkUrl.isNullOrBlank()) {
            sb.append("<a href=\"#\" title=\"${escapeHtml(hyperlinkUrl)}\" style=\"color:inherit;\">$span</a>")
        } else {
            sb.append(span)
        }
    }

    private fun extractRunPicturePath(run: CharacterRun, ctx: HwpfRenderContext, prefix: String): String? {
        val pt = ctx.picturesTable ?: return null
        val pic: Picture? = runCatching {
            when {
                pt.hasPicture(run) -> pt.extractPicture(run, true)
                pt.hasEscherPicture(run) -> pt.extractPicture(run, true)
                else -> null
            }
        }.getOrNull()
        if (pic != null) {
            val bytes = pic.content
            if (bytes != null && bytes.size in 32..24_000_000) {
                return ctx.savePicturePath(bytes, pic.suggestFileExtension(), prefix)
            }
        }
        val drawing = runCatching { ctx.officeDrawingsMain?.getOfficeDrawingAt(run.startOffset) }.getOrNull()
        val dBytes = drawing?.pictureData
        if (dBytes != null && dBytes.size in 32..24_000_000) {
            return ctx.savePicturePath(dBytes, guessImageExtension(dBytes), "${prefix}_draw")
        }
        return null
    }

    private fun extractRunPictureHtml(run: CharacterRun, ctx: HwpfRenderContext): String? {
        val pt = ctx.picturesTable ?: return null
        val pic: Picture? = runCatching {
            when {
                pt.hasPicture(run) || pt.hasEscherPicture(run) -> pt.extractPicture(run, true)
                else -> null
            }
        }.getOrNull()
        if (pic != null) {
            val bytes = pic.content
            if (bytes != null && bytes.size in 32..24_000_000) {
                val uri = ctx.savePictureBytes(bytes, pic.suggestFileExtension(), "doc_inline") ?: return null
                val scaleX = if (pic.horizontalScalingFactor > 0) pic.horizontalScalingFactor / 1000.0 else 1.0
                val widthPt = if (pic.dxaGoal > 0) (pic.dxaGoal * scaleX) / 20.0 else (pic.width * 0.75)
                val styleAttr = if (widthPt in 16.0..540.0) {
                    String.format(Locale.US, "width:%.1fpt;max-width:100%%;height:auto;", widthPt)
                } else {
                    "max-width:100%;height:auto;"
                }
                return "<span class=\"doc-img-inline\"><img src=\"${escapeHtml(uri)}\" style=\"$styleAttr\" alt=\"Image\"/></span>"
            }
        }
        val drawing = runCatching { ctx.officeDrawingsMain?.getOfficeDrawingAt(run.startOffset) }.getOrNull()
        val dBytes = drawing?.pictureData
        if (dBytes != null && dBytes.size in 32..24_000_000) {
            val uri = ctx.savePictureBytes(dBytes, guessImageExtension(dBytes), "doc_draw_inline") ?: return null
            return "<span class=\"doc-img-inline\"><img src=\"${escapeHtml(uri)}\" style=\"max-width:100%;height:auto;\" alt=\"Drawing\"/></span>"
        }
        return null
    }

    private fun resolveRunColorCss(run: CharacterRun): String {
        val ico24 = runCatching { run.ico24 }.getOrDefault(-1)
        if (ico24 != -1 && ico24 != 0xFF000000.toInt() && (ico24 and 0x00FFFFFF) != 0) {
            // Word Colorref is 0x00BBGGRR
            val r = ico24 and 0xFF
            val g = (ico24 shr 8) and 0xFF
            val b = (ico24 shr 16) and 0xFF
            return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
        }
        return icoColorToHex(run.color)
    }

    private fun resolveShadingColorCss(shd: ShadingDescriptor?): String? {
        if (shd == null || shd.isEmpty) return null
        val back: Colorref? = runCatching { shd.cvBack }.getOrNull()
        if (back != null && !back.isEmpty) {
            val v = back.value
            if (v != -1 && v != 0xFF000000.toInt()) {
                val r = v and 0xFF
                val g = (v shr 8) and 0xFF
                val b = (v shr 16) and 0xFF
                if (!(r == 255 && g == 255 && b == 255)) {
                    return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
                }
            }
        }
        return null
    }

    private fun appendBorderCss(sb: StringBuilder, side: String, brc: BorderCode?) {
        if (brc == null) return
        if (brc.isEmpty || brc.borderType == 0 || brc.borderType == 255) {
            sb.append("border-$side:none;")
            return
        }
        val widthPt = (brc.lineWidth / 8.0).coerceIn(0.6, 4.0)
        val color = icoColorToHex(brc.color.toInt()).ifEmpty { "#8A857E" }
        val style = when (brc.borderType) {
            6 -> "dotted"
            7, 8, 9 -> "dashed"
            3 -> "double"
            else -> "solid"
        }
        sb.append(String.format(Locale.US, "border-$side:%.1fpt %s %s;", widthPt, style, color))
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

    private fun icoHighlightToCss(ico: Int): String = when (ico) {
        2 -> "#BBDEFB"
        3 -> "#B2EBF2"
        4 -> "#B9F6CA"
        5 -> "#F8BBD0"
        6 -> "#FFCDD2"
        7 -> "#FFF59D"
        9 -> "#90CAF9"
        10 -> "#80DEEA"
        11 -> "#A5D6A7"
        12 -> "#CE93D8"
        13 -> "#EF9A9A"
        14 -> "#FFE082"
        15, 16 -> "#E0E0E0"
        else -> ""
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
        val pivotsBySheet = extractBiff8PivotTablesBySheet(file)
        return runCatching {
            file.inputStream().use { ins ->
                val wb = HSSFWorkbook(ins)
                val formatter = DataFormatter(Locale.US)
                val evaluator: HSSFFormulaEvaluator = wb.creationHelper.createFormulaEvaluator()
                val palette = wb.customPalette
                val sheets = mutableListOf<SheetData>()

                val namedRanges = LinkedHashMap<String, String>()
                for (nIdx in 0 until wb.numberOfNames) {
                    val hName = runCatching { wb.getNameAt(nIdx) }.getOrNull() ?: continue
                    if (!hName.isDeleted && !hName.isFunctionName) {
                        val nKey = hName.nameName.orEmpty().trim()
                        val refers = runCatching { hName.refersToFormula }.getOrNull().orEmpty().trim()
                        if (nKey.isNotEmpty() && !nKey.startsWith("_xlnm.", true) && refers.isNotEmpty() && !refers.startsWith("#REF!", true)) {
                            namedRanges[nKey] = refers
                        }
                    }
                }

                for (sIdx in 0 until wb.numberOfSheets) {
                    val sheet = wb.getSheetAt(sIdx)
                    val scanLastRow = sheet.lastRowNum.coerceIn(0, 10_000)
                    var actualMaxRow = 5
                    var actualMaxCol = 3
                    val sparseRows = LinkedHashMap<Int, MutableMap<Int, String>>()
                    val styles = LinkedHashMap<String, CellStyle>()
                    val cachedValues = LinkedHashMap<String, String>()
                    val cellFormulas = LinkedHashMap<String, String>()

                    for (r in 0..scanLastRow) {
                        val row = sheet.getRow(r) ?: continue
                        val lc = row.lastCellNum.toInt().coerceAtMost(256)
                        if (lc <= 0) continue
                        for (c in 0 until lc) {
                            val cell = row.getCell(c) ?: continue
                            var valStr = ""
                            var cachedStr = ""
                            var formulaStr: String? = null

                            when (cell.cellTypeEnum) {
                                CellType.FORMULA -> {
                                    val rawFormula = runCatching { cell.cellFormula.orEmpty().trim() }.getOrDefault("")
                                    val evaluated = evaluateHssfFormulaSafely(cell, formatter, evaluator)
                                    cachedStr = evaluated
                                    if (rawFormula.isNotEmpty()) {
                                        val eqFormula = "=$rawFormula"
                                        formulaStr = eqFormula
                                        valStr = eqFormula
                                    } else {
                                        valStr = evaluated
                                    }
                                }
                                CellType.NUMERIC -> {
                                    valStr = if (runCatching { HSSFDateUtil.isCellDateFormatted(cell) }.getOrDefault(false)) {
                                        formatHssfDateCell(cell)
                                    } else {
                                        formatter.formatCellValue(cell)
                                    }
                                }
                                else -> {
                                    valStr = formatter.formatCellValue(cell)
                                }
                            }

                            if (cachedStr.isNotEmpty()) {
                                cachedValues["$r:$c"] = cachedStr
                            }
                            if (!formulaStr.isNullOrEmpty()) {
                                cellFormulas["$r:$c"] = formulaStr
                            }
                            if (valStr.isNotEmpty()) {
                                sparseRows.getOrPut(r) { LinkedHashMap() }[c] = valStr
                                if (r > actualMaxRow) actualMaxRow = r
                                if (c > actualMaxCol) actualMaxCol = c
                            }

                            val cs = cell.cellStyle
                            if (cs != null) {
                                val font = wb.getFontAt(cs.fontIndex)
                                val bgColor = resolveHssfColor(palette, cs.fillForegroundColorColor)
                                val txtColor = resolveHssfColor(palette, font?.getHSSFColor(wb))
                                val align = when (cs.alignmentEnum) {
                                    HorizontalAlignment.CENTER -> CellHorizontalAlign.CENTER
                                    HorizontalAlignment.RIGHT -> CellHorizontalAlign.RIGHT
                                    HorizontalAlignment.LEFT -> CellHorizontalAlign.LEFT
                                    else -> CellHorizontalAlign.AUTO
                                }
                                val isBold = font?.bold == true
                                val isItalic = font?.italic == true
                                val fmtStr = runCatching { cs.dataFormatString.orEmpty() }.getOrDefault("")
                                val numFmt = when {
                                    "%" in fmtStr -> CellNumberFormat.PERCENT
                                    "₴" in fmtStr || "UAH" in fmtStr -> CellNumberFormat.CURRENCY_UAH
                                    "$" in fmtStr || "USD" in fmtStr -> CellNumberFormat.CURRENCY_USD
                                    "0.00" in fmtStr -> CellNumberFormat.NUMBER
                                    "#,##0" in fmtStr -> CellNumberFormat.INTEGER
                                    else -> CellNumberFormat.AUTO
                                }
                                if (isBold || isItalic || bgColor.isNotEmpty() || txtColor.isNotEmpty() ||
                                    align != CellHorizontalAlign.AUTO || numFmt != CellNumberFormat.AUTO
                                ) {
                                    styles["$r:$c"] = CellStyle(
                                        bold = isBold,
                                        italic = isItalic,
                                        textColorHex = txtColor,
                                        fillColorHex = bgColor,
                                        align = align,
                                        numberFormat = numFmt
                                    )
                                }
                            }
                        }
                    }

                    val colWidthsPx = LinkedHashMap<Int, Int>()
                    for (c in 0..actualMaxCol) {
                        val widthUnits = runCatching { sheet.getColumnWidth(c) }.getOrDefault(0)
                        if (widthUnits > 0 && widthUnits != sheet.defaultColumnWidth * 256) {
                            val chars = widthUnits / 256.0
                            val px = (chars * 8.0 + 12.0).roundToInt()
                            colWidthsPx[c] = px.coerceIn(72, 260)
                        }
                    }

                    val grid = (0..actualMaxRow).map { r ->
                        val rowMap = sparseRows[r]
                        (0..actualMaxCol).map { c -> rowMap?.get(c).orEmpty() }
                    }

                    val merged = (0 until sheet.numMergedRegions).mapNotNull { mIdx ->
                        runCatching { sheet.getMergedRegion(mIdx).formatAsString() }.getOrNull()
                    }
                    val pane = runCatching { sheet.paneInformation }.getOrNull()
                    val sheetPivots = pivotsBySheet[sIdx].orEmpty()
                    sheets.add(
                        SheetData(
                            name = sheet.sheetName.ifBlank { "Sheet${sIdx + 1}" },
                            rows = grid,
                            boldHeader = true,
                            cellStyles = styles,
                            freezeHeaderRow = pane?.isFreezePane == true && pane.horizontalSplitTopRow > 0,
                            freezeFirstCol = pane?.isFreezePane == true && pane.verticalSplitLeftColumn > 0,
                            mergedCells = merged,
                            cachedValues = cachedValues,
                            cellFormulas = cellFormulas,
                            colWidthsPx = colWidthsPx,
                            pivotTables = sheetPivots
                        )
                    )
                }
                wb.close()
                WorkbookData(
                    sheets = sheets.ifEmpty { listOf(SheetData("Sheet1", List(6) { List(4) { "" } })) },
                    namedRanges = namedRanges
                )
            }
        }.getOrNull()
    }

    private fun evaluateHssfFormulaSafely(
        cell: Cell,
        formatter: DataFormatter,
        evaluator: HSSFFormulaEvaluator
    ): String {
        val evaluated = runCatching { formatter.formatCellValue(cell, evaluator) }.getOrNull()
        if (!evaluated.isNullOrBlank()) return evaluated
        return runCatching {
            when (cell.cachedFormulaResultTypeEnum) {
                CellType.NUMERIC -> {
                    if (HSSFDateUtil.isCellDateFormatted(cell)) formatHssfDateCell(cell)
                    else ExcelProEngine.formatDouble(cell.numericCellValue)
                }
                CellType.STRING -> cell.stringCellValue.orEmpty()
                CellType.BOOLEAN -> if (cell.booleanCellValue) "TRUE" else "FALSE"
                else -> ""
            }
        }.getOrDefault("")
    }

    private fun formatHssfDateCell(cell: Cell): String {
        val serial = runCatching { cell.numericCellValue }.getOrNull() ?: return ""
        val cal = runCatching { DateUtil.getJavaCalendar(serial) }.getOrNull()
            ?: return ExcelProEngine.excelSerialToIsoDate(serial)
        val base = String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
        val hh = cal.get(Calendar.HOUR_OF_DAY)
        val mm = cal.get(Calendar.MINUTE)
        return if (hh != 0 || mm != 0) String.format(Locale.US, "%s %02d:%02d", base, hh, mm) else base
    }

    private fun extractBiff8PivotTablesBySheet(file: File): Map<Int, List<NativePivotTableInfo>> {
        val out = LinkedHashMap<Int, MutableList<NativePivotTableInfo>>()
        runCatching {
            file.inputStream().use { ins ->
                val poifs = POIFSFileSystem(ins)
                try {
                    val streamName = when {
                        poifs.root.hasEntry("Workbook") -> "Workbook"
                        poifs.root.hasEntry("Book") -> "Book"
                        else -> null
                    } ?: return out
                    poifs.root.createDocumentInputStream(streamName).use { dis ->
                        val records: List<Record> = RecordFactory.createRecords(dis)
                        var currentSheetIdx = -1
                        var curName = ""
                        var curRef = ""
                        var curDataCaption = ""
                        var inPivot = false
                        var fieldCursor = 0
                        val rowFields = mutableListOf<String>()
                        val colFields = mutableListOf<String>()
                        val pageFields = mutableListOf<String>()
                        val dataFields = mutableListOf<String>()
                        val rowIdx = mutableListOf<Int>()
                        val colIdx = mutableListOf<Int>()
                        val dataIdx = mutableListOf<Int>()
                        var agg = PivotAggregation.SUM

                        fun flushPivot() {
                            if (!inPivot || currentSheetIdx < 0) return
                            out.getOrPut(currentSheetIdx) { mutableListOf() }.add(
                                NativePivotTableInfo(
                                    name = curName.ifBlank { "PivotTable" },
                                    ref = curRef,
                                    rowFields = rowFields.toList(),
                                    columnFields = colFields.toList(),
                                    dataFields = if (dataFields.isNotEmpty()) dataFields.toList()
                                    else listOfNotNull(curDataCaption.takeIf { it.isNotBlank() }),
                                    pageFields = pageFields.toList(),
                                    rowFieldIndices = rowIdx.toList(),
                                    colFieldIndices = colIdx.toList(),
                                    dataFieldIndices = dataIdx.toList(),
                                    aggregation = agg
                                )
                            )
                            inPivot = false
                            rowFields.clear()
                            colFields.clear()
                            pageFields.clear()
                            dataFields.clear()
                            rowIdx.clear()
                            colIdx.clear()
                            dataIdx.clear()
                            agg = PivotAggregation.SUM
                        }

                        for (rec in records) {
                            when (rec) {
                                is BOFRecord -> {
                                    if (rec.type == BOFRecord.TYPE_WORKSHEET) {
                                        flushPivot()
                                        currentSheetIdx++
                                    }
                                }
                                is ViewDefinitionRecord -> {
                                    flushPivot()
                                    inPivot = true
                                    fieldCursor = 0
                                    val txt = rec.toString()
                                    val r1 = parseBiffRecordInt(txt, ".rwFirst") ?: 0
                                    val r2 = parseBiffRecordInt(txt, ".rwLast") ?: r1
                                    val c1 = parseBiffRecordInt(txt, ".colFirst") ?: 0
                                    val c2 = parseBiffRecordInt(txt, ".colLast") ?: c1
                                    curName = parseBiffRecordStr(txt, ".name").ifBlank { "PivotTable" }
                                    curDataCaption = parseBiffRecordStr(txt, ".dataField")
                                    curRef = "${OfficeDocumentEngine.colIndexToName(c1)}${r1 + 1}:${OfficeDocumentEngine.colIndexToName(c2)}${r2 + 1}"
                                }
                                is ViewFieldsRecord -> if (inPivot) {
                                    val txt = rec.toString()
                                    val axis = parseBiffRecordInt(txt, ".sxaxis") ?: 0
                                    val fName = parseBiffRecordStr(txt, ".name")
                                        .ifBlank { OfficeDocumentEngine.colIndexToName(fieldCursor) }
                                    when (axis) {
                                        1 -> { rowFields.add(fName); rowIdx.add(fieldCursor) }
                                        2 -> { colFields.add(fName); colIdx.add(fieldCursor) }
                                        4 -> pageFields.add(fName)
                                        8 -> { dataFields.add(fName); dataIdx.add(fieldCursor) }
                                    }
                                    fieldCursor++
                                }
                                is DataItemRecord -> if (inPivot) {
                                    val txt = rec.toString()
                                    val fIdx = parseBiffRecordInt(txt, ".isxvdData") ?: -1
                                    val dfFunc = parseBiffRecordInt(txt, ".iiftab") ?: 0
                                    if (fIdx >= 0 && fIdx !in dataIdx) dataIdx.add(fIdx)
                                    agg = when (dfFunc) {
                                        1 -> PivotAggregation.COUNT
                                        2 -> PivotAggregation.AVERAGE
                                        3 -> PivotAggregation.MAX
                                        4 -> PivotAggregation.MIN
                                        else -> PivotAggregation.SUM
                                    }
                                }
                                is PageItemRecord -> { /* Keep pivot active across page items */ }
                            }
                        }
                        flushPivot()
                    }
                } finally {
                    poifs.close()
                }
            }
        }
        return out
    }

    private fun parseBiffRecordInt(dump: String, fieldKey: String): Int? {
        val line = dump.lineSequence().firstOrNull { it.contains(fieldKey) } ?: return null
        val rhs = line.substringAfter('=', "").trim()
        val hexMatch = Regex("0x([0-9A-Fa-f]+)").find(rhs)
        if (hexMatch != null) return hexMatch.groupValues[1].toIntOrNull(16)
        return Regex("(-?\\d+)").find(rhs)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun parseBiffRecordStr(dump: String, fieldKey: String): String {
        val line = dump.lineSequence().firstOrNull { it.contains(fieldKey) } ?: return ""
        val rhs = line.substringAfter('=', "").trim()
        return if (rhs == "null" || rhs == "[null]") "" else rhs
    }

    private fun resolveHssfColor(palette: HSSFPalette?, color: HSSFColor?): String {
        if (color == null) return ""
        val triplet = color.triplet ?: return ""
        if (triplet.size < 3) return ""
        val r = triplet[0].toInt() and 0xFF
        val g = triplet[1].toInt() and 0xFF
        val b = triplet[2].toInt() and 0xFF
        if (r == 0 && g == 0 && b == 0 && color.index.toInt() == 64) return ""
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    private fun toAlpha(n: Int, upper: Boolean): String {
        var v = n
        val sb = StringBuilder()
        while (v > 0) {
            val rem = (v - 1) % 26
            sb.append(((if (upper) 'A' else 'a').code + rem).toChar())
            v = (v - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun toRoman(n: Int): String {
        val values = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val syms = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        var rem = n.coerceIn(1, 3999)
        val sb = StringBuilder()
        for (i in values.indices) {
            while (rem >= values[i]) {
                sb.append(syms[i])
                rem -= values[i]
            }
        }
        return sb.toString()
    }

    private fun sha1ShortStatic(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(bytes)
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun guessImageExtension(bytes: ByteArray): String {
        if (bytes.size >= 4) {
            if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) return "png"
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) return "jpg"
            if (bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte()) return "gif"
            if (bytes[0] == 0x42.toByte() && bytes[1] == 0x4D.toByte()) return "bmp"
        }
        return "png"
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
