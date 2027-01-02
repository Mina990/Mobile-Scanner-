package com.example

import com.example.core.model.IdCardArrangement
import com.example.core.model.IdCardMode
import com.example.core.model.IdCardSlotItem
import com.example.core.model.IdCardSpec
import com.example.core.model.IdVerticalAlign
import com.example.core.model.PdfPageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdCardSpecRegressionTest {

  private fun cards(count: Int, includeBack: Boolean = true): List<IdCardSlotItem> =
    List(count) { idx ->
      IdCardSlotItem(id = "c${idx + 1}", number = idx + 1, includeBack = includeBack)
    }

  @Test
  fun a4PortraitThreePairs_placesFrontBesideBackPerRow() {
    for (arr in listOf(IdCardArrangement.STACKED, IdCardArrangement.SIDE_BY_SIDE)) {
      val plan = IdCardSpec.computeMultiCardPlan(
        cards = cards(3, includeBack = true),
        pageSize = PdfPageSize.A4,
        isLandscape = false,
        arrangement = arr,
      )
      assertTrue("Expected fit for A4 Portrait $arr", plan.fits)
      assertEquals(6, plan.frames.size)
      for (i in 1..3) {
        val f = plan.frames.first { it.label == "ID $i • F" }
        val b = plan.frames.first { it.label == "ID $i • B" }
        assertEquals("Front and Back share row Y for ID $i ($arr)", f.yMm, b.yMm, 0.01)
        assertTrue("Back sits to the right of Front for ID $i ($arr)", b.xMm > f.xMm)
        assertTrue("Left margin >= 10 mm", f.xMm >= 10.0 - 0.01)
        assertTrue("Right margin >= 10 mm", b.xMm + b.widthMm <= plan.pageWidthMm - 10.0 + 0.01)
      }
    }
  }

  @Test
  fun a4LandscapeStackedThreePairs_placesFrontBesideBackPerRow() {
    val plan = IdCardSpec.computeMultiCardPlan(
      cards = cards(3, includeBack = true),
      pageSize = PdfPageSize.A4,
      isLandscape = true,
      arrangement = IdCardArrangement.STACKED,
    )
    assertTrue(plan.fits)
    assertEquals(6, plan.frames.size)
    for (i in 1..3) {
      val f = plan.frames.first { it.label == "ID $i • F" }
      val b = plan.frames.first { it.label == "ID $i • B" }
      assertEquals(f.yMm, b.yMm, 0.01)
      assertTrue(b.xMm > f.xMm)
    }
  }

  @Test
  fun a4LandscapeSideBySideThreePairs_placesFrontsRowOverBacksRow() {
    val plan = IdCardSpec.computeMultiCardPlan(
      cards = cards(3, includeBack = true),
      pageSize = PdfPageSize.A4,
      isLandscape = true,
      arrangement = IdCardArrangement.SIDE_BY_SIDE,
      verticalAlign = IdVerticalAlign.CENTER,
    )
    assertTrue(plan.fits)
    assertEquals(6, plan.frames.size)
    val f1 = plan.frames.first { it.label == "ID 1 • F" }
    val f2 = plan.frames.first { it.label == "ID 2 • F" }
    val f3 = plan.frames.first { it.label == "ID 3 • F" }
    val b1 = plan.frames.first { it.label == "ID 1 • B" }
    val b2 = plan.frames.first { it.label == "ID 2 • B" }
    val b3 = plan.frames.first { it.label == "ID 3 • B" }
    assertEquals(f1.yMm, f2.yMm, 0.01)
    assertEquals(f2.yMm, f3.yMm, 0.01)
    assertEquals(b1.yMm, b2.yMm, 0.01)
    assertEquals(b2.yMm, b3.yMm, 0.01)
    assertTrue(b1.yMm > f1.yMm)
    assertEquals(f1.xMm, b1.xMm, 0.01)
    assertEquals(f2.xMm, b2.xMm, 0.01)
    assertEquals(f3.xMm, b3.xMm, 0.01)
  }

  @Test
  fun a4LandscapeCapsStackedAndSideBySideAtThreePairsOnly() {
    val fourStacked = IdCardSpec.computeMultiCardPlan(
      cards = cards(4, includeBack = true),
      pageSize = PdfPageSize.A4,
      isLandscape = true,
      arrangement = IdCardArrangement.STACKED,
    )
    val fourSide = IdCardSpec.computeMultiCardPlan(
      cards = cards(4, includeBack = true),
      pageSize = PdfPageSize.A4,
      isLandscape = true,
      arrangement = IdCardArrangement.SIDE_BY_SIDE,
    )
    val fourDuplex = IdCardSpec.computeMultiCardPlan(
      cards = cards(4, includeBack = true),
      pageSize = PdfPageSize.A4,
      isLandscape = true,
      arrangement = IdCardArrangement.TWO_PAGES,
    )
    assertFalse(fourStacked.fits)
    assertFalse(fourSide.fits)
    assertTrue(fourDuplex.fits)
  }

  @Test
  fun doubleSidedMirrorsBackHorizontallyBehindFront() {
    val plan = IdCardSpec.computeMultiCardPlan(
      cards = cards(3, includeBack = true),
      pageSize = PdfPageSize.A4,
      isLandscape = false,
      arrangement = IdCardArrangement.TWO_PAGES,
      verticalAlign = IdVerticalAlign.TOP,
    )
    assertTrue(plan.fits)
    for (i in 1..3) {
      val f = plan.frames.first { it.label == "ID $i • F" }
      val b = plan.frames.first { it.label == "ID $i • B" }
      assertEquals(0, f.pageIndex)
      assertEquals(1, b.pageIndex)
      assertEquals(f.yMm, b.yMm, 0.01)
      assertEquals(plan.pageWidthMm - f.xMm - f.widthMm, b.xMm, 0.01)
    }
  }

  @Test
  fun repeatModeExpandsId1CopiesAndA6FitsLandscapeOnly() {
    val expanded = IdCardSpec.expandEffectiveCards(
      cards = listOf(IdCardSlotItem(id = "card_1", number = 1, includeBack = true)),
      mode = IdCardMode.REPEAT,
      repeatCount = 3,
    )
    assertEquals(3, expanded.size)
    assertEquals("ID 1", expanded[0].label)
    assertEquals("ID 3", expanded[2].label)

    val a6Avail = IdCardSpec.computeDynamicAvailability(
      cards = cards(1, includeBack = true),
      selectedPaperSize = PdfPageSize.A6,
    )
    assertTrue(PdfPageSize.A6 in a6Avail.availablePaperSizes)
    assertTrue(true in a6Avail.availableOrientations)
    assertFalse(false in a6Avail.availableOrientations)
  }
}
