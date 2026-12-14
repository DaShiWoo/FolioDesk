package com.example

import com.example.domain.DocumentFormat
import com.example.engine.ApachePoiLegacyEngine
import com.example.engine.BlockAlign
import com.example.engine.BlockKind
import com.example.engine.ExcelProEngine
import com.example.engine.LegacyAndArchiveFormatEngine
import com.example.engine.OfficeDocumentEngine
import com.example.engine.PptxHeavyHtmlEngine
import com.example.engine.SheetData
import com.example.engine.SlideThemePreset
import com.example.engine.SlideVisualKind
import com.example.engine.WordHeavyHtmlEngine
import com.example.engine.WorkbookData
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfficeDocumentEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun `readDocx parses custom rels nested textboxes tables short text with images and skips fallback`() {
        val fakePng = ByteArray(128).apply {
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).copyInto(this)
        }
        val docxBytes = buildZipBytes(
            mapOf(
                "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdMain" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="/word/document2.xml"/>
                    </Relationships>""".toByteArray(),
                "word/_rels/document2.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdImg1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../word/media/pic.png"/>
                    </Relationships>""".toByteArray(),
                "word/media/pic.png" to fakePng,
                "word/document2.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                                xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006"
                                xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <w:body>
                        <w:p>
                          <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                          <w:r><w:t>Звіт компанії</w:t></w:r>
                        </w:p>
                        <w:p>
                          <w:r><w:t>Короткий підпис</w:t></w:r>
                          <w:r><w:drawing><a:blip r:embed="rIdImg1"/></w:drawing></w:r>
                        </w:p>
                        <mc:AlternateContent>
                          <mc:Choice Requires="wps">
                            <w:p><w:r><w:t>Основний вибір</w:t></w:r></w:p>
                          </mc:Choice>
                          <mc:Fallback>
                            <w:p><w:r><w:t>FALLBACK_DUPLICATE</w:t></w:r></w:p>
                          </mc:Fallback>
                        </mc:AlternateContent>
                        <w:p>
                          <w:r><w:txbxContent><w:p><w:r><w:t>Текст у рамці</w:t></w:r></w:p></w:txbxContent></w:r>
                        </w:p>
                        <w:tbl>
                          <w:tr>
                            <w:tc><w:p><w:r><w:t>Показник</w:t></w:r></w:p></w:tc>
                            <w:tc><w:p><w:r><w:t>Значення</w:t></w:r></w:p></w:tc>
                          </w:tr>
                          <w:tr>
                            <w:tc><w:p><w:r><w:t>Дохід</w:t></w:r></w:p></w:tc>
                            <w:tc><w:p><w:r><w:t>12000</w:t></w:r></w:p></w:tc>
                          </w:tr>
                        </w:tbl>
                      </w:body>
                    </w:document>""".toByteArray()
            )
        )

        val mediaDir = tempFolder.newFolder("docx_media")
        val blocks = OfficeDocumentEngine.readDocx(ByteArrayInputStream(docxBytes), mediaDir)
        val combinedText = OfficeDocumentEngine.blocksToPlainText(blocks)

        assertTrue(blocks.any { it.kind == BlockKind.H1 && it.text == "Звіт компанії" })
        assertTrue("Short text alongside image must be preserved", combinedText.contains("Короткий підпис"))
        assertTrue(combinedText.contains("Основний вибір"))
        assertTrue(combinedText.contains("Текст у рамці"))
        assertFalse("mc:Fallback duplicate text should be skipped", combinedText.contains("FALLBACK_DUPLICATE"))
        assertTrue(blocks.any { it.kind == BlockKind.IMAGE && File(it.imagePath).exists() })
        val tableBlock = blocks.firstOrNull { it.kind == BlockKind.TABLE }
        assertNotNull(tableBlock)
        assertEquals(listOf(listOf("Показник", "Значення"), listOf("Дохід", "12000")), tableBlock!!.tableRows)
    }

    @Test
    fun `readPptx preserves presentation slide order filters chrome extracts tables and dark bg`() {
        val fakePng = ByteArray(128).apply {
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).copyInto(this)
        }
        val pptxBytes = buildZipBytes(
            mapOf<String, ByteArray>(
                "ppt/presentation.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                    xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <p:sldIdLst>
                        <p:sldId id="256" r:id="rIdFirst"/>
                        <p:sldId id="257" r:id="rIdSecond"/>
                      </p:sldIdLst>
                    </p:presentation>""".toByteArray(),
                "ppt/_rels/presentation.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdFirst" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="/ppt/slides/slide2.xml"/>
                      <Relationship Id="rIdSecond" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/>
                    </Relationships>""".toByteArray(),
                "ppt/slides/_rels/slide2.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdImg" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/chart.png"/>
                    </Relationships>""".toByteArray(),
                "ppt/media/chart.png" to fakePng,
                "ppt/slides/slide2.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                           xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                           xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <p:cSld>
                        <p:bg><p:bgPr><a:solidFill><a:srgbClr val="182C25"/></a:solidFill></p:bgPr></p:bg>
                        <p:spTree>
                          <p:sp>
                            <p:nvSpPr><p:nvPr><p:ph type="ctrTitle"/></p:nvPr></p:nvSpPr>
                            <p:txBody><a:p><a:r><a:t>Презентація Q4</a:t></a:r></a:p></p:txBody>
                          </p:sp>
                          <p:sp>
                            <p:nvSpPr><p:nvPr><p:ph type="body"/></p:nvPr></p:nvSpPr>
                            <p:txBody>
                              <a:p><a:r><a:t>Ріст продажів +32%</a:t></a:r></a:p>
                              <a:p><a:r><a:t>Нові регіони</a:t></a:r></a:p>
                            </p:txBody>
                          </p:sp>
                          <p:sp>
                            <p:nvSpPr><p:nvPr><p:ph type="sldNum"/></p:nvPr></p:nvSpPr>
                            <p:txBody><a:p><a:r><a:t>99</a:t></a:r></a:p></p:txBody>
                          </p:sp>
                          <p:graphicFrame>
                            <a:graphic><a:graphicData>
                              <a:tbl>
                                <a:tr>
                                  <a:tc><a:txBody><a:p><a:r><a:t>Продукт</a:t></a:r></a:p></a:txBody></a:tc>
                                  <a:tc><a:txBody><a:p><a:r><a:t>Дохід</a:t></a:r></a:p></a:txBody></a:tc>
                                </a:tr>
                              </a:tbl>
                            </a:graphicData></a:graphic>
                          </p:graphicFrame>
                          <p:pic><p:blipFill><a:blip r:embed="rIdImg"/></p:blipFill></p:pic>
                        </p:spTree>
                      </p:cSld>
                    </p:sld>""".toByteArray(),
                "ppt/slides/slide1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                           xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                           xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006">
                      <p:cSld><p:spTree>
                        <p:sp>
                          <p:txBody>
                            <a:p><a:r><a:t>Другий слайд</a:t></a:r></a:p>
                            <a:p><a:r><a:t>Деталі проєкту</a:t></a:r></a:p>
                          </p:txBody>
                        </p:sp>
                        <mc:AlternateContent>
                          <mc:Fallback>
                            <p:sp><p:txBody><a:p><a:r><a:t>OLD_FALLBACK_SLIDE_TEXT</a:t></a:r></a:p></p:txBody></p:sp>
                          </mc:Fallback>
                        </mc:AlternateContent>
                      </p:spTree></p:cSld>
                    </p:sld>""".toByteArray()
            )
        )

        val mediaDir = tempFolder.newFolder("pptx_media")
        val deck = OfficeDocumentEngine.readPptx(ByteArrayInputStream(pptxBytes), mediaDir)

        assertEquals(2, deck.slides.size)
        val first = deck.slides[0]
        assertEquals("Презентація Q4", first.title)
        assertTrue(first.body.contains("Ріст продажів +32%"))
        assertTrue(first.body.contains("Продукт | Дохід"))
        assertFalse("Slide number placeholder should be filtered", first.body.contains("99"))
        assertTrue(File(first.imagePath).exists())
        assertEquals(SlideThemePreset.FOREST, first.themePreset)

        val second = deck.slides[1]
        assertEquals("Другий слайд", second.title)
        assertTrue(second.body.contains("Деталі проєкту"))
        assertFalse(second.body.contains("OLD_FALLBACK_SLIDE_TEXT"))
    }

    @Test
    fun `readXlsx handles Google Sheets shared formulas unsupported functions phonetics and trailing empty rows`() {
        val xlsxBytes = buildZipBytes(
            mapOf(
                "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                              xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets><sheet name="Фінанси" sheetId="1" r:id="rIdSheet1"/></sheets>
                    </workbook>""".toByteArray(),
                "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdSheet1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="/xl/worksheets/sheet_main.xml"/>
                    </Relationships>""".toByteArray(),
                "xl/sharedStrings.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="2" uniqueCount="2">
                      <si><t>Дохід</t><rPh sb="0" eb="1"><t>IGNORED_PHONETIC</t></rPh></si>
                      <si><r><t>Витрати</t></r></si>
                    </sst>""".toByteArray(),
                "xl/worksheets/sheet_main.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1">
                          <c t="s"><v>0</v></c>
                          <c t="s"><v>1</v></c>
                        </row>
                        <row r="2">
                          <c><v>500</v></c>
                          <c><v>120</v></c>
                          <c r="C2"><f t="shared" si="0"/><v>420</v></c>
                          <c r="D2"><f>GOOGLEFINANCE("NASDAQ:GOOG")</f><v>185.5</v></c>
                          <c r="E2"><f>SUM(A2,B2)</f><v>620</v></c>
                          <c r="F2" t="b"><v>1</v></c>
                        </row>
                        <row r="2000">
                          <c r="A2000" s="1"/>
                        </row>
                      </sheetData>
                    </worksheet>""".toByteArray()
            )
        )

        val wb = OfficeDocumentEngine.readXlsx(ByteArrayInputStream(xlsxBytes))
        assertEquals(1, wb.sheets.size)
        val sheet = wb.sheets[0]
        assertEquals("Фінанси", sheet.name)
        assertTrue("Trailing styled empty rows should be trimmed", sheet.rows.size < 20)
        assertEquals("Дохід", sheet.rows[0][0])
        assertFalse(sheet.rows[0][0].contains("IGNORED_PHONETIC"))
        assertEquals("Витрати", sheet.rows[0][1])
        assertEquals("500", sheet.rows[1][0])
        assertEquals("120", sheet.rows[1][1])
        assertEquals("420", sheet.rows[1][2]) // shared formula slave falls back to cached <v>
        assertEquals("185.5", sheet.rows[1][3]) // unsupported GOOGLEFINANCE falls back to cached <v>
        assertEquals("=SUM(A2,B2)", sheet.rows[1][4]) // supported formula stays editable
        assertEquals("TRUE", sheet.rows[1][5])
        assertEquals("620", ExcelProEngine.evaluateCell(sheet.rows[1][4], sheet, wb))
    }

    @Test
    fun `readOds and writeOds handle OpenDocument Spreadsheets and repeated cells`() {
        val odsBytes = buildZipBytes(
            mapOf(
                "mimetype" to "application/vnd.oasis.opendocument.spreadsheet".toByteArray(),
                "content.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                                             xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0"
                                             xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
                      <office:body><office:spreadsheet>
                        <table:table table:name="Google Export">
                          <table:table-row>
                            <table:table-cell office:value-type="string"><text:p>Категорія</text:p></table:table-cell>
                            <table:table-cell office:value-type="string"><text:p>Сума</text:p></table:table-cell>
                          </table:table-row>
                          <table:table-row>
                            <table:table-cell table:number-columns-repeated="2" office:value-type="float" office:value="150"><text:p>150</text:p></table:table-cell>
                            <table:table-cell table:formula="of:=SUM([.A2:.B2])" office:value-type="float" office:value="300"><text:p>300</text:p></table:table-cell>
                          </table:table-row>
                        </table:table>
                      </office:spreadsheet></office:body>
                    </office:document-content>""".toByteArray()
            )
        )

        val wb = OfficeDocumentEngine.readOds(ByteArrayInputStream(odsBytes))
        assertEquals("Google Export", wb.sheets.first().name)
        assertEquals("Категорія", wb.sheets.first().rows[0][0])
        assertEquals("150", wb.sheets.first().rows[1][0])
        assertEquals("150", wb.sheets.first().rows[1][1])
        assertEquals("=SUM(A2:B2)", wb.sheets.first().rows[1][2])

        val outBaos = ByteArrayOutputStream()
        OfficeDocumentEngine.writeOds(
            WorkbookData(listOf(SheetData("Saved", listOf(listOf("Item", "Val"), listOf("A", "10"))))),
            outBaos
        )
        val roundTrip = OfficeDocumentEngine.readOds(ByteArrayInputStream(outBaos.toByteArray()))
        assertEquals("Saved", roundTrip.sheets.first().name)
        assertEquals("Item", roundTrip.sheets.first().rows[0][0])
        assertEquals("10", roundTrip.sheets.first().rows[1][1])
    }

    @Test
    fun `detectFormatFromFileContent identifies extensionless OOXML ODS and PDF files`() {
        val dir = tempFolder.newFolder("sig_detect")

        val xlsxNoExt = File(dir, "google_sheet_export")
        xlsxNoExt.writeBytes(buildZipBytes(mapOf("xl/workbook.xml" to "<workbook/>".toByteArray())))
        assertEquals(DocumentFormat.XLSX, OfficeDocumentEngine.detectFormatFromFileContent(xlsxNoExt))

        val docxNoExt = File(dir, "word_export")
        docxNoExt.writeBytes(buildZipBytes(mapOf("word/document.xml" to "<w:document/>".toByteArray())))
        assertEquals(DocumentFormat.DOCX, OfficeDocumentEngine.detectFormatFromFileContent(docxNoExt))

        val pptxNoExt = File(dir, "slides_export")
        pptxNoExt.writeBytes(buildZipBytes(mapOf("ppt/presentation.xml" to "<p:presentation/>".toByteArray())))
        assertEquals(DocumentFormat.PPTX, OfficeDocumentEngine.detectFormatFromFileContent(pptxNoExt))

        val odsNoExt = File(dir, "ods_export")
        odsNoExt.writeBytes(
            buildZipBytes(
                mapOf(
                    "mimetype" to "application/vnd.oasis.opendocument.spreadsheet".toByteArray(),
                    "content.xml" to "<office:document-content/>".toByteArray()
                )
            )
        )
        assertEquals(DocumentFormat.ODS, OfficeDocumentEngine.detectFormatFromFileContent(odsNoExt))

        val pdfNoExt = File(dir, "pdf_export")
        pdfNoExt.writeBytes("%PDF-1.7\n".toByteArray())
        assertEquals(DocumentFormat.PDF, OfficeDocumentEngine.detectFormatFromFileContent(pdfNoExt))
    }

    @Test
    fun `readDocxFile handles UTF-8 BOM altChunk malformed XML and misnamed HTML or RTF`() {
        val dir = tempFolder.newFolder("docx_edge_cases")

        // 1. UTF-8 BOM before XML declaration + malformed attribute that trips strict XML pull parser
        val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            """<?xml version="1.0" encoding="UTF-8"?>
               <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                 <w:body>
                   <w:p><w:r><w:t>Документ з BOM-заголовком</w:t></w:r></w:p>
                   <w:p><w:r><w:t>Другий абзац тексту</w:t></w:r></w:p>
                 </w:body>
               </w:document>""".toByteArray()
        val bomDocx = File(dir, "with_bom.docx")
        bomDocx.writeBytes(buildZipBytes(mapOf("word/document.xml" to bomBytes)))
        val bomText = OfficeDocumentEngine.blocksToPlainText(OfficeDocumentEngine.readDocxFile(bomDocx))
        assertTrue(bomText.contains("Документ з BOM-заголовком"))
        assertTrue(bomText.contains("Другий абзац тексту"))

        // 2. DOCX whose body references an HTML <w:altChunk>
        val altChunkDocx = File(dir, "altchunk.docx")
        altChunkDocx.writeBytes(
            buildZipBytes(
                mapOf(
                    "word/document.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                                    xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                          <w:body><w:altChunk r:id="rChunk1"/></w:body>
                        </w:document>""".toByteArray(),
                    "word/_rels/document.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rChunk1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/aFChunk" Target="afchunk.htm"/>
                        </Relationships>""".toByteArray(),
                    "word/afchunk.htm" to "<html><body><h1>Договір</h1><p>Текст із HTML altChunk</p></body></html>".toByteArray()
                )
            )
        )
        val altText = OfficeDocumentEngine.blocksToPlainText(OfficeDocumentEngine.readDocxFile(altChunkDocx))
        assertTrue(altText.contains("Договір"))
        assertTrue(altText.contains("Текст із HTML altChunk"))

        // 3. Broken XML triggering pure regex text extraction fallback (never 0 characters)
        val brokenDocx = File(dir, "broken_xml.docx")
        brokenDocx.writeBytes(
            buildZipBytes(
                mapOf(
                    "word/document.xml" to """<?xml version="1.0"?><w:document><w:body><w:p><w:r><w:t unclosed="1 & bad>Аварійний текст</w:t></w:r></w:p></w:body></w:document>""".toByteArray()
                )
            )
        )
        val brokenBlocks = OfficeDocumentEngine.readDocxFile(brokenDocx)
        val brokenText = OfficeDocumentEngine.blocksToPlainText(brokenBlocks)
        assertTrue(brokenText.contains("Аварійний текст"))

        // 4. HTML file saved with .doc extension via LegacyAndArchiveFormatEngine
        val htmlAsDoc = File(dir, "misnamed_report.doc")
        htmlAsDoc.writeText("<html><body><h2>Звіт HTML</h2><p>Рядок зі старого .doc файлу</p></body></html>")
        val legacyText = OfficeDocumentEngine.blocksToPlainText(LegacyAndArchiveFormatEngine.readLegacyDoc(htmlAsDoc))
        assertTrue(legacyText.contains("Звіт HTML"))
        assertTrue(legacyText.contains("Рядок зі старого .doc файлу"))
    }

    @Test
    fun `readPptxFile parses visual shapes theme colors layout backgrounds groups multiple images and tables`() {
        val fakePng1 = ByteArray(128).apply {
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1).copyInto(this)
        }
        val fakePng2 = ByteArray(160).apply {
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 2).copyInto(this)
        }
        val dir = tempFolder.newFolder("pptx_visual_dir")
        val pptxFile = File(dir, "deck.pptx")
        pptxFile.writeBytes(
            buildZipBytes(
                mapOf(
                    "ppt/presentation.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                          <p:sldIdLst><p:sldId id="256" r:id="rIdS1"/></p:sldIdLst>
                          <p:sldSz cx="12192000" cy="6858000"/>
                        </p:presentation>""".toByteArray(),
                    "ppt/_rels/presentation.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rIdS1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/>
                          <Relationship Id="rIdTheme" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/>
                        </Relationships>""".toByteArray(),
                    "ppt/theme/theme1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                          <a:themeElements>
                            <a:clrScheme name="Custom">
                              <a:dk1><a:srgbClr val="101820"/></a:dk1>
                              <a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
                              <a:accent1><a:srgbClr val="2E6B4F"/></a:accent1>
                            </a:clrScheme>
                          </a:themeElements>
                        </a:theme>""".toByteArray(),
                    "ppt/slideLayouts/slideLayout1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:sldLayout xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                     xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                          <p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="162238"/></a:solidFill></p:bgPr></p:bg></p:cSld>
                        </p:sldLayout>""".toByteArray(),
                    "ppt/slides/_rels/slide1.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rIdLayout" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
                          <Relationship Id="rIdImg1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/img1.png"/>
                          <Relationship Id="rIdImg2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/img2.png"/>
                        </Relationships>""".toByteArray(),
                    "ppt/media/img1.png" to fakePng1,
                    "ppt/media/img2.png" to fakePng2,
                    "ppt/slides/slide1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                               xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                               xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                          <p:cSld>
                            <p:spTree>
                              <p:sp>
                                <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                                <p:spPr>
                                  <a:xfrm><a:off x="609600" y="342900"/><a:ext cx="10972800" cy="1028700"/></a:xfrm>
                                  <a:prstGeom prst="roundRect"/>
                                  <a:solidFill><a:schemeClr val="accent1"/></a:solidFill>
                                </p:spPr>
                                <p:txBody>
                                  <a:p><a:pPr algn="ctr"/><a:r><a:rPr b="1" sz="3200"/><a:t>Візуальна презентація</a:t></a:r></a:p>
                                </p:txBody>
                              </p:sp>
                              <p:grpSp>
                                <p:grpSpPr>
                                  <a:xfrm>
                                    <a:off x="609600" y="1714500"/><a:ext cx="5486400" cy="2057400"/>
                                    <a:chOff x="0" y="0"/><a:chExt cx="5486400" cy="2057400"/>
                                  </a:xfrm>
                                </p:grpSpPr>
                                <p:sp>
                                  <p:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="5486400" cy="1028700"/></a:xfrm></p:spPr>
                                  <p:txBody><a:p><a:r><a:t>Елемент у групі</a:t></a:r></a:p></p:txBody>
                                </p:sp>
                              </p:grpSp>
                              <p:pic>
                                <p:blipFill><a:blip r:embed="rIdImg1"/></p:blipFill>
                                <p:spPr><a:xfrm><a:off x="6400000" y="1714500"/><a:ext cx="2400000" cy="1800000"/></a:xfrm></p:spPr>
                              </p:pic>
                              <p:pic>
                                <p:blipFill><a:blip r:embed="rIdImg2"/></p:blipFill>
                                <p:spPr><a:xfrm><a:off x="9000000" y="1714500"/><a:ext cx="2400000" cy="1800000"/></a:xfrm></p:spPr>
                              </p:pic>
                              <p:graphicFrame>
                                <p:xfrm><a:off x="609600" y="4000000"/><a:ext cx="10000000" cy="2000000"/></p:xfrm>
                                <a:graphic><a:graphicData>
                                  <a:tbl>
                                    <a:tr>
                                      <a:tc><a:txBody><a:p><a:r><a:t>Місяць</a:t></a:r></a:p></a:txBody></a:tc>
                                      <a:tc><a:txBody><a:p><a:r><a:t>Продажі</a:t></a:r></a:p></a:txBody></a:tc>
                                    </a:tr>
                                  </a:tbl>
                                </a:graphicData></a:graphic>
                              </p:graphicFrame>
                            </p:spTree>
                          </p:cSld>
                        </p:sld>""".toByteArray()
                )
            )
        )

        val mediaOut = tempFolder.newFolder("pptx_out_media")
        val deck = OfficeDocumentEngine.readPptxFile(pptxFile, mediaOut)
        assertEquals(1, deck.slides.size)
        val s = deck.slides.first()
        assertEquals(16f / 9f, s.aspectRatio, 0.05f)
        assertEquals("#162238", s.backgroundColorHex)
        assertEquals(SlideThemePreset.ROYAL_NAVY, s.themePreset)
        assertEquals("Візуальна презентація", s.title)
        assertTrue(s.body.contains("Елемент у групі"))
        assertTrue(s.extraImagePaths.size == 2)
        assertTrue(s.tables.isNotEmpty())

        val titleEl = s.elements.firstOrNull { it.kind == SlideVisualKind.TEXT_SHAPE && it.text.contains("Візуальна") }
        assertNotNull(titleEl)
        assertEquals("#2E6B4F", titleEl!!.fillColorHex)
        assertEquals(BlockAlign.CENTER, titleEl.align)
        assertTrue(titleEl.isBold)

        val imgEls = s.elements.filter { it.kind == SlideVisualKind.IMAGE }
        assertEquals(2, imgEls.size)
        assertTrue(imgEls.all { File(it.imagePath).exists() })

        val tblEl = s.elements.firstOrNull { it.kind == SlideVisualKind.TABLE }
        assertNotNull(tblEl)
        assertEquals(listOf(listOf("Місяць", "Продажі")), tblEl!!.tableRows)
    }

    @Test
    fun `legacy doc formats RTF MHTML and OLE2 streams detect and parse reliably`() {
        val dir = tempFolder.newFolder("legacy_doc_dir")

        // 1. OLE2 container stream detection via POIFSFileSystem
        val oleDoc = File(dir, "container.doc")
        POIFSFileSystem().use { fs ->
            fs.createDocument(ByteArrayInputStream(ByteArray(512)), "WordDocument")
            oleDoc.outputStream().use { out -> fs.writeFilesystem(out) }
        }
        assertEquals(DocumentFormat.DOC, ApachePoiLegacyEngine.detectOle2StreamFormat(oleDoc))
        assertEquals(DocumentFormat.DOC, LegacyAndArchiveFormatEngine.detectOle2Format(oleDoc))

        val oleXls = File(dir, "sheet_no_ext")
        POIFSFileSystem().use { fs ->
            fs.createDocument(ByteArrayInputStream(ByteArray(512)), "Workbook")
            oleXls.outputStream().use { out -> fs.writeFilesystem(out) }
        }
        assertEquals(DocumentFormat.XLS, OfficeDocumentEngine.detectFormatFromFileContent(oleXls))

        // 2. Quoted-printable MHTML masquerading as .doc
        val mhtmlDoc = File(dir, "report.doc")
        mhtmlDoc.writeText(
            """MIME-Version: 1.0
Content-Type: text/html; charset="utf-8"
Content-Transfer-Encoding: quoted-printable

<html><body><h1>=D0=97=D0=B2=D1=96=D1=82</h1><p>Financial summary</p></body></html>"""
        )
        val blocks = LegacyAndArchiveFormatEngine.readLegacyDoc(mhtmlDoc)
        assertTrue(blocks.any { it.text.contains("Звіт") })
        assertTrue(blocks.any { it.text.contains("Financial summary") })

        val mhtmlHtml = WordHeavyHtmlEngine.buildWordDocumentHtml(mhtmlDoc, File(dir, "media_mhtml"))
        assertTrue(mhtmlHtml.contains("Financial summary"))

        // 3. RTF saved as .doc
        val rtfDoc = File(dir, "legacy_rtf.doc")
        rtfDoc.writeText("""{\rtf1\ansi {\b Header Line}\par Second paragraph text}""")
        val rtfHtml = WordHeavyHtmlEngine.buildWordDocumentHtml(rtfDoc, File(dir, "media_rtf"))
        assertTrue(rtfHtml.contains("Header Line"))
        assertTrue(rtfHtml.contains("Second paragraph text"))
    }

    @Test
    fun `pptx heavy html engine inherits layout coordinates clrMap and renders tables`() {
        val dir = tempFolder.newFolder("pptx_heavy_dir")
        val pptxFile = File(dir, "inherited.pptx")
        pptxFile.writeBytes(
            buildZipBytes(
                mapOf(
                    "ppt/presentation.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                          <p:sldIdLst><p:sldId id="256" r:id="rIdS1"/></p:sldIdLst>
                          <p:sldSz cx="12192000" cy="6858000"/>
                        </p:presentation>""".toByteArray(),
                    "ppt/_rels/presentation.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rIdS1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/>
                          <Relationship Id="rIdTheme" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/>
                        </Relationships>""".toByteArray(),
                    "ppt/theme/theme1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                          <a:themeElements>
                            <a:clrScheme name="Corp">
                              <a:dk1><a:srgbClr val="112233"/></a:dk1>
                              <a:lt1><a:srgbClr val="FBF9F5"/></a:lt1>
                              <a:accent1><a:srgbClr val="C62828"/></a:accent1>
                            </a:clrScheme>
                          </a:themeElements>
                        </a:theme>""".toByteArray(),
                    "ppt/slideMasters/slideMaster1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:sldMaster xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                     xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                          <p:cSld>
                            <p:bg><p:bgPr><a:solidFill><a:schemeClr val="bg1"/></a:solidFill></p:bgPr></p:bg>
                            <p:spTree>
                              <p:sp>
                                <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                                <p:spPr><a:xfrm><a:off x="635000" y="635000"/><a:ext cx="10160000" cy="1270000"/></a:xfrm></p:spPr>
                              </p:sp>
                            </p:spTree>
                          </p:cSld>
                          <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1"/>
                          <p:txStyles>
                            <p:titleStyle>
                              <a:lvl1pPr algn="ctr"><a:defRPr sz="3200"><a:solidFill><a:schemeClr val="accent1"/></a:solidFill></a:defRPr></a:lvl1pPr>
                            </p:titleStyle>
                          </p:txStyles>
                        </p:sldMaster>""".toByteArray(),
                    "ppt/slideLayouts/_rels/slideLayout1.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rIdM1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
                        </Relationships>""".toByteArray(),
                    "ppt/slideLayouts/slideLayout1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:sldLayout xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                     xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                          <p:cSld>
                            <p:spTree>
                              <p:sp>
                                <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                                <p:spPr><a:xfrm><a:off x="1270000" y="1905000"/><a:ext cx="8890000" cy="1143000"/></a:xfrm></p:spPr>
                              </p:sp>
                            </p:spTree>
                          </p:cSld>
                        </p:sldLayout>""".toByteArray(),
                    "ppt/slides/_rels/slide1.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rIdLayout" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
                        </Relationships>""".toByteArray(),
                    "ppt/slides/slide1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                               xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                          <p:cSld>
                            <p:spTree>
                              <p:sp>
                                <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                                <p:spPr/>
                                <p:txBody>
                                  <a:p><a:r><a:rPr b="1"/><a:t>Успадкований Заголовок</a:t></a:r></a:p>
                                </p:txBody>
                              </p:sp>
                              <p:graphicFrame>
                                <p:xfrm><a:off x="1270000" y="3429000"/><a:ext cx="8890000" cy="1905000"/></p:xfrm>
                                <a:graphic><a:graphicData>
                                  <a:tbl>
                                    <a:tblGrid><a:gridCol w="4445000"/><a:gridCol w="4445000"/></a:tblGrid>
                                    <a:tr h="635000">
                                      <a:tc><a:txBody><a:p><a:r><a:t>Клітинка А</a:t></a:r></a:p></a:txBody></a:tc>
                                      <a:tc><a:txBody><a:p><a:r><a:t>Клітинка Б</a:t></a:r></a:p></a:txBody></a:tc>
                                    </a:tr>
                                  </a:tbl>
                                </a:graphicData></a:graphic>
                              </p:graphicFrame>
                            </p:spTree>
                          </p:cSld>
                        </p:sld>""".toByteArray()
                )
            )
        )

        val html = PptxHeavyHtmlEngine.buildPresentationHtml(
            file = pptxFile,
            mediaOutputDir = File(dir, "media_out")
        )
        // SlideLayout coordinate 1270000 EMU = 100pt, 1905000 EMU = 150pt
        assertTrue(html.contains("left:100.00px;top:150.00px;"))
        // Inherited bg1 -> lt1 (#FBF9F5) and accent1 (#C62828)
        assertTrue(html.contains("#FBF9F5"))
        assertTrue(html.contains("#C62828"))
        assertTrue(html.contains("Успадкований Заголовок"))
        assertTrue(html.contains("<table class=\"ppt-tbl\""))
        assertTrue(html.contains("<colgroup>"))
        assertTrue(html.contains("Клітинка А"))
    }

    @Test
    fun `word heavy html engine renders multi-run docx formatting lists and tables`() {
        val dir = tempFolder.newFolder("word_heavy_dir")
        val docxFile = File(dir, "styled.docx")
        docxFile.writeBytes(
            buildZipBytes(
                mapOf(
                    "word/styles.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                          <w:style w:type="paragraph" w:styleId="Heading1">
                            <w:name w:val="Heading 1"/>
                            <w:rPr><w:b/><w:sz w:val="36"/></w:rPr>
                          </w:style>
                        </w:styles>""".toByteArray(),
                    "word/numbering.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                          <w:abstractNum w:abstractNumId="1">
                            <w:lvl w:ilvl="0"><w:numFmt w:val="decimal"/></w:lvl>
                          </w:abstractNum>
                          <w:num w:numId="5"><w:abstractNumId w:val="1"/></w:num>
                        </w:numbering>""".toByteArray(),
                    "word/document.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                          <w:body>
                            <w:p>
                              <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                              <w:r><w:t>Головний Заголовок</w:t></w:r>
                            </w:p>
                            <w:p>
                              <w:r><w:rPr><w:b/><w:color w:val="2E6B4F"/></w:rPr><w:t>Жирний зелений</w:t></w:r>
                              <w:r><w:rPr><w:i/></w:rPr><w:t> та курсив</w:t></w:r>
                            </w:p>
                            <w:p>
                              <w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="5"/></w:numPr></w:pPr>
                              <w:r><w:t>Пункт списку</w:t></w:r>
                            </w:p>
                            <w:tbl>
                              <w:tblGrid><w:gridCol w:w="4000"/><w:gridCol w:w="4000"/></w:tblGrid>
                              <w:tr>
                                <w:tc><w:tcPr><w:shd w:fill="EFECE6"/></w:tcPr><w:p><w:r><w:t>Колонка 1</w:t></w:r></w:p></w:tc>
                                <w:tc><w:p><w:r><w:t>Значення 1</w:t></w:r></w:p></w:tc>
                              </w:tr>
                            </w:tbl>
                          </w:body>
                        </w:document>""".toByteArray()
                )
            )
        )

        val html = WordHeavyHtmlEngine.buildWordDocumentHtml(docxFile, File(dir, "media_word"))
        assertTrue(html.contains("<h1"))
        assertTrue(html.contains("Головний Заголовок</span></h1>"))
        assertTrue(html.contains("font-size:18.0pt"))
        assertTrue(html.contains("font-weight:700"))
        assertTrue(html.contains("#2E6B4F"))
        assertTrue(html.contains("font-style:italic"))
        assertTrue(html.contains("1."))
        assertTrue(html.contains("Пункт списку"))
        assertTrue(html.contains("<table class=\"doc-table\">"))
        assertTrue(html.contains("background-color:#EFECE6"))
        assertTrue(html.contains("Колонка 1"))
    }

    @Test
    fun `word heavy html engine renders vMerge rowspan footnotes AlternateContent oMath and default Normal style`() {
        val dir = tempFolder.newFolder("word_heavy_advanced")
        val docxFile = File(dir, "advanced.docx")
        docxFile.writeBytes(
            buildZipBytes(
                mapOf(
                    "word/styles.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                          <w:style w:type="paragraph" w:default="1" w:styleId="NormalUA">
                            <w:name w:val="NormalUA"/>
                            <w:rPr><w:sz w:val="26"/><w:color w:val="1B2A4A"/></w:rPr>
                          </w:style>
                        </w:styles>""".toByteArray(),
                    "word/footnotes.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <w:footnotes xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                          <w:footnote w:id="1">
                            <w:p><w:r><w:t>Примітка з виноски</w:t></w:r></w:p>
                          </w:footnote>
                        </w:footnotes>""".toByteArray(),
                    "word/document.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                                    xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006"
                                    xmlns:m="http://schemas.openxmlformats.org/officeDocument/2006/math">
                          <w:body>
                            <w:p>
                              <w:r><w:t>Успадкований абзац</w:t></w:r>
                              <m:oMath><m:r><m:t>E=mc^2</m:t></m:r></m:oMath>
                            </w:p>
                            <mc:AlternateContent>
                              <mc:Choice Requires="wps"><w:p><w:r><w:t>Вибраний блок</w:t></w:r></w:p></mc:Choice>
                              <mc:Fallback><w:p><w:r><w:t>SKIPPED_FALLBACK_WORD</w:t></w:r></w:p></mc:Fallback>
                            </mc:AlternateContent>
                            <w:tbl>
                              <w:tblPr>
                                <w:tblBorders>
                                  <w:top w:val="none"/><w:left w:val="none"/><w:bottom w:val="none"/><w:right w:val="none"/>
                                  <w:insideH w:val="none"/><w:insideV w:val="none"/>
                                </w:tblBorders>
                              </w:tblPr>
                              <w:tblGrid><w:gridCol w:w="3000"/><w:gridCol w:w="3000"/></w:tblGrid>
                              <w:tr>
                                <w:tc><w:tcPr><w:vMerge w:val="restart"/></w:tcPr><w:p><w:r><w:t>Об'єднана</w:t></w:r></w:p></w:tc>
                                <w:tc><w:p><w:r><w:t>Ряд 1</w:t></w:r></w:p></w:tc>
                              </w:tr>
                              <w:tr>
                                <w:tc><w:tcPr><w:vMerge/></w:tcPr><w:p/></w:tc>
                                <w:tc><w:p><w:r><w:t>Ряд 2</w:t></w:r></w:p></w:tc>
                              </w:tr>
                            </w:tbl>
                          </w:body>
                        </w:document>""".toByteArray()
                )
            )
        )

        val html = WordHeavyHtmlEngine.buildWordDocumentHtml(docxFile, File(dir, "media_word_adv"))
        assertTrue(html.contains("#1B2A4A"))
        assertTrue(html.contains("Успадкований абзац"))
        assertTrue(html.contains("E=mc^2"))
        assertTrue(html.contains("Вибраний блок"))
        assertFalse(html.contains("SKIPPED_FALLBACK_WORD"))
        assertTrue(html.contains("rowspan=\"2\""))
        assertTrue(html.contains("Примітка з виноски"))
    }

    @Test
    fun `pptx heavy html engine renders pic placeholder inheritance tableStyles noFill gradients and pie charts`() {
        val fakePng = ByteArray(128).apply {
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 7).copyInto(this)
        }
        val dir = tempFolder.newFolder("pptx_heavy_advanced")
        val pptxFile = File(dir, "rich_deck.pptx")
        pptxFile.writeBytes(
            buildZipBytes(
                mapOf(
                    "ppt/presentation.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                          <p:sldIdLst><p:sldId id="256" r:id="rIdS1"/></p:sldIdLst>
                          <p:sldSz cx="12192000" cy="6858000"/>
                        </p:presentation>""".toByteArray(),
                    "ppt/_rels/presentation.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rIdS1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/>
                          <Relationship Id="rIdTheme" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/>
                        </Relationships>""".toByteArray(),
                    "ppt/theme/theme1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                          <a:themeElements><a:clrScheme name="T">
                            <a:dk1><a:srgbClr val="111111"/></a:dk1>
                            <a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
                            <a:accent1><a:srgbClr val="1F5E8C"/></a:accent1>
                          </a:clrScheme></a:themeElements>
                        </a:theme>""".toByteArray(),
                    "ppt/tableStyles.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <a:tblStyleLst xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                          <a:tblStyle styleId="{TEST-TBL-STYLE}">
                            <a:firstRow>
                              <a:tcStyle><a:fill><a:solidFill><a:srgbClr val="2E6B4F"/></a:solidFill></a:fill></a:tcStyle>
                            </a:firstRow>
                          </a:tblStyle>
                        </a:tblStyleLst>""".toByteArray(),
                    "ppt/slideLayouts/slideLayout1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:sldLayout xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                     xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                          <p:cSld><p:spTree>
                            <p:pic>
                              <p:nvPicPr><p:nvPr><p:ph type="pic" idx="2"/></p:nvPr></p:nvPicPr>
                              <p:spPr><a:xfrm><a:off x="635000" y="635000"/><a:ext cx="3810000" cy="2540000"/></a:xfrm></p:spPr>
                            </p:pic>
                          </p:spTree></p:cSld>
                        </p:sldLayout>""".toByteArray(),
                    "ppt/charts/chart1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <c:chartSpace xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart">
                          <c:chart><c:plotArea><c:pieChart>
                            <c:ser>
                              <c:cat><c:strRef><c:strCache><c:pt idx="0"><c:v>Q1</c:v></c:pt><c:pt idx="1"><c:v>Q2</c:v></c:pt></c:strCache></c:strRef></c:cat>
                              <c:val><c:numRef><c:numCache><c:pt idx="0"><c:v>40</c:v></c:pt><c:pt idx="1"><c:v>60</c:v></c:pt></c:numCache></c:numRef></c:val>
                            </c:ser>
                          </c:pieChart></c:plotArea></c:chart>
                        </c:chartSpace>""".toByteArray(),
                    "ppt/slides/_rels/slide1.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rIdLayout" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
                          <Relationship Id="rIdPhoto" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/photo.png"/>
                          <Relationship Id="rIdChart" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart" Target="../charts/chart1.xml"/>
                        </Relationships>""".toByteArray(),
                    "ppt/media/photo.png" to fakePng,
                    "ppt/slides/slide1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                        <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                               xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                               xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                               xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart"
                               xmlns:m="http://schemas.openxmlformats.org/officeDocument/2006/math">
                          <p:cSld><p:spTree>
                            <p:pic>
                              <p:nvPicPr><p:nvPr><p:ph type="pic" idx="2"/></p:nvPr></p:nvPicPr>
                              <p:blipFill><a:blip r:embed="rIdPhoto"/></p:blipFill>
                              <p:spPr/>
                            </p:pic>
                            <p:sp>
                              <p:spPr>
                                <a:xfrm><a:off x="5080000" y="635000"/><a:ext cx="3810000" cy="1270000"/></a:xfrm>
                                <a:prstGeom prst="chevron"/>
                                <a:gradFill><a:gsLst>
                                  <a:gs pos="0"><a:srgbClr val="112233"/></a:gs>
                                  <a:gs pos="100000"><a:srgbClr val="445566"/></a:gs>
                                </a:gsLst></a:gradFill>
                              </p:spPr>
                              <p:txBody><a:p><m:oMath><m:r><m:t>x^2+y^2</m:t></m:r></m:oMath></a:p></p:txBody>
                            </p:sp>
                            <p:graphicFrame>
                              <p:xfrm><a:off x="635000" y="3810000"/><a:ext cx="5080000" cy="1905000"/></p:xfrm>
                              <a:graphic><a:graphicData>
                                <a:tbl>
                                  <a:tblPr firstRow="1"><a:tableStyleId>{TEST-TBL-STYLE}</a:tableStyleId></a:tblPr>
                                  <a:tblGrid><a:gridCol w="2540000"/><a:gridCol w="2540000"/></a:tblGrid>
                                  <a:tr h="508000">
                                    <a:tc><a:txBody><a:p><a:r><a:t>H1</a:t></a:r></a:p></a:txBody></a:tc>
                                    <a:tc><a:tcPr><a:noFill/><a:lnL><a:noFill/></a:lnL></a:tcPr><a:txBody><a:p><a:r><a:t>Transparent</a:t></a:r></a:p></a:txBody></a:tc>
                                  </a:tr>
                                </a:tbl>
                              </a:graphicData></a:graphic>
                            </p:graphicFrame>
                            <p:graphicFrame>
                              <p:xfrm><a:off x="6350000" y="2540000"/><a:ext cx="5080000" cy="3175000"/></p:xfrm>
                              <a:graphic><a:graphicData><c:chart r:id="rIdChart"/></a:graphicData></a:graphic>
                            </p:graphicFrame>
                          </p:spTree></p:cSld>
                        </p:sld>""".toByteArray()
                )
            )
        )

        val html = PptxHeavyHtmlEngine.buildPresentationHtml(pptxFile, File(dir, "media_adv"))
        assertTrue("Picture placeholder should inherit xfrm from slideLayout", html.contains("left:50.00px;top:50.00px;width:300.00px;height:200.00px;"))
        assertTrue(html.contains("<linearGradient"))
        assertTrue(html.contains("x^2+y^2"))
        assertTrue(html.contains("background:#2E6B4F"))
        assertTrue(html.contains("background:transparent"))
        assertTrue(html.contains("border-left:none"))
        assertTrue("Pie chart SVG arc path should be rendered", html.contains("<path d=\"M 120.0,110.0"))
        assertTrue(html.contains("Q1 (40%)"))
    }

    @Test
    fun `apache poi xls engine reads binary xls with formulas cached values named ranges dates and widths`() {
        val dir = tempFolder.newFolder("poi_xls_dir")
        val xlsFile = File(dir, "budget.xls")
        org.apache.poi.hssf.usermodel.HSSFWorkbook().use { wb ->
            val sheet = wb.createSheet("Бюджет")
            sheet.setColumnWidth(0, 20 * 256)
            val r0 = sheet.createRow(0)
            r0.createCell(0).setCellValue("Стаття")
            r0.createCell(1).setCellValue("Сума")
            r0.createCell(2).setCellValue("Разом")
            r0.createCell(3).setCellValue("Дата")
            val r1 = sheet.createRow(1)
            r1.createCell(0).setCellValue(100.0)
            r1.createCell(1).setCellValue(250.0)
            r1.createCell(2).cellFormula = "SUM(A2:B2)"

            val dateStyle = wb.createCellStyle()
            dateStyle.dataFormat = wb.creationHelper.createDataFormat().getFormat("yyyy-mm-dd")
            val cal = java.util.Calendar.getInstance().apply {
                set(2026, java.util.Calendar.MARCH, 15, 0, 0, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            val dateCell = r1.createCell(3)
            dateCell.setCellValue(cal.time)
            dateCell.cellStyle = dateStyle

            val named = wb.createName()
            named.nameName = "BudgetAmounts"
            named.refersToFormula = "'Бюджет'!\$A\$2:\$B\$2"

            val r2 = sheet.createRow(2)
            r2.createCell(0).setCellValue(50.0)
            r2.createCell(1).setCellValue(50.0)
            r2.createCell(2).cellFormula = "SUM(BudgetAmounts)"

            xlsFile.outputStream().use { out -> wb.write(out) }
        }

        val parsed = LegacyAndArchiveFormatEngine.readLegacyXls(xlsFile)
        val sheet = parsed.sheets.first()
        assertEquals("Бюджет", sheet.name)
        assertEquals("Стаття", sheet.rows[0][0])
        assertEquals("=SUM(A2:B2)", sheet.rows[1][2])
        assertEquals("350", sheet.cachedValues["1:2"])
        assertEquals("=SUM(A2:B2)", sheet.cellFormulas["1:2"])
        assertEquals("2026-03-15", sheet.rows[1][3])
        assertTrue(parsed.namedRanges.containsKey("BudgetAmounts"))
        assertTrue((sheet.colWidthsPx[0] ?: 0) > 100)
        assertEquals("350", ExcelProEngine.evaluateCell(sheet.rows[1][2], sheet, parsed))
        assertEquals("350", ExcelProEngine.evaluateCell(sheet.rows[2][2], sheet, parsed))
    }

    @Test
    fun `readXlsx expands shared formulas definedNames serial dates colWidths and native pivot tables`() {
        val xlsxBytes = buildZipBytes(
            mapOf(
                "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                              xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets>
                        <sheet name="Sales" sheetId="1" r:id="rIdS1"/>
                        <sheet name="PivotView" sheetId="2" r:id="rIdS2"/>
                      </sheets>
                      <definedNames>
                        <definedName name="SalesRevenue">Sales!${'$'}B${'$'}2:${'$'}B${'$'}4</definedName>
                      </definedNames>
                    </workbook>""".toByteArray(),
                "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdS1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                      <Relationship Id="rIdS2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
                    </Relationships>""".toByteArray(),
                "xl/styles.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <cellXfs count="2">
                        <xf numFmtId="0"/>
                        <xf numFmtId="14"/>
                      </cellXfs>
                    </styleSheet>""".toByteArray(),
                "xl/sharedStrings.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="4" uniqueCount="4">
                      <si><t>Region</t></si>
                      <si><t>North</t></si>
                      <si><t>South</t></si>
                      <si><t>Date</t></si>
                    </sst>""".toByteArray(),
                "xl/worksheets/sheet1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <cols>
                        <col min="1" max="1" width="18" customWidth="1"/>
                      </cols>
                      <sheetData>
                        <row r="1">
                          <c r="A1" t="s"><v>0</v></c>
                          <c r="B1"><v>Revenue</v></c>
                          <c r="C1"><v>Bonus</v></c>
                          <c r="D1" t="s"><v>3</v></c>
                        </row>
                        <row r="2">
                          <c r="A2" t="s"><v>1</v></c>
                          <c r="B2"><v>100</v></c>
                          <c r="C2"><f t="shared" si="1" ref="C2:C4">B2*0.1</f><v>10</v></c>
                          <c r="D2" s="1"><v>46096</v></c>
                        </row>
                        <row r="3">
                          <c r="A3" t="s"><v>2</v></c>
                          <c r="B3"><v>200</v></c>
                          <c r="C3"><f t="shared" si="1"/><v>20</v></c>
                        </row>
                        <row r="4">
                          <c r="A4" t="s"><v>1</v></c>
                          <c r="B4"><v>300</v></c>
                          <c r="C4"><f t="shared" si="1"/><v>30</v></c>
                          <c r="D4"><f>SUM(SalesRevenue)</f><v>600</v></c>
                        </row>
                      </sheetData>
                    </worksheet>""".toByteArray(),
                "xl/worksheets/sheet2.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData/>
                    </worksheet>""".toByteArray(),
                "xl/worksheets/_rels/sheet2.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdPt1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/pivotTable" Target="../pivotTables/pivotTable1.xml"/>
                    </Relationships>""".toByteArray(),
                "xl/pivotTables/pivotTable1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <pivotTableDefinition xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                                          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                                          name="RegionalPivot" cacheId="1">
                      <location ref="A1:B4" firstHeaderRow="1" firstDataRow="1" firstDataCol="1"/>
                      <pivotFields count="2">
                        <pivotField axis="axisRow"/>
                        <pivotField dataField="1"/>
                      </pivotFields>
                      <rowFields count="1"><field x="0"/></rowFields>
                      <dataFields count="1"><dataField name="Sum of Revenue" fld="1" subtotal="sum"/></dataFields>
                    </pivotTableDefinition>""".toByteArray(),
                "xl/pivotTables/_rels/pivotTable1.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdCache1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/pivotCacheDefinition" Target="../pivotCache/pivotCacheDefinition1.xml"/>
                    </Relationships>""".toByteArray(),
                "xl/pivotCache/pivotCacheDefinition1.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                    <pivotCacheDefinition xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <cacheSource type="worksheet">
                        <worksheetSource ref="A1:C4" sheet="Sales"/>
                      </cacheSource>
                      <cacheFields count="3">
                        <cacheField name="Region"/>
                        <cacheField name="Revenue"/>
                        <cacheField name="Bonus"/>
                      </cacheFields>
                    </pivotCacheDefinition>""".toByteArray()
            )
        )

        val wb = OfficeDocumentEngine.readXlsx(ByteArrayInputStream(xlsxBytes))
        val sales = wb.sheets[0]
        val pivotSheet = wb.sheets[1]

        assertTrue((sales.colWidthsPx[0] ?: 0) > 100)
        assertEquals("=B2*0.1", sales.rows[1][2])
        assertEquals("=B3*0.1", sales.rows[2][2])
        assertEquals("=B4*0.1", sales.rows[3][2])
        assertEquals("2026-03-15", sales.rows[1][3])
        assertEquals("600", ExcelProEngine.evaluateCell(sales.rows[3][3], sales, wb))
        assertEquals("30", ExcelProEngine.evaluateCell(sales.rows[3][2], sales, wb))

        assertEquals(1, pivotSheet.pivotTables.size)
        val ptMeta = pivotSheet.pivotTables[0]
        assertEquals("RegionalPivot", ptMeta.name)
        assertEquals("Sales", ptMeta.sourceSheet)
        assertEquals("Sales!A1:C4", ptMeta.sourceRef)
        assertEquals(listOf("Region"), ptMeta.rowFields)
        assertTrue("Empty XLSX pivot sheet should materialize rows from source", pivotSheet.rows.isNotEmpty())
        assertTrue(pivotSheet.rows.flatten().any { it == "North" })
        assertTrue(pivotSheet.rows.flatten().any { it == "400" })
    }

    @Test
    fun `excel pro engine evaluates heavy formulas navigation targets and block jumps`() {
        val salesSheet = SheetData(
            name = "Data",
            rows = listOf(
                listOf("Dept", "Score", "Date"),
                listOf("Eng", "90", "2026-01-15"),
                listOf("Eng", "70", "2026-02-20"),
                listOf("Sales", "85", "2026-03-10"),
                listOf("", "", ""),
                listOf("Total", "245", "")
            ),
            cachedValues = mapOf("0:3" to "EXT_OK")
        )
        val wb = WorkbookData(
            sheets = listOf(salesSheet),
            namedRanges = mapOf("SCORES" to "Data!\$B\$2:\$B\$4")
        )

        val cache = ExcelProEngine.precomputeSheetCache(salesSheet, wb)
        val mutableCache = cache.toMutableMap()
        assertEquals("245", ExcelProEngine.evaluateCell("=SUM(SCORES)", salesSheet, wb, 0, 0, 0, mutableCache))
        assertEquals("80", ExcelProEngine.evaluateCell("=AVERAGEIFS(B2:B4, A2:A4, \"Eng\")", salesSheet, wb))
        assertEquals("90", ExcelProEngine.evaluateCell("=MAXIFS(B2:B4, A2:A4, \"Eng\")", salesSheet, wb))
        assertEquals("70", ExcelProEngine.evaluateCell("=MINIFS(B2:B4, A2:A4, \"Eng\")", salesSheet, wb))
        assertEquals("245", ExcelProEngine.evaluateCell("=SUBTOTAL(9, B2:B4)", salesSheet, wb))
        assertEquals("2026-03-31", ExcelProEngine.evaluateCell("=EOMONTH(\"2026-02-10\", 1)", salesSheet, wb))
        assertEquals("60", ExcelProEngine.evaluateCell("=DATEDIF(\"2026-01-01\", \"2026-03-02\", \"D\")", salesSheet, wb))
        assertEquals("EXT_OK", ExcelProEngine.evaluateCell("=XIRR(B2:B4, C2:C4)", salesSheet, wb, 0, 0, 3))

        val namedNav = ExcelProEngine.resolveNavigationTarget("SCORES", wb, 0)
        assertNotNull(namedNav)
        assertEquals(0, namedNav!!.sheetIndex)
        assertEquals(1, namedNav.row)
        assertEquals(1, namedNav.col)

        val (downR, downC) = ExcelProEngine.findNextNonEmptyCell(salesSheet, 0, 0, dRow = 1, dCol = 0)
        assertEquals(3, downR)
        assertEquals(0, downC)
        val (jumpGapR, _) = ExcelProEngine.findNextNonEmptyCell(salesSheet, 3, 0, dRow = 1, dCol = 0)
        assertEquals(5, jumpGapR)

        val matches = ExcelProEngine.findMatchingCells(salesSheet, wb, "Sales", cache)
        assertTrue(matches.any { it.first == 3 && it.second == 0 })
    }
}
