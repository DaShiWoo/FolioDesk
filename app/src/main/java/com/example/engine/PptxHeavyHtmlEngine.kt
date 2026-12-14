package com.example.engine

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Heavyweight PresentationML (.pptx) -> Pixel-Exact HTML5/CSS3/SVG Layout Engine.
 * Designed for Chromium Blink WebView rendering at original slide fidelity:
 * - Resolves slideMaster -> slideLayout -> slide placeholder inheritance (xfrm, prstGeom, fill, ln, bodyPr, lstStyle, txStyles)
 * - Resolves theme clrScheme + clrMap / clrMapOvr + HSL color transforms (lumMod, lumOff, tint, shade, alpha)
 * - Renders master/layout decorative shapes (respecting showMasterSp="0")
 * - Renders vector shapes, gradients, connectors/arrows, rotated transforms, nested groups, images, tables, SVG charts, and SmartArt
 * - Uses virtual CSS pt canvas (1 CSS px = 1 pt = 12700 EMU) scaled cleanly to container width via ResizeObserver
 */
object PptxHeavyHtmlEngine {

    private const val EMU_PER_PT = 12700.0

    private data class Xfrm(
        val xPt: Double = 0.0,
        val yPt: Double = 0.0,
        val wPt: Double = 0.0,
        val hPt: Double = 0.0,
        val rotDeg: Double = 0.0,
        val flipH: Boolean = false,
        val flipV: Boolean = false,
        val valid: Boolean = false
    )

    private data class GroupMap(
        val box: Xfrm,
        val chXPt: Double,
        val chYPt: Double,
        val chWPt: Double,
        val chHPt: Double
    )

    private data class BodyProps(
        val lInsPt: Double = 7.2,
        val rInsPt: Double = 7.2,
        val tInsPt: Double = 3.6,
        val bInsPt: Double = 3.6,
        val anchor: String = "t", // t, ctr, b
        val fontScale: Double = 1.0
    )

    private data class LevelStyle(
        val algn: String? = null,
        val marLPt: Double? = null,
        val indentPt: Double? = null,
        val spcBefPt: Double? = null,
        val spcAftPt: Double? = null,
        val lineHeight: Double? = null,
        val bulletNone: Boolean? = null,
        val bulletChar: String? = null,
        val bulletAutoNum: Boolean = false,
        val defSzPt: Double? = null,
        val defBold: Boolean? = null,
        val defItalic: Boolean? = null,
        val defColorCss: String? = null,
        val defFontFamily: String? = null
    )

    private data class PhEntry(
        val type: String,
        val idx: String,
        val spElement: Element,
        val xfrm: Xfrm,
        val bodyProps: BodyProps?,
        val lstStyles: Map<Int, LevelStyle>
    )

    private data class PartContext(
        val zipPath: String,
        val baseDir: String,
        val relById: Map<String, OfficeDocumentEngine.PptZipRel>,
        val doc: Document?,
        val clrMap: Map<String, String>,
        val themeColors: Map<String, String>,
        val phByTypeIdx: Map<Pair<String, String>, PhEntry>,
        val phByIdx: Map<String, PhEntry>,
        val phByType: Map<String, PhEntry>,
        val titleStyles: Map<Int, LevelStyle> = emptyMap(),
        val bodyStyles: Map<Int, LevelStyle> = emptyMap(),
        val otherStyles: Map<Int, LevelStyle> = emptyMap()
    )

    fun buildPresentationHtml(
        file: File,
        mediaOutputDir: File,
        singleSlideIndex: Int? = null,
        isDarkUi: Boolean = false,
        fallbackTitle: String = ""
    ): String {
        if (!file.exists() || file.length() == 0L) {
            return wrapPresentationShell("<div class='empty-state'>Порожня презентація</div>", 960.0, 540.0, singleSlideIndex != null, isDarkUi)
        }
        if (!OfficeDocumentEngine.isZipArchive(file)) {
            val deck = LegacyAndArchiveFormatEngine.readLegacyPpt(file, mediaOutputDir)
            return buildLegacyDeckHtml(deck, singleSlideIndex, isDarkUi, fallbackTitle)
        }
        val entries = OfficeDocumentEngine.unzipFileEntries(file)
        if (entries.isEmpty()) {
            return wrapPresentationShell("<div class='empty-state'>Порожня презентація</div>", 960.0, 540.0, singleSlideIndex != null, isDarkUi)
        }
        return buildPresentationHtmlFromEntries(entries, mediaOutputDir, singleSlideIndex, isDarkUi)
    }

    internal fun buildPresentationHtmlFromEntries(
        entries: Map<String, ByteArray>,
        mediaOutputDir: File,
        singleSlideIndex: Int? = null,
        isDarkUi: Boolean = false
    ): String {
        mediaOutputDir.mkdirs()
        val presDoc = OoxmlHeavyHelpers.parseDomEntry(entries, "ppt/presentation.xml")
        val (slideWPt, slideHPt) = parsePresentationSizePt(presDoc)

        val presRels = OfficeDocumentEngine.parseRelationshipsForPpt(
            OfficeDocumentEngine.findTextEntry(entries, "ppt/_rels/presentation.xml.rels")
        )
        val presRelById = presRels.filter { !it.isExternal }.associateBy { it.id }

        // Default presentation theme
        val defaultThemePath = presRels.firstOrNull { !it.isExternal && it.type.contains("theme", true) }
            ?.let { OfficeDocumentEngine.resolveZipTarget("ppt/", it.target) }
            ?: entries.keys.firstOrNull { it.lowercase().startsWith("ppt/theme/") && it.lowercase().endsWith(".xml") }
        val defaultThemeColors = OoxmlHeavyHelpers.parseThemeSchemeColors(
            OoxmlHeavyHelpers.parseDomEntry(entries, OfficeDocumentEngine.findEntryKey(entries, defaultThemePath.orEmpty()))
        )

        // Default text styles from presentation.xml if present
        val presDefaultStyles = presDoc?.documentElement?.let {
            OoxmlHeavyHelpers.firstChild(it, "defaultTextStyle")
        }?.let { parseListStyles(it, defaultThemeColors, emptyMap()) } ?: emptyMap()

        val orderedSlideKeys = parseSlideOrder(presDoc, presRelById, entries)
        if (orderedSlideKeys.isEmpty()) {
            return wrapPresentationShell("<div class='empty-state'>Слайди не знайдено</div>", slideWPt, slideHPt, singleSlideIndex != null, isDarkUi)
        }

        val masterCache = HashMap<String, PartContext>()
        val layoutCache = HashMap<String, PartContext>()
        val slidesHtml = StringBuilder()

        val indicesToRender = if (singleSlideIndex != null) {
            listOf(singleSlideIndex.coerceIn(0, orderedSlideKeys.lastIndex))
        } else {
            orderedSlideKeys.indices.toList()
        }

        for (slideIdx in indicesToRender) {
            val slideKey = orderedSlideKeys[slideIdx]
            val slideDir = slideKey.substringBeforeLast('/', "ppt/slides").let { if (it.isEmpty()) "" else "$it/" }
            val slideName = slideKey.substringAfterLast('/')
            val slideRels = OfficeDocumentEngine.parseRelationshipsForPpt(
                OfficeDocumentEngine.findTextEntry(entries, "${slideDir}_rels/$slideName.rels")
            )
            val slideRelById = slideRels.filter { !it.isExternal }.associateBy { it.id }
            val slideDoc = OoxmlHeavyHelpers.parseDomEntry(entries, slideKey)

            // Resolve Layout
            val layoutTarget = slideRels.firstOrNull { !it.isExternal && it.type.contains("slideLayout", true) }
                ?.let { OfficeDocumentEngine.resolveZipTarget(slideDir, it.target) }
                ?.let { OfficeDocumentEngine.findEntryKey(entries, it) }
            val layoutCtx = layoutTarget?.let { lk ->
                layoutCache.getOrPut(lk) {
                    buildLayoutContext(lk, entries, defaultThemeColors, masterCache)
                }
            }
            val masterCtx = layoutTarget?.let { lk ->
                val lDir = lk.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                val lRels = OfficeDocumentEngine.parseRelationshipsForPpt(
                    OfficeDocumentEngine.findTextEntry(entries, "${lDir}_rels/${lk.substringAfterLast('/')}.rels")
                )
                val mKey = lRels.firstOrNull { !it.isExternal && it.type.contains("slideMaster", true) }
                    ?.let { OfficeDocumentEngine.resolveZipTarget(lDir, it.target) }
                    ?.let { OfficeDocumentEngine.findEntryKey(entries, it) }
                mKey?.let { masterCache[it] }
            }

            val baseTheme = layoutCtx?.themeColors ?: masterCtx?.themeColors ?: defaultThemeColors
            val slideClrMap = parseClrMapOverride(
                slideDoc?.documentElement,
                layoutCtx?.clrMap ?: masterCtx?.clrMap ?: defaultClrMap()
            )
            val slideCtx = PartContext(
                zipPath = slideKey,
                baseDir = slideDir,
                relById = slideRelById,
                doc = slideDoc,
                clrMap = slideClrMap,
                themeColors = baseTheme,
                phByTypeIdx = emptyMap(),
                phByIdx = emptyMap(),
                phByType = emptyMap(),
                otherStyles = presDefaultStyles
            )

            val renderedSlide = renderSingleSlideHtml(
                slideIdx = slideIdx,
                totalSlides = orderedSlideKeys.size,
                slideWPt = slideWPt,
                slideHPt = slideHPt,
                entries = entries,
                mediaOutputDir = mediaOutputDir,
                slideCtx = slideCtx,
                layoutCtx = layoutCtx,
                masterCtx = masterCtx,
                interactive = singleSlideIndex == null
            )
            slidesHtml.append(renderedSlide)
        }

        return wrapPresentationShell(slidesHtml.toString(), slideWPt, slideHPt, singleSlideIndex != null, isDarkUi)
    }

    private fun buildLayoutContext(
        layoutKey: String,
        entries: Map<String, ByteArray>,
        defaultTheme: Map<String, String>,
        masterCache: MutableMap<String, PartContext>
    ): PartContext {
        val layoutDir = layoutKey.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val layoutName = layoutKey.substringAfterLast('/')
        val layoutRels = OfficeDocumentEngine.parseRelationshipsForPpt(
            OfficeDocumentEngine.findTextEntry(entries, "${layoutDir}_rels/$layoutName.rels")
        )
        val layoutRelById = layoutRels.filter { !it.isExternal }.associateBy { it.id }
        val layoutDoc = OoxmlHeavyHelpers.parseDomEntry(entries, layoutKey)

        val masterKey = layoutRels.firstOrNull { !it.isExternal && it.type.contains("slideMaster", true) }
            ?.let { OfficeDocumentEngine.resolveZipTarget(layoutDir, it.target) }
            ?.let { OfficeDocumentEngine.findEntryKey(entries, it) }
        val masterCtx = masterKey?.let { mk ->
            masterCache.getOrPut(mk) { buildMasterContext(mk, entries, defaultTheme) }
        }

        val theme = masterCtx?.themeColors ?: defaultTheme
        val clrMap = parseClrMapOverride(layoutDoc?.documentElement, masterCtx?.clrMap ?: defaultClrMap())
        val phList = collectPlaceholders(layoutDoc, theme, clrMap)
        return buildPartContextWithPlaceholders(layoutKey, layoutDir, layoutRelById, layoutDoc, clrMap, theme, phList)
    }

