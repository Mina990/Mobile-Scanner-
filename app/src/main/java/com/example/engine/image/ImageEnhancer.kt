package com.example.engine.image

import android.graphics.Bitmap
import com.example.core.model.EnhanceProfile
import com.example.core.model.FilterType
import com.example.core.model.QualityMetrics
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * OpenCV 4.13.0 Image Enhancement Engine supporting all 7 modes (Natural, Magic color, B&W,
 * Grayscale, Sharp text, Ink saver, Original), Paper color brightness tuning, separate
 * Document/ID/Photo profiles, and Quality Guard degradation checks (PRD Section 7).
 */
object ImageEnhancer {

  data class EnhancementResult(
    val bitmap: Bitmap,
    val quality: QualityMetrics,
  )

  fun applyFilter(
    source: Bitmap,
    filter: FilterType,
    profile: EnhanceProfile,
    paperColor: Float = 0.55f, // 0f = darker/warmer natural, 1f = crisp bright white paper
  ): EnhancementResult {
    if (filter == FilterType.ORIGINAL) {
      val copy = source.copy(Bitmap.Config.ARGB_8888, false)
      return EnhancementResult(
        copy,
        QualityMetrics(0f, 0f, 0f, colorShiftWarning = false, isBlurry = false, hasGlare = false),
      )
    }

    val processed = try {
      applyWithOpenCv(source, filter, profile, paperColor.coerceIn(0f, 1f))
    } catch (_: Throwable) {
      source.copy(Bitmap.Config.ARGB_8888, false)
    }

    val guard = evaluateOutputQuality(source, processed, filter, profile)
    return EnhancementResult(processed, guard)
  }

