package com.example.engine

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Heavyweight Word Document (.docx, .doc, .odt, .rtf) -> Fidelity HTML5/CSS3 Engine
 * for Chromium Blink WebView rendering.
 *
 * Features:
 * - DOCX OOXML full DOM parser: docDefaults + style inheritance (basedOn), pStyle, rStyle
 * - Theme color & tint/shade resolution + per-run inline bold/italic/underline/strike/color/highlight/size/font/super/sub
 * - Word numbering.xml bullet & multi-level numbered list resolution
 * - Native OOXML tables (tblGrid colgroup, gridSpan/colspan, vMerge/rowspan, borders, cell shd fills, vAlign)
 * - Embedded images (<w:drawing><a:blip> & VML <v:imagedata>) + textboxes (<w:txbxContent>) + altChunk HTML/RTF
 * - Headers, footers, explicit page-break visual dividers, page margins from <w:sectPr>
 * - Legacy .doc routing: RTF / WordML / MHTML-HTML / Apache POI HWPF/HWPFOld / Ole2 Piece-table fallback
 * - ODT & RTF structured HTML rendering
 */
object WordHeavyHtmlEngine {

    private data class WordRunStyle(
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val underline: Boolean? = null,
        val strike: Boolean? = null,
        val caps: Boolean? = null,
        val smallCaps: Boolean? = null,
        val colorCss: String? = null,
        val bgCss: String? = null,
        val szPt: Double? = null,
        val fontFamily: String? = null,
        val vertAlign: String? = null
    ) {
        fun mergeOver(base: WordRunStyle): WordRunStyle = WordRunStyle(
            bold = bold ?: base.bold,
            italic = italic ?: base.italic,
            underline = underline ?: base.underline,
            strike = strike ?: base.strike,
            caps = caps ?: base.caps,
            smallCaps = smallCaps ?: base.smallCaps,
            colorCss = colorCss ?: base.colorCss,
            bgCss = bgCss ?: base.bgCss,
            szPt = szPt ?: base.szPt,
            fontFamily = fontFamily ?: base.fontFamily,
            vertAlign = vertAlign ?: base.vertAlign
        )
    }

    private data class WordParaStyle(
        val basedOn: String = "",
        val jc: String? = null,
        val leftPt: Double? = null,
        val rightPt: Double? = null,
        val firstLinePt: Double? = null,
        val hangingPt: Double? = null,
        val spaceBefPt: Double? = null,
        val spaceAftPt: Double? = null,
        val lineHeight: Double? = null,
        val shdBgCss: String? = null,
        val borderLeftCss: String? = null,
        val borderBottomCss: String? = null,
        val outlineLvl: Int? = null,
        val pageBreakBefore: Boolean? = null,
        val numId: String? = null,
        val ilvl: Int? = null,
        val runStyle: WordRunStyle = WordRunStyle()
    ) {
        fun mergeOver(base: WordParaStyle): WordParaStyle = WordParaStyle(
            basedOn = basedOn.ifEmpty { base.basedOn },
            jc = jc ?: base.jc,
            leftPt = leftPt ?: base.leftPt,
            rightPt = rightPt ?: base.rightPt,
            firstLinePt = firstLinePt ?: base.firstLinePt,
            hangingPt = hangingPt ?: base.hangingPt,
            spaceBefPt = spaceBefPt ?: base.spaceBefPt,
            spaceAftPt = spaceAftPt ?: base.spaceAftPt,
            lineHeight = lineHeight ?: base.lineHeight,
            shdBgCss = shdBgCss ?: base.shdBgCss,
            borderLeftCss = borderLeftCss ?: base.borderLeftCss,
            borderBottomCss = borderBottomCss ?: base.borderBottomCss,
            outlineLvl = outlineLvl ?: base.outlineLvl,
            pageBreakBefore = pageBreakBefore ?: base.pageBreakBefore,
            numId = numId ?: base.numId,
            ilvl = ilvl ?: base.ilvl,
            runStyle = runStyle.mergeOver(base.runStyle)
        )
    }

    private data class NumLevelDef(
        val numFmt: String,
        val lvlText: String,
        val start: Int = 1,
        val leftPt: Double? = null,
        val hangingPt: Double? = null
    )

    private class WordContext(
        val entries: Map<String, ByteArray>,
        val relById: Map<String, String>,
        val themeColors: Map<String, String>,
        val defaultParaStyle: WordParaStyle,
        val defaultRunStyle: WordRunStyle,
        val rawStyles: Map<String, WordParaStyle>,
        val styleNames: Map<String, String>,
        val numberingByNumId: Map<String, Map<Int, NumLevelDef>>,
        val mediaOutputDir: File,
        val docBaseDir: String = "word",
        val defaultNormalStyleId: String? = null
    ) {
        private val resolvedCache = HashMap<String, WordParaStyle>()
        private val numCounters = HashMap<Pair<String, Int>, Int>()

        fun withPartRels(partPath: String): WordContext {
            val baseDir = partPath.substringBeforeLast('/', docBaseDir)
            val relsKey = "$baseDir/_rels/${partPath.substringAfterLast('/')}.rels"
            val partRels = OfficeDocumentEngine.parseRelationshipsForPpt(OfficeDocumentEngine.findTextEntry(entries, relsKey))
                .filter { !it.isExternal }
                .associate { it.id to it.target }
            if (partRels.isEmpty() && baseDir == docBaseDir) return this
            return WordContext(
                entries = entries,
                relById = if (partRels.isNotEmpty()) partRels else relById,
                themeColors = themeColors,
                defaultParaStyle = defaultParaStyle,
                defaultRunStyle = defaultRunStyle,
                rawStyles = rawStyles,
                styleNames = styleNames,
                numberingByNumId = numberingByNumId,
                mediaOutputDir = mediaOutputDir,
                docBaseDir = baseDir,
                defaultNormalStyleId = defaultNormalStyleId
            )
        }

        fun resolveStyle(styleId: String?, depth: Int = 0): WordParaStyle {
            val effectiveId = styleId?.takeIf { it.isNotBlank() } ?: defaultNormalStyleId
            if (effectiveId.isNullOrBlank() || depth > 12) return defaultParaStyle
            resolvedCache[effectiveId]?.let { return it }
            val raw = rawStyles[effectiveId] ?: return defaultParaStyle
            val parent = if (raw.basedOn.isNotBlank() && raw.basedOn != effectiveId) {
                resolveStyle(raw.basedOn, depth + 1)
            } else {
                defaultParaStyle
            }
            val merged = raw.mergeOver(parent)
            resolvedCache[effectiveId] = merged
            return merged
        }

        fun nextListMarker(numId: String, ilvl: Int): Pair<String, NumLevelDef?> {
            val lvlDef = numberingByNumId[numId]?.get(ilvl) ?: numberingByNumId[numId]?.get(0)
            val fmt = lvlDef?.numFmt?.lowercase().orEmpty()
            if (fmt == "none") return "" to lvlDef
            if (fmt == "bullet" || fmt.isEmpty()) {
                val glyph = when (ilvl % 3) {
                    0 -> "•"
                    1 -> "◦"
                    else -> "▪"
                }
                return glyph to lvlDef
            }
            // Reset deeper sub-levels when parent increments
            numCounters.keys.filter { it.first == numId && it.second > ilvl }.toList().forEach {
                numCounters.remove(it)
            }
            val key = numId to ilvl
            val next = (numCounters[key] ?: ((lvlDef?.start ?: 1) - 1)) + 1
            numCounters[key] = next
            val formatted = when (fmt) {
                "lowerletter" -> toAlpha(next, upper = false)
                "upperletter" -> toAlpha(next, upper = true)
                "lowerroman" -> toRoman(next).lowercase()
                "upperroman" -> toRoman(next)
                else -> next.toString()
            }
            return "$formatted." to lvlDef
        }
    }