    private fun buildMasterContext(
        masterKey: String,
        entries: Map<String, ByteArray>,
        defaultTheme: Map<String, String>
    ): PartContext {
        val mDir = masterKey.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val mName = masterKey.substringAfterLast('/')
        val mRels = OfficeDocumentEngine.parseRelationshipsForPpt(
            OfficeDocumentEngine.findTextEntry(entries, "${mDir}_rels/$mName.rels")
        )
        val mRelById = mRels.filter { !it.isExternal }.associateBy { it.id }
        val mDoc = OoxmlHeavyHelpers.parseDomEntry(entries, masterKey)

        val masterThemePath = mRels.firstOrNull { !it.isExternal && it.type.contains("theme", true) }
            ?.let { OfficeDocumentEngine.resolveZipTarget(mDir, it.target) }
            ?.let { OfficeDocumentEngine.findEntryKey(entries, it) }
        val theme = masterThemePath?.let {
            OoxmlHeavyHelpers.parseThemeSchemeColors(OoxmlHeavyHelpers.parseDomEntry(entries, it))
        }?.takeIf { it.isNotEmpty() } ?: defaultTheme

        val clrMap = parseMasterClrMap(mDoc?.documentElement)
        val phList = collectPlaceholders(mDoc, theme, clrMap)

        val txStylesEl = mDoc?.documentElement?.let { OoxmlHeavyHelpers.firstChild(it, "txStyles") }
        val titleStyles = txStylesEl?.let { OoxmlHeavyHelpers.firstChild(it, "titleStyle") }
            ?.let { parseListStyles(it, theme, clrMap) } ?: emptyMap()
        val bodyStyles = txStylesEl?.let { OoxmlHeavyHelpers.firstChild(it, "bodyStyle") }
            ?.let { parseListStyles(it, theme, clrMap) } ?: emptyMap()
        val otherStyles = txStylesEl?.let { OoxmlHeavyHelpers.firstChild(it, "otherStyle") }
            ?.let { parseListStyles(it, theme, clrMap) } ?: emptyMap()

        return buildPartContextWithPlaceholders(
            masterKey, mDir, mRelById, mDoc, clrMap, theme, phList,
            titleStyles = titleStyles, bodyStyles = bodyStyles, otherStyles = otherStyles
        )
    }

    private fun buildPartContextWithPlaceholders(
        zipPath: String,
        baseDir: String,
        relById: Map<String, OfficeDocumentEngine.PptZipRel>,
        doc: Document?,
        clrMap: Map<String, String>,
        themeColors: Map<String, String>,
        phList: List<PhEntry>,
        titleStyles: Map<Int, LevelStyle> = emptyMap(),
        bodyStyles: Map<Int, LevelStyle> = emptyMap(),
        otherStyles: Map<Int, LevelStyle> = emptyMap()
    ): PartContext {
        val byTypeIdx = HashMap<Pair<String, String>, PhEntry>()
        val byIdx = HashMap<String, PhEntry>()
        val byType = HashMap<String, PhEntry>()
        phList.forEach { ph ->
            byTypeIdx.putIfAbsent(ph.type to ph.idx, ph)
            if (ph.idx.isNotEmpty()) byIdx.putIfAbsent(ph.idx, ph)
            if (ph.type.isNotEmpty()) byType.putIfAbsent(ph.type, ph)
        }
        return PartContext(
            zipPath, baseDir, relById, doc, clrMap, themeColors,
            byTypeIdx, byIdx, byType, titleStyles, bodyStyles, otherStyles
        )
    }

    private fun collectPlaceholders(
        doc: Document?,
        theme: Map<String, String>,
        clrMap: Map<String, String>
    ): List<PhEntry> {
        val spTree = doc?.documentElement
            ?.let { OoxmlHeavyHelpers.firstChild(it, "cSld") }
            ?.let { OoxmlHeavyHelpers.firstChild(it, "spTree") } ?: return emptyList()
        val out = mutableListOf<PhEntry>()
        for (child in OoxmlHeavyHelpers.childElements(spTree)) {
            if (OoxmlHeavyHelpers.localName(child) != "sp") continue
            val ph = findPhTag(child) ?: continue
            val rawType = OoxmlHeavyHelpers.attr(ph, "type").lowercase()
            val idx = OoxmlHeavyHelpers.attr(ph, "idx")
            val normType = normalizePhType(rawType, hasIdx = idx.isNotEmpty())
            val spPr = OoxmlHeavyHelpers.firstChild(child, "spPr")
            val xfrm = parseXfrm(OoxmlHeavyHelpers.firstChild(spPr ?: child, "xfrm"))
            val txBody = OoxmlHeavyHelpers.firstChild(child, "txBody")
            val bodyProps = txBody?.let { parseBodyProps(OoxmlHeavyHelpers.firstChild(it, "bodyPr")) }
            val lstStyles = txBody?.let { OoxmlHeavyHelpers.firstChild(it, "lstStyle") }
                ?.let { parseListStyles(it, theme, clrMap) } ?: emptyMap()
            out.add(PhEntry(normType, idx, child, xfrm, bodyProps, lstStyles))
        }
        return out
    }

    private fun renderSingleSlideHtml(
        slideIdx: Int,
        totalSlides: Int,
        slideWPt: Double,
        slideHPt: Double,
        entries: Map<String, ByteArray>,
        mediaOutputDir: File,
        slideCtx: PartContext,
        layoutCtx: PartContext?,
        masterCtx: PartContext?,
        interactive: Boolean
    ): String {
        val sb = StringBuilder()
        val slideRoot = slideCtx.doc?.documentElement
        val slideCSld = slideRoot?.let { OoxmlHeavyHelpers.firstChild(it, "cSld") }
        val layoutCSld = layoutCtx?.doc?.documentElement?.let { OoxmlHeavyHelpers.firstChild(it, "cSld") }
        val masterCSld = masterCtx?.doc?.documentElement?.let { OoxmlHeavyHelpers.firstChild(it, "cSld") }

        val bgStyle = resolveBackgroundCss(slideCSld, slideCtx, entries, mediaOutputDir, "s${slideIdx + 1}_bg")
            ?: layoutCtx?.let { resolveBackgroundCss(layoutCSld, it, entries, mediaOutputDir, "l${slideIdx + 1}_bg") }
            ?: masterCtx?.let { resolveBackgroundCss(masterCSld, it, entries, mediaOutputDir, "m${slideIdx + 1}_bg") }
            ?: "background:${OoxmlHeavyHelpers.resolveDrawingColorCss(null, slideCtx.themeColors, slideCtx.clrMap) ?: slideCtx.themeColors[slideCtx.clrMap["bg1"] ?: "lt1"] ?: "#FFFFFF"};"

        val clickAttr = if (interactive) {
            " onclick=\"window.FolioBridge && window.FolioBridge.onSlideClick($slideIdx)\""
        } else ""

        sb.append("<div class=\"slide-card\" data-slide=\"$slideIdx\"$clickAttr>")
        if (interactive) {
            sb.append("<div class=\"slide-meta\">${slideIdx + 1} / $totalSlides</div>")
        }
        sb.append("<div class=\"slide-viewport\" data-w=\"$slideWPt\" data-h=\"$slideHPt\">")
        sb.append("<div class=\"slide-canvas\" style=\"width:${slideWPt}px;height:${slideHPt}px;$bgStyle\">")

        val layoutShowMaster = layoutCtx?.doc?.documentElement?.let { OoxmlHeavyHelpers.attr(it, "showMasterSp") } != "0"
        val slideShowMaster = slideRoot?.let { OoxmlHeavyHelpers.attr(it, "showMasterSp") } != "0"

        // 1. Render Master non-placeholder decorative shapes
        if (masterCtx != null && layoutShowMaster && slideShowMaster && masterCSld != null) {
            OoxmlHeavyHelpers.firstChild(masterCSld, "spTree")?.let { tree ->
                renderSpTree(
                    tree, null, entries, mediaOutputDir, masterCtx, layoutCtx = null, masterCtx = masterCtx,
                    slideTag = "m${slideIdx + 1}", isTemplateLayer = true, sb = sb
                )
            }
        }
        // 2. Render Layout non-placeholder decorative shapes
        if (layoutCtx != null && slideShowMaster && layoutCSld != null) {
            OoxmlHeavyHelpers.firstChild(layoutCSld, "spTree")?.let { tree ->
                renderSpTree(
                    tree, null, entries, mediaOutputDir, layoutCtx, layoutCtx = null, masterCtx = masterCtx,
                    slideTag = "l${slideIdx + 1}", isTemplateLayer = true, sb = sb
                )
            }
        }
        // 3. Render Slide's own spTree
        if (slideCSld != null) {
            OoxmlHeavyHelpers.firstChild(slideCSld, "spTree")?.let { tree ->
                renderSpTree(
                    tree, null, entries, mediaOutputDir, slideCtx, layoutCtx = layoutCtx, masterCtx = masterCtx,
                    slideTag = "s${slideIdx + 1}", isTemplateLayer = false, sb = sb
                )
            }
        }

        sb.append("</div></div></div>\n")
        return sb.toString()
    }

    private var shapeSeqCounter = 0

