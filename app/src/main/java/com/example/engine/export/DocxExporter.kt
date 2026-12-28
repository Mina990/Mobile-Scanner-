package com.example.engine.export

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Offline ECMA-376 OOXML (.docx) and plain-text (.txt) exporter built with Android ZipOutputStream.
 * Zero Apache POI / java.awt / docx4j compatibility risks.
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

  /** Creates a standards-compliant minimal OOXML .docx archive opening cleanly in Word / LibreOffice / Docs. */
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
    <w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="22"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:rPr><w:b/><w:sz w:val="32"/><w:color w:val="0D4F4F"/></w:rPr>
  </w:style>
</w:styles>"""

    val settings = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:defaultTabStop w:val="720"/>
</w:settings>"""

    val bodyXml = buildString {
      append("""<w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>${xmlEscape(documentTitle)}</w:t></w:r></w:p>""")
      pages.forEachIndexed { idx, page ->
        if (idx > 0) {
          append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        }
        val lines = page.body.split("\n")
        if (page.body.isBlank()) {
          append("""<w:p><w:r><w:t xml:space="preserve">(No transcript entered for Page ${idx + 1})</w:t></w:r></w:p>""")
        } else {
          lines.forEach { line ->
            val safe = xmlEscape(line)
            append("""<w:p><w:r><w:t xml:space="preserve">$safe</w:t></w:r></w:p>""")
          }
        }
      }
      // A4 portrait page size in twips (210x297 mm -> 11906 x 16838 twips)
      append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr>""")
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
