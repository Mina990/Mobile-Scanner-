package com.example.core.model

import kotlin.math.abs

/** Normalized 2D coordinate in [0f, 1f] image space. */
data class NormPoint(val x: Float, val y: Float)

/** Clockwise quad ordered as Top-Left, Top-Right, Bottom-Right, Bottom-Left. */
data class DocumentQuad(
  val topLeft: NormPoint,
  val topRight: NormPoint,
  val bottomRight: NormPoint,
  val bottomLeft: NormPoint,
) {
  fun asList(): List<NormPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

  companion object {
    val FULL = DocumentQuad(
      topLeft = NormPoint(0.06f, 0.06f),
      topRight = NormPoint(0.94f, 0.06f),
      bottomRight = NormPoint(0.94f, 0.94f),
      bottomLeft = NormPoint(0.06f, 0.94f),
    )

    fun fromList(points: List<NormPoint>): DocumentQuad =
      if (points.size == 4) {
        DocumentQuad(points[0], points[1], points[2], points[3])
      } else FULL
  }
}

enum class FilterType(val displayName: String, val description: String) {
  NATURAL("Natural", "Gentle balanced contrast"),
  MAGIC_COLOR("Magic color", "Balanced lighting with color protection"),
  BLACK_WHITE("B&W", "Adaptive Gaussian threshold (documents)"),
  GRAYSCALE("Grayscale", "Tonal luminance preservation"),
  SHARP_TEXT("Sharp text", "Crisp text edges without halos"),
  INK_SAVER("Ink saver", "Lighter background to reduce toner"),
  ORIGINAL("Original", "Unmodified captured image"),
}

enum class EnhanceProfile(val displayName: String, val defaultFilter: FilterType) {
  DOCUMENT("Document", FilterType.MAGIC_COLOR),
  ID_CARD("ID Card", FilterType.NATURAL),
  PHOTO("Photo", FilterType.NATURAL),
}

enum class SourceType {
  CAMERA,
  IMAGE_IMPORT,
  PDF_IMPORT,
  ID_CARD,
}

enum class IdCardLayout(val displayName: String, val summary: String) {
  ONE_PAGE("Layout A • 1 Page", "Front Y=40 mm, Back Y=203.02 mm, Gap 109.04 mm"),
  TWO_PAGES("Layout B • 2 Pages", "Front Page 1, Back Page 2 (X=105, Y=40 mm)"),
}

enum class CardProfileType {
  ID1,
  CUSTOM,
}

/**
 * Frozen ISO/IEC 7810 ID-1 constants and A4 portrait layout math (PRD Section 6).
 * Do not modify without a formal Decision Log entry.
 */
object IdCardSpec {
  const val MM_TO_PT = 72.0 / 25.4
  const val PT_TO_MM = 25.4 / 72.0

  const val A4_WIDTH_MM = 210.0
  const val A4_HEIGHT_MM = 297.0
  const val A4_WIDTH_PT = A4_WIDTH_MM * MM_TO_PT   // 595.2756 pt
  const val A4_HEIGHT_PT = A4_HEIGHT_MM * MM_TO_PT // 841.8898 pt

  const val ID1_WIDTH_MM = 85.60
  const val ID1_HEIGHT_MM = 53.98
  const val ID1_CORNER_RADIUS_MM = 3.18
  const val ID1_ASPECT_RATIO = ID1_WIDTH_MM / ID1_HEIGHT_MM // 1.5858

  const val CENTER_X_MM = 105.0
  const val FRONT_TOP_Y_MM = 40.00
  const val FRONT_BOTTOM_Y_MM = 93.98
  const val BACK_TOP_Y_MM = 203.02
  const val BACK_BOTTOM_Y_MM = 257.00
  const val LAYOUT_A_GAP_MM = 109.04
  const val LEFT_MARGIN_ID1_MM = (A4_WIDTH_MM - ID1_WIDTH_MM) / 2.0 // 62.20 mm

  const val ID1_PX_300DPI_W = 1011
  const val ID1_PX_300DPI_H = 638

  fun isAspectValid(measuredWidth: Float, measuredHeight: Float, targetRatio: Double = ID1_ASPECT_RATIO): Boolean {
    if (measuredHeight <= 0f) return false
    val ratio = measuredWidth.toDouble() / measuredHeight.toDouble()
    return abs(ratio - targetRatio) <= 0.02
  }
}

data class QualityMetrics(
  val blurScore: Float,          // Laplacian variance; higher = sharper
  val glareFraction: Float,      // Fraction of near-white saturated pixels
  val clippingFraction: Float,   // Combined near-0 / near-255 ratio
  val colorShiftWarning: Boolean,
  val isBlurry: Boolean,
  val hasGlare: Boolean,
  val warningMessage: String? = null,
)

enum class AnnotationTool(val displayName: String) {
  PEN("Pen"),
  HIGHLIGHT("Highlight"),
  UNDERLINE("Underline"),
  STRIKETHROUGH("Strike"),
  RECTANGLE("Rect"),
  CIRCLE("Circle"),
  LINE("Line"),
  NOTE("Note"),
  SIGNATURE("Signature"),
  STAMP("Stamp"),
}

data class VectorAnnotation(
  val id: String,
  val tool: AnnotationTool,
  val colorHex: Long,
  val strokeWidthNorm: Float,
  val alpha: Float,
  val points: List<NormPoint> = emptyList(),
  val text: String? = null,
  val stampLabel: String? = null,
  val rectLeft: Float = 0f,
  val rectTop: Float = 0f,
  val rectRight: Float = 0f,
  val rectBottom: Float = 0f,
)

data class PdfInspection(
  val fileName: String,
  val fileSizeBytes: Long,
  val pageCount: Int,
  val firstPageWidthPt: Float,
  val firstPageHeightPt: Float,
  val isEncrypted: Boolean,
  val hasAcroForm: Boolean,
  val hasXfa: Boolean,
  val hasOutlines: Boolean,
  val hasAnnotations: Boolean,
  val hasJpx: Boolean,
  val sha256: String,
  val warnings: List<String>,
)

enum class PdfPageSize(val displayName: String, val shortLabel: String, val widthMm: Double, val heightMm: Double) {
  A4("A4 (210 × 297 mm)", "A4", 210.0, 297.0),
  A5("A5 (148 × 210 mm)", "A5", 148.0, 210.0),
  LETTER("Letter (216 × 279 mm)", "Letter", 215.9, 279.4),
  LEGAL("Legal (216 × 356 mm)", "Legal", 215.9, 355.6),
  PHOTO_4X6("4×6 (102 × 152 mm)", "4×6", 101.6, 152.4),
  A3("A3 (297 × 420 mm)", "A3", 297.0, 420.0),
  ORIGINAL("Original Ratio", "Orig", 0.0, 0.0),
}

enum class BuiltInStamp(val label: String, val colorHex: Long) {
  APPROVED("APPROVED", 0xFF1E6B4C),
  CONFIDENTIAL("CONFIDENTIAL", 0xFFA62C2B),
  PAID("PAID", 0xFF0D4F4F),
  COPY("COPY", 0xFF4D5858),
  DRAFT("DRAFT", 0xFFC96A1B),
  SCANNED("SCANNED", 0xFF154E4C),
}
