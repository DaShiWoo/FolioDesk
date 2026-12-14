package com.example.engine

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.util.zip.ZipInputStream
import kotlin.math.min

/**
 * Pure-Kotlin Offline Engine for Legacy Office (.doc, .xls, .ppt) & Extended E-Book/Comic Formats (.mobi, .azw, .djvu, .cbz).
 * Implements:
 * - MS-CFB / OLE2 Compound Binary File parser (FAT + MiniFAT + Directory streams)
 * - Legacy Word 97-2003 (.doc) FIB + Piece Table / text extractor
 * - Legacy Excel 97-2003 (.xls) BIFF8 parser (BOUNDSHEET, SST, LABELSST, NUMBER, RK, MULRK, LABEL, BOOLERR)
 * - Legacy PowerPoint 97-2003 (.ppt) record parser (TextCharsAtom, TextBytesAtom, SlidePersist)
 * - Mobipocket / Kindle (.mobi / .prc / .azw) PalmDB + PalmDOC LZ77 decompressor + HTML book parser
 * - DjVu (.djvu) IFF85 AT&TFORM / DJVM / DJVU chunk & text layer parser
 * - CBZ (.cbz) Comic Book ZIP image archive extractor
 */
object LegacyAndArchiveFormatEngine {

    private val OLE2_MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
    )

    private val CP1251: Charset = runCatching { Charset.forName("windows-1251") }.getOrDefault(Charsets.ISO_8859_1)

    fun isOle2Binary(file: File): Boolean {
        if (!file.exists() || file.length() < 512) return false
        return runCatching {
            file.inputStream().use { ins ->
                val head = ByteArray(8)
                ins.read(head) == 8 && head.contentEquals(OLE2_MAGIC)
            }
        }.getOrDefault(false)
    }

    fun detectOle2Format(file: File): com.example.domain.DocumentFormat? {
        if (!isOle2Binary(file)) return null
        ApachePoiLegacyEngine.detectOle2StreamFormat(file)?.let { return it }
        return runCatching {
            val ole = Ole2Container(file.readBytes())
            when {
                ole.getStream("Workbook") != null || ole.getStream("Book") != null -> com.example.domain.DocumentFormat.XLS
                ole.getStream("PowerPoint Document") != null -> com.example.domain.DocumentFormat.PPT
                ole.getStream("WordDocument") != null -> com.example.domain.DocumentFormat.DOC
                else -> null
            }
        }.getOrNull()
    }

    // =========================================================================
    // 1. OLE2 COMPOUND BINARY FILE (MS-CFB) READER
    // =========================================================================

    private class Ole2Container(private val data: ByteArray) {
        private val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        private val sectorShift = bb.getShort(30).toInt().coerceIn(9, 12)
        private val sectorSize = 1 shl sectorShift
        private val miniSectorShift = bb.getShort(32).toInt().coerceIn(4, 8)
        private val miniSectorSize = 1 shl miniSectorShift
        private val firstDirSector = bb.getInt(48)
        private val miniStreamCutoff = bb.getInt(56).coerceAtLeast(4096)
        private val firstMiniFatSector = bb.getInt(60)
        private val firstDifatSector = bb.getInt(68)
        private val numDifatSectors = bb.getInt(72)

        private val fat: IntArray
        private val miniFat: IntArray
        private val entries = LinkedHashMap<String, DirEntry>()
        private var rootMiniStream: ByteArray = ByteArray(0)

        data class DirEntry(val name: String, val type: Int, val startSector: Int, val size: Int)

        init {
            // 1. Build FAT sector list from header DIFAT (109 entries at offset 76) + chained DIFAT sectors
            val fatSectors = mutableListOf<Int>()
            for (i in 0 until 109) {
                val sec = bb.getInt(76 + i * 4)
                if (sec >= 0) fatSectors.add(sec)
            }
            var difatSec = firstDifatSector
            var difatGuard = 0
            while (difatSec >= 0 && difatGuard < numDifatSectors.coerceAtMost(256)) {
                val off = sectorOffset(difatSec)
                if (off + sectorSize > data.size) break
                val entriesPerSec = (sectorSize / 4) - 1
                for (i in 0 until entriesPerSec) {
                    val s = bb.getInt(off + i * 4)
                    if (s >= 0) fatSectors.add(s)
                }
                difatSec = bb.getInt(off + entriesPerSec * 4)
                difatGuard++
            }

            val fatList = mutableListOf<Int>()
            for (fs in fatSectors) {
                val off = sectorOffset(fs)
                if (off < 0 || off + sectorSize > data.size) continue
                for (i in 0 until sectorSize / 4) {
                    fatList.add(bb.getInt(off + i * 4))
                }
            }
            fat = fatList.toIntArray()

            // 2. Build MiniFAT
            val miniFatBytes = readChain(firstMiniFatSector, Int.MAX_VALUE)
            val mfBb = ByteBuffer.wrap(miniFatBytes).order(ByteOrder.LITTLE_ENDIAN)
            miniFat = IntArray(miniFatBytes.size / 4) { idx -> mfBb.getInt(idx * 4) }

            // 3. Parse Directory Entries (128 bytes each)
            val dirBytes = readChain(firstDirSector, Int.MAX_VALUE)
            val dirBb = ByteBuffer.wrap(dirBytes).order(ByteOrder.LITTLE_ENDIAN)
            val count = dirBytes.size / 128
            for (i in 0 until count) {
                val base = i * 128
                val nameLen = dirBb.getShort(base + 64).toInt().coerceIn(0, 64)
                val objType = dirBytes[base + 66].toInt() and 0xFF
                if (objType == 0 || nameLen < 2) continue
                val sb = StringBuilder()
                for (c in 0 until (nameLen - 2) / 2) {
                    sb.append(dirBb.getChar(base + c * 2))
                }
                val name = sb.toString()
                val startSec = dirBb.getInt(base + 116)
                val streamSize = dirBb.getInt(base + 120).coerceAtLeast(0)
                val entry = DirEntry(name, objType, startSec, streamSize)
                if (objType == 5) { // Root Entry holds the MiniStream
                    rootMiniStream = readChain(startSec, streamSize)
                }
                entries[name] = entry
            }
        }

        fun getStream(name: String): ByteArray? {
            val entry = entries[name] ?: entries.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
                ?: return null
            if (entry.size <= 0 || entry.startSector < 0) return ByteArray(0)
            return if (entry.size < miniStreamCutoff && rootMiniStream.isNotEmpty() && entry.type != 5) {
                readMiniChain(entry.startSector, entry.size)
            } else {
                readChain(entry.startSector, entry.size)
            }
        }

        private fun sectorOffset(sector: Int): Int = (sector + 1) * sectorSize

        private fun readChain(startSector: Int, maxBytes: Int): ByteArray {
            if (startSector < 0) return ByteArray(0)
            val out = ByteArrayOutputStream()
            var sec = startSector
            val visited = HashSet<Int>()
            while (sec >= 0 && sec < fat.size && visited.add(sec) && out.size() < maxBytes) {
                val off = sectorOffset(sec)
                if (off < 0 || off >= data.size) break
                val len = min(sectorSize, min(data.size - off, maxBytes - out.size()))
                if (len <= 0) break
                out.write(data, off, len)
                sec = fat[sec]
            }
            return out.toByteArray()
        }

        private fun readMiniChain(startSector: Int, maxBytes: Int): ByteArray {
            if (startSector < 0) return ByteArray(0)
            val out = ByteArrayOutputStream()
            var sec = startSector
            val visited = HashSet<Int>()
            while (sec >= 0 && sec < miniFat.size && visited.add(sec) && out.size() < maxBytes) {
                val off = sec * miniSectorSize
                if (off < 0 || off >= rootMiniStream.size) break
                val len = min(miniSectorSize, min(rootMiniStream.size - off, maxBytes - out.size()))
                if (len <= 0) break
                out.write(rootMiniStream, off, len)
                sec = miniFat[sec]
            }
            return out.toByteArray()
        }
    }

    // =========================================================================
    // 2. LEGACY WORD (.doc) PARSER
    // =========================================================================

    fun readLegacyDoc(file: File, mediaOutputDir: File? = null): List<RichBlock> {
        if (!file.exists()) return listOf(RichBlock(text = ""))
        if (OfficeDocumentEngine.isZipArchive(file)) {
            return OfficeDocumentEngine.readDocxFile(file, mediaOutputDir)
        }
        val bytes = runCatching { file.readBytes() }.getOrElse { return listOf(RichBlock(text = "")) }
        val headText = OfficeDocumentEngine.decodeTextBytes(bytes.copyOfRange(0, min(bytes.size, 2048)))
        val headSample = headText.trimStart().lowercase()
        if (headSample.startsWith("{\\rtf")) {
            return OfficeDocumentEngine.readRtf(OfficeDocumentEngine.decodeTextBytes(bytes))
        }
        if ("<w:worddocument" in headSample || "progid=\"word.document\"" in headSample) {
            val full = OfficeDocumentEngine.decodeTextBytes(bytes)
            val paras = OfficeDocumentEngine.extractXmlParagraphRuns(full)
                .ifEmpty { OfficeDocumentEngine.extractXmlTextRegexFallback(full) }
            if (paras.isNotEmpty()) return paras.map { RichBlock(text = it) }
        }
        if ("<html" in headSample || "<!doctype html" in headSample || "<body" in headSample ||
            "mime-version:" in headSample || "content-type: text/html" in headSample
        ) {
            val decoded = OfficeDocumentEngine.decodeTextBytes(bytes)
            return OfficeDocumentEngine.parseHtmlToRichBlocks(decodeQuotedPrintableIfMhtml(decoded))
        }

        val isBinaryOle2 = isOle2Binary(file)
        if (!isBinaryOle2 && bytes.take(min(bytes.size, 1024)).none { it == 0.toByte() }) {
            val decoded = OfficeDocumentEngine.decodeTextBytes(bytes)
            val textLines = decoded.replace("\r\n", "\n").replace('\r', '\n')
                .split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }
            if (textLines.isNotEmpty()) return textLines.map { RichBlock(text = it) }
        }

        // Primary industrial parser: Apache POI HWPFDocument / HWPFOldDocument (tables, styles, images, fields)
        ApachePoiLegacyEngine.readDocBlocks(file, mediaOutputDir)?.let { poiBlocks ->
            if (poiBlocks.any { it.text.isNotBlank() || it.kind == BlockKind.IMAGE || it.kind == BlockKind.TABLE }) {
                return poiBlocks
            }
        }

        val extractedText = runCatching {
            val ole = Ole2Container(bytes)
            val wordDoc = ole.getStream("WordDocument") ?: return@runCatching ""
            if (wordDoc.size < 64) return@runCatching ""
            val wbb = ByteBuffer.wrap(wordDoc).order(ByteOrder.LITTLE_ENDIAN)
            val flags = wbb.getShort(10).toInt() and 0xFFFF
            val use1Table = (flags and 0x0200) != 0
            val tableStream = ole.getStream(if (use1Table) "1Table" else "0Table")
                ?: ole.getStream(if (use1Table) "0Table" else "1Table")

            // Try official FIB Piece Table (fcClx at 0x01A2, lcbClx at 0x01A6)
            val pieceText = if (tableStream != null && wordDoc.size > 0x01AA) {
                val fcClx = wbb.getInt(0x01A2)
                val lcbClx = wbb.getInt(0x01A6)
                extractDocPieceTable(wordDoc, tableStream, fcClx, lcbClx)
            } else ""

            val cleanedPiece = ApachePoiLegacyEngine.cleanWordText(pieceText)
            if (cleanedPiece.count { it.isLetterOrDigit() } >= 8) {
                cleanedPiece
            } else {
                // Word 6.0 / 95 contiguous fcMin..fcMac range fallback
                val fcMin = if (wordDoc.size >= 32) wbb.getInt(0x0018) else 0
                val fcMac = if (wordDoc.size >= 32) wbb.getInt(0x001C) else 0
                val oldRangeText = if (fcMin in 256 until fcMac && fcMac <= wordDoc.size) {
                    String(wordDoc, fcMin, fcMac - fcMin, CP1251)
                } else ""
                val cleanedOld = ApachePoiLegacyEngine.cleanWordText(oldRangeText)
                if (cleanedOld.count { it.isLetterOrDigit() } >= 8) cleanedOld
                else extractReadableRunsFromBinary(wordDoc)
            }
        }.getOrElse {
            extractReadableRunsFromBinary(bytes)
        }

        val cleaned = ApachePoiLegacyEngine.cleanWordText(extractedText)
        val paragraphs = cleaned.split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return listOf(RichBlock(text = ""))

        return paragraphs.mapIndexed { idx, p ->
            RichBlock(
                kind = if (idx == 0 && p.length < 90) BlockKind.H1 else BlockKind.PARAGRAPH,
                text = p
            )
        }
    }

    private fun decodeQuotedPrintableIfMhtml(raw: String): String {
        if (!raw.contains("Content-Transfer-Encoding: quoted-printable", ignoreCase = true)) return raw
        val cleaned = raw.replace("=\r\n", "").replace("=\n", "")
        val out = ByteArrayOutputStream(cleaned.length)
        var i = 0
        while (i < cleaned.length) {
            val ch = cleaned[i]
            if (ch == '=' && i + 2 < cleaned.length) {
                val hex = cleaned.substring(i + 1, i + 3)
                val b = hex.toIntOrNull(16)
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

    private fun extractDocPieceTable(wordDoc: ByteArray, tableStream: ByteArray, fcClx: Int, lcbClx: Int): String {
        if (fcClx < 0 || lcbClx <= 8 || fcClx + lcbClx > tableStream.size) return ""
        val tbb = ByteBuffer.wrap(tableStream).order(ByteOrder.LITTLE_ENDIAN)
        var pos = fcClx
        val end = fcClx + lcbClx
        // Skip Prc (0x01) records until Pcdt (0x02)
        while (pos < end) {
            val clxt = tableStream[pos].toInt() and 0xFF
            if (clxt == 0x01) {
                if (pos + 3 > end) return ""
                val cbGrpprl = tbb.getShort(pos + 1).toInt() and 0xFFFF
                pos += 3 + cbGrpprl
            } else if (clxt == 0x02) {
                if (pos + 5 > end) return ""
                val plcLen = tbb.getInt(pos + 1)
                val plcStart = pos + 5
                if (plcLen < 12 || plcStart + plcLen > tableStream.size) return ""
                // n pieces: (n + 1) * 4 + n * 8 = plcLen => n = (plcLen - 4) / 12
                val n = (plcLen - 4) / 12
                if (n <= 0 || n > 50_000) return ""
                val sb = StringBuilder()
                for (i in 0 until n) {
                    val cpStart = tbb.getInt(plcStart + i * 4)
                    val cpEnd = tbb.getInt(plcStart + (i + 1) * 4)
                    val charCount = (cpEnd - cpStart).coerceIn(0, 200_000)
                    if (charCount == 0) continue
                    val pcdOffset = plcStart + (n + 1) * 4 + i * 8
                    val fcVal = tbb.getInt(pcdOffset + 2)
                    val isCompressed = (fcVal and 0x40000000) != 0
                    val fc = if (isCompressed) (fcVal and 0x3FFFFFFF) / 2 else (fcVal and 0x3FFFFFFF)
                    if (isCompressed) {
                        val byteEnd = min(wordDoc.size, fc + charCount)
                        if (fc in 0 until byteEnd) {
                            sb.append(String(wordDoc, fc, byteEnd - fc, CP1251))
                        }
                    } else {
                        val byteEnd = min(wordDoc.size, fc + charCount * 2)
                        if (fc in 0 until byteEnd) {
                            sb.append(String(wordDoc, fc, byteEnd - fc, Charsets.UTF_16LE))
                        }
                    }
                }
                return sb.toString()
            } else {
                break
            }
        }
        return ""
    }

    // =========================================================================
    // 3. LEGACY EXCEL (.xls) BIFF8 PARSER
    // =========================================================================

    fun readLegacyXls(file: File): WorkbookData {
        if (!file.exists()) return WorkbookData(listOf(SheetData("Sheet1", List(6) { List(4) { "" } })))
        if (OfficeDocumentEngine.isZipArchive(file)) {
            return file.inputStream().use { OfficeDocumentEngine.readXlsx(it) }
        }
        val bytes = runCatching { file.readBytes() }.getOrElse {
            return WorkbookData(listOf(SheetData("Sheet1", List(6) { List(4) { "" } })))
        }
        if (!isOle2Binary(file)) {
            val rawText = OfficeDocumentEngine.decodeTextBytes(bytes)
            parseHtmlOrXmlSpreadsheet(rawText)?.let { return it }
            return OfficeDocumentEngine.readCsv(rawText)
        }

        ApachePoiLegacyEngine.readXlsWorkbook(file)?.let { return it }

        return runCatching {
            val ole = Ole2Container(bytes)
            val wbStream = ole.getStream("Workbook") ?: ole.getStream("Book")
                ?: return@runCatching WorkbookData(listOf(SheetData("Sheet1", List(6) { List(4) { "" } })))
            parseBiff8Workbook(wbStream)
        }.getOrElse {
            WorkbookData(listOf(SheetData("Sheet1", List(6) { List(4) { "" } })))
        }
    }

    private fun parseBiff8Workbook(stream: ByteArray): WorkbookData {
        val bb = ByteBuffer.wrap(stream).order(ByteOrder.LITTLE_ENDIAN)
        val sheetNames = mutableListOf<String>()
        val sheetOffsets = mutableListOf<Int>()
        val sst = mutableListOf<String>()

        // Pass 1: Collect BOUNDSHEET & SST records from Workbook Globals
        var pos = 0
        while (pos + 4 <= stream.size) {
            val recId = bb.getShort(pos).toInt() and 0xFFFF
            val recLen = bb.getShort(pos + 2).toInt() and 0xFFFF
            val dataStart = pos + 4
            if (dataStart + recLen > stream.size) break

            when (recId) {
                0x0085 -> { // BOUNDSHEET
                    if (recLen >= 8) {
                        val bofOffset = bb.getInt(dataStart)
                        val nameLen = stream[dataStart + 6].toInt() and 0xFF
                        val flags = stream[dataStart + 7].toInt() and 0xFF
                        val isUnicode = (flags and 0x01) != 0
                        val name = if (isUnicode && dataStart + 8 + nameLen * 2 <= stream.size) {
                            String(stream, dataStart + 8, nameLen * 2, Charsets.UTF_16LE)
                        } else if (dataStart + 8 + nameLen <= stream.size) {
                            String(stream, dataStart + 8, nameLen, CP1251)
                        } else "Sheet${sheetNames.size + 1}"
                        sheetNames.add(name.ifBlank { "Sheet${sheetNames.size + 1}" })
                        sheetOffsets.add(bofOffset)
                    }
                }
                0x00FC -> { // SST (+ optional CONTINUE 0x003C records)
                    val chunks = mutableListOf<ByteArray>()
                    chunks.add(stream.copyOfRange(dataStart, dataStart + recLen))
                    var nextPos = dataStart + recLen
                    while (nextPos + 4 <= stream.size) {
                        val nId = bb.getShort(nextPos).toInt() and 0xFFFF
                        val nLen = bb.getShort(nextPos + 2).toInt() and 0xFFFF
                        if (nId == 0x003C && nextPos + 4 + nLen <= stream.size) {
                            chunks.add(stream.copyOfRange(nextPos + 4, nextPos + 4 + nLen))
                            nextPos += 4 + nLen
                        } else break
                    }
                    parseBiff8Sst(chunks, sst)
                    pos = nextPos
                    continue
                }
                0x000A -> { // EOF of Globals
                    if (sheetOffsets.isNotEmpty()) break
                }
            }
            pos = dataStart + recLen
        }

        if (sheetOffsets.isEmpty()) {
            sheetOffsets.add(0)
            sheetNames.add("Sheet1")
        }

        // Pass 2: Parse each Worksheet substream
        val sheets = sheetOffsets.mapIndexed { sIdx, startOff ->
            val grid = mutableMapOf<Int, MutableMap<Int, String>>()
            var maxRow = 5
            var maxCol = 3
            var p = startOff.coerceIn(0, stream.size)
            var seenBof = false
            while (p + 4 <= stream.size) {
                val recId = bb.getShort(p).toInt() and 0xFFFF
                val recLen = bb.getShort(p + 2).toInt() and 0xFFFF
                val d = p + 4
                if (d + recLen > stream.size) break

                when (recId) {
                    0x0809 -> seenBof = true // BOF
                    0x000A -> if (seenBof) break // EOF
                    0x00FD -> if (recLen >= 10) { // LABELSST
                        val row = bb.getShort(d).toInt() and 0xFFFF
                        val col = bb.getShort(d + 2).toInt() and 0xFFFF
                        val sstIdx = bb.getInt(d + 6)
                        val v = sst.getOrElse(sstIdx) { "" }
                        grid.getOrPut(row) { mutableMapOf() }[col] = v
                        if (row > maxRow) maxRow = row
                        if (col > maxCol) maxCol = col
                    }
                    0x0204 -> if (recLen >= 8) { // LABEL
                        val row = bb.getShort(d).toInt() and 0xFFFF
                        val col = bb.getShort(d + 2).toInt() and 0xFFFF
                        val strLen = bb.getShort(d + 6).toInt() and 0xFFFF
                        val v = if (d + 9 <= stream.size) {
                            val isUni = (stream[d + 8].toInt() and 1) != 0
                            if (isUni && d + 9 + strLen * 2 <= stream.size) String(stream, d + 9, strLen * 2, Charsets.UTF_16LE)
                            else if (d + 9 + strLen <= stream.size) String(stream, d + 9, strLen, CP1251)
                            else ""
                        } else ""
                        grid.getOrPut(row) { mutableMapOf() }[col] = v
                        if (row > maxRow) maxRow = row
                        if (col > maxCol) maxCol = col
                    }
                    0x0203 -> if (recLen >= 14) { // NUMBER
                        val row = bb.getShort(d).toInt() and 0xFFFF
                        val col = bb.getShort(d + 2).toInt() and 0xFFFF
                        val num = bb.getDouble(d + 6)
                        grid.getOrPut(row) { mutableMapOf() }[col] = formatBiffNumber(num)
                        if (row > maxRow) maxRow = row
                        if (col > maxCol) maxCol = col
                    }
                    0x027E -> if (recLen >= 10) { // RK
                        val row = bb.getShort(d).toInt() and 0xFFFF
                        val col = bb.getShort(d + 2).toInt() and 0xFFFF
                        val rk = bb.getInt(d + 6)
                        grid.getOrPut(row) { mutableMapOf() }[col] = formatBiffNumber(decodeRk(rk))
                        if (row > maxRow) maxRow = row
                        if (col > maxCol) maxCol = col
                    }
                    0x00BD -> if (recLen >= 10) { // MULRK
                        val row = bb.getShort(d).toInt() and 0xFFFF
                        val firstCol = bb.getShort(d + 2).toInt() and 0xFFFF
                        val rkCount = (recLen - 6) / 6
                        for (k in 0 until rkCount) {
                            val col = firstCol + k
                            val rk = bb.getInt(d + 4 + k * 6 + 2)
                            grid.getOrPut(row) { mutableMapOf() }[col] = formatBiffNumber(decodeRk(rk))
                            if (row > maxRow) maxRow = row
                            if (col > maxCol) maxCol = col
                        }
                    }
                    0x0006 -> if (recLen >= 14) { // FORMULA (cached IEEE double result)
                        val row = bb.getShort(d).toInt() and 0xFFFF
                        val col = bb.getShort(d + 2).toInt() and 0xFFFF
                        val byte6 = stream[d + 12].toInt() and 0xFF
                        val byte7 = stream[d + 13].toInt() and 0xFF
                        if (!(byte6 == 0xFF && byte7 == 0xFF)) {
                            val num = bb.getDouble(d + 6)
                            if (num.isFinite()) {
                                grid.getOrPut(row) { mutableMapOf() }[col] = formatBiffNumber(num)
                                if (row > maxRow) maxRow = row
                                if (col > maxCol) maxCol = col
                            }
                        }
                    }
                    0x0205 -> if (recLen >= 8) { // BOOLERR
                        val row = bb.getShort(d).toInt() and 0xFFFF
                        val col = bb.getShort(d + 2).toInt() and 0xFFFF
                        val isErr = stream[d + 7].toInt() != 0
                        val v = if (isErr) "#ERR" else if (stream[d + 6].toInt() != 0) "TRUE" else "FALSE"
                        grid.getOrPut(row) { mutableMapOf() }[col] = v
                        if (row > maxRow) maxRow = row
                        if (col > maxCol) maxCol = col
                    }
                }
                p = d + recLen
            }
            val cappedRows = maxRow.coerceAtMost(2000)
            val cappedCols = maxCol.coerceAtMost(50)
            val rows = (0..cappedRows).map { r ->
                (0..cappedCols).map { c -> grid[r]?.get(c).orEmpty() }
            }
            SheetData(sheetNames.getOrElse(sIdx) { "Sheet${sIdx + 1}" }, rows)
        }
        return WorkbookData(sheets.ifEmpty { listOf(SheetData("Sheet1", List(6) { List(4) { "" } })) })
    }

    private fun parseBiff8Sst(chunks: List<ByteArray>, out: MutableList<String>) {
        if (chunks.isEmpty() || chunks[0].size < 8) return
        val firstBb = ByteBuffer.wrap(chunks[0]).order(ByteOrder.LITTLE_ENDIAN)
        val uniqueCount = firstBb.getInt(4).coerceIn(0, 100_000)
        var chunkIdx = 0
        var offset = 8

        fun readByte(): Int? {
            while (chunkIdx < chunks.size && offset >= chunks[chunkIdx].size) {
                chunkIdx++; offset = 0
            }
            if (chunkIdx >= chunks.size) return null
            return chunks[chunkIdx][offset++].toInt() and 0xFF
        }

        fun readShort(): Int? {
            val b0 = readByte() ?: return null
            val b1 = readByte() ?: return null
            return b0 or (b1 shl 8)
        }

        fun readInt(): Int? {
            val s0 = readShort() ?: return null
            val s1 = readShort() ?: return null
            return s0 or (s1 shl 16)
        }

        fun skipBytes(n: Int) {
            var rem = n
            while (rem > 0 && chunkIdx < chunks.size) {
                val avail = chunks[chunkIdx].size - offset
                if (avail <= 0) { chunkIdx++; offset = 0; continue }
                val step = min(rem, avail)
                offset += step
                rem -= step
            }
        }

        for (i in 0 until uniqueCount) {
            val charCount = readShort() ?: break
            var flags = readByte() ?: break
            var isUnicode = (flags and 0x01) != 0
            val hasRich = (flags and 0x08) != 0
            val hasExt = (flags and 0x04) != 0
            val richRuns = if (hasRich) (readShort() ?: 0) else 0
            val extLen = if (hasExt) (readInt() ?: 0) else 0

            val sb = StringBuilder(charCount.coerceAtMost(1024))
            var charsRead = 0
            while (charsRead < charCount && chunkIdx < chunks.size) {
                if (offset >= chunks[chunkIdx].size) {
                    chunkIdx++
                    offset = 0
                    if (chunkIdx >= chunks.size) break
                    // First byte of CONTINUE record for a split string specifies encoding
                    flags = chunks[chunkIdx][offset++].toInt() and 0xFF
                    isUnicode = (flags and 0x01) != 0
                }
                if (isUnicode) {
                    if (offset + 2 > chunks[chunkIdx].size) { chunkIdx++; offset = 0; continue }
                    val lo = chunks[chunkIdx][offset++].toInt() and 0xFF
                    val hi = chunks[chunkIdx][offset++].toInt() and 0xFF
                    sb.append(((hi shl 8) or lo).toChar())
                } else {
                    val b = chunks[chunkIdx][offset++]
                    sb.append(String(byteArrayOf(b), CP1251))
                }
                charsRead++
            }
            if (richRuns > 0) skipBytes(richRuns * 4)
            if (extLen > 0) skipBytes(extLen)
            out.add(sb.toString())
        }
    }

    private fun decodeRk(rk: Int): Double {
        val isInt = (rk and 0x02) != 0
        val div100 = (rk and 0x01) != 0
        val raw = if (isInt) {
            (rk shr 2).toDouble()
        } else {
            val bits = ((rk and 0xFFFFFFFC.toInt()).toLong() and 0xFFFFFFFFL) shl 32
            java.lang.Double.longBitsToDouble(bits)
        }
        return if (div100) raw / 100.0 else raw
    }

    private fun formatBiffNumber(v: Double): String {
        if (!v.isFinite()) return ""
        return if (v == v.toLong().toDouble() && kotlin.math.abs(v) < 1e14) v.toLong().toString()
        else String.format(java.util.Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
    }

    private fun parseHtmlOrXmlSpreadsheet(raw: String): WorkbookData? {
        val sample = raw.trimStart().take(1200).lowercase()
        val isHtmlTable = ("<table" in raw.lowercase() && "<tr" in raw.lowercase()) || "<html" in sample
        val isXmlSheet = "<workbook" in sample && "<worksheet" in sample && "<row" in sample
        if (!isHtmlTable && !isXmlSheet) return null

        val rows = mutableListOf<List<String>>()
        if (isHtmlTable) {
            val trRegex = Regex("""<tr\b[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
            val tdRegex = Regex("""<t[dh]\b[^>]*>([\s\S]*?)</t[dh]>""", RegexOption.IGNORE_CASE)
            val tagRegex = Regex("""<[^>]+>""")
            trRegex.findAll(raw).take(2000).forEach { trMatch ->
                val cells = tdRegex.findAll(trMatch.groupValues[1]).take(64).map { tdMatch ->
                    decodeHtmlEntities(tagRegex.replace(tdMatch.groupValues[1], " ")).replace(Regex("\\s+"), " ").trim()
                }.toList()
                if (cells.isNotEmpty()) rows.add(cells)
            }
        } else {
            val rowRegex = Regex("""<(?:\w+:)?Row\b[^>]*>([\s\S]*?)</(?:\w+:)?Row>""", RegexOption.IGNORE_CASE)
            val cellRegex = Regex("""<(?:\w+:)?Cell\b[^>]*>([\s\S]*?)</(?:\w+:)?Cell>""", RegexOption.IGNORE_CASE)
            val dataRegex = Regex("""<(?:\w+:)?Data\b[^>]*>([\s\S]*?)</(?:\w+:)?Data>""", RegexOption.IGNORE_CASE)
            val tagRegex = Regex("""<[^>]+>""")
            rowRegex.findAll(raw).take(2000).forEach { rMatch ->
                val cells = cellRegex.findAll(rMatch.groupValues[1]).take(64).map { cMatch ->
                    val dataVal = dataRegex.find(cMatch.groupValues[1])?.groupValues?.get(1) ?: cMatch.groupValues[1]
                    decodeHtmlEntities(tagRegex.replace(dataVal, " ")).trim()
                }.toList()
                if (cells.isNotEmpty()) rows.add(cells)
            }
        }
        if (rows.isEmpty()) return null
        val maxCols = (rows.maxOfOrNull { it.size } ?: 4).coerceIn(4, 64)
        val normalized = rows.map { r -> r + List((maxCols - r.size).coerceAtLeast(0)) { "" } }
            .let { if (it.size < 6) it + List(6 - it.size) { List(maxCols) { "" } } else it }
        return WorkbookData(listOf(SheetData("Sheet1", normalized)))
    }

    private fun decodeHtmlEntities(s: String): String = s
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")

    // =========================================================================
    // 4. LEGACY POWERPOINT (.ppt) PARSER
    // =========================================================================

    fun readLegacyPpt(file: File, mediaOutputDir: File? = null): SlideDeckData {
        if (!file.exists()) return SlideDeckData(listOf(SlideItem(title = "Slide 1", body = "")))
        if (OfficeDocumentEngine.isZipArchive(file)) {
            return OfficeDocumentEngine.readPptxFile(file, mediaOutputDir)
        }
        ApachePoiPptEngine.readPptDeck(file, mediaOutputDir)?.let { return it }
        val bytes = runCatching { file.readBytes() }.getOrElse {
            return SlideDeckData(listOf(SlideItem(title = "Slide 1", body = "")))
        }
        return runCatching {
            val ole = Ole2Container(bytes)
            val pptStream = ole.getStream("PowerPoint Document")
                ?: return@runCatching SlideDeckData(listOf(SlideItem(title = file.nameWithoutExtension, body = "")))
            val bb = ByteBuffer.wrap(pptStream).order(ByteOrder.LITTLE_ENDIAN)

            val slidesTexts = mutableListOf<MutableList<String>>()
            var currentSlideTexts = mutableListOf<String>()

            fun walk(start: Int, end: Int) {
                var p = start
                while (p + 8 <= end) {
                    val verInst = bb.getShort(p).toInt() and 0xFFFF
                    val ver = verInst and 0x000F
                    val recType = bb.getShort(p + 2).toInt() and 0xFFFF
                    val recLen = bb.getInt(p + 4)
                    val bodyStart = p + 8
                    if (recLen < 0 || bodyStart + recLen > end) break

                    when {
                        recType == 0x03F3 || recType == 0x03EE -> { // SlidePersistAtom / SlideContainer
                            if (currentSlideTexts.isNotEmpty()) {
                                slidesTexts.add(currentSlideTexts)
                                currentSlideTexts = mutableListOf()
                            }
                            if (ver == 0x0F) walk(bodyStart, bodyStart + recLen)
                        }
                        recType == 0x0FA0 -> { // TextCharsAtom (UTF-16LE)
                            val txt = String(pptStream, bodyStart, recLen, Charsets.UTF_16LE)
                                .replace('\r', '\n').replace('\u000B', '\n').trim()
                            if (txt.isNotBlank()) currentSlideTexts.add(txt)
                        }
                        recType == 0x0FA8 -> { // TextBytesAtom (CP1251/WinAnsi)
                            val txt = String(pptStream, bodyStart, recLen, CP1251)
                                .replace('\r', '\n').replace('\u000B', '\n').trim()
                            if (txt.isNotBlank()) currentSlideTexts.add(txt)
                        }
                        ver == 0x0F -> {
                            walk(bodyStart, bodyStart + recLen)
                        }
                    }
                    p = bodyStart + recLen
                }
            }
            walk(0, pptStream.size)
            if (currentSlideTexts.isNotEmpty()) slidesTexts.add(currentSlideTexts)

            val extractedPics = if (mediaOutputDir != null) {
                extractPptPictures(ole.getStream("Pictures"), mediaOutputDir)
            } else emptyList()

            val items = slidesTexts.mapIndexed { idx, chunks ->
                val img = extractedPics.getOrNull(idx).orEmpty()
                SlideItem(
                    title = chunks.firstOrNull()?.lineSequence()?.firstOrNull()?.take(120) ?: "Slide ${idx + 1}",
                    body = chunks.drop(1).joinToString("\n\n"),
                    imagePath = img,
                    extraImagePaths = if (img.isNotBlank()) listOf(img) else emptyList()
                )
            }
            SlideDeckData(items.ifEmpty {
                val fallbackRuns = extractReadableRunsFromBinary(pptStream)
                if (fallbackRuns.isNotBlank()) listOf(SlideItem(title = file.nameWithoutExtension, body = fallbackRuns))
                else listOf(SlideItem(title = file.nameWithoutExtension, body = ""))
            })
        }.getOrElse {
            SlideDeckData(listOf(SlideItem(title = file.nameWithoutExtension, body = "")))
        }
    }

    private fun extractPptPictures(stream: ByteArray?, outputDir: File): List<String> {
        if (stream == null || stream.size < 25) return emptyList()
        outputDir.mkdirs()
        val paths = mutableListOf<String>()
        val bb = ByteBuffer.wrap(stream).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        var idx = 0
        while (pos + 8 <= stream.size && idx < 40) {
            val verInst = bb.getShort(pos).toInt() and 0xFFFF
            val inst = verInst shr 4
            val recType = bb.getShort(pos + 2).toInt() and 0xFFFF
            val recLen = bb.getInt(pos + 4)
            val bodyStart = pos + 8
            if (recLen <= 0 || bodyStart + recLen > stream.size) break

            val ext = when (recType) {
                0xF01D -> "jpg"
                0xF01E -> "png"
                0xF01F -> "bmp"
                else -> null
            }
            if (ext != null) {
                // Header before raw image bytes: 16-byte UID + (16 extra bytes if secondary UID bit set) + 1 byte tag
                val hasTwoUids = (inst == 0x46B || inst == 0x6E1 || inst == 0x6E3 || inst == 0x7A9)
                val skip = (if (hasTwoUids) 33 else 17)
                if (skip < recLen) {
                    val imgBytes = stream.copyOfRange(bodyStart + skip, bodyStart + recLen)
                    val out = File(outputDir, "ppt_pic_${idx++}_${imgBytes.size}.$ext")
                    runCatching {
                        if (!out.exists()) out.writeBytes(imgBytes)
                        paths.add(out.absolutePath)
                    }
                }
            }
            pos = bodyStart + recLen
        }
        return paths
    }

    // =========================================================================
    // 5. MOBIPOCKET / KINDLE (.mobi / .prc / .azw) PARSER
    // =========================================================================

    fun parseMobi(file: File, fallbackTitle: String): BookContent {
        val cleanTitle = fallbackTitle.substringBeforeLast('.')
        return runCatching {
            val bytes = file.readBytes()
            if (bytes.size < 84) error("File too small")
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)

            val pdbName = String(bytes, 0, 32, Charsets.ISO_8859_1).trim('\u0000').trim()
            val numRecords = bb.getShort(76).toInt() and 0xFFFF
            if (numRecords < 2 || 78 + numRecords * 8 > bytes.size) error("Invalid PalmDB")

            val recOffsets = IntArray(numRecords) { i -> bb.getInt(78 + i * 8) }
            val r0Start = recOffsets[0]
            val r0End = if (numRecords > 1) recOffsets[1] else bytes.size
            if (r0Start < 0 || r0End > bytes.size || r0End - r0Start < 16) error("Invalid record 0")

            val compression = bb.getShort(r0Start).toInt() and 0xFFFF
            val textRecordCount = (bb.getShort(r0Start + 8).toInt() and 0xFFFF).coerceAtMost(numRecords - 1)

            // Detect MOBI header inside record 0
            var title = pdbName.ifBlank { cleanTitle }
            var charset: Charset = Charsets.UTF_8
            if (r0End - r0Start >= 132 && String(bytes, r0Start + 16, 4, Charsets.ISO_8859_1) == "MOBI") {
                val encoding = bb.getInt(r0Start + 28)
                charset = if (encoding == 65001) Charsets.UTF_8 else CP1251
                val fullNameOff = bb.getInt(r0Start + 84)
                val fullNameLen = bb.getInt(r0Start + 88)
                if (fullNameOff > 0 && fullNameLen in 1..300 && r0Start + fullNameOff + fullNameLen <= r0End) {
                    val extracted = String(bytes, r0Start + fullNameOff, fullNameLen, charset).trim()
                    if (extracted.isNotBlank()) title = extracted
                }
            }

            // Decompress PalmDOC text records (1..textRecordCount)
            val textOut = ByteArrayOutputStream()
            for (r in 1..textRecordCount) {
                val start = recOffsets[r]
                val end = if (r + 1 < numRecords) recOffsets[r + 1] else bytes.size
                if (start < 0 || end <= start || end > bytes.size) continue
                val chunk = bytes.copyOfRange(start, end)
                when (compression) {
                    1 -> textOut.write(chunk)
                    2 -> textOut.write(decompressPalmDocLz77(chunk))
                    else -> textOut.write(chunk)
                }
                if (textOut.size() > 14_000_000) break
            }

            val html = String(textOut.toByteArray(), charset)
            val stripped = html
                .replace(Regex("<(script|style|head)[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), "")
                .replace(Regex("<mbp:pagebreak[^>]*>", RegexOption.IGNORE_CASE), "\n\n===PAGEBREAK===\n\n")
                .replace(Regex("</?(p|div|br|h[1-6]|li|blockquote)[^>]*>", RegexOption.IGNORE_CASE), "\n\n")
                .replace(Regex("<[^>]+>"), "")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&mdash;", "—")
                .replace("&laquo;", "«")
                .replace("&raquo;", "»")

            val chapters = mutableListOf<BookChapter>()
            val blocks = mutableListOf<ReaderBlock>()
            var chIdx = 0
            var chTitle = title
            chapters.add(BookChapter(0, title, 0))

            stripped.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }.forEach { para ->
                if (para == "===PAGEBREAK===") {
                    blocks.add(ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.DIVIDER, ""))
                } else {
                    val isHeading = para.length < 80 && !para.endsWith('.') &&
                        (para.startsWith("Chapter", true) || para.startsWith("Розділ", true) || para.startsWith("Глава", true))
                    if (isHeading && blocks.isNotEmpty()) {
                        chIdx = chapters.size
                        chTitle = para
                        chapters.add(BookChapter(chIdx, para, blocks.size))
                    }
                    blocks.add(
                        ReaderBlock(
                            index = blocks.size,
                            chapterIndex = chIdx,
                            chapterTitle = chTitle,
                            kind = if (isHeading) ReaderBlockKind.CHAPTER_TITLE else ReaderBlockKind.PARAGRAPH,
                            text = para
                        )
                    )
                }
            }

            BookContent(
                title = title,
                author = "",
                chapters = chapters,
                blocks = blocks.ifEmpty { listOf(ReaderBlock(0, 0, title, ReaderBlockKind.PARAGRAPH, "(DRM-protected or empty MOBI)")) }
            )
        }.getOrElse {
            BookContent(
                title = cleanTitle,
                author = "",
                chapters = listOf(BookChapter(0, cleanTitle, 0)),
                blocks = listOf(ReaderBlock(0, 0, cleanTitle, ReaderBlockKind.PARAGRAPH, "Unable to decode MOBI file (may be DRM-encrypted)."))
            )
        }
    }

    private fun decompressPalmDocLz77(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size * 2)
        var i = 0
        while (i < input.size) {
            val c = input[i++].toInt() and 0xFF
            when {
                c == 0 -> out.write(0)
                c in 1..8 -> {
                    val count = min(c, input.size - i)
                    out.write(input, i, count)
                    i += count
                }
                c in 9..0x7F -> out.write(c)
                c >= 0xC0 -> {
                    out.write(' '.code)
                    out.write(c xor 0x80)
                }
                else -> {
                    // LZ77 back-reference (0x80..0xBF): 2-byte pair
                    if (i >= input.size) break
                    val next = input[i++].toInt() and 0xFF
                    val pair = ((c shl 8) or next) and 0x3FFF
                    val distance = (pair shr 3).coerceAtLeast(1)
                    val length = (pair and 0x07) + 3
                    val buf = out.toByteArray()
                    val start = buf.size - distance
                    if (start >= 0) {
                        for (k in 0 until length) {
                            val srcIdx = start + k
                            if (srcIdx < buf.size) {
                                out.write(buf[srcIdx].toInt())
                            } else {
                                // Overlapping repeat
                                val cur = out.toByteArray()
                                val repIdx = cur.size - distance
                                if (repIdx in cur.indices) out.write(cur[repIdx].toInt())
                            }
                        }
                    }
                }
            }
        }
        return out.toByteArray()
    }

    // =========================================================================
    // 6. DJVU (.djvu) IFF85 CHUNK & TEXT LAYER PARSER
    // =========================================================================

    fun parseDjvu(file: File, fallbackTitle: String): BookContent {
        val cleanTitle = fallbackTitle.substringBeforeLast('.')
        return runCatching {
            val bytes = file.readBytes()
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val blocks = mutableListOf<ReaderBlock>()
            val chapters = mutableListOf<BookChapter>()
            var pageCount = 0

            // Walk IFF85 chunks looking for INFO (pages) and TXTa / ANTa (plain text & annotations)
            var offset = if (bytes.size >= 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "AT&T") 4 else 0

            fun scanChunks(start: Int, end: Int) {
                var p = start
                while (p + 8 <= end) {
                    val id = String(bytes, p, 4, Charsets.ISO_8859_1)
                    val len = bb.getInt(p + 4)
                    val dataStart = p + 8
                    if (len < 0 || dataStart + len > end) break
                    when (id) {
                        "FORM" -> {
                            if (len >= 4) {
                                val formType = String(bytes, dataStart, 4, Charsets.ISO_8859_1)
                                if (formType == "DJVU") pageCount++
                                scanChunks(dataStart + 4, dataStart + len)
                            }
                        }
                        "INFO" -> {
                            if (pageCount == 0) pageCount = 1
                        }
                        "TXTa" -> {
                            if (len > 3) {
                                // First 3 bytes = 24-bit big-endian UTF-8 text length
                                val txtLen = ((bytes[dataStart].toInt() and 0xFF) shl 16) or
                                    ((bytes[dataStart + 1].toInt() and 0xFF) shl 8) or
                                    (bytes[dataStart + 2].toInt() and 0xFF)
                                val safeLen = txtLen.coerceIn(0, len - 3)
                                val txt = String(bytes, dataStart + 3, safeLen, Charsets.UTF_8).trim()
                                if (txt.isNotBlank()) {
                                    val pNum = pageCount.coerceAtLeast(1)
                                    val chTitle = "Page $pNum"
                                    val chIdx = chapters.size
                                    chapters.add(BookChapter(chIdx, chTitle, blocks.size))
                                    txt.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }.forEach { para ->
                                        blocks.add(ReaderBlock(blocks.size, chIdx, chTitle, ReaderBlockKind.PARAGRAPH, para))
                                    }
                                }
                            }
                        }
                    }
                    // IFF chunks are padded to even byte boundaries
                    p = dataStart + len + (len and 1)
                }
            }
            scanChunks(offset, bytes.size)

            if (chapters.isEmpty()) chapters.add(BookChapter(0, cleanTitle, 0))
            if (blocks.isEmpty()) {
                val infoMsg = if (pageCount > 0) {
                    "DjVu document detected ($pageCount pages). Embedded text layer (TXTa) was not found or uses BZZ-compressed bitmap scans."
                } else {
                    "DjVu document opened. No plain text layer detected in this scan."
                }
                blocks.add(ReaderBlock(0, 0, cleanTitle, ReaderBlockKind.PARAGRAPH, infoMsg))
            }
            BookContent(cleanTitle, "", chapters, blocks)
        }.getOrElse {
            BookContent(cleanTitle, "", listOf(BookChapter(0, cleanTitle, 0)), listOf(ReaderBlock(0, 0, cleanTitle, ReaderBlockKind.PARAGRAPH, "Unable to parse DjVu container.")))
        }
    }

    // =========================================================================
    // 7. CBZ (.cbz) COMIC / IMAGE BOOK EXTRACTOR
    // =========================================================================

    fun extractCbzPages(cbzFile: File, targetDir: File): List<File> {
        if (!cbzFile.exists()) return emptyList()
        targetDir.mkdirs()
        val existing = targetDir.listFiles()
            ?.filter { it.isFile && it.length() > 128 }
            ?.sortedBy { it.name }
            .orEmpty()
        if (existing.isNotEmpty()) return existing

        val extracted = mutableListOf<Pair<String, File>>()
        runCatching {
            ZipInputStream(cbzFile.inputStream()).use { zis ->
                var entry = zis.nextEntry
                var idx = 0
                while (entry != null && idx < 600) {
                    val name = entry.name
                    val lower = name.lowercase()
                    if (!entry.isDirectory && !lower.contains("__macosx") &&
                        (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".bmp"))
                    ) {
                        val ext = lower.substringAfterLast('.', "jpg")
                        val safeKey = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val outFile = File(targetDir, "%04d_%s.%s".format(idx, safeKey.take(28), ext))
                        outFile.outputStream().use { zis.copyTo(it) }
                        if (outFile.length() > 128) {
                            extracted.add(name to outFile)
                            idx++
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return extracted.sortedWith(compareBy { naturalSortKey(it.first) }).map { it.second }
    }

    private fun naturalSortKey(name: String): String =
        name.lowercase().replace(Regex("\\d+")) { it.value.padStart(6, '0') }

    private fun extractReadableRunsFromBinary(bytes: ByteArray): String {
        fun scanUtf16AtOffset(startOffset: Int): String {
            val out = StringBuilder()
            val run = StringBuilder()
            var i = startOffset
            while (i + 1 < bytes.size) {
                val ch = ((bytes[i + 1].toInt() and 0xFF) shl 8) or (bytes[i].toInt() and 0xFF)
                val isGood = ch == 0x0D || ch == 0x0A || ch == 0x09 ||
                    (ch in 0x20..0x7E) || (ch in 0x0400..0x04FF) || (ch in 0x2010..0x2026)
                if (isGood) {
                    run.append(if (ch == 0x0D) '\n' else ch.toChar())
                } else {
                    if (run.length >= 8) {
                        val s = run.toString().trim()
                        if (s.any { it.isLetter() }) out.append(s).append("\n\n")
                    }
                    run.clear()
                }
                i += 2
            }
            if (run.length >= 8) {
                val s = run.toString().trim()
                if (s.any { it.isLetter() }) out.append(s)
            }
            return out.toString()
        }

        val evenUtf16 = scanUtf16AtOffset(0)
        val oddUtf16 = scanUtf16AtOffset(1)
        val bestUtf16 = if (oddUtf16.length > evenUtf16.length) oddUtf16 else evenUtf16
        if (bestUtf16.length >= 16) return bestUtf16

        // Fallback: scan single-byte CP1251/ASCII runs
        val cpRun = StringBuilder()
        val cpOut = StringBuilder()
        for (b in bytes) {
            val u = b.toInt() and 0xFF
            val ok = u == 0x0D || u == 0x0A || u == 0x09 || u in 0x20..0x7E || u >= 0xC0 || u == 0xA8 || u == 0xB8 || u == 0xAA || u == 0xBA || u == 0xAF || u == 0xBF || u == 0xB2 || u == 0xB3 || u == 0xA5 || u == 0xB4
            if (ok) {
                cpRun.append(if (u == 0x0D) '\n' else String(byteArrayOf(b), CP1251))
            } else {
                if (cpRun.length >= 10) {
                    val s = cpRun.toString().trim()
                    if (s.count { it.isLetter() } >= 4) cpOut.append(s).append("\n\n")
                }
                cpRun.clear()
            }
        }
        if (cpRun.length >= 10) cpOut.append(cpRun.toString().trim())
        return if (cpOut.length > bestUtf16.length) cpOut.toString() else bestUtf16
    }
}
