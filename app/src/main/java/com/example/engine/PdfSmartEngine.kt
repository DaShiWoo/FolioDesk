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
    val detectedSpreadHint: Boolean = false
)

data class PdfPageLayoutAnalysis(
    val isMultiPageSpread: Boolean,
    val isFourUpGrid: Boolean,
    val splitCenterXFrac: Float,
    val splitCenterYFrac: Float
)

/**
 * Smart Adaptive Mobile PDF Engine:
 * - Automatically detects 2-page-on-1 horizontal spreads & 2x2 4-page-on-1 grids using aspect ratio + whitespace gutter analysis.
 * - Splits wide/multi-page PDF sheets into crisp full-screen phone virtual pages (LTR, RTL, or 4-up).
 * - Automatically scans luminance boundaries to trim dead white PDF margins for maximum legibility.
 * - Extracts offline reflowable text from both uncompressed and FlateDecode (zlib) PDF streams.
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
            val effectiveMode = if (mode == PdfLayoutMode.AUTO) {
                val (w, h) = renderer.openPage(p).use { it.width to it.height }
                val aspect = w.toFloat() / h.coerceAtLeast(1).toFloat()
                if (aspect >= 1.15f) {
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

            when (effectiveMode) {
                PdfLayoutMode.SPLIT_2UP_LTR -> {
                    val splitX = if (p < 12) analyzePhysicalPage(renderer, p).splitCenterXFrac else 0.5f
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 0,
                            totalSubPages = 2,
                            region = RectF(0f, 0f, splitX, 1f),
                            label = "${p + 1}A",
                            detectedSpreadHint = true
                        )
                    )
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 1,
                            totalSubPages = 2,
                            region = RectF(splitX, 0f, 1f, 1f),
                            label = "${p + 1}B",
                            detectedSpreadHint = true
                        )
                    )
                }
                PdfLayoutMode.SPLIT_2UP_RTL -> {
                    val splitX = if (p < 12) analyzePhysicalPage(renderer, p).splitCenterXFrac else 0.5f
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 0,
                            totalSubPages = 2,
                            region = RectF(splitX, 0f, 1f, 1f),
                            label = "${p + 1}R",
                            detectedSpreadHint = true
                        )
                    )
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 1,
                            totalSubPages = 2,
                            region = RectF(0f, 0f, splitX, 1f),
                            label = "${p + 1}L",
                            detectedSpreadHint = true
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
                                detectedSpreadHint = true
                            )
                        )
                    }
                }
                else -> {
                    result.add(
                        PdfVirtualPage(
                            virtualIndex = vIdx++,
                            physicalPageIndex = p,
                            subPageIndex = 0,
                            totalSubPages = 1,
                            region = RectF(0f, 0f, 1f, 1f),
                            label = "${p + 1}",
                            detectedSpreadHint = false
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
     * Offline PDF text extractor supporting both plain content streams and FlateDecode (zlib) compressed streams.
     * Powers native Mobile PDF Reflow mode and Offline AI analysis without needing internet.
     */
    fun extractReflowTextParagraphs(pdfFile: File): List<String> = runCatching {
        if (!pdfFile.exists() || pdfFile.length() > 25_000_000L) return@runCatching emptyList()
        val bytes = pdfFile.readBytes()
        val latin = String(bytes, Charsets.ISO_8859_1)
        val collected = StringBuilder()

        // 1. Scan raw uncompressed Tj / TJ operators
        extractTextOperators(latin, collected)

        // 2. Inflate FlateDecode streams (standard in most real PDF e-books!)
        val streamStartRegex = Regex("""stream\r?\n""")
        var searchFrom = 0
        var streamsProcessed = 0
        while (streamsProcessed < 180) {
            val match = streamStartRegex.find(latin, searchFrom) ?: break
            val dataStart = match.range.last + 1
            val endIdx = latin.indexOf("endstream", dataStart)
            if (endIdx <= dataStart) break
            searchFrom = endIdx + 9
            streamsProcessed++

            val headerWindow = latin.substring((match.range.first - 240).coerceAtLeast(0), match.range.first)
            if ("FlateDecode" !in headerWindow) continue
            if ("/Image" in headerWindow || "/Subtype /Image" in headerWindow) continue

            val sliceLen = (endIdx - dataStart).coerceAtMost(600_000)
            if (sliceLen <= 8) continue
            runCatching {
                val slice = bytes.copyOfRange(dataStart, dataStart + sliceLen)
                val inflated = InflaterInputStream(ByteArrayInputStream(slice)).use { it.readBytes() }
                val streamText = String(inflated, Charsets.ISO_8859_1)
                if ("BT" in streamText && ("Tj" in streamText || "TJ" in streamText)) {
                    extractTextOperators(streamText, collected)
                    collected.append("\n\n")
                }
            }
        }

        val cleaned = collected.toString()
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" ?\\n ?"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        if (cleaned.isBlank()) {
            emptyList()
        } else {
            cleaned.split(Regex("\\n\\s*\\n"))
                .map { it.replace("\n", " ").trim() }
                .filter { it.length >= 2 }
        }
    }.getOrDefault(emptyList())

    private fun extractTextOperators(stream: String, out: StringBuilder) {
        // Match literal string Tj: (Hello world) Tj
        val tjRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*Tj""")
        for (m in tjRegex.findAll(stream)) {
            val decoded = decodePdfLiteral(m.groupValues[1])
            if (decoded.isNotBlank()) {
                out.append(decoded).append(' ')
            }
        }
        // Match array TJ: [(Hel) -10 (lo)] TJ
        val tjArrayRegex = Regex("""\[([^\]]{1,2000})\]\s*TJ""")
        val innerStrRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)""")
        for (m in tjArrayRegex.findAll(stream)) {
            val arrBody = m.groupValues[1]
            var appended = false
            for (s in innerStrRegex.findAll(arrBody)) {
                val decoded = decodePdfLiteral(s.groupValues[1])
                if (decoded.isNotEmpty()) {
                    out.append(decoded)
                    appended = true
                }
            }
            if (appended) out.append(' ')
        }
        if (out.isNotEmpty() && !out.endsWith('\n')) {
            out.append('\n')
        }
    }

    private fun decodePdfLiteral(raw: String): String {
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
                        if (code != null && code >= 32) sb.append(code.toChar())
                        i += 1 + oct.length
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                if (ch.code >= 32 || ch == '\n') sb.append(ch)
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
