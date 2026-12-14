package com.example.engine

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import kotlin.math.abs

/**
 * Rich OOXML Presentation (.pptx) visual parser:
 * - Resolves presentation slide dimensions (<p:sldSz>) & theme color palette (<a:clrScheme>)
 * - Inherits slide background colors/images from slide -> slideLayout -> slideMaster
 * - Extracts positioned visual elements (<p:sp> shapes/textboxes, <p:pic> images, <a:tbl> tables, <p:grpSp> groups)
 *   with normalized coordinates (0f..1f), fill/stroke colors, font sizes, bold/italic, alignment, and bullets.
 */
object PptxVisualEngine {

    private data class TransformBox(
        val x: Double,
        val y: Double,
        val w: Double,
        val h: Double
    )

    private data class GroupTransform(
        val x: Double,
        val y: Double,
        val w: Double,
        val h: Double,
        val chX: Double,
        val chY: Double,
        val chW: Double,
        val chH: Double
    )

    private data class BgInfo(
        val bgColorHex: String = "",
        val bgImageRelId: String = ""
    )

    private data class ParsedVisualSlide(
        val title: String,
        val bodyChunks: List<String>,
        val elements: List<SlideVisualElement>,
        val imageRelIds: List<String>,
        val tables: List<List<List<String>>>,
        val bgInfo: BgInfo
    )

    fun readPptxFromEntries(entries: Map<String, ByteArray>, mediaOutputDir: File? = null): SlideDeckData {
        if (entries.isEmpty()) return SlideDeckData(listOf(SlideItem(title = "Slide 1", body = "")))

        val presXml = OfficeDocumentEngine.findTextEntry(entries, "ppt/presentation.xml")
        val (slideW, slideH) = parsePresentationSize(presXml)
        val aspectRatio = (slideW / slideH).toFloat().coerceIn(0.65f, 2.4f)

        val presRels = OfficeDocumentEngine.parseRelationshipsForPpt(
            OfficeDocumentEngine.findTextEntry(entries, "ppt/_rels/presentation.xml.rels")
        )
        val relById = presRels.filter { !it.isExternal }.associateBy { it.id }

        val themeColors = parseThemeColors(entries, presRels)

        val orderedSlideRelIds = parsePresentationSlideRelIds(presXml)
        val slideKeys = orderedSlideRelIds
            .mapNotNull { relId -> relById[relId]?.target }
            .mapNotNull { target -> OfficeDocumentEngine.findEntryKey(entries, OfficeDocumentEngine.resolveZipTarget("ppt/", target)) }
            .ifEmpty {
                entries.keys
                    .filter { it.lowercase().matches(Regex("ppt/slides/slide\\d+\\.xml")) }
                    .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: Int.MAX_VALUE }
            }

        mediaOutputDir?.mkdirs()

