package com.example.engine.image

import android.graphics.Bitmap
import android.graphics.Color
import com.example.core.model.EnhanceProfile
import com.example.core.model.FilterType
import com.example.core.model.QualityMetrics
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Offline Image Enhancement Engine with all 6 PRD filters, separate Document/ID/Photo profiles,
 * and Quality Guard degradation warnings (PRD Section 7).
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
  ): EnhancementResult {
    // Protect ID Card portraits/stamps/security elements: soften B&W warning if selected
    val w = source.width
    val h = source.height
    val srcPixels = IntArray(w * h)
    source.getPixels(srcPixels, 0, w, 0, 0, w, h)

    val outPixels = when (filter) {
      FilterType.NATURAL -> applyNatural(srcPixels, profile)
      FilterType.MAGIC_COLOR -> applyMagicColor(srcPixels, w, h, profile)
      FilterType.SHARP_TEXT -> applySharpText(srcPixels, w, h, profile)
      FilterType.BLACK_WHITE -> applyAdaptiveThreshold(srcPixels, w, h)
      FilterType.GRAYSCALE -> applyGrayscale(srcPixels)
      FilterType.INK_SAVER -> applyInkSaver(srcPixels, w, h)
    }

    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(outPixels, 0, w, 0, 0, w, h)

    val guard = evaluateOutputQuality(srcPixels, outPixels, filter, profile)
    return EnhancementResult(out, guard)
  }

  private fun applyNatural(src: IntArray, profile: EnhanceProfile): IntArray {
    val out = IntArray(src.size)
    // Gentle percentile contrast stretch (no aggressive sharpening or clipping)
    val hist = IntArray(256)
    for (p in src) {
      val lum = luma(p)
      hist[lum]++
    }
    val lowCut = (src.size * if (profile == EnhanceProfile.ID_CARD) 0.004 else 0.01).toInt()
    val highCut = (src.size * 0.992).toInt()
    var acc = 0
    var minL = 0
    var maxL = 255
    for (i in 0..255) {
      acc += hist[i]
      if (acc >= lowCut) { minL = i; break }
    }
    acc = 0
    for (i in 0..255) {
      acc += hist[i]
      if (acc >= highCut) { maxL = i; break }
    }
    val span = (maxL - minL).coerceAtLeast(100)
    val strength = if (profile == EnhanceProfile.ID_CARD) 0.45f else 0.65f
    for (i in src.indices) {
      val p = src[i]
      val a = p ushr 24
      val r = (p shr 16) and 0xFF
      val g = (p shr 8) and 0xFF
      val b = p and 0xFF
      val nr = blendChannel(r, (((r - minL) * 255f) / span).coerceIn(0f, 255f), strength)
      val ng = blendChannel(g, (((g - minL) * 255f) / span).coerceIn(0f, 255f), strength)
      val nb = blendChannel(b, (((b - minL) * 255f) / span).coerceIn(0f, 255f), strength)
      out[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
    }
    return out
  }

  /** Illumination-normalized color enhancement using fast integral-image background estimation. */
  private fun applyMagicColor(src: IntArray, w: Int, h: Int, profile: EnhanceProfile): IntArray {
    val bgRadius = (max(w, h) / 14).coerceIn(10, 48)
    val lumaArr = IntArray(src.size) { luma(src[it]) }
    val bg = boxBlurGray(lumaArr, w, h, bgRadius)
    val out = IntArray(src.size)
    val strength = when (profile) {
      EnhanceProfile.ID_CARD -> 0.50f
      EnhanceProfile.PHOTO -> 0.40f
      EnhanceProfile.DOCUMENT -> 0.88f
    }
    val targetBg = 242f
    for (i in src.indices) {
      val p = src[i]
      val a = p ushr 24
      val r = (p shr 16) and 0xFF
      val g = (p shr 8) and 0xFF
      val b = p and 0xFF
      val localBg = bg[i].coerceAtLeast(45)
      val gain = (targetBg / localBg).coerceIn(0.85f, 1.85f)
      val appliedGain = 1f + (gain - 1f) * strength
      val sr = (r * appliedGain).coerceIn(0f, 255f)
      val sg = (g * appliedGain).coerceIn(0f, 255f)
      val sb = (b * appliedGain).coerceIn(0f, 255f)
      // Mild S-curve for crisp text legibility on documents
      val nr = if (profile == EnhanceProfile.DOCUMENT) gentleSCurve(sr).roundToInt() else sr.roundToInt()
      val ng = if (profile == EnhanceProfile.DOCUMENT) gentleSCurve(sg).roundToInt() else sg.roundToInt()
      val nb = if (profile == EnhanceProfile.DOCUMENT) gentleSCurve(sb).roundToInt() else sb.roundToInt()
      out[i] = (a shl 24) or (nr.coerceIn(0, 255) shl 16) or (ng.coerceIn(0, 255) shl 8) or nb.coerceIn(0, 255)
    }
    return out
  }

  /** Restrained luminance unsharp mask with overshoot clamp to avoid edge halos/ringing. */
  private fun applySharpText(src: IntArray, w: Int, h: Int, profile: EnhanceProfile): IntArray {
    val lumaArr = IntArray(src.size) { luma(src[it]) }
    val blurred = boxBlurGray(lumaArr, w, h, 2)
    val amount = if (profile == EnhanceProfile.ID_CARD) 0.55f else 1.05f
    val out = IntArray(src.size)
    for (i in src.indices) {
      val p = src[i]
      val a = p ushr 24
      val r = (p shr 16) and 0xFF
      val g = (p shr 8) and 0xFF
      val b = p and 0xFF
      val diff = (lumaArr[i] - blurred[i]).coerceIn(-36, 36)
      val delta = (diff * amount).roundToInt()
      val nr = (r + delta).coerceIn(0, 255)
      val ng = (g + delta).coerceIn(0, 255)
      val nb = (b + delta).coerceIn(0, 255)
      out[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
    }
    return out
  }

  /** Local adaptive threshold (Sauvola-inspired fast integral box mean) for clean B&W document text. */
  private fun applyAdaptiveThreshold(src: IntArray, w: Int, h: Int): IntArray {
    val radius = (max(w, h) / 28).coerceIn(7, 24)
    val lumaArr = IntArray(src.size) { luma(src[it]) }
    val localMean = boxBlurGray(lumaArr, w, h, radius)
    val out = IntArray(src.size)
    val bias = 10
    for (i in src.indices) {
      val a = src[i] ushr 24
      val v = if (lumaArr[i] < localMean[i] - bias) 18 else 255
      out[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
    }
    return out
  }

  private fun applyGrayscale(src: IntArray): IntArray {
    val out = IntArray(src.size)
    for (i in src.indices) {
      val p = src[i]
      val a = p ushr 24
      val lum = luma(p)
      out[i] = (a shl 24) or (lum shl 16) or (lum shl 8) or lum
    }
    return out
  }

  /** Reduces toner/ink usage by brightening paper background while preserving fine lines and text. */
  private fun applyInkSaver(src: IntArray, w: Int, h: Int): IntArray {
    val base = applyMagicColor(src, w, h, EnhanceProfile.DOCUMENT)
    val out = IntArray(base.size)
    for (i in base.indices) {
      val p = base[i]
      val a = p ushr 24
      val r = (p shr 16) and 0xFF
      val g = (p shr 8) and 0xFF
      val b = p and 0xFF
      val lum = (r * 77 + g * 150 + b * 29) shr 8
      val lift = when {
        lum > 185 -> 1.0f // Lift near-white paper cleanly to pure white
        lum > 95 -> 0.42f // Lighten heavy shaded fills
        else -> 0.14f     // Keep dark ink/thin stamps clearly legible
      }
      val nr = (r + ((255 - r) * lift)).roundToInt().coerceIn(0, 255)
      val ng = (g + ((255 - g) * lift)).roundToInt().coerceIn(0, 255)
      val nb = (b + ((255 - b) * lift)).roundToInt().coerceIn(0, 255)
      out[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
    }
    return out
  }

  private fun evaluateOutputQuality(
    src: IntArray,
    out: IntArray,
    filter: FilterType,
    profile: EnhanceProfile,
  ): QualityMetrics {
    var clipped = 0
    var colorDiffSum = 0.0
    val step = max(1, out.size / 4000)
    var samples = 0
    for (i in out.indices step step) {
      val op = out[i]
      val ol = luma(op)
      if (ol <= 2 || ol >= 253) clipped++
      val sp = src[i]
      val dr = ((sp shr 16) and 0xFF) - ((op shr 16) and 0xFF)
      val dg = ((sp shr 8) and 0xFF) - ((op shr 8) and 0xFF)
      val db = (sp and 0xFF) - (op and 0xFF)
      colorDiffSum += sqrt((dr * dr + dg * dg + db * db).toDouble())
      samples++
    }
    val clipFrac = clipped.toFloat() / samples.coerceAtLeast(1)
    val avgDelta = colorDiffSum / samples.coerceAtLeast(1)
    val colorShiftWarning = profile == EnhanceProfile.ID_CARD &&
      (filter == FilterType.BLACK_WHITE || avgDelta > 58.0)
    val warning = when {
      profile == EnhanceProfile.ID_CARD && filter == FilterType.BLACK_WHITE ->
        "B&W is not recommended for color ID cards — may obscure portraits, stamps, or security marks."
      colorShiftWarning ->
        "Strong color shift detected on ID Card profile. Consider Natural or toggle Original."
      filter != FilterType.BLACK_WHITE && filter != FilterType.INK_SAVER && clipFrac > 0.72f ->
        "High clipping detected — check fine text and stamp visibility."
      else -> null
    }
    return QualityMetrics(
      blurScore = 0f,
      glareFraction = 0f,
      clippingFraction = clipFrac,
      colorShiftWarning = colorShiftWarning,
      isBlurry = false,
      hasGlare = false,
      warningMessage = warning,
    )
  }

  private fun boxBlurGray(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
    // O(W*H) integral image box filter for fast, artifact-free local background estimation
    val integral = LongArray((w + 1) * (h + 1))
    val stride = w + 1
    for (y in 0 until h) {
      var rowSum = 0L
      val srcRow = y * w
      val intRow = (y + 1) * stride
      val prevRow = y * stride
      for (x in 0 until w) {
        rowSum += src[srcRow + x]
        integral[intRow + x + 1] = integral[prevRow + x + 1] + rowSum
      }
    }
    val out = IntArray(src.size)
    for (y in 0 until h) {
      val y0 = (y - radius).coerceAtLeast(0)
      val y1 = (y + radius).coerceAtMost(h - 1)
      for (x in 0 until w) {
        val x0 = (x - radius).coerceAtLeast(0)
        val x1 = (x + radius).coerceAtMost(w - 1)
        val sum = integral[(y1 + 1) * stride + (x1 + 1)] -
          integral[y0 * stride + (x1 + 1)] -
          integral[(y1 + 1) * stride + x0] +
          integral[y0 * stride + x0]
        val area = ((x1 - x0 + 1) * (y1 - y0 + 1)).coerceAtLeast(1)
        out[y * w + x] = (sum / area).toInt()
      }
    }
    return out
  }

  private fun gentleSCurve(v: Float): Float {
    val n = v / 255f
    val adjusted = when {
      n < 0.2f -> n * 0.9f
      n > 0.8f -> 1f - (1f - n) * 0.72f
      else -> n
    }
    return (adjusted * 255f).coerceIn(0f, 255f)
  }

  private fun blendChannel(original: Int, stretched: Float, strength: Float): Int =
    (original * (1f - strength) + stretched * strength).roundToInt().coerceIn(0, 255)

  private fun luma(pixel: Int): Int {
    val r = (pixel shr 16) and 0xFF
    val g = (pixel shr 8) and 0xFF
    val b = pixel and 0xFF
    return (r * 77 + g * 150 + b * 29) shr 8
  }

  @Suppress("unused")
  fun isColorPreservingProfile(profile: EnhanceProfile): Boolean =
    profile == EnhanceProfile.ID_CARD || profile == EnhanceProfile.PHOTO

  @Suppress("unused")
  fun sampleAverageColor(bitmap: Bitmap): Int = Color.rgb(128, 128, 128)
}
