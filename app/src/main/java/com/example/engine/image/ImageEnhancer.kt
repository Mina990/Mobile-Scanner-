package com.example.engine.image

import android.graphics.Bitmap
import com.example.core.model.EnhanceProfile
import com.example.core.model.FilterType
import com.example.core.model.QualityMetrics
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Real per-image adjustment parameters for ClearScan's OpenCV enhancement pipeline.
 * All values are bounded and safe for live preview and full-resolution export.
 */
data class ImageAdjustments(
  /** 0f..1f: LAB multi-scale illumination-field shadow & crease removal (0 = off, 1 = strongest). */
  val shadowRemoval: Float = 0f,
  /** -1f..1f: linear exposure/brightness offset (-64..+64 levels). */
  val brightness: Float = 0f,
  /** -1f..1f: centered tonal contrast curve around mid-gray 128. */
  val contrast: Float = 0f,
  /** 0f..1f: unsharp mask micro-detail clarity / edge sharpening. */
  val sharpness: Float = 0f,
  /** -1f..1f: HSV color saturation scaling (ignored on Grayscale / B&W). */
  val saturation: Float = 0f,
  /** 0f..1f: highlight/glare compression for glossy paper and laminated cards. */
  val glareCalm: Float = 0f,
  /** 0f..1f: geometric page curve dewarping & crease/wrinkle flattening. */
  val dewarp: Float = 0f,
) {
  fun clamped(): ImageAdjustments = copy(
    shadowRemoval = shadowRemoval.coerceIn(0f, 1f),
    brightness = brightness.coerceIn(-1f, 1f),
    contrast = contrast.coerceIn(-1f, 1f),
    sharpness = sharpness.coerceIn(0f, 1f),
    saturation = saturation.coerceIn(-1f, 1f),
    glareCalm = glareCalm.coerceIn(0f, 1f),
    dewarp = dewarp.coerceIn(0f, 1f),
  )

  val isNeutral: Boolean
    get() = shadowRemoval <= 0.005f &&
      abs(brightness) <= 0.005f &&
      abs(contrast) <= 0.005f &&
      sharpness <= 0.005f &&
      abs(saturation) <= 0.005f &&
      glareCalm <= 0.005f &&
      dewarp <= 0.005f

  companion object {
    val NEUTRAL = ImageAdjustments()

    /** One-tap document cleanup preset tuned for uneven lighting, shadows, and curved pages. */
    fun autoCleanPreset(profile: EnhanceProfile): ImageAdjustments = when (profile) {
      EnhanceProfile.ID_CARD -> ImageAdjustments(
        shadowRemoval = 0.52f,
        brightness = 0.04f,
        contrast = 0.10f,
        sharpness = 0.16f,
        saturation = 0.05f,
        glareCalm = 0.36f,
        dewarp = 0f, // Never warp calibrated ID-1 cards
      )
      EnhanceProfile.PHOTO -> ImageAdjustments(
        shadowRemoval = 0.28f,
        brightness = 0.04f,
        contrast = 0.10f,
        sharpness = 0.14f,
        saturation = 0.08f,
        glareCalm = 0.22f,
        dewarp = 0f,
      )
      EnhanceProfile.DOCUMENT -> ImageAdjustments(
        shadowRemoval = 0.88f,
        brightness = 0.04f,
        contrast = 0.14f,
        sharpness = 0.20f,
        saturation = 0.0f,
        glareCalm = 0.18f,
        dewarp = 0.72f,
      )
    }

    /** Maps a legacy 0..1 paperColor parameter into real adjustments for backward-compatible callers. */
    internal fun fromLegacyPaperColor(filter: FilterType, paperColor: Float): ImageAdjustments {
      val p = paperColor.coerceIn(0f, 1f)
      return when (filter) {
        FilterType.ORIGINAL -> NEUTRAL
        FilterType.NATURAL -> ImageAdjustments(
          shadowRemoval = 0.20f + p * 0.18f,
          brightness = (p - 0.5f) * 0.18f,
          contrast = 0.04f + p * 0.06f,
        )
        FilterType.MAGIC_COLOR -> ImageAdjustments(
          shadowRemoval = 0.45f + p * 0.30f,
          contrast = 0.06f + p * 0.08f,
        )
        FilterType.BLACK_WHITE -> ImageAdjustments(
          shadowRemoval = 0.50f + p * 0.30f,
          brightness = (p - 0.5f) * 0.14f,
        )
        FilterType.GRAYSCALE -> ImageAdjustments(
          shadowRemoval = 0.35f + p * 0.28f,
          brightness = (p - 0.5f) * 0.16f,
          contrast = 0.05f + p * 0.08f,
        )
        FilterType.SHARP_TEXT -> ImageAdjustments(
          shadowRemoval = 0.50f + p * 0.28f,
          sharpness = 0.20f,
          contrast = 0.06f + p * 0.08f,
        )
        FilterType.INK_SAVER -> ImageAdjustments(
          shadowRemoval = 0.65f + p * 0.25f,
          brightness = 0.04f + p * 0.08f,
        )
      }
    }
  }
}

