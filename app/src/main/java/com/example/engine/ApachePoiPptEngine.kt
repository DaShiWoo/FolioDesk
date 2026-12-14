package com.example.engine

import org.apache.poi.ddf.EscherChildAnchorRecord
import org.apache.poi.ddf.EscherClientAnchorRecord
import org.apache.poi.ddf.EscherContainerRecord
import org.apache.poi.ddf.EscherOptRecord
import org.apache.poi.ddf.EscherRecord
import org.apache.poi.ddf.EscherSimpleProperty
import org.apache.poi.ddf.EscherSpRecord
import org.apache.poi.ddf.EscherSpgrRecord
import org.apache.poi.hslf.model.textproperties.TextPropCollection
import org.apache.poi.hslf.record.ColorSchemeAtom
import org.apache.poi.hslf.record.Document
import org.apache.poi.hslf.record.EscherTextboxWrapper
import org.apache.poi.hslf.record.PersistPtrHolder
import org.apache.poi.hslf.record.Record
import org.apache.poi.hslf.record.Slide
import org.apache.poi.hslf.record.StyleTextPropAtom
import org.apache.poi.hslf.record.TextBytesAtom
import org.apache.poi.hslf.record.TextCharsAtom
import org.apache.poi.hslf.record.TextHeaderAtom
import org.apache.poi.hslf.record.UserEditAtom
import org.apache.poi.hslf.usermodel.HSLFPictureData
import org.apache.poi.hslf.usermodel.HSLFSlideShowImpl
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Android Apache POI 3.17 HSLF binary PowerPoint (.ppt) layout & text engine.
 * Uses HSLFSlideShowImpl + org.apache.poi.hslf.record.* + org.apache.poi.ddf.* (NO java.awt.* classes)
 * to extract exact slide dimensions, Escher shape anchors, fills, borders, embedded pictures,
 * ColorSchemeAtom palettes, and StyleTextPropAtom paragraph/run formatting.
 */
object ApachePoiPptEngine {

    private const val MASTER_UNITS_PER_PT = 8.0 // HSLF uses 576 master units/inch; 72 pt/inch => 8 units/pt

    private data class BoxPt(
        val xPt: Double,
        val yPt: Double,
        val wPt: Double,
        val hPt: Double
    )

    private data class GroupTransform(
        val parentBox: BoxPt,
        val childX1: Double,
        val childY1: Double,
        val childX2: Double,
        val childY2: Double
    )

    private data class PptRunSpan(
        val text: String,
        val szPt: Double?,
        val bold: Boolean,
        val italic: Boolean,
        val underline: Boolean,
        val colorCss: String?
    )

    private data class PptParagraph(
        val alignCss: String,
        val indentLevel: Int,
        val isBullet: Boolean,
        val runs: List<PptRunSpan>
    )

    fun readPptOriginalHtml(
        file: File,
        mediaOutputDir: File,
        singleSlideIndex: Int? = null,
        isDarkUi: Boolean = false
    ): String? {
        if (!file.exists() || file.length() < 512) return null
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        return runCatching {
            val poifs = POIFSFileSystem(ByteArrayInputStream(raw))
            val impl = HSLFSlideShowImpl(poifs)
            try {
                buildHtmlFromImpl(impl, mediaOutputDir, singleSlideIndex, isDarkUi)
            } finally {
                impl.close()
            }
        }.getOrNull()
    }

    fun readPptDeck(
        file: File,
        mediaOutputDir: File? = null
    ): SlideDeckData? {
        if (!file.exists() || file.length() < 512) return null
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        return runCatching {
            val poifs = POIFSFileSystem(ByteArrayInputStream(raw))
            val impl = HSLFSlideShowImpl(poifs)
            try {
                extractDeckFromImpl(impl, mediaOutputDir)
            } finally {
                impl.close()
            }
        }.getOrNull()
    }