    private fun renderSpTree(
        container: Element,
        groupStack: GroupMap?,
        entries: Map<String, ByteArray>,
        mediaOutputDir: File,
        ownerCtx: PartContext,
        layoutCtx: PartContext?,
        masterCtx: PartContext?,
        slideTag: String,
        isTemplateLayer: Boolean,
        sb: StringBuilder
    ) {
        for (node in OoxmlHeavyHelpers.childElements(container)) {
            val tag = OoxmlHeavyHelpers.localName(node)
            if (tag == "AlternateContent") {
                val choice = OoxmlHeavyHelpers.firstChild(node, "Choice")
                if (choice != null) {
                    renderSpTree(choice, groupStack, entries, mediaOutputDir, ownerCtx, layoutCtx, masterCtx, slideTag, isTemplateLayer, sb)
                } else {
                    OoxmlHeavyHelpers.firstChild(node, "Fallback")?.let { fb ->
                        renderSpTree(fb, groupStack, entries, mediaOutputDir, ownerCtx, layoutCtx, masterCtx, slideTag, isTemplateLayer, sb)
                    }
                }
                continue
            }
            when (tag) {
                "grpSp" -> {
                    val grpSpPr = OoxmlHeavyHelpers.firstChild(node, "grpSpPr")
                    val rawGrpXfrm = parseXfrm(OoxmlHeavyHelpers.firstChild(grpSpPr ?: node, "xfrm"))
                    val chOffEl = grpSpPr?.let { OoxmlHeavyHelpers.firstChild(it, "xfrm") }?.let { OoxmlHeavyHelpers.firstChild(it, "chOff") }
                    val chExtEl = grpSpPr?.let { OoxmlHeavyHelpers.firstChild(it, "xfrm") }?.let { OoxmlHeavyHelpers.firstChild(it, "chExt") }
                    val chX = (OoxmlHeavyHelpers.attr(chOffEl, "x").toDoubleOrNull() ?: 0.0) / EMU_PER_PT
                    val chY = (OoxmlHeavyHelpers.attr(chOffEl, "y").toDoubleOrNull() ?: 0.0) / EMU_PER_PT
                    val chW = ((OoxmlHeavyHelpers.attr(chExtEl, "cx").toDoubleOrNull() ?: (rawGrpXfrm.wPt * EMU_PER_PT)) / EMU_PER_PT)
                        .let { if (it > 0) it else rawGrpXfrm.wPt }
                    val chH = ((OoxmlHeavyHelpers.attr(chExtEl, "cy").toDoubleOrNull() ?: (rawGrpXfrm.hPt * EMU_PER_PT)) / EMU_PER_PT)
                        .let { if (it > 0) it else rawGrpXfrm.hPt }
                    val mappedGrpBox = applyGroupMap(rawGrpXfrm, groupStack)
                    val childMap = if (mappedGrpBox.valid) {
                        GroupMap(mappedGrpBox, chX, chY, chW, chH)
                    } else groupStack
                    renderSpTree(node, childMap, entries, mediaOutputDir, ownerCtx, layoutCtx, masterCtx, slideTag, isTemplateLayer, sb)
                }
                "sp" -> {
                    val ph = findPhTag(node)
                    if (isTemplateLayer && ph != null) continue // Master/Layout placeholders are templates, not rendered directly
                    renderShapeHtml(node, groupStack, entries, mediaOutputDir, ownerCtx, layoutCtx, masterCtx, slideTag, sb)
                }
                "cxnSp" -> {
                    renderConnectorHtml(node, groupStack, ownerCtx, sb)
                }
                "pic" -> {
                    if (isTemplateLayer && findPhTag(node) != null) continue
                    renderPictureHtml(node, groupStack, entries, mediaOutputDir, ownerCtx, slideTag, sb)
                }
                "graphicFrame" -> {
                    renderGraphicFrameHtml(node, groupStack, entries, mediaOutputDir, ownerCtx, slideTag, sb)
                }
            }
        }
    }

    private fun findPhTag(sp: Element): Element? {
        val nvSpPr = OoxmlHeavyHelpers.firstChild(sp, "nvSpPr")
            ?: OoxmlHeavyHelpers.firstChild(sp, "nvPicPr")
            ?: OoxmlHeavyHelpers.firstChild(sp, "nvGraphicFramePr") ?: return null
        val nvPr = OoxmlHeavyHelpers.firstChild(nvSpPr, "nvPr") ?: return null
        return OoxmlHeavyHelpers.firstChild(nvPr, "ph")
    }

    private fun normalizePhType(rawType: String, hasIdx: Boolean): String {
        val t = rawType.trim().lowercase()
        return when {
            t.isEmpty() && hasIdx -> "body"
            t == "obj" -> "body"
            else -> t
        }
    }

    private fun lookupPlaceholder(ctx: PartContext?, type: String, idx: String): PhEntry? {
        if (ctx == null) return null
        if (idx.isNotEmpty() && type.isNotEmpty()) {
            ctx.phByTypeIdx[type to idx]?.let { return it }
        }
        if (idx.isNotEmpty()) {
            ctx.phByIdx[idx]?.let { return it }
        }
        if (type.isNotEmpty()) {
            ctx.phByType[type]?.let { return it }
            if (type == "ctrtitle") ctx.phByType["title"]?.let { return it }
            if (type == "subtitle") ctx.phByType["body"]?.let { return it }
        }
        return null
    }

    private fun renderShapeHtml(
        sp: Element,
        groupStack: GroupMap?,
        entries: Map<String, ByteArray>,
        mediaOutputDir: File,
        ownerCtx: PartContext,
        layoutCtx: PartContext?,
        masterCtx: PartContext?,
        slideTag: String,
        sb: StringBuilder
    ) {
        val phEl = findPhTag(sp)
        val rawPhType = OoxmlHeavyHelpers.attr(phEl, "type").lowercase()
        val phIdx = OoxmlHeavyHelpers.attr(phEl, "idx")
        val phType = normalizePhType(rawPhType, hasIdx = phIdx.isNotEmpty())
        if (phType in setOf("sldnum", "ftr", "dt", "hdr")) {
            // Keep chrome only if it actually has non-placeholder text? Actually render subtle chrome if present!
        }

        val layoutPh = if (phEl != null) lookupPlaceholder(layoutCtx, phType, phIdx) else null
        val masterPh = if (phEl != null) lookupPlaceholder(masterCtx, phType, phIdx) else null

        val spPr = OoxmlHeavyHelpers.firstChild(sp, "spPr")
        val layoutSpPr = layoutPh?.spElement?.let { OoxmlHeavyHelpers.firstChild(it, "spPr") }
        val masterSpPr = masterPh?.spElement?.let { OoxmlHeavyHelpers.firstChild(it, "spPr") }

        val rawXfrm = parseXfrm(spPr?.let { OoxmlHeavyHelpers.firstChild(it, "xfrm") }).takeIf { it.valid }
            ?: layoutPh?.xfrm?.takeIf { it.valid }
            ?: masterPh?.xfrm?.takeIf { it.valid }
            ?: return
        val xfrm = applyGroupMap(rawXfrm, groupStack)
        if (!xfrm.valid || xfrm.wPt < 1.0 || xfrm.hPt < 1.0) return

        // Geometry
        val prstGeom = OoxmlHeavyHelpers.attr(spPr?.let { OoxmlHeavyHelpers.firstChild(it, "prstGeom") }, "prst").ifBlank {
            OoxmlHeavyHelpers.attr(layoutSpPr?.let { OoxmlHeavyHelpers.firstChild(it, "prstGeom") }, "prst").ifBlank {
                OoxmlHeavyHelpers.attr(masterSpPr?.let { OoxmlHeavyHelpers.firstChild(it, "prstGeom") }, "prst").ifBlank { "rect" }
            }
        }

        // Resolve <p:style> theme fill/border/font references
        val styleEl = OoxmlHeavyHelpers.firstChild(sp, "style")
            ?: layoutPh?.spElement?.let { OoxmlHeavyHelpers.firstChild(it, "style") }
            ?: masterPh?.spElement?.let { OoxmlHeavyHelpers.firstChild(it, "style") }
        val styleFillClr = styleEl?.let { OoxmlHeavyHelpers.firstChild(it, "fillRef") }?.let { ref ->
            val idx = OoxmlHeavyHelpers.attr(ref, "idx").toIntOrNull() ?: 0
            if (idx > 0) OoxmlHeavyHelpers.resolveDrawingColorCss(OoxmlHeavyHelpers.findColorChild(ref), ownerCtx.themeColors, ownerCtx.clrMap) else null
        }
        val styleLnClr = styleEl?.let { OoxmlHeavyHelpers.firstChild(it, "lnRef") }?.let { ref ->
            val idx = OoxmlHeavyHelpers.attr(ref, "idx").toIntOrNull() ?: 0
            if (idx > 0) OoxmlHeavyHelpers.resolveDrawingColorCss(OoxmlHeavyHelpers.findColorChild(ref), ownerCtx.themeColors, ownerCtx.clrMap) else null
        }
        val styleFontClr = styleEl?.let { OoxmlHeavyHelpers.firstChild(it, "fontRef") }?.let { ref ->
            OoxmlHeavyHelpers.resolveDrawingColorCss(OoxmlHeavyHelpers.findColorChild(ref), ownerCtx.themeColors, ownerCtx.clrMap)
        }

        // Fill resolution (explicit on sp -> layout -> master -> styleRef)
        val fillCss = resolveShapeFillCss(spPr, ownerCtx, entries, mediaOutputDir, slideTag)
            ?: (if (!hasExplicitNoFill(spPr)) resolveShapeFillCss(layoutSpPr, layoutCtx ?: ownerCtx, entries, mediaOutputDir, slideTag) else null)
            ?: (if (!hasExplicitNoFill(spPr) && !hasExplicitNoFill(layoutSpPr)) resolveShapeFillCss(masterSpPr, masterCtx ?: ownerCtx, entries, mediaOutputDir, slideTag) else null)
            ?: (if (!hasExplicitNoFill(spPr) && !hasExplicitFill(spPr)) styleFillClr else null)

        // Border resolution
        val lnEl = spPr?.let { OoxmlHeavyHelpers.firstChild(it, "ln") }
            ?: layoutSpPr?.let { OoxmlHeavyHelpers.firstChild(it, "ln") }
            ?: masterSpPr?.let { OoxmlHeavyHelpers.firstChild(it, "ln") }
        val (borderWidthPt, borderColorCss) = resolveBorder(lnEl, ownerCtx, styleLnClr)

        // Body properties
        val txBody = OoxmlHeavyHelpers.firstChild(sp, "txBody")
        val bodyProps = parseBodyProps(txBody?.let { OoxmlHeavyHelpers.firstChild(it, "bodyPr") })
            ?: layoutPh?.bodyProps
            ?: masterPh?.bodyProps
            ?: BodyProps()

        // Cascading list styles: master txStyles -> master ph -> layout ph -> shape lstStyle
        val txMasterBucket = when (phType) {
            "title", "ctrtitle" -> masterCtx?.titleStyles ?: emptyMap()
            "body", "subtitle", "obj" -> masterCtx?.bodyStyles ?: emptyMap()
            else -> masterCtx?.otherStyles ?: ownerCtx.otherStyles
        }
        val shapeLstStyles = txBody?.let { OoxmlHeavyHelpers.firstChild(it, "lstStyle") }
            ?.let { parseListStyles(it, ownerCtx.themeColors, ownerCtx.clrMap) } ?: emptyMap()

        val defaultPhFontPt = when (phType) {
            "ctrtitle", "title" -> 36.0
            "subtitle" -> 22.0
            "body" -> 18.0
            "sldnum", "ftr", "dt", "hdr" -> 11.0
            else -> 16.0
        }

        val paragraphsHtml = if (txBody != null) {
            renderTxBodyParagraphs(
                txBody = txBody,
                bodyProps = bodyProps,
                txMasterBucket = txMasterBucket,
                masterPhStyles = masterPh?.lstStyles ?: emptyMap(),
                layoutPhStyles = layoutPh?.lstStyles ?: emptyMap(),
                shapeLstStyles = shapeLstStyles,
                ctx = ownerCtx,
                defaultFontPt = defaultPhFontPt,
                styleFontClr = styleFontClr,
                defaultAlign = if (phType == "ctrtitle" || phType == "subtitle") "center" else "left"
            )
        } else ""

        if (paragraphsHtml.isEmpty() && fillCss == null && borderWidthPt <= 0.0) return

        val boxCss = buildBoxPositionCss(xfrm)
        val justifyCss = when (bodyProps.anchor) {
            "ctr" -> "center"
            "b" -> "flex-end"
            else -> "flex-start"
        }

        val isSimpleBox = prstGeom.equals("rect", true) ||
            prstGeom.equals("roundRect", true) ||
            prstGeom.equals("round1Rect", true) ||
            prstGeom.equals("ellipse", true) ||
            prstGeom.equals("oval", true)

        sb.append("<div class=\"ppt-sp\" style=\"$boxCss\">")
        if (isSimpleBox) {
            val radiusCss = when (prstGeom.lowercase()) {
                "ellipse", "oval" -> "border-radius:50%;"
                "roundrect", "round1rect" -> "border-radius:10px;"
                else -> ""
            }
            val bgAttr = fillCss ?: ""
            val bdrAttr = if (borderWidthPt > 0 && borderColorCss != null) {
                "border:${String.format(Locale.US, "%.2f", borderWidthPt)}px solid $borderColorCss;"
            } else ""
            sb.append(
                "<div class=\"ppt-sp-inner\" style=\"width:100%;height:100%;box-sizing:border-box;$bgAttr$bdrAttr$radiusCss" +
                    "padding:${bodyProps.tInsPt}px ${bodyProps.rInsPt}px ${bodyProps.bInsPt}px ${bodyProps.lInsPt}px;" +
                    "display:flex;flex-direction:column;justify-content:$justifyCss;overflow:visible;\">"
            )
            sb.append(paragraphsHtml)
            sb.append("</div>")
        } else {
            // Render exact SVG preset shape behind text
            sb.append(renderPresetShapeSvg(prstGeom, xfrm.wPt, xfrm.hPt, fillCss, borderWidthPt, borderColorCss))
            if (paragraphsHtml.isNotEmpty()) {
                sb.append(
                    "<div class=\"ppt-sp-inner\" style=\"position:relative;z-index:1;width:100%;height:100%;box-sizing:border-box;" +
                        "padding:${bodyProps.tInsPt}px ${bodyProps.rInsPt}px ${bodyProps.bInsPt}px ${bodyProps.lInsPt}px;" +
                        "display:flex;flex-direction:column;justify-content:$justifyCss;\">"
                )
                sb.append(paragraphsHtml)
                sb.append("</div>")
            }
        }
        sb.append("</div>")
    }

