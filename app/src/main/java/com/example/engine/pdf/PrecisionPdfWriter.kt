package com.example.engine.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.example.core.model.AnnotationTool
import com.example.core.model.IdCardLayout
import com.example.core.model.IdCardSpec
import com.example.core.model.PdfPageSize
import com.example.core.model.VectorAnnotation
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Dependency-free, floating-point precision PDF 1.4 writer.
 * Eliminates Android PdfDocument's integer-point MediaBox rounding (e.g. exact A4 595.2756 x 841.8898 pt
 * and exact ID-1 242.6457 x 153.0142 pt with 9.0142 pt cubic-Bezier rounded corners).
 * Also supports Searchable PDF invisible text layer (3 Tr), watermarks, headers/footers, and page numbers.
 */
object PrecisionPdfWriter {

  data class PageImage(
    val bitmap: Bitmap,
    val widthPt: Double,
    val heightPt: Double,
    val invisibleTextLines: List<String> = emptyList(),
  )

  data class PdfExportOptions(
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val fitInsidePage: Boolean = true,
    val addPageNumbers: Boolean = false,
    val watermarkText: String? = null,
    val headerText: String? = null,
    val footerText: String? = null,
    val jpegQuality: Int = 95,
  )

  /**
   * Generates an exact ISO/IEC 7810 ID-1 (or custom mm) A4 portrait PDF.
   * Layout A (ONE_PAGE): Front Y=40.00..93.98 mm, Back Y=203.02..257.00 mm, gap 109.04 mm, X center=105 mm.
   * Layout B (TWO_PAGES): Page 1 Front, Page 2 Back, both centered X=105 mm, top Y=40 mm.
   */
  fun writeIdCardPdf(
    outputFile: File,
    frontBitmap: Bitmap?,
    backBitmap: Bitmap?,
    layout: IdCardLayout,
    cardWidthMm: Double = IdCardSpec.ID1_WIDTH_MM,
    cardHeightMm: Double = IdCardSpec.ID1_HEIGHT_MM,
    cornerRadiusMm: Double = IdCardSpec.ID1_CORNER_RADIUS_MM,
  ) {
    val pageW = IdCardSpec.A4_WIDTH_PT
    val pageH = IdCardSpec.A4_HEIGHT_PT
    val cardW = cardWidthMm * IdCardSpec.MM_TO_PT
    val cardH = cardHeightMm * IdCardSpec.MM_TO_PT
    val radiusPt = cornerRadiusMm * IdCardSpec.MM_TO_PT
    val leftXPt = ((IdCardSpec.A4_WIDTH_MM - cardWidthMm) / 2.0) * IdCardSpec.MM_TO_PT

    // PDF coordinate origin is BOTTOM-LEFT: yBottom = pageH - (topMm + cardHeightMm) * MM_TO_PT
    val frontTopMm = IdCardSpec.FRONT_TOP_Y_MM
    val backTopMm = if (layout == IdCardLayout.ONE_PAGE) {
      if (cardWidthMm == IdCardSpec.ID1_WIDTH_MM && cardHeightMm == IdCardSpec.ID1_HEIGHT_MM) {
        IdCardSpec.BACK_TOP_Y_MM
      } else {
        (IdCardSpec.A4_HEIGHT_MM - 40.0 - cardHeightMm).coerceAtLeast(frontTopMm + cardHeightMm + 10.0)
      }
    } else {
      IdCardSpec.FRONT_TOP_Y_MM
    }

    val frontBottomPt = pageH - (frontTopMm + cardHeightMm) * IdCardSpec.MM_TO_PT
    val backBottomPt = pageH - (backTopMm + cardHeightMm) * IdCardSpec.MM_TO_PT

    val pdf = PdfBuilder()
    when (layout) {
      IdCardLayout.ONE_PAGE -> {
        val cmds = StringBuilder()
        if (frontBitmap != null) {
          val imgName = pdf.addJpegImage(frontBitmap, 94)
          cmds.append(buildRoundedImageCommand(imgName, leftXPt, frontBottomPt, cardW, cardH, radiusPt))
        }
        if (backBitmap != null) {
          val imgName = pdf.addJpegImage(backBitmap, 94)
          cmds.append(buildRoundedImageCommand(imgName, leftXPt, backBottomPt, cardW, cardH, radiusPt))
        }
        pdf.addPage(pageW, pageH, cmds.toString())
      }
      IdCardLayout.TWO_PAGES -> {
        val cmds1 = StringBuilder()
        if (frontBitmap != null) {
          val imgName = pdf.addJpegImage(frontBitmap, 94)
          cmds1.append(buildRoundedImageCommand(imgName, leftXPt, frontBottomPt, cardW, cardH, radiusPt))
        }
        pdf.addPage(pageW, pageH, cmds1.toString())

        if (backBitmap != null) {
          val cmds2 = StringBuilder()
          val imgName = pdf.addJpegImage(backBitmap, 94)
          cmds2.append(buildRoundedImageCommand(imgName, leftXPt, frontBottomPt, cardW, cardH, radiusPt))
          pdf.addPage(pageW, pageH, cmds2.toString())
        }
      }
    }
    pdf.writeTo(outputFile)
  }