        val slides = slideKeys.mapIndexed { idx, key ->
            val slideFileName = key.substringAfterLast('/')
            val slideDir = key.substringBeforeLast('/', "ppt/slides").let { if (it.isEmpty()) "" else "$it/" }
            val slideNum = Regex("\\d+").find(slideFileName)?.value ?: "${idx + 1}"
            val xml = entries[key]?.let { OfficeDocumentEngine.decodeXmlBytes(it) }.orEmpty()

            val relsPath = "${slideDir}_rels/$slideFileName.rels"
            val slideRels = OfficeDocumentEngine.parseRelationshipsForPpt(OfficeDocumentEngine.findTextEntry(entries, relsPath))
            val slideRelById = slideRels.filter { !it.isExternal }.associateBy { it.id }

            // Resolve slideLayout & slideMaster for background / theme inheritance
            val layoutRelTarget = slideRels.firstOrNull {
                !it.isExternal && it.type.contains("slideLayout", ignoreCase = true)
            }?.let { OfficeDocumentEngine.resolveZipTarget(slideDir, it.target) }
            val layoutKey = layoutRelTarget?.let { OfficeDocumentEngine.findEntryKey(entries, it) }
            val layoutXml = layoutKey?.let { entries[it]?.let { b -> OfficeDocumentEngine.decodeXmlBytes(b) } }
            val layoutDir = layoutKey?.substringBeforeLast('/', "")?.let { if (it.isEmpty()) "" else "$it/" }.orEmpty()
            val layoutRels = layoutKey?.let { lk ->
                val lFile = lk.substringAfterLast('/')
                OfficeDocumentEngine.parseRelationshipsForPpt(OfficeDocumentEngine.findTextEntry(entries, "${layoutDir}_rels/$lFile.rels"))
            }.orEmpty()
            val layoutRelById = layoutRels.filter { !it.isExternal }.associateBy { it.id }

            val masterRelTarget = layoutRels.firstOrNull {
                !it.isExternal && it.type.contains("slideMaster", ignoreCase = true)
            }?.let { OfficeDocumentEngine.resolveZipTarget(layoutDir, it.target) }
            val masterKey = masterRelTarget?.let { OfficeDocumentEngine.findEntryKey(entries, it) }
            val masterXml = masterKey?.let { entries[it]?.let { b -> OfficeDocumentEngine.decodeXmlBytes(b) } }
            val masterDir = masterKey?.substringBeforeLast('/', "")?.let { if (it.isEmpty()) "" else "$it/" }.orEmpty()
            val masterRels = masterKey?.let { mk ->
                val mFile = mk.substringAfterLast('/')
                OfficeDocumentEngine.parseRelationshipsForPpt(OfficeDocumentEngine.findTextEntry(entries, "${masterDir}_rels/$mFile.rels"))
            }.orEmpty()
            val masterRelById = masterRels.filter { !it.isExternal }.associateBy { it.id }

            val parsed = parseSlideXmlVisual(xml, slideW, slideH, themeColors)

            // Inherit background from slide -> layout -> master
            var bgHex = parsed.bgInfo.bgColorHex
            var bgImgPath = ""
            if (mediaOutputDir != null && parsed.bgInfo.bgImageRelId.isNotBlank()) {
                bgImgPath = extractImageByRel(
                    entries, slideDir, slideRelById[parsed.bgInfo.bgImageRelId]?.target,
                    mediaOutputDir, "pptx_s${idx + 1}_bg"
                )
            }
            if (bgHex.isBlank() && bgImgPath.isBlank() && layoutXml != null) {
                val layoutBg = parseBgOnly(layoutXml, themeColors)
                if (layoutBg.bgColorHex.isNotBlank()) bgHex = layoutBg.bgColorHex
                if (mediaOutputDir != null && layoutBg.bgImageRelId.isNotBlank()) {
                    bgImgPath = extractImageByRel(
                        entries, layoutDir, layoutRelById[layoutBg.bgImageRelId]?.target,
                        mediaOutputDir, "pptx_l${idx + 1}_bg"
                    )
                }
            }
            if (bgHex.isBlank() && bgImgPath.isBlank() && masterXml != null) {
                val masterBg = parseBgOnly(masterXml, themeColors)
                if (masterBg.bgColorHex.isNotBlank()) bgHex = masterBg.bgColorHex
                if (mediaOutputDir != null && masterBg.bgImageRelId.isNotBlank()) {
                    bgImgPath = extractImageByRel(
                        entries, masterDir, masterRelById[masterBg.bgImageRelId]?.target,
                        mediaOutputDir, "pptx_m${idx + 1}_bg"
                    )
                }
            }
            if (bgHex.isBlank()) {
                bgHex = themeColors["lt1"] ?: "#FFFFFF"
            }

            // Extract all images referenced by visual elements
            var imgSeq = 0
            val extractedImgPaths = mutableListOf<String>()
            val resolvedElements = parsed.elements.map { el ->
                if (el.kind == SlideVisualKind.IMAGE && el.imagePath.isNotBlank() && mediaOutputDir != null) {
                    val target = slideRelById[el.imagePath]?.target
                    val local = extractImageByRel(
                        entries, slideDir, target,
                        mediaOutputDir, "pptx_s${idx + 1}_img${imgSeq++}"
                    )
                    if (local.isNotBlank()) {
                        extractedImgPaths.add(local)
                        el.copy(imagePath = local)
                    } else null
                } else if (el.kind == SlideVisualKind.IMAGE) {
                    null
                } else {
                    el
                }
            }.filterNotNull()

            // If no explicit <p:pic> resolved cleanly, inspect slideRels image targets
            if (extractedImgPaths.isEmpty() && mediaOutputDir != null) {
                val fallbackImgTarget = parsed.imageRelIds.firstNotNullOfOrNull { slideRelById[it]?.target }
                    ?: slideRels.firstOrNull { !it.isExternal && OfficeDocumentEngine.isImagePath(it.target) }?.target
                val local = extractImageByRel(
                    entries, slideDir, fallbackImgTarget,
                    mediaOutputDir, "pptx_s${idx + 1}_img0"
                )
                if (local.isNotBlank()) extractedImgPaths.add(local)
            }

            // Include SmartArt diagram text if linked to slide
            val diagramTexts = slideRels
                .filter { !it.isExternal && it.type.contains("diagramData", ignoreCase = true) }
                .flatMap { rel ->
                    val dPath = OfficeDocumentEngine.resolveZipTarget(slideDir, rel.target)
                    val dXml = OfficeDocumentEngine.findTextEntry(entries, dPath)
                    if (dXml != null) OfficeDocumentEngine.extractXmlParagraphRuns(dXml) else emptyList()
                }

            val combinedBodyParts = buildList {
                if (parsed.bodyChunks.isNotEmpty()) addAll(parsed.bodyChunks)
                if (diagramTexts.isNotEmpty()) add(diagramTexts.joinToString("\n"))
            }

            val title = parsed.title.ifBlank { "Slide ${idx + 1}" }
            val body = combinedBodyParts.joinToString("\n\n")

            val notesRelTarget = slideRels.firstOrNull {
                !it.isExternal && it.type.contains("notesSlide", ignoreCase = true)
            }?.let { OfficeDocumentEngine.resolveZipTarget(slideDir, it.target) }
            val notesXml = (notesRelTarget?.let { OfficeDocumentEngine.findTextEntry(entries, it) })
                ?: OfficeDocumentEngine.findTextEntry(entries, "ppt/notesSlides/notesSlide$slideNum.xml")
            val notes = notesXml?.let { OfficeDocumentEngine.extractXmlParagraphRuns(it).joinToString("\n") }.orEmpty()

            val suggestedTheme = suggestThemePreset(bgHex)
            val finalElements = if (resolvedElements.isEmpty() && diagramTexts.isNotEmpty()) {
                listOf(
                    SlideVisualElement(
                        kind = SlideVisualKind.TEXT_SHAPE,
                        xFrac = 0.06f,
                        yFrac = 0.08f,
                        wFrac = 0.88f,
                        hFrac = 0.16f,
                        text = title,
                        isBold = true,
                        fontSizeSp = 22f
                    ),
                    SlideVisualElement(
                        kind = SlideVisualKind.TEXT_SHAPE,
                        xFrac = 0.06f,
                        yFrac = 0.28f,
                        wFrac = 0.88f,
                        hFrac = 0.64f,
                        text = diagramTexts.joinToString("\n"),
                        fontSizeSp = 15f
                    )
                )
            } else resolvedElements

            SlideItem(
                title = title,
                body = body,
                notes = notes,
                themePreset = suggestedTheme,
                imagePath = extractedImgPaths.firstOrNull().orEmpty(),
                aspectRatio = aspectRatio,
                backgroundColorHex = bgHex,
                backgroundImagePath = bgImgPath,
                elements = finalElements,
                extraImagePaths = extractedImgPaths,
                tables = parsed.tables
            )
        }
        return SlideDeckData(slides.ifEmpty { listOf(SlideItem(title = "Slide 1", body = "")) })
    }

    private fun extractImageByRel(
        entries: Map<String, ByteArray>,
        baseDir: String,
        target: String?,
        mediaOutputDir: File,
        prefix: String
    ): String {
        if (target.isNullOrBlank()) return ""
        val resolved = OfficeDocumentEngine.resolveZipTarget(baseDir, target)
        val fallbackMedia = "ppt/media/${target.substringAfterLast('/')}"
        val actualKey = OfficeDocumentEngine.findEntryKey(entries, resolved)
            ?: OfficeDocumentEngine.findEntryKey(entries, fallbackMedia)
            ?: return ""
        val bytes = entries[actualKey] ?: return ""
        if (bytes.size !in 64..18_000_000 || !OfficeDocumentEngine.isImagePath(actualKey)) return ""
        val ext = actualKey.substringAfterLast('.', "png").lowercase()
        val outFile = File(mediaOutputDir, "${prefix}_${bytes.size}.$ext")
        return runCatching {
            if (!outFile.exists()) outFile.writeBytes(bytes)
            outFile.absolutePath
        }.getOrDefault("")
    }

    private fun parsePresentationSize(xml: String?): Pair<Double, Double> {
        if (xml.isNullOrBlank()) return 9144000.0 to 5143500.0
        var cx = 9144000.0
        var cy = 5143500.0
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(OfficeDocumentEngine.sanitizeXmlForPullParser(xml)))
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "sldSz") {
                    val w = OfficeDocumentEngine.attr(parser, "cx").toDoubleOrNull()
                    val h = OfficeDocumentEngine.attr(parser, "cy").toDoubleOrNull()
                    if (w != null && h != null && w > 1000 && h > 1000) {
                        cx = w
                        cy = h
                    }
                    break
                }
                parser.next()
            }
        }
        return cx to cy
    }

    private fun parsePresentationSlideRelIds(xml: String?): List<String> {
        if (xml.isNullOrBlank()) return emptyList()
        val ids = mutableListOf<String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(OfficeDocumentEngine.sanitizeXmlForPullParser(xml)))
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "sldId") {
                    val rId = OfficeDocumentEngine.attr(parser, "id")
                    val relId = parser.getAttributeValue(null, "r:id")?.takeIf { it.isNotBlank() }
                        ?: (0 until parser.attributeCount)
                            .firstOrNull { parser.getAttributeName(it).contains(":id") }
                            ?.let { parser.getAttributeValue(it) }
                        ?: rId.takeIf { it.startsWith("rId", true) }
                    if (!relId.isNullOrBlank()) ids.add(relId)
                }
                parser.next()
            }
        }
        return ids
    }

    private fun parseThemeColors(
        entries: Map<String, ByteArray>,
        presRels: List<OfficeDocumentEngine.PptZipRel>
    ): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val themeTarget = presRels.firstOrNull {
            !it.isExternal && it.type.contains("theme", ignoreCase = true)
        }?.let { OfficeDocumentEngine.resolveZipTarget("ppt/", it.target) }
            ?: entries.keys.firstOrNull { it.lowercase().startsWith("ppt/theme/") && it.lowercase().endsWith(".xml") }
        val xml = themeTarget?.let { OfficeDocumentEngine.findTextEntry(entries, it) } ?: return map

        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var inScheme = false
            var currentColorKey = ""
            val slotNames = setOf("dk1", "lt1", "dk2", "lt2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6", "hlink", "folHlink")
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when {
                            tag == "clrScheme" -> inScheme = true
                            inScheme && tag in slotNames -> currentColorKey = tag
                            inScheme && currentColorKey.isNotBlank() && tag == "srgbClr" -> {
                                val v = normalizeHex6(OfficeDocumentEngine.attr(parser, "val"))
                                if (v.isNotEmpty() && currentColorKey !in map) map[currentColorKey] = v
                            }
                            inScheme && currentColorKey.isNotBlank() && tag == "sysClr" -> {
                                val v = normalizeHex6(OfficeDocumentEngine.attr(parser, "lastClr"))
                                if (v.isNotEmpty() && currentColorKey !in map) map[currentColorKey] = v
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (tag == "clrScheme") inScheme = false
                        else if (tag == currentColorKey) currentColorKey = ""
                    }
                }
                parser.next()
            }
        }
        map["bg1"] = map["lt1"] ?: "#FFFFFF"
        map["tx1"] = map["dk1"] ?: "#1F2421"
        map["bg2"] = map["lt2"] ?: "#F4EFE6"
        map["tx2"] = map["dk2"] ?: "#3A3F3B"
        return map
    }

    private fun parseBgOnly(xml: String, themeColors: Map<String, String>): BgInfo {
        var colorHex = ""
        var imgRelId = ""
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(OfficeDocumentEngine.sanitizeXmlForPullParser(xml)))
            var inBg = false
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        when {
                            tag == "bg" -> inBg = true
                            inBg && tag == "srgbClr" && colorHex.isBlank() -> {
                                colorHex = normalizeHex6(OfficeDocumentEngine.attr(parser, "val"))
                            }
                            inBg && tag == "schemeClr" && colorHex.isBlank() -> {
                                val key = OfficeDocumentEngine.attr(parser, "val")
                                colorHex = themeColors[key].orEmpty()
                            }
                            inBg && tag == "blip" && imgRelId.isBlank() -> {
                                imgRelId = OfficeDocumentEngine.attr(parser, "embed").ifBlank { OfficeDocumentEngine.attr(parser, "link") }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.substringAfter(':') == "bg") break
                    }
                }
                parser.next()
            }
        }
        return BgInfo(colorHex, imgRelId)
    }

    private fun parseSlideXmlVisual(
        xml: String,
        slideW: Double,
        slideH: Double,
        themeColors: Map<String, String>
    ): ParsedVisualSlide {
        var titleCandidate = ""
        val bodyChunks = mutableListOf<String>()
        val imageRelIds = mutableListOf<String>()
        val tables = mutableListOf<List<List<String>>>()
        val elements = mutableListOf<SlideVisualElement>()
        var bgColorHex = ""
        var bgImageRelId = ""

        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(OfficeDocumentEngine.sanitizeXmlForPullParser(xml)))

            var skipDepth = 0
            var inBg = false
            val groupStack = ArrayDeque<GroupTransform>()
            var inGrpSpPr = false
            var grpTmpOffX = 0.0; var grpTmpOffY = 0.0; var grpTmpW = slideW; var grpTmpH = slideH
            var grpChOffX = 0.0; var grpChOffY = 0.0; var grpChW = slideW; var grpChH = slideH

            // Active shape (<p:sp>) or picture (<p:pic>) or graphicFrame (<p:graphicFrame>)
            var nodeKind = "" // "sp", "pic", "gf"
            var nodeDepth = 0
            var inSpPr = false
            var inLn = false
            var inNoFill = false
            var inTxBody = false
            var spPhType = ""
            var nodeX = 0.0; var nodeY = 0.0; var nodeW = 0.0; var nodeH = 0.0
            var hasXfrm = false
            var prstGeom = "rect"
            var fillHex = ""
            var borderHex = ""
            var nodeImageRelId = ""

            // Paragraphs inside shape
            val spParagraphs = mutableListOf<String>()
            var spMaxSzPts = 0f
            var spBoldCount = 0
            var spItalicCount = 0
            var spRunCount = 0
            var spTextColorHex = ""
            var spFirstAlign = BlockAlign.START

            var inPara = false
            var inPPr = false
            var inRPr = false
            var inT = false
            var paraAlign = BlockAlign.START
            var paraBullet = ""
            val pBuf = StringBuilder()

            // Table inside graphicFrame
            var inTable = false
            val tableRows = mutableListOf<MutableList<String>>()
            var currentRow: MutableList<String>? = null
            var inTc = false
            val tcBuf = StringBuilder()

            fun mapBoxToSlide(rawX: Double, rawY: Double, rawW: Double, rawH: Double): TransformBox {
                var x = rawX
                var y = rawY
                var w = rawW
                var h = rawH
                for (g in groupStack.reversed()) {
                    val sx = if (g.chW > 0.0) g.w / g.chW else 1.0
                    val sy = if (g.chH > 0.0) g.h / g.chH else 1.0
                    x = g.x + (x - g.chX) * sx
                    y = g.y + (y - g.chY) * sy
                    w *= sx
                    h *= sy
                }
                return TransformBox(
                    x = (x / slideW).coerceIn(0.0, 0.96),
                    y = (y / slideH).coerceIn(0.0, 0.96),
                    w = (w / slideW).coerceIn(0.04, 1.0),
                    h = (h / slideH).coerceIn(0.04, 1.0)
                )
            }

            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (skipDepth > 0) {
                            skipDepth++
                        } else if (tag == "Fallback") {
                            skipDepth = 1
                        } else {
                            when (tag) {
                                "bg" -> inBg = true
                                "grpSp" -> if (nodeKind.isEmpty()) {
                                    grpTmpOffX = 0.0; grpTmpOffY = 0.0; grpTmpW = slideW; grpTmpH = slideH
                                    grpChOffX = 0.0; grpChOffY = 0.0; grpChW = slideW; grpChH = slideH
                                }
                                "grpSpPr" -> if (nodeKind.isEmpty()) inGrpSpPr = true
                                "sp", "pic", "graphicFrame" -> {
                                    if (nodeKind.isEmpty()) {
                                        nodeKind = when (tag) {
                                            "sp" -> "sp"
                                            "pic" -> "pic"
                                            else -> "gf"
                                        }
                                        nodeDepth = 1
                                        inSpPr = false; inLn = false; inNoFill = false; inTxBody = false
                                        spPhType = ""
                                        nodeX = 0.0; nodeY = 0.0; nodeW = 0.0; nodeH = 0.0
                                        hasXfrm = false
                                        prstGeom = "rect"
                                        fillHex = ""; borderHex = ""; nodeImageRelId = ""
                                        spParagraphs.clear()
                                        spMaxSzPts = 0f; spBoldCount = 0; spItalicCount = 0; spRunCount = 0
                                        spTextColorHex = ""
                                        spFirstAlign = BlockAlign.START
                                        tableRows.clear()
                                    } else if (tag == nodeKind || (nodeKind == "sp" && tag == "sp")) {
                                        nodeDepth++
                                    }
                                }
                                "ph" -> if (nodeKind == "sp") {
                                    spPhType = OfficeDocumentEngine.attr(parser, "type").lowercase()
                                }
                                "spPr" -> if (nodeKind.isNotEmpty()) { inSpPr = true; inLn = false; inNoFill = false }
                                "ln" -> if (inSpPr) { inLn = true; inNoFill = false }
                                "noFill" -> {
                                    if (inLn) borderHex = ""
                                    else if (inSpPr) { fillHex = ""; inNoFill = true }
                                }
                                "txBody" -> if (nodeKind == "sp") inTxBody = true
                                "off" -> {
                                    val x = OfficeDocumentEngine.attr(parser, "x").toDoubleOrNull() ?: 0.0
                                    val y = OfficeDocumentEngine.attr(parser, "y").toDoubleOrNull() ?: 0.0
                                    if (inGrpSpPr) { grpTmpOffX = x; grpTmpOffY = y }
                                    else if (nodeKind.isNotEmpty()) { nodeX = x; nodeY = y; hasXfrm = true }
                                }
                                "ext" -> {
                                    val cx = OfficeDocumentEngine.attr(parser, "cx").toDoubleOrNull() ?: 0.0
                                    val cy = OfficeDocumentEngine.attr(parser, "cy").toDoubleOrNull() ?: 0.0
                                    if (inGrpSpPr) { if (cx > 0) grpTmpW = cx; if (cy > 0) grpTmpH = cy }
                                    else if (nodeKind.isNotEmpty()) { nodeW = cx; nodeH = cy; hasXfrm = true }
                                }
                                "chOff" -> if (inGrpSpPr) {
                                    grpChOffX = OfficeDocumentEngine.attr(parser, "x").toDoubleOrNull() ?: 0.0
                                    grpChOffY = OfficeDocumentEngine.attr(parser, "y").toDoubleOrNull() ?: 0.0
                                }
                                "chExt" -> if (inGrpSpPr) {
                                    val cx = OfficeDocumentEngine.attr(parser, "cx").toDoubleOrNull()
                                    val cy = OfficeDocumentEngine.attr(parser, "cy").toDoubleOrNull()
                                    if (cx != null && cx > 0) grpChW = cx
                                    if (cy != null && cy > 0) grpChH = cy
                                }
                                "prstGeom" -> if (inSpPr) {
                                    prstGeom = OfficeDocumentEngine.attr(parser, "prst").ifBlank { "rect" }
                                }
                                "srgbClr", "schemeClr" -> {
                                    val resolved = if (tag == "srgbClr") {
                                        normalizeHex6(OfficeDocumentEngine.attr(parser, "val"))
                                    } else {
                                        themeColors[OfficeDocumentEngine.attr(parser, "val")].orEmpty()
                                    }
                                    if (resolved.isNotEmpty()) {
                                        when {
                                            inBg && bgColorHex.isBlank() -> bgColorHex = resolved
                                            inRPr && spTextColorHex.isBlank() -> spTextColorHex = resolved
                                            inLn && !inNoFill && borderHex.isBlank() -> borderHex = resolved
                                            inSpPr && !inLn && !inNoFill && fillHex.isBlank() -> fillHex = resolved
                                        }
                                    }
                                }
                                "tbl" -> { inTable = true; tableRows.clear() }
                                "tr" -> if (inTable) currentRow = mutableListOf()
                                "tc" -> if (inTable) { inTc = true; tcBuf.clear() }
                                "p" -> {
                                    inPara = true; pBuf.clear()
                                    paraAlign = BlockAlign.START; paraBullet = ""
                                }
                                "pPr" -> if (inPara) {
                                    inPPr = true
                                    paraAlign = when (OfficeDocumentEngine.attr(parser, "algn").lowercase()) {
                                        "ctr" -> BlockAlign.CENTER
                                        "r" -> BlockAlign.END
                                        "just" -> BlockAlign.JUSTIFY
                                        else -> BlockAlign.START
                                    }
                                    if (spParagraphs.isEmpty() && !inTable) spFirstAlign = paraAlign
                                }
                                "buChar" -> if (inPPr && paraBullet.isEmpty()) {
                                    paraBullet = OfficeDocumentEngine.attr(parser, "char").ifBlank { "•" } + " "
                                }
                                "buAutoNum" -> if (inPPr && paraBullet.isEmpty()) {
                                    paraBullet = "${spParagraphs.size + 1}. "
                                }
                                "rPr" -> if (inPara) {
                                    inRPr = true
                                    spRunCount++
                                    val szHunds = OfficeDocumentEngine.attr(parser, "sz").toFloatOrNull()
                                    if (szHunds != null && szHunds > 0f) {
                                        val pts = szHunds / 100f
                                        if (pts > spMaxSzPts) spMaxSzPts = pts
                                    }
                                    if (OfficeDocumentEngine.attr(parser, "b") == "1") spBoldCount++
                                    if (OfficeDocumentEngine.attr(parser, "i") == "1") spItalicCount++
                                }
                                "t" -> inT = true
                                "br" -> if (inPara) pBuf.append('\n')
                                "tab" -> if (inPara) pBuf.append("  ")
                                "blip" -> {
                                    val rId = OfficeDocumentEngine.attr(parser, "embed").ifBlank { OfficeDocumentEngine.attr(parser, "link") }
                                    if (rId.isNotBlank()) {
                                        if (inBg && bgImageRelId.isBlank()) bgImageRelId = rId
                                        else {
                                            imageRelIds.add(rId)
                                            if (nodeKind == "pic" && nodeImageRelId.isBlank()) nodeImageRelId = rId
                                        }
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (skipDepth == 0 && inT && inPara) {
                            pBuf.append(parser.text.orEmpty())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (skipDepth > 0) {
                            skipDepth--
                        } else {
                            when (tag) {
                                "bg" -> inBg = false
                                "grpSpPr" -> if (inGrpSpPr) {
                                    inGrpSpPr = false
                                    groupStack.addLast(
                                        GroupTransform(grpTmpOffX, grpTmpOffY, grpTmpW, grpTmpH, grpChOffX, grpChOffY, grpChW, grpChH)
                                    )
                                }
                                "grpSp" -> if (nodeKind.isEmpty() && groupStack.isNotEmpty()) {
                                    groupStack.removeLast()
                                }
                                "ln" -> { inLn = false; inNoFill = false }
                                "spPr" -> { inSpPr = false; inLn = false; inNoFill = false }
                                "txBody" -> inTxBody = false
                                "pPr" -> inPPr = false
                                "rPr" -> inRPr = false
                                "t" -> inT = false
                                "p" -> if (inPara) {
                                    inPara = false
                                    val raw = pBuf.toString().trim()
                                    if (raw.isNotEmpty()) {
                                        if (inTc) {
                                            if (tcBuf.isNotEmpty()) tcBuf.append("\n")
                                            tcBuf.append(raw)
                                        } else if (nodeKind == "sp") {
                                            spParagraphs.add(
                                                if (paraBullet.isNotEmpty() && !raw.startsWith(paraBullet.trim())) "$paraBullet$raw" else raw
                                            )
                                        }
                                    }
                                }
                                "tc" -> if (inTc) {
                                    inTc = false
                                    currentRow?.add(tcBuf.toString().trim())
                                }
                                "tr" -> if (inTable && currentRow != null) {
                                    if (currentRow!!.any { it.isNotEmpty() }) tableRows.add(currentRow!!)
                                    currentRow = null
                                }
                                "tbl" -> if (inTable) {
                                    inTable = false
                                    if (tableRows.isNotEmpty()) {
                                        val maxCols = (tableRows.maxOfOrNull { it.size } ?: 2).coerceAtLeast(1)
                                        val normalizedTable = tableRows.map { r -> r + List((maxCols - r.size).coerceAtLeast(0)) { "" } }
                                        tables.add(normalizedTable)
                                        bodyChunks.add(normalizedTable.joinToString("\n") { it.joinToString(" | ") })
                                        val box = if (hasXfrm && nodeW > 0 && nodeH > 0) {
                                            mapBoxToSlide(nodeX, nodeY, nodeW, nodeH)
                                        } else {
                                            TransformBox(0.06, 0.22, 0.88, 0.65)
                                        }
                                        elements.add(
                                            SlideVisualElement(
                                                kind = SlideVisualKind.TABLE,
                                                xFrac = box.x.toFloat(),
                                                yFrac = box.y.toFloat(),
                                                wFrac = box.w.toFloat(),
                                                hFrac = box.h.toFloat(),
                                                tableRows = normalizedTable
                                            )
                                        )
                                    }
                                }
                                "sp", "pic", "graphicFrame" -> {
                                    if ((tag == "sp" && nodeKind == "sp") || (tag == "pic" && nodeKind == "pic") || (tag == "graphicFrame" && nodeKind == "gf")) {
                                        nodeDepth--
                                        if (nodeDepth <= 0) {
                                            val box = if (hasXfrm && nodeW > 0 && nodeH > 0) {
                                                mapBoxToSlide(nodeX, nodeY, nodeW, nodeH)
                                            } else null

                                            if (nodeKind == "pic" && nodeImageRelId.isNotBlank()) {
                                                val b = box ?: TransformBox(0.10, 0.22, 0.80, 0.64)
                                                elements.add(
                                                    SlideVisualElement(
                                                        kind = SlideVisualKind.IMAGE,
                                                        xFrac = b.x.toFloat(),
                                                        yFrac = b.y.toFloat(),
                                                        wFrac = b.w.toFloat(),
                                                        hFrac = b.h.toFloat(),
                                                        imagePath = nodeImageRelId
                                                    )
                                                )
                                            } else if (nodeKind == "sp") {
                                                val isChrome = spPhType in setOf("sldnum", "ftr", "dt", "hdr")
                                                val isTitlePh = spPhType == "title" || spPhType == "ctrtitle"
                                                val shapeText = spParagraphs.joinToString("\n")
                                                if (!isChrome) {
                                                    if (shapeText.isNotBlank()) {
                                                        if (isTitlePh && titleCandidate.isBlank()) titleCandidate = shapeText
                                                        else bodyChunks.add(shapeText)
                                                    }
                                                    if (shapeText.isNotBlank() || fillHex.isNotBlank() || borderHex.isNotBlank()) {
                                                        val b = box ?: if (isTitlePh) TransformBox(0.06, 0.06, 0.88, 0.16) else TransformBox(0.06, 0.25, 0.88, 0.62)
                                                        val defaultSize = when {
                                                            spMaxSzPts > 0f -> (spMaxSzPts * 0.56f).coerceIn(10f, 34f)
                                                            isTitlePh -> 21f
                                                            spPhType == "subtitle" -> 16f
                                                            else -> 13.5f
                                                        }
                                                        val isBold = isTitlePh || (spRunCount > 0 && spBoldCount * 2 >= spRunCount)
                                                        val isItalic = spRunCount > 0 && spItalicCount * 2 >= spRunCount
                                                        elements.add(
                                                            SlideVisualElement(
                                                                kind = SlideVisualKind.TEXT_SHAPE,
                                                                xFrac = b.x.toFloat(),
                                                                yFrac = b.y.toFloat(),
                                                                wFrac = b.w.toFloat(),
                                                                hFrac = b.h.toFloat(),
                                                                text = shapeText,
                                                                isBold = isBold,
                                                                isItalic = isItalic,
                                                                fontSizeSp = defaultSize,
                                                                textColorHex = spTextColorHex,
                                                                fillColorHex = fillHex,
                                                                borderColorHex = borderHex,
                                                                shapeType = prstGeom,
                                                                align = spFirstAlign
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                            nodeKind = ""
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

        if (titleCandidate.isBlank() && bodyChunks.isNotEmpty()) {
            val first = bodyChunks.removeAt(0)
            val lines = first.lines().filter { it.isNotBlank() }
            titleCandidate = lines.firstOrNull().orEmpty()
            if (lines.size > 1) {
                bodyChunks.add(0, lines.drop(1).joinToString("\n"))
            }
        }
        if (titleCandidate.isBlank() && bodyChunks.isEmpty()) {
            val fallback = OfficeDocumentEngine.extractXmlParagraphRuns(xml)
            if (fallback.isNotEmpty()) {
                titleCandidate = fallback.first()
                if (fallback.size > 1) bodyChunks.add(fallback.drop(1).joinToString("\n"))
            }
        }

        return ParsedVisualSlide(
            title = titleCandidate,
            bodyChunks = bodyChunks,
            elements = elements,
            imageRelIds = imageRelIds,
            tables = tables,
            bgInfo = BgInfo(bgColorHex, bgImageRelId)
        )
    }

    private fun normalizeHex6(raw: String): String {
        val hex = raw.trim().removePrefix("#").uppercase()
        return if (hex.length == 6 && hex.all { it in "0123456789ABCDEF" }) "#$hex" else ""
    }

    private fun suggestThemePreset(bgHex: String): SlideThemePreset {
        val clean = bgHex.removePrefix("#")
        if (clean.length != 6) return SlideThemePreset.WARM_PAPER
        val r = clean.substring(0, 2).toIntOrNull(16) ?: 255
        val g = clean.substring(2, 4).toIntOrNull(16) ?: 255
        val b = clean.substring(4, 6).toIntOrNull(16) ?: 255
        val lum = 0.299 * r + 0.587 * g + 0.114 * b
        if (lum >= 140) return SlideThemePreset.WARM_PAPER
        return when {
            b > r + 20 && b > g -> SlideThemePreset.ROYAL_NAVY
            g > r + 15 && g >= b -> SlideThemePreset.FOREST
            r > b + 25 && abs(r - g) > 15 -> SlideThemePreset.TERRACOTTA
            else -> SlideThemePreset.INK_SLATE
        }
    }
}