    private fun renderTxBodyParagraphs(
        txBody: Element,
        bodyProps: BodyProps,
        txMasterBucket: Map<Int, LevelStyle>,
        masterPhStyles: Map<Int, LevelStyle>,
        layoutPhStyles: Map<Int, LevelStyle>,
        shapeLstStyles: Map<Int, LevelStyle>,
        ctx: PartContext,
        defaultFontPt: Double,
        styleFontClr: String?,
        defaultAlign: String
    ): String {
        val pElements = OoxmlHeavyHelpers.childrenNamed(txBody, "p")
        if (pElements.isEmpty()) return ""
        val sb = StringBuilder()
        var autoNumIdx = 1
        var anyText = false

        for (p in pElements) {
            val pPr = OoxmlHeavyHelpers.firstChild(p, "pPr")
            val lvl = (OoxmlHeavyHelpers.attr(pPr, "lvl").toIntOrNull() ?: 0).coerceIn(0, 8)
            val cascaded = mergeLevelStyles(
                txMasterBucket[lvl],
                masterPhStyles[lvl],
                layoutPhStyles[lvl],
                shapeLstStyles[lvl]
            )
            val algnRaw = OoxmlHeavyHelpers.attr(pPr, "algn").ifBlank { cascaded.algn.orEmpty() }
            val alignCss = when (algnRaw.lowercase()) {
                "ctr" -> "center"
                "r" -> "right"
                "just" -> "justify"
                else -> defaultAlign
            }
            val marLPt = OoxmlHeavyHelpers.attr(pPr, "marL").toDoubleOrNull()?.div(EMU_PER_PT) ?: cascaded.marLPt ?: 0.0
            val indentPt = OoxmlHeavyHelpers.attr(pPr, "indent").toDoubleOrNull()?.div(EMU_PER_PT) ?: cascaded.indentPt ?: 0.0
            val spcBef = pPr?.let { OoxmlHeavyHelpers.firstChild(it, "spcBef") }?.let { parseSpacingPt(it) } ?: cascaded.spcBefPt ?: 0.0
            val spcAft = pPr?.let { OoxmlHeavyHelpers.firstChild(it, "spcAft") }?.let { parseSpacingPt(it) } ?: cascaded.spcAftPt ?: 2.0
            val lnSpc = pPr?.let { OoxmlHeavyHelpers.firstChild(it, "lnSpc") }?.let { parseLineHeight(it) } ?: cascaded.lineHeight ?: 1.18

            // Bullets
            val hasBuNone = pPr?.let { OoxmlHeavyHelpers.firstChild(it, "buNone") } != null
            val pBuChar = pPr?.let { OoxmlHeavyHelpers.firstChild(it, "buChar") }?.let { OoxmlHeavyHelpers.attr(it, "char") }
            val pBuAutoNum = pPr?.let { OoxmlHeavyHelpers.firstChild(it, "buAutoNum") } != null
            val bulletStr = when {
                hasBuNone -> ""
                !pBuChar.isNullOrEmpty() -> "$pBuChar "
                pBuAutoNum -> "${autoNumIdx++}. "
                cascaded.bulletNone == true -> ""
                !cascaded.bulletChar.isNullOrEmpty() -> "${cascaded.bulletChar} "
                cascaded.bulletAutoNum -> "${autoNumIdx++}. "
                else -> ""
            }

            // Paragraph default run properties
            val pDefRPr = pPr?.let { OoxmlHeavyHelpers.firstChild(it, "defRPr") }
            val defSz = OoxmlHeavyHelpers.attr(pDefRPr, "sz").toDoubleOrNull()?.div(100.0)
                ?: cascaded.defSzPt ?: defaultFontPt
            val defBold = parseBoolAttr(OoxmlHeavyHelpers.attr(pDefRPr, "b")) ?: cascaded.defBold ?: false
            val defItalic = parseBoolAttr(OoxmlHeavyHelpers.attr(pDefRPr, "i")) ?: cascaded.defItalic ?: false
            val defClr = pDefRPr?.let { OoxmlHeavyHelpers.resolveSolidFillCss(it, ctx.themeColors, ctx.clrMap) }
                ?: cascaded.defColorCss ?: styleFontClr ?: (ctx.themeColors[ctx.clrMap["tx1"] ?: "dk1"] ?: "#1F2421")
            val defFont = parseFontName(pDefRPr) ?: cascaded.defFontFamily

            val runsHtml = StringBuilder()
            if (bulletStr.isNotEmpty()) {
                val bSz = (defSz * bodyProps.fontScale).coerceIn(7.0, 96.0)
                runsHtml.append("<span class=\"ppt-bu\" style=\"color:$defClr;font-size:${String.format(Locale.US, "%.2f", bSz)}px;\">${OoxmlHeavyHelpers.escapeHtml(bulletStr)}</span>")
            }

            for (child in OoxmlHeavyHelpers.childElements(p)) {
                when (OoxmlHeavyHelpers.localName(child)) {
                    "r", "fld" -> {
                        val tEl = OoxmlHeavyHelpers.firstChild(child, "t")
                        val rawTxt = tEl?.textContent.orEmpty()
                        if (rawTxt.isEmpty()) continue
                        anyText = true
                        val rPr = OoxmlHeavyHelpers.firstChild(child, "rPr")
                        val sz = (OoxmlHeavyHelpers.attr(rPr, "sz").toDoubleOrNull()?.div(100.0) ?: defSz) * bodyProps.fontScale
                        val isBold = parseBoolAttr(OoxmlHeavyHelpers.attr(rPr, "b")) ?: defBold
                        val isItalic = parseBoolAttr(OoxmlHeavyHelpers.attr(rPr, "i")) ?: defItalic
                        val uVal = OoxmlHeavyHelpers.attr(rPr, "u")
                        val isUnderline = uVal.isNotEmpty() && !uVal.equals("none", true)
                        val strikeVal = OoxmlHeavyHelpers.attr(rPr, "strike")
                        val isStrike = strikeVal.isNotEmpty() && !strikeVal.equals("noStrike", true)
                        val rClr = rPr?.let { OoxmlHeavyHelpers.resolveSolidFillCss(it, ctx.themeColors, ctx.clrMap) } ?: defClr
                        val rFont = parseFontName(rPr) ?: defFont

                        val styleCss = buildString {
                            append("font-size:${String.format(Locale.US, "%.2f", sz.coerceIn(6.5, 110.0))}px;")
                            append("color:$rClr;")
                            if (isBold) append("font-weight:700;")
                            if (isItalic) append("font-style:italic;")
                            if (isUnderline && isStrike) append("text-decoration:underline line-through;")
                            else if (isUnderline) append("text-decoration:underline;")
                            else if (isStrike) append("text-decoration:line-through;")
                            if (!rFont.isNullOrBlank()) append("font-family:'${OoxmlHeavyHelpers.escapeCssString(rFont)}','Noto Sans',sans-serif;")
                        }
                        runsHtml.append("<span style=\"$styleCss\">${OoxmlHeavyHelpers.escapeHtml(rawTxt)}</span>")
                    }
                    "br" -> runsHtml.append("<br/>")
                }
            }

            if (runsHtml.isNotEmpty()) {
                sb.append(
                    "<div class=\"ppt-p\" style=\"text-align:$alignCss;" +
                        "margin-left:${String.format(Locale.US, "%.1f", max(0.0, marLPt))}px;" +
                        "text-indent:${String.format(Locale.US, "%.1f", indentPt)}px;" +
                        "margin-top:${String.format(Locale.US, "%.1f", spcBef)}px;" +
                        "margin-bottom:${String.format(Locale.US, "%.1f", spcAft)}px;" +
                        "line-height:${String.format(Locale.US, "%.2f", lnSpc)};\">"
                )
                sb.append(runsHtml)
                sb.append("</div>")
            }
        }
        return if (anyText) sb.toString() else ""
    }

