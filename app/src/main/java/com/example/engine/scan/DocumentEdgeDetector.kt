package com.example.engine.scan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.example.core.model.DocumentQuad
import com.example.core.model.NormPoint
import com.example.core.model.QualityMetrics
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * OpenCV 4.13.0 multi-strategy document edge detection & perspective rectification engine (PRD Section 5).
 *
 * Uses three complementary candidate pipelines to reliably isolate light/white documents even against
 * busy, patterned, or colored backgrounds (bedsheets, wood grain, fabric):
 *  1. HSV low-saturation / bright-paper segmentation + morphology close/open.
 *  2. Grayscale GaussianBlur + Otsu threshold + morphology.
 *  3. Multi-threshold Canny edge detection (30/100 and 50/150) + dilation.
 *
 * Candidates are approximated via approxPolyDP (with convexHull fallback for rounded/creased corners)
 * and scored by area fraction, rectangularity, interior-vs-exterior brightness contrast, and corner angles.
 * Rectification uses Imgproc.getPerspectiveTransform + Imgproc.warpPerspective (cubic interpolation).
 */
object DocumentEdgeDetector {

  private data class ScoredQuad(val quad: DocumentQuad, val score: Double)

  /** Detects the most likely document quad in normalized [0, 1] coordinates. */
  fun detectQuad(bitmap: Bitmap): DocumentQuad {
    return try {
      detectQuadWithOpenCv(bitmap)
    } catch (_: Throwable) {
      // Safe fallback if native OpenCV is unavailable in JVM unit test environments
      detectQuadFallback(bitmap)
    }
  }

