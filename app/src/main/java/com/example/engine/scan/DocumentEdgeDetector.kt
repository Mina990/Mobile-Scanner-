package com.example.engine.scan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.Log
import com.example.core.model.DocumentQuad
import com.example.core.model.IdCardSpec
import com.example.core.model.NormPoint
import com.example.core.model.QualityMetrics
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Multi-strategy OpenCV 4.13.0 document & ID card boundary detection and perspective rectification engine.
 *
 * Key capabilities:
 *  - Supports BOTH light/white paper documents AND colored/dark/rounded-corner ID cards on light or dark surfaces.
 *  - Uses 5 complementary segmentation pipelines (LAB border-color distance, HSV paper mask, Otsu + Inverted Otsu,
 *    Adaptive Threshold, and CLAHE Auto-Canny).
 *  - Extracts contours with RETR_LIST (so cards lying inside table mats or frames are never dropped).
 *  - Recovers sharp perspective corners from rounded-corner ID cards via collinear edge merging & line intersection.
 *  - Scores candidates with Sobel perimeter edge support, weakest-side check, unsigned LAB contrast, angle regularity,
 *    area plausibility, and optional ID-1 aspect ratio hint.
 *  - Refines the winning quad perpendicular to each edge along the gradient magnitude map.
 */
object DocumentEdgeDetector {

  private const val TAG = "DocumentEdgeDetector"

  enum class DetectionMode { DOCUMENT, ID_CARD }

  data class DetectionResult(
    val quad: DocumentQuad,
    val confidence: Float,
    val strategy: String,
  )

  private data class ScoredQuad(
    val quad: DocumentQuad,
    val score: Double,
    val edgeSupport: Double,
    val strategy: String,
  )

  private data class EdgeSegment(
    val p1: Point,
    val p2: Point,
    val length: Double,
    val dx: Double,
    val dy: Double,
  )

  @Volatile
  private var openCvInitAttempted = false

  @Volatile
  private var openCvAvailable = false

  private fun ensureOpenCv(): Boolean {
    if (openCvAvailable) return true
    if (!openCvInitAttempted) {
      openCvInitAttempted = true
      openCvAvailable = runCatching { OpenCVLoader.initLocal() }
        .onFailure { Log.w(TAG, "OpenCVLoader.initLocal() threw: ${it.message}") }
        .getOrDefault(false)
      Log.i(TAG, "OpenCV initialized: $openCvAvailable")
    }
    return openCvAvailable
  }

  /**
   * Lightweight fused luminance + LAB color-jump edge map for instant (< 0.1ms) magnetic
   * corner and whole-edge snapping while the user drags dots in [CropEditorScreen].
   */
  class EdgeSnapMap(
    val width: Int,
    val height: Int,
    private val fusedGrad: FloatArray,
    private val gxAbs: FloatArray,
    private val gyAbs: FloatArray,
  ) {
    /**
     * Searches within [radiusNorm] around ([normX], [normY]) for the strongest real edge or
     * corner intersection. Strongly boosts two-axis corner junctions so dots magnetically click
     * onto card/paper corners! Returns Pair(snappedPoint, didSnap).
     */
    fun snapCorner(normX: Float, normY: Float, radiusNorm: Float = 0.032f): Pair<NormPoint, Boolean> {
      val cx = normX * (width - 1)
      val cy = normY * (height - 1)
      val radPx = max(4, (min(width, height) * radiusNorm).toInt())
      val minX = (cx - radPx).toInt().coerceIn(1, width - 2)
      val maxX = (cx + radPx).toInt().coerceIn(1, width - 2)
      val minY = (cy - radPx).toInt().coerceIn(1, height - 2)
      val maxY = (cy + radPx).toInt().coerceIn(1, height - 2)

      var bestScore = 0.24f
      var bestX = cx
      var bestY = cy
      var snapped = false
      val radSq = (radPx * radPx).toFloat().coerceAtLeast(1f)

      for (y in minY..maxY) {
        val row = y * width
        val dy = y - cy
        for (x in minX..maxX) {
          val dx = x - cx
          val dSq = dx * dx + dy * dy
          if (dSq > radSq) continue
          val idx = row + x
          val g = fusedGrad[idx]
          if (g < 0.22f) continue

          // Boost genuine corners where BOTH horizontal & vertical edge gradients peak nearby
          val ax = gxAbs[idx]
          val ay = gyAbs[idx]
          val cornerBoost = 1f + 0.55f * min(ax, ay)
          val prox = 1f - 0.35f * (dSq / radSq)
          val score = g * cornerBoost * prox
          if (score > bestScore) {
            bestScore = score
            bestX = x.toFloat()
            bestY = y.toFloat()
            snapped = true
          }
        }
      }
      if (!snapped) return NormPoint(normX, normY) to false
      return NormPoint(
        (bestX / (width - 1).coerceAtLeast(1)).coerceIn(0.004f, 0.996f),
        (bestY / (height - 1).coerceAtLeast(1)).coerceIn(0.004f, 0.996f),
      ) to true
    }

    /**
     * Searches perpendicular to segment ([a], [b]) within [searchNorm] for the consensus edge ridge
     * offset. Magnetically aligns an entire dragged side right onto a paper or ID card border!
     */
    fun snapEdge(a: NormPoint, b: NormPoint, searchNorm: Float = 0.026f): Triple<NormPoint, NormPoint, Boolean> {
      val ax = a.x * (width - 1); val ay = a.y * (height - 1)
      val bx = b.x * (width - 1); val by = b.y * (height - 1)
      val len = hypot((bx - ax).toDouble(), (by - ay).toDouble())
      if (len < 12.0) return Triple(a, b, false)
      val tx = (bx - ax) / len
      val ty = (by - ay) / len
      val nx = -ty
      val ny = tx
      val searchPx = max(3, (min(width, height) * searchNorm).toInt())

      var bestShift = 0
      var bestTotal = 0.0
      var baselineTotal = 0.0
      val stations = 14
      for (shift in -searchPx..searchPx) {
        var sum = 0.0
        for (k in 0 until stations) {
          val u = 0.14 + 0.72 * (k.toDouble() / (stations - 1))
          val px = (ax + (bx - ax) * u + nx * shift).toInt()
          val py = (ay + (by - ay) * u + ny * shift).toInt()
          if (px !in 1 until width - 1 || py !in 1 until height - 1) continue
          sum += fusedGrad[py * width + px]
        }
        val avg = sum / stations
        if (shift == 0) baselineTotal = avg
        val weighted = avg * (1.0 - 0.12 * abs(shift).toDouble() / searchPx)
        if (weighted > bestTotal) {
          bestTotal = weighted
          bestShift = shift
        }
      }

      if (bestTotal < 0.24 || bestTotal <= baselineTotal + 0.025) {
        return Triple(a, b, false)
      }
      val dxNorm = (nx * bestShift / (width - 1).coerceAtLeast(1)).toFloat()
      val dyNorm = (ny * bestShift / (height - 1).coerceAtLeast(1)).toFloat()
      return Triple(
        NormPoint((a.x + dxNorm).coerceIn(0.004f, 0.996f), (a.y + dyNorm).coerceIn(0.004f, 0.996f)),
        NormPoint((b.x + dxNorm).coerceIn(0.004f, 0.996f), (b.y + dyNorm).coerceIn(0.004f, 0.996f)),
        true,
      )
    }
  }

  /**
   * Precomputes an [EdgeSnapMap] from a loaded crop bitmap using OpenCV median-denoised
   * luminance Sobel + 3-channel LAB abrupt color-transition gradients.
   */
  fun buildEdgeSnapMap(bitmap: Bitmap): EdgeSnapMap? {
    if (!ensureOpenCv()) return null
    val safeBmp = ensureArgb8888(bitmap)
    val maxSide = 480.0
    val scale = maxSide / max(safeBmp.width, safeBmp.height).coerceAtLeast(1)
    val w = (safeBmp.width * scale).toInt().coerceAtLeast(48)
    val h = (safeBmp.height * scale).toInt().coerceAtLeast(48)
    val scaled = if (scale < 0.99) Bitmap.createScaledBitmap(safeBmp, w, h, true) else safeBmp
    val rgba = Mat(); val rgb = Mat(); val lab = Mat(); val gray = Mat()
    val median = Mat(); val denoised = Mat(); val fused = Mat()
    val gx = Mat(); val gy = Mat(); val gxA = Mat(); val gyA = Mat()
    return try {
      Utils.bitmapToMat(scaled, rgba)
      Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
      Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
      Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
      Imgproc.medianBlur(gray, median, 5)
      Imgproc.GaussianBlur(median, denoised, Size(3.0, 3.0), 0.0)
      buildFusedGradientMap(denoised, lab, fused)

      Imgproc.Sobel(denoised, gx, CvType.CV_32F, 1, 0, 3)
      Imgproc.Sobel(denoised, gy, CvType.CV_32F, 0, 1, 3)
      Core.absdiff(gx, Scalar(0.0), gxA)
      Core.absdiff(gy, Scalar(0.0), gyA)
      val maxGx = Core.minMaxLoc(gxA).maxVal.coerceAtLeast(30.0) * 0.45
      val maxGy = Core.minMaxLoc(gyA).maxVal.coerceAtLeast(30.0) * 0.45
      gxA.convertTo(gxA, CvType.CV_32F, 1.0 / maxGx, 0.0)
      gyA.convertTo(gyA, CvType.CV_32F, 1.0 / maxGy, 0.0)
      Core.min(gxA, Scalar(1.0), gxA)
      Core.min(gyA, Scalar(1.0), gyA)

      EdgeSnapMap(
        width = w,
        height = h,
        fusedGrad = FloatArray(w * h).also { fused.get(0, 0, it) },
        gxAbs = FloatArray(w * h).also { gxA.get(0, 0, it) },
        gyAbs = FloatArray(w * h).also { gyA.get(0, 0, it) },
      )
    } catch (_: Throwable) {
      null
    } finally {
      rgba.release(); rgb.release(); lab.release(); gray.release()
      median.release(); denoised.release(); fused.release()
      gx.release(); gy.release(); gxA.release(); gyA.release()
      if (scaled !== safeBmp) scaled.recycle()
      if (safeBmp !== bitmap) safeBmp.recycle()
    }
  }

  /**
   * Returns a confident [DocumentQuad] for the image, or null if no clear paper/card border was detected.
   */
  fun detectQuadOrNull(
    bitmap: Bitmap,
    mode: DetectionMode = DetectionMode.DOCUMENT,
  ): DetectionResult? {
    if (!ensureOpenCv()) {
      Log.w(TAG, "OpenCV unavailable — skipping auto-detection")
      return null
    }
    val safeBitmap = ensureArgb8888(bitmap)
    return try {
      detectWithOpenCv(safeBitmap, mode)
    } catch (t: Throwable) {
      Log.e(TAG, "detectWithOpenCv failed: ${t.message}", t)
      null
    } finally {
      if (safeBitmap !== bitmap) safeBitmap.recycle()
    }
  }

  /** Convenience wrapper returning [DocumentQuad.FULL] when no clear border is detected. */
  fun detectQuad(
    bitmap: Bitmap,
    mode: DetectionMode = DetectionMode.DOCUMENT,
  ): DocumentQuad = detectQuadOrNull(bitmap, mode)?.quad ?: DocumentQuad.FULL

  private fun ensureArgb8888(src: Bitmap): Bitmap {
    if (src.config == Bitmap.Config.ARGB_8888) return src
    return src.copy(Bitmap.Config.ARGB_8888, false) ?: src
  }