    private fun extractDeckFromImpl(
        impl: HSLFSlideShowImpl,
        mediaOutputDir: File?
    ): SlideDeckData? {
        val records = impl.records ?: return null
        val docRec = records.filterIsInstance<Document>().firstOrNull() ?: return null
        val docAtom = docRec.documentAtom
        val slideWPt = ((docAtom?.slideSizeX?.toDouble() ?: 5760.0) / MASTER_UNITS_PER_PT).coerceIn(320.0, 1440.0)
        val slideHPt = ((docAtom?.slideSizeY?.toDouble() ?: 4320.0) / MASTER_UNITS_PER_PT).coerceIn(240.0, 1080.0)
        val aspectRatio = (slideWPt / slideHPt).toFloat().coerceIn(0.6f, 2.4f)

        val slides = records.filterIsInstance<Slide>()
        if (slides.isEmpty()) return null
        val picDataList = runCatching { impl.pictureData }.getOrDefault(emptyList())
        mediaOutputDir?.mkdirs()

        val items = slides.mapIndexed { sIdx, slide ->
            val scheme = slide.colorScheme
            val bgCss = resolveColorSchemeHex(scheme?.backgroundColourRGB) ?: "#FFFFFF"
            val txDefaultCss = resolveColorSchemeHex(scheme?.textAndLinesColourRGB) ?: "#1F2421"
            val titleDefaultCss = resolveColorSchemeHex(scheme?.titleTextColourRGB) ?: txDefaultCss
            val ppDrawing = slide.ppDrawing
            val tbWrappers = ppDrawing?.textboxWrappers.orEmpty()
            val tbById = tbWrappers.associateBy { it.shapeId }

            val elements = mutableListOf<SlideVisualElement>()
            val imagePaths = mutableListOf<String>()
            var titleCandidate = ""
            val bodyParts = mutableListOf<String>()

            val dg = ppDrawing?.dgContainer
            if (dg != null) {
                collectElementsFromEscher(
                    container = dg,
                    group = null,
                    slideWPt = slideWPt,
                    slideHPt = slideHPt,
                    scheme = scheme,
                    txDefaultCss = txDefaultCss,
                    titleDefaultCss = titleDefaultCss,
                    tbById = tbById,
                    picDataList = picDataList,
                    mediaOutputDir = mediaOutputDir,
                    slideTag = "ppt_deck_${sIdx + 1}",
                    outElements = elements,
                    outImages = imagePaths
                )
            }

            if (elements.isEmpty() && tbWrappers.isNotEmpty()) {
                var curY = 0.08f
                tbWrappers.forEachIndexed { idx, w ->
                    val paras = parseTextboxParagraphs(w, scheme, txDefaultCss, titleDefaultCss)
                    val text = paras.joinToString("\n") { p -> p.runs.joinToString("") { it.text } }.trim()
                    if (text.isNotEmpty()) {
                        elements.add(
                            SlideVisualElement(
                                kind = SlideVisualKind.TEXT_SHAPE,
                                xFrac = 0.06f,
                                yFrac = curY.coerceAtMost(0.82f),
                                wFrac = 0.88f,
                                hFrac = 0.16f,
                                text = text,
                                fontSizeSp = if (idx == 0) 24f else 15f,
                                isBold = idx == 0,
                                textColorHex = if (idx == 0) titleDefaultCss else txDefaultCss
                            )
                        )
                        curY += 0.18f
                    }
                }
            }

            elements.filter { it.kind == SlideVisualKind.TEXT_SHAPE && it.text.isNotBlank() }.forEach { el ->
                if (titleCandidate.isEmpty()) {
                    titleCandidate = el.text.lineSequence().firstOrNull()?.take(120).orEmpty()
                    val rest = el.text.lineSequence().drop(1).joinToString("\n").trim()
                    if (rest.isNotEmpty()) bodyParts.add(rest)
                } else {
                    bodyParts.add(el.text)
                }
            }

            SlideItem(
                title = titleCandidate.ifBlank { "Slide ${sIdx + 1}" },
                body = bodyParts.joinToString("\n\n"),
                imagePath = imagePaths.firstOrNull().orEmpty(),
                extraImagePaths = imagePaths,
                backgroundColorHex = bgCss,
                aspectRatio = aspectRatio,
                elements = elements
            )
        }

        return if (items.any { it.title.isNotBlank() || it.body.isNotBlank() || it.elements.isNotEmpty() || it.imagePath.isNotBlank() }) {
            SlideDeckData(items)
        } else null
    }