  private fun detectQuadWithOpenCv(bitmap: Bitmap): DocumentQuad {
    val maxSide = 640.0
    val scale = maxSide / max(bitmap.width, bitmap.height).coerceAtLeast(1)
    val w = (bitmap.width * scale).toInt().coerceAtLeast(64)
    val h = (bitmap.height * scale).toInt().coerceAtLeast(64)
    val scaled = if (scale < 0.99) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap

    val rgba = Mat()
    val rgb = Mat()
    val gray = Mat()
    val blurred = Mat()
    val hsv = Mat()

    try {
      Utils.bitmapToMat(scaled, rgba)
      Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
      Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
      Imgproc.GaussianBlur(gray, blurred, Size(7.0, 7.0), 0.0)
      Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)

      val imageArea = (w * h).toDouble()
      val candidates = mutableListOf<ScoredQuad>()
      val kernelLarge = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(13.0, 13.0))
      val kernelMed = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
      val kernelSmall = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))

      // Strategy 1: Bright low-saturation paper mask in HSV (excels on red/blue/patterned cloth & desks)
      val paperMask = Mat()
      try {
        Core.inRange(hsv, Scalar(0.0, 0.0, 128.0), Scalar(180.0, 88.0, 255.0), paperMask)
        Imgproc.morphologyEx(paperMask, paperMask, Imgproc.MORPH_CLOSE, kernelLarge)
        Imgproc.morphologyEx(paperMask, paperMask, Imgproc.MORPH_OPEN, kernelMed)
        collectCandidatesFromBinary(paperMask, gray, w, h, imageArea, strategyBonus = 1.25, candidates)
      } finally {
        paperMask.release()
      }

      // Strategy 1b: Adaptive paper brightness mask (handles dimmer/shadowed white pages)
      val meanScalar = Core.mean(gray)
      val satChan = Mat()
      val vChan = Mat()
      val adaptivePaper = Mat()
      val satMask = Mat()
      val valMask = Mat()
      try {
        Core.extractChannel(hsv, satChan, 1)
        Core.extractChannel(hsv, vChan, 2)
        val vLow = (meanScalar.`val`[0] * 0.96).coerceIn(90.0, 195.0)
        Imgproc.threshold(satChan, satMask, 92.0, 255.0, Imgproc.THRESH_BINARY_INV)
        Imgproc.threshold(vChan, valMask, vLow, 255.0, Imgproc.THRESH_BINARY)
        Core.bitwise_and(satMask, valMask, adaptivePaper)
        Imgproc.morphologyEx(adaptivePaper, adaptivePaper, Imgproc.MORPH_CLOSE, kernelLarge)
        Imgproc.morphologyEx(adaptivePaper, adaptivePaper, Imgproc.MORPH_OPEN, kernelMed)
        collectCandidatesFromBinary(adaptivePaper, gray, w, h, imageArea, strategyBonus = 1.15, candidates)
      } finally {
        satChan.release(); vChan.release(); adaptivePaper.release(); satMask.release(); valMask.release()
      }

      // Strategy 2: Grayscale Otsu threshold
      val otsu = Mat()
      try {
        Imgproc.threshold(blurred, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
        Imgproc.morphologyEx(otsu, otsu, Imgproc.MORPH_CLOSE, kernelMed)
        Imgproc.morphologyEx(otsu, otsu, Imgproc.MORPH_OPEN, kernelSmall)
        collectCandidatesFromBinary(otsu, gray, w, h, imageArea, strategyBonus = 1.0, candidates)
      } finally {
        otsu.release()
      }

      // Strategy 3: Multi-threshold Canny edge detection + morphological closing
      for ((low, high) in listOf(30.0 to 100.0, 50.0 to 150.0)) {
        val edges = Mat()
        try {
          Imgproc.Canny(blurred, edges, low, high)
          Imgproc.dilate(edges, edges, kernelSmall)
          Imgproc.morphologyEx(edges, edges, Imgproc.MORPH_CLOSE, kernelMed)
          collectCandidatesFromBinary(edges, gray, w, h, imageArea, strategyBonus = 0.92, candidates)
        } finally {
          edges.release()
        }
      }

      kernelLarge.release()
      kernelMed.release()
      kernelSmall.release()

      val best = candidates.maxByOrNull { it.score }
      return if (best != null && best.score > 0.25 && isValidConvexQuad(best.quad)) {
        best.quad
      } else {
        DocumentQuad.FULL
      }
    } finally {
      rgba.release(); rgb.release(); gray.release(); blurred.release(); hsv.release()
      if (scaled !== bitmap) scaled.recycle()
    }
  }

  private fun collectCandidatesFromBinary(
    binary: Mat,
    gray: Mat,
    w: Int,
    h: Int,
    imageArea: Double,
    strategyBonus: Double,
    out: MutableList<ScoredQuad>,
  ) {
    val contours = mutableListOf<MatOfPoint>()
    val hierarchy = Mat()
    try {
      Imgproc.findContours(binary, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
      val sorted = contours
        .sortedByDescending { Imgproc.contourArea(it) }
        .take(10)

      for (contour in sorted) {
        val rawArea = Imgproc.contourArea(contour)
        val areaRatio = rawArea / imageArea
        if (areaRatio < 0.08 || areaRatio > 0.97) continue

        val hullIdx = org.opencv.core.MatOfInt()
        Imgproc.convexHull(contour, hullIdx)
        val cPts = contour.toArray()
        val hullPts = hullIdx.toArray().map { cPts[it] }.toTypedArray()
        hullIdx.release()
        if (hullPts.size < 4) continue

        val hullMat = MatOfPoint(*hullPts)
        val hull2f = MatOfPoint2f(*hullPts)
        val peri = Imgproc.arcLength(hull2f, true)

        var quadPts: Array<Point>? = null
        for (eps in doubleArrayOf(0.02, 0.03, 0.04, 0.055, 0.075, 0.10)) {
          val approx = MatOfPoint2f()
          Imgproc.approxPolyDP(hull2f, approx, eps * peri, true)
          val arr = approx.toArray()
          approx.release()
          if (arr.size == 4) {
            quadPts = arr
            break
          }
        }

        // Fallback: rotated minimum-area bounding rectangle of the convex hull
        if (quadPts == null) {
          val rect = Imgproc.minAreaRect(hull2f)
          val boxPts = Array(4) { Point() }
          rect.points(boxPts)
          quadPts = boxPts
        }

        val rectArea = Imgproc.minAreaRect(hull2f).size.area().coerceAtLeast(1.0)
        val rectangularity = (Imgproc.contourArea(hullMat) / rectArea).coerceIn(0.0, 1.0)
        hullMat.release()
        hull2f.release()

        val normPts = quadPts.map {
          NormPoint(
            (it.x / (w - 1).coerceAtLeast(1)).toFloat().coerceIn(0.01f, 0.99f),
            (it.y / (h - 1).coerceAtLeast(1)).toFloat().coerceIn(0.01f, 0.99f),
          )
        }
        val quad = orderCornersAroundCentroid(normPts)
        if (!isValidConvexQuad(quad)) continue

        val qArea = polygonArea(quad.asList()).toDouble()
        if (qArea < 0.08 || qArea > 0.96) continue

        // Score geometry (prefer strong rectangularity & right-ish angles)
        val angleScore = computeAngleRegularity(quad)
        // Prefer interior brightness > surrounding border brightness (white paper on desk/fabric)
        val contrastScore = computeInteriorContrastScore(gray, quad, w, h)
        // Moderate preference for typical page area (0.20..0.85 of frame)
        val sizeScore = when {
          qArea in 0.18..0.86 -> 1.0
          qArea < 0.18 -> qArea / 0.18
          else -> (1.0 - (qArea - 0.86) * 2.5).coerceAtLeast(0.35)
        }

        val total = strategyBonus * (
          0.32 * sizeScore +
            0.26 * rectangularity +
            0.22 * angleScore +
            0.20 * contrastScore
          )
        out.add(ScoredQuad(quad, total))
      }
    } finally {
      contours.forEach { it.release() }
      hierarchy.release()
    }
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
      val cos = ((dx1 * dx2 + dy1 * dy2) / len).coerceIn(-1.0, 1.0)
      maxCos = max(maxCos, abs(cos))
      val deg = Math.toDegrees(acos(cos))
      sumPenalty += abs(90.0 - deg) / 90.0
    }
    return if (maxCos > 0.82) 0.1 else (1.0 - sumPenalty / 4.0).coerceIn(0.0, 1.0)
  }

  private fun computeInteriorContrastScore(gray: Mat, quad: DocumentQuad, w: Int, h: Int): Double {
    val insideMask = Mat.zeros(h, w, CvType.CV_8UC1)
    val outsideMask = Mat.zeros(h, w, CvType.CV_8UC1)
    val dilateMat = Mat()
    val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(19.0, 19.0))
    val polyMat = MatOfPoint(
      *quad.asList().map { Point((it.x * (w - 1)).toDouble(), (it.y * (h - 1)).toDouble()) }.toTypedArray(),
    )
    return try {
      Imgproc.fillConvexPoly(insideMask, polyMat, Scalar(255.0))
      Imgproc.dilate(insideMask, dilateMat, kernel)
      Core.subtract(dilateMat, insideMask, outsideMask)
      val inMean = Core.mean(gray, insideMask).`val`[0]
      val outMean = Core.mean(gray, outsideMask).`val`[0]
      // Strong bonus when the document interior is brighter than its immediate surroundings
      ((inMean - outMean + 15.0) / 95.0).coerceIn(0.0, 1.0)
    } catch (_: Throwable) {
      0.5
    } finally {
      polyMat.release(); insideMask.release(); outsideMask.release(); dilateMat.release(); kernel.release()
    }
  }

  /** Fast path for CameraX YUV_420_888 Y-plane analysis. */
  fun detectQuadFromLuma(luma: ByteArray, width: Int, height: Int, rowStride: Int): DocumentQuad {
    return try {
      val maxSide = 288
      val step = max(1, max(width, height) / maxSide)
      val w = (width / step).coerceAtLeast(32)
      val h = (height / step).coerceAtLeast(32)
      val grayBytes = ByteArray(w * h)
      for (y in 0 until h) {
        val srcRow = y * step * rowStride
        val dstRow = y * w
        for (x in 0 until w) {
          val idx = srcRow + x * step
          grayBytes[dstRow + x] = if (idx < luma.size) luma[idx] else 0
        }
      }
      val gray = Mat(h, w, CvType.CV_8UC1)
      gray.put(0, 0, grayBytes)
      val blurred = Mat()
      val edges = Mat()
      val otsu = Mat()
      val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
      try {
        Imgproc.GaussianBlur(gray, blurred, Size(5.0, 5.0), 0.0)
        val candidates = mutableListOf<ScoredQuad>()
        val area = (w * h).toDouble()

        Imgproc.threshold(blurred, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
        Imgproc.morphologyEx(otsu, otsu, Imgproc.MORPH_CLOSE, kernel)
        collectCandidatesFromBinary(otsu, gray, w, h, area, 1.1, candidates)

        Imgproc.Canny(blurred, edges, 45.0, 135.0)
        Imgproc.dilate(edges, edges, kernel)
        collectCandidatesFromBinary(edges, gray, w, h, area, 0.95, candidates)

        candidates.maxByOrNull { it.score }?.takeIf { it.score > 0.30 }?.quad ?: DocumentQuad.FULL
      } finally {
        gray.release(); blurred.release(); edges.release(); otsu.release(); kernel.release()
      }
    } catch (_: Throwable) {
      DocumentQuad.FULL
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
    val sorted = points.sortedBy { kotlin.math.atan2((it.y - cy).toDouble(), (it.x - cx).toDouble()) }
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
    return polygonArea(pts) >= 0.05f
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
    val sw = source.width.toDouble()
    val sh = source.height.toDouble()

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
      val scaleCap = if (max(rawW, rawH) > 2200.0) 2200.0 / max(rawW, rawH) else 1.0
      outW = (rawW * scaleCap).toInt().coerceAtLeast(64)
      outH = (rawH * scaleCap).toInt().coerceAtLeast(64)
    }

    val warped = try {
      val srcMat = Mat()
      val dstMat = Mat()
      Utils.bitmapToMat(source, srcMat)
      val srcPts = MatOfPoint2f(tl, tr, br, bl)
      val dstPts = MatOfPoint2f(
        Point(0.0, 0.0),
        Point((outW - 1).toDouble(), 0.0),
        Point((outW - 1).toDouble(), (outH - 1).toDouble()),
        Point(0.0, (outH - 1).toDouble()),
      )
      val homography = Imgproc.getPerspectiveTransform(srcPts, dstPts)
      Imgproc.warpPerspective(
        srcMat,
        dstMat,
        homography,
        Size(outW.toDouble(), outH.toDouble()),
        Imgproc.INTER_CUBIC,
        Core.BORDER_REPLICATE,
      )
      val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
      Utils.matToBitmap(dstMat, outBmp)
      srcPts.release(); dstPts.release(); homography.release(); srcMat.release(); dstMat.release()
      outBmp
    } catch (_: Throwable) {
      rectifyPerspectiveFallback(source, safeQuad, outW, outH)
    }

    if (roundedCornerRatioOfWidth <= 0f) return warped

    // PRD Section 6.6: apply anti-aliased rounded-corner clip AFTER warpPerspective
    val masked = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(masked)
    val r = outW * roundedCornerRatioOfWidth
    val clipPath = Path().apply {
      addRoundRect(RectF(0f, 0f, outW.toFloat(), outH.toFloat()), r, r, Path.Direction.CW)
    }
    canvas.clipPath(clipPath)
    canvas.drawBitmap(warped, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    warped.recycle()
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

  private fun detectQuadFallback(bitmap: Bitmap): DocumentQuad {
    // Simple non-OpenCV fallback (used only if native .so failed to load in JVM tests)
    return DocumentQuad.FULL
  }
}