  private fun detectWithOpenCv(bitmap: Bitmap, mode: DetectionMode): DetectionResult? {
    // High-precision still-photo analysis: take all the time needed for sharpest border lock
    val maxSide = 1280.0
    val scale = maxSide / max(bitmap.width, bitmap.height).coerceAtLeast(1)
    val w = (bitmap.width * scale).toInt().coerceAtLeast(64)
    val h = (bitmap.height * scale).toInt().coerceAtLeast(64)
    val scaled = if (scale < 0.99) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap

    val rgba = Mat()
    val rgb = Mat()
    val rgbSmooth = Mat()
    val lab = Mat()
    val hsv = Mat()
    val gray = Mat()
    val median = Mat()
    val denoised = Mat()
    val gradMag = Mat()

    try {
      Utils.bitmapToMat(scaled, rgba)
      Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
      // Edge-preserving bilateral filter suppresses wood grain/cloth weave/halftones while keeping card & paper borders razor sharp!
      Imgproc.bilateralFilter(rgb, rgbSmooth, 9, 42.0, 42.0)
      Imgproc.cvtColor(rgbSmooth, lab, Imgproc.COLOR_RGB2Lab)
      Imgproc.cvtColor(rgbSmooth, hsv, Imgproc.COLOR_RGB2HSV)
      Imgproc.cvtColor(rgbSmooth, gray, Imgproc.COLOR_RGB2GRAY)

      // Median blur suppresses printed text inside the sheet without softening straight outer boundaries
      Imgproc.medianBlur(gray, median, 5)
      Imgproc.GaussianBlur(median, denoised, Size(3.0, 3.0), 0.0)
      median.release()

      // Fuse luminance Sobel with 3-channel LAB color gradient so abrupt background color shifts register strongly
      buildFusedGradientMap(denoised, lab, gradMag)

      // Extract raw byte arrays once for ultra-fast perimeter edge scoring & paper-color modeling in Kotlin
      val gradData = FloatArray(w * h)
      gradMag.get(0, 0, gradData)
      val labData = ByteArray(w * h * 3)
      lab.get(0, 0, labData)

      val imageArea = (w * h).toDouble()
      val minAreaRatio = if (mode == DetectionMode.ID_CARD) 0.04 else 0.07
      val candidates = mutableListOf<ScoredQuad>()

      val kLarge = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(11.0, 11.0))
      val kMed = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
      val kSmall = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
      val kTiny = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))

      try {
        // Strategy 1: LAB border-color distance mask (works equally for WHITE paper & DARK/COLORED ID cards!)
        val labMask = buildLabBackgroundMask(labData, w, h, kLarge, kMed)
        try {
          collectCandidates(
            binary = labMask,
            gradData = gradData,
            labData = labData,
            w = w, h = h,
            imageArea = imageArea,
            minAreaRatio = minAreaRatio,
            mode = mode,
            strategy = "lab_bg_dist",
            candidates = candidates,
          )
        } finally {
          labMask.release()
        }

        // Strategy 2: HSV bright low-saturation paper mask (daylight AND warm-indoor lighting!)
        val hsvPaper = Mat()
        try {
          for ((sMax, vMin) in listOf(74.0 to 132.0, 108.0 to 100.0)) {
            Core.inRange(hsv, Scalar(0.0, 0.0, vMin), Scalar(180.0, sMax, 255.0), hsvPaper)
            Imgproc.morphologyEx(hsvPaper, hsvPaper, Imgproc.MORPH_CLOSE, kLarge)
            Imgproc.morphologyEx(hsvPaper, hsvPaper, Imgproc.MORPH_OPEN, kMed)
            collectCandidates(
              binary = hsvPaper,
              gradData = gradData,
              labData = labData,
              w = w, h = h,
              imageArea = imageArea,
              minAreaRatio = minAreaRatio,
              mode = mode,
              strategy = "hsv_paper",
              candidates = candidates,
            )
          }
        } finally {
          hsvPaper.release()
        }

        // Strategy 3: Grayscale Otsu AND Inverted Otsu (handles both bright-on-dark and dark-on-bright cards!)
        val otsu = Mat()
        val otsuInv = Mat()
        try {
          Imgproc.threshold(denoised, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
          Imgproc.morphologyEx(otsu, otsu, Imgproc.MORPH_CLOSE, kMed)
          Imgproc.morphologyEx(otsu, otsu, Imgproc.MORPH_OPEN, kSmall)
          collectCandidates(
            binary = otsu,
            gradData = gradData,
            labData = labData,
            w = w, h = h,
            imageArea = imageArea,
            minAreaRatio = minAreaRatio,
            mode = mode,
            strategy = "otsu",
            candidates = candidates,
          )

          Core.bitwise_not(otsu, otsuInv)
          Imgproc.morphologyEx(otsuInv, otsuInv, Imgproc.MORPH_CLOSE, kMed)
          Imgproc.morphologyEx(otsuInv, otsuInv, Imgproc.MORPH_OPEN, kSmall)
          collectCandidates(
            binary = otsuInv,
            gradData = gradData,
            labData = labData,
            w = w, h = h,
            imageArea = imageArea,
            minAreaRatio = minAreaRatio,
            mode = mode,
            strategy = "otsu_inv",
            candidates = candidates,
          )
        } finally {
          otsu.release()
          otsuInv.release()
        }

        // Strategy 4: CLAHE + Auto-Canny (median-derived dual thresholds) + gentle morphological close
        val claheOut = Mat()
        val autoCanny = Mat()
        val cannyFilled = Mat()
        val clahe = Imgproc.createCLAHE(2.2, Size(8.0, 8.0))
        try {
          clahe.apply(denoised, claheOut)
          val med = approximateMedian(claheOut)
          for (sigma in doubleArrayOf(0.28, 0.45)) {
            val low = ((1.0 - sigma) * med).coerceIn(18.0, 120.0)
            val high = ((1.0 + sigma) * med).coerceIn(60.0, 220.0)
            Imgproc.Canny(claheOut, autoCanny, low, high)
            Imgproc.dilate(autoCanny, cannyFilled, kTiny)
            Imgproc.morphologyEx(cannyFilled, cannyFilled, Imgproc.MORPH_CLOSE, kMed)
            collectCandidates(
              binary = cannyFilled,
              gradData = gradData,
              labData = labData,
              w = w, h = h,
              imageArea = imageArea,
              minAreaRatio = minAreaRatio,
              mode = mode,
              strategy = "clahe_canny",
              candidates = candidates,
            )
          }
        } finally {
          claheOut.release()
          autoCanny.release()
          cannyFilled.release()
        }

        // Strategy 5: Adaptive threshold inverted (catches low-contrast edges under uneven shadows)
        val adapt = Mat()
        try {
          Imgproc.adaptiveThreshold(
            denoised, adapt, 255.0,
            Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
            Imgproc.THRESH_BINARY_INV,
            21, 5.0,
          )
          Imgproc.morphologyEx(adapt, adapt, Imgproc.MORPH_CLOSE, kMed)
          collectCandidates(
            binary = adapt,
            gradData = gradData,
            labData = labData,
            w = w, h = h,
            imageArea = imageArea,
            minAreaRatio = minAreaRatio,
            mode = mode,
            strategy = "adaptive_inv",
            candidates = candidates,
          )
        } finally {
          adapt.release()
        }

        // Strategy 6: Strong color-channel gradient (catches colored ID cards on same-luminance desks!)
        val colorEdges = buildColorEdgeMask(lab, kMed, kTiny)
        try {
          collectCandidates(
            binary = colorEdges,
            gradData = gradData,
            labData = labData,
            w = w, h = h,
            imageArea = imageArea,
            minAreaRatio = minAreaRatio,
            mode = mode,
            strategy = "lab_edges",
            candidates = candidates,
          )
        } finally {
          colorEdges.release()
        }
        // Strategy 7: HoughLinesP dominant straight-border detector (recovers occluded/shadowed paper corners!)
        val houghQuad = detectQuadViaHoughLines(denoised, w, h)
        if (houghQuad != null && isValidConvexQuad(houghQuad)) {
          scoreQuad(houghQuad, gradData, labData, w, h, mode, "hough_lines")?.let {
            candidates.add(it)
          }
        }

        // Strategy 8: Whole-paper interior LAB color similarity region (immune to cluttered outer borders!)
        val paperLab = estimatePaperLabColor(labData, w, h, mode)
        val paperColorMask = buildPaperColorRegionMask(labData, paperLab, w, h, kLarge, kMed)
        try {
          collectCandidates(
            binary = paperColorMask,
            gradData = gradData,
            labData = labData,
            w = w, h = h,
            imageArea = imageArea,
            minAreaRatio = minAreaRatio,
            mode = mode,
            strategy = "paper_color_region",
            candidates = candidates,
          )
        } finally {
          paperColorMask.release()
        }

        // Strategy 9: Radial abrupt color-discontinuity detector (whole-paper color vs sudden background change!)
        val radialQuad = detectQuadByAbruptColorTransition(labData, gradData, paperLab, w, h, mode)
        if (radialQuad != null && isValidConvexQuad(radialQuad)) {
          scoreQuad(radialQuad, gradData, labData, w, h, mode, "abrupt_color_step")?.let {
            candidates.add(it)
          }
        }

        // Strategies 10 & 11 (ID Card specialized): isolate colored/photo cards from surrounding objects via abrupt background color change!
        if (mode == DetectionMode.ID_CARD) {
          val bgClusters = samplePerimeterBackgroundClusters(labData, w, h)
          val ringDiffMask = buildBackgroundRingColorDiffMask(labData, bgClusters, w, h, kLarge, kMed)
          try {
            collectCandidates(
              binary = ringDiffMask,
              gradData = gradData,
              labData = labData,
              w = w, h = h,
              imageArea = imageArea,
              minAreaRatio = minAreaRatio,
              mode = mode,
              strategy = "id_bg_ring_diff",
              candidates = candidates,
            )
          } finally {
            ringDiffMask.release()
          }

          val inwardQuad = detectIdCardByInwardColorJump(labData, gradData, bgClusters, w, h)
          if (inwardQuad != null && isValidConvexQuad(inwardQuad)) {
            scoreQuad(inwardQuad, gradData, labData, w, h, mode, "id_inward_color_jump")?.let {
              candidates.add(it)
            }
          }
        }
      } finally {
        kLarge.release(); kMed.release(); kSmall.release(); kTiny.release()
      }

      val best = candidates.maxByOrNull { it.score } ?: return null
      // Minimum quality gate so we never lie with a junk rectangle on blank walls
      val minScore = if (mode == DetectionMode.ID_CARD) 0.34 else 0.36
      if (best.score < minScore || best.edgeSupport < 0.12 || !isValidConvexQuad(best.quad)) {
        Log.d(TAG, "No confident quad (best=${best.strategy}, score=${best.score}, edge=${best.edgeSupport})")
        return null
      }

      // 5-pass coarse-to-fine corner snapping along real fused luminance + abrupt color gradient ridges
      var finalQuad = best.quad
      var currentSupport = best.edgeSupport
      val passes = if (mode == DetectionMode.ID_CARD) {
        doubleArrayOf(0.080, 0.045, 0.024, 0.012, 0.006)
      } else {
        doubleArrayOf(0.070, 0.036, 0.018, 0.008)
      }
      for (searchFrac in passes) {
        val refined = refineQuadWithGradients(finalQuad, gradData, w, h, searchFrac)
        if (refined != null && isValidConvexQuad(refined)) {
          val refScore = scoreQuad(refined, gradData, labData, w, h, mode, best.strategy)
          if (refScore != null && refScore.edgeSupport >= currentSupport - 0.015) {
            finalQuad = refined
            currentSupport = refScore.edgeSupport
          }
        }
      }

      // Extra ID Card post-capture correction pass: verify each side snaps to the abrupt color-difference transition
      if (mode == DetectionMode.ID_CARD) {
        val colorSnapped = refineIdCardQuadByColorJump(finalQuad, labData, gradData, w, h)
        if (colorSnapped != null && isValidConvexQuad(colorSnapped)) {
          val snapScore = scoreQuad(colorSnapped, gradData, labData, w, h, mode, "${best.strategy}+id_color_refine")
          if (snapScore != null && snapScore.score >= best.score - 0.02) {
            finalQuad = colorSnapped
          }
        }
        val finalPolish = refineQuadWithGradients(finalQuad, gradData, w, h, 0.010)
        if (finalPolish != null && isValidConvexQuad(finalPolish)) {
          val pScore = scoreQuad(finalPolish, gradData, labData, w, h, mode, "${best.strategy}+id_final")
          if (pScore != null && pScore.edgeSupport >= currentSupport - 0.01) {
            finalQuad = finalPolish
          }
        }
      }

      val confidence = ((best.score - 0.20) / 0.70).toFloat().coerceIn(0.1f, 0.99f)
      Log.d(TAG, "Detected ${mode.name} via ${best.strategy} score=${"%.3f".format(best.score)} edge=${"%.3f".format(best.edgeSupport)}")
      return DetectionResult(orderCornersAroundCentroid(finalQuad.asList()), confidence, best.strategy)
    } finally {
      rgba.release(); rgb.release(); rgbSmooth.release(); lab.release(); hsv.release()
      gray.release(); denoised.release(); gradMag.release()
      if (scaled !== bitmap) scaled.recycle()
    }
  }

  /**
   * Builds a binary foreground mask of pixels whose LAB color differs noticeably from the
   * dominant border/background color. Works for white paper on dark wood AND dark/colored ID cards on white desks!
   */
  private fun buildLabBackgroundMask(
    labData: ByteArray,
    w: Int,
    h: Int,
    kLarge: Mat,
    kMed: Mat,
  ): Mat {
    val ls = ArrayList<Int>()
    val aList = ArrayList<Int>()
    val bList = ArrayList<Int>()
    val border = max(3, min(w, h) / 22)
    val step = max(1, min(w, h) / 48)

    fun sample(x: Int, y: Int) {
      val idx = (y * w + x) * 3
      ls.add(labData[idx].toInt() and 0xFF)
      aList.add(labData[idx + 1].toInt() and 0xFF)
      bList.add(labData[idx + 2].toInt() and 0xFF)
    }

    for (x in 0 until w step step) {
      sample(x, border)
      sample(x, h - 1 - border)
    }
    for (y in border until (h - border) step step) {
      sample(border, y)
      sample(w - 1 - border, y)
    }

    ls.sort(); aList.sort(); bList.sort()
    val medL = ls.getOrElse(ls.size / 2) { 128 }
    val medA = aList.getOrElse(aList.size / 2) { 128 }
    val medB = bList.getOrElse(bList.size / 2) { 128 }

    val distBytes = ByteArray(w * h)
    for (i in 0 until w * h) {
      val idx = i * 3
      val dl = (labData[idx].toInt() and 0xFF) - medL
      val da = ((labData[idx + 1].toInt() and 0xFF) - medA) * 1.4
      val db = ((labData[idx + 2].toInt() and 0xFF) - medB) * 1.4
      val d = sqrt(dl * dl + da * da + db * db)
      distBytes[i] = d.coerceIn(0.0, 255.0).toInt().toByte()
    }

    val distMat = Mat(h, w, CvType.CV_8UC1)
    val mask = Mat()
    try {
      distMat.put(0, 0, distBytes)
      Imgproc.GaussianBlur(distMat, distMat, Size(5.0, 5.0), 0.0)
      Imgproc.threshold(distMat, mask, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
      Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kLarge)
      Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kMed)
      return mask
    } finally {
      distMat.release()
    }
  }

  /** Computes combined color edge magnitude across L, a, and b channels for colored ID cards. */
  private fun buildColorEdgeMask(lab: Mat, kMed: Mat, kTiny: Mat): Mat {
    val channels = ArrayList<Mat>(3)
    Core.split(lab, channels)
    val combined = Mat.zeros(lab.size(), CvType.CV_8UC1)
    val edge = Mat()
    try {
      for (ch in channels) {
        val med = approximateMedian(ch)
        val low = (med * 0.55).coerceIn(15.0, 90.0)
        val high = (med * 1.35).coerceIn(55.0, 190.0)
        Imgproc.Canny(ch, edge, low, high)
        Core.bitwise_or(combined, edge, combined)
      }
      Imgproc.dilate(combined, combined, kTiny)
      Imgproc.morphologyEx(combined, combined, Imgproc.MORPH_CLOSE, kMed)
      return combined
    } finally {
      channels.forEach { it.release() }
      edge.release()
    }
  }

  private fun buildNormalizedGradientMap(gray: Mat, out: Mat) {
    val gx = Mat()
    val gy = Mat()
    val mag = Mat()
    val kDilate = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
    try {
      Imgproc.Sobel(gray, gx, CvType.CV_32F, 1, 0, 3)
      Imgproc.Sobel(gray, gy, CvType.CV_32F, 0, 1, 3)
      Core.magnitude(gx, gy, mag)
      // Slightly thicken peaks so minor corner rounding / aliasing still matches edge scoring
      Imgproc.dilate(mag, mag, kDilate)
      // Robust normalization (cap at max*0.50 so glare spikes don't wash out real edges)
      val mm = Core.minMaxLoc(mag)
      val scale = (mm.maxVal * 0.50).coerceAtLeast(35.0)
      mag.convertTo(out, CvType.CV_32F, 1.0 / scale, 0.0)
      Core.min(out, Scalar(1.0), out)
    } finally {
      gx.release(); gy.release(); mag.release(); kDilate.release()
    }
  }

  /**
   * Fuses luminance Sobel gradient with 3-channel LAB chroma/color gradient so an abrupt change
   * in hue (e.g. off-white paper against warm wood or colored ID card on same-brightness gray desk)
   * forms a crisp continuous border ridge.
   */
  private fun buildFusedGradientMap(gray: Mat, lab: Mat, out: Mat) {
    val grayGrad = Mat()
    val colorSum = Mat.zeros(lab.size(), CvType.CV_32F)
    val channels = ArrayList<Mat>(3)
    val chSmooth = Mat()
    val gx = Mat()
    val gy = Mat()
    val mag = Mat()
    val kDilate = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
    try {
      buildNormalizedGradientMap(gray, grayGrad)
      Core.split(lab, channels)
      val weights = doubleArrayOf(0.85, 1.55, 1.55)
      for (i in 0 until min(3, channels.size)) {
        Imgproc.medianBlur(channels[i], chSmooth, 5)
        Imgproc.Sobel(chSmooth, gx, CvType.CV_32F, 1, 0, 3)
        Imgproc.Sobel(chSmooth, gy, CvType.CV_32F, 0, 1, 3)
        Core.magnitude(gx, gy, mag)
        val mm = Core.minMaxLoc(mag)
        val scale = (mm.maxVal * 0.45).coerceAtLeast(24.0)
        mag.convertTo(mag, CvType.CV_32F, weights[i] / scale, 0.0)
        Core.min(mag, Scalar(1.0), mag)
        Core.max(colorSum, mag, colorSum)
      }
      Imgproc.dilate(colorSum, colorSum, kDilate)
      Core.max(grayGrad, colorSum, out)
      Core.min(out, Scalar(1.0), out)
    } finally {
      channels.forEach { it.release() }
      grayGrad.release(); colorSum.release(); chSmooth.release()
      gx.release(); gy.release(); mag.release(); kDilate.release()
    }
  }

  private data class PaperColorModel(
    val l: Double,
    val a: Double,
    val b: Double,
    val spread: Double,
  )

  /**
   * Estimates the dominant color of the paper/card sheet as a whole from its interior region.
   * For documents, trims darker ink/text pixels using the upper-luminance cluster (55th..92nd percentile)
   * so dense text or stamps never pull the paper color away from the sheet surface.
   */
  private fun estimatePaperLabColor(
    labData: ByteArray,
    w: Int,
    h: Int,
    mode: DetectionMode,
  ): PaperColorModel {
    val x0 = (w * 0.34).toInt().coerceIn(0, w - 1)
    val x1 = (w * 0.66).toInt().coerceIn(x0 + 1, w)
    val y0 = (h * 0.34).toInt().coerceIn(0, h - 1)
    val y1 = (h * 0.66).toInt().coerceIn(y0 + 1, h)
    val step = max(1, min(w, h) / 48)

    data class Pix(val l: Int, val a: Int, val b: Int)
    val samples = ArrayList<Pix>()
    var y = y0
    while (y < y1) {
      var x = x0
      while (x < x1) {
        val idx = (y * w + x) * 3
        samples.add(
          Pix(
            labData[idx].toInt() and 0xFF,
            labData[idx + 1].toInt() and 0xFF,
            labData[idx + 2].toInt() and 0xFF,
          )
        )
        x += step
      }
      y += step
    }
    if (samples.isEmpty()) return PaperColorModel(225.0, 128.0, 128.0, 16.0)

    val chosen = if (mode == DetectionMode.DOCUMENT) {
      val byL = samples.sortedBy { it.l }
      val lo = (byL.size * 0.55).toInt().coerceIn(0, byL.lastIndex)
      val hi = (byL.size * 0.94).toInt().coerceIn(lo + 1, byL.size)
      byL.subList(lo, hi)
    } else {
      // For colored/mixed ID cards: take the tight central cluster around median L, a, b
      samples
    }

    val ls = chosen.map { it.l }.sorted()
    val aList = chosen.map { it.a }.sorted()
    val bList = chosen.map { it.b }.sorted()
    val medL = ls[ls.size / 2].toDouble()
    val medA = aList[aList.size / 2].toDouble()
    val medB = bList[bList.size / 2].toDouble()

    // Robust MAD-like distance spread inside the sheet so smooth vs textured paper auto-tunes threshold
    val dists = samples.map { p ->
      val dl = p.l - medL
      val da = (p.a - medA) * 1.6
      val db = (p.b - medB) * 1.6
      sqrt(dl * dl + da * da + db * db)
    }.sorted()
    val p50 = dists.getOrElse(dists.size / 2) { 10.0 }
    val p75 = dists.getOrElse((dists.size * 0.75).toInt()) { p50 + 6.0 }
    val spread = max(8.0, min(32.0, p75 * 1.25))
    return PaperColorModel(medL, medA, medB, spread)
  }

  /**
   * Builds a binary mask of pixels whose LAB color closely matches the whole-paper interior color.
   * Abrupt color shifts to the desk/background drop sharply outside the paper tolerance band.
   */
  private fun buildPaperColorRegionMask(
    labData: ByteArray,
    paper: PaperColorModel,
    w: Int,
    h: Int,
    kLarge: Mat,
    kMed: Mat,
  ): Mat {
    val distBytes = ByteArray(w * h)
    for (i in 0 until w * h) {
      val idx = i * 3
      val dl = (labData[idx].toInt() and 0xFF) - paper.l
      val da = ((labData[idx + 1].toInt() and 0xFF) - paper.a) * 1.65
      val db = ((labData[idx + 2].toInt() and 0xFF) - paper.b) * 1.65
      val d = sqrt(dl * dl + da * da + db * db)
      distBytes[i] = d.coerceIn(0.0, 255.0).toInt().toByte()
    }

    val distMat = Mat(h, w, CvType.CV_8UC1)
    val mask = Mat()
    val otsuDist = Mat()
    try {
      distMat.put(0, 0, distBytes)
      Imgproc.GaussianBlur(distMat, distMat, Size(5.0, 5.0), 0.0)
      val adaptiveThresh = (paper.spread * 2.15).coerceIn(18.0, 58.0)
      // Combine interior spread threshold with inverted Otsu distance threshold
      Imgproc.threshold(distMat, mask, adaptiveThresh, 255.0, Imgproc.THRESH_BINARY_INV)
      val otsuVal = Imgproc.threshold(distMat, otsuDist, 0.0, 255.0, Imgproc.THRESH_BINARY_INV or Imgproc.THRESH_OTSU)
      // Keep the tighter mask when Otsu separates background cleanly
      if (otsuVal in 16.0..68.0) {
        Core.bitwise_and(mask, otsuDist, mask)
      }
      // Close over printed text/tables inside the paper, then open away tiny desk specks
      Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kLarge)
      Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kMed)
      return mask
    } finally {
      distMat.release()
      otsuDist.release()
    }
  }

  /**
   * Additional layer: casts 64 radial rays outward from the interior paper center and detects
   * the first sustained abrupt LAB color jump relative to the whole-paper color (ignoring narrow
   * 1-3px ink lines or printed borders). Fits a convex 4-corner quad from the boundary points.
   */
  private fun detectQuadByAbruptColorTransition(
    labData: ByteArray,
    gradData: FloatArray,
    paper: PaperColorModel,
    w: Int,
    h: Int,
    mode: DetectionMode,
  ): DocumentQuad? {
    val cx = w * 0.5
    val cy = h * 0.5
    val maxR = hypot(cx, cy)
    val numRays = 96
    val startR = min(w, h) * 0.12
    val stepPx = max(1.5, min(w, h) / 280.0)
    val sustainCount = 3 // Must stay abruptly different for 3 consecutive steps to skip printed text!
    val colorJumpThresh = max(24.0, min(58.0, paper.spread * 2.25))
    val gradConfirmThresh = if (mode == DetectionMode.ID_CARD) 0.14f else 0.16f

    val hitPoints = ArrayList<Point>(numRays)
    for (rIdx in 0 until numRays) {
      val angle = (2.0 * Math.PI * rIdx) / numRays
      val dx = cos(angle)
      val dy = sin(angle)
      var consecutiveOut = 0
      var firstOutX = -1.0
      var firstOutY = -1.0
      var r = startR
      while (r < maxR) {
        val px = (cx + dx * r).toInt()
        val py = (cy + dy * r).toInt()
        if (px !in 2 until w - 2 || py !in 2 until h - 2) break
        val idx = (py * w + px) * 3
        val dl = (labData[idx].toInt() and 0xFF) - paper.l
        val da = ((labData[idx + 1].toInt() and 0xFF) - paper.a) * 1.65
        val db = ((labData[idx + 2].toInt() and 0xFF) - paper.b) * 1.65
        val deltaE = sqrt(dl * dl + da * da + db * db)
        if (deltaE > colorJumpThresh) {
          if (consecutiveOut == 0) {
            firstOutX = px.toDouble()
            firstOutY = py.toDouble()
          }
          consecutiveOut++
          if (consecutiveOut >= sustainCount) {
            // Confirm edge ridge nearby or strong sustained color jump
            val fx = firstOutX.toInt().coerceIn(1, w - 2)
            val fy = firstOutY.toInt().coerceIn(1, h - 2)
            var peakGrad = 0f
            for (oy in -2..2) {
              for (ox in -2..2) {
                val gx = (fx + ox).coerceIn(0, w - 1)
                val gy = (fy + oy).coerceIn(0, h - 1)
                val g = gradData[gy * w + gx]
                if (g > peakGrad) peakGrad = g
              }
            }
            if (peakGrad >= gradConfirmThresh || deltaE > colorJumpThresh * 1.45) {
              hitPoints.add(Point(firstOutX, firstOutY))
            }
            break
          }
        } else {
          consecutiveOut = 0
        }
        r += stepPx
      }
    }
    if (hitPoints.size < 16) return null

    // Convert boundary ring to convex hull then extract best 4-corner quad
    val matPts = MatOfPoint(*hitPoints.toTypedArray())
    val hullIdx = MatOfInt()
    return try {
      Imgproc.convexHull(matPts, hullIdx)
      val hullPts = hullIdx.toArray().map { hitPoints[it] }.toTypedArray()
      if (hullPts.size < 4) return null
      val hull2f = MatOfPoint2f(*hullPts)
      val peri = Imgproc.arcLength(hull2f, true)
      var quadPts: Array<Point>? = null
      try {
        for (eps in doubleArrayOf(0.02, 0.035, 0.05, 0.075, 0.10)) {
          val approx = MatOfPoint2f()
          Imgproc.approxPolyDP(hull2f, approx, eps * peri, true)
          val arr = approx.toArray()
          approx.release()
          if (arr.size == 4) {
            quadPts = arr
            break
          } else if (arr.size in 5..12 && quadPts == null) {
            quadPts = extractQuadFromPolygonByLineIntersection(arr)
          }
        }
      } finally {
        hull2f.release()
      }
      val finalPts = quadPts ?: return null
      val norm = finalPts.map {
        NormPoint(
          (it.x / (w - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
          (it.y / (h - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
        )
      }
      orderCornersAroundCentroid(norm)
    } catch (_: Throwable) {
      null
    } finally {
      matPts.release()
      hullIdx.release()
    }
  }

  /**
   * Samples dominant surrounding background LAB colors from the 4 outer border strips
   * (top, bottom, left, right) so multi-tone desks, shadows, or hands on one side don't break isolation.
   */
  private fun samplePerimeterBackgroundClusters(
    labData: ByteArray,
    w: Int,
    h: Int,
  ): List<PaperColorModel> {
    val band = max(4, min(w, h) / 20)
    val step = max(1, min(w, h) / 48)
    val clusters = ArrayList<PaperColorModel>(4)

    fun buildStripModel(xStart: Int, xEnd: Int, yStart: Int, yEnd: Int) {
      val ls = ArrayList<Int>()
      val aList = ArrayList<Int>()
      val bList = ArrayList<Int>()
      var y = yStart.coerceIn(0, h - 1)
      val yMax = yEnd.coerceIn(y + 1, h)
      val xMin = xStart.coerceIn(0, w - 1)
      val xMax = xEnd.coerceIn(xMin + 1, w)
      while (y < yMax) {
        var x = xMin
        while (x < xMax) {
          val idx = (y * w + x) * 3
          ls.add(labData[idx].toInt() and 0xFF)
          aList.add(labData[idx + 1].toInt() and 0xFF)
          bList.add(labData[idx + 2].toInt() and 0xFF)
          x += step
        }
        y += step
      }
      if (ls.isEmpty()) return
      ls.sort(); aList.sort(); bList.sort()
      val medL = ls[ls.size / 2].toDouble()
      val medA = aList[aList.size / 2].toDouble()
      val medB = bList[bList.size / 2].toDouble()
      clusters.add(PaperColorModel(medL, medA, medB, 14.0))
    }

    buildStripModel(0, w, 0, band)                 // Top border
    buildStripModel(0, w, h - band, h)             // Bottom border
    buildStripModel(0, band, band, h - band)       // Left border
    buildStripModel(w - band, w, band, h - band)   // Right border
    return if (clusters.isNotEmpty()) clusters else listOf(PaperColorModel(128.0, 128.0, 128.0, 16.0))
  }

  /**
   * Computes minimum perceptual LAB ΔE distance from a pixel to any surrounding background strip color.
   * Weights chroma (a, b) strongly (1.8x) to separate colored ID cards from similar-brightness desks.
   */
  private fun minDistanceToBackground(
    l: Double,
    a: Double,
    b: Double,
    bgClusters: List<PaperColorModel>,
  ): Double {
    var best = Double.MAX_VALUE
    for (c in bgClusters) {
      val dl = l - c.l
      val da = (a - c.a) * 1.80
      val db = (b - c.b) * 1.80
      val d = sqrt(dl * dl + da * da + db * db)
      if (d < best) best = d
    }
    return best
  }

  /**
   * Strategy 10 (ID Card specialized): masks out the surrounding background ring colors so
   * multi-colored, photo-heavy, or patterned ID cards stand out as a clean isolated island.
   */
  private fun buildBackgroundRingColorDiffMask(
    labData: ByteArray,
    bgClusters: List<PaperColorModel>,
    w: Int,
    h: Int,
    kLarge: Mat,
    kMed: Mat,
  ): Mat {
    val distBytes = ByteArray(w * h)
    for (i in 0 until w * h) {
      val idx = i * 3
      val l = (labData[idx].toInt() and 0xFF).toDouble()
      val a = (labData[idx + 1].toInt() and 0xFF).toDouble()
      val b = (labData[idx + 2].toInt() and 0xFF).toDouble()
      val d = minDistanceToBackground(l, a, b, bgClusters)
      distBytes[i] = d.coerceIn(0.0, 255.0).toInt().toByte()
    }
    val distMat = Mat(h, w, CvType.CV_8UC1)
    val mask = Mat()
    try {
      distMat.put(0, 0, distBytes)
      Imgproc.GaussianBlur(distMat, distMat, Size(5.0, 5.0), 0.0)
      Imgproc.threshold(distMat, mask, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
      Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kLarge)
      Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kMed)
      return mask
    } finally {
      distMat.release()
    }
  }

  /**
   * Strategy 11 (ID Card specialized): casts 72 rays INWARD from the image edges toward the center
   * to find the first sustained abrupt color jump entering the card from the surrounding background.
   * Works even when the card interior contains photos, portraits, barcodes, or holograms.
   */
  private fun detectIdCardByInwardColorJump(
    labData: ByteArray,
    gradData: FloatArray,
    bgClusters: List<PaperColorModel>,
    w: Int,
    h: Int,
  ): DocumentQuad? {
    val cx = w * 0.5
    val cy = h * 0.5
    val numRays = 96
    val stepPx = max(1.5, min(w, h) / 280.0)
    val sustainCount = 3
    val minJumpThresh = 22.0
    val hitPoints = ArrayList<Point>(numRays)

    for (rIdx in 0 until numRays) {
      val angle = (2.0 * Math.PI * rIdx) / numRays
      val dx = cos(angle)
      val dy = sin(angle)

      // Compute starting point on outer border along ray from center
      val tX = if (abs(dx) > 1e-4) (if (dx > 0) (w - 3 - cx) / dx else (2 - cx) / dx) else Double.MAX_VALUE
      val tY = if (abs(dy) > 1e-4) (if (dy > 0) (h - 3 - cy) / dy else (2 - cy) / dy) else Double.MAX_VALUE
      val maxT = min(tX, tY).coerceAtLeast(10.0)
      val minT = min(w, h) * 0.10

      // Seed local ray background from the outer 6 pixels of this specific ray (adapts to shadows/desk grain!)
      var sumL = 0.0; var sumA = 0.0; var sumB = 0.0; var sc = 0
      for (s in 0..5) {
        val t = (maxT - s * stepPx).coerceAtLeast(minT)
        val px = (cx + dx * t).toInt().coerceIn(0, w - 1)
        val py = (cy + dy * t).toInt().coerceIn(0, h - 1)
        val idx = (py * w + px) * 3
        sumL += (labData[idx].toInt() and 0xFF)
        sumA += (labData[idx + 1].toInt() and 0xFF)
        sumB += (labData[idx + 2].toInt() and 0xFF)
        sc++
      }
      val localL = sumL / sc; val localA = sumA / sc; val localB = sumB / sc

      var consecutiveIn = 0
      var firstInX = -1.0
      var firstInY = -1.0
      var t = maxT - 6 * stepPx
      while (t > minT) {
        val px = (cx + dx * t).toInt()
        val py = (cy + dy * t).toInt()
        if (px !in 2 until w - 2 || py !in 2 until h - 2) {
          t -= stepPx
          continue
        }
        val idx = (py * w + px) * 3
        val l = (labData[idx].toInt() and 0xFF).toDouble()
        val a = (labData[idx + 1].toInt() and 0xFF).toDouble()
        val b = (labData[idx + 2].toInt() and 0xFF).toDouble()

        val dl = l - localL
        val da = (a - localA) * 1.80
        val db = (b - localB) * 1.80
        val localDelta = sqrt(dl * dl + da * da + db * db)
        val globalDelta = minDistanceToBackground(l, a, b, bgClusters)

        if (localDelta > minJumpThresh && globalDelta > minJumpThresh * 0.78) {
          if (consecutiveIn == 0) {
            firstInX = px.toDouble()
            firstInY = py.toDouble()
          }
          consecutiveIn++
          if (consecutiveIn >= sustainCount) {
            val fx = firstInX.toInt().coerceIn(1, w - 2)
            val fy = firstInY.toInt().coerceIn(1, h - 2)
            var peakGrad = 0f
            for (oy in -2..2) {
              for (ox in -2..2) {
                val g = gradData[(fy + oy).coerceIn(0, h - 1) * w + (fx + ox).coerceIn(0, w - 1)]
                if (g > peakGrad) peakGrad = g
              }
            }
            if (peakGrad >= 0.12f || localDelta > minJumpThresh * 1.65) {
              hitPoints.add(Point(firstInX, firstInY))
            }
            break
          }
        } else {
          consecutiveIn = 0
        }
        t -= stepPx
      }
    }
    if (hitPoints.size < 16) return null

    val matPts = MatOfPoint(*hitPoints.toTypedArray())
    val hullIdx = MatOfInt()
    return try {
      Imgproc.convexHull(matPts, hullIdx)
      val hullPts = hullIdx.toArray().map { hitPoints[it] }.toTypedArray()
      if (hullPts.size < 4) return null
      val hull2f = MatOfPoint2f(*hullPts)
      val peri = Imgproc.arcLength(hull2f, true)
      var quadPts: Array<Point>? = null
      try {
        for (eps in doubleArrayOf(0.02, 0.035, 0.05, 0.075, 0.10)) {
          val approx = MatOfPoint2f()
          Imgproc.approxPolyDP(hull2f, approx, eps * peri, true)
          val arr = approx.toArray()
          approx.release()
          if (arr.size == 4) {
            quadPts = arr
            break
          } else if (arr.size in 5..12 && quadPts == null) {
            quadPts = extractQuadFromPolygonByLineIntersection(arr)
          }
        }
      } finally {
        hull2f.release()
      }
      val finalPts = quadPts ?: return null
      val norm = finalPts.map {
        NormPoint(
          (it.x / (w - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
          (it.y / (h - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
        )
      }
      orderCornersAroundCentroid(norm)
    } catch (_: Throwable) {
      null
    } finally {
      matPts.release()
      hullIdx.release()
    }
  }

  /**
   * Extra post-capture ID Card edge refinement pass: scans perpendicular to each side
   * across a narrow band and locates the sharpest abrupt LAB color jump (combining color ΔE
   * discontinuity with fused gradient peak) before fitting straight Huber lines and re-intersecting.
   */
  private fun refineIdCardQuadByColorJump(
    quad: DocumentQuad,
    labData: ByteArray,
    gradData: FloatArray,
    w: Int,
    h: Int,
  ): DocumentQuad? {
    val pts = quad.asList().map { Point((it.x * (w - 1)).toDouble(), (it.y * (h - 1)).toDouble()) }
    val searchPx = max(6, (min(w, h) * 0.038).toInt())
    val stepBand = max(3, min(w, h) / 110)
    val fittedLines = ArrayList<EdgeSegment>(4)
    val cx = pts.map { it.x }.average()
    val cy = pts.map { it.y }.average()

    for (s in 0 until 4) {
      val a = pts[s]
      val b = pts[(s + 1) % 4]
      val edgeLen = hypot(b.x - a.x, b.y - a.y)
      if (edgeLen < 16.0) return null
      val tx = (b.x - a.x) / edgeLen
      val ty = (b.y - a.y) / edgeLen
      // Choose normal pointing inward toward centroid
      var nx = -ty
      var ny = tx
      val mx = (a.x + b.x) * 0.5
      val my = (a.y + b.y) * 0.5
      if ((cx - mx) * nx + (cy - my) * ny < 0) {
        nx = -nx; ny = -ny
      }

      val peaks = mutableListOf<Point>()
      val stations = 32
      for (k in 0 until stations) {
        val u = 0.12 + 0.76 * (k.toDouble() / (stations - 1))
        val bx = a.x + (b.x - a.x) * u
        val by = a.y + (b.y - a.y) * u

        var bestScore = 10.0
        var bestD = 0
        var found = false
        for (d in -searchPx..searchPx) {
          val px = (bx + nx * d).toInt()
          val py = (by + ny * d).toInt()
          val inX = (bx + nx * (d + stepBand)).toInt()
          val inY = (by + ny * (d + stepBand)).toInt()
          val outX = (bx + nx * (d - stepBand)).toInt()
          val outY = (by + ny * (d - stepBand)).toInt()
          if (px !in 1 until w - 1 || py !in 1 until h - 1 ||
            inX !in 0 until w || inY !in 0 until h ||
            outX !in 0 until w || outY !in 0 until h
          ) continue

          val ii = (inY * w + inX) * 3
          val oi = (outY * w + outX) * 3
          val dl = (labData[ii].toInt() and 0xFF) - (labData[oi].toInt() and 0xFF)
          val da = ((labData[ii + 1].toInt() and 0xFF) - (labData[oi + 1].toInt() and 0xFF)) * 1.80
          val db = ((labData[ii + 2].toInt() and 0xFF) - (labData[oi + 2].toInt() and 0xFF)) * 1.80
          val colorJump = sqrt(dl * dl + da * da + db * db)
          val gVal = gradData[py * w + px]
          val distPenalty = 1.0 - 0.16 * abs(d).toDouble() / searchPx
          val combined = (colorJump + gVal * 42.0) * distPenalty
          if (combined > bestScore) {
            bestScore = combined
            bestD = d
            found = true
          }
        }
        if (found) peaks.add(Point(bx + nx * bestD, by + ny * bestD))
      }

      if (peaks.size < 7) {
        fittedLines.add(EdgeSegment(a, b, edgeLen, tx, ty))
      } else {
        val ptsMat = MatOfPoint2f(*peaks.toTypedArray())
        val lineOut = Mat()
        try {
          Imgproc.fitLine(ptsMat, lineOut, Imgproc.DIST_HUBER, 0.0, 0.01, 0.01)
          val vx = lineOut.get(0, 0)[0]
          val vy = lineOut.get(1, 0)[0]
          val x0 = lineOut.get(2, 0)[0]
          val y0 = lineOut.get(3, 0)[0]
          fittedLines.add(EdgeSegment(Point(x0, y0), Point(x0 + vx * edgeLen, y0 + vy * edgeLen), edgeLen, vx, vy))
        } catch (_: Throwable) {
          fittedLines.add(EdgeSegment(a, b, edgeLen, tx, ty))
        } finally {
          ptsMat.release(); lineOut.release()
        }
      }
    }

    val corners = Array(4) { i ->
      intersectLines(fittedLines[i], fittedLines[(i + 1) % 4]) ?: return null
    }
    val norm = corners.map {
      NormPoint(
        (it.x / (w - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
        (it.y / (h - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
      )
    }
    return orderCornersAroundCentroid(norm)
  }

  /**
   * Public post-capture ID card border refinement helper: runs the abrupt-color-transition
   * correction pass on an existing quad against a high-resolution captured bitmap.
   */
  fun refineIdCardQuadOrKeep(bitmap: Bitmap, quad: DocumentQuad): DocumentQuad {
    if (!ensureOpenCv() || !isValidConvexQuad(quad)) return quad
    val safeBmp = ensureArgb8888(bitmap)
    val maxSide = 1280.0
    val scale = maxSide / max(safeBmp.width, safeBmp.height).coerceAtLeast(1)
    val w = (safeBmp.width * scale).toInt().coerceAtLeast(64)
    val h = (safeBmp.height * scale).toInt().coerceAtLeast(64)
    val scaled = if (scale < 0.99) Bitmap.createScaledBitmap(safeBmp, w, h, true) else safeBmp
    val rgba = Mat(); val rgb = Mat(); val rgbSmooth = Mat(); val lab = Mat(); val gray = Mat()
    val median = Mat(); val denoised = Mat(); val gradMag = Mat()
    return try {
      Utils.bitmapToMat(scaled, rgba)
      Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
      Imgproc.bilateralFilter(rgb, rgbSmooth, 9, 40.0, 40.0)
      Imgproc.cvtColor(rgbSmooth, lab, Imgproc.COLOR_RGB2Lab)
      Imgproc.cvtColor(rgbSmooth, gray, Imgproc.COLOR_RGB2GRAY)
      Imgproc.medianBlur(gray, median, 5)
      Imgproc.GaussianBlur(median, denoised, Size(3.0, 3.0), 0.0)
      buildFusedGradientMap(denoised, lab, gradMag)
      val gradData = FloatArray(w * h).also { gradMag.get(0, 0, it) }
      val labData = ByteArray(w * h * 3).also { lab.get(0, 0, it) }
      var refined = refineIdCardQuadByColorJump(quad, labData, gradData, w, h) ?: quad
      for (frac in doubleArrayOf(0.028, 0.015, 0.008)) {
        val nextPass = refineQuadWithGradients(refined, gradData, w, h, frac)
        if (nextPass != null && isValidConvexQuad(nextPass)) {
          val prevScore = scoreQuad(refined, gradData, labData, w, h, DetectionMode.ID_CARD, "prev")?.score ?: 0.0
          val nextScore = scoreQuad(nextPass, gradData, labData, w, h, DetectionMode.ID_CARD, "next")?.score ?: 0.0
          if (nextScore >= prevScore - 0.01) refined = nextPass
        }
      }
      if (isValidConvexQuad(refined)) orderCornersAroundCentroid(refined.asList()) else quad
    } catch (_: Throwable) {
      quad
    } finally {
      rgba.release(); rgb.release(); rgbSmooth.release(); lab.release(); gray.release()
      median.release(); denoised.release(); gradMag.release()
      if (scaled !== safeBmp) scaled.recycle()
      if (safeBmp !== bitmap) safeBmp.recycle()
    }
  }

  private fun approximateMedian(gray: Mat): Double {
    val w = gray.cols()
    val h = gray.rows()
    val step = max(2, min(w, h) / 48)
    val rowBuf = ByteArray(w)
    val samples = ArrayList<Int>((w / step + 1) * (h / step + 1))
    var y = 0
    while (y < h) {
      gray.get(y, 0, rowBuf)
      var x = 0
      while (x < w) {
        samples.add(rowBuf[x].toInt() and 0xFF)
        x += step
      }
      y += step
    }
    if (samples.isEmpty()) return 120.0
    samples.sort()
    return samples[samples.size / 2].toDouble()
  }

  private fun collectCandidates(
    binary: Mat,
    gradData: FloatArray,
    labData: ByteArray?,
    w: Int,
    h: Int,
    imageArea: Double,
    minAreaRatio: Double,
    mode: DetectionMode,
    strategy: String,
    candidates: MutableList<ScoredQuad>,
  ) {
    val contours = mutableListOf<MatOfPoint>()
    val hierarchy = Mat()
    try {
      // RETR_LIST ensures cards lying inside table mats or bright frames are NOT skipped!
      Imgproc.findContours(binary, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
      val topContours = contours
        .map { it to Imgproc.contourArea(it) }
        .filter { (_, area) ->
          val ratio = area / imageArea
          ratio in minAreaRatio..0.955
        }
        .sortedByDescending { it.second }
        .take(24)

      for ((contour, _) in topContours) {
        val hullIdx = MatOfInt()
        Imgproc.convexHull(contour, hullIdx)
        val cPts = contour.toArray()
        val hullPts = hullIdx.toArray().map { cPts[it] }.toTypedArray()
        hullIdx.release()
        if (hullPts.size < 4) continue

        val hull2f = MatOfPoint2f(*hullPts)
        val hullMat = MatOfPoint(*hullPts)
        val hullArea = Imgproc.contourArea(hullMat)
        val hullRatio = hullArea / imageArea
        if (hullRatio < minAreaRatio || hullRatio > 0.96) {
          hull2f.release(); hullMat.release()
          continue
        }

        val peri = Imgproc.arcLength(hull2f, true)
        val candidatePointArrays = mutableListOf<Pair<Array<Point>, Boolean>>()

        // Try direct 4-point approxPolyDP across dense tolerance sweep
        for (eps in doubleArrayOf(0.010, 0.016, 0.024, 0.032, 0.045, 0.06, 0.08, 0.10)) {
          val approx = MatOfPoint2f()
          Imgproc.approxPolyDP(hull2f, approx, eps * peri, true)
          val arr = approx.toArray()
          approx.release()
          if (arr.size == 4) {
            candidatePointArrays.add(arr to false)
            break
          } else if (arr.size in 5..14 && candidatePointArrays.isEmpty()) {
            // Rounded ID card corners or slight shadow notch -> merge collinear sides & intersect 4 longest lines!
            extractQuadFromPolygonByLineIntersection(arr)?.let {
              candidatePointArrays.add(it to false)
            }
          }
        }

        // Fallback: rotated minimum area rect (with small penalty vs true trapezoid)
        if (candidatePointArrays.isEmpty()) {
          val rRect = Imgproc.minAreaRect(hull2f)
          val rectPts = Array(4) { Point() }
          rRect.points(rectPts)
          val rectRatio = hullArea / rRect.size.area().coerceAtLeast(1.0)
          if (rectRatio >= 0.72) {
            candidatePointArrays.add(rectPts to true)
          }
        }

        hull2f.release()
        hullMat.release()

        for ((pts, isRectFallback) in candidatePointArrays) {
          val normPts = pts.map {
            NormPoint(
              (it.x / (w - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
              (it.y / (h - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
            )
          }
          val quad = orderCornersAroundCentroid(normPts)
          if (!isValidConvexQuad(quad)) continue
          val scored = scoreQuad(quad, gradData, labData, w, h, mode, strategy) ?: continue
          val penalty = if (isRectFallback) 0.90 else 1.0
          candidates.add(scored.copy(score = scored.score * penalty))
        }
      }
    } finally {
      contours.forEach { it.release() }
      hierarchy.release()
    }
  }

  /**
   * Recovers sharp 4-corner perspective quads from 5..12 vertex polygons (e.g., rounded ID card corners
   * or a small thumb/shadow notch on paper) by merging nearly-collinear adjacent edges and intersecting
   * the 4 longest sides in cyclic order.
   */
  private fun extractQuadFromPolygonByLineIntersection(poly: Array<Point>): Array<Point>? {
    if (poly.size < 5) return null
    val edges = mutableListOf<EdgeSegment>()
    for (i in poly.indices) {
      val a = poly[i]
      val b = poly[(i + 1) % poly.size]
      val len = hypot(b.x - a.x, b.y - a.y)
      if (len < 3.0) continue
      edges.add(EdgeSegment(a, b, len, (b.x - a.x) / len, (b.y - a.y) / len))
    }
    if (edges.size < 4) return null

    // Merge consecutive edges that share nearly the same angle (< 22 degrees)
    val merged = mutableListOf<EdgeSegment>()
    for (e in edges) {
      val last = merged.lastOrNull()
      if (last != null) {
        val dot = (last.dx * e.dx + last.dy * e.dy).coerceIn(-1.0, 1.0)
        if (dot > 0.927) { // cos(22 deg)
          val totalLen = hypot(e.p2.x - last.p1.x, e.p2.y - last.p1.y)
          if (totalLen > 1e-3) {
            merged[merged.lastIndex] = EdgeSegment(
              last.p1, e.p2, totalLen,
              (e.p2.x - last.p1.x) / totalLen,
              (e.p2.y - last.p1.y) / totalLen,
            )
            continue
          }
        }
      }
      merged.add(e)
    }
    // Check wrap-around merge between last and first
    if (merged.size > 4) {
      val first = merged.first()
      val last = merged.last()
      val dot = (last.dx * first.dx + last.dy * first.dy).coerceIn(-1.0, 1.0)
      if (dot > 0.927) {
        val totalLen = hypot(first.p2.x - last.p1.x, first.p2.y - last.p1.y)
        if (totalLen > 1e-3) {
          merged[0] = EdgeSegment(
            last.p1, first.p2, totalLen,
            (first.p2.x - last.p1.x) / totalLen,
            (first.p2.y - last.p1.y) / totalLen,
          )
          merged.removeAt(merged.lastIndex)
        }
      }
    }
    if (merged.size < 4) return null

    // Pick indices of the 4 longest edges, then restore cyclic order around the polygon
    val fourIndices = merged.indices.sortedByDescending { merged[it].length }.take(4).sorted()
    val four = fourIndices.map { merged[it] }
    val corners = Array(4) { i ->
      intersectLines(four[i], four[(i + 1) % 4]) ?: return null
    }
    return corners
  }

  private fun intersectLines(a: EdgeSegment, b: EdgeSegment): Point? {
    val denom = a.dx * b.dy - a.dy * b.dx
    if (abs(denom) < 0.12) return null // nearly parallel lines — invalid corner
    val rx = b.p1.x - a.p1.x
    val ry = b.p1.y - a.p1.y
    val t = (rx * b.dy - ry * b.dx) / denom
    return Point(a.p1.x + t * a.dx, a.p1.y + t * a.dy)
  }

  private fun scoreQuad(
    quad: DocumentQuad,
    gradData: FloatArray,
    labData: ByteArray?,
    w: Int,
    h: Int,
    mode: DetectionMode,
    strategy: String,
  ): ScoredQuad? {
    val area = polygonArea(quad.asList()).toDouble()
    val minArea = if (mode == DetectionMode.ID_CARD) 0.04 else 0.07
    if (area < minArea || area > 0.96) return null

    val angleScore = computeAngleRegularity(quad)
    if (angleScore <= 0.15) return null

    // 1. Perimeter Sobel edge support (both average AND weakest side!)
    val (meanEdge, minEdge, coverage) = computeEdgeGradientSupport(quad, gradData, w, h)
    val edgeScore = (0.45 * meanEdge + 0.35 * minEdge + 0.20 * coverage).coerceIn(0.0, 1.0)

    // 2. Interior vs Exterior unsigned LAB color/luminance separation
    val contrastScore = if (labData != null) {
      computeUnsignedLabContrast(quad, labData, w, h)
    } else {
      0.55
    }

    // 3. Area plausibility (penalize hugging the exact outer border unless truly huge)
    val borderHugCount = quad.asList().count { it.x <= 0.015f || it.x >= 0.985f || it.y <= 0.015f || it.y >= 0.985f }
    val hugPenalty = if (borderHugCount >= 3) 0.62 else if (borderHugCount == 2) 0.85 else 1.0

    val sizeScore = when (mode) {
      DetectionMode.ID_CARD -> when {
        area in 0.12..0.78 -> 1.0
        area < 0.12 -> (area / 0.12).coerceIn(0.35, 1.0)
        else -> (1.0 - (area - 0.78) * 2.2).coerceAtLeast(0.4)
      }
      DetectionMode.DOCUMENT -> when {
        area in 0.18..0.88 -> 1.0
        area < 0.18 -> (area / 0.18).coerceIn(0.35, 1.0)
        else -> (1.0 - (area - 0.88) * 3.0).coerceAtLeast(0.45)
      }
    }

    // 4. Optional aspect ratio hint (gentle bonus for ISO ID-1 1.586:1 or 1:1.586)
    val aspectScore = if (mode == DetectionMode.ID_CARD) {
      val qRatio = estimatePhysicalAspectRatio(quad, w, h)
      val idRatio = IdCardSpec.ID1_ASPECT_RATIO
      val diffLand = abs(qRatio - idRatio) / idRatio
      val diffPort = abs(qRatio - 1.0 / idRatio) / (1.0 / idRatio)
      val bestDiff = min(diffLand, diffPort)
      (1.0 - bestDiff * 1.4).coerceIn(0.25, 1.0)
    } else {
      val qRatio = estimatePhysicalAspectRatio(quad, w, h)
      if (qRatio in 0.50..2.10) 0.95 else 0.45
    }

    val raw = 0.36 * edgeScore + 0.24 * contrastScore + 0.16 * angleScore + 0.14 * sizeScore + 0.10 * aspectScore
    val total = raw * hugPenalty
    return ScoredQuad(quad, total, meanEdge, strategy)
  }

  private fun estimatePhysicalAspectRatio(quad: DocumentQuad, w: Int, h: Int): Double {
    val pts = quad.asList()
    val top = hypot(((pts[1].x - pts[0].x) * w).toDouble(), ((pts[1].y - pts[0].y) * h).toDouble())
    val bot = hypot(((pts[2].x - pts[3].x) * w).toDouble(), ((pts[2].y - pts[3].y) * h).toDouble())
    val left = hypot(((pts[3].x - pts[0].x) * w).toDouble(), ((pts[3].y - pts[0].y) * h).toDouble())
    val right = hypot(((pts[2].x - pts[1].x) * w).toDouble(), ((pts[2].y - pts[1].y) * h).toDouble())
    val avgH = ((left + right) * 0.5).coerceAtLeast(1.0)
    val avgW = ((top + bot) * 0.5).coerceAtLeast(1.0)
    return avgW / avgH
  }

  private fun computeEdgeGradientSupport(
    quad: DocumentQuad,
    gradData: FloatArray,
    w: Int,
    h: Int,
  ): Triple<Double, Double, Double> {
    val pts = quad.asList()
    val sideMeans = DoubleArray(4)
    var hits = 0
    var totalSamples = 0
    val samplesPerSide = 22

    for (s in 0 until 4) {
      val a = pts[s]
      val b = pts[(s + 1) % 4]
      var sum = 0.0
      for (k in 0 until samplesPerSide) {
        // Skip 12% around each corner so rounded ID corners don't penalize edge strength
        val t = 0.12 + 0.76 * (k.toDouble() / (samplesPerSide - 1))
        val fx = (a.x + (b.x - a.x) * t) * (w - 1)
        val fy = (a.y + (b.y - a.y) * t) * (h - 1)
        // Take max in a small 3x3 neighborhood to tolerate sub-pixel offset
        val cx = fx.toInt().coerceIn(1, w - 2)
        val cy = fy.toInt().coerceIn(1, h - 2)
        var best = 0f
        for (dy in -1..1) {
          val row = (cy + dy) * w
          for (dx in -1..1) {
            val v = gradData[row + cx + dx]
            if (v > best) best = v
          }
        }
        sum += best
        if (best >= 0.22f) hits++
        totalSamples++
      }
      sideMeans[s] = sum / samplesPerSide
    }

    val mean = sideMeans.average()
    val minSide = sideMeans.minOrNull() ?: 0.0
    val coverage = hits.toDouble() / totalSamples.coerceAtLeast(1)
    return Triple(mean, minSide, coverage)
  }

  /**
   * Computes unsigned LAB Euclidean distance between just-inside and just-outside bands of the quad.
   * Works identically for white paper on dark wood AND dark/blue/green ID cards on white desks!
   */
  private fun computeUnsignedLabContrast(
    quad: DocumentQuad,
    labData: ByteArray,
    w: Int,
    h: Int,
  ): Double {
    val pts = quad.asList()
    val cx = pts.map { it.x }.average()
    val cy = pts.map { it.y }.average()
    var sumSep = 0.0
    var count = 0

    for (s in 0 until 4) {
      val a = pts[s]
      val b = pts[(s + 1) % 4]
      for (k in 0 until 8) {
        val t = 0.18 + 0.64 * (k / 7.0)
        val ex = a.x + (b.x - a.x) * t
        val ey = a.y + (b.y - a.y) * t
        // Vector pointing inward toward centroid
        val vx = cx - ex
        val vy = cy - ey
        val vLen = hypot(vx, vy).coerceAtLeast(1e-4)
        val nx = vx / vLen
        val ny = vy / vLen

        val inX = ((ex + nx * 0.032) * (w - 1)).toInt().coerceIn(0, w - 1)
        val inY = ((ey + ny * 0.032) * (h - 1)).toInt().coerceIn(0, h - 1)
        val outX = ((ex - nx * 0.032) * (w - 1)).toInt().coerceIn(0, w - 1)
        val outY = ((ey - ny * 0.032) * (h - 1)).toInt().coerceIn(0, h - 1)

        val ii = (inY * w + inX) * 3
        val oi = (outY * w + outX) * 3
        val dl = (labData[ii].toInt() and 0xFF) - (labData[oi].toInt() and 0xFF)
        val da = (labData[ii + 1].toInt() and 0xFF) - (labData[oi + 1].toInt() and 0xFF)
        val db = (labData[ii + 2].toInt() and 0xFF) - (labData[oi + 2].toInt() and 0xFF)
        sumSep += sqrt((dl * dl + da * da + db * db).toDouble())
        count++
      }
    }
    if (count == 0) return 0.5
    return (sumSep / count / 55.0).coerceIn(0.0, 1.0)
  }

  /**
   * Recovers a document quad from dominant straight Canny segments using HoughLinesP.
   * Clusters segments into near-horizontal (top/bottom) and near-vertical (left/right) outer borders.
   */
  private fun detectQuadViaHoughLines(denoised: Mat, w: Int, h: Int): DocumentQuad? {
    val edges = Mat()
    val lines = Mat()
    return try {
      val med = approximateMedian(denoised)
      val low = (med * 0.50).coerceIn(20.0, 95.0)
      val high = (med * 1.25).coerceIn(60.0, 200.0)
      Imgproc.Canny(denoised, edges, low, high)
      val minLineLen = min(w, h) * 0.22
      Imgproc.HoughLinesP(edges, lines, 1.0, Math.PI / 180.0, 55, minLineLen, 28.0)
      if (lines.rows() < 4) return null

      val horiz = mutableListOf<EdgeSegment>()
      val vert = mutableListOf<EdgeSegment>()
      for (i in 0 until lines.rows()) {
        val data = lines.get(i, 0) ?: continue
        if (data.size < 4) continue
        val p1 = Point(data[0], data[1])
        val p2 = Point(data[2], data[3])
        val len = hypot(p2.x - p1.x, p2.y - p1.y)
        if (len < minLineLen) continue
        val dx = (p2.x - p1.x) / len
        val dy = (p2.y - p1.y) / len
        val seg = EdgeSegment(p1, p2, len, dx, dy)
        if (abs(dx) > 0.78) horiz.add(seg)
        else if (abs(dy) > 0.78) vert.add(seg)
      }
      if (horiz.size < 2 || vert.size < 2) return null

      val top = horiz.filter { ((it.p1.y + it.p2.y) * 0.5) < h * 0.45 }.maxByOrNull { it.length } ?: return null
      val bottom = horiz.filter { ((it.p1.y + it.p2.y) * 0.5) > h * 0.55 }.maxByOrNull { it.length } ?: return null
      val left = vert.filter { ((it.p1.x + it.p2.x) * 0.5) < w * 0.45 }.maxByOrNull { it.length } ?: return null
      val right = vert.filter { ((it.p1.x + it.p2.x) * 0.5) > w * 0.55 }.maxByOrNull { it.length } ?: return null

      val tl = intersectLines(top, left) ?: return null
      val tr = intersectLines(top, right) ?: return null
      val br = intersectLines(bottom, right) ?: return null
      val bl = intersectLines(bottom, left) ?: return null

      val norm = listOf(tl, tr, br, bl).map {
        NormPoint(
          (it.x / (w - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
          (it.y / (h - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
        )
      }
      orderCornersAroundCentroid(norm)
    } catch (_: Throwable) {
      null
    } finally {
      edges.release()
      lines.release()
    }
  }

  /**
   * Nudges each of the 4 quad sides onto the strongest nearby Sobel gradient ridge and re-intersects corners.
   */
  private fun refineQuadWithGradients(
    quad: DocumentQuad,
    gradData: FloatArray,
    w: Int,
    h: Int,
    searchFraction: Double = 0.036,
  ): DocumentQuad? {
    val pts = quad.asList().map { Point((it.x * (w - 1)).toDouble(), (it.y * (h - 1)).toDouble()) }
    val searchPx = max(4, (min(w, h) * searchFraction).toInt())
    val fittedLines = ArrayList<EdgeSegment>(4)

    for (s in 0 until 4) {
      val a = pts[s]
      val b = pts[(s + 1) % 4]
      val edgeLen = hypot(b.x - a.x, b.y - a.y)
      if (edgeLen < 12.0) return null
      val tx = (b.x - a.x) / edgeLen
      val ty = (b.y - a.y) / edgeLen
      // Normal perpendicular to edge
      val nx = -ty
      val ny = tx

      val peaks = mutableListOf<Point>()
      val stations = 28
      for (k in 0 until stations) {
        val u = 0.14 + 0.72 * (k.toDouble() / (stations - 1))
        val bx = a.x + (b.x - a.x) * u
        val by = a.y + (b.y - a.y) * u

        var bestVal = 0.18f
        var bestD = 0
        var found = false
        for (d in -searchPx..searchPx) {
          val px = (bx + nx * d).toInt()
          val py = (by + ny * d).toInt()
          if (px !in 1 until w - 1 || py !in 1 until h - 1) continue
          val v = gradData[py * w + px]
          // Slight bias toward keeping close to original edge if gradient is tied
          val weighted = v * (1f - 0.18f * abs(d).toFloat() / searchPx)
          if (weighted > bestVal) {
            bestVal = weighted
            bestD = d
            found = true
          }
        }
        if (found) peaks.add(Point(bx + nx * bestD, by + ny * bestD))
      }

      if (peaks.size < 6) {
        fittedLines.add(EdgeSegment(a, b, edgeLen, tx, ty))
      } else {
        // Fit robust straight line using OpenCV fitLine (HUBER loss ignores outlier text notches!)
        val ptsMat = MatOfPoint2f(*peaks.toTypedArray())
        val lineOut = Mat()
        try {
          Imgproc.fitLine(ptsMat, lineOut, Imgproc.DIST_HUBER, 0.0, 0.01, 0.01)
          val vx = lineOut.get(0, 0)[0]
          val vy = lineOut.get(1, 0)[0]
          val x0 = lineOut.get(2, 0)[0]
          val y0 = lineOut.get(3, 0)[0]
          fittedLines.add(EdgeSegment(Point(x0, y0), Point(x0 + vx * edgeLen, y0 + vy * edgeLen), edgeLen, vx, vy))
        } catch (_: Throwable) {
          fittedLines.add(EdgeSegment(a, b, edgeLen, tx, ty))
        } finally {
          ptsMat.release(); lineOut.release()
        }
      }
    }

    val corners = Array(4) { i ->
      intersectLines(fittedLines[i], fittedLines[(i + 1) % 4]) ?: return null
    }
    val norm = corners.map {
      NormPoint(
        (it.x / (w - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
        (it.y / (h - 1).coerceAtLeast(1)).toFloat().coerceIn(0.005f, 0.995f),
      )
    }
    return orderCornersAroundCentroid(norm)
  }

  private fun computeAngleRegularity(quad: DocumentQuad): Double {
    val pts = quad.asList()
    var maxCos = 0.0
    var sumPenalty = 0.0
    for (i in 0 until 4) {
      val prev = pts[(i + 3) % 4]
      val curr = pts[i]
      val next = pts[(i + 1) % 4]
      val dx1 = (prev.x - curr.x).toDouble()
      val dy1 = (prev.y - curr.y).toDouble()
      val dx2 = (next.x - curr.x).toDouble()
      val dy2 = (next.y - curr.y).toDouble()
      val len = hypot(dx1, dy1) * hypot(dx2, dy2)
      if (len < 1e-6) return 0.0
      val cosAngle = ((dx1 * dx2 + dy1 * dy2) / len).coerceIn(-1.0, 1.0)
      maxCos = max(maxCos, abs(cosAngle))
      val deg = Math.toDegrees(acos(cosAngle))
      sumPenalty += abs(90.0 - deg) / 90.0
    }
    // Reject overly sharp/flat angles (< 40° or > 140°)
    return if (maxCos > 0.77) 0.0 else (1.0 - sumPenalty / 3.8).coerceIn(0.0, 1.0)
  }

  /**
   * Fast, rotation-aware live CameraX YUV_420_888 detector using BOTH luminance (Y) AND chroma (U, V)
   * planes so whole-paper color vs. abrupt background color change works live inside the camera viewfinder!
   */
  fun detectQuadFromYuv(
    yPlane: ByteArray,
    yRowStride: Int,
    uPlane: ByteArray?,
    uRowStride: Int,
    uPixelStride: Int,
    vPlane: ByteArray?,
    vRowStride: Int,
    vPixelStride: Int,
    width: Int,
    height: Int,
    rotationDegrees: Int = 0,
    mode: DetectionMode = DetectionMode.DOCUMENT,
  ): DetectionResult? {
    if (!ensureOpenCv()) return null
    return try {
      val maxSide = 360
      val step = max(1, max(width, height) / maxSide)
      val sw = (width / step).coerceAtLeast(32)
      val sh = (height / step).coerceAtLeast(32)
      val hasChroma = uPlane != null && vPlane != null && uPixelStride > 0 && vPixelStride > 0

      val grayBytes = ByteArray(sw * sh)
      val yuvBytes = if (hasChroma) ByteArray(sw * sh * 3) else null
      for (y in 0 until sh) {
        val sy = y * step
        val ySrcRow = sy * yRowStride
        val uvSrcRow = (sy / 2) * uRowStride
        val vSrcRow = (sy / 2) * vRowStride
        val dstRow = y * sw
        for (x in 0 until sw) {
          val sx = x * step
          val yIdx = ySrcRow + sx
          val yVal = if (yIdx in yPlane.indices) yPlane[yIdx] else 0
          grayBytes[dstRow + x] = yVal
          if (yuvBytes != null && uPlane != null && vPlane != null) {
            val uIdx = uvSrcRow + (sx / 2) * uPixelStride
            val vIdx = vSrcRow + (sx / 2) * vPixelStride
            val pIdx = (dstRow + x) * 3
            yuvBytes[pIdx] = yVal
            // OpenCV Lab-like ordering: L = Y, a ~ V, b ~ U
            yuvBytes[pIdx + 1] = if (vIdx in vPlane.indices) vPlane[vIdx] else 128.toByte()
            yuvBytes[pIdx + 2] = if (uIdx in uPlane.indices) uPlane[uIdx] else 128.toByte()
          }
        }
      }

      val rawGray = Mat(sh, sw, CvType.CV_8UC1)
      rawGray.put(0, 0, grayBytes)
      val gray = Mat()
      val normRot = ((rotationDegrees % 360) + 360) % 360
      when (normRot) {
        90 -> Core.rotate(rawGray, gray, Core.ROTATE_90_CLOCKWISE)
        180 -> Core.rotate(rawGray, gray, Core.ROTATE_180)
        270 -> Core.rotate(rawGray, gray, Core.ROTATE_90_COUNTERCLOCKWISE)
        else -> rawGray.copyTo(gray)
      }
      rawGray.release()

      val colorLab = if (yuvBytes != null) {
        val rawColor = Mat(sh, sw, CvType.CV_8UC3)
        rawColor.put(0, 0, yuvBytes)
        val rotColor = Mat()
        when (normRot) {
          90 -> Core.rotate(rawColor, rotColor, Core.ROTATE_90_CLOCKWISE)
          180 -> Core.rotate(rawColor, rotColor, Core.ROTATE_180)
          270 -> Core.rotate(rawColor, rotColor, Core.ROTATE_90_COUNTERCLOCKWISE)
          else -> rawColor.copyTo(rotColor)
        }
        rawColor.release()
        rotColor
      } else null

      val w = gray.cols()
      val h = gray.rows()
      val denoised = Mat()
      val gradMag = Mat()
      val otsu = Mat()
      val otsuInv = Mat()
      val autoCanny = Mat()
      val kLarge = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
      val kMed = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
      val kTiny = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))

      try {
        Imgproc.GaussianBlur(gray, denoised, Size(5.0, 5.0), 0.0)
        val labData = if (colorLab != null) {
          buildFusedGradientMap(denoised, colorLab, gradMag)
          ByteArray(w * h * 3).also { colorLab.get(0, 0, it) }
        } else {
          buildNormalizedGradientMap(denoised, gradMag)
          null
        }
        val gradData = FloatArray(w * h)
        gradMag.get(0, 0, gradData)

        val area = (w * h).toDouble()
        val minAreaRatio = if (mode == DetectionMode.ID_CARD) 0.05 else 0.08
        val candidates = mutableListOf<ScoredQuad>()

        // Fast whole-paper color region + abrupt background step layers when chroma is available!
        if (labData != null) {
          val paperColor = estimatePaperLabColor(labData, w, h, mode)
          val paperMask = buildPaperColorRegionMask(labData, paperColor, w, h, kLarge, kMed)
          try {
            collectCandidates(paperMask, gradData, labData, w, h, area, minAreaRatio, mode, "live_paper_color", candidates)
          } finally {
            paperMask.release()
          }
          detectQuadByAbruptColorTransition(labData, gradData, paperColor, w, h, mode)?.let { radial ->
            if (isValidConvexQuad(radial)) {
              scoreQuad(radial, gradData, labData, w, h, mode, "live_abrupt_color")?.let { candidates.add(it) }
            }
          }
          if (mode == DetectionMode.ID_CARD) {
            val bgClusters = samplePerimeterBackgroundClusters(labData, w, h)
            val ringMask = buildBackgroundRingColorDiffMask(labData, bgClusters, w, h, kLarge, kMed)
            try {
              collectCandidates(ringMask, gradData, labData, w, h, area, minAreaRatio, mode, "live_id_ring_diff", candidates)
            } finally {
              ringMask.release()
            }
            detectIdCardByInwardColorJump(labData, gradData, bgClusters, w, h)?.let { inward ->
              if (isValidConvexQuad(inward)) {
                scoreQuad(inward, gradData, labData, w, h, mode, "live_id_inward_jump")?.let { candidates.add(it) }
              }
            }
          }
        }

        Imgproc.threshold(denoised, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
        Imgproc.morphologyEx(otsu, otsu, Imgproc.MORPH_CLOSE, kMed)
        collectCandidates(otsu, gradData, labData, w, h, area, minAreaRatio, mode, "live_otsu", candidates)

        Core.bitwise_not(otsu, otsuInv)
        Imgproc.morphologyEx(otsuInv, otsuInv, Imgproc.MORPH_CLOSE, kMed)
        collectCandidates(otsuInv, gradData, labData, w, h, area, minAreaRatio, mode, "live_otsu_inv", candidates)

        val med = approximateMedian(denoised)
        val low = (med * 0.60).coerceIn(22.0, 110.0)
        val high = (med * 1.40).coerceIn(65.0, 210.0)
        Imgproc.Canny(denoised, autoCanny, low, high)
        Imgproc.dilate(autoCanny, autoCanny, kTiny)
        Imgproc.morphologyEx(autoCanny, autoCanny, Imgproc.MORPH_CLOSE, kMed)
        collectCandidates(autoCanny, gradData, labData, w, h, area, minAreaRatio, mode, "live_canny", candidates)

        val best = candidates.maxByOrNull { it.score } ?: return null
        val minScore = if (mode == DetectionMode.ID_CARD) 0.37 else 0.41
        if (best.score < minScore || best.edgeSupport < 0.15 || !isValidConvexQuad(best.quad)) return null

        // Fast live gradient snapping for ID cards so the orange viewfinder frame locks tightly to edges
        var liveQuad = best.quad
        if (mode == DetectionMode.ID_CARD) {
          val snapped = refineQuadWithGradients(liveQuad, gradData, w, h, 0.036)
          if (snapped != null && isValidConvexQuad(snapped)) {
            val sScore = scoreQuad(snapped, gradData, labData, w, h, mode, best.strategy)
            if (sScore != null && sScore.edgeSupport >= best.edgeSupport - 0.015) {
              liveQuad = snapped
            }
          }
        }

        val confidence = ((best.score - 0.25) / 0.65).toFloat().coerceIn(0.1f, 0.99f)
        DetectionResult(orderCornersAroundCentroid(liveQuad.asList()), confidence, best.strategy)
      } finally {
        gray.release(); colorLab?.release(); denoised.release(); gradMag.release()
        otsu.release(); otsuInv.release(); autoCanny.release()
        kLarge.release(); kMed.release(); kTiny.release()
      }
    } catch (_: Throwable) {
      null
    }
  }

  /**
   * Fast, rotation-aware live CameraX YUV_420_888 Y-plane detector.
   * Delegates to [detectQuadFromYuv] without chroma planes.
   */
  fun detectQuadFromLuma(
    luma: ByteArray,
    width: Int,
    height: Int,
    rowStride: Int,
    rotationDegrees: Int = 0,
    mode: DetectionMode = DetectionMode.DOCUMENT,
  ): DetectionResult? = detectQuadFromYuv(
    yPlane = luma,
    yRowStride = rowStride,
    uPlane = null,
    uRowStride = 0,
    uPixelStride = 0,
    vPlane = null,
    vRowStride = 0,
    vPixelStride = 0,
    width = width,
    height = height,
    rotationDegrees = rotationDegrees,
    mode = mode,
  )

  /**
   * Maps a normalized upright quad from a rotated analysis frame (width=[frameW], height=[frameH])
   * into exact Compose screen coordinates when PreviewView uses ScaleType.FILL_CENTER.
   */
  fun mapQuadToFillCenter(
    quad: DocumentQuad,
    frameW: Int,
    frameH: Int,
    viewW: Float,
    viewH: Float,
  ): List<Pair<Float, Float>> {
    if (frameW <= 0 || frameH <= 0 || viewW <= 0f || viewH <= 0f) {
      return quad.asList().map { it.x * viewW to it.y * viewH }
    }
    val scale = max(viewW / frameW.toFloat(), viewH / frameH.toFloat())
    val scaledW = frameW * scale
    val scaledH = frameH * scale
    val offsetX = (viewW - scaledW) / 2f
    val offsetY = (viewH - scaledH) / 2f
    return quad.asList().map { pt ->
      (offsetX + pt.x * scaledW) to (offsetY + pt.y * scaledH)
    }
  }

  /** Temporal smoother for live CameraX quad overlay so edges glide smoothly instead of jumping. */
  class QuadSmoother(private val alpha: Float = 0.35f) {
    private var current: DocumentQuad? = null
    private var consecutiveMisses = 0
    private var consecutiveHits = 0

    fun update(next: DocumentQuad?): DocumentQuad? {
      if (next == null) {
        consecutiveHits = 0
        consecutiveMisses++
        if (consecutiveMisses >= 4) current = null
        return current
      }
      consecutiveMisses = 0
      consecutiveHits++
      val prev = current
      if (prev == null) {
        if (consecutiveHits >= 2) {
          current = next
        }
        return current
      }
      val iou = computeQuadIoU(prev, next)
      current = if (iou < 0.35f) {
        // Large jump (user moved camera or swapped card) -> snap faster
        lerpQuad(prev, next, 0.72f)
      } else {
        lerpQuad(prev, next, alpha)
      }
      return current
    }

    private fun lerpQuad(a: DocumentQuad, b: DocumentQuad, t: Float): DocumentQuad {
      val la = a.asList()
      val lb = b.asList()
      return DocumentQuad.fromList(
        (0 until 4).map { i ->
          NormPoint(
            la[i].x + (lb[i].x - la[i].x) * t,
            la[i].y + (lb[i].y - la[i].y) * t,
          )
        }
      )
    }
  }

  /**
   * Orders 4 corners clockwise around their centroid (PRD Section 5.2).
   * Rotates the ordered ring so top-left (smallest x + y) is index 0.
   */
  fun orderCornersAroundCentroid(points: List<NormPoint>): DocumentQuad {
    if (points.size != 4) return DocumentQuad.FULL
    val cx = points.map { it.x }.average().toFloat()
    val cy = points.map { it.y }.average().toFloat()
    val sorted = points.sortedBy { atan2((it.y - cy).toDouble(), (it.x - cx).toDouble()) }
    val tlIndex = sorted.indices.minByOrNull { sorted[it].x + sorted[it].y } ?: 0
    val rotated = (0 until 4).map { sorted[(tlIndex + it) % 4] }
    return DocumentQuad.fromList(rotated)
  }

  /** Verifies strict convexity, consistent winding direction, non-self-intersection, and minimum area. */
  fun isValidConvexQuad(quad: DocumentQuad): Boolean {
    val pts = quad.asList()
    var positiveCount = 0
    var negativeCount = 0
    for (i in 0 until 4) {
      val a = pts[i]
      val b = pts[(i + 1) % 4]
      val c = pts[(i + 2) % 4]
      val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
      if (cross > 1e-5f) positiveCount++
      else if (cross < -1e-5f) negativeCount++
      else return false
    }
    if (positiveCount != 4 && negativeCount != 4) return false
    return polygonArea(pts) >= 0.03f
  }

  fun polygonArea(pts: List<NormPoint>): Float {
    var sum = 0f
    for (i in pts.indices) {
      val a = pts[i]
      val b = pts[(i + 1) % pts.size]
      sum += (a.x * b.y - b.x * a.y)
    }
    return abs(sum) * 0.5f
  }

  fun computeQuadIoU(a: DocumentQuad, b: DocumentQuad): Float {
    val la = a.asList(); val lb = b.asList()
    val interW = (min(la.maxOf { it.x }, lb.maxOf { it.x }) - max(la.minOf { it.x }, lb.minOf { it.x })).coerceAtLeast(0f)
    val interH = (min(la.maxOf { it.y }, lb.maxOf { it.y }) - max(la.minOf { it.y }, lb.minOf { it.y })).coerceAtLeast(0f)
    val inter = interW * interH
    val areaA = (la.maxOf { it.x } - la.minOf { it.x }) * (la.maxOf { it.y } - la.minOf { it.y })
    val areaB = (lb.maxOf { it.x } - lb.minOf { it.x }) * (lb.maxOf { it.y } - lb.minOf { it.y })
    val union = areaA + areaB - inter
    return if (union > 0f) inter / union else 0f
  }

  /**
   * Computes perspective rectification via OpenCV Imgproc.getPerspectiveTransform + warpPerspective
   * (PRD Section 5.1 & 5.2). Applies rounded-corner mask AFTER perspective warp for ID-1 cards.
   */
  fun rectifyPerspective(
    source: Bitmap,
    quad: DocumentQuad,
    forcedAspectRatio: Double? = null,
    roundedCornerRatioOfWidth: Float = 0f,
    targetWidthPx: Int? = null,
  ): Bitmap {
    val safeQuad = if (isValidConvexQuad(quad)) orderCornersAroundCentroid(quad.asList()) else DocumentQuad.FULL
    val safeSource = ensureArgb8888(source)
    val sw = safeSource.width.toDouble()
    val sh = safeSource.height.toDouble()

    val tl = Point(safeQuad.topLeft.x * sw, safeQuad.topLeft.y * sh)
    val tr = Point(safeQuad.topRight.x * sw, safeQuad.topRight.y * sh)
    val br = Point(safeQuad.bottomRight.x * sw, safeQuad.bottomRight.y * sh)
    val bl = Point(safeQuad.bottomLeft.x * sw, safeQuad.bottomLeft.y * sh)

    val topW = hypot(tr.x - tl.x, tr.y - tl.y)
    val botW = hypot(br.x - bl.x, br.y - bl.y)
    val leftH = hypot(bl.x - tl.x, bl.y - tl.y)
    val rightH = hypot(br.x - tr.x, br.y - tr.y)
    val rawW = max(topW, botW).coerceAtLeast(64.0)
    val rawH = max(leftH, rightH).coerceAtLeast(64.0)

    val outW: Int
    val outH: Int
    if (forcedAspectRatio != null && forcedAspectRatio > 0.1) {
      val baseW = targetWidthPx ?: rawW.toInt().coerceIn(800, 1800)
      outW = baseW
      outH = (baseW / forcedAspectRatio).toInt().coerceAtLeast(64)
    } else {
      val scaleCap = if (max(rawW, rawH) > 3200.0) 3200.0 / max(rawW, rawH) else 1.0
      outW = (rawW * scaleCap).toInt().coerceAtLeast(64)
      outH = (rawH * scaleCap).toInt().coerceAtLeast(64)
    }

    val warped = if (ensureOpenCv()) {
      try {
        val srcMat = Mat()
        val dstMat = Mat()
        val srcPts = MatOfPoint2f(tl, tr, br, bl)
        val dstPts = MatOfPoint2f(
          Point(0.0, 0.0),
          Point((outW - 1).toDouble(), 0.0),
          Point((outW - 1).toDouble(), (outH - 1).toDouble()),
          Point(0.0, (outH - 1).toDouble()),
        )
        val homography = Imgproc.getPerspectiveTransform(srcPts, dstPts)
        try {
          Utils.bitmapToMat(safeSource, srcMat)
          Imgproc.warpPerspective(
            srcMat,
            dstMat,
            homography,
            Size(outW.toDouble(), outH.toDouble()),
            Imgproc.INTER_LANCZOS4,
            Core.BORDER_REPLICATE,
          )
          val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
          Utils.matToBitmap(dstMat, outBmp)
          outBmp
        } finally {
          srcPts.release(); dstPts.release(); homography.release(); srcMat.release(); dstMat.release()
        }
      } catch (_: Throwable) {
        rectifyPerspectiveFallback(safeSource, safeQuad, outW, outH)
      }
    } else {
      rectifyPerspectiveFallback(safeSource, safeQuad, outW, outH)
    }
    if (safeSource !== source) safeSource.recycle()

    if (roundedCornerRatioOfWidth <= 0f) return warped

    // PRD Section 6.6: apply anti-aliased rounded-corner clip AFTER warpPerspective
    val masked = applyRoundedCornerMask(warped, roundedCornerRatioOfWidth)
    if (masked !== warped) warped.recycle()
    return masked
  }

  /** Clips a card bitmap to anti-aliased rounded corners (safe to re-run after OpenCV RGB filters). */
  fun applyRoundedCornerMask(source: Bitmap, roundedCornerRatioOfWidth: Float): Bitmap {
    if (roundedCornerRatioOfWidth <= 0f) return source
    val outW = source.width
    val outH = source.height
    val masked = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(masked)
    val r = outW * roundedCornerRatioOfWidth
    val clipPath = Path().apply {
      addRoundRect(RectF(0f, 0f, outW.toFloat(), outH.toFloat()), r, r, Path.Direction.CW)
    }
    canvas.clipPath(clipPath)
    canvas.drawBitmap(source, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    return masked
  }

  private fun rectifyPerspectiveFallback(
    source: Bitmap,
    safeQuad: DocumentQuad,
    outW: Int,
    outH: Int,
  ): Bitmap {
    val sw = source.width.toFloat()
    val sh = source.height.toFloat()
    val srcPts = floatArrayOf(
      safeQuad.topLeft.x * sw, safeQuad.topLeft.y * sh,
      safeQuad.topRight.x * sw, safeQuad.topRight.y * sh,
      safeQuad.bottomRight.x * sw, safeQuad.bottomRight.y * sh,
      safeQuad.bottomLeft.x * sw, safeQuad.bottomLeft.y * sh,
    )
    val dstPts = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
    val matrix = Matrix()
    matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    Canvas(out).drawBitmap(source, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    return out
  }

  /** Evaluates image blur (Laplacian variance), glare saturation, and clipping. */
  fun evaluateQuality(bitmap: Bitmap): QualityMetrics {
    val maxSide = 240
    val scale = maxSide.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1)
    val w = (bitmap.width * scale).toInt().coerceAtLeast(32)
    val h = (bitmap.height * scale).toInt().coerceAtLeast(32)
    val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
    return try {
      val pixels = IntArray(w * h)
      small.getPixels(pixels, 0, w, 0, 0, w, h)
      val gray = IntArray(w * h) {
        val c = pixels[it]
        (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
      }
      var lapSum = 0.0
      var lapSqSum = 0.0
      var lapCount = 0
      var glareCount = 0
      var clipCount = 0
      for (y in 1 until h - 1) {
        for (x in 1 until w - 1) {
          val v = gray[y * w + x]
          if (v >= 250) glareCount++
          if (v <= 3 || v >= 252) clipCount++
          val lap = -4 * v + gray[(y - 1) * w + x] + gray[(y + 1) * w + x] + gray[y * w + (x - 1)] + gray[y * w + (x + 1)]
          lapSum += lap
          lapSqSum += lap * lap
          lapCount++
        }
      }
      val mean = lapSum / lapCount.coerceAtLeast(1)
      val variance = (lapSqSum / lapCount.coerceAtLeast(1) - mean * mean).coerceAtLeast(0.0).toFloat()
      val glareFrac = glareCount.toFloat() / lapCount.coerceAtLeast(1)
      val clipFrac = clipCount.toFloat() / lapCount.coerceAtLeast(1)
      val isBlurry = variance < 85f
      val hasGlare = glareFrac > 0.14f
      val msg = when {
        isBlurry && hasGlare -> "Low sharpness and bright glare detected — retake recommended"
        isBlurry -> "Image may be blurry — hold steady or retake"
        hasGlare -> "Bright glare detected on surface — tilt slightly"
        else -> null
      }
      QualityMetrics(
        blurScore = sqrt(variance),
        glareFraction = glareFrac,
        clippingFraction = clipFrac,
        colorShiftWarning = false,
        isBlurry = isBlurry,
        hasGlare = hasGlare,
        warningMessage = msg,
      )
    } finally {
      if (small !== bitmap) small.recycle()
    }
  }
}