    private fun renderConnectorHtml(
        cxnSp: Element,
        groupStack: GroupMap?,
        ctx: PartContext,
        sb: StringBuilder
    ) {
        val spPr = OoxmlHeavyHelpers.firstChild(cxnSp, "spPr") ?: return
        val rawXfrm = parseXfrm(OoxmlHeavyHelpers.firstChild(spPr, "xfrm"))
        val xfrm = applyGroupMap(rawXfrm, groupStack)
        if (!xfrm.valid) return

        val lnEl = OoxmlHeavyHelpers.firstChild(spPr, "ln")
        val styleLnClr = OoxmlHeavyHelpers.firstChild(cxnSp, "style")
            ?.let { OoxmlHeavyHelpers.firstChild(it, "lnRef") }
            ?.let { OoxmlHeavyHelpers.resolveDrawingColorCss(OoxmlHeavyHelpers.findColorChild(it), ctx.themeColors, ctx.clrMap) }
        val (strokeW, strokeClr) = resolveBorder(lnEl, ctx, styleLnClr)
        val col = strokeClr ?: (ctx.themeColors[ctx.clrMap["accent1"] ?: "accent1"] ?: "#555555")
        val w = max(1.0, strokeW)

        val x1 = if (xfrm.flipH) xfrm.wPt else 0.0
        val x2 = if (xfrm.flipH) 0.0 else xfrm.wPt
        val y1 = if (xfrm.flipV) xfrm.hPt else 0.0
        val y2 = if (xfrm.flipV) 0.0 else xfrm.hPt

        val tailArrow = lnEl?.let { OoxmlHeavyHelpers.firstChild(it, "tailEnd") }?.let { OoxmlHeavyHelpers.attr(it, "type") }
            ?.takeIf { it.isNotEmpty() && !it.equals("none", true) } != null
        val markerId = "arr_${shapeSeqCounter++}"

        val minW = max(4.0, xfrm.wPt)
        val minH = max(4.0, xfrm.hPt)
        val boxCss = buildBoxPositionCss(xfrm.copy(wPt = minW, hPt = minH))
        sb.append("<div class=\"ppt-sp\" style=\"$boxCss\">")
        sb.append("<svg width=\"100%\" height=\"100%\" viewBox=\"0 0 $minW $minH\" preserveAspectRatio=\"none\" style=\"overflow:visible;\">")
        if (tailArrow) {
            sb.append("<defs><marker id=\"$markerId\" markerWidth=\"8\" markerHeight=\"8\" refX=\"6\" refY=\"3\" orient=\"auto\"><path d=\"M0,0 L0,6 L7,3 z\" fill=\"$col\"/></marker></defs>")
        }
        val markerAttr = if (tailArrow) " marker-end=\"url(#$markerId)\"" else ""
        sb.append("<line x1=\"$x1\" y1=\"$y1\" x2=\"$x2\" y2=\"$y2\" stroke=\"$col\" stroke-width=\"$w\"$markerAttr/>")
        sb.append("</svg></div>")
    }

    private fun renderPictureHtml(
        pic: Element,
        groupStack: GroupMap?,
        entries: Map<String, ByteArray>,
        mediaOutputDir: File,
        ctx: PartContext,
        slideTag: String,
        sb: StringBuilder
    ) {
        val spPr = OoxmlHeavyHelpers.firstChild(pic, "spPr") ?: return
        val xfrm = applyGroupMap(parseXfrm(OoxmlHeavyHelpers.firstChild(spPr, "xfrm")), groupStack)
        if (!xfrm.valid || xfrm.wPt < 1.0 || xfrm.hPt < 1.0) return

        val blip = OoxmlHeavyHelpers.firstChild(pic, "blipFill")?.let { OoxmlHeavyHelpers.firstChild(it, "blip") } ?: return
        val rId = OoxmlHeavyHelpers.attr(blip, "embed").ifBlank { OoxmlHeavyHelpers.attr(blip, "link") }
        val target = ctx.relById[rId]?.target ?: return
        val uri = OoxmlHeavyHelpers.extractImageToMediaDir(
            entries, ctx.baseDir, target, "ppt/media", mediaOutputDir, "ppt_${slideTag}_pic${shapeSeqCounter++}"
        )
        if (uri.isEmpty()) return

        val boxCss = buildBoxPositionCss(xfrm)
        sb.append("<div class=\"ppt-sp\" style=\"$boxCss\">")
        sb.append("<img src=\"${OoxmlHeavyHelpers.escapeHtml(uri)}\" style=\"width:100%;height:100%;object-fit:fill;display:block;\" alt=\"Slide image\"/>")
        sb.append("</div>")
    }

    private fun renderGraphicFrameHtml(
        gf: Element,
        groupStack: GroupMap?,
        entries: Map<String, ByteArray>,
        mediaOutputDir: File,
        ctx: PartContext,
        slideTag: String,
        sb: StringBuilder
    ) {
        val xfrm = applyGroupMap(parseXfrm(OoxmlHeavyHelpers.firstChild(gf, "xfrm")), groupStack)
        if (!xfrm.valid || xfrm.wPt < 2.0 || xfrm.hPt < 2.0) return

        val graphicData = OoxmlHeavyHelpers.firstChild(gf, "graphic")?.let { OoxmlHeavyHelpers.firstChild(it, "graphicData") } ?: return
        val tbl = OoxmlHeavyHelpers.firstChild(graphicData, "tbl")
        if (tbl != null) {
            renderTableHtml(tbl, xfrm, ctx, sb)
            return
        }
        val chartRef = OoxmlHeavyHelpers.firstChild(graphicData, "chart")
        if (chartRef != null) {
            val rId = OoxmlHeavyHelpers.attr(chartRef, "id")
            val target = ctx.relById[rId]?.target
            if (!target.isNullOrBlank()) {
                val cPath = OfficeDocumentEngine.findEntryKey(entries, OfficeDocumentEngine.resolveZipTarget(ctx.baseDir, target))
                OoxmlHeavyHelpers.parseDomEntry(entries, cPath)?.let { chartDoc ->
                    renderChartSvgBox(chartDoc, xfrm, ctx, sb)
                }
            }
            return
        }
        val dgmRelIds = OoxmlHeavyHelpers.firstChild(graphicData, "relIds")
        if (dgmRelIds != null) {
            val dmId = OoxmlHeavyHelpers.attr(dgmRelIds, "dm")
            val dataTarget = ctx.relById[dmId]?.target
            val dataPath = dataTarget?.let { OfficeDocumentEngine.findEntryKey(entries, OfficeDocumentEngine.resolveZipTarget(ctx.baseDir, it)) }
            val drId = OoxmlHeavyHelpers.attr(dgmRelIds, "lo")
            // Check matching drawing*.xml in ppt/diagrams/
            val numSuffix = dataPath?.let { Regex("\\d+").find(it)?.value }
            val drawingKey = numSuffix?.let { OfficeDocumentEngine.findEntryKey(entries, "ppt/diagrams/drawing$it.xml") }
            val drawingDoc = drawingKey?.let { OoxmlHeavyHelpers.parseDomEntry(entries, it) }
            if (drawingDoc != null) {
                val spTree = OoxmlHeavyHelpers.findDescendant(drawingDoc.documentElement, "spTree")
                if (spTree != null) {
                    val boxCss = buildBoxPositionCss(xfrm)
                    sb.append("<div class=\"ppt-sp\" style=\"$boxCss\">")
                    renderSpTree(spTree, null, entries, mediaOutputDir, ctx, null, null, "${slideTag}_dgm", false, sb)
                    sb.append("</div>")
                    return
                }
            }
            // Fallback: extract text nodes from diagram data*.xml into styled Flex cards
            dataPath?.let { dp ->
                val rawXml = OfficeDocumentEngine.findTextEntry(entries, dp)
                val items = rawXml?.let { OfficeDocumentEngine.extractXmlParagraphRuns(it) }.orEmpty().distinct().take(12)
                if (items.isNotEmpty()) {
                    val accent = ctx.themeColors[ctx.clrMap["accent1"] ?: "accent1"] ?: "#2B5B84"
                    sb.append("<div class=\"ppt-sp\" style=\"${buildBoxPositionCss(xfrm)}display:flex;flex-wrap:wrap;gap:6px;align-content:center;justify-content:center;padding:6px;box-sizing:border-box;\">")
                    items.forEach { txt ->
                        sb.append("<div style=\"flex:1 1 28%;min-width:90px;background:${accent};color:#FFFFFF;border-radius:8px;padding:8px;font-size:12px;font-weight:600;display:flex;align-items:center;justify-content:center;text-align:center;\">${OoxmlHeavyHelpers.escapeHtml(txt)}</div>")
                    }
                    sb.append("</div>")
                }
            }
        }
    }

