package com.example.engine.export

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Offline ECMA-376 OOXML (.docx) and plain-text (.txt) exporter built with Android ZipOutputStream.
 * Zero Apache POI / java.awt / docx4j compatibility risks.
 * Full Arabic / Hebrew RTL support via `<w:bidi/>`, `<w:rtl/>`, right alignment, and complex-script fonts.
 */
object DocxExporter {

  data class TextPage(val title: String, val body: String)

  fun writePlainText(outputFile: File, pages: List<TextPage>, includePageBreaks: Boolean = true) {
    outputFile.parentFile?.mkdirs()
    val content = buildString {
      pages.forEachIndexed { idx, page ->
        if (includePageBreaks && idx > 0) append("\n\n--- Page ${idx + 1} ---\n\n")
        if (page.title.isNotBlank()) append(page.title.trim()).append("\n")
        append(page.body.trim())
      }
    }
    outputFile.writeText(content, Charsets.UTF_8)
  }

  /** Creates a standards-compliant OOXML .docx archive with automatic Arabic RTL paragraph direction. */
  fun writeDocx(outputFile: File, documentTitle: String, pages: List<TextPage>) {
    outputFile.parentFile?.mkdirs()
    val temp = File(outputFile.parentFile, ".tmp_${outputFile.name}")

    val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/word/settings.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml"/>
</Types>"""

    val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    val docRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/settings" Target="settings.xml"/>
</Relationships>"""

    val styles = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:rPr>
      <w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Arial"/>
      <w:sz w:val="22"/>
      <w:szCs w:val="22"/>
    </w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:rPr>
      <w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Arial"/>
      <w:b/><w:bCs/>
      <w:sz w:val="32"/><w:szCs w:val="32"/>
      <w:color w:val="0D4F4F"/>
    </w:rPr>
  </w:style>
</w:styles>"""

    val settings = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:defaultTabStop w:val="720"/>
</w:settings>"""

    val docHasRtl = hasRtlScript(documentTitle) || pages.any { hasRtlScript(it.body) }
    val bodyXml = buildString {
      append(buildParagraphXml(documentTitle, styleId = "Heading1", forceRtl = hasRtlScript(documentTitle)))
      pages.forEachIndexed { idx, page ->
        if (idx > 0) {
          append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        }
        val lines = page.body.split("\n")
        if (page.body.isBlank()) {
          append("""<w:p><w:r><w:t xml:space="preserve">(No transcript entered for Page ${idx + 1})</w:t></w:r></w:p>""")
        } else {
          lines.forEach { line ->
            if (line.isBlank()) {
              append("""<w:p/>""")
            } else {
              val rtl = hasRtlScript(line)
              append(buildParagraphXml(line, styleId = null, forceRtl = rtl))
            }
          }
        }
      }
      // A4 portrait page size in twips (210x297 mm -> 11906 x 16838 twips)
      val bidiSect = if (docHasRtl) "<w:bidi/>" else ""
      append("""<w:sectPr>$bidiSect<w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr>""")
    }

    val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>$bodyXml</w:body>
</w:document>"""

    ZipOutputStream(FileOutputStream(temp)).use { zip ->
      putEntry(zip, "[Content_Types].xml", contentTypes)
      putEntry(zip, "_rels/.rels", rootRels)
      putEntry(zip, "word/_rels/document.xml.rels", docRels)
      putEntry(zip, "word/styles.xml", styles)
      putEntry(zip, "word/settings.xml", settings)
      putEntry(zip, "word/document.xml", documentXml)
    }

    if (outputFile.exists()) outputFile.delete()
    if (!temp.renameTo(outputFile)) {
      temp.copyTo(outputFile, overwrite = true)
      temp.delete()
    }
  }

  /**
   * Builds a single OOXML `<w:p>` paragraph with automatic BiDi / RTL properties
   * when Arabic or other RTL script characters are detected.
   */
  internal fun buildParagraphXml(text: String, styleId: String?, forceRtl: Boolean): String {
    val safe = xmlEscape(text)
    val pPr = buildString {
      if (styleId != null) append("""<w:pStyle w:val="$styleId"/>""")
      if (forceRtl) append("""<w:bidi/><w:jc w:val="right"/>""")
    }
    val pPrXml = if (pPr.isNotEmpty()) "<w:pPr>$pPr</w:pPr>" else ""
    val rPrXml = if (forceRtl) """<w:rPr><w:rFonts w:cs="Arial"/><w:rtl/></w:rPr>""" else ""
    return """<w:p>$pPrXml<w:r>$rPrXml<w:t xml:space="preserve">$safe</w:t></w:r></w:p>"""
  }

  /** Returns true if [text] contains Arabic, Persian, Urdu, Syriac, or Hebrew RTL script characters. */
  internal fun hasRtlScript(text: String): Boolean {
    for (ch in text) {
      val code = ch.code
      if (code in 0x0590..0x05FF || // Hebrew
        code in 0x0600..0x06FF ||   // Arabic
        code in 0x0750..0x077F ||   // Arabic Supplement
        code in 0x08A0..0x08FF ||   // Arabic Extended-A
        code in 0xFB50..0xFDFF ||   // Arabic Presentation Forms-A
        code in 0xFE70..0xFEFF      // Arabic Presentation Forms-B
      ) {
        return true
      }
    }
    return false
  }

  private fun putEntry(zip: ZipOutputStream, name: String, content: String) {
    zip.putNextEntry(ZipEntry(name))
    zip.write(content.toByteArray(Charsets.UTF_8))
    zip.closeEntry()
  }

  private fun xmlEscape(s: String): String =
    s.replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")
      .replace("'", "&apos;")
      .replace(Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]"), "")
}
