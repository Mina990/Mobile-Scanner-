package com.example.engine.image

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure OpenCV 4.13.0 page dewarping & crease/wrinkle flattening engine.
 *
 * 1) Geometric curve dewarping: extracts horizontal text-line strips, fits robust quadratic
 *    baselines y(u) = a*u^2 + b*u + c (with linear-in-y variation for book/cone curl),
 *    and applies a smooth CV_32F cubic remap to straighten bowed lines — automatically skipped
 *    when the page is already flat (zero distortion or blur on flat documents).
 *
 * 2) Crease / wrinkle / fold-shadow flattening: multi-scale CIE LAB CV_32F illumination
 *    envelope (coarse lighting + fine fold crease scale) removes sharp crease shadows and
 *    crumpled paper shading while leaving ink and color stamps crisp.
 */
object PageDewarper {

  data class LineCurveFit(
    val yCenterNorm: Double, // -1.0 (top) .. +1.0 (bottom)
    val a: Double,           // quadratic bow in normalized image height units
    val b: Double,           // linear tilt in normalized image height units
    val c: Double,           // vertical intercept in normalized image height units
    val rmsErrorNorm: Double,
    val spanNorm: Double,    // horizontal span fraction of image width
  )

  data class DewarpField(
    val a0: Double,
    val a1: Double,
    val b0: Double,
    val b1: Double,
    val lineCount: Int,
    val maxBowNorm: Double,
  ) {
    /** Evaluates source vertical displacement (normalized height units) at normalized (u, v) in [-1, 1]. */
    fun deltaYNorm(u: Double, v: Double): Double {
      val a = a0 + a1 * v
      val b = b0 + b1 * v
      // Remove center offset so center baseline stays anchored; flatten bow + gentle tilt
      return a * (u * u) + b * u
    }
  }

  /**
   * Straightens curved text lines on [rgb] (CV_8UC3) and writes the result to [out].
   * [strength] is in `0f..1f`. Returns `true` if geometric dewarping was actually applied,
   * or `false` if the page was already flat / insufficient text lines were found (in which
   * case [rgb] is copied cleanly to [out] without interpolation blur).
   */
  fun dewarpCurves(rgb: Mat, out: Mat, strength: Float): Boolean {
    val s = strength.coerceIn(0f, 1f).toDouble()
    if (s <= 0.01 || rgb.empty() || rgb.cols() < 96 || rgb.rows() < 96) {
      rgb.copyTo(out)
      return false
    }

    val field = estimateDewarpField(rgb)
    if (field == null || field.maxBowNorm < 0.0038) {
      rgb.copyTo(out)
      return false
    }

    applyDewarpRemap(rgb, out, field, s)
    return true
  }