    private fun renderTableHtml(tbl: Element, xfrm: Xfrm, ctx: PartContext, sb: StringBuilder) {
        val gridCols = OoxmlHeavyHelpers.firstChild(tbl, "tblGrid")
            ?.let { OoxmlHeavyHelpers.childrenNamed(it, "gridCol") }
            ?.map { (OoxmlHeavyHelpers.attr(it, "w").toDoubleOrNull() ?: 1270000.0) / EMU_PER_PT }
            .orEmpty()
        val totalGridW = gridCols.sum().takeIf { it > 0 } ?: xfrm.wPt

        val tblPr = OoxmlHeavyHelpers.firstChild(tbl, "tblPr")
        val firstRow = OoxmlHeavyHelpers.attr(tblPr, "firstRow") == "1"
        val bandRow = OoxmlHeavyHelpers.attr(tblPr, "bandRow") == "1"
        val accentHex = ctx.themeColors[ctx.clrMap["accent1"] ?: "accent1"] ?: "#2B5B84"

        val rows = OoxmlHeavyHelpers.childrenNamed(tbl, "tr")
        sb.append("<div class=\"ppt-sp\" style=\"${buildBoxPositionCss(xfrm)}overflow:hidden;\">")
        sb.append("<table class=\"ppt-tbl\" style=\"width:100%;height:100%;border-collapse:collapse;table-layout:fixed;\">")
        if (gridCols.isNotEmpty()) {
            sb.append("<colgroup>")
            gridCols.forEach { wPt ->
                val pct = (wPt / totalGridW) * 100.0
                sb.append("<col style=\"width:${String.format(Locale.US, "%.2f", pct)}%;\"/>")
            }
            sb.append("</colgroup>")
        }

        rows.forEachIndexed { rIdx, tr ->
            val hPt = OoxmlHeavyHelpers.attr(tr, "h").toDoubleOrNull()?.div(EMU_PER_PT)
            val trStyle = if (hPt != null && hPt > 0) " style=\"height:${String.format(Locale.US, "%.1f", hPt)}px;\"" else ""
            sb.append("<tr$trStyle>")
            val cells = OoxmlHeavyHelpers.childrenNamed(tr, "tc")
            cells.forEach { tc ->
                if (OoxmlHeavyHelpers.attr(tc, "hMerge") == "1" || OoxmlHeavyHelpers.attr(tc, "vMerge") == "1") {
                    return@forEach // continuation of merged cell
                }
                val colSpan = OoxmlHeavyHelpers.attr(tc, "gridSpan").toIntOrNull()?.takeIf { it > 1 }
                val rowSpan = OoxmlHeavyHelpers.attr(tc, "rowSpan").toIntOrNull()?.takeIf { it > 1 }
                val tcPr = OoxmlHeavyHelpers.firstChild(tc, "tcPr")
                val fill = resolveShapeFillCss(tcPr, ctx, emptyMap(), File("."), "")
                    ?: when {
                        firstRow && rIdx == 0 -> "background:$accentHex;"
                        bandRow && rIdx % 2 == 1 -> "background:rgba(0,0,0,0.04);"
                        else -> "background:rgba(255,255,255,0.65);"
                    }
                val anchor = when (OoxmlHeavyHelpers.attr(tcPr, "anchor")) {
                    "ctr" -> "middle"
                    "b" -> "bottom"
                    else -> "top"
                }
                val textFallbackClr = if (firstRow && rIdx == 0 && resolveShapeFillCss(tcPr, ctx, emptyMap(), File("."), "") == null) "#FFFFFF" else null
                val txBody = OoxmlHeavyHelpers.firstChild(tc, "txBody")
                val cellHtml = if (txBody != null) {
                    renderTxBodyParagraphs(
                        txBody = txBody,
                        bodyProps = BodyProps(lInsPt = 4.0, rInsPt = 4.0, tInsPt = 3.0, bInsPt = 3.0),
                        txMasterBucket = emptyMap(),
                        masterPhStyles = emptyMap(),
                        layoutPhStyles = emptyMap(),
                        shapeLstStyles = emptyMap(),
                        ctx = ctx,
                        defaultFontPt = 11.5,
                        styleFontClr = textFallbackClr,
                        defaultAlign = "left"
                    )
                } else ""
                val spanAttrs = buildString {
                    if (colSpan != null) append(" colspan=\"$colSpan\"")
                    if (rowSpan != null) append(" rowspan=\"$rowSpan\"")
                }
                sb.append("<td$spanAttrs style=\"${fill}border:0.75px solid rgba(0,0,0,0.22);padding:3px 5px;vertical-align:$anchor;\">$cellHtml</td>")
            }
            sb.append("</tr>")
        }
        sb.append("</table></div>")
    }

    private fun renderChartSvgBox(chartDoc: Document, xfrm: Xfrm, ctx: PartContext, sb: StringBuilder) {
        val root = chartDoc.documentElement ?: return
        val titleText = OoxmlHeavyHelpers.findDescendant(root, "title")?.textContent?.trim().orEmpty()
        val seriesNodes = mutableListOf<Element>()
        fun findSer(el: Element) {
            if (OoxmlHeavyHelpers.localName(el) == "ser") {
                seriesNodes.add(el)
                return
            }
            for (c in OoxmlHeavyHelpers.childElements(el)) findSer(c)
        }
        findSer(root)

        val parsedSeries = seriesNodes.map { ser ->
            val cats = mutableListOf<String>()
            val vals = mutableListOf<Double>()
            OoxmlHeavyHelpers.firstChild(ser, "cat")?.let { cat ->
                OoxmlHeavyHelpers.findDescendant(cat, "strCache")?.let { cache ->
                    OoxmlHeavyHelpers.childrenNamed(cache, "pt").forEach { pt ->
                        cats.add(OoxmlHeavyHelpers.firstChild(pt, "v")?.textContent.orEmpty())
                    }
                }
            }
            OoxmlHeavyHelpers.firstChild(ser, "val")?.let { vNode ->
                OoxmlHeavyHelpers.findDescendant(vNode, "numCache")?.let { cache ->
                    OoxmlHeavyHelpers.childrenNamed(cache, "pt").forEach { pt ->
                        vals.add(OoxmlHeavyHelpers.firstChild(pt, "v")?.textContent?.toDoubleOrNull() ?: 0.0)
                    }
                }
            }
            cats to vals
        }.filter { it.second.isNotEmpty() }

        val w = xfrm.wPt
        val h = xfrm.hPt
        val palette = listOf(
            ctx.themeColors["accent1"] ?: "#2B5B84",
            ctx.themeColors["accent2"] ?: "#B85D3B",
            ctx.themeColors["accent3"] ?: "#2E6B4F",
            ctx.themeColors["accent4"] ?: "#D99B26"
        )
        sb.append("<div class=\"ppt-sp\" style=\"${buildBoxPositionCss(xfrm)}background:rgba(255,255,255,0.92);border:1px solid rgba(0,0,0,0.12);border-radius:6px;padding:8px;box-sizing:border-box;display:flex;flex-direction:column;\">")
        if (titleText.isNotBlank()) {
            sb.append("<div style=\"font-size:13px;font-weight:700;text-align:center;color:#222;margin-bottom:4px;\">${OoxmlHeavyHelpers.escapeHtml(titleText)}</div>")
        }
        if (parsedSeries.isNotEmpty()) {
            val cats = parsedSeries.first().first
            val maxVal = parsedSeries.flatMap { it.second }.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val nGroups = parsedSeries.maxOf { it.second.size }.coerceAtLeast(1)
            val svgW = 400.0
            val svgH = 220.0
            val padL = 32.0; val padB = 26.0; val padT = 12.0; val padR = 12.0
            val plotW = svgW - padL - padR
            val plotH = svgH - padT - padB

            sb.append("<svg viewBox=\"0 0 $svgW $svgH\" style=\"width:100%;flex:1;min-height:0;\">")
            sb.append("<line x1=\"$padL\" y1=\"${padT + plotH}\" x2=\"${padL + plotW}\" y2=\"${padT + plotH}\" stroke=\"#888\" stroke-width=\"1\"/>")
            val groupW = plotW / nGroups
            val barW = (groupW * 0.72) / parsedSeries.size.coerceAtLeast(1)
            for (g in 0 until nGroups) {
                parsedSeries.forEachIndexed { sIdx, pair ->
                    val v = pair.second.getOrElse(g) { 0.0 }
                    val bh = (v / maxVal).coerceIn(0.0, 1.0) * plotH
                    val bx = padL + g * groupW + groupW * 0.14 + sIdx * barW
                    val by = padT + plotH - bh
                    val clr = palette[sIdx % palette.size]
                    sb.append("<rect x=\"$bx\" y=\"$by\" width=\"${max(2.0, barW - 2.0)}\" height=\"$bh\" fill=\"$clr\" rx=\"2\"/>")
                }
                val lbl = cats.getOrElse(g) { "${g + 1}" }.take(10)
                val lx = padL + g * groupW + groupW / 2.0
                sb.append("<text x=\"$lx\" y=\"${svgH - 6}\" font-size=\"10\" fill=\"#444\" text-anchor=\"middle\">${OoxmlHeavyHelpers.escapeHtml(lbl)}</text>")
            }
            sb.append("</svg>")
        } else {
            sb.append("<div style=\"flex:1;display:flex;align-items:center;justify-content:center;font-size:12px;color:#555;\">Діаграма (${w.roundToInt()}×${h.roundToInt()})</div>")
        }
        sb.append("</div>")
    }

    private fun renderPresetShapeSvg(
        prst: String,
        w: Double,
        h: Double,
        fillCss: String?,
        strokeW: Double,
        strokeClr: String?
    ): String {
        val fillColor = when {
            fillCss == null -> "none"
            fillCss.startsWith("background:") -> fillCss.removePrefix("background:").removeSuffix(";").trim()
                .let { if (it.startsWith("#") || it.startsWith("rgb")) it else "#4A7C59" }
            else -> "none"
        }
        val strokeAttr = if (strokeW > 0 && strokeClr != null) "stroke=\"$strokeClr\" stroke-width=\"$strokeW\"" else "stroke=\"none\""
        val shapeBody = when (prst.lowercase()) {
            "triangle", "isoscelestriangle" -> "<polygon points=\"${w / 2},0 $w,$h 0,$h\" fill=\"$fillColor\" $strokeAttr/>"
            "rttriangle" -> "<polygon points=\"0,0 $w,$h 0,$h\" fill=\"$fillColor\" $strokeAttr/>"
            "diamond" -> "<polygon points=\"${w / 2},0 $w,${h / 2} ${w / 2},$h 0,${h / 2}\" fill=\"$fillColor\" $strokeAttr/>"
            "rightarrow" -> "<polygon points=\"0,${h * 0.25} ${w * 0.65},${h * 0.25} ${w * 0.65},0 $w,${h / 2} ${w * 0.65},$h ${w * 0.65},${h * 0.75} 0,${h * 0.75}\" fill=\"$fillColor\" $strokeAttr/>"
            "leftarrow" -> "<polygon points=\"$w,${h * 0.25} ${w * 0.35},${h * 0.25} ${w * 0.35},0 0,${h / 2} ${w * 0.35},$h ${w * 0.35},${h * 0.75} $w,${h * 0.75}\" fill=\"$fillColor\" $strokeAttr/>"
            "hexagon" -> "<polygon points=\"${w * 0.2},0 ${w * 0.8},0 $w,${h / 2} ${w * 0.8},$h ${w * 0.2},$h 0,${h / 2}\" fill=\"$fillColor\" $strokeAttr/>"
            "star5" -> {
                val cx = w / 2; val cy = h / 2; val r1 = min(w, h) / 2; val r2 = r1 * 0.4
                val pts = (0 until 10).joinToString(" ") { idx ->
                    val rad = if (idx % 2 == 0) r1 else r2
                    val ang = -PI / 2 + idx * PI / 5
                    "${cx + rad * cos(ang)},${cy + rad * sin(ang)}"
                }
                "<polygon points=\"$pts\" fill=\"$fillColor\" $strokeAttr/>"
            }
            "line" -> "<line x1=\"0\" y1=\"${h / 2}\" x2=\"$w\" y2=\"${h / 2}\" stroke=\"${strokeClr ?: fillColor}\" stroke-width=\"${max(1.0, strokeW)}\"/>"
            else -> "<rect x=\"0\" y=\"0\" width=\"$w\" height=\"$h\" rx=\"8\" fill=\"$fillColor\" $strokeAttr/>"
        }
        return "<svg width=\"100%\" height=\"100%\" viewBox=\"0 0 $w $h\" preserveAspectRatio=\"none\" style=\"position:absolute;left:0;top:0;z-index:0;\">$shapeBody</svg>"
    }