    fun buildWordDocumentHtml(
        file: File,
        mediaOutputDir: File,
        isDarkUi: Boolean = false,
        fontProfile: DocumentFontProfile? = null,
        customFontPath: String? = null,
        fallbackTitle: String = ""
    ): String {
        if (!file.exists() || file.length() == 0L) {
            return wrapWordPaperHtml(
                bodyHtml = "<p class=\"doc-empty-msg\">Документ порожній.</p>",
                isDarkUi = isDarkUi,
                fontProfile = fontProfile,
                customFontPath = customFontPath
            )
        }

        val mediaDir = mediaOutputDir.apply { mkdirs() }

        if (OfficeDocumentEngine.isZipArchive(file)) {
            val entries = OfficeDocumentEngine.unzipFileEntries(file)
            val hasWordXml = OfficeDocumentEngine.findEntryKey(entries, "word/document.xml") != null ||
                OfficeDocumentEngine.findEntryKey(entries, "word/document2.xml") != null
            if (hasWordXml) {
                val rendered = renderDocxArchiveHtml(entries, mediaDir, isDarkUi, fontProfile, customFontPath)
                if (rendered != null) return rendered
            }
            if (OfficeDocumentEngine.findEntryKey(entries, "content.xml") != null) {
                val rendered = renderOdtArchiveHtml(entries, mediaDir, isDarkUi, fontProfile, customFontPath)
                if (rendered != null) return rendered
            }
        }

        // Non-ZIP document formats (.doc binary, RTF, HTML/MHTML saved as .doc, Word 2003 XML, plain text)
        val rawBytes = runCatching { file.readBytes() }.getOrElse { ByteArray(0) }
        val headSample = if (rawBytes.isNotEmpty()) {
            OfficeDocumentEngine.decodeTextBytes(rawBytes.copyOfRange(0, min(rawBytes.size, 4096)))
                .trimStart().lowercase()
        } else ""

        if (headSample.startsWith("{\\rtf")) {
            val rtfText = OfficeDocumentEngine.decodeTextBytes(rawBytes)
            val blocks = OfficeDocumentEngine.readRtf(rtfText)
            return wrapWordPaperHtml(
                bodyHtml = richBlocksToHtml(blocks),
                isDarkUi = isDarkUi,
                fontProfile = fontProfile,
                customFontPath = customFontPath
            )
        }

        if ("<w:worddocument" in headSample || "progid=\"word.document\"" in headSample) {
            val full = OfficeDocumentEngine.decodeTextBytes(rawBytes)
            val paras = OfficeDocumentEngine.extractXmlParagraphRuns(full)
                .ifEmpty { OfficeDocumentEngine.extractXmlTextRegexFallback(full) }
            val body = if (paras.isNotEmpty()) {
                paras.joinToString("") { "<p>${OoxmlHeavyHelpers.escapeHtml(it)}</p>" }
            } else "<p>${OoxmlHeavyHelpers.escapeHtml(fallbackTitle)}</p>"
            return wrapWordPaperHtml(body, isDarkUi = isDarkUi, fontProfile = fontProfile, customFontPath = customFontPath)
        }

        if ("<html" in headSample || "<!doctype html" in headSample || "<body" in headSample ||
            "mime-version:" in headSample || "content-type: text/html" in headSample
        ) {
            val decoded = decodeQuotedPrintableIfMhtml(OfficeDocumentEngine.decodeTextBytes(rawBytes))
            val sanitizedBody = extractCleanHtmlBody(decoded)
            if (sanitizedBody.isNotBlank()) {
                return wrapWordPaperHtml(sanitizedBody, isDarkUi = isDarkUi, fontProfile = fontProfile, customFontPath = customFontPath)
            }
            val blocks = OfficeDocumentEngine.parseHtmlToRichBlocks(decoded)
            return wrapWordPaperHtml(richBlocksToHtml(blocks), isDarkUi = isDarkUi, fontProfile = fontProfile, customFontPath = customFontPath)
        }

        // Binary OLE2 .doc via Apache POI HWPF / HWPFOld (with exact section geometry & margins)
        if (LegacyAndArchiveFormatEngine.isOle2Binary(file)) {
            val poiDoc = ApachePoiLegacyEngine.readDocOriginalDocument(file, mediaDir)
            if (poiDoc != null && poiDoc.bodyHtml.isNotBlank()) {
                return wrapWordPaperHtml(
                    bodyHtml = poiDoc.bodyHtml,
                    isDarkUi = isDarkUi,
                    fontProfile = fontProfile,
                    customFontPath = customFontPath,
                    pageWidthPt = poiDoc.pageWidthPt,
                    isLandscape = poiDoc.isLandscape,
                    marginCss = poiDoc.marginCss
                )
            }
            val docBlocks = LegacyAndArchiveFormatEngine.readLegacyDoc(file, mediaDir)
            return wrapWordPaperHtml(
                bodyHtml = richBlocksToHtml(docBlocks),
                isDarkUi = isDarkUi,
                fontProfile = fontProfile,
                customFontPath = customFontPath
            )
        }

        // Fallback plain text or unknown non-OLE2 .doc
        val blocks = LegacyAndArchiveFormatEngine.readLegacyDoc(file, mediaDir)
        return wrapWordPaperHtml(
            bodyHtml = richBlocksToHtml(blocks),
            isDarkUi = isDarkUi,
            fontProfile = fontProfile,
            customFontPath = customFontPath
        )
    }

    // =========================================================================
    // DOCX OOXML DOM -> FIDELITY HTML RENDERER
    // =========================================================================

    private fun renderDocxArchiveHtml(
        entries: Map<String, ByteArray>,
        mediaDir: File,
        isDarkUi: Boolean,
        fontProfile: DocumentFontProfile?,
        customFontPath: String?
    ): String? {
        val docKey = OfficeDocumentEngine.findEntryKey(entries, "word/document.xml")
            ?: OfficeDocumentEngine.findEntryKey(entries, "word/document2.xml")
            ?: return null
        val docDom = OoxmlHeavyHelpers.parseDomEntry(entries, docKey) ?: return null
        val docBaseDir = docKey.substringBeforeLast('/', "word")
        val relsKey = "$docBaseDir/_rels/${docKey.substringAfterLast('/')}.rels"
        val relMap = OfficeDocumentEngine.parseRelationshipsForPpt(OfficeDocumentEngine.findTextEntry(entries, relsKey))
            .filter { !it.isExternal }
            .associate { it.id to it.target }

        val themeDoc = OoxmlHeavyHelpers.parseDomEntry(entries, "word/theme/theme1.xml")
        val themeColors = OoxmlHeavyHelpers.parseThemeSchemeColors(themeDoc)

        val stylesDoc = OoxmlHeavyHelpers.parseDomEntry(entries, "word/styles.xml")
        val parsedStyles = parseWordStyles(stylesDoc, themeColors)

        val numDoc = OoxmlHeavyHelpers.parseDomEntry(entries, "word/numbering.xml")
        val numbering = parseWordNumbering(numDoc)

        val ctx = WordContext(
            entries = entries,
            relById = relMap,
            themeColors = themeColors,
            defaultParaStyle = parsedStyles.defPara,
            defaultRunStyle = parsedStyles.defRun,
            rawStyles = parsedStyles.styles,
            styleNames = parsedStyles.styleNames,
            numberingByNumId = numbering,
            mediaOutputDir = mediaDir,
            docBaseDir = docBaseDir,
            defaultNormalStyleId = parsedStyles.defaultNormalStyleId
        )

        val bodyEl = OoxmlHeavyHelpers.firstChild(docDom.documentElement, "body")
            ?: OoxmlHeavyHelpers.findDescendant(docDom.documentElement, "body")
            ?: return null

        // Extract optional header / footer preview text using each part's own .rels
        val headerHtml = renderFirstHeaderOrFooterHtml(entries, prefix = "$docBaseDir/header", ctx = ctx, isHeader = true)
        val footerHtml = renderFirstHeaderOrFooterHtml(entries, prefix = "$docBaseDir/footer", ctx = ctx, isHeader = false)

        // Extract page dimensions & margins from <w:sectPr>
        val sectPr = OoxmlHeavyHelpers.firstChild(bodyEl, "sectPr")
        val pgSz = sectPr?.let { OoxmlHeavyHelpers.firstChild(it, "pgSz") }
        val pgMar = sectPr?.let { OoxmlHeavyHelpers.firstChild(it, "pgMar") }
        val pgWidthTwips = OoxmlHeavyHelpers.attr(pgSz, "w").toDoubleOrNull() ?: 11906.0 // A4 210mm
        val pgHeightTwips = OoxmlHeavyHelpers.attr(pgSz, "h").toDoubleOrNull() ?: 16838.0
        val isLandscape = OoxmlHeavyHelpers.attr(pgSz, "orient").equals("landscape", true) || pgWidthTwips > pgHeightTwips
        val pageWidthPt = (pgWidthTwips / 20.0).coerceIn(420.0, 1100.0)
        val marTopPt = ((OoxmlHeavyHelpers.attr(pgMar, "top").toDoubleOrNull() ?: 1134.0) / 20.0).coerceIn(18.0, 110.0)
        val marRightPt = ((OoxmlHeavyHelpers.attr(pgMar, "right").toDoubleOrNull() ?: 1134.0) / 20.0).coerceIn(18.0, 110.0)
        val marBottomPt = ((OoxmlHeavyHelpers.attr(pgMar, "bottom").toDoubleOrNull() ?: 1134.0) / 20.0).coerceIn(18.0, 110.0)
        val marLeftPt = ((OoxmlHeavyHelpers.attr(pgMar, "left").toDoubleOrNull() ?: 1440.0) / 20.0).coerceIn(18.0, 110.0)

        val contentSb = StringBuilder()
        if (headerHtml.isNotBlank()) contentSb.append(headerHtml)
        renderContainerChildren(bodyEl, ctx, contentSb, insideTable = false)

        // Render Footnotes, Endnotes, and Comments so zero text is lost
        val notesHtml = renderNotesAndCommentsHtml(entries, docBaseDir, ctx)
        if (notesHtml.isNotBlank()) contentSb.append(notesHtml)

        if (footerHtml.isNotBlank()) contentSb.append(footerHtml)

        if (contentSb.isBlank()) {
            val fallbackBlocks = OfficeDocumentEngine.readDocxFromEntries(entries, mediaDir)
            contentSb.append(richBlocksToHtml(fallbackBlocks))
        }

        return wrapWordPaperHtml(
            bodyHtml = contentSb.toString(),
            isDarkUi = isDarkUi,
            fontProfile = fontProfile,
            customFontPath = customFontPath,
            pageWidthPt = pageWidthPt,
            isLandscape = isLandscape,
            marginCss = String.format(
                Locale.US,
                "%.1fpt %.1fpt %.1fpt %.1fpt",
                marTopPt, marRightPt, marBottomPt, marLeftPt
            )
        )
    }

    private fun renderFirstHeaderOrFooterHtml(
        entries: Map<String, ByteArray>,
        prefix: String,
        ctx: WordContext,
        isHeader: Boolean
    ): String {
        val candidateKey = entries.keys
            .filter { it.startsWith(prefix, ignoreCase = true) && it.endsWith(".xml", ignoreCase = true) }
            .sorted()
            .firstOrNull { !it.endsWith("2.xml") || !entries.containsKey("${prefix}1.xml") }
            ?: return ""
        val doc = OoxmlHeavyHelpers.parseDomEntry(entries, candidateKey) ?: return ""
        val partCtx = ctx.withPartRels(candidateKey)
        val innerSb = StringBuilder()
        renderContainerChildren(doc.documentElement, partCtx, innerSb, insideTable = false)
        val html = innerSb.toString().trim()
        if (html.isBlank()) return ""
        val cls = if (isHeader) "doc-running-header" else "doc-running-footer"
        return "<div class=\"$cls\">$html</div>"
    }

