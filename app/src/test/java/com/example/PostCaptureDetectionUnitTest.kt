package com.example

import com.example.core.model.DocumentQuad
import com.example.core.model.NormPoint
import com.example.engine.scan.DocumentEdgeDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests verifying pure geometry and quad-reconciliation invariants
 * that keep live camera lock and post-capture crop selection consistent.
 */
class PostCaptureDetectionUnitTest {

  @Test
  fun mapQuadToFillCenter_cropsHorizontallyOnTallScreen() {
    val quad = DocumentQuad(
      NormPoint(0.25f, 0.25f),
      NormPoint(0.75f, 0.25f),
      NormPoint(0.75f, 0.75f),
      NormPoint(0.25f, 0.75f),
    )
    // Upright 4:3 frame (960x1280) displayed inside taller 1080x2400 screen via FILL_CENTER
    val pts = DocumentEdgeDetector.mapQuadToFillCenter(
      quad = quad,
      frameW = 960,
      frameH = 1280,
      viewW = 1080f,
      viewH = 2400f,
    )
    // scale = max(1080/960=1.125, 2400/1280=1.875) = 1.875 -> scaledW=1800, offsetX=-360
    assertEquals(90f, pts[0].first, 0.1f)
    assertEquals(600f, pts[0].second, 0.1f)
    assertEquals(990f, pts[2].first, 0.1f)
    assertEquals(1800f, pts[2].second, 0.1f)
  }

  @Test
  fun orderCornersAroundCentroid_alwaysStartsAtTopLeftClockwise() {
    val shuffled = listOf(
      NormPoint(0.85f, 0.80f), // BR
      NormPoint(0.15f, 0.82f), // BL
      NormPoint(0.18f, 0.12f), // TL
      NormPoint(0.82f, 0.15f), // TR
    )
    val ordered = DocumentEdgeDetector.orderCornersAroundCentroid(shuffled)
    assertEquals(0.18f, ordered.topLeft.x, 1e-4f)
    assertEquals(0.12f, ordered.topLeft.y, 1e-4f)
    assertEquals(0.82f, ordered.topRight.x, 1e-4f)
    assertEquals(0.85f, ordered.bottomRight.x, 1e-4f)
    assertEquals(0.15f, ordered.bottomLeft.x, 1e-4f)
    assertTrue(DocumentEdgeDetector.isValidConvexQuad(ordered))
  }

  @Test
  fun isValidConvexQuad_rejectsSelfIntersectingAndTinyQuads() {
    val bowtie = DocumentQuad(
      NormPoint(0.1f, 0.1f),
      NormPoint(0.9f, 0.9f),
      NormPoint(0.9f, 0.1f),
      NormPoint(0.1f, 0.9f),
    )
    assertFalse(DocumentEdgeDetector.isValidConvexQuad(bowtie))

    val tiny = DocumentQuad(
      NormPoint(0.45f, 0.45f),
      NormPoint(0.50f, 0.45f),
      NormPoint(0.50f, 0.50f),
      NormPoint(0.45f, 0.50f),
    )
    assertFalse(DocumentEdgeDetector.isValidConvexQuad(tiny))
  }

  @Test
  fun computeQuadIoU_distinguishesCloseRefinementFromWildJump() {
    val base = DocumentQuad(
      NormPoint(0.10f, 0.15f),
      NormPoint(0.90f, 0.15f),
      NormPoint(0.90f, 0.85f),
      NormPoint(0.10f, 0.85f),
    )
    val slightSnap = DocumentQuad(
      NormPoint(0.11f, 0.16f),
      NormPoint(0.89f, 0.16f),
      NormPoint(0.89f, 0.84f),
      NormPoint(0.11f, 0.84f),
    )
    val interiorDrift = DocumentQuad(
      NormPoint(0.25f, 0.30f),
      NormPoint(0.75f, 0.30f),
      NormPoint(0.75f, 0.70f),
      NormPoint(0.25f, 0.70f),
    )
    assertTrue(DocumentEdgeDetector.computeQuadIoU(base, slightSnap) >= 0.78f)
    assertTrue(DocumentEdgeDetector.computeQuadIoU(base, interiorDrift) < 0.72f)
  }

