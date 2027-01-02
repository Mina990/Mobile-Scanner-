package com.example

import com.example.engine.export.DocxExporter
import com.example.engine.pdf.PdfToolkit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2FixesUnitTest {

  @Test
  fun docxExporter_detectsArabicRtlAndWritesBidiOoxml() {
    assertTrue(DocxExporter.hasRtlScript("مرحبا بكم في ClearScan"))
    assertFalse(DocxExporter.hasRtlScript("Hello World 2027"))

    val arabicP = DocxExporter.buildParagraphXml("تقرير الفحص", styleId = null, forceRtl = true)
    assertTrue(arabicP.contains("<w:bidi/>"))
    assertTrue(arabicP.contains("""<w:jc w:val="right"/>"""))
    assertTrue(arabicP.contains("<w:rtl/>"))

    val englishP = DocxExporter.buildParagraphXml("Scan Report", styleId = null, forceRtl = false)
    assertFalse(englishP.contains("<w:bidi/>"))
    assertFalse(englishP.contains("<w:rtl/>"))

    val tmp = File.createTempFile("clearscan_rtl_", ".docx")
    try {
      DocxExporter.writeDocx(
        tmp,
        documentTitle = "وثيقة مسح",
        pages = listOf(
          DocxExporter.TextPage("Page 1", "سطر عربي أول\nSecond English Line"),
        ),
      )
      ZipFile(tmp).use { zip ->
        val docXml = zip.getInputStream(zip.getEntry("word/document.xml")).bufferedReader(Charsets.UTF_8).readText()
        val stylesXml = zip.getInputStream(zip.getEntry("word/styles.xml")).bufferedReader(Charsets.UTF_8).readText()
        assertTrue(docXml.contains("سطر عربي أول"))
        assertTrue(docXml.contains("<w:bidi/>"))
        assertTrue(docXml.contains("Second English Line"))
        assertTrue(stylesXml.contains("""w:cs="Arial""""))
      }
    } finally {
      tmp.delete()
    }
  }

  @Test
  fun pdfToolkit_hasNonAsciiText_distinguishesArabicAndAscii() {
    assertFalse(PdfToolkit.hasNonAsciiText(listOf("Invoice #104", "Total: $42.00")))
    assertTrue(PdfToolkit.hasNonAsciiText(listOf("Invoice #104", "فاتورة رقم 104")))
  }

  @Test
  fun pdfToolkit_embedsRealUnicodeArabicAndEnglishSearchableLayer() {
    val context = RuntimeEnvironment.getApplication()
    val srcPdf = File.createTempFile("cs_src_", ".pdf")
    val outPdf = File.createTempFile("cs_uni_", ".pdf")
    try {
      // Create a minimal valid 1-page blank PDF via PdfBox directly (safe on JVM without Bitmap)
      com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        doc.save(srcPdf)
      }

      kotlinx.coroutines.runBlocking {
        PdfToolkit.attachUnicodeSearchableTextLayer(
          context = context,
          sourcePdf = srcPdf,
          outputFile = outPdf,
          perPageLines = listOf(listOf("ClearScan OCR Test", "تقرير اختبار عربي")),
        )
        val extracted = PdfToolkit.extractEmbeddedTextByPage(outPdf)
        assertEquals(1, extracted.size)
        assertTrue("Expected English text in searchable PDF (got: ${extracted[0]})", extracted[0].contains("ClearScan OCR Test"))
        assertTrue("Expected Arabic Unicode codepoints in searchable PDF (got: ${extracted[0]})", DocxExporter.hasRtlScript(extracted[0]))
      }
    } finally {
      srcPdf.delete()
      outPdf.delete()
    }
  }
}