    private fun collectElementsFromEscher(
        container: EscherContainerRecord,
        group: GroupTransform?,
        slideWPt: Double,
        slideHPt: Double,
        scheme: ColorSchemeAtom?,
        txDefaultCss: String,
        titleDefaultCss: String,
        tbById: Map<Int, EscherTextboxWrapper>,
        picDataList: List<HSLFPictureData>,
        mediaOutputDir: File?,
        slideTag: String,
        outElements: MutableList<SlideVisualElement>,
        outImages: MutableList<String>
    ) {
        for (child in container.childRecords) {
            if (child !is EscherContainerRecord) continue
            when (child.recordId) {
                EscherContainerRecord.SPGR_CONTAINER -> {
                    val firstSp = child.childContainers.firstOrNull { it.recordId == EscherContainerRecord.SP_CONTAINER }
                    val spgr = firstSp?.getChildById(EscherSpgrRecord.RECORD_ID) as? EscherSpgrRecord
                    val rawBox = extractBoxPt(firstSp)
                    val nextGroup = if (spgr != null && rawBox != null && rawBox.wPt > 1.0 && rawBox.hPt > 1.0) {
                        GroupTransform(
                            parentBox = mapBox(rawBox, group),
                            childX1 = spgr.rectX1 / MASTER_UNITS_PER_PT,
                            childY1 = spgr.rectY1 / MASTER_UNITS_PER_PT,
                            childX2 = spgr.rectX2 / MASTER_UNITS_PER_PT,
                            childY2 = spgr.rectY2 / MASTER_UNITS_PER_PT
                        )
                    } else group
                    collectElementsFromEscher(
                        child, nextGroup, slideWPt, slideHPt, scheme, txDefaultCss, titleDefaultCss,
                        tbById, picDataList, mediaOutputDir, slideTag, outElements, outImages
                    )
                }
                EscherContainerRecord.SP_CONTAINER -> {
                    val sp = child.getChildById(EscherSpRecord.RECORD_ID) as? EscherSpRecord ?: continue
                    if ((sp.flags and EscherSpRecord.FLAG_DELETED) != 0) continue
                    if ((sp.flags and EscherSpRecord.FLAG_GROUP) != 0) continue
                    if ((sp.flags and EscherSpRecord.FLAG_BACKGROUND) != 0) continue
                    val rawBox = extractBoxPt(child) ?: continue
                    val box = mapBox(rawBox, group)
                    if (box.wPt < 2.0 || box.hPt < 2.0) continue

                    val xN = (box.xPt / slideWPt).toFloat().coerceIn(0f, 0.96f)
                    val yN = (box.yPt / slideHPt).toFloat().coerceIn(0f, 0.96f)
                    val wN = (box.wPt / slideWPt).toFloat().coerceIn(0.03f, 1f - xN)
                    val hN = (box.hPt / slideHPt).toFloat().coerceIn(0.03f, 1f - yN)

                    val opt = child.getChildById(EscherOptRecord.RECORD_ID) as? EscherOptRecord
                    val blipIdx = opt?.lookup<EscherSimpleProperty>(260)?.propertyValue
                    if (mediaOutputDir != null && blipIdx != null && blipIdx > 0 && blipIdx - 1 in picDataList.indices) {
                        val uri = saveHslfPicture(picDataList[blipIdx - 1], mediaOutputDir, "${slideTag}_sp${sp.shapeId}")
                        if (uri != null) {
                            val absPath = runCatching { File(java.net.URI(uri)).absolutePath }.getOrDefault("")
                            if (absPath.isNotBlank()) {
                                outImages.add(absPath)
                                outElements.add(
                                    SlideVisualElement(
                                        kind = SlideVisualKind.IMAGE,
                                        xFrac = xN, yFrac = yN, wFrac = wN, hFrac = hN,
                                        imagePath = absPath
                                    )
                                )
                                continue
                            }
                        }
                    }

                    val tb = tbById[sp.shapeId] ?: continue
                    val paras = parseTextboxParagraphs(tb, scheme, txDefaultCss, titleDefaultCss)
                    val text = paras.joinToString("\n") { p ->
                        val b = if (p.isBullet) "• " else ""
                        b + p.runs.joinToString("") { it.text }
                    }.trim()
                    if (text.isBlank()) continue
                    val firstRun = paras.firstOrNull()?.runs?.firstOrNull()
                    val fillClr = resolveOptFillCss(opt, scheme).orEmpty()
                    val (_, strokeClr) = resolveOptLine(opt, scheme)
                    val align = when (paras.firstOrNull()?.alignCss) {
                        "center" -> BlockAlign.CENTER
                        "right" -> BlockAlign.END
                        "justify" -> BlockAlign.JUSTIFY
                        else -> BlockAlign.START
                    }
                    outElements.add(
                        SlideVisualElement(
                            kind = SlideVisualKind.TEXT_SHAPE,
                            xFrac = xN, yFrac = yN, wFrac = wN, hFrac = hN,
                            text = text,
                            fontSizeSp = (firstRun?.szPt ?: 16.0).toFloat(),
                            isBold = firstRun?.bold ?: false,
                            isItalic = firstRun?.italic ?: false,
                            align = align,
                            textColorHex = firstRun?.colorCss ?: txDefaultCss,
                            fillColorHex = fillClr,
                            borderColorHex = strokeClr.orEmpty()
                        )
                    )
                }
            }
        }
    }

