package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.InflaterInputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PdfLayoutMode(val id: String) {
    AUTO("auto"),
    SINGLE_PAGE("single"),
    SPLIT_2UP_LTR("split_2_ltr"),
    SPLIT_2UP_RTL("split_2_rtl"),
    SPLIT_4UP_GRID("split_4_grid"),
    REFLOW_TEXT("reflow");

    companion object {
        fun fromId(id: String?): PdfLayoutMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class PdfVirtualPage(
    val virtualIndex: Int,
    val physicalPageIndex: Int,
    val subPageIndex: Int,
    val totalSubPages: Int,
    val region: RectF,
    val label: String,
    val detectedSpreadHint: Boolean = false,
    val aspectRatio: Float = 0.707f
)

data class PdfPageLayoutAnalysis(
    val isMultiPageSpread: Boolean,
    val isFourUpGrid: Boolean,
    val splitCenterXFrac: Float,
    val splitCenterYFrac: Float
)

data class PdfSearchMatch(
    val physicalPageIndex: Int,
    val virtualPageIndex: Int,
    val pageLabel: String,
    val snippet: String,
    val matchCountOnPage: Int
)

/**
 * Smart Adaptive Mobile PDF Engine:
 * - Automatically detects 2-page-on-1 horizontal spreads & 2x2 4-page-on-1 grids using aspect ratio + whitespace gutter analysis.
 * - Splits wide/multi-page PDF sheets into crisp full-screen phone virtual pages (LTR, RTL, or 4-up).
 * - Automatically scans luminance boundaries to trim dead white PDF margins for maximum legibility.
 * - Extracts offline reflowable & searchable per-page text from uncompressed and FlateDecode (zlib) PDF streams,
 *   including /ToUnicode CMap tables for Cyrillic/Unicode CID fonts.
 */
object PdfSmartEngine {

    /**
     * Analyzes a rendered physical PDF page to detect whether it actually contains 2 or 4 pages on one sheet.
     */
    fun analyzePhysicalPage(renderer: PdfRenderer, pageIndex: Int): PdfPageLayoutAnalysis {
        if (pageIndex !in 0 until renderer.pageCount) {
            return PdfPageLayoutAnalysis(false, false, 0.5f, 0.5f)
        }
        return renderer.openPage(pageIndex).use { page ->
            val aspect = page.width.toFloat() / page.height.coerceAtLeast(1).toFloat()
            val sampleW = 240
            val sampleH = (sampleW / aspect).roundToInt().coerceIn(120, 380)
            val bmp = Bitmap.createBitmap(sampleW, sampleH, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            val pixels = IntArray(sampleW * sampleH)
            bmp.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
            bmp.recycle()

            // Measure ink density in each column between 40%..60% width to find a vertical split gutter
            val colStart = (sampleW * 0.40f).toInt()
            val colEnd = (sampleW * 0.60f).toInt()
            var bestCol = sampleW / 2
            var minColInk = Float.MAX_VALUE
            var avgColInk = 0f

            for (x in 0 until sampleW) {
                var ink = 0
                for (y in (sampleH * 0.08f).toInt() until (sampleH * 0.92f).toInt()) {
                    if (isInkPixel(pixels[y * sampleW + x])) ink++
                }
                val ratio = ink.toFloat() / sampleH
                avgColInk += ratio
                if (x in colStart..colEnd && ratio < minColInk) {
                    minColInk = ratio
                    bestCol = x
                }
            }
            avgColInk /= sampleW.coerceAtLeast(1)

            // Also check horizontal gutter between 42%..58% height (for 4-up 2x2 sheets)
            val rowStart = (sampleH * 0.42f).toInt()
            val rowEnd = (sampleH * 0.58f).toInt()
            var bestRow = sampleH / 2
            var minRowInk = Float.MAX_VALUE
            var avgRowInk = 0f

            for (y in 0 until sampleH) {
                var ink = 0
                for (x in (sampleW * 0.08f).toInt() until (sampleW * 0.92f).toInt()) {
                    if (isInkPixel(pixels[y * sampleW + x])) ink++
                }
                val ratio = ink.toFloat() / sampleW
                avgRowInk += ratio
                if (y in rowStart..rowEnd && ratio < minRowInk) {
                    minRowInk = ratio
                    bestRow = y
                }
            }
            avgRowInk /= sampleH.coerceAtLeast(1)

            // Verify both left and right halves actually contain ink
            val leftHasInk = hasInkInRect(pixels, sampleW, sampleH, 0.05f, 0.08f, 0.45f, 0.92f)
            val rightHasInk = hasInkInRect(pixels, sampleW, sampleH, 0.55f, 0.08f, 0.95f, 0.92f)
            val topHasInk = hasInkInRect(pixels, sampleW, sampleH, 0.05f, 0.05f, 0.95f, 0.45f)
            val bottomHasInk = hasInkInRect(pixels, sampleW, sampleH, 0.05f, 0.55f, 0.95f, 0.95f)

            val hasVerticalGutter = leftHasInk && rightHasInk && minColInk < 0.015f && avgColInk > 0.02f
            val hasHorizontalGutter = topHasInk && bottomHasInk && minRowInk < 0.015f && avgRowInk > 0.02f

            val isWideLandscape = aspect >= 1.12f
            val isFourUp = hasVerticalGutter && hasHorizontalGutter && aspect in 0.65f..1.55f &&
                hasInkInRect(pixels, sampleW, sampleH, 0.05f, 0.05f, 0.45f, 0.45f) &&
                hasInkInRect(pixels, sampleW, sampleH, 0.55f, 0.55f, 0.95f, 0.95f)
            val isTwoUp = !isFourUp && (isWideLandscape && (hasVerticalGutter || aspect >= 1.25f))

            PdfPageLayoutAnalysis(
                isMultiPageSpread = isTwoUp || isFourUp,
                isFourUpGrid = isFourUp,
                splitCenterXFrac = (bestCol.toFloat() / sampleW).coerceIn(0.42f, 0.58f),
                splitCenterYFrac = (bestRow.toFloat() / sampleH).coerceIn(0.42f, 0.58f)
            )
        }
    }

    /**
     * Builds the flat list of virtual mobile-friendly pages for the entire PDF given the active layout mode.
     */
    fun buildVirtualPages(
        renderer: PdfRenderer,
        mode: PdfLayoutMode
    ): List<PdfVirtualPage> {
        val count = renderer.pageCount
        if (count <= 0) return emptyList()

        // Fast-sample first few pages for AUTO mode (plus per-page aspect check) so even 500-page PDFs open instantly
        val result = mutableListOf<PdfVirtualPage>()
        var vIdx = 0

        for (p in 0 until count) {
            val (pw, ph) = renderer.openPage(p).use { it.width to it.height }
            val pageAspect = (pw.toFloat() / ph.coerceAtLeast(1).toFloat()).coerceIn(0.4f, 2.8f)

            val effectiveMode = if (mode == PdfLayoutMode.AUTO) {
                if (pageAspect >= 1.15f) {
                    // Analyze gutter on wide pages to confirm 2-up spread vs 4-up grid
                    if (p < 12) {
                        val analysis = analyzePhysicalPage(renderer, p)
                        when {
                            analysis.isFourUpGrid -> PdfLayoutMode.SPLIT_4UP_GRID
                            analysis.isMultiPageSpread -> PdfLayoutMode.SPLIT_2UP_LTR
                            else -> PdfLayoutMode.SINGLE_PAGE
                        }
                    } else {
                        PdfLayoutMode.SPLIT_2UP_LTR
                    }
                } else {
                    PdfLayoutMode.SINGLE_PAGE
                }
            } else {
                mode
            }

            fun virtualAspect(rect: RectF): Float =
                (pageAspect * rect.width() / rect.height().coerceAtLeast(0.01f)).coerceIn(0.45f, 2.4f)

            when (effectiveMode) {
                PdfLayoutMode.SPLIT_2UP_LTR -> {
                    val splitX = if (p < 12) analyzePhysicalPage(renderer, p).splitCenterXFrac else 0.5f
                    val r1 = RectF(0f, 0f, splitX, 1f)
                    val r2 = RectF(splitX, 0f, 1f, 1f)
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 0,
                            totalSubPages = 2,
                            region = r1,
                            label = "${p + 1}A",
                            detectedSpreadHint = true,
                            aspectRatio = virtualAspect(r1)
                        )
                    )
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 1,
                            totalSubPages = 2,
                            region = r2,
                            label = "${p + 1}B",
                            detectedSpreadHint = true,
                            aspectRatio = virtualAspect(r2)
                        )
                    )
                }
                PdfLayoutMode.SPLIT_2UP_RTL -> {
                    val splitX = if (p < 12) analyzePhysicalPage(renderer, p).splitCenterXFrac else 0.5f
                    val r1 = RectF(splitX, 0f, 1f, 1f)
                    val r2 = RectF(0f, 0f, splitX, 1f)
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 0,
                            totalSubPages = 2,
                            region = r1,
                            label = "${p + 1}R",
                            detectedSpreadHint = true,
                            aspectRatio = virtualAspect(r1)
                        )
                    )
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 1,
                            totalSubPages = 2,
                            region = r2,
                            label = "${p + 1}L",
                            detectedSpreadHint = true,
                            aspectRatio = virtualAspect(r2)
                        )
                    )
                }
                PdfLayoutMode.SPLIT_4UP_GRID -> {
                    val analysis = if (p < 12) analyzePhysicalPage(renderer, p) else PdfPageLayoutAnalysis(true, true, 0.5f, 0.5f)
                    val sx = analysis.splitCenterXFrac
                    val sy = analysis.splitCenterYFrac
                    val quads = listOf(
                        RectF(0f, 0f, sx, sy) to "${p + 1}.1",
                        RectF(sx, 0f, 1f, sy) to "${p + 1}.2",
                        RectF(0f, sy, sx, 1f) to "${p + 1}.3",
                        RectF(sx, sy, 1f, 1f) to "${p + 1}.4"
                    )
                    quads.forEachIndexed { qIdx, (rect, lbl) ->
                        result.add(
                            PdfVirtualPage(
                                virtualIndex = vIdx++,
                                physicalPageIndex = p,
                                subPageIndex = qIdx,
                                totalSubPages = 4,
                                region = rect,
                                label = lbl,
                                detectedSpreadHint = true,
                                aspectRatio = virtualAspect(rect)
                            )
                        )
                    }
                }
                else -> {
                    val full = RectF(0f, 0f, 1f, 1f)
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 0,
                            totalSubPages = 1,
                            region = full,
                            label = "${p + 1}",
                            detectedSpreadHint = false,
                            aspectRatio = pageAspect
                        )
                    )
                }
            }
        }
        return result
    }

    /**
     * Renders a crisp virtual page region using PdfRenderer transform Matrix and optionally auto-crops dead white margins.
     */
    fun renderVirtualPageBitmap(
        renderer: PdfRenderer,
        vPage: PdfVirtualPage,
        autoCropMargins: Boolean,
        targetWidthPx: Int = 1440
    ): Bitmap? {
        if (vPage.physicalPageIndex !in 0 until renderer.pageCount) return null
        return renderer.openPage(vPage.physicalPageIndex).use { page ->
            val r = vPage.region
            val regionPtsW = (page.width * r.width()).coerceAtLeast(1f)
            val regionPtsH = (page.height * r.height()).coerceAtLeast(1f)
            val renderW = targetWidthPx.coerceIn(720, 1800)
            val scale = renderW / regionPtsW
            val renderH = (regionPtsH * scale).roundToInt().coerceIn(480, 2800)

            val fullRegionBmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
            Canvas(fullRegionBmp).drawColor(Color.WHITE)

            val matrix = Matrix().apply {
                postTranslate(-page.width * r.left, -page.height * r.top)
                postScale(scale, scale)
            }
            page.render(fullRegionBmp, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            if (!autoCropMargins) {
                fullRegionBmp
            } else {
                val cropRect = detectContentBounds(fullRegionBmp)
                if (cropRect != null &&
                    cropRect.width() > renderW * 0.25f &&
                    cropRect.height() > renderH * 0.20f &&
                    (cropRect.width() < renderW * 0.96f || cropRect.height() < renderH * 0.96f)
                ) {
                    val cropped = Bitmap.createBitmap(
                        fullRegionBmp,
                        cropRect.left,
                        cropRect.top,
                        cropRect.width(),
                        cropRect.height()
                    )
                    fullRegionBmp.recycle()
                    cropped
                } else {
                    fullRegionBmp
                }
            }
        }
    }

    /**
     * Scans a rendered page bitmap with a fast stride to locate the tight ink bounding box + 2.5% breathing margin.
     */
    fun detectContentBounds(bitmap: Bitmap): Rect? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 60 || h < 60) return null

        val step = max(2, min(w, h) / 220)
        var minX = w
        var minY = h
        var maxX = 0
        var maxY = 0
        var found = false

        val rowPixels = IntArray(w)
        var y = 0
        while (y < h) {
            bitmap.getPixels(rowPixels, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                if (isInkPixel(rowPixels[x])) {
                    found = true
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                x += step
            }
            y += step
        }

        if (!found || maxX <= minX || maxY <= minY) return null

        val padX = (w * 0.025f).roundToInt().coerceAtLeast(10)
        val padY = (h * 0.022f).roundToInt().coerceAtLeast(10)

        return Rect(
            (minX - padX).coerceAtLeast(0),
            (minY - padY).coerceAtLeast(0),
            (maxX + padX).coerceAtMost(w),
            (maxY + padY).coerceAtMost(h)
        )
    }

    /**
     * Extracts text per physical PDF page, decoding both uncompressed & FlateDecode streams,
     * hex strings (<...>), and /ToUnicode CMap tables (essential for Ukrainian/Cyrillic PDFs).
     */
    fun extractPageTexts(pdfFile: File, expectedPageCount: Int = 0): List<String> = runCatching {
        if (!pdfFile.exists() || pdfFile.length() > 30_000_000L) return@runCatching emptyList()
        val bytes = pdfFile.readBytes()
        val latin = String(bytes, Charsets.ISO_8859_1)

        // 1. Parse all indirect objects & decode streams (both CMap tables and text content streams)
        val cMap = HashMap<Int, String>(512)
        val objStreams = LinkedHashMap<Int, String>()
        val orderedTextStreams = mutableListOf<String>()

        val objRegex = Regex("""(\d+)\s+\d+\s+obj\b""")
        val objMatches = objRegex.findAll(latin).toList()

        for (i in objMatches.indices) {
            val objMatch = objMatches[i]
            val objNum = objMatch.groupValues[1].toIntOrNull() ?: continue
            val startPos = objMatch.range.last + 1
            val endObjIdx = latin.indexOf("endobj", startPos).takeIf { it > startPos }
                ?: objMatches.getOrNull(i + 1)?.range?.first
                ?: latin.length
            val objBody = latin.substring(startPos, endObjIdx)

            val streamKeywordIdx = objBody.indexOf("stream")
            if (streamKeywordIdx < 0) continue
            val dictHeader = objBody.substring(0, streamKeywordIdx)
            if ("/Subtype /Image" in dictHeader || "/Subtype/Image" in dictHeader) continue

            var dataRelStart = streamKeywordIdx + 6
            if (dataRelStart < objBody.length && objBody[dataRelStart] == '\r') dataRelStart++
            if (dataRelStart < objBody.length && objBody[dataRelStart] == '\n') dataRelStart++
            val endStreamRel = objBody.indexOf("endstream", dataRelStart)
            if (endStreamRel <= dataRelStart) continue

            val absStart = startPos + dataRelStart
            val sliceLen = (endStreamRel - dataRelStart).coerceAtMost(750_000)
            if (sliceLen <= 4) continue

            val decodedStream = if ("FlateDecode" in dictHeader) {
                runCatching {
                    val slice = bytes.copyOfRange(absStart, absStart + sliceLen)
                    val inflated = InflaterInputStream(ByteArrayInputStream(slice)).use { it.readBytes() }
                    String(inflated, Charsets.ISO_8859_1)
                }.getOrNull()
            } else {
                objBody.substring(dataRelStart, endStreamRel)
            } ?: continue

            if ("begincmap" in decodedStream || "beginbfchar" in decodedStream || "beginbfrange" in decodedStream) {
                parseToUnicodeCMap(decodedStream, cMap)
            } else if ("BT" in decodedStream && ("Tj" in decodedStream || "TJ" in decodedStream || "'" in decodedStream)) {
                objStreams[objNum] = decodedStream
                orderedTextStreams.add(decodedStream)
            }
        }

        // 2. Map physical /Type /Page objects -> /Contents object reference(s)
        val pageRegex = Regex("""/Type\s*/Page(?![a-zA-Z])""")
        val pageTextList = mutableListOf<String>()
        for (i in objMatches.indices) {
            val startPos = objMatches[i].range.last + 1
            val endObjIdx = latin.indexOf("endobj", startPos).takeIf { it > startPos } ?: continue
            val objBody = latin.substring(startPos, endObjIdx)
            if (!pageRegex.containsMatchIn(objBody)) continue

            val sb = StringBuilder()
            val singleRef = Regex("""/Contents\s+(\d+)\s+\d+\s+R""").find(objBody)
            if (singleRef != null) {
                val refNum = singleRef.groupValues[1].toIntOrNull()
                val stream = refNum?.let { objStreams[it] }
                if (stream != null) extractTextOperators(stream, cMap, sb)
            } else {
                val arrMatch = Regex("""/Contents\s*\[([^\]]+)]""").find(objBody)
                if (arrMatch != null) {
                    for (ref in Regex("""(\d+)\s+\d+\s+R""").findAll(arrMatch.groupValues[1])) {
                        val refNum = ref.groupValues[1].toIntOrNull()
                        val stream = refNum?.let { objStreams[it] }
                        if (stream != null) {
                            extractTextOperators(stream, cMap, sb)
                            sb.append('\n')
                        }
                    }
                }
            }
            pageTextList.add(normalizeExtractedText(sb.toString()))
        }

        val targetCount = expectedPageCount.coerceAtLeast(pageTextList.size)

        // If page dictionary mapping succeeded and has text, pad/trim to expectedPageCount
        if (pageTextList.any { it.isNotBlank() }) {
            val result = MutableList(targetCount.coerceAtLeast(1)) { idx ->
                pageTextList.getOrElse(idx) { "" }
            }
            return@runCatching result
        }

        // Fallback: use sequential text streams mapped across expectedPageCount
        if (orderedTextStreams.isNotEmpty()) {
            val decodedPerStream = orderedTextStreams.map { st ->
                val sb = StringBuilder()
                extractTextOperators(st, cMap, sb)
                normalizeExtractedText(sb.toString())
            }.filter { it.isNotBlank() }

            if (expectedPageCount > 0 && decodedPerStream.size != expectedPageCount) {
                val result = MutableList(expectedPageCount) { "" }
                decodedPerStream.forEachIndexed { idx, txt ->
                    val bucket = ((idx.toFloat() / decodedPerStream.size.coerceAtLeast(1)) * expectedPageCount)
                        .toInt().coerceIn(0, expectedPageCount - 1)
                    result[bucket] = if (result[bucket].isBlank()) txt else "${result[bucket]}\n\n$txt"
                }
                return@runCatching result
            }
            return@runCatching decodedPerStream
        }

        // Final fallback: raw uncompressed text in file body
        val rawSb = StringBuilder()
        extractTextOperators(latin, cMap, rawSb)
        val rawText = normalizeExtractedText(rawSb.toString())
        if (rawText.isBlank()) {
            if (expectedPageCount > 0) List(expectedPageCount) { "" } else emptyList()
        } else if (expectedPageCount > 1) {
            val list = MutableList(expectedPageCount) { "" }
            list[0] = rawText
            list
        } else {
            listOf(rawText)
        }
    }.getOrElse { if (expectedPageCount > 0) List(expectedPageCount) { "" } else emptyList() }

    /**
     * Searches across extracted physical page texts and maps hits to virtual pages with snippets.
     */
    fun searchInPdfPages(
        pageTexts: List<String>,
        virtualPages: List<PdfVirtualPage>,
        query: String
    ): List<PdfSearchMatch> {
        val q = query.trim()
        if (q.length < 2 || pageTexts.isEmpty()) return emptyList()
        val matches = mutableListOf<PdfSearchMatch>()

        pageTexts.forEachIndexed { physIdx, text ->
            if (text.isBlank()) return@forEachIndexed
            var count = 0
            var firstHit = -1
            var cursor = 0
            while (true) {
                val idx = text.indexOf(q, startIndex = cursor, ignoreCase = true)
                if (idx < 0) break
                if (firstHit < 0) firstHit = idx
                count++
                cursor = idx + q.length
            }
            if (count > 0 && firstHit >= 0) {
                val start = (firstHit - 42).coerceAtLeast(0)
                val end = (firstHit + q.length + 78).coerceAtMost(text.length)
                val prefix = if (start > 0) "…" else ""
                val suffix = if (end < text.length) "…" else ""
                val snippet = (prefix + text.substring(start, end).replace('\n', ' ').trim() + suffix)

                val vPage = virtualPages.firstOrNull { it.physicalPageIndex == physIdx }
                matches.add(
                    PdfSearchMatch(
                        physicalPageIndex = physIdx,
                        virtualPageIndex = vPage?.virtualIndex ?: physIdx,
                        pageLabel = vPage?.label ?: "${physIdx + 1}",
                        snippet = snippet,
                        matchCountOnPage = count
                    )
                )
            }
        }
        return matches
    }

    /**
     * Offline PDF text extractor supporting both plain content streams, FlateDecode (zlib) compressed streams,
     * and /ToUnicode CMap tables. Powers native Mobile PDF Reflow mode and Offline AI analysis.
     */
    fun extractReflowTextParagraphs(pdfFile: File): List<String> = runCatching {
        val pages = extractPageTexts(pdfFile, expectedPageCount = 0)
        val combined = pages.filter { it.isNotBlank() }.joinToString("\n\n")
        if (combined.isBlank()) {
            emptyList()
        } else {
            combined.split(Regex("\\n\\s*\\n"))
                .map { it.replace("\n", " ").trim() }
                .filter { it.length >= 2 }
        }
    }.getOrDefault(emptyList())

    private fun normalizeExtractedText(raw: String): String = raw
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex(" ?\\n ?"), "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    private fun parseToUnicodeCMap(cmapStream: String, outMap: MutableMap<Int, String>) {
        // Parse beginbfchar ... endbfchar: <001A> <0410>
        val bfCharBlock = Regex("""beginbfchar\s*(.*?)\s*endbfchar""", RegexOption.DOT_MATCHES_ALL)
        val pairRegex = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""")
        for (block in bfCharBlock.findAll(cmapStream)) {
            for (m in pairRegex.findAll(block.groupValues[1])) {
                val code = m.groupValues[1].toIntOrNull(16) ?: continue
                val unicode = decodeUtf16Hex(m.groupValues[2])
                if (unicode.isNotEmpty()) outMap[code] = unicode
            }
        }

        // Parse beginbfrange ... endbfrange: <0010> <0020> <0410> or <0010> <0012> [<0410> <0411> <0412>]
        val bfRangeBlock = Regex("""beginbfrange\s*(.*?)\s*endbfrange""", RegexOption.DOT_MATCHES_ALL)
        val rangeSimple = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""")
        val rangeArray = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*\[([^\]]+)]""")
        for (block in bfRangeBlock.findAll(cmapStream)) {
            val body = block.groupValues[1]
            for (m in rangeSimple.findAll(body)) {
                val start = m.groupValues[1].toIntOrNull(16) ?: continue
                val end = m.groupValues[2].toIntOrNull(16) ?: continue
                var dest = m.groupValues[3].toIntOrNull(16) ?: continue
                val span = (end - start).coerceAtMost(512)
                for (c in start..(start + span)) {
                    outMap[c] = String(Character.toChars(dest))
                    dest++
                }
            }
            for (m in rangeArray.findAll(body)) {
                val start = m.groupValues[1].toIntOrNull(16) ?: continue
                val hexItems = Regex("""<([0-9A-Fa-f]+)>""").findAll(m.groupValues[3]).toList()
                hexItems.forEachIndexed { idx, item ->
                    val unicode = decodeUtf16Hex(item.groupValues[1])
                    if (unicode.isNotEmpty()) outMap[start + idx] = unicode
                }
            }
        }
    }

    private fun decodeUtf16Hex(hex: String): String {
        val clean = if (hex.length % 2 == 1) "${hex}0" else hex
        if (clean.length <= 4) {
            val cp = clean.toIntOrNull(16) ?: return ""
            return if (cp > 0) cp.toChar().toString() else ""
        }
        val sb = StringBuilder()
        var i = 0
        while (i + 3 < clean.length) {
            val unit = clean.substring(i, i + 4).toIntOrNull(16) ?: 0
            if (unit > 0) sb.append(unit.toChar())
            i += 4
        }
        return sb.toString()
    }

    private fun decodePdfHexString(hexRaw: String, cMap: Map<Int, String>): String {
        val hex = hexRaw.replace(Regex("\\s+"), "")
        if (hex.isEmpty()) return ""
        val padded = if (hex.length % 2 == 1) "${hex}0" else hex
        val sb = StringBuilder()

        // Try 2-byte CID/UTF-16BE decoding first when CMap is present or length is multiple of 4
        if (padded.length % 4 == 0 && (cMap.isNotEmpty() || padded.startsWith("04") || padded.startsWith("00"))) {
            var mappedAny = false
            val twoByteSb = StringBuilder()
            var i = 0
            while (i + 3 < padded.length) {
                val code = padded.substring(i, i + 4).toIntOrNull(16) ?: 0
                val mapped = cMap[code]
                if (mapped != null) {
                    twoByteSb.append(mapped)
                    mappedAny = true
                } else if (code in 32..0x04FF || code == 9 || code == 10) {
                    twoByteSb.append(code.toChar())
                    if (code in 0x0400..0x04FF || code in 32..126) mappedAny = true
                }
                i += 4
            }
            if (mappedAny && twoByteSb.isNotBlank()) return twoByteSb.toString()
        }

        // Single-byte hex string fallback (with CMap or Windows-1251/Latin-1)
        var i = 0
        while (i + 1 < padded.length) {
            val code = padded.substring(i, i + 2).toIntOrNull(16) ?: 0
            val mapped = cMap[code]
            if (mapped != null) {
                sb.append(mapped)
            } else if (code >= 32) {
                sb.append(code.toChar())
            }
            i += 2
        }
        return sb.toString()
    }

    private fun extractTextOperators(stream: String, cMap: Map<Int, String>, out: StringBuilder) {
        // Unified regex walking text operators in appearance order:
        // 1) (literal) Tj / ' / "
        // 2) <hex> Tj / ' / "
        // 3) [ ... ] TJ
        // 4) T* / Td / TD line breaks
        val tokenRegex = Regex(
            """\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*(?:Tj|'|")|<([0-9A-Fa-f\s]+)>\s*(?:Tj|'|")|\[([^\]]{1,4000})\]\s*TJ|\b(T\*|Td|TD)\b"""
        )
        val innerArrayToken = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)|<([0-9A-Fa-f\s]+)>|(-?\d+(?:\.\d+)?)""")

        for (m in tokenRegex.findAll(stream)) {
            when {
                m.groupValues[1].isNotEmpty() -> {
                    val decoded = decodePdfLiteral(m.groupValues[1], cMap)
                    if (decoded.isNotEmpty()) out.append(decoded)
                }
                m.groupValues[2].isNotEmpty() -> {
                    val decoded = decodePdfHexString(m.groupValues[2], cMap)
                    if (decoded.isNotEmpty()) out.append(decoded)
                }
                m.groupValues[3].isNotEmpty() -> {
                    val arrBody = m.groupValues[3]
                    var appended = false
                    for (t in innerArrayToken.findAll(arrBody)) {
                        when {
                            t.groupValues[1].isNotEmpty() -> {
                                val d = decodePdfLiteral(t.groupValues[1], cMap)
                                if (d.isNotEmpty()) {
                                    out.append(d)
                                    appended = true
                                }
                            }
                            t.groupValues[2].isNotEmpty() -> {
                                val d = decodePdfHexString(t.groupValues[2], cMap)
                                if (d.isNotEmpty()) {
                                    out.append(d)
                                    appended = true
                                }
                            }
                            t.groupValues[3].isNotEmpty() -> {
                                val kern = t.groupValues[3].toFloatOrNull() ?: 0f
                                if (kern <= -140f && appended && !out.endsWith(' ')) {
                                    out.append(' ')
                                }
                            }
                        }
                    }
                    if (appended && !out.endsWith(' ') && !out.endsWith('\n')) out.append(' ')
                }
                m.groupValues[4].isNotEmpty() -> {
                    if (out.isNotEmpty() && !out.endsWith('\n')) out.append('\n')
                }
            }
        }
        if (out.isNotEmpty() && !out.endsWith('\n')) {
            out.append('\n')
        }
    }

    private fun decodePdfLiteral(raw: String, cMap: Map<Int, String> = emptyMap()): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append(' '); i += 2 }
                    't' -> { sb.append(' '); i += 2 }
                    '(', ')', '\\' -> { sb.append(next); i += 2 }
                    in '0'..'7' -> {
                        val oct = raw.substring(i + 1, min(i + 4, raw.length)).takeWhile { it in '0'..'7' }
                        val code = oct.toIntOrNull(8)
                        if (code != null) {
                            val mapped = cMap[code]
                            if (mapped != null) sb.append(mapped)
                            else if (code >= 32) sb.append(code.toChar())
                        }
                        i += 1 + oct.length
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                val mapped = if (ch.code >= 128) cMap[ch.code] else null
                if (mapped != null) {
                    sb.append(mapped)
                } else if (ch.code >= 32 || ch == '\n') {
                    sb.append(ch)
                }
                i++
            }
        }
        return sb.toString()
    }

    private fun isInkPixel(pixel: Int): Boolean {
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        // Anything noticeably darker than warm/white paper background counts as content ink
        val lum = (r * 299 + g * 587 + b * 114) / 1000
        return lum < 236
    }

    private fun hasInkInRect(
        pixels: IntArray,
        w: Int,
        h: Int,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): Boolean {
        val x0 = (w * leftFrac).toInt().coerceIn(0, w - 1)
        val x1 = (w * rightFrac).toInt().coerceIn(x0 + 1, w)
        val y0 = (h * topFrac).toInt().coerceIn(0, h - 1)
        val y1 = (h * bottomFrac).toInt().coerceIn(y0 + 1, h)
        var inkCount = 0
        val total = ((x1 - x0) * (y1 - y0)).coerceAtLeast(1)
        for (y in y0 until y1 step 2) {
            for (x in x0 until x1 step 2) {
                if (isInkPixel(pixels[y * w + x])) inkCount++
            }
        }
        return (inkCount * 4f / total) > 0.008f
    }
}
