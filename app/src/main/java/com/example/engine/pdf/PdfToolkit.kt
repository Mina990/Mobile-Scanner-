package com.example.engine.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.core.model.PdfInspection
import com.example.core.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets

/**
 * Offline PDF engine wrapper using Android PdfRenderer for display/rendering plus
 * non-destructive structural marker inspection and smoke-test validation.
 */
object PdfToolkit {

  suspend fun inspectPdf(file: File, storage: StorageManager): PdfInspection =
    withContext(Dispatchers.IO) {
      val sha = storage.sha256Of(file)
      // Scan bounded sample (up to 4 MB) for standard PDF dictionary tokens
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
      val isEncrypted = text.contains("/Encrypt")
      val hasAcroForm = text.contains("/AcroForm")
      val hasXfa = text.contains("/XFA")
      val hasOutlines = text.contains("/Outlines")
      val hasAnnotations = text.contains("/Annots")
      val hasJpx = text.contains("/JPXDecode")

      var pageCount = 0
      var wPt = 0f
      var hPt = 0f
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

      val warnings = buildList {
        if (isEncrypted) add("Encrypted PDF detected. Password decryption is gated behind Phase 8 PdfBox-Android verification.")
        if (hasXfa) add("XFA form detected. Dynamic XFA evaluation/editing is unsupported in v1.")
        if (hasAcroForm) add("AcroForm fields detected. PdfRenderer displays static appearance streams only (no interactive editing).")
        if (hasJpx) add("JPX/JPEG2000 stream detected. Some images may not render without an audited local JPX decoder.")
        if (hasOutlines) add("Bookmarks/outlines detected. Structural merge/split preserves outlines only via a Phase 8 structural engine; never drop silently.")
        if (hasAnnotations) add("Existing PDF annotations detected. Preserve or warn explicitly before modifying.")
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

  /** Renders a single PDF page cleanly on a white background, never caching all pages in RAM. */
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

  /** Reopens generated PDF using PdfRenderer to confirm structural validity (PRD Section 10.5). */
  suspend fun validatePdfReadable(file: File): Int = withContext(Dispatchers.IO) {
    if (!file.exists() || file.length() < 64L) return@withContext 0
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
}
