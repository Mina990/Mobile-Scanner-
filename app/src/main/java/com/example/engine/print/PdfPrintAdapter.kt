package com.example.engine.print

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Android Print Framework integration using PrintManager + PrintDocumentAdapter.
 * Hands the exact PDF stream directly to the user's selected Print Service (Actual Size / 100% friendly).
 */
object PrintHelper {

  fun printPdf(
    context: Context,
    pdfFile: File,
    jobName: String,
    pageSize: com.example.core.model.PdfPageSize = com.example.core.model.PdfPageSize.A4,
    isLandscape: Boolean = false,
    grayscale: Boolean = false,
    forceDuplex: Boolean = false,
    pageCount: Int = PrintDocumentInfo.PAGE_COUNT_UNKNOWN,
  ) {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val baseMedia = when (pageSize) {
      com.example.core.model.PdfPageSize.A3 -> PrintAttributes.MediaSize.ISO_A3
      com.example.core.model.PdfPageSize.A5 -> PrintAttributes.MediaSize.ISO_A5
      com.example.core.model.PdfPageSize.A6 -> PrintAttributes.MediaSize.ISO_A6
      com.example.core.model.PdfPageSize.LETTER -> PrintAttributes.MediaSize.NA_LETTER
      com.example.core.model.PdfPageSize.LEGAL -> PrintAttributes.MediaSize.NA_LEGAL
      com.example.core.model.PdfPageSize.PHOTO_4X6 -> PrintAttributes.MediaSize.NA_INDEX_4X6
      else -> PrintAttributes.MediaSize.ISO_A4
    }
    val media = if (isLandscape) baseMedia.asLandscape() else baseMedia.asPortrait()
    val attrBuilder = PrintAttributes.Builder()
      .setMediaSize(media)
      .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
      .setColorMode(if (grayscale) PrintAttributes.COLOR_MODE_MONOCHROME else PrintAttributes.COLOR_MODE_COLOR)
    if (forceDuplex && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      // Both Portrait (long-edge) and Landscape (short-edge) flip left <-> right
      // so mirrored Back cards land directly behind their Front cards.
      val duplexMode = if (isLandscape) {
        PrintAttributes.DUPLEX_MODE_SHORT_EDGE
      } else {
        PrintAttributes.DUPLEX_MODE_LONG_EDGE
      }
      attrBuilder.setDuplexMode(duplexMode)
    }
    val attributes = attrBuilder.build()
    printManager.print(jobName, FilePdfPrintAdapter(pdfFile, jobName, pageCount), attributes)
  }

  private class FilePdfPrintAdapter(
    private val file: File,
    private val docName: String,
    private val knownPageCount: Int,
  ) : PrintDocumentAdapter() {

    override fun onLayout(
      oldAttributes: PrintAttributes?,
      newAttributes: PrintAttributes?,
      cancellationSignal: CancellationSignal?,
      callback: LayoutResultCallback,
      extras: Bundle?,
    ) {
      if (cancellationSignal?.isCanceled == true) {
        callback.onLayoutCancelled()
        return
      }
      val info = PrintDocumentInfo.Builder("$docName.pdf")
        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
        .setPageCount(knownPageCount)
        .build()
      callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
      pages: Array<out PageRange>?,
      destination: ParcelFileDescriptor,
      cancellationSignal: CancellationSignal?,
      callback: WriteResultCallback,
    ) {
      try {
        FileInputStream(file).use { input ->
          FileOutputStream(destination.fileDescriptor).use { output ->
            val buf = ByteArray(16 * 1024)
            while (true) {
              if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
              }
              val read = input.read(buf)
              if (read <= 0) break
              output.write(buf, 0, read)
            }
          }
        }
        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
      } catch (e: Exception) {
        callback.onWriteFailed(e.message ?: "Unable to write print stream")
      }
    }
  }
}