    private fun buildHtmlFromImpl(
        impl: HSLFSlideShowImpl,
        mediaOutputDir: File,
        singleSlideIndex: Int?,
        isDarkUi: Boolean
    ): String? {
        val records = impl.records ?: return null
        val docRec = records.filterIsInstance<Document>().firstOrNull() ?: return null
        val docAtom = docRec.documentAtom
        val slideWPt = ((docAtom?.slideSizeX?.toDouble() ?: 5760.0) / MASTER_UNITS_PER_PT).coerceIn(320.0, 1440.0)
        val slideHPt = ((docAtom?.slideSizeY?.toDouble() ?: 4320.0) / MASTER_UNITS_PER_PT).coerceIn(240.0, 1080.0)

        // Build persistId -> offset -> Slide record map
        val slideOffsetByPersistId = HashMap<Int, Int>()
        for (rec in records) {
            if (rec is PersistPtrHolder) {
                val map = rec.slideLocationsLookup
                if (map != null) {
                    for ((pid, off) in map) {
                        slideOffsetByPersistId[pid] = off
                    }
                }
            }
        }
        val slideByOffset = HashMap<Int, Slide>()
        val orderedSlidesAll = ArrayList<Slide>()
        for (rec in records) {
            if (rec is Slide) {
                orderedSlidesAll.add(rec)
            }
        }
        if (orderedSlidesAll.isEmpty()) return null

        // Map persistId via Document's SlideListWithText if available, else keep record order
        val slidePersistSets = docRec.slideSlideListWithText?.slideAtomsSets.orEmpty()
        val picDataList = runCatching { impl.pictureData }.getOrDefault(emptyList())
        val totalSlides = if (slidePersistSets.isNotEmpty()) max(slidePersistSets.size, orderedSlidesAll.size) else orderedSlidesAll.size
        // Prefer orderedSlidesAll directly matched in order
        val slides = orderedSlidesAll
        val indices = if (singleSlideIndex != null) {
            listOf(singleSlideIndex.coerceIn(0, slides.lastIndex))
        } else {
            slides.indices.toList()
        }

        mediaOutputDir.mkdirs()
        val slidesSb = StringBuilder()
        for (sIdx in indices) {
            val slide = slides[sIdx]
            val scheme = slide.colorScheme
            val bgCss = resolveColorSchemeHex(scheme?.backgroundColourRGB) ?: "#FFFFFF"
            val txDefaultCss = resolveColorSchemeHex(scheme?.textAndLinesColourRGB) ?: "#1F2421"
            val titleDefaultCss = resolveColorSchemeHex(scheme?.titleTextColourRGB) ?: txDefaultCss

            val clickAttr = if (singleSlideIndex == null) {
                " onclick=\"window.FolioBridge && window.FolioBridge.onSlideClick($sIdx)\""
            } else ""

            slidesSb.append("<div class=\"slide-card\" data-slide=\"$sIdx\"$clickAttr>")
            if (singleSlideIndex == null) {
                slidesSb.append("<div class=\"slide-meta\">${sIdx + 1} / ${slides.size}</div>")
            }
            slidesSb.append("<div class=\"slide-viewport\" data-w=\"$slideWPt\" data-h=\"$slideHPt\">")
            slidesSb.append("<div class=\"slide-canvas\" style=\"width:${slideWPt}px;height:${slideHPt}px;background:$bgCss;\">")

            val ppDrawing = slide.ppDrawing
            val dgContainer = ppDrawing?.dgContainer
            val tbWrappersById = HashMap<Int, EscherTextboxWrapper>()
            ppDrawing?.textboxWrappers?.forEach { w ->
                tbWrappersById[w.shapeId] = w
            }

            if (dgContainer != null) {
                renderEscherContainer(
                    container = dgContainer,
                    group = null,
                    scheme = scheme,
                    txDefaultCss = txDefaultCss,
                    titleDefaultCss = titleDefaultCss,
                    tbWrappersById = tbWrappersById,
                    picDataList = picDataList,
                    mediaOutputDir = mediaOutputDir,
                    slideTag = "ppt_${sIdx + 1}",
                    sb = slidesSb
                )
            } else if (!ppDrawing?.textboxWrappers.isNullOrEmpty()) {
                // Fallback vertical flow if no Escher dgContainer anchors exist
                var curY = 36.0
                ppDrawing?.textboxWrappers?.forEach { wrapper ->
                    val paras = parseTextboxParagraphs(wrapper, scheme, txDefaultCss, titleDefaultCss)
                    if (paras.isNotEmpty()) {
                        val hEst = (paras.size * 26.0 + 24.0).coerceIn(48.0, slideHPt - 40.0)
                        slidesSb.append("<div class=\"ppt-sp\" style=\"position:absolute;left:42px;top:${curY}px;width:${slideWPt - 84.0}px;height:${hEst}px;padding:6px 10px;box-sizing:border-box;\">")
                        slidesSb.append(renderParagraphsHtml(paras))
                        slidesSb.append("</div>")
                        curY = min(slideHPt - 48.0, curY + hEst + 12.0)
                    }
                }
            }

            // Also include any trailing SlideAtomsSet text records that didn't map to an Escher shape
            val setForSlide = slidePersistSets.getOrNull(sIdx)
            if (setForSlide != null && dgContainer == null && ppDrawing?.textboxWrappers.isNullOrEmpty()) {
                val extraTexts = setForSlide.slideRecords.mapNotNull { rec ->
                    when (rec) {
                        is TextCharsAtom -> rec.text
                        is TextBytesAtom -> rec.text
                        else -> null
                    }?.trim()?.takeIf { it.isNotEmpty() }
                }
                if (extraTexts.isNotEmpty()) {
                    slidesSb.append("<div class=\"ppt-sp\" style=\"position:absolute;left:44px;top:40px;width:${slideWPt - 88.0}px;height:${slideHPt - 80.0}px;\">")
                    extraTexts.forEachIndexed { i, t ->
                        val sz = if (i == 0) 26 else 16
                        val clr = if (i == 0) titleDefaultCss else txDefaultCss
                        val wt = if (i == 0) "font-weight:700;" else ""
                        slidesSb.append("<div class=\"ppt-p\" style=\"font-size:${sz}px;color:$clr;$wt margin-bottom:8px;\">${OoxmlHeavyHelpers.escapeHtml(t)}</div>")
                    }
                    slidesSb.append("</div>")
                }
            }

            slidesSb.append("</div></div></div>\n")
        }

        if (slidesSb.isBlank()) return null
        return PptxHeavyHtmlEngine.wrapPresentationShell(
            slidesInnerHtml = slidesSb.toString(),
            slideWPt = slideWPt,
            slideHPt = slideHPt,
            isSingleMode = singleSlideIndex != null,
            isDarkUi = isDarkUi
        )
    }