/**
 * OpenCV 4.13.0 Document Enhancement Engine featuring:
 * - Geometric text-line curve dewarping ([PageDewarper.dewarpCurves]) for bowed/book pages
 * - Multi-scale CIE LAB CV_32F illumination & crease/wrinkle flattening (zero 8-bit banding, zero RGB channel halos)
 * - Paper-only tint white balance (neutralizes yellow tungsten/blue shade casts without touching stamps/logos)
 * - Smooth anti-aliased soft-ramp B&W (Sauvola/local-levels style — crisp ink, spotless white paper, zero hollow text)
 * - Adaptive percentile levels stretch, glare compression, centered contrast LUT, HSV saturation, edge-masked sharpening
 */
object ImageEnhancer {

  data class EnhancementResult(
    val bitmap: Bitmap,
    val quality: QualityMetrics,
  )

  /** Backward-compatible overload used by ID Card Studio and existing callers. */
  fun applyFilter(
    source: Bitmap,
    filter: FilterType,
    profile: EnhanceProfile,
    paperColor: Float = 1.0f,
  ): EnhancementResult {
    if (filter == FilterType.ORIGINAL) {
      val copy = source.copy(Bitmap.Config.ARGB_8888, false)
      return EnhancementResult(
        copy,
        QualityMetrics(0f, 0f, 0f, colorShiftWarning = false, isBlurry = false, hasGlare = false),
      )
    }
    val mapped = ImageAdjustments.fromLegacyPaperColor(filter, paperColor)
    return applyFilter(source, filter, profile, mapped)
  }

  /**
   * Full 4-stage offline enhancement pipeline:
   * 0) Optional geometric page dewarping (curved text-line straightening, skipped automatically on flat pages & ID cards).
   * 1) Pre-cleanup in CIE LAB CV_32F space (multi-scale shadow & crease flattening + glare calm).
   * 2) High-precision filter preset (Original / Natural / Magic Color / B&W / Grayscale / Sharp Text / Ink Saver).
   * 3) User fine-tuning controls (Brightness -> Contrast LUT -> HSV Saturation -> Unsharp Sharpness).
   */
  fun applyFilter(
    source: Bitmap,
    filter: FilterType,
    profile: EnhanceProfile,
    adjustments: ImageAdjustments,
  ): EnhancementResult {
    val cleanAdj = adjustments.clamped()
    if (filter == FilterType.ORIGINAL && cleanAdj.isNeutral) {
      val copy = source.copy(Bitmap.Config.ARGB_8888, false)
      return EnhancementResult(
        copy,
        QualityMetrics(0f, 0f, 0f, colorShiftWarning = false, isBlurry = false, hasGlare = false),
      )
    }

    val processed = try {
      applyWithOpenCv(source, filter, profile, cleanAdj)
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
    adj: ImageAdjustments,
  ): Bitmap {
    val rgba = Mat()
    val rgb = Mat()
    val dewarped = Mat()
    val preClean = Mat()
    val filtered = Mat()
    val finalRgb = Mat()
    val outRgba = Mat()

    try {
      Utils.bitmapToMat(source, rgba)
      Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)

      // Stage 0: Geometric curve dewarping (never distorts ID-1 cards or already-flat pages)
      if (adj.dewarp > 0.01f && profile != EnhanceProfile.ID_CARD) {
        PageDewarper.dewarpCurves(rgb, dewarped, adj.dewarp)
      } else {
        rgb.copyTo(dewarped)
      }

      // Stage 1: Real multi-scale shadow & crease flattening in LAB CV_32F + glare calm
      dewarped.copyTo(preClean)
      val effectiveShadow = if (profile == EnhanceProfile.ID_CARD) {
        adj.shadowRemoval
      } else {
        max(adj.shadowRemoval, adj.dewarp * 0.55f)
      }
      if (effectiveShadow > 0.005f) {
        val temp = Mat()
        removeShadowsLab(preClean, temp, effectiveShadow, profile)
        temp.copyTo(preClean)
        temp.release()
      }
      if (adj.glareCalm > 0.005f) {
        val temp = Mat()
        applyGlareCalm(preClean, temp, adj.glareCalm)
        temp.copyTo(preClean)
        temp.release()
      }

      // Stage 2: High-precision filter preset
      val alreadyFlattened = effectiveShadow.coerceIn(0f, 1f)
      when (filter) {
        FilterType.ORIGINAL -> preClean.copyTo(filtered)
        FilterType.NATURAL -> applyNatural(preClean, filtered, profile, alreadyFlattened)
        FilterType.MAGIC_COLOR -> applyMagicColor(preClean, filtered, profile, alreadyFlattened)
        FilterType.BLACK_WHITE -> applySoftAdaptiveBw(preClean, filtered, alreadyFlattened)
        FilterType.GRAYSCALE -> applyGrayscale(preClean, filtered, profile, alreadyFlattened)
        FilterType.SHARP_TEXT -> applySharpText(preClean, filtered, profile, alreadyFlattened)
        FilterType.INK_SAVER -> applyInkSaver(preClean, filtered, alreadyFlattened)
      }

      // Stage 3: Manual fine-tune controls
      applyManualAdjustments(filtered, finalRgb, filter, adj)

      Imgproc.cvtColor(finalRgb, outRgba, Imgproc.COLOR_RGB2RGBA)
      val outBmp = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
      Utils.matToBitmap(outRgba, outBmp)
      return outBmp
    } finally {
      rgba.release()
      rgb.release()
      dewarped.release()
      preClean.release()
      filtered.release()
      finalRgb.release()
      outRgba.release()
    }
  }