    private fun renderNotesAndCommentsHtml(
        entries: Map<String, ByteArray>,
        docBaseDir: String,
        ctx: WordContext
    ): String {
        val sb = StringBuilder()
        listOf(
            "$docBaseDir/footnotes.xml" to "footnote",
            "$docBaseDir/endnotes.xml" to "endnote",
            "$docBaseDir/comments.xml" to "comment"
        ).forEach { (partPath, itemTag) ->
            val key = OfficeDocumentEngine.findEntryKey(entries, partPath) ?: return@forEach
            val doc = OoxmlHeavyHelpers.parseDomEntry(entries, key) ?: return@forEach
            val partCtx = ctx.withPartRels(key)
            val items = OoxmlHeavyHelpers.childrenNamed(doc.documentElement, itemTag)
            items.forEach { item ->
                val noteId = OoxmlHeavyHelpers.attr(item, "id")
                val type = OoxmlHeavyHelpers.attr(item, "type").lowercase()
                // Skip separator / continuationSeparator placeholder nodes (id -1 or 0)
                if (type == "separator" || type == "continuationseparator" || noteId == "-1" || noteId == "0") {
                    return@forEach
                }
                val itemSb = StringBuilder()
                renderContainerChildren(item, partCtx, itemSb, insideTable = false)
                val rendered = itemSb.toString().trim()
                if (rendered.isNotBlank()) {
                    val label = if (noteId.isNotBlank()) "[$noteId] " else ""
                    sb.append("<div class=\"doc-note-item\"><span class=\"doc-note-id\">$label</span>$rendered</div>")
                }
            }
        }
        val inner = sb.toString()
        if (inner.isBlank()) return ""
        return "<div class=\"doc-notes-section\"><div class=\"doc-notes-title\">Виноски та коментарі</div>$inner</div>"
    }

    private fun renderContainerChildren(
        parent: Element,
        ctx: WordContext,
        sb: StringBuilder,
        insideTable: Boolean
    ) {
        for (child in OoxmlHeavyHelpers.childElements(parent)) {
            when (OoxmlHeavyHelpers.localName(child)) {
                "p" -> renderWordParagraph(child, ctx, sb, insideTable)
                "tbl" -> renderWordTable(child, ctx, sb)
                "sdt" -> {
                    val sdtContent = OoxmlHeavyHelpers.firstChild(child, "sdtContent")
                    if (sdtContent != null) renderContainerChildren(sdtContent, ctx, sb, insideTable)
                }
                "AlternateContent" -> {
                    val choice = OoxmlHeavyHelpers.firstChild(child, "Choice")
                    if (choice != null) {
                        renderContainerChildren(choice, ctx, sb, insideTable)
                    } else {
                        OoxmlHeavyHelpers.firstChild(child, "Fallback")?.let {
                            renderContainerChildren(it, ctx, sb, insideTable)
                        }
                    }
                }
                "oMathPara", "oMath" -> {
                    val mathTxt = extractMathPlainText(child)
                    if (mathTxt.isNotBlank()) {
                        sb.append("<div class=\"doc-math\">${OoxmlHeavyHelpers.escapeHtml(mathTxt)}</div>")
                    }
                }
                "altChunk" -> {
                    val rId = OoxmlHeavyHelpers.attr(child, "id")
                    val target = ctx.relById[rId]
                    if (!target.isNullOrBlank()) {
                        val resolved = OfficeDocumentEngine.resolveZipTarget(ctx.docBaseDir, target)
                        val chunkKey = OfficeDocumentEngine.findEntryKey(ctx.entries, resolved)
                        val chunkBytes = chunkKey?.let { ctx.entries[it] }
                        if (chunkBytes != null) {
                            val rawText = OfficeDocumentEngine.decodeTextBytes(chunkBytes)
                            val lower = chunkKey.lowercase()
                            if (lower.endsWith(".htm") || lower.endsWith(".html") || "<html" in rawText.lowercase() || "<body" in rawText.lowercase()) {
                                sb.append(extractCleanHtmlBody(rawText))
                            } else if (rawText.trimStart().startsWith("{\\rtf")) {
                                sb.append(richBlocksToHtml(OfficeDocumentEngine.readRtf(rawText)))
                            } else {
                                sb.append("<p>${OoxmlHeavyHelpers.escapeHtml(rawText)}</p>")
                            }
                        }
                    }
                }
                "del" -> Unit // Skip deleted tracked changes
                "customXml", "smartTag", "ins", "bookmarkStart", "bookmarkEnd" -> {
                    if (OoxmlHeavyHelpers.localName(child) in setOf("customXml", "smartTag", "ins")) {
                        renderContainerChildren(child, ctx, sb, insideTable)
                    }
                }
            }
        }
    }

    private fun renderWordParagraph(
        pEl: Element,
        ctx: WordContext,
        sb: StringBuilder,
        insideTable: Boolean
    ) {
        val pPr = OoxmlHeavyHelpers.firstChild(pEl, "pPr")
        val pStyleId = pPr?.let { OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(it, "pStyle"), "val") }.orEmpty()
        val styleFromDef = ctx.resolveStyle(pStyleId)
        val localPStyle = parseParaProperties(pPr, ctx.themeColors)
        val effP = localPStyle.mergeOver(styleFromDef)

        if (effP.pageBreakBefore == true && !insideTable) {
            sb.append("<div class=\"doc-page-break\"><span>Нова сторінка</span></div>")
        }