  /**
   * Multi-scale CIE LAB CV_32F crease, wrinkle, and fold-shadow flattening.
   * Removes both broad lighting gradients and sharp narrow fold/crease shadows
   * without altering ink color or blowing out paper highlights.
   */
  fun flattenCreasesLab(
    rgb: Mat,
    out: Mat,
    strength: Float,
    targetPaperL: Double = 248.0,
    maxBlend: Double = 0.96,
  ) {
    val s = strength.coerceIn(0f, 1f).toDouble()
    if (s <= 0.005 || rgb.empty()) {
      rgb.copyTo(out)
      return
    }

    val lab = Mat()
    val channels = ArrayList<Mat>(3)
    val l32 = Mat()
    val bgCoarse = Mat()
    val bgFine = Mat()
    val bgCombined = Mat()
    val norm32 = Mat()
    val blend32 = Mat()
    val lOut = Mat()

    try {
      Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
      Core.split(lab, channels)
      val lChan = channels[0]
      val w = lChan.cols()
      val h = lChan.rows()

      // Build coarse illumination envelope (broad desk shadow + spine gradient)
      estimateBackgroundEnvelope(lChan, bgCoarse, maxWorkDim = 340, dilateDiv = 16, medDiv = 16, gaussDiv = 9)
      // Build fine crease envelope (narrow paper wrinkles, fold ridges & sharp shadows)
      estimateBackgroundEnvelope(lChan, bgFine, maxWorkDim = 640, dilateDiv = 38, medDiv = 34, gaussDiv = 26)

      // Combine coarse + fine: fine catches sharp fold troughs while coarse prevents halos around thick graphics
      Core.addWeighted(bgFine, 0.58, bgCoarse, 0.42, 0.0, bgCombined)

      lChan.convertTo(l32, CvType.CV_32FC1)
      // Clamp denominator floor so dark borders/backgrounds never explode noise
      Core.max(bgCombined, Scalar(48.0), bgCombined)

      // True 32-bit float division eliminates 8-bit quantization banding on wrinkled paper
      Core.divide(l32, bgCombined, norm32, targetPaperL)
      Core.min(norm32, Scalar(255.0), norm32)
      Core.max(norm32, Scalar(0.0), norm32)

      val alpha = (s * maxBlend).coerceIn(0.0, maxBlend)
      Core.addWeighted(norm32, alpha, l32, 1.0 - alpha, 0.0, blend32)
      blend32.convertTo(lOut, CvType.CV_8UC1)

      channels[0].release()
      channels[0] = lOut
      Core.merge(channels, lab)
      Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2RGB)
    } finally {
      lab.release()
      channels.forEach { if (it !== lOut) it.release() }
      lOut.release()
      l32.release()
      bgCoarse.release()
      bgFine.release()
      bgCombined.release()
      norm32.release()
      blend32.release()
    }
  }

  private fun estimateBackgroundEnvelope(
    lChan: Mat,
    outFull32: Mat,
    maxWorkDim: Int,
    dilateDiv: Int,
    medDiv: Int,
    gaussDiv: Int,
  ) {
    val w = lChan.cols()
    val h = lChan.rows()
    val maxDim = max(w, h)
    val scale = if (maxDim > maxWorkDim) maxWorkDim.toDouble() / maxDim.toDouble() else 1.0
    val sw = max(32, (w * scale).roundToInt())
    val sh = max(32, (h * scale).roundToInt())
    val minSide = min(sw, sh)

    val small = Mat()
    val dilated = Mat()
    val med = Mat()
    val gauss = Mat()
    val full8 = Mat()
    var kernel: Mat? = null

    try {
      Imgproc.resize(lChan, small, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)

      val dK = oddKernel((minSide / dilateDiv).coerceIn(7, 21))
      kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(dK.toDouble(), dK.toDouble()))
      Imgproc.dilate(small, dilated, kernel)

      val mK = oddKernel((minSide / medDiv).coerceIn(5, 21))
      Imgproc.medianBlur(dilated, med, mK)

      val gK = oddKernel((minSide / gaussDiv).coerceIn(11, 41))
      Imgproc.GaussianBlur(med, gauss, Size(gK.toDouble(), gK.toDouble()), 0.0)

      Imgproc.resize(gauss, full8, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
      full8.convertTo(outFull32, CvType.CV_32FC1)
    } finally {
      small.release()
      dilated.release()
      med.release()
      gauss.release()
      full8.release()
      kernel?.release()
    }
  }

  private fun estimateDewarpField(rgb: Mat): DewarpField? {
    val w = rgb.cols()
    val h = rgb.rows()
    val maxDim = max(w, h)
    val scale = if (maxDim > 640) 640.0 / maxDim.toDouble() else 1.0
    val sw = max(96, (w * scale).roundToInt())
    val sh = max(96, (h * scale).roundToInt())

    val smallRgb = Mat()
    val gray = Mat()
    val bgBlur = Mat()
    val diff = Mat()
    val binary = Mat()
    val strips = Mat()
    val hierarchy = Mat()
    val contours = ArrayList<MatOfPoint>()
    var hKernel: Mat? = null
    var vOpenKernel: Mat? = null

    try {
      Imgproc.resize(rgb, smallRgb, Size(sw.toDouble(), sh.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
      Imgproc.cvtColor(smallRgb, gray, Imgproc.COLOR_RGB2GRAY)

      // High-pass text extraction (immune to shadows and broad creases)
      val bgK = oddKernel((min(sw, sh) / 14).coerceIn(15, 35))
      Imgproc.GaussianBlur(gray, bgBlur, Size(bgK.toDouble(), bgK.toDouble()), 0.0)
      Core.subtract(bgBlur, gray, diff)
      Imgproc.threshold(diff, binary, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)

      // Guard against blank/inverted masks
      val whiteRatio = Core.countNonZero(binary).toDouble() / (sw * sh).coerceAtLeast(1)
      if (whiteRatio < 0.008 || whiteRatio > 0.45) return null

      // Remove thin vertical fold shadows/rules that could connect separate text rows
      vOpenKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 1.0))
      Imgproc.morphologyEx(binary, strips, Imgproc.MORPH_OPEN, vOpenKernel)

      // Merge words horizontally into continuous curved text-line strips
      val horizW = oddKernel((sw * 0.062).roundToInt().coerceIn(19, 45))
      hKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(horizW.toDouble(), 3.0))
      Imgproc.morphologyEx(strips, strips, Imgproc.MORPH_CLOSE, hKernel)

      Imgproc.findContours(strips, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

      val fits = ArrayList<LineCurveFit>()
      val minLineW = (sw * 0.28).roundToInt()
      val minLineH = max(3, (sh * 0.008).roundToInt())
      val maxLineH = max(12, (sh * 0.11).roundToInt())
      val halfW = sw * 0.5
      val halfH = sh * 0.5

      for (contour in contours) {
        val rect: Rect = Imgproc.boundingRect(contour)
        if (rect.width < minLineW || rect.height < minLineH || rect.height > maxLineH) continue
        val aspect = rect.width.toDouble() / rect.height.coerceAtLeast(1)
        if (aspect < 3.8) continue

        // Extract median Y per column slice inside this line strip's bounding box
        val sliceCount = 14
        val sliceW = rect.width.toDouble() / sliceCount
        val us = ArrayList<Double>(sliceCount)
        val ys = ArrayList<Double>(sliceCount)
        val roi = strips.submat(rect)
        try {
          for (sIdx in 0 until sliceCount) {
            val x0 = (sIdx * sliceW).roundToInt().coerceIn(0, rect.width - 1)
            val x1 = ((sIdx + 1) * sliceW).roundToInt().coerceIn(x0 + 1, rect.width)
            val slice = roi.submat(0, rect.height, x0, x1)
            val pts = ArrayList<Int>()
            val colData = ByteArray(slice.rows() * slice.cols())
            slice.get(0, 0, colData)
            val cols = slice.cols()
            for (r in 0 until slice.rows()) {
              var hasInk = false
              val rowOffset = r * cols
              for (c in 0 until cols) {
                if ((colData[rowOffset + c].toInt() and 0xFF) > 0) {
                  hasInk = true
                  break
                }
              }
              if (hasInk) pts.add(r)
            }
            slice.release()
            if (pts.isNotEmpty()) {
              val medRow = pts[pts.size / 2]
              val cx = rect.x + (x0 + x1) * 0.5
              val cy = rect.y + medRow.toDouble()
              us.add((cx - halfW) / halfW)
              ys.add(cy / sh.toDouble())
            }
          }
        } finally {
          roi.release()
        }

        if (us.size < 6) continue
        val fit = fitQuadraticLine(us, ys, halfH / sh.toDouble()) ?: continue
        // Reject jagged/noisy contours that don't resemble smooth curved text
        if (fit.rmsErrorNorm > 0.015) continue
        // Reject absurd curvatures (likely decorative borders/photos)
        if (abs(fit.a) > 0.11 || abs(fit.b) > 0.11) continue
        val yCenterNorm = ((rect.y + rect.height * 0.5) - halfH) / halfH
        fits.add(
          fit.copy(
            yCenterNorm = yCenterNorm.coerceIn(-1.0, 1.0),
            spanNorm = rect.width.toDouble() / sw.toDouble(),
          )
        )
      }

      return solveDewarpField(fits)
    } finally {
      smallRgb.release()
      gray.release()
      bgBlur.release()
      diff.release()
      binary.release()
      strips.release()
      hierarchy.release()
      contours.forEach { it.release() }
      hKernel?.release()
      vOpenKernel?.release()
    }
  }

  /**
   * Pure Kotlin quadratic regression `y(u) = a*u^2 + b*u + c` via 3x3 normal equations.
   * Exposed as `internal` for JVM unit testing.
   */
  internal fun fitQuadraticLine(
    us: List<Double>,
    ys: List<Double>,
    @Suppress("UNUSED_PARAMETER") scaleHint: Double = 1.0,
  ): LineCurveFit? {
    val n = us.size
    if (n < 5 || n != ys.size) return null

    var s0 = 0.0
    var s1 = 0.0
    var s2 = 0.0
    var s3 = 0.0
    var s4 = 0.0
    var sy = 0.0
    var suy = 0.0
    var su2y = 0.0

    for (i in 0 until n) {
      val u = us[i]
      val u2 = u * u
      val y = ys[i]
      s0 += 1.0
      s1 += u
      s2 += u2
      s3 += u2 * u
      s4 += u2 * u2
      sy += y
      suy += u * y
      su2y += u2 * y
    }

    // Matrix A * [a, b, c]^T = [su2y, suy, sy]^T
    val mat = arrayOf(
      doubleArrayOf(s4, s3, s2, su2y),
      doubleArrayOf(s3, s2, s1, suy),
      doubleArrayOf(s2, s1, s0, sy),
    )
    val sol = solve3x3(mat) ?: return null
    val a = sol[0]
    val b = sol[1]
    val c = sol[2]
    if (!a.isFinite() || !b.isFinite() || !c.isFinite()) return null

    var errSq = 0.0
    for (i in 0 until n) {
      val u = us[i]
      val pred = a * u * u + b * u + c
      val d = ys[i] - pred
      errSq += d * d
    }
    val rms = sqrt(errSq / n)
    return LineCurveFit(
      yCenterNorm = 0.0,
      a = a,
      b = b,
      c = c,
      rmsErrorNorm = rms,
      spanNorm = (us.max() - us.min()) * 0.5,
    )
  }

  /**
   * Robustly aggregates individual text-line fits into a global smooth [DewarpField].
   * Uses median/MAD outlier filtering and switches from constant-bow to linear-in-y cone curl
   * when enough lines span the page vertically. Exposed as `internal` for JVM unit testing.
   */
  internal fun solveDewarpField(fits: List<LineCurveFit>): DewarpField? {
    if (fits.size < 3) return null

    val medA = median(fits.map { it.a })
    val medB = median(fits.map { it.b })
    val madA = max(0.008, median(fits.map { abs(it.a - medA) }) * 2.5)
    val madB = max(0.012, median(fits.map { abs(it.b - medB) }) * 2.5)

    val inliers = fits.filter { abs(it.a - medA) <= madA && abs(it.b - medB) <= madB }
    if (inliers.size < 3) return null

    val yMin = inliers.minOf { it.yCenterNorm }
    val yMax = inliers.maxOf { it.yCenterNorm }
    val ySpan = yMax - yMin

    val (a0, a1) = if (inliers.size >= 5 && ySpan >= 0.55) {
      fitLinear1D(inliers.map { it.yCenterNorm }, inliers.map { it.a })
        ?: (median(inliers.map { it.a }) to 0.0)
    } else {
      median(inliers.map { it.a }) to 0.0
    }

    val (b0, b1) = if (inliers.size >= 5 && ySpan >= 0.55) {
      fitLinear1D(inliers.map { it.yCenterNorm }, inliers.map { it.b })
        ?: (median(inliers.map { it.b }) to 0.0)
    } else {
      median(inliers.map { it.b }) to 0.0
    }

    // Clamp total displacement coefficients conservatively so pages never fold or over-stretch
    val ca0 = a0.coerceIn(-0.075, 0.075)
    val ca1 = a1.coerceIn(-0.045, 0.045)
    val cb0 = b0.coerceIn(-0.055, 0.055)
    val cb1 = b1.coerceIn(-0.035, 0.035)

    // Evaluate maximum bow at page edges (u = ±1, v = ±1)
    var maxBow = 0.0
    for (u in doubleArrayOf(-1.0, 1.0)) {
      for (v in doubleArrayOf(-1.0, 0.0, 1.0)) {
        val d = abs((ca0 + ca1 * v) * u * u + (cb0 + cb1 * v) * u)
        if (d > maxBow) maxBow = d
      }
    }

    return DewarpField(
      a0 = ca0,
      a1 = ca1,
      b0 = cb0,
      b1 = cb1,
      lineCount = inliers.size,
      maxBowNorm = maxBow,
    )
  }

  private fun applyDewarpRemap(rgb: Mat, out: Mat, field: DewarpField, strength: Double) {
    val w = rgb.cols()
    val h = rgb.rows()
    // Build displacement grid at compact resolution then upsample smoothly (fast & artifact-free)
    val gridW = min(w, 64)
    val gridH = min(h, 64)
    val smallMapX = Mat(gridH, gridW, CvType.CV_32FC1)
    val smallMapY = Mat(gridH, gridW, CvType.CV_32FC1)
    val mapX = Mat()
    val mapY = Mat()

    try {
      val xBuf = FloatArray(gridW * gridH)
      val yBuf = FloatArray(gridW * gridH)
      val maxDispPx = h * 0.08

      for (gy in 0 until gridH) {
        val yNorm01 = gy.toDouble() / (gridH - 1).coerceAtLeast(1)
        val v = yNorm01 * 2.0 - 1.0
        val baseY = yNorm01 * (h - 1)
        val rowOff = gy * gridW
        for (gx in 0 until gridW) {
          val xNorm01 = gx.toDouble() / (gridW - 1).coerceAtLeast(1)
          val u = xNorm01 * 2.0 - 1.0
          val baseX = xNorm01 * (w - 1)
          val disp = (field.deltaYNorm(u, v) * h * strength).coerceIn(-maxDispPx, maxDispPx)
          xBuf[rowOff + gx] = baseX.toFloat()
          yBuf[rowOff + gx] = (baseY + disp).toFloat()
        }
      }
      smallMapX.put(0, 0, xBuf)
      smallMapY.put(0, 0, yBuf)

      Imgproc.resize(smallMapX, mapX, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
      Imgproc.resize(smallMapY, mapY, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)

      Imgproc.remap(rgb, out, mapX, mapY, Imgproc.INTER_CUBIC, Core.BORDER_REPLICATE)
    } finally {
      smallMapX.release()
      smallMapY.release()
      mapX.release()
      mapY.release()
    }
  }

  private fun fitLinear1D(xs: List<Double>, ys: List<Double>): Pair<Double, Double>? {
    val n = xs.size
    if (n < 2 || n != ys.size) return null
    val mx = xs.average()
    val my = ys.average()
    var num = 0.0
    var den = 0.0
    for (i in 0 until n) {
      val dx = xs[i] - mx
      num += dx * (ys[i] - my)
      den += dx * dx
    }
    if (den < 1e-6) return null
    val slope = num / den
    val intercept = my - slope * mx
    return intercept to slope
  }

  private fun solve3x3(m: Array<DoubleArray>): DoubleArray? {
    // Gaussian elimination with partial pivoting
    val a = Array(3) { r -> m[r].clone() }
    for (col in 0 until 3) {
      var pivot = col
      for (row in col + 1 until 3) {
        if (abs(a[row][col]) > abs(a[pivot][col])) pivot = row
      }
      if (abs(a[pivot][col]) < 1e-10) return null
      if (pivot != col) {
        val tmp = a[col]
        a[col] = a[pivot]
        a[pivot] = tmp
      }
      val div = a[col][col]
      for (k in col until 4) a[col][k] /= div
      for (row in 0 until 3) {
        if (row == col) continue
        val factor = a[row][col]
        for (k in col until 4) a[row][k] -= factor * a[col][k]
      }
    }
    return doubleArrayOf(a[0][3], a[1][3], a[2][3])
  }

  private fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) * 0.5
  }

  private fun oddKernel(v: Int): Int {
    val c = v.coerceAtLeast(3)
    return if (c % 2 == 0) c + 1 else c
  }
}