    private fun renderEscherContainer(
        container: EscherContainerRecord,
        group: GroupTransform?,
        scheme: ColorSchemeAtom?,
        txDefaultCss: String,
        titleDefaultCss: String,
        tbWrappersById: Map<Int, EscherTextboxWrapper>,
        picDataList: List<HSLFPictureData>,
        mediaOutputDir: File,
        slideTag: String,
        sb: StringBuilder
    ) {
        for (child in container.childRecords) {
            if (child !is EscherContainerRecord) continue
            when (child.recordId) {
                EscherContainerRecord.SPGR_CONTAINER -> {
                    // Check if group has its own SpContainer first
                    val firstSp = child.childContainers.firstOrNull { it.recordId == EscherContainerRecord.SP_CONTAINER }
                    val spgr = firstSp?.getChildById(EscherSpgrRecord.RECORD_ID) as? EscherSpgrRecord
                    val rawBox = extractBoxPt(firstSp)
                    val nextGroup = if (spgr != null && rawBox != null && rawBox.wPt > 1.0 && rawBox.hPt > 1.0) {
                        val mappedBox = mapBox(rawBox, group)
                        GroupTransform(
                            parentBox = mappedBox,
                            childX1 = spgr.rectX1 / MASTER_UNITS_PER_PT,
                            childY1 = spgr.rectY1 / MASTER_UNITS_PER_PT,
                            childX2 = spgr.rectX2 / MASTER_UNITS_PER_PT,
                            childY2 = spgr.rectY2 / MASTER_UNITS_PER_PT
                        )
                    } else group
                    renderEscherContainer(child, nextGroup, scheme, txDefaultCss, titleDefaultCss, tbWrappersById, picDataList, mediaOutputDir, slideTag, sb)
                }
                EscherContainerRecord.SP_CONTAINER -> {
                    val sp = child.getChildById(EscherSpRecord.RECORD_ID) as? EscherSpRecord ?: continue
                    if ((sp.flags and EscherSpRecord.FLAG_DELETED) != 0) continue
                    if ((sp.flags and EscherSpRecord.FLAG_GROUP) != 0) continue

                    val isBackground = (sp.flags and EscherSpRecord.FLAG_BACKGROUND) != 0
                    val rawBox = extractBoxPt(child)
                    val box = if (rawBox != null) mapBox(rawBox, group) else null
                    val opt = child.getChildById(EscherOptRecord.RECORD_ID) as? EscherOptRecord

                    val fillColor = resolveOptFillCss(opt, scheme)
                    val (strokeW, strokeClr) = resolveOptLine(opt, scheme)

                    if (isBackground && fillColor != null) {
                        sb.append("<div style=\"position:absolute;left:0;top:0;width:100%;height:100%;background:$fillColor;pointer-events:none;\"></div>")
                        continue
                    }

                    if (box == null || box.wPt < 2.0 || box.hPt < 2.0) continue

                    // Check picture BLIP property (260 = BLIP__BLIPTODISPLAY)
                    val blipProp = opt?.lookup<EscherSimpleProperty>(260)
                    val blipIdx = blipProp?.propertyValue
                    if (blipIdx != null && blipIdx > 0 && blipIdx - 1 in picDataList.indices) {
                        val picData = picDataList[blipIdx - 1]
                        val uri = saveHslfPicture(picData, mediaOutputDir, "${slideTag}_sp${sp.shapeId}")
                        if (uri != null) {
                            sb.append(
                                "<div class=\"ppt-sp\" style=\"position:absolute;left:${fmt(box.xPt)}px;top:${fmt(box.yPt)}px;width:${fmt(box.wPt)}px;height:${fmt(box.hPt)}px;\">" +
                                    "<img src=\"${OoxmlHeavyHelpers.escapeHtml(uri)}\" style=\"width:100%;height:100%;object-fit:fill;display:block;\" alt=\"Slide image\"/>" +
                                    "</div>"
                            )
                            continue
                        }
                    }

                    val tbWrapper = tbWrappersById[sp.shapeId]
                    val paras = if (tbWrapper != null) parseTextboxParagraphs(tbWrapper, scheme, txDefaultCss, titleDefaultCss) else emptyList()
                    if (paras.isEmpty() && fillColor == null && strokeW <= 0.0) continue

                    val bgStyle = if (fillColor != null) "background:$fillColor;" else ""
                    val borderStyle = if (strokeW > 0.0 && strokeClr != null) "border:${fmt(strokeW)}px solid $strokeClr;" else ""
                    val radiusStyle = when (sp.shapeType.toInt()) {
                        2 -> "border-radius:10px;" // RoundRectangle
                        3 -> "border-radius:50%;"  // Ellipse
                        else -> ""
                    }
                    sb.append(
                        "<div class=\"ppt-sp\" style=\"position:absolute;left:${fmt(box.xPt)}px;top:${fmt(box.yPt)}px;width:${fmt(box.wPt)}px;height:${fmt(box.hPt)}px;" +
                            "box-sizing:border-box;padding:5px 7px;$bgStyle$borderStyle$radiusStyle overflow:visible;\">"
                    )
                    if (paras.isNotEmpty()) sb.append(renderParagraphsHtml(paras))
                    sb.append("</div>")
                }
            }
        }
    }

