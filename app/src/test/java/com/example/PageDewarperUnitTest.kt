package com.example

import com.example.core.util.JsonCodec
import com.example.engine.image.ImageAdjustments
import com.example.engine.image.PageDewarper
import com.example.engine.ocr.OfflineOcrEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PageDewarperUnitTest {

  @Test
  fun fitQuadraticLine_recoversExactFlatAndCurvedBaselines() {
    val us = List(11) { i -> -1.0 + i * 0.2 }

    // Flat horizontal line y = 0.42
    val flatFit = PageDewarper.fitQuadraticLine(us, us.map { 0.42 })
    assertNotNull(flatFit)
    assertEquals(0.0, flatFit!!.a, 1e-6)
    assertEquals(0.0, flatFit.b, 1e-6)
    assertEquals(0.42, flatFit.c, 1e-6)
    assertEquals(0.0, flatFit.rmsErrorNorm, 1e-6)

    // Curved book line y = 0.035*u^2 - 0.01*u + 0.50
    val curvedYs = us.map { u -> 0.035 * u * u - 0.01 * u + 0.50 }
    val curvedFit = PageDewarper.fitQuadraticLine(us, curvedYs)
    assertNotNull(curvedFit)
    assertEquals(0.035, curvedFit!!.a, 1e-5)
    assertEquals(-0.01, curvedFit.b, 1e-5)
    assertEquals(0.50, curvedFit.c, 1e-5)
    assertTrue(curvedFit.rmsErrorNorm < 1e-5)
  }

  @Test
  fun solveDewarpField_requiresMinimumLinesAndRejectsOutliers() {
    val twoLines = listOf(
      PageDewarper.LineCurveFit(-0.5, 0.03, 0.0, 0.25, 0.001, 0.8),
      PageDewarper.LineCurveFit(0.5, 0.03, 0.0, 0.75, 0.001, 0.8),
    )
    assertNull(PageDewarper.solveDewarpField(twoLines))

    // 4 consistent curved lines + 1 wild outlier
    val withOutlier = listOf(
      PageDewarper.LineCurveFit(-0.6, 0.028, 0.002, 0.2, 0.001, 0.8),
      PageDewarper.LineCurveFit(-0.2, 0.030, 0.001, 0.4, 0.001, 0.8),
      PageDewarper.LineCurveFit(0.2, 0.029, 0.000, 0.6, 0.001, 0.8),
      PageDewarper.LineCurveFit(0.6, 0.031, 0.001, 0.8, 0.001, 0.8),
      PageDewarper.LineCurveFit(0.0, -0.095, 0.080, 0.5, 0.002, 0.7), // outlier
    )
    val field = PageDewarper.solveDewarpField(withOutlier)
    assertNotNull(field)
    assertEquals(4, field!!.lineCount)
    assertEquals(0.0295, field.a0, 0.005)
    assertTrue(field.maxBowNorm > 0.02)
  }

  @Test
  fun solveDewarpField_tracksConicalBookCurlLinearlyAlongY() {
    // Top lines curve upward (negative a), bottom lines curve downward (positive a)
    val lines = listOf(-0.8, -0.4, 0.0, 0.4, 0.8).map { v ->
      PageDewarper.LineCurveFit(
        yCenterNorm = v,
        a = 0.025 * v,
        b = 0.0,
        c = 0.5 + v * 0.4,
        rmsErrorNorm = 0.001,
        spanNorm = 0.85,
      )
    }
    val field = PageDewarper.solveDewarpField(lines)
    assertNotNull(field)
    assertTrue(abs(field!!.a0) < 0.004)
    assertEquals(0.025, field.a1, 0.003)
    assertTrue(field.deltaYNorm(1.0, 0.8) > 0.015)
    assertTrue(field.deltaYNorm(1.0, -0.8) < -0.015)
  }

  @Test
  fun jsonCodec_persistsDewarpAndDecodesLegacyJsonWithoutDewarp() {
    val original = ImageAdjustments(
      shadowRemoval = 0.72f,
      brightness = 0.05f,
      contrast = 0.12f,
      sharpness = 0.18f,
      saturation = -0.10f,
      glareCalm = 0.25f,
      dewarp = 0.68f,
    )
    val encoded = JsonCodec.encodeAdjustments(original)
    val decoded = JsonCodec.decodeAdjustments(encoded)
    assertEquals(0.68f, decoded.dewarp, 0.001f)
    assertEquals(0.72f, decoded.shadowRemoval, 0.001f)

    val legacy = """{"shadow":0.5,"brightness":0.1,"contrast":0.0,"sharpness":0.2,"saturation":0.0,"glare":0.3}"""
    val legacyDecoded = JsonCodec.decodeAdjustments(legacy)
    assertEquals(0.5f, legacyDecoded.shadowRemoval, 0.001f)
    assertEquals(0.0f, legacyDecoded.dewarp, 0.001f)
  }

  @Test
  fun normalizeOcrText_preservesArabicAndCollapsesExcessiveBlankLines() {
    val raw = "مرحبا بالعالم   \r\n\r\n\r\n\r\nClearScan OCR  \r\n"
    val clean = OfflineOcrEngine.normalizeOcrText(raw)
    assertEquals("مرحبا بالعالم\n\nClearScan OCR", clean)
  }
}
