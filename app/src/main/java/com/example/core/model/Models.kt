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
  ORIGINAL("Original", "Unmodified captured image"),
  NATURAL("Natural", "Balanced lighting & subtle paper white balance"),
  MAGIC_COLOR("Magic color", "Clean white paper, vivid ink & stamps"),
  BLACK_WHITE("B&W", "Anti-aliased crisp black & white print"),
  GRAYSCALE("Grayscale", "Even illumination & smooth gray levels"),
  SHARP_TEXT("Sharp text", "Clean white paper with edge-gated sharpness"),
  INK_SAVER("Ink saver", "Smooth white background to reduce toner"),
}

enum class EnhanceProfile(val displayName: String, val defaultFilter: FilterType) {
  DOCUMENT("Document", FilterType.ORIGINAL),
  ID_CARD("ID Card", FilterType.ORIGINAL),
  PHOTO("Photo", FilterType.ORIGINAL),
}

enum class SourceType {
  CAMERA,
  IMAGE_IMPORT,
  PDF_IMPORT,
  ID_CARD,
}

enum class IdCardLayout(val displayName: String, val summary: String) {
  ONE_PAGE("Layout A • 1 Page", "Front Y=40 mm, Back Y=203.02 mm, Gap 109.04 mm"),
  TWO_PAGES("Double Sided", "Front Page 1, Back mirrored Page 2"),
}

enum class IdCardArrangement(val displayName: String, val shortLabel: String) {
  STACKED("Stacked (Top / Bottom)", "Stacked"),
  SIDE_BY_SIDE("Side by Side (Left / Right)", "Side-by-Side"),
  TWO_PAGES("Double Sided (Duplex)", "Double Sided"),
}

enum class IdVerticalAlign(val shortLabel: String) {
  TOP("Top"),
  CENTER("Center"),
  BOTTOM("Bottom"),
}

enum class IdCardMode(val shortLabel: String) {
  DIFFERENT("Different IDs"),
  REPEAT("Repeat ID 1"),
}

enum class CardProfileType {
  ID1,
  CUSTOM,
}

data class IdCardSlotItem(
  val id: String,
  val number: Int,
  val includeBack: Boolean = true,
  val frontOriginalPath: String? = null,
  val frontRectifiedPath: String? = null,
  val backOriginalPath: String? = null,
  val backRectifiedPath: String? = null,
) {
  val label: String get() = "ID $number"
  val hasAnyMedia: Boolean
    get() = !frontOriginalPath.isNullOrBlank() ||
      !frontRectifiedPath.isNullOrBlank() ||
      !backOriginalPath.isNullOrBlank() ||
      !backRectifiedPath.isNullOrBlank()
}

data class PlacedCardFrame(
  val cardId: String,
  val label: String,       // e.g. "ID 1 • F"
  val isFront: Boolean,
  val pageIndex: Int,      // 0 = Page 1, 1 = Page 2
  val xMm: Double,
  val yMm: Double,
  val widthMm: Double,
  val heightMm: Double,
  val cornerRadiusMm: Double,
  val imagePath: String?,
)

data class MultiCardSheetPlan(
  val pageSize: PdfPageSize,
  val isLandscape: Boolean,
  val arrangement: IdCardArrangement,
  val verticalAlign: IdVerticalAlign,
  val pageWidthMm: Double,
  val pageHeightMm: Double,
  val marginMm: Double,
  val gapMm: Double,
  val maxCols: Int,
  val maxRows: Int,
  val maxFaceSlots: Int,        // max total card faces that fit on sheet
  val maxDuplexCards: Int,      // max full cards (front+back mirrored) in 2-page mode
  val usedSlots: Int,
  val canStacked: Boolean,
  val canSideBySide: Boolean,
  val canTwoPages: Boolean,
  val fits: Boolean,
  val atCapacity: Boolean,
  val canAddFrontOnlyCard: Boolean,
  val canEnableBackForAnotherCard: Boolean,
  val frames: List<PlacedCardFrame>,
  val statusMessage: String,
  val stackedUnavailableReason: String?,
  val sideBySideUnavailableReason: String?,
  val twoPagesUnavailableReason: String?,
)