    private fun resolveShapeFillCss(
        spPr: Element?,
        ctx: PartContext,
        entries: Map<String, ByteArray>,
        mediaOutputDir: File,
        slideTag: String
    ): String? {
        if (spPr == null) return null
        if (OoxmlHeavyHelpers.firstChild(spPr, "noFill") != null) return null
        OoxmlHeavyHelpers.resolveSolidFillCss(spPr, ctx.themeColors, ctx.clrMap)?.let { return "background:$it;" }
        OoxmlHeavyHelpers.resolveGradFillCss(spPr, ctx.themeColors, ctx.clrMap)?.let { return "background:$it;" }
        val blip = OoxmlHeavyHelpers.firstChild(spPr, "blipFill")?.let { OoxmlHeavyHelpers.firstChild(it, "blip") }
        if (blip != null && entries.isNotEmpty()) {
            val rId = OoxmlHeavyHelpers.attr(blip, "embed").ifBlank { OoxmlHeavyHelpers.attr(blip, "link") }
            val uri = ctx.relById[rId]?.target?.let {
                OoxmlHeavyHelpers.extractImageToMediaDir(entries, ctx.baseDir, it, "ppt/media", mediaOutputDir, "ppt_${slideTag}_fill${shapeSeqCounter++}")
            }
            if (!uri.isNullOrEmpty()) return "background:url('$uri') center/cover no-repeat;"
        }
        return null
    }

    private fun hasExplicitNoFill(spPr: Element?): Boolean =
        spPr != null && OoxmlHeavyHelpers.firstChild(spPr, "noFill") != null

    private fun hasExplicitFill(spPr: Element?): Boolean =
        spPr != null && (
            OoxmlHeavyHelpers.firstChild(spPr, "solidFill") != null ||
                OoxmlHeavyHelpers.firstChild(spPr, "gradFill") != null ||
                OoxmlHeavyHelpers.firstChild(spPr, "blipFill") != null
            )

    private fun resolveBorder(lnEl: Element?, ctx: PartContext, styleLnClr: String?): Pair<Double, String?> {
        if (lnEl != null && OoxmlHeavyHelpers.firstChild(lnEl, "noFill") != null) return 0.0 to null
        val wPt = OoxmlHeavyHelpers.attr(lnEl, "w").toDoubleOrNull()?.div(EMU_PER_PT)?.coerceIn(0.5, 16.0) ?: 0.0
        val explicitClr = lnEl?.let { OoxmlHeavyHelpers.resolveSolidFillCss(it, ctx.themeColors, ctx.clrMap) }
        val clr = explicitClr ?: styleLnClr
        val finalW = when {
            explicitClr != null && wPt <= 0.0 -> 1.0
            clr != null && wPt > 0.0 -> wPt
            else -> 0.0
        }
        return finalW to clr
    }

    private fun resolveBackgroundCss(
        cSld: Element?,
        ctx: PartContext,
        entries: Map<String, ByteArray>,
        mediaOutputDir: File,
        tag: String
    ): String? {
        val bg = cSld?.let { OoxmlHeavyHelpers.firstChild(it, "bg") } ?: return null
        val bgPr = OoxmlHeavyHelpers.firstChild(bg, "bgPr")
        if (bgPr != null) {
            resolveShapeFillCss(bgPr, ctx, entries, mediaOutputDir, tag)?.let { return it }
        }
        val bgRef = OoxmlHeavyHelpers.firstChild(bg, "bgRef")
        if (bgRef != null) {
            OoxmlHeavyHelpers.resolveDrawingColorCss(OoxmlHeavyHelpers.findColorChild(bgRef), ctx.themeColors, ctx.clrMap)
                ?.let { return "background:$it;" }
        }
        return null
    }

    private fun parsePresentationSizePt(presDoc: Document?): Pair<Double, Double> {
        val sldSz = presDoc?.documentElement?.let { OoxmlHeavyHelpers.firstChild(it, "sldSz") }
        val cx = OoxmlHeavyHelpers.attr(sldSz, "cx").toDoubleOrNull()?.takeIf { it > 10000 } ?: 12192000.0
        val cy = OoxmlHeavyHelpers.attr(sldSz, "cy").toDoubleOrNull()?.takeIf { it > 10000 } ?: 6858000.0
        return (cx / EMU_PER_PT) to (cy / EMU_PER_PT)
    }

