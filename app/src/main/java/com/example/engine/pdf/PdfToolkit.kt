package com.example.engine.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.core.model.PdfInspection
import com.example.core.storage.StorageManager
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets

/**
 * Unified offline PDF engine:
 * - Android PdfRenderer for fast page-by-page raster display & PDF-to-Images export (PRD Section 10.1).
 * - PdfBox-Android 2.0.27.0 for structural Merge, Split, Reorder, Rotate, Headers/Footers,
 *   Page Numbering, Watermarks, and explicit AES-256 password encryption/decryption (PRD Section 10.2).
 */
object PdfToolkit {

  suspend fun inspectPdf(file: File, storage: StorageManager): PdfInspection =
    withContext(Dispatchers.IO) {
      val sha = storage.sha256Of(file)
      val sampleSize = file.length().coerceAtMost(4L * 1024L * 1024L).toInt()
      val buf = ByteArray(sampleSize)
      FileInputStream(file).use { input ->
        var readTotal = 0
        while (readTotal < sampleSize) {
          val r = input.read(buf, readTotal, sampleSize - readTotal)
          if (r <= 0) break
          readTotal += r
        }
      }
      val text = String(buf, StandardCharsets.ISO_8859_1)
      val hasJpx = text.contains("/JPXDecode")

      var isEncrypted = text.contains("/Encrypt")
      var hasAcroForm = text.contains("/AcroForm")
      var hasXfa = text.contains("/XFA")
      var hasOutlines = text.contains("/Outlines")
      var hasAnnotations = text.contains("/Annots")
      var pageCount = 0
      var wPt = 0f
      var hPt = 0f

      // Prefer real PdfBox-Android structural inspection
      runCatching {
        PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
          isEncrypted = doc.isEncrypted
          pageCount = doc.numberOfPages
          val catalog = doc.documentCatalog
          hasAcroForm = catalog.acroForm != null
          hasXfa = catalog.acroForm?.xfa != null
          hasOutlines = catalog.documentOutline != null
          if (pageCount > 0) {
            val p0 = doc.getPage(0)
            wPt = p0.mediaBox.width
            hPt = p0.mediaBox.height
            hasAnnotations = p0.annotations.isNotEmpty()
          }
        }
      }.onFailure {
        // If encrypted or malformed, try PdfRenderer metadata check when not encrypted
        if (!isEncrypted) {
          runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
              PdfRenderer(pfd).use { renderer ->
                pageCount = renderer.pageCount
                if (pageCount > 0) {
                  renderer.openPage(0).use { page ->
                    wPt = page.width.toFloat()
                    hPt = page.height.toFloat()
                  }
                }
              }
            }
          }
        }
      }

      val warnings = buildList {
        if (isEncrypted) add("Encrypted PDF detected. Unlock using its password via PdfBox-Android.")
        if (hasXfa) add("XFA form detected. Dynamic XFA evaluation/editing is unsupported in v1.")
        if (hasAcroForm) add("AcroForm fields detected. Display shows appearance streams; edit carefully.")
        if (hasJpx) add("JPX/JPEG2000 stream detected. PdfBox-Android requires an external JPX addon for some JPX images.")
        if (hasOutlines) add("Bookmarks/outlines detected. Structural merge/split preserves content without rasterizing.")
        if (hasAnnotations) add("Existing PDF annotations detected.")
      }

      PdfInspection(
        fileName = file.name,
        fileSizeBytes = file.length(),
        pageCount = pageCount,
        firstPageWidthPt = wPt,
        firstPageHeightPt = hPt,
        isEncrypted = isEncrypted,
        hasAcroForm = hasAcroForm,
        hasXfa = hasXfa,
        hasOutlines = hasOutlines,
        hasAnnotations = hasAnnotations,
        hasJpx = hasJpx,
        sha256 = sha,
        warnings = warnings,
      )
    }

  /**
   * Structural PDF merge using PdfBox-Android PDFMergerUtility (preserves vectors, fonts, and boxes).
   */
  suspend fun mergePdfsStructural(sources: List<File>, outputFile: File) = withContext(Dispatchers.IO) {
    val merger = PDFMergerUtility()
    sources.forEach { merger.addSource(it) }
    merger.destinationFileName = outputFile.absolutePath
    merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
  }

  /**
   * Structural PDF split: saves selected 0-based page indices into a new PDF without rasterizing.
   */
  suspend fun splitPdfStructural(source: File, pageIndicesZeroBased: List<Int>, outputFile: File) =
    withContext(Dispatchers.IO) {
      PDDocument.load(source, MemoryUsageSetting.setupTempFileOnly()).use { srcDoc ->
        PDDocument().use { dstDoc ->
          pageIndicesZeroBased.forEach { idx ->
            if (idx in 0 until srcDoc.numberOfPages) {
              dstDoc.importPage(srcDoc.getPage(idx))
            }
          }
          dstDoc.save(outputFile)
        }
      }
    }

  /**
   * Applies real AES-256 PDF password encryption using PdfBox-Android StandardProtectionPolicy.
   * Explicitly sets setPreferAES(true) and keyLength=256 (avoids PDFBox 2.0 default RC4-128!).
   */
  suspend fun encryptPdfAes256(
    source: File,
    outputFile: File,
    userPassword: String,
    ownerPassword: String = userPassword,
  ) = withContext(Dispatchers.IO) {
    PDDocument.load(source, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
      val permissions = AccessPermission().apply {
        setCanPrint(true)
        setCanExtractContent(false)
        setCanModify(false)
      }
      val policy = StandardProtectionPolicy(ownerPassword, userPassword, permissions).apply {
        encryptionKeyLength = 256
        isPreferAES = true
      }
      doc.protect(policy)
      doc.save(outputFile)
    }
  }

  /**
   * Structurally overlays watermark, header, footer, and page numbers onto an existing PDF without rasterizing.
   */
  suspend fun decoratePdfStructural(
    source: File,
    outputFile: File,
    watermarkText: String? = null,
    headerText: String? = null,
    footerText: String? = null,
    addPageNumbers: Boolean = false,
  ) = withContext(Dispatchers.IO) {
    PDDocument.load(source, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
      val total = doc.numberOfPages
      val font = PDType1Font.HELVETICA
      val boldFont = PDType1Font.HELVETICA_BOLD
      for (i in 0 until total) {
        val page = doc.getPage(i)
        val box = page.mediaBox
        val pw = box.width
        val ph = box.height
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
          if (!headerText.isNullOrBlank()) {
            cs.beginText()
            cs.setFont(font, 9f)
            cs.setNonStrokingColor(95, 105, 115)
            cs.newLineAtOffset(28f, ph - 22f)
            cs.showText(sanitizeAscii(headerText))
            cs.endText()
          }
          if (!footerText.isNullOrBlank()) {
            cs.beginText()
            cs.setFont(font, 9f)
            cs.setNonStrokingColor(95, 105, 115)
            cs.newLineAtOffset(28f, 16f)
            cs.showText(sanitizeAscii(footerText))
            cs.endText()
          }
          if (addPageNumbers) {
            val label = "Page ${i + 1} of $total"
            cs.beginText()
            cs.setFont(font, 9f)
            cs.setNonStrokingColor(95, 105, 115)
            cs.newLineAtOffset((pw - 76f).coerceAtLeast(28f), 16f)
            cs.showText(label)
            cs.endText()
          }
          if (!watermarkText.isNullOrBlank()) {
            val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.16f }
            cs.saveGraphicsState()
            cs.setGraphicsStateParameters(gs)
            cs.setNonStrokingColor(235, 110, 20)
            cs.beginText()
            cs.setFont(boldFont, (pw * 0.085f).coerceIn(28f, 56f))
            val m = Matrix.getRotateInstance(Math.toRadians(35.0), pw * 0.22f, ph * 0.38f)
            cs.setTextMatrix(m)
            cs.showText(sanitizeAscii(watermarkText))
            cs.endText()
            cs.restoreGraphicsState()
          }
        }
      }
      doc.save(outputFile)
    }
  }

  /** Renders a single PDF page cleanly on a white background using Android PdfRenderer. */
  suspend fun renderPdfPage(file: File, pageIndex: Int, targetMaxDim: Int = 1400): Bitmap? =
    withContext(Dispatchers.IO) {
      runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            if (pageIndex !in 0 until renderer.pageCount) return@withContext null
            renderer.openPage(pageIndex).use { page ->
              val scale = targetMaxDim.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
              val outW = (page.width * scale).toInt().coerceAtLeast(1)
              val outH = (page.height * scale).toInt().coerceAtLeast(1)
              val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
              bmp.eraseColor(Color.WHITE)
              page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              bmp
            }
          }
        }
      }.getOrNull()
    }

  /** Reopens generated PDF using PdfRenderer/PdfBox to confirm structural validity (PRD Section 10.5). */
  suspend fun validatePdfReadable(file: File): Int = withContext(Dispatchers.IO) {
    if (!file.exists() || file.length() < 64L) return@withContext 0
    val boxCount = runCatching {
      PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { it.numberOfPages }
    }.getOrDefault(0)
    if (boxCount > 0) return@withContext boxCount
    runCatching {
      ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer -> renderer.pageCount }
      }
    }.getOrDefault(0)
  }

  /** Exports selected PDF pages as JPEG or PNG images page-by-page without spiking memory. */
  suspend fun exportPdfToImages(
    sourcePdf: File,
    outputDir: File,
    storage: StorageManager,
    dpiScale: Float = 2.0f,
    asPng: Boolean = false,
  ): List<File> = withContext(Dispatchers.IO) {
    outputDir.mkdirs()
    val outputs = mutableListOf<File>()
    ParcelFileDescriptor.open(sourcePdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
      PdfRenderer(pfd).use { renderer ->
        for (i in 0 until renderer.pageCount) {
          renderer.openPage(i).use { page ->
            val outW = (page.width * dpiScale).toInt().coerceIn(300, 2600)
            val outH = (page.height * dpiScale).toInt().coerceIn(300, 3600)
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            val ext = if (asPng) "png" else "jpg"
            val file = File(outputDir, "${sourcePdf.nameWithoutExtension}_p${i + 1}.$ext")
            if (asPng) storage.saveBitmapPng(bmp, file) else storage.saveBitmapJpeg(bmp, file, 92)
            bmp.recycle()
            outputs.add(file)
          }
        }
      }
    }
    outputs
  }

  /**
   * Unlocks an encrypted PDF using the user-supplied password and writes an unencrypted copy.
   * Never persists or logs the password.
   */
  suspend fun decryptPdf(source: File, outputFile: File, password: String) =
    withContext(Dispatchers.IO) {
      PDDocument.load(source, password, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
        doc.isAllSecurityToBeRemoved = true
        doc.save(outputFile)
      }
    }

  /**
   * Extracts embedded selectable text per page from a digital PDF offline via PdfBox-Android.
   * Returns an empty string for pages containing only scanned raster images.
   */
  suspend fun extractEmbeddedTextByPage(sourcePdf: File): List<String> =
    withContext(Dispatchers.IO) {
      PDDocument.load(sourcePdf, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
        val stripper = PDFTextStripper()
        val total = doc.numberOfPages
        List(total) { idx ->
          stripper.startPage = idx + 1
          stripper.endPage = idx + 1
          runCatching { stripper.getText(doc).trim() }.getOrDefault("")
        }
      }
    }

  /**
   * Embeds a real searchable, selectable Unicode invisible text layer (`3 Tr`) onto each page
   * of [sourcePdf] using the bundled SIL OFL-1.1 `IBMPlexSansArabic-Regular.ttf` subsetted
   * Type0 font (supports Arabic + English/Latin in the same PDF).
   */
  suspend fun attachUnicodeSearchableTextLayer(
    context: Context,
    sourcePdf: File,
    outputFile: File,
    perPageLines: List<List<String>>,
  ) = withContext(Dispatchers.IO) {
    val temp = File(outputFile.parentFile ?: sourcePdf.parentFile, ".tmp_uni_${outputFile.name}")
    PDDocument.load(sourcePdf, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
      val unicodeFont = context.assets.open("fonts/IBMPlexSansArabic-Regular.ttf").use { stream ->
        PDType0Font.load(doc, stream, true)
      }
      val pageCount = doc.numberOfPages
      for (i in 0 until pageCount) {
        val lines = perPageLines.getOrNull(i).orEmpty()
          .map { filterEncodableText(unicodeFont, it) }
          .filter { it.isNotBlank() }
        if (lines.isEmpty()) continue

        val page = doc.getPage(i)
        val box = page.mediaBox
        val pw = box.width
        val ph = box.height
        val lineStep = ((ph * 0.90f) / lines.size.coerceAtLeast(1)).coerceIn(8f, 22f)
        val fontSize = (lineStep * 0.65f).coerceIn(6f, 13f)

        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
          cs.setRenderingMode(RenderingMode.NEITHER) // PDF 3 Tr — invisible selectable/searchable text
          cs.setFont(unicodeFont, fontSize)
          lines.forEachIndexed { lineIdx, line ->
            val y = (ph - 24f - (lineIdx + 1) * lineStep).coerceAtLeast(8f)
            cs.beginText()
            cs.newLineAtOffset(18f, y)
            runCatching { cs.showText(line) }
            cs.endText()
          }
        }
      }
      doc.save(temp)
    }
    if (outputFile.exists()) outputFile.delete()
    if (!temp.renameTo(outputFile)) {
      temp.copyTo(outputFile, overwrite = true)
      temp.delete()
    }
  }

  private fun filterEncodableText(font: PDType0Font, raw: String): String {
    val sb = StringBuilder(raw.length)
    var idx = 0
    while (idx < raw.length) {
      val cp = raw.codePointAt(idx)
      val charCount = Character.charCount(cp)
      val chStr = String(Character.toChars(cp))
      if (cp in 32..126 || cp >= 160) {
        val ok = runCatching {
          font.encode(chStr)
          true
        }.getOrDefault(false)
        if (ok) sb.append(chStr)
        else if (cp == 9) sb.append(' ')
      }
      idx += charCount
    }
    return sb.toString().trim()
  }

  /** Checks whether any string in [lines] contains non-ASCII Unicode (e.g., Arabic OCR text). */
  fun hasNonAsciiText(lines: Collection<String>): Boolean =
    lines.any { s -> s.any { it.code > 126 } }

  private fun sanitizeAscii(raw: String): String =
    raw.map { if (it.code in 32..126) it else ' ' }.joinToString("")
}