    private fun extractBoxPt(spContainer: EscherContainerRecord?): BoxPt? {
        if (spContainer == null) return null
        val client = spContainer.getChildById(EscherClientAnchorRecord.RECORD_ID) as? EscherClientAnchorRecord
        if (client != null) {
            // In HSLF: flag=top(y1), col1=left(x1), dx1=right(x2), row1=bottom(y2) in 576/inch master units
            val y1 = client.flag / MASTER_UNITS_PER_PT
            val x1 = client.col1 / MASTER_UNITS_PER_PT
            val x2 = client.dx1 / MASTER_UNITS_PER_PT
            val y2 = client.row1 / MASTER_UNITS_PER_PT
            val w = x2 - x1
            val h = y2 - y1
            if (w > 0.5 && h > 0.5) return BoxPt(x1, y1, w, h)
        }
        val child = spContainer.getChildById(EscherChildAnchorRecord.RECORD_ID) as? EscherChildAnchorRecord
        if (child != null) {
            val x1 = child.dx1 / MASTER_UNITS_PER_PT
            val y1 = child.dy1 / MASTER_UNITS_PER_PT
            val x2 = child.dx2 / MASTER_UNITS_PER_PT
            val y2 = child.dy2 / MASTER_UNITS_PER_PT
            val w = x2 - x1
            val h = y2 - y1
            if (w > 0.5 && h > 0.5) return BoxPt(x1, y1, w, h)
        }
        return null
    }