  @Test
  fun quadSmoother_locksAfterTwoHitsAndHoldsThroughBriefMisses() {
    val smoother = DocumentEdgeDetector.QuadSmoother(alpha = 0.35f)
    val q = DocumentQuad(
      NormPoint(0.1f, 0.1f),
      NormPoint(0.9f, 0.1f),
      NormPoint(0.9f, 0.9f),
      NormPoint(0.1f, 0.9f),
    )
    // First single frame does not flicker overlay on
    assertEquals(null, smoother.update(q))
    // Second consecutive hit locks overlay
    assertEquals(q, smoother.update(q))
    // Holds through 3 misses, clears on 4th
    assertTrue(smoother.update(null) != null)
    assertTrue(smoother.update(null) != null)
    assertTrue(smoother.update(null) != null)
    assertEquals(null, smoother.update(null))
  }

  @Test
  fun isQuadContainedIn_detectsInnerTableInsidePage() {
    val page = DocumentQuad(
      NormPoint(0.08f, 0.06f),
      NormPoint(0.92f, 0.08f),
      NormPoint(0.90f, 0.94f),
      NormPoint(0.10f, 0.92f),
    )
    val innerTable = DocumentQuad(
      NormPoint(0.18f, 0.25f),
      NormPoint(0.82f, 0.25f),
      NormPoint(0.82f, 0.72f),
      NormPoint(0.18f, 0.72f),
    )
    val overlappingOther = DocumentQuad(
      NormPoint(0.01f, 0.20f),
      NormPoint(0.70f, 0.20f),
      NormPoint(0.70f, 0.80f),
      NormPoint(0.01f, 0.80f),
    )
    assertTrue(DocumentEdgeDetector.isQuadContainedIn(innerTable, page))
    assertFalse(DocumentEdgeDetector.isQuadContainedIn(overlappingOther, page))
  }

  @Test
  fun selectBestQuadWithOuterPreference_prefersOuterPageOverInnerPrintedBox() {
    val outerPage = DocumentEdgeDetector.ScoredQuad(
      quad = DocumentQuad(
        NormPoint(0.08f, 0.07f),
        NormPoint(0.92f, 0.07f),
        NormPoint(0.92f, 0.93f),
        NormPoint(0.08f, 0.93f),
      ),
      score = 0.72,
      edgeSupport = 0.50,
      strategy = "otsu_clean",
      contrastScore = 0.65,
    )
    val innerBox = DocumentEdgeDetector.ScoredQuad(
      quad = DocumentQuad(
        NormPoint(0.20f, 0.25f),
        NormPoint(0.80f, 0.25f),
        NormPoint(0.80f, 0.70f),
        NormPoint(0.20f, 0.70f),
      ),
      score = 0.79, // slightly higher ink edge score, but enclosed inside outerPage
      edgeSupport = 0.82,
      strategy = "clean_canny",
      contrastScore = 0.40,
    )
    val picked = DocumentEdgeDetector.selectBestQuadWithOuterPreference(
      candidates = listOf(innerBox, outerPage),
      mode = DocumentEdgeDetector.DetectionMode.DOCUMENT,
    )
    assertEquals("otsu_clean", picked?.strategy)
  }

  @Test
  fun selectBestQuadWithOuterPreference_rejectsWeakOuterNoiseFrame() {
    val weakDeskFrame = DocumentEdgeDetector.ScoredQuad(
      quad = DocumentQuad(
        NormPoint(0.02f, 0.02f),
        NormPoint(0.98f, 0.02f),
        NormPoint(0.98f, 0.98f),
        NormPoint(0.02f, 0.98f),
      ),
      score = 0.68,
      edgeSupport = 0.16, // too weak
      strategy = "hough_lines",
      contrastScore = 0.12, // too low contrast
    )
    val strongCard = DocumentEdgeDetector.ScoredQuad(
      quad = DocumentQuad(
        NormPoint(0.22f, 0.30f),
        NormPoint(0.78f, 0.30f),
        NormPoint(0.78f, 0.65f),
        NormPoint(0.22f, 0.65f),
      ),
      score = 0.76,
      edgeSupport = 0.70,
      strategy = "lab_bg_dist",
      contrastScore = 0.78,
    )
    val picked = DocumentEdgeDetector.selectBestQuadWithOuterPreference(
      candidates = listOf(weakDeskFrame, strongCard),
      mode = DocumentEdgeDetector.DetectionMode.ID_CARD,
    )
    assertEquals("lab_bg_dist", picked?.strategy)
  }
}
