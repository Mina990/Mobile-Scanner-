package com.example.engine.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.example.core.model.AnnotationTool
import com.example.core.model.IdCardArrangement
import com.example.core.model.IdCardLayout
import com.example.core.model.IdCardPlacement
import com.example.core.model.IdCardSpec
import com.example.core.model.MultiCardSheetPlan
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
    val fillPaper: Boolean = false,
    val actualSizeMode: Boolean = false,
    val scalePercent: Float = 1.0f,
    val includeSearchableText: Boolean = true,
    val marginPt: Double = 0.0,
    val orientationAuto: Boolean = true,
    val forceLandscape: Boolean = false,
    val grayscale: Boolean = false,
    val addPageNumbers: Boolean = false,
    val watermarkText: String? = null,
    val headerText: String? = null,
    val footerText: String? = null,
    val jpegQuality: Int = 95,
  )

  /**
   * Generates an exact-millimeter PDF for 1 or more ID cards (Front only or Front & Back)
   * using [MultiCardSheetPlan], guaranteeing >= 1 cm margins and exact horizontal duplex
   * mirroring on Page 2 when [plan.arrangement] is TWO_PAGES.
   */
  fun writeMultiIdCardPdf(
    outputFile: File,
    plan: MultiCardSheetPlan,
    bitmapsByPath: Map<String, Bitmap>,
  ) {
    val pageW = plan.pageWidthMm * IdCardSpec.MM_TO_PT
    val pageH = plan.pageHeightMm * IdCardSpec.MM_TO_PT
    val pdf = PdfBuilder()
    val pageIndices = if (plan.arrangement == IdCardArrangement.TWO_PAGES && plan.frames.any { it.pageIndex == 1 }) {
      listOf(0, 1)
    } else {
      listOf(0)
    }
    for (pIdx in pageIndices) {
      val cmds = StringBuilder()
      val pageFrames = plan.frames.filter { it.pageIndex == pIdx }
      for (frame in pageFrames) {
        val path = frame.imagePath ?: continue
        val bmp = bitmapsByPath[path] ?: continue
        val xPt = frame.xMm * IdCardSpec.MM_TO_PT
        val wPt = frame.widthMm * IdCardSpec.MM_TO_PT
        val hPt = frame.heightMm * IdCardSpec.MM_TO_PT
        val rPt = frame.cornerRadiusMm * IdCardSpec.MM_TO_PT
        // PDF origin is bottom-left
        val bottomPt = pageH - (frame.yMm + frame.heightMm) * IdCardSpec.MM_TO_PT
        val imgName = pdf.addJpegImage(bmp, 98)
        cmds.append(buildRoundedImageCommand(imgName, xPt, bottomPt, wPt, hPt, rPt))
      }
      pdf.addPage(pageW, pageH, cmds.toString())
    }
    pdf.writeTo(outputFile)
  }

  /**
   * Generates an exact-millimeter PDF for A4 / A5 / A6 in Portrait or Landscape with
   * Stacked (top/bottom), Side-by-Side (left/right), or Separate 2-Page card placement.
   */
  fun writeIdCardPdfWithPlacement(
    outputFile: File,
    frontBitmap: Bitmap?,
    backBitmap: Bitmap?,
    placement: IdCardPlacement,
  ) {
    val pageW = placement.pageWidthMm * IdCardSpec.MM_TO_PT
    val pageH = placement.pageHeightMm * IdCardSpec.MM_TO_PT
    val cardW = placement.cardWidthMm * IdCardSpec.MM_TO_PT
    val cardH = placement.cardHeightMm * IdCardSpec.MM_TO_PT
    val radiusPt = placement.cornerRadiusMm * IdCardSpec.MM_TO_PT

    val frontXPt = placement.frontXMm * IdCardSpec.MM_TO_PT
    val backXPt = placement.backXMm * IdCardSpec.MM_TO_PT
    // PDF origin is BOTTOM-LEFT: yBottom = pageH - (topMm + cardHeightMm) * MM_TO_PT
    val frontBottomPt = pageH - (placement.frontYMm + placement.cardHeightMm) * IdCardSpec.MM_TO_PT
    val backBottomPt = pageH - (placement.backYMm + placement.cardHeightMm) * IdCardSpec.MM_TO_PT

    val pdf = PdfBuilder()
    when (placement.arrangement) {
      IdCardArrangement.STACKED, IdCardArrangement.SIDE_BY_SIDE -> {
        val cmds = StringBuilder()
        if (frontBitmap != null) {
          val imgName = pdf.addJpegImage(frontBitmap, 98)
          cmds.append(buildRoundedImageCommand(imgName, frontXPt, frontBottomPt, cardW, cardH, radiusPt))
        }
        if (backBitmap != null) {
          val imgName = pdf.addJpegImage(backBitmap, 98)
          cmds.append(buildRoundedImageCommand(imgName, backXPt, backBottomPt, cardW, cardH, radiusPt))
        }
        pdf.addPage(pageW, pageH, cmds.toString())
      }
      IdCardArrangement.TWO_PAGES -> {
        val cmds1 = StringBuilder()
        if (frontBitmap != null) {
          val imgName = pdf.addJpegImage(frontBitmap, 98)
          cmds1.append(buildRoundedImageCommand(imgName, frontXPt, frontBottomPt, cardW, cardH, radiusPt))
        }
        pdf.addPage(pageW, pageH, cmds1.toString())

        if (backBitmap != null) {
          val cmds2 = StringBuilder()
          val imgName = pdf.addJpegImage(backBitmap, 98)
          cmds2.append(buildRoundedImageCommand(imgName, backXPt, backBottomPt, cardW, cardH, radiusPt))
          pdf.addPage(pageW, pageH, cmds2.toString())
        }
      }
    }
    pdf.writeTo(outputFile)
  }

  /**
   * Generates an exact ISO/IEC 7810 ID-1 (or custom mm) A4 portrait PDF.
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
    val arrangement = if (layout == IdCardLayout.TWO_PAGES) {
      IdCardArrangement.TWO_PAGES
    } else {
      IdCardArrangement.STACKED
    }
    val placement = IdCardSpec.computePlacement(
      pageSize = PdfPageSize.A4,
      isLandscape = false,
      arrangement = arrangement,
      cardW = cardWidthMm,
      cardH = cardHeightMm,
      cornerR = cornerRadiusMm,
    )
    writeIdCardPdfWithPlacement(outputFile, frontBitmap, backBitmap, placement)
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
      val rawPageW = if (options.pageSize == PdfPageSize.ORIGINAL) page.widthPt else options.pageSize.widthMm * IdCardSpec.MM_TO_PT
      val rawPageH = if (options.pageSize == PdfPageSize.ORIGINAL) page.heightPt else options.pageSize.heightMm * IdCardSpec.MM_TO_PT
      val imgIsLandscape = page.bitmap.width > page.bitmap.height
      val useLandscape = when {
        options.pageSize == PdfPageSize.ORIGINAL -> imgIsLandscape
        options.forceLandscape -> true
        options.orientationAuto -> imgIsLandscape
        else -> false
      }
      val pageW = if (useLandscape) maxOf(rawPageW, rawPageH) else minOf(rawPageW, rawPageH)
      val pageH = if (useLandscape) minOf(rawPageW, rawPageH) else maxOf(rawPageW, rawPageH)

      val marginPt = if (options.pageSize == PdfPageSize.ORIGINAL || options.fillPaper) 0.0 else options.marginPt.coerceAtLeast(0.0)
      val availW = (pageW - marginPt * 2).coerceAtLeast(10.0)
      val availH = (pageH - marginPt * 2).coerceAtLeast(10.0)

      val imgRatio = page.bitmap.width.toDouble() / page.bitmap.height.coerceAtLeast(1)
      val scaleFactor = options.scalePercent.toDouble().coerceIn(0.4, 1.8)
      val drawW: Double
      val drawH: Double
      when {
        options.actualSizeMode -> {
          // Use physical pixel size at nominal 200 DPI baseline (or declared page.widthPt/heightPt)
          drawW = page.widthPt * scaleFactor
          drawH = drawW / imgRatio
        }
        options.fillPaper || !options.fitInsidePage -> {
          // Cover-scale edge-to-edge so ZERO white borders remain on the printed sheet
          if (availW / availH > imgRatio) {
            drawW = availW * scaleFactor
            drawH = drawW / imgRatio
          } else {
            drawH = availH * scaleFactor
            drawW = drawH * imgRatio
          }
        }
        else -> {
          // Fit-to-paper inside available printable box, optionally scaled by custom factor
          if (availW / availH > imgRatio) {
            drawH = availH * scaleFactor
            drawW = drawH * imgRatio
          } else {
            drawW = availW * scaleFactor
            drawH = drawW / imgRatio
          }
        }
      }
      val drawX = (pageW - drawW) / 2.0
      val drawY = (pageH - drawH) / 2.0

      val encodeBmp = if (options.grayscale) toGrayscaleBitmap(page.bitmap) else page.bitmap
      val imgName = pdf.addJpegImage(encodeBmp, options.jpegQuality)
      if (encodeBmp !== page.bitmap) encodeBmp.recycle()
      val sb = StringBuilder()
      sb.append("q\n")
      if (options.fillPaper || !options.fitInsidePage || scaleFactor > 1.0 || options.actualSizeMode) {
        sb.append(String.format(Locale.US, "0 0 %.4f %.4f re W n\n", pageW, pageH))
      }
      sb.append(String.format(Locale.US, "%.4f 0 0 %.4f %.4f %.4f cm\n", drawW, drawH, drawX, drawY))
      sb.append("/$imgName Do\n")
      sb.append("Q\n")

      // Invisible searchable OCR text layer (render mode 3 Tr — selectable & searchable in PDF readers)
      if (options.includeSearchableText && page.invisibleTextLines.isNotEmpty()) {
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

  /**
   * Generates a 2-page exact-millimeter Phase 10 physical print & duplex calibration sheet:
   * - Exact 100 mm horizontal and 100 mm vertical rulers (1 / 5 / 10 mm ticks)
   * - Exact ISO/IEC 7810 ID-1 box (85.60 x 53.98 mm, R=3.18 mm corners) with crosshairs
   * - 10 mm safe-margin frame + mirrored Page 2 duplex registration check box
   */
  fun writeCalibrationSheetPdf(
    outputFile: File,
    pageSize: PdfPageSize = PdfPageSize.A4,
  ) {
    val pageWMm = if (pageSize.widthMm > 0.0) minOf(pageSize.widthMm, pageSize.heightMm) else IdCardSpec.A4_WIDTH_MM
    val pageHMm = if (pageSize.heightMm > 0.0) maxOf(pageSize.widthMm, pageSize.heightMm) else IdCardSpec.A4_HEIGHT_MM
    val pageW = pageWMm * IdCardSpec.MM_TO_PT
    val pageH = pageHMm * IdCardSpec.MM_TO_PT
    val pdf = PdfBuilder()

    fun ptX(mm: Double) = mm * IdCardSpec.MM_TO_PT
    fun ptY(topMm: Double) = pageH - topMm * IdCardSpec.MM_TO_PT
    fun roundedRectStroke(xMm: Double, topMm: Double, wMm: Double, hMm: Double, rMm: Double): String {
      val x = ptX(xMm)
      val y = pageH - (topMm + hMm) * IdCardSpec.MM_TO_PT
      val w = wMm * IdCardSpec.MM_TO_PT
      val h = hMm * IdCardSpec.MM_TO_PT
      val r = rMm * IdCardSpec.MM_TO_PT
      val k = 0.5522847498 * r
      return buildString {
        append("${fmt(x + r)} ${fmt(y)} m\n")
        append("${fmt(x + w - r)} ${fmt(y)} l\n")
        append("${fmt(x + w - r + k)} ${fmt(y)} ${fmt(x + w)} ${fmt(y + r - k)} ${fmt(x + w)} ${fmt(y + r)} c\n")
        append("${fmt(x + w)} ${fmt(y + h - r)} l\n")
        append("${fmt(x + w)} ${fmt(y + h - r + k)} ${fmt(x + w - r + k)} ${fmt(y + h)} ${fmt(x + w - r)} ${fmt(y + h)} c\n")
        append("${fmt(x + r)} ${fmt(y + h)} l\n")
        append("${fmt(x + r - k)} ${fmt(y + h)} ${fmt(x)} ${fmt(y + h - r + k)} ${fmt(x)} ${fmt(y + h - r)} c\n")
        append("${fmt(x)} ${fmt(y + r)} l\n")
        append("${fmt(x)} ${fmt(y + r - k)} ${fmt(x + r - k)} ${fmt(y)} ${fmt(x + r)} ${fmt(y)} c\n")
        append("h S\n")
      }
    }

    // Page 1: Front calibration sheet
    val p1 = StringBuilder()
    // 10 mm safe margin dashed border
    val m = IdCardSpec.MIN_PAPER_MARGIN_MM
    p1.append("q 0.65 0.68 0.72 RG 0.5 w [4 3] 0 d ")
    p1.append("${fmt(ptX(m))} ${fmt(ptY(pageHMm - m))} ${fmt((pageWMm - 2 * m) * IdCardSpec.MM_TO_PT)} ${fmt((pageHMm - 2 * m) * IdCardSpec.MM_TO_PT)} re S Q\n")

    // Title
    p1.append("BT /F1 14 Tf 0.1 0.12 0.16 rg 1 0 0 1 ${fmt(ptX(18.0))} ${fmt(ptY(22.0))} Tm (ClearScan ID-1 Print Calibration Sheet - Page 1 \\(Front\\)) Tj ET\n")
    p1.append("BT /F1 9 Tf 0.32 0.36 0.42 rg 1 0 0 1 ${fmt(ptX(18.0))} ${fmt(ptY(29.0))} Tm (Print at 100% Actual Size \\(disable Fit-to-Page\\). Verify rulers and ID-1 box with a caliper.) Tj ET\n")
    p1.append("BT /F1 8 Tf 0.38 0.42 0.48 rg 1 0 0 1 ${fmt(ptX(18.0))} ${fmt(ptY(34.5))} Tm (Paper: ${pageSize.shortLabel} ${fmt(pageWMm)} x ${fmt(pageHMm)} mm  |  Safe margin: 10.0 mm all sides) Tj ET\n")

    // Exact 100 mm horizontal ruler
    val hRuleX = 20.0
    val hRuleY = 54.0
    p1.append("q 0.1 0.12 0.16 RG 0.8 w ${fmt(ptX(hRuleX))} ${fmt(ptY(hRuleY))} m ${fmt(ptX(hRuleX + 100.0))} ${fmt(ptY(hRuleY))} l S ")
    for (mm in 0..100) {
      val tickMm = when {
        mm % 10 == 0 -> 5.5
        mm % 5 == 0 -> 3.8
        else -> 2.0
      }
      p1.append("${fmt(ptX(hRuleX + mm))} ${fmt(ptY(hRuleY))} m ${fmt(ptX(hRuleX + mm))} ${fmt(ptY(hRuleY - tickMm))} l S ")
      if (mm % 10 == 0) {
        p1.append("Q\nBT /F1 7 Tf 0.1 0.12 0.16 rg 1 0 0 1 ${fmt(ptX(hRuleX + mm - 2.0))} ${fmt(ptY(hRuleY + 4.0))} Tm ($mm) Tj ET\nq 0.1 0.12 0.16 RG 0.8 w ")
      }
    }
    p1.append("Q\n")
    p1.append("BT /F1 8 Tf 0.88 0.36 0.08 rg 1 0 0 1 ${fmt(ptX(hRuleX))} ${fmt(ptY(hRuleY + 9.0))} Tm (Exact 100.0 mm Horizontal Reference Ruler) Tj ET\n")

    // Exact 100 mm vertical ruler on left side
    val vRuleX = 22.0
    val vRuleY = 82.0
    p1.append("q 0.1 0.12 0.16 RG 0.8 w ${fmt(ptX(vRuleX))} ${fmt(ptY(vRuleY))} m ${fmt(ptX(vRuleX))} ${fmt(ptY(vRuleY + 100.0))} l S ")
    for (mm in 0..100) {
      val tickMm = when {
        mm % 10 == 0 -> 5.5
        mm % 5 == 0 -> 3.8
        else -> 2.0
      }
      p1.append("${fmt(ptX(vRuleX))} ${fmt(ptY(vRuleY + mm))} m ${fmt(ptX(vRuleX + tickMm))} ${fmt(ptY(vRuleY + mm))} l S ")
      if (mm % 10 == 0) {
        p1.append("Q\nBT /F1 7 Tf 0.1 0.12 0.16 rg 1 0 0 1 ${fmt(ptX(vRuleX + 7.2))} ${fmt(ptY(vRuleY + mm + 1.0))} Tm ($mm) Tj ET\nq 0.1 0.12 0.16 RG 0.8 w ")
      }
    }
    p1.append("Q\n")
    p1.append("BT /F1 8 Tf 0.88 0.36 0.08 rg 1 0 0 1 ${fmt(ptX(vRuleX - 2.0))} ${fmt(ptY(vRuleY + 107.0))} Tm (Exact 100.0 mm Vertical Ruler) Tj ET\n")

    // Exact ID-1 verification box (85.60 x 53.98 mm, R=3.18 mm) aligned near right half for duplex check
    val cardW = IdCardSpec.ID1_WIDTH_MM
    val cardH = IdCardSpec.ID1_HEIGHT_MM
    val cardX = (pageWMm - cardW - 22.0).coerceAtLeast(48.0)
    val cardY = 86.0
    p1.append("q 0.90 0.40 0.08 RG 1.2 w ")
    p1.append(roundedRectStroke(cardX, cardY, cardW, cardH, IdCardSpec.ID1_CORNER_RADIUS_MM))
    // Crosshairs
    val cx = cardX + cardW / 2.0
    val cy = cardY + cardH / 2.0
    p1.append("0.4 w 0.45 0.5 0.55 RG ")
    p1.append("${fmt(ptX(cx - 8.0))} ${fmt(ptY(cy))} m ${fmt(ptX(cx + 8.0))} ${fmt(ptY(cy))} l S ")
    p1.append("${fmt(ptX(cx))} ${fmt(ptY(cy - 8.0))} m ${fmt(ptX(cx))} ${fmt(ptY(cy + 8.0))} l S Q\n")
    p1.append("BT /F1 9 Tf 0.1 0.12 0.16 rg 1 0 0 1 ${fmt(ptX(cardX + 6.0))} ${fmt(ptY(cardY + 11.0))} Tm (ID-1 FRONT TARGET) Tj ET\n")
    p1.append("BT /F1 8 Tf 0.3 0.34 0.4 rg 1 0 0 1 ${fmt(ptX(cardX + 6.0))} ${fmt(ptY(cardY + 17.0))} Tm (85.60 x 53.98 mm  |  Corner R = 3.18 mm) Tj ET\n")
    p1.append("BT /F1 7.5 Tf 0.3 0.34 0.4 rg 1 0 0 1 ${fmt(ptX(cardX + 6.0))} ${fmt(ptY(cardY + cardH - 6.0))} Tm (Left: ${fmt(cardX)} mm | Top: ${fmt(cardY)} mm) Tj ET\n")

    // Hold-to-light duplex registration check note
    val noteY = (cardY + cardH + 28.0).coerceAtMost(pageHMm - 22.0)
    p1.append("BT /F1 8.5 Tf 0.25 0.28 0.34 rg 1 0 0 1 ${fmt(ptX(cardX))} ${fmt(ptY(noteY))} Tm (Hold printed sheet up to a light:) Tj ET\n")
    p1.append("BT /F1 8 Tf 0.35 0.38 0.44 rg 1 0 0 1 ${fmt(ptX(cardX))} ${fmt(ptY(noteY + 5.5))} Tm (Page 2 Back box should align directly) Tj ET\n")
    p1.append("BT /F1 8 Tf 0.35 0.38 0.44 rg 1 0 0 1 ${fmt(ptX(cardX))} ${fmt(ptY(noteY + 10.5))} Tm (behind Page 1 Front box when duplexed.) Tj ET\n")
    pdf.addPage(pageW, pageH, p1.toString())

    // Page 2: Mirrored duplex Back verification sheet
    val mirrorX = pageWMm - cardX - cardW
    val p2 = StringBuilder()
    p2.append("q 0.65 0.68 0.72 RG 0.5 w [4 3] 0 d ")
    p2.append("${fmt(ptX(m))} ${fmt(ptY(pageHMm - m))} ${fmt((pageWMm - 2 * m) * IdCardSpec.MM_TO_PT)} ${fmt((pageHMm - 2 * m) * IdCardSpec.MM_TO_PT)} re S Q\n")
    p2.append("BT /F1 14 Tf 0.1 0.12 0.16 rg 1 0 0 1 ${fmt(ptX(18.0))} ${fmt(ptY(22.0))} Tm (ClearScan ID-1 Duplex Mirror Check - Page 2 \\(Back\\)) Tj ET\n")
    p2.append("BT /F1 9 Tf 0.32 0.36 0.42 rg 1 0 0 1 ${fmt(ptX(18.0))} ${fmt(ptY(29.0))} Tm (Flip along long edge \\(Portrait\\) so this mirrored box aligns behind Front.) Tj ET\n")
    p2.append("q 0.10 0.48 0.48 RG 1.2 w ")
    p2.append(roundedRectStroke(mirrorX, cardY, cardW, cardH, IdCardSpec.ID1_CORNER_RADIUS_MM))
    val mcx = mirrorX + cardW / 2.0
    p2.append("0.4 w 0.45 0.5 0.55 RG ")
    p2.append("${fmt(ptX(mcx - 8.0))} ${fmt(ptY(cy))} m ${fmt(ptX(mcx + 8.0))} ${fmt(ptY(cy))} l S ")
    p2.append("${fmt(ptX(mcx))} ${fmt(ptY(cy - 8.0))} m ${fmt(ptX(mcx))} ${fmt(ptY(cy + 8.0))} l S Q\n")
    p2.append("BT /F1 9 Tf 0.1 0.12 0.16 rg 1 0 0 1 ${fmt(ptX(mirrorX + 6.0))} ${fmt(ptY(cardY + 11.0))} Tm (ID-1 BACK MIRROR) Tj ET\n")
    p2.append("BT /F1 8 Tf 0.3 0.34 0.4 rg 1 0 0 1 ${fmt(ptX(mirrorX + 6.0))} ${fmt(ptY(cardY + 17.0))} Tm (85.60 x 53.98 mm  |  Mirrored X) Tj ET\n")
    p2.append("BT /F1 7.5 Tf 0.3 0.34 0.4 rg 1 0 0 1 ${fmt(ptX(mirrorX + 6.0))} ${fmt(ptY(cardY + cardH - 6.0))} Tm (Left: ${fmt(mirrorX)} mm | Top: ${fmt(cardY)} mm) Tj ET\n")
    pdf.addPage(pageW, pageH, p2.toString())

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

  private fun toGrayscaleBitmap(src: Bitmap): Bitmap {
    val dst = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(dst)
    val cm = android.graphics.ColorMatrix().apply { setSaturation(0f) }
    val paint = Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(cm) }
    canvas.drawBitmap(src, 0f, 0f, paint)
    return dst
  }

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