    private fun mapBox(raw: BoxPt, group: GroupTransform?): BoxPt {
        if (group == null) return raw
        val chW = (group.childX2 - group.childX1).takeIf { it > 1.0 } ?: return raw
        val chH = (group.childY2 - group.childY1).takeIf { it > 1.0 } ?: return raw
        val sx = group.parentBox.wPt / chW
        val sy = group.parentBox.hPt / chH
        return BoxPt(
            xPt = group.parentBox.xPt + (raw.xPt - group.childX1) * sx,
            yPt = group.parentBox.yPt + (raw.yPt - group.childY1) * sy,
            wPt = raw.wPt * sx,
            hPt = raw.hPt * sy
        )
    }

    private fun resolveOptFillCss(opt: EscherOptRecord?, scheme: ColorSchemeAtom?): String? {
        if (opt == null) return null
        val noFillProp = opt.lookup<EscherSimpleProperty>(447) // FILL__NOFILLHITTEST
        if (noFillProp != null) {
            val v = noFillProp.propertyValue
            val useF = (v and 0x00100000) != 0
            val fillEnabled = (v and 0x00000010) != 0
            if (useF && !fillEnabled) return null
        }
        val fillColorProp = opt.lookup<EscherSimpleProperty>(385) ?: return null // FILL__FILLCOLOR
        return decodeHslfColorInt(fillColorProp.propertyValue, scheme)
    }

    private fun resolveOptLine(opt: EscherOptRecord?, scheme: ColorSchemeAtom?): Pair<Double, String?> {
        if (opt == null) return 0.0 to null
        val noLineProp = opt.lookup<EscherSimpleProperty>(511) // LINESTYLE__NOLINEDRAWDASH
        if (noLineProp != null && (noLineProp.propertyValue and 0x00080008) == 0x00080000) {
            return 0.0 to null
        }
        val clrProp = opt.lookup<EscherSimpleProperty>(448) // LINESTYLE__COLOR
        val clr = clrProp?.let { decodeHslfColorInt(it.propertyValue, scheme) } ?: return 0.0 to null
        val wProp = opt.lookup<EscherSimpleProperty>(459) // LINESTYLE__LINEWIDTH (EMUs, default 9525 = 0.75pt)
        val wPt = ((wProp?.propertyValue ?: 9525) / 12700.0).coerceIn(0.5, 10.0)
        return wPt to clr
    }