    private fun parseSlideOrder(
        presDoc: Document?,
        presRelById: Map<String, OfficeDocumentEngine.PptZipRel>,
        entries: Map<String, ByteArray>
    ): List<String> {
        val sldIdLst = presDoc?.documentElement?.let { OoxmlHeavyHelpers.firstChild(it, "sldIdLst") }
        val relIds = sldIdLst?.let { list ->
            OoxmlHeavyHelpers.childrenNamed(list, "sldId").mapNotNull { el ->
                OoxmlHeavyHelpers.attr(el, "id").takeIf { it.startsWith("rId", true) }
                    ?: el.getAttribute("r:id").takeIf { it.isNotBlank() }
            }
        }.orEmpty()
        val resolved = relIds.mapNotNull { rId ->
            presRelById[rId]?.target?.let {
                OfficeDocumentEngine.findEntryKey(entries, OfficeDocumentEngine.resolveZipTarget("ppt/", it))
            }
        }
        return resolved.ifEmpty {
            entries.keys.filter { it.lowercase().matches(Regex("ppt/slides/slide\\d+\\.xml")) }
                .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: Int.MAX_VALUE }
        }
    }

    private fun defaultClrMap(): Map<String, String> = mapOf(
        "bg1" to "lt1", "tx1" to "dk1", "bg2" to "lt2", "tx2" to "dk2",
        "accent1" to "accent1", "accent2" to "accent2", "accent3" to "accent3",
        "accent4" to "accent4", "accent5" to "accent5", "accent6" to "accent6",
        "hlink" to "hlink", "folHlink" to "folHlink"
    )

    private fun parseMasterClrMap(masterRoot: Element?): Map<String, String> {
        val map = LinkedHashMap(defaultClrMap())
        val clrMapEl = masterRoot?.let { OoxmlHeavyHelpers.firstChild(it, "clrMap") } ?: return map
        for (k in map.keys.toList()) {
            OoxmlHeavyHelpers.attr(clrMapEl, k).takeIf { it.isNotBlank() }?.let { map[k] = it }
        }
        return map
    }

    private fun parseClrMapOverride(root: Element?, base: Map<String, String>): Map<String, String> {
        val ovr = root?.let { OoxmlHeavyHelpers.firstChild(it, "clrMapOvr") } ?: return base
        val overrideEl = OoxmlHeavyHelpers.firstChild(ovr, "overrideClrMapping") ?: return base
        val map = LinkedHashMap(base)
        for (k in map.keys.toList()) {
            OoxmlHeavyHelpers.attr(overrideEl, k).takeIf { it.isNotBlank() }?.let { map[k] = it }
        }
        return map
    }

    private fun parseXfrm(xfrmEl: Element?): Xfrm {
        if (xfrmEl == null) return Xfrm()
        val off = OoxmlHeavyHelpers.firstChild(xfrmEl, "off")
        val ext = OoxmlHeavyHelpers.firstChild(xfrmEl, "ext")
        if (off == null || ext == null) return Xfrm()
        val xPt = (OoxmlHeavyHelpers.attr(off, "x").toDoubleOrNull() ?: 0.0) / EMU_PER_PT
        val yPt = (OoxmlHeavyHelpers.attr(off, "y").toDoubleOrNull() ?: 0.0) / EMU_PER_PT
        val wPt = (OoxmlHeavyHelpers.attr(ext, "cx").toDoubleOrNull() ?: 0.0) / EMU_PER_PT
        val hPt = (OoxmlHeavyHelpers.attr(ext, "cy").toDoubleOrNull() ?: 0.0) / EMU_PER_PT
        val rotDeg = (OoxmlHeavyHelpers.attr(xfrmEl, "rot").toDoubleOrNull() ?: 0.0) / 60000.0
        val flipH = OoxmlHeavyHelpers.attr(xfrmEl, "flipH") == "1"
        val flipV = OoxmlHeavyHelpers.attr(xfrmEl, "flipV") == "1"
        return Xfrm(xPt, yPt, wPt, hPt, rotDeg, flipH, flipV, valid = wPt > 0.0 && hPt > 0.0)
    }

    private fun applyGroupMap(raw: Xfrm, group: GroupMap?): Xfrm {
        if (group == null || !raw.valid) return raw
        val sx = if (group.chWPt > 0.0) group.box.wPt / group.chWPt else 1.0
        val sy = if (group.chHPt > 0.0) group.box.hPt / group.chHPt else 1.0
        return raw.copy(
            xPt = group.box.xPt + (raw.xPt - group.chXPt) * sx,
            yPt = group.box.yPt + (raw.yPt - group.chYPt) * sy,
            wPt = raw.wPt * sx,
            hPt = raw.hPt * sy
        )
    }

    private fun buildBoxPositionCss(x: Xfrm): String = buildString {
        append("position:absolute;")
        append("left:${String.format(Locale.US, "%.2f", x.xPt)}px;")
        append("top:${String.format(Locale.US, "%.2f", x.yPt)}px;")
        append("width:${String.format(Locale.US, "%.2f", x.wPt)}px;")
        append("height:${String.format(Locale.US, "%.2f", x.hPt)}px;")
        val transforms = mutableListOf<String>()
        if (kotlin.math.abs(x.rotDeg) > 0.1) transforms.add("rotate(${String.format(Locale.US, "%.2f", x.rotDeg)}deg)")
        if (x.flipH) transforms.add("scaleX(-1)")
        if (x.flipV) transforms.add("scaleY(-1)")
        if (transforms.isNotEmpty()) append("transform:${transforms.joinToString(" ")};")
    }

    private fun parseBodyProps(bodyPr: Element?): BodyProps? {
        if (bodyPr == null) return null
        val l = OoxmlHeavyHelpers.attr(bodyPr, "lIns").toDoubleOrNull()?.div(EMU_PER_PT) ?: 7.2
        val r = OoxmlHeavyHelpers.attr(bodyPr, "rIns").toDoubleOrNull()?.div(EMU_PER_PT) ?: 7.2
        val t = OoxmlHeavyHelpers.attr(bodyPr, "tIns").toDoubleOrNull()?.div(EMU_PER_PT) ?: 3.6
        val b = OoxmlHeavyHelpers.attr(bodyPr, "bIns").toDoubleOrNull()?.div(EMU_PER_PT) ?: 3.6
        val anchor = OoxmlHeavyHelpers.attr(bodyPr, "anchor").ifBlank { "t" }
        val fontScale = OoxmlHeavyHelpers.firstChild(bodyPr, "normAutofit")
            ?.let { OoxmlHeavyHelpers.attr(it, "fontScale").toDoubleOrNull()?.div(100000.0) }
            ?.coerceIn(0.45, 1.0) ?: 1.0
        return BodyProps(l, r, t, b, anchor, fontScale)
    }

    private fun parseListStyles(
        container: Element,
        theme: Map<String, String>,
        clrMap: Map<String, String>
    ): Map<Int, LevelStyle> {
        val map = HashMap<Int, LevelStyle>()
        for (lvl in 0..8) {
            val tag = if (lvl == 0) {
                OoxmlHeavyHelpers.firstChild(container, "lvl1pPr") ?: OoxmlHeavyHelpers.firstChild(container, "defPPr")
            } else {
                OoxmlHeavyHelpers.firstChild(container, "lvl${lvl + 1}pPr")
            } ?: continue
            val defRPr = OoxmlHeavyHelpers.firstChild(tag, "defRPr")
            map[lvl] = LevelStyle(
                algn = OoxmlHeavyHelpers.attr(tag, "algn").ifBlank { null },
                marLPt = OoxmlHeavyHelpers.attr(tag, "marL").toDoubleOrNull()?.div(EMU_PER_PT),
                indentPt = OoxmlHeavyHelpers.attr(tag, "indent").toDoubleOrNull()?.div(EMU_PER_PT),
                spcBefPt = OoxmlHeavyHelpers.firstChild(tag, "spcBef")?.let { parseSpacingPt(it) },
                spcAftPt = OoxmlHeavyHelpers.firstChild(tag, "spcAft")?.let { parseSpacingPt(it) },
                lineHeight = OoxmlHeavyHelpers.firstChild(tag, "lnSpc")?.let { parseLineHeight(it) },
                bulletNone = if (OoxmlHeavyHelpers.firstChild(tag, "buNone") != null) true else null,
                bulletChar = OoxmlHeavyHelpers.firstChild(tag, "buChar")?.let { OoxmlHeavyHelpers.attr(it, "char") }?.ifBlank { null },
                bulletAutoNum = OoxmlHeavyHelpers.firstChild(tag, "buAutoNum") != null,
                defSzPt = OoxmlHeavyHelpers.attr(defRPr, "sz").toDoubleOrNull()?.div(100.0),
                defBold = parseBoolAttr(OoxmlHeavyHelpers.attr(defRPr, "b")),
                defItalic = parseBoolAttr(OoxmlHeavyHelpers.attr(defRPr, "i")),
                defColorCss = defRPr?.let { OoxmlHeavyHelpers.resolveSolidFillCss(it, theme, clrMap) },
                defFontFamily = parseFontName(defRPr)
            )
        }
        return map
    }

    private fun mergeLevelStyles(vararg layers: LevelStyle?): LevelStyle {
        var res = LevelStyle()
        for (l in layers) {
            if (l == null) continue
            res = LevelStyle(
                algn = l.algn ?: res.algn,
                marLPt = l.marLPt ?: res.marLPt,
                indentPt = l.indentPt ?: res.indentPt,
                spcBefPt = l.spcBefPt ?: res.spcBefPt,
                spcAftPt = l.spcAftPt ?: res.spcAftPt,
                lineHeight = l.lineHeight ?: res.lineHeight,
                bulletNone = l.bulletNone ?: res.bulletNone,
                bulletChar = l.bulletChar ?: res.bulletChar,
                bulletAutoNum = l.bulletAutoNum || res.bulletAutoNum,
                defSzPt = l.defSzPt ?: res.defSzPt,
                defBold = l.defBold ?: res.defBold,
                defItalic = l.defItalic ?: res.defItalic,
                defColorCss = l.defColorCss ?: res.defColorCss,
                defFontFamily = l.defFontFamily ?: res.defFontFamily
            )
        }
        return res
    }

    private fun parseSpacingPt(el: Element): Double? {
        val spcPts = OoxmlHeavyHelpers.firstChild(el, "spcPts") ?: return null
        return OoxmlHeavyHelpers.attr(spcPts, "val").toDoubleOrNull()?.div(100.0)?.coerceIn(0.0, 48.0)
    }

    private fun parseLineHeight(el: Element): Double? {
        val spcPct = OoxmlHeavyHelpers.firstChild(el, "spcPct") ?: return null
        return OoxmlHeavyHelpers.attr(spcPct, "val").toDoubleOrNull()?.div(100000.0)?.coerceIn(0.85, 2.4)
    }

    private fun parseFontName(rPr: Element?): String? {
        if (rPr == null) return null
        val tf = OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(rPr, "latin"), "typeface")
            .ifBlank { OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(rPr, "cs"), "typeface") }
            .ifBlank { OoxmlHeavyHelpers.attr(OoxmlHeavyHelpers.firstChild(rPr, "ea"), "typeface") }
        return if (tf.isBlank() || tf.startsWith("+")) null else tf
    }

    private fun parseBoolAttr(raw: String): Boolean? = when (raw.trim().lowercase()) {
        "1", "true" -> true
        "0", "false" -> false
        else -> null
    }

    private fun buildLegacyDeckHtml(
        deck: SlideDeckData,
        singleSlideIndex: Int?,
        isDarkUi: Boolean,
        fallbackTitle: String
    ): String {
        val slideW = 960.0
        val slideH = 540.0
        val indices = if (singleSlideIndex != null) {
            listOf(singleSlideIndex.coerceIn(0, (deck.slides.size - 1).coerceAtLeast(0)))
        } else deck.slides.indices.toList()
        val sb = StringBuilder()
        indices.forEach { idx ->
            val s = deck.slides.getOrElse(idx) { SlideItem(title = fallbackTitle, body = "") }
            val clickAttr = if (singleSlideIndex == null) " onclick=\"window.FolioBridge && window.FolioBridge.onSlideClick($idx)\"" else ""
            sb.append("<div class=\"slide-card\"$clickAttr>")
            if (singleSlideIndex == null) sb.append("<div class=\"slide-meta\">${idx + 1} / ${deck.slides.size}</div>")
            sb.append("<div class=\"slide-viewport\" data-w=\"$slideW\" data-h=\"$slideH\">")
            sb.append("<div class=\"slide-canvas\" style=\"width:${slideW}px;height:${slideH}px;background:#FAF7F2;padding:42px 52px;box-sizing:border-box;display:flex;flex-direction:column;gap:18px;\">")
            if (s.title.isNotBlank()) {
                sb.append("<div style=\"font-size:34px;font-weight:700;color:#B85D3B;\">${OoxmlHeavyHelpers.escapeHtml(s.title)}</div>")
            }
            sb.append("<div style=\"display:flex;gap:24px;flex:1;min-height:0;\">")
            if (s.body.isNotBlank()) {
                sb.append("<div style=\"flex:1;font-size:20px;line-height:1.45;color:#1F2421;white-space:pre-wrap;\">${OoxmlHeavyHelpers.escapeHtml(s.body)}</div>")
            }
            if (s.imagePath.isNotBlank()) {
                val uri = File(s.imagePath).takeIf { it.exists() }?.toURI()?.toString()
                if (!uri.isNullOrEmpty()) {
                    sb.append("<img src=\"${OoxmlHeavyHelpers.escapeHtml(uri)}\" style=\"max-width:44%;max-height:100%;object-fit:contain;border-radius:8px;\"/>")
                }
            }
            sb.append("</div></div></div></div>")
        }
        return wrapPresentationShell(sb.toString(), slideW, slideH, singleSlideIndex != null, isDarkUi)
    }

    private fun wrapPresentationShell(
        slidesInnerHtml: String,
        slideWPt: Double,
        slideHPt: Double,
        isSingleMode: Boolean,
        isDarkUi: Boolean
    ): String {
        val pageBg = if (isDarkUi) "#121417" else "#EAE6DF"
        val metaClr = if (isDarkUi) "#B5BCC4" else "#5D5852"
        val pad = if (isSingleMode) "0px" else "10px 10px 28px 10px"
        val align = if (isSingleMode) "justify-content:center;align-items:center;min-height:100vh;" else ""
        return """<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8"/>
<meta name="viewport" content="width=device-width,initial-scale=1.0,maximum-scale=5.0,user-scalable=yes"/>
<style>
  html,body{margin:0;padding:0;background:$pageBg;font-family:'Noto Sans','Roboto',sans-serif;-webkit-text-size-adjust:none;}
  .deck-wrap{display:flex;flex-direction:column;gap:14px;padding:$pad;box-sizing:border-box;width:100%;$align}
  .slide-card{width:100%;display:flex;flex-direction:column;gap:5px;cursor:pointer;}
  .slide-meta{font-size:12px;font-weight:600;color:$metaClr;padding-left:2px;}
  .slide-viewport{position:relative;width:100%;overflow:hidden;border-radius:8px;box-shadow:0 3px 14px rgba(0,0,0,0.16);background:#FFF;}
  .slide-canvas{position:absolute;top:0;left:0;transform-origin:top left;overflow:hidden;}
  .ppt-p{margin:0;padding:0;word-wrap:break-word;overflow-wrap:break-word;}
  .ppt-tbl td,.ppt-tbl th{box-sizing:border-box;}
  .empty-state{padding:36px;text-align:center;color:$metaClr;font-size:15px;}
</style>
</head>
<body>
<div class="deck-wrap" id="deckWrap">
$slidesInnerHtml
</div>
<script>
function fitSlides(){
  var wrap=document.getElementById('deckWrap');
  if(!wrap)return;
  var viewports=document.querySelectorAll('.slide-viewport');
  for(var i=0;i<viewports.length;i++){
    var vp=viewports[i];
    var canvas=vp.firstElementChild;
    var sw=parseFloat(vp.getAttribute('data-w'))||$slideWPt;
    var sh=parseFloat(vp.getAttribute('data-h'))||$slideHPt;
    var availW=vp.clientWidth;
    if(availW<=0)availW=wrap.clientWidth;
    var scale=availW/sw;
    vp.style.height=(sh*scale)+'px';
    if(canvas)canvas.style.transform='scale('+scale+')';
  }
}
if(typeof ResizeObserver!=='undefined'){
  new ResizeObserver(fitSlides).observe(document.documentElement);
}
window.addEventListener('resize',fitSlides);
fitSlides();
</script>
</body>
</html>"""
    }
}
