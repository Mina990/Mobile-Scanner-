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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin classical document detection, centroid-based corner ordering, polygon validation,
 * blur/glare quality checks, and aspect-preserving perspective rectification.
 * (No OpenCV native binary dependency yet; serves as zero-network baseline engine.)
 */
object DocumentEdgeDetector {

  /** Detects the most likely document quad in normalized [0, 1] coordinates. */
  fun detectQuad(bitmap: Bitmap): DocumentQuad {
    val maxSide = 260
    val scale = maxSide.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1)
    val w = (bitmap.width * scale).toInt().coerceAtLeast(32)
    val h = (bitmap.height * scale).toInt().coerceAtLeast(32)
    val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
    return try {
      val gray = toGrayscaleArray(small)
      detectQuadFromLuma(gray, w, h)
    } finally {
      if (small !== bitmap) small.recycle()
    }
  }

  /** Fast path for CameraX YUV_420_888 Y-plane analysis without RGB conversion overhead. */
  fun detectQuadFromLuma(luma: ByteArray, width: Int, height: Int, rowStride: Int): DocumentQuad {
    val maxSide = 192
    val step = max(1, max(width, height) / maxSide)
    val w = (width / step).coerceAtLeast(24)
    val h = (height / step).coerceAtLeast(24)
    val gray = IntArray(w * h)
    for (y in 0 until h) {
      val srcRow = y * step * rowStride
      for (x in 0 until w) {
        val idx = srcRow + x * step
        gray[y * w + x] = if (idx < luma.size) (luma[idx].toInt() and 0xFF) else 0
      }
    }
    return detectQuadFromLuma(gray, w, h)
  }

  private fun detectQuadFromLuma(gray: IntArray, w: Int, h: Int): DocumentQuad {
    // 1. Compute Sobel edge magnitude
    val edges = IntArray(w * h)
    var sum = 0L
    var count = 0
    for (y in 1 until h - 1) {
      for (x in 1 until w - 1) {
        val tl = gray[(y - 1) * w + (x - 1)]
        val tc = gray[(y - 1) * w + x]
        val tr = gray[(y - 1) * w + (x + 1)]
        val ml = gray[y * w + (x - 1)]
        val mr = gray[y * w + (x + 1)]
        val bl = gray[(y + 1) * w + (x - 1)]
        val bc = gray[(y + 1) * w + x]
        val br = gray[(y + 1) * w + (x + 1)]
        val gx = -tl + tr - 2 * ml + 2 * mr - bl + br
        val gy = -tl - 2 * tc - tr + bl + 2 * bc + br
        val mag = min(255, abs(gx) + abs(gy))
        edges[y * w + x] = mag
        sum += mag
        count++
      }
    }
    val mean = if (count > 0) sum.toDouble() / count else 20.0
    val threshold = (mean * 2.1).coerceIn(32.0, 145.0).toInt()

    // 2. Find extreme high-edge points inside each quadrant (excluding outer 2% border noise)
    val marginX = (w * 0.02f).toInt().coerceAtLeast(2)
    val marginY = (h * 0.02f).toInt().coerceAtLeast(2)
    var sumX = 0L
    var sumY = 0L
    var edgeCount = 0

    for (y in marginY until h - marginY) {
      for (x in marginX until w - marginX) {
        if (edges[y * w + x] >= threshold) {
          sumX += x
          sumY += y
          edgeCount++
        }
      }
    }
    if (edgeCount < (w * h) * 0.008) {
      return DocumentQuad.FULL
    }
    val cx = sumX.toFloat() / edgeCount
    val cy = sumY.toFloat() / edgeCount

    var tl = NormPoint(0.06f, 0.06f); var bestTl = -1f
    var tr = NormPoint(0.94f, 0.06f); var bestTr = -1f
    var br = NormPoint(0.94f, 0.94f); var bestBr = -1f
    var bl = NormPoint(0.06f, 0.94f); var bestBl = -1f

    for (y in marginY until h - marginY) {
      for (x in marginX until w - marginX) {
        val m = edges[y * w + x]
        if (m < threshold) continue
        val dx = x - cx
        val dy = y - cy
        val dist = hypot(dx, dy) * (0.75f + (m / 255f) * 0.25f)
        val nx = (x.toFloat() / (w - 1)).coerceIn(0.02f, 0.98f)
        val ny = (y.toFloat() / (h - 1)).coerceIn(0.02f, 0.98f)
        when {
          dx <= 0f && dy <= 0f && dist > bestTl -> { bestTl = dist; tl = NormPoint(nx, ny) }
          dx >= 0f && dy <= 0f && dist > bestTr -> { bestTr = dist; tr = NormPoint(nx, ny) }
          dx >= 0f && dy >= 0f && dist > bestBr -> { bestBr = dist; br = NormPoint(nx, ny) }
          dx <= 0f && dy >= 0f && dist > bestBl -> { bestBl = dist; bl = NormPoint(nx, ny) }
        }
      }
    }

    val ordered = orderCornersAroundCentroid(listOf(tl, tr, br, bl))
    return if (isValidConvexQuad(ordered) && polygonArea(ordered.asList()) >= 0.14f) {
      ordered
    } else {
      DocumentQuad.FULL
    }
  }

  /**
   * Orders 4 corners clockwise around their centroid (PRD Section 5.2: never rely solely on sum/diff).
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
    val aMinX = la.minOf { it.x }; val aMaxX = la.maxOf { it.x }
    val aMinY = la.minOf { it.y }; val aMaxY = la.maxOf { it.y }
    val bMinX = lb.minOf { it.x }; val bMaxX = lb.maxOf { it.x }
    val bMinY = lb.minOf { it.y }; val bMaxY = lb.maxOf { it.y }
    val interW = (min(aMaxX, bMaxX) - max(aMinX, bMinX)).coerceAtLeast(0f)
    val interH = (min(aMaxY, bMaxY) - max(aMinY, bMinY)).coerceAtLeast(0f)
    val inter = interW * interH
    val areaA = (aMaxX - aMinX) * (aMaxY - aMinY)
    val areaB = (bMaxX - bMinX) * (bMaxY - bMinY)
    val union = areaA + areaB - inter
    return if (union > 0f) inter / union else 0f
  }

  /**
   * Computes perspective rectification via Matrix.setPolyToPoly.
   * When [forcedAspectRatio] is provided (e.g. frozen ID-1 = 85.60 / 53.98), output preserves exact ratio without stretching.
   */
  fun rectifyPerspective(
    source: Bitmap,
    quad: DocumentQuad,
    forcedAspectRatio: Double? = null,
    roundedCornerRatioOfWidth: Float = 0f,
    targetWidthPx: Int? = null,
  ): Bitmap {
    val safeQuad = if (isValidConvexQuad(quad)) orderCornersAroundCentroid(quad.asList()) else DocumentQuad.FULL
    val sw = source.width.toFloat()
    val sh = source.height.toFloat()

    val tl = floatArrayOf(safeQuad.topLeft.x * sw, safeQuad.topLeft.y * sh)
    val tr = floatArrayOf(safeQuad.topRight.x * sw, safeQuad.topRight.y * sh)
    val br = floatArrayOf(safeQuad.bottomRight.x * sw, safeQuad.bottomRight.y * sh)
    val bl = floatArrayOf(safeQuad.bottomLeft.x * sw, safeQuad.bottomLeft.y * sh)

    val topW = hypot(tr[0] - tl[0], tr[1] - tl[1])
    val botW = hypot(br[0] - bl[0], br[1] - bl[1])
    val leftH = hypot(bl[0] - tl[0], bl[1] - tl[1])
    val rightH = hypot(br[0] - tr[0], br[1] - tr[1])

    val rawW = max(topW, botW).coerceAtLeast(64f)
    val rawH = max(leftH, rightH).coerceAtLeast(64f)

    val outW: Int
    val outH: Int
    if (forcedAspectRatio != null && forcedAspectRatio > 0.1) {
      val baseW = targetWidthPx ?: rawW.toInt().coerceIn(800, 1800)
      outW = baseW
      outH = (baseW / forcedAspectRatio).toInt().coerceAtLeast(64)
    } else {
      val scaleCap = if (max(rawW, rawH) > 2000f) 2000f / max(rawW, rawH) else 1f
      outW = (rawW * scaleCap).toInt().coerceAtLeast(64)
      outH = (rawH * scaleCap).toInt().coerceAtLeast(64)
    }

    // Invert mapping so destination rectangle samples cleanly from source quad
    val srcPts = floatArrayOf(tl[0], tl[1], tr[0], tr[1], br[0], br[1], bl[0], bl[1])
    val dstPts = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
    val matrix = Matrix()
    val mapped = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)

    val rectified = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(rectified)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    // PRD Section 6.6: apply rounded-corner mask AFTER perspective correction with anti-aliasing
    if (roundedCornerRatioOfWidth > 0f) {
      val r = outW * roundedCornerRatioOfWidth
      val clipPath = Path().apply {
        addRoundRect(RectF(0f, 0f, outW.toFloat(), outH.toFloat()), r, r, Path.Direction.CW)
      }
      canvas.clipPath(clipPath)
    }

    if (mapped) {
      canvas.drawBitmap(source, matrix, paint)
    } else {
      canvas.drawBitmap(source, null, RectF(0f, 0f, outW.toFloat(), outH.toFloat()), paint)
    }
    return rectified
  }

  /** Evaluates image blur (Laplacian variance), glare saturation, and clipping. */
  fun evaluateQuality(bitmap: Bitmap): QualityMetrics {
    val maxSide = 220
    val scale = maxSide.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1)
    val w = (bitmap.width * scale).toInt().coerceAtLeast(32)
    val h = (bitmap.height * scale).toInt().coerceAtLeast(32)
    val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
    return try {
      val gray = toGrayscaleArray(small)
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
          val lap = -4 * v +
            gray[(y - 1) * w + x] +
            gray[(y + 1) * w + x] +
            gray[y * w + (x - 1)] +
            gray[y * w + (x + 1)]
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
        hasGlare -> "Bright glare detected on surface — tilt slightly to avoid reflection"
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

  private fun toGrayscaleArray(bitmap: Bitmap): IntArray {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    val out = IntArray(w * h)
    for (i in pixels.indices) {
      val c = pixels[i]
      val r = (c shr 16) and 0xFF
      val g = (c shr 8) and 0xFF
      val b = c and 0xFF
      out[i] = (r * 77 + g * 150 + b * 29) shr 8
    }
    return out
  }
}