    private fun decodeHslfColorInt(raw: Int, scheme: ColorSchemeAtom?): String? {
        val flag = (raw ushr 24) and 0xFF
        if (flag == 0xFE) {
            val schemeIdx = raw and 0x07
            val schemeRgb = scheme?.getColor(schemeIdx) ?: return null
            return resolveColorSchemeHex(schemeRgb)
        }
        if (flag == 0x08) {
            val schemeIdx = raw and 0x07
            val schemeRgb = scheme?.getColor(schemeIdx) ?: return null
            return resolveColorSchemeHex(schemeRgb)
        }
        val r = raw and 0xFF
        val g = (raw shr 8) and 0xFF
        val b = (raw shr 16) and 0xFF
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    private fun resolveColorSchemeHex(rgbInt: Int?): String? {
        if (rgbInt == null) return null
        val r = rgbInt and 0xFF
        val g = (rgbInt shr 8) and 0xFF
        val b = (rgbInt shr 16) and 0xFF
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    private fun parseTextboxParagraphs(
        wrapper: EscherTextboxWrapper,
        scheme: ColorSchemeAtom?,
        txDefaultCss: String,
        titleDefaultCss: String
    ): List<PptParagraph> {
        val childRecs = wrapper.childRecords ?: return emptyList()
        var fullText = ""
        var textType = TextHeaderAtom.BODY_TYPE
        var styleAtom: StyleTextPropAtom? = null

        for (rec in childRecs) {
            when (rec) {
                is TextHeaderAtom -> textType = rec.textType
                is TextCharsAtom -> fullText = rec.text.orEmpty()
                is TextBytesAtom -> fullText = rec.text.orEmpty()
                is StyleTextPropAtom -> styleAtom = rec
            }
        }
        if (fullText.isBlank()) return emptyList()
        val isTitle = textType == TextHeaderAtom.TITLE_TYPE || textType == TextHeaderAtom.CENTER_TITLE_TYPE
        val baseColor = if (isTitle) titleDefaultCss else txDefaultCss
        val baseSzPt = if (isTitle) 28.0 else 16.0

        val normalizedText = fullText.replace("\r\n", "\r").replace('\n', '\r')
        val paraStyles = styleAtom?.paragraphStyles.orEmpty()
        val charStyles = styleAtom?.characterStyles.orEmpty()

        // Map character index -> paragraph Style & character Style
        val out = ArrayList<PptParagraph>()
        var charOffset = 0
        val rawParagraphs = normalizedText.split('\r')
        for (pTxt in rawParagraphs) {
            val pLen = pTxt.length
            val pProp = findPropAt(paraStyles, charOffset)
            val algnVal = pProp?.findByName("alignment")?.value ?: if (isTitle && textType == TextHeaderAtom.CENTER_TITLE_TYPE) 1 else 0
            val alignCss = when (algnVal) {
                1 -> "center"
                2 -> "right"
                3 -> "justify"
                else -> "left"
            }
            val bulletVal = pProp?.findByName("bullet")?.value ?: 0
            val indent = (pProp?.indentLevel?.toInt() ?: 0).coerceIn(0, 6)

            val runs = ArrayList<PptRunSpan>()
            if (pTxt.isNotEmpty()) {
                var pos = 0
                while (pos < pLen) {
                    val absPos = charOffset + pos
                    val cProp = findPropAt(charStyles, absPos)
                    val remainingRun = remainingPropLength(charStyles, absPos, pLen - pos)
                    val seg = pTxt.substring(pos, pos + remainingRun)
                    val flags = cProp?.findByName("char_flags")?.value ?: 0
                    val bold = (flags and 0x01) != 0 || (cProp?.findByName("bold")?.value ?: 0) != 0
                    val italic = (flags and 0x02) != 0 || (cProp?.findByName("italic")?.value ?: 0) != 0
                    val underline = (flags and 0x04) != 0 || (cProp?.findByName("underline")?.value ?: 0) != 0
                    val sz = cProp?.findByName("font.size")?.value?.toDouble()?.takeIf { it in 6.0..120.0 } ?: baseSzPt
                    val clr = cProp?.findByName("font.color")?.value?.let { decodeHslfColorInt(it, scheme) } ?: baseColor
                    runs.add(PptRunSpan(seg, sz, bold, italic, underline, clr))
                    pos += remainingRun
                }
            }
            if (runs.isNotEmpty()) {
                out.add(PptParagraph(alignCss, indent, isBullet = bulletVal != 0, runs = runs))
            }
            charOffset += pLen + 1 // +1 for \r
        }
        return out
    }

    private fun findPropAt(list: List<TextPropCollection>, offset: Int): TextPropCollection? {
        var acc = 0
        for (item in list) {
            val cov = item.charactersCovered.coerceAtLeast(1)
            if (offset < acc + cov) return item
            acc += cov
        }
        return list.lastOrNull()
    }

    private fun remainingPropLength(list: List<TextPropCollection>, offset: Int, maxLen: Int): Int {
        var acc = 0
        for (item in list) {
            val cov = item.charactersCovered.coerceAtLeast(1)
            if (offset < acc + cov) {
                return min(maxLen, (acc + cov) - offset).coerceAtLeast(1)
            }
            acc += cov
        }
        return maxLen.coerceAtLeast(1)
    }

    private fun renderParagraphsHtml(paras: List<PptParagraph>): String = buildString {
        paras.forEach { p ->
            val marL = p.indentLevel * 16
            append("<div class=\"ppt-p\" style=\"text-align:${p.alignCss};margin-left:${marL}px;margin-bottom:4px;line-height:1.22;\">")
            if (p.isBullet) append("<span style=\"margin-right:4px;\">•</span>")
            p.runs.forEach { r ->
                val decos = if (r.underline) "text-decoration:underline;" else ""
                val wt = if (r.bold) "font-weight:700;" else ""
                val st = if (r.italic) "font-style:italic;" else ""
                val sz = String.format(Locale.US, "font-size:%.1fpx;", r.szPt ?: 16.0)
                val clr = "color:${r.colorCss ?: "#1F2421"};"
                append("<span style=\"$sz$clr$wt$st$decos\">${OoxmlHeavyHelpers.escapeHtml(r.text)}</span>")
            }
            append("</div>")
        }
    }

    private fun saveHslfPicture(picData: HSLFPictureData, mediaDir: File, prefix: String): String? {
        val bytes = runCatching { picData.data }.getOrNull() ?: return null
        if (bytes.size !in 32..24_000_000) return null
        val ext = picData.type?.extension?.removePrefix(".")?.lowercase().orEmpty().ifBlank { "png" }
        if (ext == "wmf" || ext == "emf" || ext == "pict") return null
        return runCatching {
            val out = File(mediaDir, "${prefix}_${bytes.size}.$ext")
            if (!out.exists()) out.writeBytes(bytes)
            out.toURI().toString()
        }.getOrNull()
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