data class IdLayoutAvailability(
  val availablePaperSizes: List<PdfPageSize>,
  val hiddenPaperSizes: List<PdfPageSize>,
  val availableOrientations: List<Boolean>, // false = Portrait, true = Landscape
  val hiddenOrientations: List<Boolean>,
  val paperHiddenReasons: Map<PdfPageSize, String>,
  val orientationHiddenReasons: Map<Boolean, String>,
)

data class IdCardPlacement(
  val pageSize: PdfPageSize,
  val isLandscape: Boolean,
  val arrangement: IdCardArrangement,
  val pageWidthMm: Double,
  val pageHeightMm: Double,
  val cardWidthMm: Double,
  val cardHeightMm: Double,
  val cornerRadiusMm: Double,
  val frontXMm: Double,
  val frontYMm: Double,
  val backXMm: Double,
  val backYMm: Double,
  val gapMm: Double,
  val fits: Boolean,
  val canSideBySide: Boolean,
  val canStacked: Boolean,
  val canTwoPages: Boolean,
  val statusMessage: String,
)

/**
 * Frozen ISO/IEC 7810 ID-1 constants and multi-paper exact-mm layout math (A4 / A5 / A6).
 * Strictly enforces >= 10 mm (1 cm) margin from ALL 4 edges of the paper, exact duplex
 * horizontal mirroring on Page 2, and Top/Center/Bottom alignment for Side-by-Side.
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

  // Strict minimum 1 cm (10.0 mm) margin from all 4 paper edges
  const val MIN_PAPER_MARGIN_MM = 10.0
  const val MIN_CARD_GAP_MM = 6.0

  const val ID1_PX_300DPI_W = 1011
  const val ID1_PX_300DPI_H = 638

  val ID_PAPER_SIZES: List<PdfPageSize> = listOf(PdfPageSize.A4, PdfPageSize.A5, PdfPageSize.A6)

  fun isAspectValid(measuredWidth: Float, measuredHeight: Float, targetRatio: Double = ID1_ASPECT_RATIO): Boolean {
    if (measuredHeight <= 0f) return false
    val ratio = measuredWidth.toDouble() / measuredHeight.toDouble()
    return abs(ratio - targetRatio) <= 0.02
  }

  /**
   * Expands the user's card list according to [mode]:
   * - [IdCardMode.DIFFERENT]: returns [cards] unchanged.
   * - [IdCardMode.REPEAT]: repeats the first card (ID 1) [repeatCount] times.
   */
  fun expandEffectiveCards(
    cards: List<IdCardSlotItem>,
    mode: IdCardMode,
    repeatCount: Int,
  ): List<IdCardSlotItem> {
    if (cards.isEmpty()) return emptyList()
    if (mode != IdCardMode.REPEAT) return cards
    val source = cards.first()
    val count = repeatCount.coerceAtLeast(1)
    return List(count) { idx ->
      source.copy(
        id = "${source.id}_copy_${idx + 1}",
        number = idx + 1,
      )
    }
  }

  /**
   * Computes exact multi-card placement across A4 / A5 / A6, Portrait / Landscape,
   * Stacked / Side-by-Side / 2-Pages Duplex, and Top / Center / Bottom alignment.
   *
   * Duplex mirroring guarantee in TWO_PAGES mode:
   * If a card's Front is at (xFront, yFront), its Back on Page 2 is placed at
   *   xBack = pageWidthMm - xFront - cardWidthMm
   *   yBack = yFront
   * so flipping the printed sheet left-to-right lands every Back directly behind its Front!
   */
  fun computeMultiCardPlan(
    cards: List<IdCardSlotItem>,
    pageSize: PdfPageSize,
    isLandscape: Boolean,
    arrangement: IdCardArrangement,
    verticalAlign: IdVerticalAlign = IdVerticalAlign.CENTER,
    cardW: Double = ID1_WIDTH_MM,
    cardH: Double = ID1_HEIGHT_MM,
    cornerR: Double = ID1_CORNER_RADIUS_MM,
  ): MultiCardSheetPlan {
    val baseW = if (pageSize.widthMm > 0.0) pageSize.widthMm else A4_WIDTH_MM
    val baseH = if (pageSize.heightMm > 0.0) pageSize.heightMm else A4_HEIGHT_MM
    val pageW = if (isLandscape) maxOf(baseW, baseH) else minOf(baseW, baseH)
    val pageH = if (isLandscape) minOf(baseW, baseH) else maxOf(baseW, baseH)
    val m = MIN_PAPER_MARGIN_MM
    val g = MIN_CARD_GAP_MM
    val orientName = if (isLandscape) "Landscape" else "Portrait"

    val usableW = (pageW - m * 2.0).coerceAtLeast(0.0)
    val usableH = (pageH - m * 2.0).coerceAtLeast(0.0)

    val maxCols = if (usableW + 0.01 < cardW) 0 else kotlin.math.floor((usableW + g + 0.01) / (cardW + g)).toInt().coerceAtLeast(1)
    val maxRows = if (usableH + 0.01 < cardH) 0 else kotlin.math.floor((usableH + g + 0.01) / (cardH + g)).toInt().coerceAtLeast(1)
    val singlePageCapacity = maxCols * maxRows

    val totalFaces = cards.sumOf { if (it.includeBack) 2 else 1 }
    val cardCount = cards.size
    val isA4Landscape = pageSize == PdfPageSize.A4 && isLandscape
    val anyCardHasBack = cards.any { it.includeBack }

    // Strict cap requested: max 3 Front & Back cards (6 faces) ONLY on A4 Landscape Stacked & Side-by-Side
    val stackedCapacity = if (isA4Landscape && anyCardHasBack) minOf(singlePageCapacity, 6) else singlePageCapacity
    val sideBySideCapacity = if (isA4Landscape && anyCardHasBack) minOf(singlePageCapacity, 6) else singlePageCapacity
    val twoPagesCapacity = singlePageCapacity

    // Check feasibility of each arrangement with current card count & strict 10 mm margins
    val minStackedH = cardH * 2.0 + g + m * 2.0
    val stackedReason: String? = when {
      maxCols < 1 || maxRows < 1 ->
        "Paper size is not enough for ${pageSize.shortLabel} $orientName with 1 cm margins (usable ${fmt1(usableW)}×${fmt1(usableH)} mm < ${fmt1(cardW)}×${fmt1(cardH)} mm)."
      totalFaces == 1 -> null
      maxRows < 2 ->
        "Paper height is not enough for stacked cards on ${pageSize.shortLabel} $orientName (${fmt1(pageH)} mm < ${fmt1(minStackedH)} mm with 1 cm margins)."
      isA4Landscape && anyCardHasBack && (cardCount > 3 || totalFaces > 6) ->
        "A4 Landscape Stacked allows up to 3 Front & Back cards (you have $cardCount)."
      totalFaces > stackedCapacity ->
        "${pageSize.shortLabel} $orientName fits up to $stackedCapacity card face(s) in Stacked mode (you have $totalFaces)."
      else -> null
    }
    val canStacked = stackedReason == null

    val minSideBySideW = cardW * 2.0 + g + m * 2.0
    val sideBySideReason: String? = when {
      maxCols < 1 || maxRows < 1 ->
        "Paper size is not enough for ${pageSize.shortLabel} $orientName with 1 cm margins (usable ${fmt1(usableW)}×${fmt1(usableH)} mm < ${fmt1(cardW)}×${fmt1(cardH)} mm)."
      maxCols < 2 ->
        "Paper width is not enough for side-by-side cards on ${pageSize.shortLabel} $orientName (${fmt1(pageW)} mm < ${fmt1(minSideBySideW)} mm with 1 cm margins)."
      isA4Landscape && anyCardHasBack && (cardCount > 3 || totalFaces > 6) ->
        "A4 Landscape Side-by-Side allows up to 3 Front & Back cards (you have $cardCount)."
      totalFaces > sideBySideCapacity ->
        "${pageSize.shortLabel} $orientName fits up to $sideBySideCapacity card face(s) side-by-side (you have $totalFaces)."
      else -> null
    }
    val canSideBySide = sideBySideReason == null

    val twoPagesReason: String? = when {
      maxCols < 1 || maxRows < 1 ->
        "Paper size is not enough for ${pageSize.shortLabel} $orientName with 1 cm margins (usable ${fmt1(usableW)}×${fmt1(usableH)} mm < ${fmt1(cardW)}×${fmt1(cardH)} mm)."
      cardCount > twoPagesCapacity ->
        "${pageSize.shortLabel} $orientName fits up to $twoPagesCapacity card(s) per Double Sided sheet (you have $cardCount)."
      else -> null
    }
    val canTwoPages = twoPagesReason == null

    val activeFits = when (arrangement) {
      IdCardArrangement.STACKED -> canStacked
      IdCardArrangement.SIDE_BY_SIDE -> canSideBySide
      IdCardArrangement.TWO_PAGES -> canTwoPages
    }

    val usedSlots = if (arrangement == IdCardArrangement.TWO_PAGES) cardCount else totalFaces
    val activeCapacity = when (arrangement) {
      IdCardArrangement.STACKED -> stackedCapacity
      IdCardArrangement.SIDE_BY_SIDE -> sideBySideCapacity
      IdCardArrangement.TWO_PAGES -> twoPagesCapacity
    }
    val atCapacity = activeCapacity == 0 || usedSlots >= activeCapacity
    val canAddFront = usedSlots + 1 <= activeCapacity
    val canAddBack = if (arrangement == IdCardArrangement.TWO_PAGES) true else usedSlots + 1 <= activeCapacity

    // Helper: places each card horizontally as [Front | Back] on its own row
    val frames = ArrayList<PlacedCardFrame>()
    fun addRowPerCardPairs(align: IdVerticalAlign?, spreadVertically: Boolean) {
      val rows = cards.size
      val gapX = if (maxCols >= 2) {
        val maxPossible = ((usableW - 2.0 * cardW)).coerceAtLeast(g)
        ((usableW - 2.0 * cardW) / 3.0).coerceIn(g, minOf(24.0, maxPossible))
      } else 0.0
      val pairW = if (anyCardHasBack) cardW * 2.0 + gapX else cardW
      val startX = m + (usableW - pairW) / 2.0
      val gapY = if (rows > 1 && spreadVertically) {
        ((usableH - rows * cardH) / (rows + 1)).coerceIn(g, 36.0)
      } else g
      val blockH = rows * cardH + (rows - 1) * gapY
      val startY = when (align) {
        IdVerticalAlign.TOP -> m
        IdVerticalAlign.BOTTOM -> (pageH - m - blockH).coerceAtLeast(m)
        else -> m + (usableH - blockH) / 2.0
      }
      cards.forEachIndexed { rowIdx, card ->
        val y = startY + rowIdx * (cardH + gapY)
        val frontX = if (card.includeBack) startX else m + (usableW - cardW) / 2.0
        frames.add(
          PlacedCardFrame(
            cardId = card.id,
            label = "${card.label} • F",
            isFront = true,
            pageIndex = 0,
            xMm = frontX,
            yMm = y,
            widthMm = cardW,
            heightMm = cardH,
            cornerRadiusMm = cornerR,
            imagePath = card.frontRectifiedPath,
          )
        )
        if (card.includeBack) {
          frames.add(
            PlacedCardFrame(
              cardId = card.id,
              label = "${card.label} • B",
              isFront = false,
              pageIndex = 0,
              xMm = startX + cardW + gapX,
              yMm = y,
              widthMm = cardW,
              heightMm = cardH,
              cornerRadiusMm = cornerR,
              imagePath = card.backRectifiedPath,
            )
          )
        }
      }
    }

    // Build exact placed frames
    if (maxCols >= 1 && maxRows >= 1) {
      when (arrangement) {
        IdCardArrangement.STACKED -> {
          val isFrozenSingleA4 =
            pageSize == PdfPageSize.A4 &&
              !isLandscape &&
              cards.size == 1 &&
              cards[0].includeBack &&
              abs(cardW - ID1_WIDTH_MM) < 0.01 &&
              abs(cardH - ID1_HEIGHT_MM) < 0.01

          // Each card sits horizontally as [Front | Back] on its own row for 2+ cards
          // (including A4 Portrait 3 cards & A4 Landscape 3 cards!)
          val useRowPerCard = cards.size >= 2 && anyCardHasBack && maxCols >= 2 && cards.size <= maxRows

          if (isFrozenSingleA4) {
            val c = cards[0]
            frames.add(PlacedCardFrame(c.id, "${c.label} • F", true, 0, LEFT_MARGIN_ID1_MM, FRONT_TOP_Y_MM, cardW, cardH, cornerR, c.frontRectifiedPath))
            frames.add(PlacedCardFrame(c.id, "${c.label} • B", false, 0, LEFT_MARGIN_ID1_MM, BACK_TOP_Y_MM, cardW, cardH, cornerR, c.backRectifiedPath))
          } else if (useRowPerCard) {
            addRowPerCardPairs(align = IdVerticalAlign.CENTER, spreadVertically = true)
          } else {
            // Fill vertically first (1 col per pair, then 2nd col if > maxRows!)
            val faceEntries = ArrayList<Triple<IdCardSlotItem, Boolean, String>>()
            for (c in cards) {
              faceEntries.add(Triple(c, true, "${c.label} • F"))
              if (c.includeBack) faceEntries.add(Triple(c, false, "${c.label} • B"))
            }
            val numColsUsed = ((faceEntries.size + maxRows - 1) / maxRows).coerceIn(1, maxCols)
            val numRowsUsed = if (numColsUsed == 1) faceEntries.size.coerceAtMost(maxRows) else maxRows
            val blockW = numColsUsed * cardW + (numColsUsed - 1) * g
            val gapY = if (numRowsUsed > 1) {
              ((usableH - numRowsUsed * cardH) / (numRowsUsed + 1)).coerceIn(g, 36.0)
            } else 0.0
            val blockH = numRowsUsed * cardH + (numRowsUsed - 1) * gapY
            val startX = m + (usableW - blockW) / 2.0
            val startY = m + (usableH - blockH) / 2.0
            faceEntries.forEachIndexed { idx, (card, isFront, lbl) ->
              if (idx >= stackedCapacity) return@forEachIndexed
              val col = idx / maxRows
              val row = idx % maxRows
              val x = startX + col * (cardW + g)
              val y = startY + row * (cardH + gapY)
              frames.add(
                PlacedCardFrame(
                  cardId = card.id,
                  label = lbl,
                  isFront = isFront,
                  pageIndex = 0,
                  xMm = x,
                  yMm = y,
                  widthMm = cardW,
                  heightMm = cardH,
                  cornerRadiusMm = cornerR,
                  imagePath = if (isFront) card.frontRectifiedPath else card.backRectifiedPath,
                )
              )
            }
          }
        }
        IdCardArrangement.SIDE_BY_SIDE -> {
          val effCols = maxCols.coerceAtLeast(1)
          // A4 Portrait with 3 Front+Back cards in Side-by-Side: each card's Front sits beside its Back
          val usePortraitRowPerCard = !isLandscape && cards.size == 3 && anyCardHasBack && effCols >= 2 && cards.size <= maxRows
          val cardChunks = cards.chunked(effCols)
          val totalBandRows = cardChunks.sumOf { chunk -> if (chunk.any { it.includeBack }) 2 else 1 }
          val usePairedFrontOverBack = cards.size >= 2 && anyCardHasBack && effCols >= 2 && totalBandRows <= maxRows

          if (usePortraitRowPerCard) {
            addRowPerCardPairs(align = verticalAlign, spreadVertically = false)
          } else if (usePairedFrontOverBack) {
            val blockH = totalBandRows * cardH + (totalBandRows - 1) * g
            var curY = when (verticalAlign) {
              IdVerticalAlign.TOP -> m
              IdVerticalAlign.CENTER -> m + (usableH - blockH) / 2.0
              IdVerticalAlign.BOTTOM -> (pageH - m - blockH).coerceAtLeast(m)
            }
            for (chunk in cardChunks) {
              val colsInBand = chunk.size
              val gapX = if (colsInBand > 1) {
                val maxPossible = ((usableW - colsInBand * cardW) / (colsInBand - 1)).coerceAtLeast(g)
                ((usableW - colsInBand * cardW) / (colsInBand + 1)).coerceIn(g, minOf(24.0, maxPossible))
              } else 0.0
              val bandW = colsInBand * cardW + (colsInBand - 1) * gapX
              val bandStartX = m + (usableW - bandW) / 2.0
              val bandHasBack = chunk.any { it.includeBack }
              val frontY = curY
              val backY = curY + cardH + g

              chunk.forEachIndexed { col, card ->
                val x = bandStartX + col * (cardW + gapX)
                frames.add(
                  PlacedCardFrame(
                    cardId = card.id,
                    label = "${card.label} • F",
                    isFront = true,
                    pageIndex = 0,
                    xMm = x,
                    yMm = frontY,
                    widthMm = cardW,
                    heightMm = cardH,
                    cornerRadiusMm = cornerR,
                    imagePath = card.frontRectifiedPath,
                  )
                )
                if (card.includeBack) {
                  frames.add(
                    PlacedCardFrame(
                      cardId = card.id,
                      label = "${card.label} • B",
                      isFront = false,
                      pageIndex = 0,
                      xMm = x,
                      yMm = backY,
                      widthMm = cardW,
                      heightMm = cardH,
                      cornerRadiusMm = cornerR,
                      imagePath = card.backRectifiedPath,
                    )
                  )
                }
              }
              curY += if (bandHasBack) (cardH * 2.0 + g * 2.0) else (cardH + g)
            }
          } else {
            val faceEntries = ArrayList<Triple<IdCardSlotItem, Boolean, String>>()
            for (c in cards) {
              faceEntries.add(Triple(c, true, "${c.label} • F"))
              if (c.includeBack) faceEntries.add(Triple(c, false, "${c.label} • B"))
            }
            val numColsUsed = faceEntries.size.coerceAtMost(effCols)
            val numRowsUsed = ((faceEntries.size + effCols - 1) / effCols).coerceIn(1, maxRows)
            val gapX = if (numColsUsed > 1) {
              val maxPossible = ((usableW - numColsUsed * cardW) / (numColsUsed - 1)).coerceAtLeast(g)
              ((usableW - numColsUsed * cardW) / (numColsUsed + 1)).coerceIn(g, minOf(24.0, maxPossible))
            } else 0.0
            val blockW = numColsUsed * cardW + (numColsUsed - 1) * gapX
            val blockH = numRowsUsed * cardH + (numRowsUsed - 1) * g
            val startX = m + (usableW - blockW) / 2.0
            val startY = when (verticalAlign) {
              IdVerticalAlign.TOP -> m
              IdVerticalAlign.CENTER -> m + (usableH - blockH) / 2.0
              IdVerticalAlign.BOTTOM -> (pageH - m - blockH).coerceAtLeast(m)
            }
            faceEntries.forEachIndexed { idx, (card, isFront, lbl) ->
              if (idx >= singlePageCapacity) return@forEachIndexed
              val row = idx / effCols
              val col = idx % effCols
              val x = startX + col * (cardW + gapX)
              val y = startY + row * (cardH + g)
              frames.add(
                PlacedCardFrame(
                  cardId = card.id,
                  label = lbl,
                  isFront = isFront,
                  pageIndex = 0,
                  xMm = x,
                  yMm = y,
                  widthMm = cardW,
                  heightMm = cardH,
                  cornerRadiusMm = cornerR,
                  imagePath = if (isFront) card.frontRectifiedPath else card.backRectifiedPath,
                )
              )
            }
          }
        }
        IdCardArrangement.TWO_PAGES -> {
          // Page 1: all Fronts. Page 2: each Back MIRRORED horizontally (xBack = pageW - xFront - cardW, yBack = yFront)!
          val effCols = maxCols.coerceAtLeast(1)
          val numColsUsed = cardCount.coerceAtMost(effCols)
          val numRowsUsed = ((cardCount + effCols - 1) / effCols).coerceIn(1, maxRows)
          val gapX = if (numColsUsed > 1) {
            ((usableW - numColsUsed * cardW) / (numColsUsed + 1)).coerceIn(g, 24.0)
          } else 0.0
          val gapY = if (numRowsUsed > 1) {
            ((usableH - numRowsUsed * cardH) / (numRowsUsed + 1)).coerceIn(g, 24.0)
          } else 0.0
          val blockW = numColsUsed * cardW + (numColsUsed - 1) * gapX
          val blockH = numRowsUsed * cardH + (numRowsUsed - 1) * gapY
          val startX = m + (usableW - blockW) / 2.0
          val startY = when {
            pageSize == PdfPageSize.A4 && !isLandscape && cardCount == 1 && verticalAlign == IdVerticalAlign.TOP -> FRONT_TOP_Y_MM
            verticalAlign == IdVerticalAlign.TOP -> m
            verticalAlign == IdVerticalAlign.CENTER -> m + (usableH - blockH) / 2.0
            else -> (pageH - m - blockH).coerceAtLeast(m)
          }

          cards.forEachIndexed { idx, card ->
            if (idx >= singlePageCapacity) return@forEachIndexed
            val row = idx / effCols
            val col = idx % effCols
            val frontX = startX + col * (cardW + gapX)
            val frontY = startY + row * (cardH + gapY)
            frames.add(
              PlacedCardFrame(
                cardId = card.id,
                label = "${card.label} • F",
                isFront = true,
                pageIndex = 0,
                xMm = frontX,
                yMm = frontY,
                widthMm = cardW,
                heightMm = cardH,
                cornerRadiusMm = cornerR,
                imagePath = card.frontRectifiedPath,
              )
            )
            if (card.includeBack) {
              // Exact horizontal mirror for duplex left-right sheet flip:
              // rightMargin(Front) == leftMargin(Back), topMargin(Front) == topMargin(Back)
              val backX = pageW - frontX - cardW
              frames.add(
                PlacedCardFrame(
                  cardId = card.id,
                  label = "${card.label} • B",
                  isFront = false,
                  pageIndex = 1,
                  xMm = backX,
                  yMm = frontY,
                  widthMm = cardW,
                  heightMm = cardH,
                  cornerRadiusMm = cornerR,
                  imagePath = card.backRectifiedPath,
                )
              )
            }
          }
        }
      }
    }

    val status = when {
      !activeFits -> when (arrangement) {
        IdCardArrangement.STACKED -> stackedReason ?: "Paper size is not enough for Stacked."
        IdCardArrangement.SIDE_BY_SIDE -> sideBySideReason ?: "Paper size is not enough for Side-by-Side."
        IdCardArrangement.TWO_PAGES -> twoPagesReason ?: "Paper size is not enough for Double Sided."
      }
      arrangement == IdCardArrangement.TWO_PAGES ->
        "Fits ${pageSize.shortLabel} $orientName • Double Sided (auto-duplex when supported) • $usedSlots/$activeCapacity card(s)"
      arrangement == IdCardArrangement.SIDE_BY_SIDE ->
        "Fits ${pageSize.shortLabel} $orientName • Side-by-Side (${verticalAlign.shortLabel}) • $usedSlots/$activeCapacity face(s)"
      else ->
        "Fits ${pageSize.shortLabel} $orientName • Stacked • $usedSlots/$activeCapacity face(s)"
    }

    return MultiCardSheetPlan(
      pageSize = pageSize,
      isLandscape = isLandscape,
      arrangement = arrangement,
      verticalAlign = verticalAlign,
      pageWidthMm = pageW,
      pageHeightMm = pageH,
      marginMm = m,
      gapMm = g,
      maxCols = maxCols,
      maxRows = maxRows,
      maxFaceSlots = singlePageCapacity,
      maxDuplexCards = singlePageCapacity,
      usedSlots = usedSlots,
      canStacked = canStacked,
      canSideBySide = canSideBySide,
      canTwoPages = canTwoPages,
      fits = activeFits,
      atCapacity = atCapacity,
      canAddFrontOnlyCard = canAddFront,
      canEnableBackForAnotherCard = canAddBack,
      frames = frames,
      statusMessage = status,
      stackedUnavailableReason = stackedReason,
      sideBySideUnavailableReason = sideBySideReason,
      twoPagesUnavailableReason = twoPagesReason,
    )
  }

  /**
   * Computes which paper sizes (A4 / A5 / A6) and orientations (Portrait / Landscape)
   * can fit ALL current cards under at least one arrangement with strict 1 cm margins.
   * Unavailable sizes and orientations are hidden dynamically in the UI.
   */
  fun computeDynamicAvailability(
    cards: List<IdCardSlotItem>,
    selectedPaperSize: PdfPageSize,
    cardW: Double = ID1_WIDTH_MM,
    cardH: Double = ID1_HEIGHT_MM,
    cornerR: Double = ID1_CORNER_RADIUS_MM,
  ): IdLayoutAvailability {
    val availableSizes = mutableListOf<PdfPageSize>()
    val hiddenSizes = mutableListOf<PdfPageSize>()
    val paperReasons = linkedMapOf<PdfPageSize, String>()

    fun canFitInAnyArrangement(size: PdfPageSize, landscape: Boolean): Boolean {
      val check = computeMultiCardPlan(
        cards = cards,
        pageSize = size,
        isLandscape = landscape,
        arrangement = IdCardArrangement.TWO_PAGES,
        cardW = cardW,
        cardH = cardH,
        cornerR = cornerR,
      )
      return check.canStacked || check.canSideBySide || check.canTwoPages
    }

    for (size in ID_PAPER_SIZES) {
      val portraitOk = canFitInAnyArrangement(size, false)
      val landscapeOk = canFitInAnyArrangement(size, true)
      if (portraitOk || landscapeOk) {
        availableSizes.add(size)
      } else {
        hiddenSizes.add(size)
        val probe = computeMultiCardPlan(
          cards = cards,
          pageSize = size,
          isLandscape = true,
          arrangement = IdCardArrangement.TWO_PAGES,
          cardW = cardW,
          cardH = cardH,
          cornerR = cornerR,
        )
        paperReasons[size] = probe.twoPagesUnavailableReason
          ?: "${size.shortLabel} cannot fit ${cards.size} card(s) with 1 cm margins."
      }
    }

    val effectivePaper = if (selectedPaperSize in availableSizes) {
      selectedPaperSize
    } else {
      availableSizes.firstOrNull() ?: selectedPaperSize
    }

    val availableOrientations = mutableListOf<Boolean>()
    val hiddenOrientations = mutableListOf<Boolean>()
    val orientationReasons = linkedMapOf<Boolean, String>()

    for (landscape in listOf(false, true)) {
      if (canFitInAnyArrangement(effectivePaper, landscape)) {
        availableOrientations.add(landscape)
      } else {
        hiddenOrientations.add(landscape)
        val probe = computeMultiCardPlan(
          cards = cards,
          pageSize = effectivePaper,
          isLandscape = landscape,
          arrangement = IdCardArrangement.TWO_PAGES,
          cardW = cardW,
          cardH = cardH,
          cornerR = cornerR,
        )
        val orientName = if (landscape) "Landscape" else "Portrait"
        orientationReasons[landscape] = probe.twoPagesUnavailableReason
          ?: "${effectivePaper.shortLabel} $orientName cannot fit all ${cards.size} card(s) with 1 cm margins."
      }
    }

    return IdLayoutAvailability(
      availablePaperSizes = availableSizes,
      hiddenPaperSizes = hiddenSizes,
      availableOrientations = availableOrientations,
      hiddenOrientations = hiddenOrientations,
      paperHiddenReasons = paperReasons,
      orientationHiddenReasons = orientationReasons,
    )
  }

  private fun fmt1(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)

  /** Backward-compatible single-card helper delegating to [computeMultiCardPlan]. */
  fun computePlacement(
    pageSize: PdfPageSize,
    isLandscape: Boolean,
    arrangement: IdCardArrangement,
    cardW: Double = ID1_WIDTH_MM,
    cardH: Double = ID1_HEIGHT_MM,
    cornerR: Double = ID1_CORNER_RADIUS_MM,
  ): IdCardPlacement {
    val plan = computeMultiCardPlan(
      cards = listOf(IdCardSlotItem(id = "default", number = 1, includeBack = true)),
      pageSize = pageSize,
      isLandscape = isLandscape,
      arrangement = arrangement,
      cardW = cardW,
      cardH = cardH,
      cornerR = cornerR,
    )
    val f = plan.frames.firstOrNull { it.isFront }
    val b = plan.frames.firstOrNull { !it.isFront }
    return IdCardPlacement(
      pageSize = pageSize,
      isLandscape = isLandscape,
      arrangement = arrangement,
      pageWidthMm = plan.pageWidthMm,
      pageHeightMm = plan.pageHeightMm,
      cardWidthMm = cardW,
      cardHeightMm = cardH,
      cornerRadiusMm = cornerR,
      frontXMm = f?.xMm ?: MIN_PAPER_MARGIN_MM,
      frontYMm = f?.yMm ?: MIN_PAPER_MARGIN_MM,
      backXMm = b?.xMm ?: MIN_PAPER_MARGIN_MM,
      backYMm = b?.yMm ?: (MIN_PAPER_MARGIN_MM + cardH + MIN_CARD_GAP_MM),
      gapMm = plan.gapMm,
      fits = plan.fits,
      canSideBySide = plan.canSideBySide,
      canStacked = plan.canStacked,
      canTwoPages = plan.canTwoPages,
      statusMessage = plan.statusMessage,
    )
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
  A6("A6 (105 × 148 mm)", "A6", 105.0, 148.0),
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
