package com.example

import com.example.core.model.PdfPageSize
import com.example.engine.export.DocxExporter
import com.example.engine.pdf.PrecisionPdfWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class PhaseExportsUnitTest {

  @Test
  fun writePlainText_formatsMultiplePagesWithSeparator() {
    val file = File.createTempFile("clearscan_test_", ".txt")
    try {
      DocxExporter.writePlainText(
        outputFile = file,
        pages = listOf(
          DocxExporter.TextPage(title = "Page 1", body = "First line\nSecond line"),
          DocxExporter.TextPage(title = "Page 2", body = "Third line"),
        ),
      )
      val content = file.readText(Charsets.UTF_8)
      assertTrue(content.contains("Page 1\nFirst line\nSecond line"))
      assertTrue(content.contains("--- Page 2 ---"))
      assertTrue(content.contains("Page 2\nThird line"))
    } finally {
      file.delete()
    }
  }

  @Test
  fun writeDocx_createsValidOoxmlArchiveWithEscapedXml() {
    val file = File.createTempFile("clearscan_test_", ".docx")
    try {
      DocxExporter.writeDocx(
        outputFile = file,
        documentTitle = "R&D <Spec> \"v1\" 'Final'",
        pages = listOf(
          DocxExporter.TextPage(title = "Page 1", body = "Amount: 10 < 20 & 30 > 5"),
          DocxExporter.TextPage(title = "Page 2", body = "Second page"),
        ),
      )
      assertTrue("DOCX file must be non-empty", file.length() > 0L)
      ZipFile(file).use { zip ->
        val names = zip.entries().toList().map { it.name }.toSet()
        val required = setOf(
          "[Content_Types].xml",
          "_rels/.rels",
          "word/_rels/document.xml.rels",
          "word/styles.xml",
          "word/settings.xml",
          "word/document.xml",
        )
        assertEquals(required, names)

        val docXml = zip.getInputStream(zip.getEntry("word/document.xml")).bufferedReader(Charsets.UTF_8).readText()
        assertTrue(docXml.contains("R&amp;D &lt;Spec&gt; &quot;v1&quot; &apos;Final&apos;"))
        assertTrue(docXml.contains("Amount: 10 &lt; 20 &amp; 30 &gt; 5"))
        assertTrue(docXml.contains("""<w:br w:type="page"/>"""))
        assertTrue(docXml.contains("""w:pgSz w:w="11906" w:h="16838""""))
        assertFalse(docXml.contains("Amount: 10 < 20"))
      }
    } finally {
      file.delete()
    }
  }

  @Test
  fun writeCalibrationSheetPdf_hasExactFloatA4MediaBoxAndTwoMirroredPages() {
    val file = File.createTempFile("clearscan_cal_", ".pdf")
    try {
      PrecisionPdfWriter.writeCalibrationSheetPdf(file, PdfPageSize.A4)
      val pdfText = file.readText(Charsets.ISO_8859_1)
      assertTrue("Must start with %PDF-1.4", pdfText.startsWith("%PDF-1.4"))
      assertTrue("Must end with %%EOF", pdfText.trimEnd().endsWith("%%EOF"))
      assertTrue("Must contain exact floating-point A4 MediaBox", pdfText.contains("[0 0 595.2756 841.8898]"))
      assertTrue("Must contain exactly 2 pages", pdfText.contains("/Count 2"))
      assertTrue("Must include 100.0 mm horizontal ruler", pdfText.contains("Exact 100.0 mm Horizontal Reference Ruler"))
      assertTrue("Must include 100.0 mm vertical ruler", pdfText.contains("Exact 100.0 mm Vertical Ruler"))
      assertTrue("Must include ID-1 Front target", pdfText.contains("ID-1 FRONT TARGET"))
      assertTrue("Must include ID-1 Back mirror target", pdfText.contains("ID-1 BACK MIRROR"))
    } finally {
      file.delete()
    }
  }
}