  /** Builds a multi-page PDF from document images with optional invisible OCR layer, numbers, and watermark. */
  fun writeImagesPdf(
    outputFile: File,
    pages: List<PageImage>,
    options: PdfExportOptions = PdfExportOptions(),
  ) {
    val pdf = PdfBuilder()
    val total = pages.size
    pages.forEachIndexed { idx, page ->
      val pageW = if (options.pageSize == PdfPageSize.ORIGINAL) page.widthPt else options.pageSize.widthMm * IdCardSpec.MM_TO_PT
      val pageH = if (options.pageSize == PdfPageSize.ORIGINAL) page.heightPt else options.pageSize.heightMm * IdCardSpec.MM_TO_PT

      val marginPt = if (options.pageSize == PdfPageSize.ORIGINAL) 0.0 else 18.0
      val availW = (pageW - marginPt * 2).coerceAtLeast(10.0)
      val availH = (pageH - marginPt * 2).coerceAtLeast(10.0)

      val imgRatio = page.bitmap.width.toDouble() / page.bitmap.height.coerceAtLeast(1)
      val drawW: Double
      val drawH: Double
      if (options.fitInsidePage) {
        if (availW / availH > imgRatio) {
          drawH = availH
          drawW = availH * imgRatio
        } else {
          drawW = availW
          drawH = availW / imgRatio
        }
      } else {
        drawW = page.widthPt.coerceAtMost(pageW)
        drawH = drawW / imgRatio
      }
      val drawX = (pageW - drawW) / 2.0
      val drawY = (pageH - drawH) / 2.0

      val imgName = pdf.addJpegImage(page.bitmap, options.jpegQuality)
      val sb = StringBuilder()
      sb.append("q\n")
      sb.append(String.format(Locale.US, "%.4f 0 0 %.4f %.4f %.4f cm\n", drawW, drawH, drawX, drawY))
      sb.append("/$imgName Do\n")
      sb.append("Q\n")

      // Invisible searchable OCR text layer (render mode 3 Tr — selectable & searchable in PDF readers)
      if (page.invisibleTextLines.isNotEmpty()) {
        val lineCount = page.invisibleTextLines.size.coerceAtLeast(1)
        val lineStep = (drawH * 0.90) / lineCount
        val fontSize = (lineStep * 0.65).coerceIn(6.0, 14.0)
        sb.append("BT\n")
        sb.append("/F1 ${fmt(fontSize)} Tf\n")
        sb.append("3 Tr\n") // Invisible text mode
        page.invisibleTextLines.forEachIndexed { lineIdx, line ->
          val clean = escapePdfText(line)
          if (clean.isNotEmpty()) {
            val y = drawY + drawH - (lineIdx + 1) * lineStep
            sb.append("1 0 0 1 ${fmt(drawX + 6.0)} ${fmt(y)} Tm\n")
            sb.append("($clean) Tj\n")
          }
        }
        sb.append("0 Tr\n")
        sb.append("ET\n")
      }

      // Optional header text
      if (!options.headerText.isNullOrBlank()) {
        val clean = escapePdfText(options.headerText)
        sb.append("BT /F1 9 Tf 0.35 0.35 0.35 rg 1 0 0 1 ${fmt(28.0)} ${fmt(pageH - 22.0)} Tm ($clean) Tj ET\n")
      }

      // Optional footer / page numbering
      if (options.addPageNumbers || !options.footerText.isNullOrBlank()) {
        val label = buildString {
          if (!options.footerText.isNullOrBlank()) append(options.footerText.trim())
          if (options.addPageNumbers) {
            if (isNotEmpty()) append("  •  ")
            append("Page ${idx + 1} of $total")
          }
        }
        val clean = escapePdfText(label)
        val estX = (pageW / 2.0 - label.length * 2.3).coerceAtLeast(24.0)
        sb.append("BT /F1 9 Tf 0.3 0.3 0.3 rg 1 0 0 1 ${fmt(estX)} 14.0 Tm ($clean) Tj ET\n")
      }

      // Optional visible watermark (explicitly advisory, not DRM)
      if (!options.watermarkText.isNullOrBlank()) {
        val clean = escapePdfText(options.watermarkText.uppercase(Locale.US))
        sb.append("q\n")
        sb.append("0.72 0.72 0.72 rg\n")
        sb.append("BT /F1 38 Tf 0.7071 0.7071 -0.7071 0.7071 ${fmt(pageW * 0.22)} ${fmt(pageH * 0.30)} Tm ($clean) Tj ET\n")
        sb.append("Q\n")
      }

      pdf.addPage(pageW, pageH, sb.toString())
    }
    pdf.writeTo(outputFile)
  }