  private fun applyWithOpenCv(
    source: Bitmap,
    filter: FilterType,
    profile: EnhanceProfile,
    paperColor: Float,
  ): Bitmap {
    val rgba = Mat()
    val rgb = Mat()
    val outRgb = Mat()
    val outRgba = Mat()

    try {
      Utils.bitmapToMat(source, rgba)
      Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)

      when (filter) {
        FilterType.NATURAL -> applyNatural(rgb, outRgb, profile, paperColor)
        FilterType.MAGIC_COLOR -> applyMagicColor(rgb, outRgb, profile, paperColor)
        FilterType.BLACK_WHITE -> applyAdaptiveBw(rgb, outRgb, paperColor)
        FilterType.GRAYSCALE -> applyGrayscale(rgb, outRgb, paperColor)
        FilterType.SHARP_TEXT -> applySharpText(rgb, outRgb, profile, paperColor)
        FilterType.INK_SAVER -> applyInkSaver(rgb, outRgb, paperColor)
        FilterType.ORIGINAL -> rgb.copyTo(outRgb)
      }

      Imgproc.cvtColor(outRgb, outRgba, Imgproc.COLOR_RGB2RGBA)
      val outBmp = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
      Utils.matToBitmap(outRgba, outBmp)
      return outBmp
    } finally {
      rgba.release(); rgb.release(); outRgb.release(); outRgba.release()
    }
  }

  /** Gentle contrast/brightness preservation without aggressive sharpening or color shift. */
  private fun applyNatural(rgb: Mat, out: Mat, profile: EnhanceProfile, paperColor: Float) {
    val alpha = if (profile == EnhanceProfile.ID_CARD) 1.04 + paperColor * 0.14 else 1.08 + paperColor * 0.24
    val beta = (paperColor - 0.5) * (if (profile == EnhanceProfile.ID_CARD) 22.0 else 44.0)
    rgb.convertTo(out, -1, alpha, beta)
  }

  /** Illumination-normalized color enhancement using OpenCV GaussianBlur background division. */
  private fun applyMagicColor(rgb: Mat, out: Mat, profile: EnhanceProfile, paperColor: Float) {
    val bgSize = oddKernel((max(rgb.cols(), rgb.rows()) / 12).coerceIn(25, 101))
    val channels = ArrayList<Mat>(3)
    val divided = ArrayList<Mat>(3)
    Core.split(rgb, channels)
    try {
      val targetPaper = if (profile == EnhanceProfile.ID_CARD) 232.0 + paperColor * 18.0 else 235.0 + paperColor * 20.0
      val blendStrength = when (profile) {
        EnhanceProfile.ID_CARD -> 0.45 + paperColor * 0.18
        EnhanceProfile.PHOTO -> 0.32 + paperColor * 0.18
        EnhanceProfile.DOCUMENT -> 0.68 + paperColor * 0.30
      }

      val bg = Mat()
      val div = Mat()
      for (ch in channels) {
        Imgproc.GaussianBlur(ch, bg, Size(bgSize.toDouble(), bgSize.toDouble()), 0.0)
        // Avoid divide-by-zero on dark ink
        Core.max(bg, Scalar(42.0), bg)
        Core.divide(ch, bg, div, targetPaper)
        val blended = Mat()
        Core.addWeighted(div, blendStrength, ch, 1.0 - blendStrength, 0.0, blended)
        divided.add(blended)
      }
      bg.release()
      div.release()

      Core.merge(divided, out)
      // Mild CLAHE-like contrast polish on document text
      if (profile == EnhanceProfile.DOCUMENT) {
        val alpha = 1.06 + paperColor * 0.16
        val beta = -8.0 + (paperColor - 0.5) * 20.0
        out.convertTo(out, -1, alpha, beta)
      }
    } finally {
      channels.forEach { it.release() }
      divided.forEach { it.release() }
    }
  }

  /** OpenCV Adaptive Gaussian Threshold for crisp B&W text on unevenly lit pages. */
  private fun applyAdaptiveBw(rgb: Mat, out: Mat, paperColor: Float) {
    val gray = Mat()
    val bw = Mat()
    try {
      Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
      val blockSize = oddKernel((max(rgb.cols(), rgb.rows()) / 38).coerceIn(15, 45))
      // Higher paperColor = stronger cleanup of faint paper shadows (lower C constant)
      val cVal = (16.0 - paperColor * 10.0).coerceIn(4.0, 18.0)
      Imgproc.adaptiveThreshold(
        gray, bw, 255.0,
        Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
        Imgproc.THRESH_BINARY,
        blockSize, cVal,
      )
      Imgproc.cvtColor(bw, out, Imgproc.COLOR_GRAY2RGB)
    } finally {
      gray.release(); bw.release()
    }
  }

  /** Grayscale luminance preservation with paper brightness control. */
  private fun applyGrayscale(rgb: Mat, out: Mat, paperColor: Float) {
    val gray = Mat()
    val claheOut = Mat()
    try {
      Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
      val clahe = Imgproc.createCLAHE(1.6, Size(8.0, 8.0))
      clahe.apply(gray, claheOut)
      val alpha = 1.0 + paperColor * 0.25
      val beta = (paperColor - 0.45) * 38.0
      claheOut.convertTo(claheOut, -1, alpha, beta)
      Imgproc.cvtColor(claheOut, out, Imgproc.COLOR_GRAY2RGB)
    } finally {
      gray.release(); claheOut.release()
    }
  }

  /** Restrained unsharp mask over illumination-normalized image to boost text legibility without halos. */
  private fun applySharpText(rgb: Mat, out: Mat, profile: EnhanceProfile, paperColor: Float) {
    val base = Mat()
    val blur = Mat()
    try {
      applyMagicColor(rgb, base, profile, paperColor)
      Imgproc.GaussianBlur(base, blur, Size(0.0, 0.0), 1.6)
      val amount = if (profile == EnhanceProfile.ID_CARD) 1.35 else 1.65
      Core.addWeighted(base, amount, blur, -(amount - 1.0), 0.0, out)
    } finally {
      base.release(); blur.release()
    }
  }

  /** Ink Saver: lifts paper background cleanly to pure white while retaining readable dark text/stamps. */
  private fun applyInkSaver(rgb: Mat, out: Mat, paperColor: Float) {
    val norm = Mat()
    try {
      applyMagicColor(rgb, norm, EnhanceProfile.DOCUMENT, paperColor = (0.72f + paperColor * 0.28f).coerceAtMost(1f))
      val lift = Mat(norm.size(), CvType.CV_8UC3, Scalar(255.0, 255.0, 255.0))
      val weight = 0.28 + paperColor * 0.20
      Core.addWeighted(norm, 1.0 - weight * 0.35, lift, weight * 0.35, 0.0, out)
      // Gently push near-white paper pixels to pure 255
      val thresh = (205.0 - paperColor * 26.0).coerceIn(170.0, 225.0)
      val gray = Mat()
      val whiteMask = Mat()
      Imgproc.cvtColor(out, gray, Imgproc.COLOR_RGB2GRAY)
      Imgproc.threshold(gray, whiteMask, thresh, 255.0, Imgproc.THRESH_BINARY)
      out.setTo(Scalar(255.0, 255.0, 255.0), whiteMask)
      gray.release(); whiteMask.release(); lift.release()
    } finally {
      norm.release()
    }
  }

  private fun evaluateOutputQuality(
    source: Bitmap,
    outBmp: Bitmap,
    filter: FilterType,
    profile: EnhanceProfile,
  ): QualityMetrics {
    val w = min(source.width, 120)
    val h = min(source.height, 120)
    val sSmall = Bitmap.createScaledBitmap(source, w, h, false)
    val oSmall = Bitmap.createScaledBitmap(outBmp, w, h, false)
    return try {
      val sPx = IntArray(w * h)
      val oPx = IntArray(w * h)
      sSmall.getPixels(sPx, 0, w, 0, 0, w, h)
      oSmall.getPixels(oPx, 0, w, 0, 0, w, h)
      var clipped = 0
      var diffSum = 0.0
      for (i in sPx.indices) {
        val sp = sPx[i]; val op = oPx[i]
        val ol = (((op shr 16) and 0xFF) * 77 + ((op shr 8) and 0xFF) * 150 + (op and 0xFF) * 29) shr 8
        if (ol <= 2 || ol >= 253) clipped++
        val dr = ((sp shr 16) and 0xFF) - ((op shr 16) and 0xFF)
        val dg = ((sp shr 8) and 0xFF) - ((op shr 8) and 0xFF)
        val db = (sp and 0xFF) - (op and 0xFF)
        diffSum += sqrt((dr * dr + dg * dg + db * db).toDouble())
      }
      val clipFrac = clipped.toFloat() / sPx.size.coerceAtLeast(1)
      val avgDelta = diffSum / sPx.size.coerceAtLeast(1)
      val colorShift = profile == EnhanceProfile.ID_CARD && (filter == FilterType.BLACK_WHITE || avgDelta > 62.0)
      val warn = when {
        profile == EnhanceProfile.ID_CARD && filter == FilterType.BLACK_WHITE ->
          "B&W is not recommended for color ID cards — may obscure portraits or security marks."
        colorShift ->
          "Strong color shift detected on ID Card profile. Consider Natural or Original."
        else -> null
      }
      QualityMetrics(
        blurScore = 0f,
        glareFraction = 0f,
        clippingFraction = clipFrac,
        colorShiftWarning = colorShift,
        isBlurry = false,
        hasGlare = false,
        warningMessage = warn,
      )
    } finally {
      if (sSmall !== source) sSmall.recycle()
      if (oSmall !== outBmp) oSmall.recycle()
    }
  }

  private fun oddKernel(value: Int): Int {
    val v = value.coerceAtLeast(3)
    return if (v % 2 == 0) v + 1 else v
  }
}