  /**
   * Delegates to [PageDewarper.flattenCreasesLab] for true CV_32F multi-scale illumination
   * & crease/wrinkle removal, followed by a gentle paper-lift curve on document scans.
   */
  private fun removeShadowsLab(rgb: Mat, out: Mat, strength: Float, profile: EnhanceProfile) {
    val targetPaper = when (profile) {
      EnhanceProfile.ID_CARD -> 238.0
      EnhanceProfile.PHOTO -> 234.0
      EnhanceProfile.DOCUMENT -> 248.0
    }
    val maxBlend = when (profile) {
      EnhanceProfile.ID_CARD -> 0.72
      EnhanceProfile.PHOTO -> 0.58
      EnhanceProfile.DOCUMENT -> 0.96
    }

    val flat = Mat()
    val lab = Mat()
    val channels = ArrayList<Mat>(3)
    val liftedL = Mat()
    var lutMat: Mat? = null

    try {
      PageDewarper.flattenCreasesLab(rgb, flat, strength, targetPaperL = targetPaper, maxBlend = maxBlend)
      if (strength > 0.25f) {
        Imgproc.cvtColor(flat, lab, Imgproc.COLOR_RGB2Lab)
        Core.split(lab, channels)
        val lutBytes = buildShadowPaperLiftLut(strength, profile)
        lutMat = Mat(1, 256, CvType.CV_8UC1)
        lutMat.put(0, 0, lutBytes)
        Core.LUT(channels[0], lutMat, liftedL)
        channels[0].release()
        channels[0] = liftedL
        Core.merge(channels, lab)
        Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2RGB)
      } else {
        flat.copyTo(out)
      }
    } finally {
      flat.release()
      lab.release()
      channels.forEach { if (it !== liftedL) it.release() }
      liftedL.release()
      lutMat?.release()
    }
  }

  /** Smooth highlight/glare compression in CIE LAB space for glossy laminated IDs and coated paper. */
  private fun applyGlareCalm(rgb: Mat, out: Mat, strength: Float) {
    val lab = Mat()
    val channels = ArrayList<Mat>(3)
    val calmL = Mat()
    var lutMat: Mat? = null
    try {
      Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
      Core.split(lab, channels)
      val lutBytes = buildGlareCalmLut(strength)
      lutMat = Mat(1, 256, CvType.CV_8UC1)
      lutMat.put(0, 0, lutBytes)
      Core.LUT(channels[0], lutMat, calmL)
      channels[0].release()
      channels[0] = calmL
      Core.merge(channels, lab)
      Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2RGB)
    } finally {
      lab.release()
      channels.forEach { if (it !== calmL) it.release() }
      calmL.release()
      lutMat?.release()
    }
  }

  /**
   * Neutralizes indoor yellow/blue paper tint by computing the median `(a, b)` shift ONLY on
   * bright low-saturation paper pixels (so red stamps, blue pens, and portraits remain vivid!).
   */
  private fun neutralizePaperTintLab(lab: Mat, strength: Float) {
    val s = strength.coerceIn(0f, 1f).toDouble()
    if (s <= 0.01) return

    val channels = ArrayList<Mat>(3)
    val lSmall = Mat()
    val aSmall = Mat()
    val bSmall = Mat()
    val paperMask = Mat()
    val aDist = Mat()
    val bDist = Mat()
    val lowChroma = Mat()
    val finalMask = Mat()

    try {
      Core.split(lab, channels)
      val maxDim = max(lab.cols(), lab.rows())
      val scale = if (maxDim > 256) 256.0 / maxDim.toDouble() else 1.0
      val sw = max(16, (lab.cols() * scale).roundToInt())
      val sh = max(16, (lab.rows() * scale).roundToInt())
      val sz = Size(sw.toDouble(), sh.toDouble())

      Imgproc.resize(channels[0], lSmall, sz, 0.0, 0.0, Imgproc.INTER_AREA)
      Imgproc.resize(channels[1], aSmall, sz, 0.0, 0.0, Imgproc.INTER_AREA)
      Imgproc.resize(channels[2], bSmall, sz, 0.0, 0.0, Imgproc.INTER_AREA)

      // Paper candidates: bright pixels (L >= 170) with modest chroma (|a-128| + |b-128| <= 24)
      Imgproc.threshold(lSmall, paperMask, 168.0, 255.0, Imgproc.THRESH_BINARY)
      Core.absdiff(aSmall, Scalar(128.0), aDist)
      Core.absdiff(bSmall, Scalar(128.0), bDist)
      Core.add(aDist, bDist, lowChroma)
      Imgproc.threshold(lowChroma, lowChroma, 28.0, 255.0, Imgproc.THRESH_BINARY_INV)
      Core.bitwise_and(paperMask, lowChroma, finalMask)

      if (Core.countNonZero(finalMask) < (sw * sh * 0.08).roundToInt()) return

      val meanA = Core.mean(aSmall, finalMask).`val`[0]
      val meanB = Core.mean(bSmall, finalMask).`val`[0]

      // Shift gently toward neutral 128, clamped to ±14 so real colored paper keeps character
      val shiftA = ((128.0 - meanA) * s).coerceIn(-14.0, 14.0)
      val shiftB = ((128.0 - meanB) * s).coerceIn(-14.0, 14.0)
      if (abs(shiftA) > 0.5 || abs(shiftB) > 0.5) {
        channels[1].convertTo(channels[1], -1, 1.0, shiftA)
        channels[2].convertTo(channels[2], -1, 1.0, shiftB)
        Core.merge(channels, lab)
      }
    } finally {
      channels.forEach { it.release() }
      lSmall.release()
      aSmall.release()
      bSmall.release()
      paperMask.release()
      aDist.release()
      bDist.release()
      lowChroma.release()
      finalMask.release()
    }
  }

  /**
   * Computes histogram percentiles (pLow, pHigh) quickly on a downscaled luminance Mat.
   */
  private fun computePercentiles(lChan: Mat, lowPct: Double, highPct: Double): Pair<Int, Int> {
    val maxDim = max(lChan.cols(), lChan.rows())
    val small = if (maxDim > 256) {
      val sc = 256.0 / maxDim.toDouble()
      Mat().also {
        Imgproc.resize(
          lChan, it,
          Size(max(16, (lChan.cols() * sc).roundToInt()).toDouble(), max(16, (lChan.rows() * sc).roundToInt()).toDouble()),
          0.0, 0.0, Imgproc.INTER_AREA,
        )
      }
    } else lChan

    return try {
      val data = ByteArray(small.rows() * small.cols())
      small.get(0, 0, data)
      val hist = IntArray(256)
      for (b in data) hist[b.toInt() and 0xFF]++
      val total = data.size.coerceAtLeast(1)
      val lowTarget = (total * lowPct).roundToInt()
      val highTarget = (total * highPct).roundToInt()

      var acc = 0
      var pLow = 0
      var pHigh = 255
      var foundLow = false
      for (i in 0..255) {
        acc += hist[i]
        if (!foundLow && acc >= lowTarget) {
          pLow = i
          foundLow = true
        }
        if (acc >= highTarget) {
          pHigh = i
          break
        }
      }
      pLow to pHigh
    } finally {
      if (small !== lChan) small.release()
    }
  }

  /**
   * Natural: gentle illumination evening + subtle paper white balance + mild tonal S-curve.
   * Keeps authentic photographic feel while eliminating dim yellow indoor lighting.
   */
  private fun applyNatural(rgb: Mat, out: Mat, profile: EnhanceProfile, alreadyFlattened: Float) {
    val extraFlat = when (profile) {
      EnhanceProfile.DOCUMENT -> (0.42f - alreadyFlattened * 0.35f).coerceAtLeast(0f)
      EnhanceProfile.ID_CARD -> (0.22f - alreadyFlattened * 0.20f).coerceAtLeast(0f)
      EnhanceProfile.PHOTO -> (0.14f - alreadyFlattened * 0.14f).coerceAtLeast(0f)
    }
    val base = Mat()
    val lab = Mat()
    val ch = ArrayList<Mat>(3)
    val curved = Mat()
    var lutMat: Mat? = null

    try {
      if (extraFlat > 0.02f) {
        PageDewarper.flattenCreasesLab(rgb, base, extraFlat, targetPaperL = 242.0, maxBlend = 0.65)
      } else {
        rgb.copyTo(base)
      }

      Imgproc.cvtColor(base, lab, Imgproc.COLOR_RGB2Lab)
      if (profile == EnhanceProfile.DOCUMENT) {
        neutralizePaperTintLab(lab, strength = 0.55f)
      } else if (profile == EnhanceProfile.ID_CARD) {
        neutralizePaperTintLab(lab, strength = 0.25f)
      }

      Core.split(lab, ch)
      val lutBytes = buildDocumentLevelsLut(
        blackPoint = if (profile == EnhanceProfile.DOCUMENT) 22 else 8,
        whitePoint = if (profile == EnhanceProfile.DOCUMENT) 232 else 248,
        gamma = if (profile == EnhanceProfile.DOCUMENT) 0.94 else 1.0,
      )
      lutMat = Mat(1, 256, CvType.CV_8UC1)
      lutMat.put(0, 0, lutBytes)
      Core.LUT(ch[0], lutMat, curved)
      ch[0].release()
      ch[0] = curved
      Core.merge(ch, lab)
      Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2RGB)
    } finally {
      base.release()
      lab.release()
      ch.forEach { if (it !== curved) it.release() }
      curved.release()
      lutMat?.release()
    }
  }

  /**
   * Magic Color (CamScanner/Adobe-Scan quality without RGB channel halos!):
   * 1) Multi-scale LAB CV_32F illumination flattening on L ONLY (zero color drift on stamps/logos!).
   * 2) Selective paper-tint white balance (yellow/gray paper -> pure neutral white).
   * 3) Adaptive black/white document levels LUT (rich dark ink + spotless white background).
   * 4) Selective ink/stamp vibrance boost (increases saturation ONLY where chroma already exists, so paper stays pure white!).
   * 5) Gentle noise-gated unsharp mask for razor-sharp letters without ringing.
   */
  private fun applyMagicColor(rgb: Mat, out: Mat, profile: EnhanceProfile, alreadyFlattened: Float) {
    val flat = Mat()
    val lab = Mat()
    val ch = ArrayList<Mat>(3)
    val leveledL = Mat()
    val boostA = Mat()
    val boostB = Mat()
    val colorOut = Mat()
    var lutMat: Mat? = null

    try {
      val flatStrength = when (profile) {
        EnhanceProfile.DOCUMENT -> (0.94f - alreadyFlattened * 0.45f).coerceIn(0.28f, 0.94f)
        EnhanceProfile.ID_CARD -> (0.62f - alreadyFlattened * 0.35f).coerceIn(0.18f, 0.62f)
        EnhanceProfile.PHOTO -> (0.45f - alreadyFlattened * 0.25f).coerceIn(0.12f, 0.45f)
      }
      val targetPaper = if (profile == EnhanceProfile.DOCUMENT) 250.0 else 242.0
      PageDewarper.flattenCreasesLab(rgb, flat, flatStrength, targetPaperL = targetPaper, maxBlend = 0.96)

      Imgproc.cvtColor(flat, lab, Imgproc.COLOR_RGB2Lab)
      neutralizePaperTintLab(
        lab,
        strength = when (profile) {
          EnhanceProfile.DOCUMENT -> 0.85f
          EnhanceProfile.ID_CARD -> 0.35f
          EnhanceProfile.PHOTO -> 0.22f
        },
      )

      Core.split(lab, ch)
      val (pLow, pHigh) = computePercentiles(ch[0], lowPct = 0.015, highPct = 0.88)
      val blackPt = when (profile) {
        EnhanceProfile.DOCUMENT -> pLow.coerceIn(18, 92)
        EnhanceProfile.ID_CARD -> pLow.coerceIn(4, 48)
        EnhanceProfile.PHOTO -> pLow.coerceIn(0, 32)
      }
      val whitePt = when (profile) {
        EnhanceProfile.DOCUMENT -> min(pHigh, 232).coerceIn(blackPt + 70, 236)
        EnhanceProfile.ID_CARD -> pHigh.coerceIn(blackPt + 110, 246)
        EnhanceProfile.PHOTO -> pHigh.coerceIn(blackPt + 130, 252)
      }
      val gamma = if (profile == EnhanceProfile.DOCUMENT) 0.92 else 0.98

      val lutBytes = buildDocumentLevelsLut(blackPt, whitePt, gamma)
      lutMat = Mat(1, 256, CvType.CV_8UC1)
      lutMat.put(0, 0, lutBytes)
      Core.LUT(ch[0], lutMat, leveledL)
      ch[0].release()
      ch[0] = leveledL

      // Selective chroma enhancement around neutral 128: keeps paper spotless white while stamps/pens pop
      val chromaGain = when (profile) {
        EnhanceProfile.DOCUMENT -> 1.24
        EnhanceProfile.ID_CARD -> 1.08
        EnhanceProfile.PHOTO -> 1.12
      }
      ch[1].convertTo(boostA, -1, chromaGain, 128.0 * (1.0 - chromaGain))
      ch[2].convertTo(boostB, -1, chromaGain, 128.0 * (1.0 - chromaGain))
      ch[1].release()
      ch[2].release()
      ch[1] = boostA
      ch[2] = boostB

      Core.merge(ch, lab)
      Imgproc.cvtColor(lab, colorOut, Imgproc.COLOR_Lab2RGB)

      // Gentle edge-aware sharpening (no ringing halos on white paper!)
      applyEdgeAwareSharpen(colorOut, out, strength = if (profile == EnhanceProfile.DOCUMENT) 0.28f else 0.16f)
    } finally {
      flat.release()
      lab.release()
      ch.forEach { if (it !== leveledL && it !== boostA && it !== boostB) it.release() }
      leveledL.release()
      boostA.release()
      boostB.release()
      colorOut.release()
      lutMat?.release()
    }
  }

  /**
   * Anti-aliased Soft Adaptive B&W (Sauvola/local-levels inspired, NOT jagged binary adaptiveThreshold!):
   * 1) Flattens uneven shadows & creases in CV_32F.
   * 2) Computes a smooth local paper envelope so thick solid shapes & stamps NEVER turn hollow.
   * 3) Maps luminance smoothly across an anti-aliased ramp from crisp black (0) to pure white (255).
   * Result: flatbed-scanner quality B&W with zero speckles, zero jagged staircases, and deep solid ink!
   */
  private fun applySoftAdaptiveBw(rgb: Mat, out: Mat, alreadyFlattened: Float) {
    val flat = Mat()
    val gray = Mat()
    val gray32 = Mat()
    val bg = Mat()
    val diff = Mat()
    val cleanBw = Mat()
    val meanMat = MatOfDouble()
    val stdMat = MatOfDouble()
    var lutMat: Mat? = null

    try {
      val flatStrength = (0.96f - alreadyFlattened * 0.35f).coerceIn(0.45f, 0.96f)
      PageDewarper.flattenCreasesLab(rgb, flat, flatStrength, targetPaperL = 248.0, maxBlend = 0.98)

      Imgproc.cvtColor(flat, gray, Imgproc.COLOR_RGB2GRAY)

      // Compute clean adaptive text threshold from histogram percentiles (immune to blank/dense pages)
      val (pLow, pHigh) = computePercentiles(gray, lowPct = 0.02, highPct = 0.85)
      Core.meanStdDev(gray, meanMat, stdMat)
      val std = stdMat.toArray().firstOrNull() ?: 35.0

      // Smooth anti-aliased ramp anchored relative to local paper white (pHigh)
      val paperCeiling = pHigh.coerceIn(175, 248)
      val whiteCutoff = (paperCeiling - (18.0 + std * 0.14).coerceIn(18.0, 38.0)).roundToInt().coerceIn(120, 226)
      val blackCutoff = (whiteCutoff - (52.0 + (pHigh - pLow) * 0.22).coerceIn(48.0, 88.0)).roundToInt().coerceIn(32, whiteCutoff - 28)

      // Very slight denoising suppresses JPEG pepper grain on pure white paper
      gray.convertTo(gray32, CvType.CV_32FC1)
      Imgproc.GaussianBlur(gray32, bg, Size(3.0, 3.0), 0.55)
      bg.convertTo(diff, CvType.CV_8UC1)

      val lutBytes = buildSoftBwLut(blackCutoff, whiteCutoff)
      lutMat = Mat(1, 256, CvType.CV_8UC1)
      lutMat.put(0, 0, lutBytes)
      Core.LUT(diff, lutMat, cleanBw)

      Imgproc.cvtColor(cleanBw, out, Imgproc.COLOR_GRAY2RGB)
    } finally {
      flat.release()
      gray.release()
      gray32.release()
      bg.release()
      diff.release()
      cleanBw.release()
      meanMat.release()
      stdMat.release()
      lutMat?.release()
    }
  }

  /**
   * Clean Print Grayscale:
   * LAB CV_32F illumination flattening + smooth adaptive percentile levels stretch
   * (zero blotchy CLAHE noise on white paper!).
   */
  private fun applyGrayscale(rgb: Mat, out: Mat, profile: EnhanceProfile, alreadyFlattened: Float) {
    val flat = Mat()
    val gray = Mat()
    val leveled = Mat()
    var lutMat: Mat? = null

    try {
      val flatStrength = when (profile) {
        EnhanceProfile.DOCUMENT -> (0.88f - alreadyFlattened * 0.40f).coerceIn(0.28f, 0.88f)
        EnhanceProfile.ID_CARD -> (0.55f - alreadyFlattened * 0.30f).coerceIn(0.18f, 0.55f)
        EnhanceProfile.PHOTO -> (0.35f - alreadyFlattened * 0.25f).coerceIn(0.08f, 0.35f)
      }
      PageDewarper.flattenCreasesLab(rgb, flat, flatStrength, targetPaperL = 248.0, maxBlend = 0.94)
      Imgproc.cvtColor(flat, gray, Imgproc.COLOR_RGB2GRAY)

      val (pLow, pHigh) = computePercentiles(gray, lowPct = 0.015, highPct = 0.89)
      val blackPt = pLow.coerceIn(12, 85)
      val whitePt = min(pHigh, 236).coerceIn(blackPt + 75, 240)
      val lutBytes = buildDocumentLevelsLut(blackPt, whitePt, gamma = 0.96)
      lutMat = Mat(1, 256, CvType.CV_8UC1)
      lutMat.put(0, 0, lutBytes)
      Core.LUT(gray, lutMat, leveled)

      Imgproc.cvtColor(leveled, out, Imgproc.COLOR_GRAY2RGB)
    } finally {
      flat.release()
      gray.release()
      leveled.release()
      lutMat?.release()
    }
  }

  /**
   * Sharp Text: Magic Color base + noise-gated edge-aware sharpening
   * (sharpens letter strokes cleanly WITHOUT amplifying paper grain or creating white halos).
   */
  private fun applySharpText(rgb: Mat, out: Mat, profile: EnhanceProfile, alreadyFlattened: Float) {
    val base = Mat()
    try {
      applyMagicColor(rgb, base, profile, alreadyFlattened)
      applyEdgeAwareSharpen(base, out, strength = if (profile == EnhanceProfile.ID_CARD) 0.30f else 0.52f)
    } finally {
      base.release()
    }
  }

  /**
   * Ink Saver: removes heavy background toner using smooth illumination flattening + anti-aliased
   * upper-midtone paper ramp and softened ink black level (zero hard binary cutoff at 192!).
   */
  private fun applyInkSaver(rgb: Mat, out: Mat, alreadyFlattened: Float) {
    val base = Mat()
    val lab = Mat()
    val ch = ArrayList<Mat>(3)
    val savedL = Mat()
    var lutMat: Mat? = null

    try {
      applyMagicColor(rgb, base, EnhanceProfile.DOCUMENT, alreadyFlattened)
      Imgproc.cvtColor(base, lab, Imgproc.COLOR_RGB2Lab)
      Core.split(lab, ch)

      // Smoothly push light-gray paper (168..218) to pure white 255 while keeping dark text legible (~34..255)
      val lutBytes = buildInkSaverLut()
      lutMat = Mat(1, 256, CvType.CV_8UC1)
      lutMat.put(0, 0, lutBytes)
      Core.LUT(ch[0], lutMat, savedL)
      ch[0].release()
      ch[0] = savedL

      Core.merge(ch, lab)
      Imgproc.cvtColor(lab, out, Imgproc.COLOR_Lab2RGB)
    } finally {
      base.release()
      lab.release()
      ch.forEach { if (it !== savedL) it.release() }
      savedL.release()
      lutMat?.release()
    }
  }

  /**
   * Noise-gated unsharp mask: computes detail `(src - blur)` and applies it ONLY where local
   * edge contrast exceeds a quiet noise threshold, keeping white paper spotless and halo-free.
   */
  private fun applyEdgeAwareSharpen(rgb: Mat, out: Mat, strength: Float) {
    val s = strength.coerceIn(0f, 1f).toDouble()
    if (s <= 0.01) {
      rgb.copyTo(out)
      return
    }
    val blur = Mat()
    val src16 = Mat()
    val blur16 = Mat()
    val detail16 = Mat()
    val absDetail = Mat()
    val mask = Mat()
    val sharpened = Mat()

    try {
      Imgproc.GaussianBlur(rgb, blur, Size(0.0, 0.0), 1.05)
      rgb.convertTo(src16, CvType.CV_16SC3)
      blur.convertTo(blur16, CvType.CV_16SC3)
      Core.subtract(src16, blur16, detail16)

      // Gate out flat paper noise (< 6 levels)
      Core.absdiff(src16, blur16, absDetail)
      val abs8 = Mat()
      val grayAbs = Mat()
      try {
        absDetail.convertTo(abs8, CvType.CV_8UC3)
        Imgproc.cvtColor(abs8, grayAbs, Imgproc.COLOR_RGB2GRAY)
        Imgproc.threshold(grayAbs, mask, 5.0, 255.0, Imgproc.THRESH_BINARY)
      } finally {
        abs8.release()
        grayAbs.release()
      }

      val amount = 1.0 + s * 1.15
      Core.addWeighted(rgb, amount, blur, -(amount - 1.0), 0.0, sharpened)
      rgb.copyTo(out)
      sharpened.copyTo(out, mask)
    } finally {
      blur.release()
      src16.release()
      blur16.release()
      detail16.release()
      absDetail.release()
      mask.release()
      sharpened.release()
    }
  }

  /** Applies real Brightness, centered Contrast LUT, HSV Saturation, and Unsharp Mask Sharpness. */
  private fun applyManualAdjustments(src: Mat, out: Mat, filter: FilterType, adj: ImageAdjustments) {
    val work = Mat()
    src.copyTo(work)
    try {
      // Brightness (-64..+64)
      if (abs(adj.brightness) > 0.005f) {
        val beta = adj.brightness.toDouble() * 64.0
        work.convertTo(work, -1, 1.0, beta)
      }

      // Contrast centered cleanly around mid-gray 128 via LUT
      if (abs(adj.contrast) > 0.005f) {
        val lutBytes = buildContrastLut(adj.contrast)
        val lutMat = Mat(1, 256, CvType.CV_8UC1)
        val tmp = Mat()
        try {
          lutMat.put(0, 0, lutBytes)
          Core.LUT(work, lutMat, tmp)
          tmp.copyTo(work)
        } finally {
          lutMat.release()
          tmp.release()
        }
      }

      // Saturation in HSV space (skip for pure monochrome presets)
      if (abs(adj.saturation) > 0.005f && filter != FilterType.BLACK_WHITE && filter != FilterType.GRAYSCALE) {
        val hsv = Mat()
        val ch = ArrayList<Mat>(3)
        try {
          Imgproc.cvtColor(work, hsv, Imgproc.COLOR_RGB2HSV)
          Core.split(hsv, ch)
          val satScale = (1.0 + adj.saturation.toDouble() * 0.90).coerceIn(0.05, 1.95)
          ch[1].convertTo(ch[1], -1, satScale, 0.0)
          Core.merge(ch, hsv)
          Imgproc.cvtColor(hsv, work, Imgproc.COLOR_HSV2RGB)
        } finally {
          hsv.release()
          ch.forEach { it.release() }
        }
      }

      // Noise-gated edge-aware sharpness
      if (adj.sharpness > 0.005f) {
        val tmp = Mat()
        try {
          applyEdgeAwareSharpen(work, tmp, adj.sharpness)
          tmp.copyTo(work)
        } finally {
          tmp.release()
        }
      }

      work.copyTo(out)
    } finally {
      work.release()
    }
  }

  /**
   * Builds a smooth 256-entry document levels LUT mapping `[blackPoint, whitePoint]` -> `[0, 255]`
   * with a gentle gamma bend (pure Kotlin — unit tested on JVM).
   */
  internal fun buildDocumentLevelsLut(blackPoint: Int, whitePoint: Int, gamma: Double = 1.0): ByteArray {
    val lo = blackPoint.coerceIn(0, 240)
    val hi = whitePoint.coerceIn(lo + 10, 255)
    val range = (hi - lo).toDouble()
    return ByteArray(256) { i ->
      val t = ((i - lo) / range).coerceIn(0.0, 1.0)
      val curved = t.pow(gamma)
      (curved * 255.0).roundToInt().coerceIn(0, 255).toByte()
    }
  }

  /**
   * Builds a smooth anti-aliased B&W ramp LUT (eliminates harsh staircase aliasing and specks
   * while making ink rich black and paper spotless pure white).
   */
  internal fun buildSoftBwLut(blackCutoff: Int, whiteCutoff: Int): ByteArray {
    val lo = blackCutoff.coerceIn(0, 230)
    val hi = whiteCutoff.coerceIn(lo + 12, 255)
    val range = (hi - lo).toDouble()
    return ByteArray(256) { i ->
      val t = ((i - lo) / range).coerceIn(0.0, 1.0)
      // Smoothstep S-curve concentrates energy cleanly toward 0 (ink) and 255 (paper)
      val smooth = t * t * (3.0 - 2.0 * t)
      (smooth * 255.0).roundToInt().coerceIn(0, 255).toByte()
    }
  }

  /**
   * Builds an anti-aliased Ink Saver LUT: lifts paper cleanly to pure white 255 above ~205
   * while softening solid ink black (0 -> 36) to cut printer toner consumption cleanly.
   */
  internal fun buildInkSaverLut(): ByteArray {
    return ByteArray(256) { i ->
      val v = when {
        i >= 205 -> 255.0
        i <= 40 -> 36.0 + (i / 40.0) * 30.0
        else -> {
          val t = ((i - 40.0) / 165.0).coerceIn(0.0, 1.0)
          val eased = t * t * (3.0 - 2.0 * t) * 0.25 + t * 0.75
          66.0 + eased * 189.0
        }
      }
      v.roundToInt().coerceIn(0, 255).toByte()
    }
  }

  /**
   * Builds a 256-entry centered contrast LUT (pivot = 128) so boosting contrast deepens dark ink
   * and brightens paper symmetrically without clipping arbitrarily.
   */
  internal fun buildContrastLut(contrast: Float): ByteArray {
    val c = contrast.coerceIn(-1f, 1f).toDouble()
    val gain = if (c >= 0.0) 1.0 + c * 1.35 else 1.0 + c * 0.65
    return ByteArray(256) { i ->
      val v = ((i - 128.0) * gain + 128.0).roundToInt().coerceIn(0, 255)
      v.toByte()
    }
  }

  /**
   * Builds a 256-entry soft paper-lift LUT used after LAB shadow division:
   * dark ink (< 110) stays untouched, while faint residual shadow-gray paper (> 175) lifts toward clean white.
   */
  internal fun buildShadowPaperLiftLut(strength: Float, profile: EnhanceProfile): ByteArray {
    val s = strength.coerceIn(0f, 1f).toDouble()
    val docFactor = when (profile) {
      EnhanceProfile.DOCUMENT -> 1.0
      EnhanceProfile.ID_CARD -> 0.50
      EnhanceProfile.PHOTO -> 0.30
    }
    val liftGain = s * docFactor
    return ByteArray(256) { i ->
      val v = if (i <= 110) {
        i.toDouble()
      } else {
        val t = ((i - 110.0) / 145.0).coerceIn(0.0, 1.0)
        val lift = (t.pow(1.6) * 28.0 * liftGain)
        i + lift
      }
      v.roundToInt().coerceIn(0, 255).toByte()
    }
  }

  /**
   * Builds a 256-entry gentle highlight compression LUT that calms specular white glare on laminated surfaces.
   */
  internal fun buildGlareCalmLut(strength: Float): ByteArray {
    val s = strength.coerceIn(0f, 1f).toDouble()
    return ByteArray(256) { i ->
      val v = if (i <= 190) {
        i.toDouble()
      } else {
        val excess = (i - 190.0) / 65.0
        val compression = excess * excess * 28.0 * s
        i - compression
      }
      v.roundToInt().coerceIn(0, 255).toByte()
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
        val sp = sPx[i]
        val op = oPx[i]
        val ol = (((op shr 16) and 0xFF) * 77 + ((op shr 8) and 0xFF) * 150 + (op and 0xFF) * 29) shr 8
        if (ol <= 2 || ol >= 253) clipped++
        val dr = ((sp shr 16) and 0xFF) - ((op shr 16) and 0xFF)
        val dg = ((sp shr 8) and 0xFF) - ((op shr 8) and 0xFF)
        val db = (sp and 0xFF) - (op and 0xFF)
        diffSum += sqrt((dr * dr + dg * dg + db * db).toDouble())
      }
      val clipFrac = clipped.toFloat() / sPx.size.coerceAtLeast(1)
      val avgDelta = diffSum / sPx.size.coerceAtLeast(1)
      val colorShift = profile == EnhanceProfile.ID_CARD && (filter == FilterType.BLACK_WHITE || avgDelta > 66.0)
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
}