        val numPr = pPr?.let { OoxmlHeavyHelpers.firstChild(it, "numPr") }
        val numId = numPr?.let { OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(it, "numId"), "val") }
            ?.takeIf { it.isNotBlank() } ?: effP.numId
        val ilvl = (numPr?.let { OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(it, "ilvl"), "val").toIntOrNull() }
            ?: effP.ilvl ?: 0).coerceIn(0, 8)
        val hasListBullet = !numId.isNullOrBlank() && numId != "0"

        // Render child runs/hyperlinks/drawings
        val runsSb = StringBuilder()
        var hasVisibleChild = false
        var seenPageBreak = false

        fun processRunContainer(container: Element, isHyperlink: Boolean) {
            for (child in OoxmlHeavyHelpers.childElements(container)) {
                when (OoxmlHeavyHelpers.localName(child)) {
                    "r" -> {
                        val rHtml = renderWordRun(child, effP.runStyle, ctx, isHyperlink = isHyperlink)
                        if (rHtml == "\u000C") {
                            seenPageBreak = true
                        } else if (rHtml.isNotEmpty()) {
                            runsSb.append(rHtml)
                            hasVisibleChild = true
                        }
                    }
                    "hyperlink" -> processRunContainer(child, isHyperlink = true)
                    "fldSimple" -> processRunContainer(child, isHyperlink = isHyperlink || OoxmlHeavyHelpers.attr(child, "instr").contains("HYPERLINK", true))
                    "sdt" -> {
                        val content = OoxmlHeavyHelpers.firstChild(child, "sdtContent")
                        if (content != null) processRunContainer(content, isHyperlink)
                    }
                    "AlternateContent" -> {
                        val choice = OoxmlHeavyHelpers.firstChild(child, "Choice")
                        if (choice != null) processRunContainer(choice, isHyperlink)
                        else OoxmlHeavyHelpers.firstChild(child, "Fallback")?.let { processRunContainer(it, isHyperlink) }
                    }
                    "oMathPara", "oMath" -> {
                        val mathTxt = extractMathPlainText(child)
                        if (mathTxt.isNotBlank()) {
                            runsSb.append("<span class=\"doc-math-inline\">${OoxmlHeavyHelpers.escapeHtml(mathTxt)}</span>")
                            hasVisibleChild = true
                        }
                    }
                    "pict" -> {
                        val pictSb = StringBuilder()
                        renderVmlPictElement(child, ctx, pictSb)
                        if (pictSb.isNotEmpty()) {
                            runsSb.append(pictSb)
                            hasVisibleChild = true
                        }
                    }
                    "drawing" -> {
                        val drawSb = StringBuilder()
                        renderDrawingElement(child, ctx, drawSb)
                        if (drawSb.isNotEmpty()) {
                            runsSb.append(drawSb)
                            hasVisibleChild = true
                        }
                    }
                    "smartTag", "ins", "customXml" -> processRunContainer(child, isHyperlink)
                    "del" -> Unit
                }
            }
        }
        processRunContainer(pEl, isHyperlink = false)

        if (seenPageBreak && !insideTable && !hasVisibleChild) {
            sb.append("<div class=\"doc-page-break\"><span>Розрив сторінки</span></div>")
            return
        }

        val styleName = ctx.styleNames[pStyleId] ?: pStyleId
        val headingLevel = when {
            effP.outlineLvl != null && effP.outlineLvl in 0..2 -> effP.outlineLvl + 1
            styleName.contains("Heading 1", true) || styleName.equals("Heading1", true) || styleName.equals("Title", true) -> 1
            styleName.contains("Heading 2", true) || styleName.equals("Heading2", true) || styleName.equals("Subtitle", true) -> 2
            styleName.contains("Heading 3", true) || styleName.equals("Heading3", true) -> 3
            else -> 0
        }

        val tag = when (headingLevel) {
            1 -> "h1"
            2 -> "h2"
            3 -> "h3"
            else -> "p"
        }

        val css = StringBuilder()
        when (effP.jc?.lowercase()) {
            "center" -> css.append("text-align:center;")
            "right", "end" -> css.append("text-align:right;")
            "both", "justify" -> css.append("text-align:justify;")
        }

        val (bulletGlyph, lvlDef) = if (hasListBullet && numId != null) {
            ctx.nextListMarker(numId, ilvl)
        } else "" to null

        val leftPt = effP.leftPt ?: lvlDef?.leftPt ?: (if (hasListBullet) (ilvl + 1) * 18.0 else null)
        val hangingPt = effP.hangingPt ?: lvlDef?.hangingPt
        if (leftPt != null && leftPt > 0.5) {
            css.append(String.format(Locale.US, "margin-left:%.1fpt;", min(leftPt, 180.0)))
        }
        if (effP.rightPt != null && effP.rightPt > 0.5) {
            css.append(String.format(Locale.US, "margin-right:%.1fpt;", min(effP.rightPt, 140.0)))
        }
        if (hangingPt != null && hangingPt > 0.5 && !hasListBullet) {
            css.append(String.format(Locale.US, "text-indent:-%.1fpt;", min(hangingPt, 60.0)))
        } else if (effP.firstLinePt != null && effP.firstLinePt > 0.5 && !hasListBullet) {
            css.append(String.format(Locale.US, "text-indent:%.1fpt;", min(effP.firstLinePt, 72.0)))
        }

        effP.spaceBefPt?.let { css.append(String.format(Locale.US, "margin-top:%.1fpt;", it.coerceIn(0.0, 56.0))) }
        effP.spaceAftPt?.let { css.append(String.format(Locale.US, "margin-bottom:%.1fpt;", it.coerceIn(0.0, 56.0))) }
        effP.lineHeight?.let { css.append(String.format(Locale.US, "line-height:%.2f;", it.coerceIn(1.0, 2.8))) }
        effP.shdBgCss?.let { css.append("background-color:$it;padding:6pt 8pt;border-radius:4pt;") }
        effP.borderLeftCss?.let { css.append("border-left:$it;padding-left:10pt;") }
        effP.borderBottomCss?.let { css.append("border-bottom:$it;padding-bottom:4pt;") }

        val styleAttr = if (css.isNotEmpty()) " style=\"$css\"" else ""
        if (!hasVisibleChild && !hasListBullet) {
            if (!insideTable) sb.append("<p class=\"doc-empty\"$styleAttr>&nbsp;</p>")
        } else {
            val listClass = if (hasListBullet) " class=\"doc-list-p\"" else ""
            sb.append("<$tag$listClass$styleAttr>")
            if (hasListBullet && bulletGlyph.isNotEmpty()) {
                sb.append("<span class=\"doc-list-marker\">${OoxmlHeavyHelpers.escapeHtml(bulletGlyph)}</span>")
            }
            sb.append(runsSb)
            sb.append("</$tag>")
        }

        if (seenPageBreak && !insideTable) {
            sb.append("<div class=\"doc-page-break\"><span>Розрив сторінки</span></div>")
        }
    }

    private fun renderWordRun(
        rEl: Element,
        paraRunDefault: WordRunStyle,
        ctx: WordContext,
        isHyperlink: Boolean
    ): String {
        val rPr = OoxmlHeavyHelpers.firstChild(rEl, "rPr")
        val rStyleId = rPr?.let { OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(it, "rStyle"), "val") }
        val rStyleDef = if (!rStyleId.isNullOrBlank()) ctx.resolveStyle(rStyleId).runStyle else WordRunStyle()
        val localR = parseRunProperties(rPr, ctx.themeColors)
        val eff = localR.mergeOver(rStyleDef).mergeOver(paraRunDefault)

        val sb = StringBuilder()
        var isOnlyPageBreak = false
        fun walkRunChildren(parentEl: Element) {
            for (child in OoxmlHeavyHelpers.childElements(parentEl)) {
                when (OoxmlHeavyHelpers.localName(child)) {
                    "t" -> {
                        val txt = child.textContent ?: ""
                        if (txt.isNotEmpty()) {
                            sb.append(formatStyledSpan(OoxmlHeavyHelpers.escapeHtml(txt), eff, isHyperlink))
                        }
                    }
                    "sym" -> {
                        val charCode = OoxmlHeavyHelpers.attr(child, "char").toIntOrNull(16)
                        if (charCode != null && charCode >= 0x20) {
                            val chStr = if (charCode in 0xF000..0xF0FF) "•" else charCode.toChar().toString()
                            sb.append(formatStyledSpan(OoxmlHeavyHelpers.escapeHtml(chStr), eff, isHyperlink))
                        }
                    }
                    "noBreakHyphen" -> sb.append(formatStyledSpan("&#8209;", eff, isHyperlink))
                    "softHyphen" -> sb.append("&shy;")
                    "tab" -> sb.append("<span class=\"doc-tab\">&emsp;&emsp;</span>")
                    "br" -> {
                        val brType = OoxmlHeavyHelpers.attr(child, "type")
                        if (brType.equals("page", true)) {
                            if (sb.isEmpty()) isOnlyPageBreak = true
                        } else {
                            sb.append("<br/>")
                        }
                    }
                    "cr" -> sb.append("<br/>")
                    "drawing" -> renderDrawingElement(child, ctx, sb)
                    "pict" -> renderVmlPictElement(child, ctx, sb)
                    "AlternateContent" -> {
                        val choice = OoxmlHeavyHelpers.firstChild(child, "Choice")
                        if (choice != null) walkRunChildren(choice)
                        else OoxmlHeavyHelpers.firstChild(child, "Fallback")?.let { walkRunChildren(it) }
                    }
                    "oMathPara", "oMath" -> {
                        val mathTxt = extractMathPlainText(child)
                        if (mathTxt.isNotBlank()) {
                            sb.append("<span class=\"doc-math-inline\">${OoxmlHeavyHelpers.escapeHtml(mathTxt)}</span>")
                        }
                    }
                }
            }
        }
        walkRunChildren(rEl)
        if (isOnlyPageBreak && sb.isEmpty()) return "\u000C"
        return sb.toString()
    }

    private fun formatStyledSpan(
        escapedText: String,
        st: WordRunStyle,
        isHyperlink: Boolean
    ): String {
        val css = StringBuilder()
        if (st.bold == true) css.append("font-weight:700;")
        if (st.italic == true) css.append("font-style:italic;")
        val decos = mutableListOf<String>()
        if (st.underline == true || isHyperlink) decos.add("underline")
        if (st.strike == true) decos.add("line-through")
        if (decos.isNotEmpty()) css.append("text-decoration:${decos.joinToString(" ")};")
        if (st.caps == true) css.append("text-transform:uppercase;")
        if (st.smallCaps == true) css.append("font-variant:small-caps;")
        if (st.colorCss != null) {
            css.append("color:${st.colorCss};")
        } else if (isHyperlink) {
            css.append("color:#1565C0;")
        }
        if (st.bgCss != null) css.append("background-color:${st.bgCss};padding:0 2px;border-radius:2px;")
        if (st.szPt != null && st.szPt in 6.0..96.0) {
            css.append(String.format(Locale.US, "font-size:%.1fpt;", st.szPt))
        }
        if (!st.fontFamily.isNullOrBlank()) {
            css.append("font-family:'${OoxmlHeavyHelpers.escapeCssString(st.fontFamily)}',var(--doc-font),sans-serif;")
        }

        val inner = when (st.vertAlign?.lowercase()) {
            "superscript" -> "<sup>$escapedText</sup>"
            "subscript" -> "<sub>$escapedText</sub>"
            else -> escapedText
        }
        return if (css.isNotEmpty()) "<span style=\"$css\">$inner</span>" else inner
    }

    private fun extractMathPlainText(mathEl: Element): String {
        val parts = OoxmlHeavyHelpers.findAllDescendants(mathEl, "t").mapNotNull {
            it.textContent?.takeIf { s -> s.isNotEmpty() }
        }
        return parts.joinToString(" ").trim()
    }

    private fun renderDrawingElement(drawingEl: Element, ctx: WordContext, sb: StringBuilder) {
        val extent = OoxmlHeavyHelpers.findDescendant(drawingEl, "extent")
        val cxPt = (OoxmlHeavyHelpers.attr(extent, "cx").toDoubleOrNull() ?: 0.0) / 12700.0
        val widthAttr = if (cxPt in 24.0..520.0) String.format(Locale.US, "width:%.1fpt;max-width:100%%;", cxPt) else "max-width:100%;"

        // Render ALL embedded raster images inside inline/anchor/grouped drawings
        val emittedRelIds = HashSet<String>()
        OoxmlHeavyHelpers.findAllDescendants(drawingEl, "blip").forEach { blip ->
            val rId = OoxmlHeavyHelpers.attr(blip, "embed").ifBlank { OoxmlHeavyHelpers.attr(blip, "link") }
            if (rId.isNotBlank() && emittedRelIds.add(rId)) {
                val target = ctx.relById[rId]
                val uri = OoxmlHeavyHelpers.extractImageToMediaDir(
                    entries = ctx.entries,
                    baseDir = ctx.docBaseDir,
                    target = target,
                    fallbackFolder = "${ctx.docBaseDir}/media",
                    mediaOutputDir = ctx.mediaOutputDir,
                    prefix = "docx_img_${rId}"
                )
                if (uri.isNotEmpty()) {
                    sb.append("<span class=\"doc-img-inline\"><img src=\"${OoxmlHeavyHelpers.escapeHtml(uri)}\" style=\"${widthAttr}height:auto;\" alt=\"Image\"/></span>")
                }
            }
        }

        // Render ALL textbox contents inside shapes/callouts/grouped drawings (avoid nested duplicates)
        val allTxbx = OoxmlHeavyHelpers.findAllDescendants(drawingEl, "txbxContent")
        val txbxSet = allTxbx.toSet()
        allTxbx.filter { candidate ->
            var p = candidate.parentNode
            var nested = false
            while (p != null && p != drawingEl) {
                if (p in txbxSet) { nested = true; break }
                p = p.parentNode
            }
            !nested
        }.forEach { txbx ->
            val boxSb = StringBuilder()
            renderContainerChildren(txbx, ctx, boxSb, insideTable = false)
            if (boxSb.isNotBlank()) {
                sb.append("<div class=\"doc-textbox\">$boxSb</div>")
            }
        }
    }

    private fun renderVmlPictElement(pictEl: Element, ctx: WordContext, sb: StringBuilder) {
        val emittedRelIds = HashSet<String>()
        OoxmlHeavyHelpers.findAllDescendants(pictEl, "imagedata").forEach { imgData ->
            val rId = OoxmlHeavyHelpers.attr(imgData, "id").ifBlank { OoxmlHeavyHelpers.attr(imgData, "href") }
            if (rId.isNotBlank() && emittedRelIds.add(rId)) {
                val target = ctx.relById[rId]
                val uri = OoxmlHeavyHelpers.extractImageToMediaDir(
                    entries = ctx.entries,
                    baseDir = ctx.docBaseDir,
                    target = target,
                    fallbackFolder = "${ctx.docBaseDir}/media",
                    mediaOutputDir = ctx.mediaOutputDir,
                    prefix = "docx_vml_${rId}"
                )
                if (uri.isNotEmpty()) {
                    sb.append("<span class=\"doc-img-inline\"><img src=\"${OoxmlHeavyHelpers.escapeHtml(uri)}\" style=\"max-width:100%;height:auto;\" alt=\"Image\"/></span>")
                }
            }
        }
        OoxmlHeavyHelpers.findAllDescendants(pictEl, "txbxContent").forEach { txbx ->
            val boxSb = StringBuilder()
            renderContainerChildren(txbx, ctx, boxSb, insideTable = false)
            if (boxSb.isNotBlank()) sb.append("<div class=\"doc-textbox\">$boxSb</div>")
        }
    }

    private fun renderWordTable(tblEl: Element, ctx: WordContext, sb: StringBuilder) {
        val tblGrid = OoxmlHeavyHelpers.firstChild(tblEl, "tblGrid")
        val gridCols = tblGrid?.let { g ->
            OoxmlHeavyHelpers.childrenNamed(g, "gridCol").map {
                (OoxmlHeavyHelpers.attr(it, "w").toDoubleOrNull() ?: 0.0) / 20.0
            }
        }.orEmpty()
        val totalGridPt = gridCols.sum()

        val tblPr = OoxmlHeavyHelpers.firstChild(tblEl, "tblPr")
        val tblBorders = tblPr?.let { OoxmlHeavyHelpers.firstChild(it, "tblBorders") }
        val defaultTopBdr = parseWordBorder(tblBorders, "top", ctx.themeColors)
        val defaultBottomBdr = parseWordBorder(tblBorders, "bottom", ctx.themeColors)
        val defaultLeftBdr = parseWordBorder(tblBorders, "left", ctx.themeColors)
            ?: parseWordBorder(tblBorders, "start", ctx.themeColors)
        val defaultRightBdr = parseWordBorder(tblBorders, "right", ctx.themeColors)
            ?: parseWordBorder(tblBorders, "end", ctx.themeColors)
        val defaultInsideH = parseWordBorder(tblBorders, "insideH", ctx.themeColors)
        val defaultInsideV = parseWordBorder(tblBorders, "insideV", ctx.themeColors)
        val fallbackBdr = "1px solid #C8C4BC"

        val tblShd = tblPr?.let { parseShadingCss(OoxmlHeavyHelpers.firstChild(it, "shd"), ctx.themeColors) }
        val tblCellMar = tblPr?.let { OoxmlHeavyHelpers.firstChild(it, "tblCellMar") }
        val defaultPadCss = parseCellMarginCss(tblCellMar) ?: "5pt 7pt"

        val rows = OoxmlHeavyHelpers.childrenNamed(tblEl, "tr")
        if (rows.isEmpty()) return

        // Pre-compute logical grid occupancy to resolve exact vMerge rowspans
        data class CellRenderInfo(
            val tc: Element,
            val colSpan: Int,
            var rowSpan: Int,
            val isVMergeCont: Boolean
        )
        val rowInfos = ArrayList<List<CellRenderInfo>>(rows.size)
        val colStartGrid = ArrayList<Map<Int, CellRenderInfo>>(rows.size)
        for (tr in rows) {
            val cells = OoxmlHeavyHelpers.childrenNamed(tr, "tc")
            val list = ArrayList<CellRenderInfo>(cells.size)
            val colMap = HashMap<Int, CellRenderInfo>()
            var logicalCol = 0
            for (tc in cells) {
                val tcPr = OoxmlHeavyHelpers.firstChild(tc, "tcPr")
                val colSpan = tcPr?.let { OoxmlHeavyHelpers.firstChild(it, "gridSpan") }
                    ?.let { OoxmlHeavyHelpers.attr(it, "val").toIntOrNull() }?.coerceAtLeast(1) ?: 1
                val vMerge = tcPr?.let { OoxmlHeavyHelpers.firstChild(it, "vMerge") }
                val vMergeVal = vMerge?.let { OoxmlHeavyHelpers.attr(it, "val").lowercase() }
                val isCont = vMerge != null && vMergeVal != "restart"
                val info = CellRenderInfo(tc, colSpan, 1, isCont)
                list.add(info)
                colMap[logicalCol] = info
                logicalCol += colSpan
            }
            rowInfos.add(list)
            colStartGrid.add(colMap)
        }
        // Accumulate rowspan upward into vMerge restart cells
        for (rIdx in rows.indices) {
            for ((colIdx, cellInfo) in colStartGrid[rIdx]) {
                if (cellInfo.isVMergeCont) continue
                val tcPr = OoxmlHeavyHelpers.firstChild(cellInfo.tc, "tcPr")
                val vMerge = tcPr?.let { OoxmlHeavyHelpers.firstChild(it, "vMerge") }
                if (vMerge != null && OoxmlHeavyHelpers.attr(vMerge, "val").equals("restart", true)) {
                    var span = 1
                    var nr = rIdx + 1
                    while (nr < rows.size) {
                        val below = colStartGrid[nr][colIdx]
                        if (below != null && below.isVMergeCont) {
                            span++
                            nr++
                        } else break
                    }
                    cellInfo.rowSpan = span
                }
            }
        }

        val tblJc = tblPr?.let { OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(it, "jc"), "val").lowercase() }
        val tblAlignCss = when (tblJc) {
            "center" -> "margin-left:auto;margin-right:auto;"
            "right", "end" -> "margin-left:auto;"
            else -> ""
        }
        val tblInlineStyle = buildString {
            if (tblShd != null) append("background-color:$tblShd;")
            append(tblAlignCss)
        }
        val tblStyleAttr = if (tblInlineStyle.isNotEmpty()) " style=\"$tblInlineStyle\"" else ""
        sb.append("<div class=\"doc-table-scroll\"><table class=\"doc-table\"$tblStyleAttr>")

        if (gridCols.isNotEmpty() && totalGridPt > 10.0) {
            sb.append("<colgroup>")
            gridCols.forEach { w ->
                val pct = (w / totalGridPt * 100.0).coerceIn(3.0, 95.0)
                sb.append(String.format(Locale.US, "<col style=\"width:%.2f%%;\"/>", pct))
            }
            sb.append("</colgroup>")
        }

        for ((rIdx, tr) in rows.withIndex()) {
            val trPr = OoxmlHeavyHelpers.firstChild(tr, "trPr")
            val isHeaderRow = rIdx == 0 && trPr?.let { OoxmlHeavyHelpers.firstChild(it, "tblHeader") } != null
            val trH = trPr?.let { OoxmlHeavyHelpers.firstChild(it, "trHeight") }
                ?.let { OoxmlHeavyHelpers.attr(it, "val").toDoubleOrNull()?.div(20.0) }
            val trStyle = if (trH != null && trH > 4.0) String.format(Locale.US, " style=\"height:%.1fpt;\"", trH) else ""
            sb.append("<tr$trStyle>")

            val infos = rowInfos[rIdx]
            for ((cIdx, info) in infos.withIndex()) {
                if (info.isVMergeCont) continue // Properly omitted because above cell holds rowspan!

                val tc = info.tc
                val tcPr = OoxmlHeavyHelpers.firstChild(tc, "tcPr")
                val tcBorders = tcPr?.let { OoxmlHeavyHelpers.firstChild(it, "tcBorders") }
                val cellShd = tcPr?.let { parseShadingCss(OoxmlHeavyHelpers.firstChild(it, "shd"), ctx.themeColors) }
                val vAlign = tcPr?.let { OoxmlHeavyHelpers.firstChild(it, "vAlign") }
                    ?.let { OoxmlHeavyHelpers.attr(it, "val").lowercase() }
                val vAlignCss = when (vAlign) {
                    "center" -> "middle"
                    "bottom" -> "bottom"
                    else -> "top"
                }

                val bTop = parseWordBorder(tcBorders, "top", ctx.themeColors)
                    ?: (if (rIdx == 0) defaultTopBdr else defaultInsideH)
                    ?: (if (tblBorders == null) fallbackBdr else "none")
                val bBottom = parseWordBorder(tcBorders, "bottom", ctx.themeColors)
                    ?: (if (rIdx + info.rowSpan >= rows.size) defaultBottomBdr else defaultInsideH)
                    ?: (if (tblBorders == null) fallbackBdr else "none")
                val bLeft = parseWordBorder(tcBorders, "left", ctx.themeColors)
                    ?: parseWordBorder(tcBorders, "start", ctx.themeColors)
                    ?: (if (cIdx == 0) defaultLeftBdr else defaultInsideV)
                    ?: (if (tblBorders == null) fallbackBdr else "none")
                val bRight = parseWordBorder(tcBorders, "right", ctx.themeColors)
                    ?: parseWordBorder(tcBorders, "end", ctx.themeColors)
                    ?: (if (cIdx == infos.lastIndex) defaultRightBdr else defaultInsideV)
                    ?: (if (tblBorders == null) fallbackBdr else "none")

                val cellPad = tcPr?.let { OoxmlHeavyHelpers.firstChild(it, "tcMar") }
                    ?.let { parseCellMarginCss(it) } ?: defaultPadCss

                val cCss = StringBuilder(
                    "border-top:$bTop;border-right:$bRight;border-bottom:$bBottom;border-left:$bLeft;" +
                        "vertical-align:$vAlignCss;padding:$cellPad;"
                )
                if (cellShd != null) cCss.append("background-color:$cellShd;")

                val tag = if (isHeaderRow) "th" else "td"
                val spanAttrs = buildString {
                    if (info.colSpan > 1) append(" colspan=\"${info.colSpan}\"")
                    if (info.rowSpan > 1) append(" rowspan=\"${info.rowSpan}\"")
                }
                sb.append("<$tag$spanAttrs style=\"$cCss\">")
                renderContainerChildren(tc, ctx, sb, insideTable = true)
                sb.append("</$tag>")
            }
            sb.append("</tr>")
        }
        sb.append("</table></div>")
    }

    // =========================================================================
    // WORD STYLES & NUMBERING PARSERS
    // =========================================================================

    private data class ParsedStyleSheet(
        val defPara: WordParaStyle,
        val defRun: WordRunStyle,
        val styles: Map<String, WordParaStyle>,
        val styleNames: Map<String, String>,
        val defaultNormalStyleId: String? = null
    )

    private fun parseWordStyles(doc: Document?, themeColors: Map<String, String>): ParsedStyleSheet {
        val root = doc?.documentElement
            ?: return ParsedStyleSheet(WordParaStyle(), WordRunStyle(), emptyMap(), emptyMap())

        var defPara = WordParaStyle()
        var defRun = WordRunStyle()
        val docDefaults = OoxmlHeavyHelpers.firstChild(root, "docDefaults")
        if (docDefaults != null) {
            val rPrDef = OoxmlHeavyHelpers.firstChild(docDefaults, "rPrDefault")
                ?.let { OoxmlHeavyHelpers.firstChild(it, "rPr") }
            if (rPrDef != null) defRun = parseRunProperties(rPrDef, themeColors)
            val pPrDef = OoxmlHeavyHelpers.firstChild(docDefaults, "pPrDefault")
                ?.let { OoxmlHeavyHelpers.firstChild(it, "pPr") }
            if (pPrDef != null) defPara = parseParaProperties(pPrDef, themeColors).copy(runStyle = defRun)
        }

        val map = LinkedHashMap<String, WordParaStyle>()
        val names = LinkedHashMap<String, String>()
        var defaultNormalId: String? = null
        for (st in OoxmlHeavyHelpers.childrenNamed(root, "style")) {
            val id = OoxmlHeavyHelpers.attr(st, "styleId").ifBlank { continue }
            val stType = OoxmlHeavyHelpers.attr(st, "type")
            val isDefault = OoxmlHeavyHelpers.attr(st, "default") == "1"
            if (isDefault && stType.equals("paragraph", true)) {
                defaultNormalId = id
            }
            val name = OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(st, "name"), "val")
            if (name.isNotBlank()) names[id] = name
            val basedOn = OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(st, "basedOn"), "val")
            val pPr = OoxmlHeavyHelpers.firstChild(st, "pPr")
            val rPr = OoxmlHeavyHelpers.firstChild(st, "rPr")
            val pStyle = parseParaProperties(pPr, themeColors)
            val rStyle = parseRunProperties(rPr, themeColors)
            map[id] = pStyle.copy(basedOn = basedOn, runStyle = rStyle)
        }
        return ParsedStyleSheet(defPara, defRun, map, names, defaultNormalId)
    }

    private fun parseWordNumbering(doc: Document?): Map<String, Map<Int, NumLevelDef>> {
        val root = doc?.documentElement ?: return emptyMap()
        val abstractMap = LinkedHashMap<String, Map<Int, NumLevelDef>>()
        for (abs in OoxmlHeavyHelpers.childrenNamed(root, "abstractNum")) {
            val absId = OoxmlHeavyHelpers.attr(abs, "abstractNumId").ifBlank { continue }
            val lvlMap = LinkedHashMap<Int, NumLevelDef>()
            for (lvl in OoxmlHeavyHelpers.childrenNamed(abs, "lvl")) {
                val ilvl = OoxmlHeavyHelpers.attr(lvl, "ilvl").toIntOrNull() ?: continue
                val numFmt = OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(lvl, "numFmt"), "val").ifBlank { "bullet" }
                val lvlText = OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(lvl, "lvlText"), "val")
                val start = OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(lvl, "start"), "val").toIntOrNull() ?: 1
                val ind = OoxmlHeavyHelpers.firstChild(lvl, "pPr")?.let { OoxmlHeavyHelpers.firstChild(it, "ind") }
                val leftPt = ind?.let { OoxmlHeavyHelpers.attr(it, "left").toDoubleOrNull()?.div(20.0) }
                val hangingPt = ind?.let { OoxmlHeavyHelpers.attr(it, "hanging").toDoubleOrNull()?.div(20.0) }
                lvlMap[ilvl] = NumLevelDef(numFmt, lvlText, start, leftPt, hangingPt)
            }
            abstractMap[absId] = lvlMap
        }

        val numMap = LinkedHashMap<String, Map<Int, NumLevelDef>>()
        for (num in OoxmlHeavyHelpers.childrenNamed(root, "num")) {
            val numId = OoxmlHeavyHelpers.attr(num, "numId").ifBlank { continue }
            val absRef = OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(num, "abstractNumId"), "val")
            abstractMap[absRef]?.let { numMap[numId] = it }
        }
        return numMap
    }

    private fun parseParaProperties(pPr: Element?, themeColors: Map<String, String>): WordParaStyle {
        if (pPr == null) return WordParaStyle()
        val jc = OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(pPr, "jc"), "val").ifBlank { null }
        val ind = OoxmlHeavyHelpers.firstChild(pPr, "ind")
        val leftPt = ind?.let { (OoxmlHeavyHelpers.attr(it, "left").ifBlank { OoxmlHeavyHelpers.attr(it, "start") }).toDoubleOrNull()?.div(20.0) }
        val rightPt = ind?.let { (OoxmlHeavyHelpers.attr(it, "right").ifBlank { OoxmlHeavyHelpers.attr(it, "end") }).toDoubleOrNull()?.div(20.0) }
        val firstPt = ind?.let { OoxmlHeavyHelpers.attr(it, "firstLine").toDoubleOrNull()?.div(20.0) }
        val hangPt = ind?.let { OoxmlHeavyHelpers.attr(it, "hanging").toDoubleOrNull()?.div(20.0) }

        val spacing = OoxmlHeavyHelpers.firstChild(pPr, "spacing")
        val spBef = spacing?.let { OoxmlHeavyHelpers.attr(it, "before").toDoubleOrNull()?.div(20.0) }
        val spAft = spacing?.let { OoxmlHeavyHelpers.attr(it, "after").toDoubleOrNull()?.div(20.0) }
        val lineRaw = spacing?.let { OoxmlHeavyHelpers.attr(it, "line").toDoubleOrNull() }
        val lineRule = spacing?.let { OoxmlHeavyHelpers.attr(it, "lineRule") }.orEmpty()
        val lineHeight = if (lineRaw != null && lineRaw > 0 && (lineRule.isEmpty() || lineRule == "auto")) {
            (lineRaw / 240.0).coerceIn(1.05, 2.6)
        } else null

        val shdBg = parseShadingCss(OoxmlHeavyHelpers.firstChild(pPr, "shd"), themeColors)
        val pBdr = OoxmlHeavyHelpers.firstChild(pPr, "pBdr")
        val leftBdr = pBdr?.let { OoxmlHeavyHelpers.firstChild(it, "left") }?.let { b ->
            val hex = resolveWordColorCss(OoxmlHeavyHelpers.attr(b, "color"), OoxmlHeavyHelpers.attr(b, "themeColor"), themeColors) ?: "#999999"
            val szPt = ((OoxmlHeavyHelpers.attr(b, "sz").toDoubleOrNull() ?: 6.0) / 8.0).coerceIn(1.0, 6.0)
            String.format(Locale.US, "%.1fpt solid %s", szPt, hex)
        }
        val botBdr = pBdr?.let { OoxmlHeavyHelpers.firstChild(it, "bottom") }?.let { b ->
            if (OoxmlHeavyHelpers.attr(b, "val").equals("none", true)) null
            else {
                val hex = resolveWordColorCss(OoxmlHeavyHelpers.attr(b, "color"), OoxmlHeavyHelpers.attr(b, "themeColor"), themeColors) ?: "#CCCCCC"
                val szPt = ((OoxmlHeavyHelpers.attr(b, "sz").toDoubleOrNull() ?: 4.0) / 8.0).coerceIn(0.75, 4.0)
                String.format(Locale.US, "%.1fpt solid %s", szPt, hex)
            }
        }
        val outLvl = OoxmlHeavyHelpers.firstChild(pPr, "outlineLvl")
            ?.let { OoxmlHeavyHelpers.attr(it, "val").toIntOrNull() }
        val pageBreakBef = OoxmlHeavyHelpers.firstChild(pPr, "pageBreakBefore")?.let {
            val v = OoxmlHeavyHelpers.attr(it, "val")
            v != "0" && !v.equals("false", true)
        }
        val numPr = OoxmlHeavyHelpers.firstChild(pPr, "numPr")
        val numId = numPr?.let { OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(it, "numId"), "val") }?.ifBlank { null }
        val ilvl = numPr?.let { OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(it, "ilvl"), "val").toIntOrNull() }
        val innerRPr = OoxmlHeavyHelpers.firstChild(pPr, "rPr")?.let { parseRunProperties(it, themeColors) } ?: WordRunStyle()

        return WordParaStyle(
            jc = jc,
            leftPt = leftPt,
            rightPt = rightPt,
            firstLinePt = firstPt,
            hangingPt = hangPt,
            spaceBefPt = spBef,
            spaceAftPt = spAft,
            lineHeight = lineHeight,
            shdBgCss = shdBg,
            borderLeftCss = leftBdr,
            borderBottomCss = botBdr,
            outlineLvl = outLvl,
            pageBreakBefore = pageBreakBef,
            numId = numId,
            ilvl = ilvl,
            runStyle = innerRPr
        )
    }

    private fun parseRunProperties(rPr: Element?, themeColors: Map<String, String>): WordRunStyle {
        if (rPr == null) return WordRunStyle()
        fun flag(tag: String): Boolean? {
            val el = OoxmlHeavyHelpers.firstChild(rPr, tag) ?: return null
            val v = OoxmlHeavyHelpers.attr(el, "val")
            return v != "0" && !v.equals("false", true) && !v.equals("none", true)
        }
        val colorEl = OoxmlHeavyHelpers.firstChild(rPr, "color")
        val colorCss = if (colorEl != null) {
            resolveWordColorCss(
                valAttr = OoxmlHeavyHelpers.attr(colorEl, "val"),
                themeColorAttr = OoxmlHeavyHelpers.attr(colorEl, "themeColor"),
                themeColors = themeColors,
                themeTintAttr = OoxmlHeavyHelpers.attr(colorEl, "themeTint"),
                themeShadeAttr = OoxmlHeavyHelpers.attr(colorEl, "themeShade")
            )
        } else null
        val highlight = OoxmlHeavyHelpers.firstChild(rPr, "highlight")?.let {
            highlightNameToCss(OoxmlHeavyHelpers.attr(it, "val"))
        } ?: parseShadingCss(OoxmlHeavyHelpers.firstChild(rPr, "shd"), themeColors)
        val szPt = OoxmlHeavyHelpers.firstChild(rPr, "sz")?.let {
            OoxmlHeavyHelpers.attr(it, "val").toDoubleOrNull()?.div(2.0)
        }
        val font = OoxmlHeavyHelpers.firstChild(rPr, "rFonts")?.let {
            OoxmlHeavyHelpers.attr(it, "ascii").ifBlank { OoxmlHeavyHelpers.attr(it, "hAnsi") }
        }?.ifBlank { null }
        val vert = OoxmlHeavyHelpers.firstChild(rPr, "vertAlign")?.let {
            OoxmlHeavyHelpers.attr(it, "val")
        }?.ifBlank { null }

        return WordRunStyle(
            bold = flag("b"),
            italic = flag("i"),
            underline = flag("u"),
            strike = flag("strike") ?: flag("dstrike"),
            caps = flag("caps"),
            smallCaps = flag("smallCaps"),
            colorCss = colorCss,
            bgCss = highlight,
            szPt = szPt,
            fontFamily = font,
            vertAlign = vert
        )
    }

    private fun resolveWordColorCss(
        valAttr: String,
        themeColorAttr: String,
        themeColors: Map<String, String>,
        themeTintAttr: String = "",
        themeShadeAttr: String = ""
    ): String? {
        val hex = OoxmlHeavyHelpers.normalizeHex6(valAttr)
        if (hex.isNotEmpty() && !valAttr.equals("auto", true)) return hex
        if (themeColorAttr.isNotBlank()) {
            val mapped = when (themeColorAttr.lowercase()) {
                "dark1", "text1" -> "dk1"
                "light1", "background1" -> "lt1"
                "dark2", "text2" -> "dk2"
                "light2", "background2" -> "lt2"
                else -> themeColorAttr
            }
            val base = themeColors[mapped] ?: return null
            return OoxmlHeavyHelpers.applyWordTintShade(base, themeTintAttr, themeShadeAttr)
        }
        return null
    }

    private fun parseShadingCss(shd: Element?, themeColors: Map<String, String>): String? {
        if (shd == null) return null
        val fill = OoxmlHeavyHelpers.attr(shd, "fill")
        if (fill.equals("auto", true) || fill.equals("nil", true) || fill.isBlank()) {
            val themeFill = OoxmlHeavyHelpers.attr(shd, "themeFill")
            if (themeFill.isBlank()) return null
            return resolveWordColorCss(
                "",
                themeFill,
                themeColors,
                OoxmlHeavyHelpers.attr(shd, "themeFillTint"),
                OoxmlHeavyHelpers.attr(shd, "themeFillShade")
            )
        }
        val hex = OoxmlHeavyHelpers.normalizeHex6(fill)
        if (hex.isNotEmpty()) return hex
        val themeFill = OoxmlHeavyHelpers.attr(shd, "themeFill")
        return resolveWordColorCss(
            "",
            themeFill,
            themeColors,
            OoxmlHeavyHelpers.attr(shd, "themeFillTint"),
            OoxmlHeavyHelpers.attr(shd, "themeFillShade")
        )
    }

    private fun parseWordBorder(bordersEl: Element?, side: String, themeColors: Map<String, String>): String? {
        if (bordersEl == null) return null
        val b = OoxmlHeavyHelpers.firstChild(bordersEl, side) ?: return null
        val v = OoxmlHeavyHelpers.attr(b, "val").lowercase()
        if (v == "none" || v == "nil") return "none"
        val hex = resolveWordColorCss(OoxmlHeavyHelpers.attr(b, "color"), OoxmlHeavyHelpers.attr(b, "themeColor"), themeColors) ?: "#BDB9B0"
        val szPt = ((OoxmlHeavyHelpers.attr(b, "sz").toDoubleOrNull() ?: 4.0) / 8.0).coerceIn(0.6, 4.0)
        val cssStyle = when (v) {
            "dotted" -> "dotted"
            "dashed", "dashsmallgap" -> "dashed"
            "double" -> "double"
            else -> "solid"
        }
        return String.format(Locale.US, "%.1fpt %s %s", szPt, cssStyle, hex)
    }

    private fun parseCellMarginCss(marEl: Element?): String? {
        if (marEl == null) return null
        fun sidePt(name: String, fallback: Double): Double {
            val child = OoxmlHeavyHelpers.firstChild(marEl, name) ?: return fallback
            return (OoxmlHeavyHelpers.attr(child, "w").toDoubleOrNull()?.div(20.0) ?: fallback).coerceIn(1.5, 24.0)
        }
        val t = sidePt("top", 4.0)
        val r = sidePt("right", 6.0)
        val b = sidePt("bottom", 4.0)
        val l = sidePt("left", 6.0)
        return String.format(Locale.US, "%.1fpt %.1fpt %.1fpt %.1fpt", t, r, b, l)
    }

    private fun highlightNameToCss(name: String): String? = when (name.lowercase()) {
        "yellow" -> "#FFF59D"
        "green" -> "#B9F6CA"
        "cyan" -> "#B2EBF2"
        "magenta" -> "#F8BBD0"
        "blue" -> "#BBDEFB"
        "red" -> "#FFCDD2"
        "darkblue" -> "#90CAF9"
        "darkcyan" -> "#80DEEA"
        "darkgreen" -> "#A5D6A7"
        "darkmagenta" -> "#CE93D8"
        "darkred" -> "#EF9A9A"
        "darkyellow" -> "#FFE082"
        "darkgray", "lightgray" -> "#E0E0E0"
        else -> null
    }

    // =========================================================================
    // ODT ARCHIVE -> FIDELITY HTML
    // =========================================================================

    private fun renderOdtArchiveHtml(
        entries: Map<String, ByteArray>,
        mediaDir: File,
        isDarkUi: Boolean,
        fontProfile: DocumentFontProfile?,
        customFontPath: String?
    ): String? {
        val contentXml = OfficeDocumentEngine.findTextEntry(entries, "content.xml") ?: return null
        val doc = OoxmlHeavyHelpers.parseDomXml(contentXml) ?: return null
        val textBody = OoxmlHeavyHelpers.findDescendant(doc.documentElement, "text") ?: return null

        val sb = StringBuilder()
        fun walkOdt(parent: Node) {
            for (el in OoxmlHeavyHelpers.childElements(parent)) {
                when (OoxmlHeavyHelpers.localName(el)) {
                    "h" -> {
                        val lvl = (OoxmlHeavyHelpers.attr(el, "outline-level").toIntOrNull() ?: 1).coerceIn(1, 3)
                        val txt = el.textContent?.trim().orEmpty()
                        if (txt.isNotEmpty()) sb.append("<h$lvl>${OoxmlHeavyHelpers.escapeHtml(txt)}</h$lvl>")
                    }
                    "p" -> {
                        val imgEl = OoxmlHeavyHelpers.findDescendant(el, "image")
                        if (imgEl != null) {
                            val href = OoxmlHeavyHelpers.attr(imgEl, "href")
                            val uri = OoxmlHeavyHelpers.extractImageToMediaDir(
                                entries = entries,
                                baseDir = "",
                                target = href,
                                fallbackFolder = "Pictures",
                                mediaOutputDir = mediaDir,
                                prefix = "odt_img"
                            )
                            if (uri.isNotEmpty()) {
                                sb.append("<div class=\"doc-img-wrap\"><img src=\"${OoxmlHeavyHelpers.escapeHtml(uri)}\" alt=\"ODT image\"/></div>")
                            }
                        }
                        val txt = el.textContent?.trim().orEmpty()
                        if (txt.isNotEmpty()) sb.append("<p>${OoxmlHeavyHelpers.escapeHtml(txt)}</p>")
                    }
                    "list" -> {
                        sb.append("<ul class=\"doc-odt-list\">")
                        OoxmlHeavyHelpers.childrenNamed(el, "list-item").forEach { li ->
                            val txt = li.textContent?.trim().orEmpty()
                            if (txt.isNotEmpty()) sb.append("<li>${OoxmlHeavyHelpers.escapeHtml(txt)}</li>")
                        }
                        sb.append("</ul>")
                    }
                    "table" -> {
                        sb.append("<div class=\"doc-table-scroll\"><table class=\"doc-table\">")
                        OoxmlHeavyHelpers.childrenNamed(el, "table-row").forEach { tr ->
                            sb.append("<tr>")
                            OoxmlHeavyHelpers.childrenNamed(tr, "table-cell").forEach { tc ->
                                sb.append("<td>${OoxmlHeavyHelpers.escapeHtml(tc.textContent?.trim().orEmpty())}</td>")
                            }
                            sb.append("</tr>")
                        }
                        sb.append("</table></div>")
                    }
                    else -> walkOdt(el)
                }
            }
        }
        walkOdt(textBody)
        return wrapWordPaperHtml(sb.toString(), isDarkUi = isDarkUi, fontProfile = fontProfile, customFontPath = customFontPath)
    }

    // =========================================================================
    // HELPERS: RICHBLOCKS -> HTML, MHTML/HTML CLEANER, PAPER STYLESHEET
    // =========================================================================

    private fun richBlocksToHtml(blocks: List<RichBlock>): String {
        val sb = StringBuilder()
        blocks.forEach { b ->
            when (b.kind) {
                BlockKind.PAGE_BREAK -> sb.append("<div class=\"doc-page-break\"><span>Розрив сторінки</span></div>")
                BlockKind.IMAGE -> {
                    if (b.imagePath.isNotBlank()) {
                        val uri = File(b.imagePath).toURI().toString()
                        sb.append("<div class=\"doc-img-wrap\"><img src=\"${OoxmlHeavyHelpers.escapeHtml(uri)}\" alt=\"Image\"/>")
                        if (b.imageCaption.isNotBlank()) {
                            sb.append("<div class=\"doc-img-cap\">${OoxmlHeavyHelpers.escapeHtml(b.imageCaption)}</div>")
                        }
                        sb.append("</div>")
                    }
                }
                BlockKind.TABLE -> {
                    sb.append("<div class=\"doc-table-scroll\"><table class=\"doc-table\">")
                    b.tableRows.forEachIndexed { rIdx, row ->
                        sb.append("<tr>")
                        val cellTag = if (rIdx == 0) "th" else "td"
                        row.forEach { c -> sb.append("<$cellTag>${OoxmlHeavyHelpers.escapeHtml(c)}</$cellTag>") }
                        sb.append("</tr>")
                    }
                    sb.append("</table></div>")
                }
                else -> {
                    val tag = when (b.kind) {
                        BlockKind.H1 -> "h1"
                        BlockKind.H2 -> "h2"
                        BlockKind.H3 -> "h3"
                        BlockKind.QUOTE -> "blockquote"
                        BlockKind.CODE -> "pre"
                        else -> "p"
                    }
                    val css = StringBuilder()
                    when (b.align) {
                        BlockAlign.CENTER -> css.append("text-align:center;")
                        BlockAlign.END -> css.append("text-align:right;")
                        BlockAlign.JUSTIFY -> css.append("text-align:justify;")
                        BlockAlign.START -> Unit
                    }
                    if (b.indentLevel > 0) css.append("margin-left:${b.indentLevel * 18}pt;")
                    if (b.isBold) css.append("font-weight:700;")
                    if (b.isItalic) css.append("font-style:italic;")
                    if (b.isUnderline) css.append("text-decoration:underline;")
                    if (b.isStrikethrough) css.append("text-decoration:line-through;")
                    if (b.textColorHex.isNotBlank()) css.append("color:${OoxmlHeavyHelpers.escapeHtml(b.textColorHex)};")
                    val prefix = when (b.kind) {
                        BlockKind.BULLET -> "• "
                        BlockKind.CHECKLIST -> if (b.checked) "☑ " else "☐ "
                        else -> ""
                    }
                    val styleAttr = if (css.isNotEmpty()) " style=\"$css\"" else ""
                    if (b.text.isBlank()) {
                        sb.append("<p class=\"doc-empty\">&nbsp;</p>")
                    } else {
                        sb.append("<$tag$styleAttr>$prefix${OoxmlHeavyHelpers.escapeHtml(b.text)}</$tag>")
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun decodeQuotedPrintableIfMhtml(raw: String): String {
        if (!raw.contains("Content-Transfer-Encoding: quoted-printable", ignoreCase = true)) return raw
        val cleaned = raw.replace("=\r\n", "").replace("=\n", "")
        val out = ByteArrayOutputStream(cleaned.length)
        var i = 0
        while (i < cleaned.length) {
            val ch = cleaned[i]
            if (ch == '=' && i + 2 < cleaned.length) {
                val b = cleaned.substring(i + 1, i + 3).toIntOrNull(16)
                if (b != null) {
                    out.write(b)
                    i += 3
                    continue
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun extractCleanHtmlBody(rawHtml: String): String {
        val noScripts = rawHtml
            .replace(Regex("(?is)<script\\b[^>]*>.*?</script>"), "")
            .replace(Regex("(?is)<iframe\\b[^>]*>.*?</iframe>"), "")
        val bodyMatch = Regex("(?is)<body\\b[^>]*>(.*?)</body>").find(noScripts)
        return bodyMatch?.groupValues?.get(1)?.trim() ?: noScripts
    }

    private fun wrapWordPaperHtml(
        bodyHtml: String,
        isDarkUi: Boolean,
        fontProfile: DocumentFontProfile?,
        customFontPath: String?,
        pageWidthPt: Double = 595.0,
        isLandscape: Boolean = false,
        marginCss: String = "36pt 32pt 36pt 36pt"
    ): String {
        val fontFaceCss = OoxmlHeavyHelpers.buildEmbeddedFontFaceCss(fontProfile, customFontPath)
        val primaryFont = when {
            !customFontPath.isNullOrBlank() -> "'FolioUserFont', "
            fontProfile?.primaryFont?.sourceFilePath != null -> "'${OoxmlHeavyHelpers.escapeCssString(fontProfile.primaryFont.displayName)}', "
            !fontProfile?.declaredFamilyName.isNullOrBlank() -> "'${OoxmlHeavyHelpers.escapeCssString(fontProfile?.declaredFamilyName.orEmpty())}', "
            else -> ""
        }
        val deskBg = if (isDarkUi) "#121417" else "#E6E2DA"
        val paperBg = if (isDarkUi) "#1D2025" else "#FFFFFF"
        val inkColor = if (isDarkUi) "#ECE9E2" else "#1F2328"
        val mutedColor = if (isDarkUi) "#9BA2AC" else "#64686F"
        val borderColor = if (isDarkUi) "#353B45" else "#D0CCC4"
        val tblHeaderBg = if (isDarkUi) "#272C34" else "#F2EFE9"
        val paperMaxPx = if (isLandscape) (pageWidthPt * 1.33).roundToInt().coerceIn(700, 1080) else (pageWidthPt * 1.25).roundToInt().coerceIn(660, 860)

        return """<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes"/>
<style>
$fontFaceCss
:root { --doc-font: ${primaryFont}'Noto Serif', 'Roboto', Georgia, serif; }
html, body {
  margin: 0;
  padding: 0;
  background: $deskBg;
  color: $inkColor;
  font-family: var(--doc-font);
  font-size: 11pt;
  line-height: 1.48;
  -webkit-text-size-adjust: 100%;
}
.doc-desk {
  padding: 10px 8px 28px 8px;
  display: flex;
  justify-content: center;
}
.doc-paper {
  width: 100%;
  max-width: ${paperMaxPx}px;
  min-height: 82vh;
  background: $paperBg;
  color: $inkColor;
  box-sizing: border-box;
  padding: clamp(16px, 4.5vw, 48px);
  border-radius: 6px;
  box-shadow: 0 3px 16px rgba(0,0,0,0.14);
  overflow-wrap: break-word;
  word-wrap: break-word;
}
@media (min-width: 700px) {
  .doc-paper { padding: $marginCss; }
}
h1 { font-size: 19pt; line-height: 1.24; margin: 12pt 0 7pt 0; font-weight: 700; }
h2 { font-size: 14.5pt; line-height: 1.28; margin: 10pt 0 5pt 0; font-weight: 700; }
h3 { font-size: 12pt; line-height: 1.32; margin: 8pt 0 4pt 0; font-weight: 700; }
p { margin: 0 0 6pt 0; }
p.doc-empty { margin: 0 0 3pt 0; line-height: 0.9; }
blockquote {
  margin: 8pt 0 8pt 8pt;
  padding: 4pt 10pt;
  border-left: 3pt solid #B85D3B;
  font-style: italic;
  opacity: 0.92;
}
pre {
  background: ${if (isDarkUi) "#14171B" else "#F4F2EE"};
  padding: 8pt;
  border-radius: 6px;
  overflow-x: auto;
  font-family: monospace;
  font-size: 9.5pt;
}
.doc-list-p { display: flex; align-items: baseline; gap: 6pt; }
.doc-list-marker { flex-shrink: 0; font-weight: 600; min-width: 14pt; }
.doc-odt-list { margin: 4pt 0 8pt 16pt; padding-left: 10pt; }
.doc-table-scroll { width: 100%; overflow-x: auto; margin: 8pt 0 10pt 0; }
.doc-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 10pt;
}
.doc-table th, .doc-table td {
  border: 1px solid $borderColor;
  padding: 5pt 7pt;
  text-align: left;
  vertical-align: top;
}
.doc-table th {
  background: $tblHeaderBg;
  font-weight: 700;
}
.doc-table p { margin: 0 0 3pt 0; }
.doc-table p:last-child { margin-bottom: 0; }
.doc-img-wrap { text-align: center; margin: 10pt 0; }
.doc-img-wrap img, .doc-img-inline img { max-width: 100%; height: auto; border-radius: 4px; }
.doc-img-cap { font-size: 9pt; color: $mutedColor; font-style: italic; margin-top: 4pt; }
.doc-textbox {
  border: 1px solid $borderColor;
  background: ${if (isDarkUi) "#252930" else "#FAF8F5"};
  border-radius: 6px;
  padding: 8pt 10pt;
  margin: 8pt 0;
}
.doc-running-header {
  border-bottom: 1px dashed $borderColor;
  padding-bottom: 6pt;
  margin-bottom: 12pt;
  font-size: 9pt;
  color: $mutedColor;
}
.doc-running-footer {
  border-top: 1px dashed $borderColor;
  padding-top: 6pt;
  margin-top: 16pt;
  font-size: 9pt;
  color: $mutedColor;
}
.doc-notes-section {
  border-top: 1px solid $borderColor;
  margin-top: 16pt;
  padding-top: 8pt;
  font-size: 9.5pt;
  color: $mutedColor;
}
.doc-notes-title {
  font-weight: 700;
  font-size: 9pt;
  text-transform: uppercase;
  letter-spacing: 0.4px;
  margin-bottom: 6pt;
}
.doc-note-item { margin-bottom: 4pt; }
.doc-note-id { font-weight: 700; color: $inkColor; }
.doc-math {
  font-family: 'Noto Serif', Georgia, serif;
  font-style: italic;
  text-align: center;
  padding: 6pt 10pt;
  margin: 6pt 0;
  background: ${if (isDarkUi) "#23272E" else "#F7F5F1"};
  border-radius: 4px;
}
.doc-math-inline {
  font-family: 'Noto Serif', Georgia, serif;
  font-style: italic;
  padding: 0 3pt;
}
.doc-page-break {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 18pt 0;
  color: $mutedColor;
  font-size: 8.5pt;
  text-transform: uppercase;
  letter-spacing: 0.6px;
}
.doc-page-break::before, .doc-page-break::after {
  content: '';
  flex: 1;
  border-top: 1.5px dashed $borderColor;
}
.doc-empty-msg { color: $mutedColor; font-style: italic; text-align: center; margin-top: 32pt; }
</style>
</head>
<body>
<div class="doc-desk"><article class="doc-paper">
$bodyHtml
</article></div>
</body>
</html>"""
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
}