  /** Renders vector annotations onto a copy of a bitmap for Flattened Export (never alters immutable original). */
  fun flattenAnnotations(source: Bitmap, annotations: List<VectorAnnotation>): Bitmap {
    val result = source.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(result)
    val w = result.width.toFloat()
    val h = result.height.toFloat()
    val refSize = maxOf(w, h)

    annotations.forEach { ann ->
      val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ann.colorHex.toInt()
        alpha = (ann.alpha * 255f).toInt().coerceIn(0, 255)
        strokeWidth = (ann.strokeWidthNorm * refSize).coerceAtLeast(2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
      }
      when (ann.tool) {
        AnnotationTool.PEN, AnnotationTool.HIGHLIGHT, AnnotationTool.SIGNATURE -> {
          if (ann.points.size >= 2) {
            val path = Path().apply {
              moveTo(ann.points[0].x * w, ann.points[0].y * h)
              for (i in 1 until ann.points.size) {
                lineTo(ann.points[i].x * w, ann.points[i].y * h)
              }
            }
            canvas.drawPath(path, paint)
          }
        }
        AnnotationTool.LINE, AnnotationTool.UNDERLINE, AnnotationTool.STRIKETHROUGH -> {
          if (ann.points.size >= 2) {
            val a = ann.points.first(); val b = ann.points.last()
            canvas.drawLine(a.x * w, a.y * h, b.x * w, b.y * h, paint)
          }
        }
        AnnotationTool.RECTANGLE -> {
          canvas.drawRect(ann.rectLeft * w, ann.rectTop * h, ann.rectRight * w, ann.rectBottom * h, paint)
        }
        AnnotationTool.CIRCLE -> {
          canvas.drawOval(RectF(ann.rectLeft * w, ann.rectTop * h, ann.rectRight * w, ann.rectBottom * h), paint)
        }
        AnnotationTool.NOTE -> {
          val text = ann.text.orEmpty()
          if (text.isNotBlank()) {
            val x = ann.rectLeft * w
            val y = ann.rectTop * h
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
              color = ann.colorHex.toInt()
              textSize = (refSize * 0.026f).coerceAtLeast(18f)
              typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val pad = textPaint.textSize * 0.4f
            val tw = textPaint.measureText(text)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
              color = Color.argb(220, 255, 249, 210)
              style = Paint.Style.FILL
            }
            canvas.drawRoundRect(
              RectF(x - pad, y - textPaint.textSize - pad, x + tw + pad, y + pad * 0.8f),
              10f, 10f, bgPaint
            )
            canvas.drawText(text, x, y, textPaint)
          }
        }
        AnnotationTool.STAMP -> {
          val label = ann.stampLabel.orEmpty()
          if (label.isNotBlank()) {
            val x = ann.rectLeft * w
            val y = ann.rectTop * h
            val fontSize = (refSize * 0.036f).coerceAtLeast(24f)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
              color = ann.colorHex.toInt()
              alpha = 215
              textSize = fontSize
              typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val tw = textPaint.measureText(label)
            val padX = fontSize * 0.6f
            val padY = fontSize * 0.45f
            val box = RectF(x, y, x + tw + padX * 2, y + fontSize + padY * 2)
            canvas.save()
            canvas.rotate(-10f, box.centerX(), box.centerY())
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (fontSize * 0.14f).coerceAtLeast(3f)
            paint.alpha = 215
            canvas.drawRoundRect(box, 12f, 12f, paint)
            canvas.drawText(label, box.left + padX, box.bottom - padY * 1.15f, textPaint)
            canvas.restore()
          }
        }
      }
    }
    return result
  }

  /** Draws an image clipped strictly to an anti-aliased cubic-Bezier rounded rectangle in PDF space. */
  private fun buildRoundedImageCommand(
    imageName: String,
    x: Double,
    y: Double,
    w: Double,
    h: Double,
    r: Double,
  ): String {
    val sb = StringBuilder()
    sb.append("q\n")
    if (r > 0.0) {
      val k = 0.5522847498 * r // Standard cubic Bezier quarter-circle constant
      sb.append("${fmt(x + r)} ${fmt(y)} m\n")
      sb.append("${fmt(x + w - r)} ${fmt(y)} l\n")
      sb.append("${fmt(x + w - r + k)} ${fmt(y)} ${fmt(x + w)} ${fmt(y + r - k)} ${fmt(x + w)} ${fmt(y + r)} c\n")
      sb.append("${fmt(x + w)} ${fmt(y + h - r)} l\n")
      sb.append("${fmt(x + w)} ${fmt(y + h - r + k)} ${fmt(x + w - r + k)} ${fmt(y + h)} ${fmt(x + w - r)} ${fmt(y + h)} c\n")
      sb.append("${fmt(x + r)} ${fmt(y + h)} l\n")
      sb.append("${fmt(x + r - k)} ${fmt(y + h)} ${fmt(x)} ${fmt(y + h - r + k)} ${fmt(x)} ${fmt(y + h - r)} c\n")
      sb.append("${fmt(x)} ${fmt(y + r)} l\n")
      sb.append("${fmt(x)} ${fmt(y + r - k)} ${fmt(x + r - k)} ${fmt(y)} ${fmt(x + r)} ${fmt(y)} c\n")
      sb.append("h W n\n")
    }
    sb.append("${fmt(w)} 0 0 ${fmt(h)} ${fmt(x)} ${fmt(y)} cm\n")
    sb.append("/$imageName Do\n")
    sb.append("Q\n")
    return sb.toString()
  }

  private fun fmt(v: Double): String = String.format(Locale.US, "%.4f", v)

  private fun escapePdfText(input: String): String =
    input
      .replace(Regex("[^\\x20-\\x7E]"), " ") // Standard Type1 Helvetica ASCII safe subset
      .replace("\\", "\\\\")
      .replace("(", "\\(")
      .replace(")", "\\)")
      .trim()

  private class PdfBuilder {
    private data class Obj(val id: Int, val bytes: ByteArray)
    private data class ImageRef(val name: String, val objId: Int)
    private data class PageRef(val pageObjId: Int)

    private val objects = mutableListOf<Obj>()
    private val images = mutableListOf<ImageRef>()
    private val pages = mutableListOf<PageRef>()
    private var nextId = 1

    private val catalogId = reserveId()
    private val pagesId = reserveId()
    private val fontId = reserveId()

    private fun reserveId(): Int = nextId++

    private fun addObject(id: Int, data: ByteArray) {
      objects.add(Obj(id, data))
    }

    fun addJpegImage(bitmap: Bitmap, quality: Int): String {
      // Flatten alpha over white so JPEG never renders transparent corners as black
      val flattened = if (bitmap.hasAlpha()) {
        Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also { dst ->
          val c = Canvas(dst)
          c.drawColor(Color.WHITE)
          c.drawBitmap(bitmap, 0f, 0f, null)
        }
      } else bitmap

      val baos = ByteArrayOutputStream()
      flattened.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(45, 100), baos)
      if (flattened !== bitmap) flattened.recycle()
      val jpegBytes = baos.toByteArray()

      val id = reserveId()
      val name = "Im${images.size + 1}"
      val header = (
        "<< /Type /XObject /Subtype /Image /Width ${bitmap.width} /Height ${bitmap.height} " +
          "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpegBytes.size} >>\nstream\n"
        ).toByteArray(Charsets.US_ASCII)
      val footer = "\nendstream".toByteArray(Charsets.US_ASCII)
      val combined = ByteArray(header.size + jpegBytes.size + footer.size)
      System.arraycopy(header, 0, combined, 0, header.size)
      System.arraycopy(jpegBytes, 0, combined, header.size, jpegBytes.size)
      System.arraycopy(footer, 0, combined, header.size + jpegBytes.size, footer.size)
      addObject(id, combined)
      images.add(ImageRef(name, id))
      return name
    }

    fun addPage(widthPt: Double, heightPt: Double, contentStream: String) {
      val contentBytes = contentStream.toByteArray(Charsets.US_ASCII)
      val contentId = reserveId()
      val contentHead = "<< /Length ${contentBytes.size} >>\nstream\n".toByteArray(Charsets.US_ASCII)
      val contentFoot = "\nendstream".toByteArray(Charsets.US_ASCII)
      addObject(contentId, contentHead + contentBytes + contentFoot)

      val xObjects = images.joinToString(" ") { "/${it.name} ${it.objId} 0 R" }
      val pageId = reserveId()
      val pageDict = (
        "<< /Type /Page /Parent $pagesId 0 R " +
          "/MediaBox [0 0 ${fmt(widthPt)} ${fmt(heightPt)}] " +
          "/Resources << /Font << /F1 $fontId 0 R >> /XObject << $xObjects >> >> " +
          "/Contents $contentId 0 R >>"
        ).toByteArray(Charsets.US_ASCII)
      addObject(pageId, pageDict)
      pages.add(PageRef(pageId))
    }

    fun writeTo(target: File) {
      target.parentFile?.mkdirs()
      val temp = File(target.parentFile, ".tmp_${target.name}")

      addObject(
        fontId,
        "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".toByteArray(Charsets.US_ASCII),
      )
      val kids = pages.joinToString(" ") { "${it.pageObjId} 0 R" }
      addObject(
        pagesId,
        "<< /Type /Pages /Count ${pages.size} /Kids [ $kids ] >>".toByteArray(Charsets.US_ASCII),
      )
      addObject(
        catalogId,
        "<< /Type /Catalog /Pages $pagesId 0 R >>".toByteArray(Charsets.US_ASCII),
      )

      val sorted = objects.sortedBy { it.id }
      FileOutputStream(temp).use { fos ->
        val out = ByteArrayOutputStream()
        out.write("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n".toByteArray(Charsets.ISO_8859_1))
        val offsets = LongArray(nextId)
        sorted.forEach { obj ->
          offsets[obj.id] = out.size().toLong()
          out.write("${obj.id} 0 obj\n".toByteArray(Charsets.US_ASCII))
          out.write(obj.bytes)
          out.write("\nendobj\n".toByteArray(Charsets.US_ASCII))
        }
        val xrefPos = out.size().toLong()
        out.write("xref\n0 $nextId\n".toByteArray(Charsets.US_ASCII))
        out.write("0000000000 65535 f \n".toByteArray(Charsets.US_ASCII))
        for (i in 1 until nextId) {
          out.write(String.format(Locale.US, "%010d 00000 n \n", offsets[i]).toByteArray(Charsets.US_ASCII))
        }
        out.write(
          ("trailer\n<< /Size $nextId /Root $catalogId 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
            .toByteArray(Charsets.US_ASCII)
        )
        fos.write(out.toByteArray())
        fos.fd.sync()
      }
      if (target.exists()) target.delete()
      if (!temp.renameTo(target)) {
        temp.copyTo(target, overwrite = true)
        temp.delete()
      }
    }
  }
}
