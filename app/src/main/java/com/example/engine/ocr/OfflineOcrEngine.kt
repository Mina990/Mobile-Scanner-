package com.example.engine.ocr

import android.content.Context
import android.graphics.Bitmap
import com.example.core.model.EnhanceProfile
import com.example.engine.image.ImageAdjustments
import com.example.engine.image.ImageEnhancer
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Supported offline OCR languages bundled in app assets (`assets/tessdata/`). */
enum class OcrLanguage(
  val code: String,
  val displayName: String,
  val requiredAssets: List<String>,
) {
  ENGLISH("eng", "English", listOf("eng.traineddata")),
  ARABIC("ara", "العربية", listOf("ara.traineddata")),
  ARABIC_ENGLISH("ara+eng", "العربية + English", listOf("ara.traineddata", "eng.traineddata")),
}

data class OcrResult(
  val text: String,
  val language: OcrLanguage,
  val meanConfidence: Int,
  val durationMs: Long,
)

/**
 * 100% offline, free, unrestricted OCR engine powered by Tesseract4Android 4.9.0 (Apache-2.0)
 * and bundled `tessdata_fast` LSTM models (Apache-2.0) for English and Arabic.
 *
 * Zero network access, zero cloud calls, zero paid APIs.
 */
object OfflineOcrEngine {

  private val mutex = Mutex()
  private const val TESSDATA_DIR_NAME = "tessdata"
  private const val MAX_OCR_LONG_SIDE = 2200
  private const val MIN_OCR_LONG_SIDE = 1200

  /**
   * Copies bundled `.traineddata` assets into internal filesDir (`<filesDir>/tesseract/tessdata/`)
   * on first use (atomic write, skips files already copied with non-zero matching size).
   */
  private fun ensureTessDataInstalled(context: Context, language: OcrLanguage): File {
    val rootDir = File(context.filesDir, "tesseract")
    val tessDir = File(rootDir, TESSDATA_DIR_NAME)
    if (!tessDir.exists()) tessDir.mkdirs()

    val assetManager = context.assets
    language.requiredAssets.forEach { fileName ->
      val outFile = File(tessDir, fileName)
      val assetSize = runCatching {
        assetManager.openFd("$TESSDATA_DIR_NAME/$fileName").use { it.length }
      }.getOrDefault(-1L)

      val alreadyValid = outFile.exists() && outFile.length() > 100_000L &&
        (assetSize <= 0L || outFile.length() == assetSize)
      if (!alreadyValid) {
        val tmpFile = File(tessDir, "$fileName.tmp")
        assetManager.open("$TESSDATA_DIR_NAME/$fileName").use { input ->
          FileOutputStream(tmpFile).use { output ->
            input.copyTo(output, bufferSize = 32 * 1024)
            output.fd.sync()
          }
        }
        if (outFile.exists()) outFile.delete()
        tmpFile.renameTo(outFile)
      }
    }
    return rootDir
  }

  /**
   * Runs offline OCR on [sourceBitmap] using [language].
   * Automatically preprocesses shadows, subtle page curvature, contrast, and quiet margins
   * so Tesseract's LSTM recognizer produces cleaner output on phone photos.
   */
  suspend fun recognizeBitmap(
    context: Context,
    sourceBitmap: Bitmap,
    language: OcrLanguage = OcrLanguage.ARABIC_ENGLISH,
    autoDewarp: Boolean = true,
  ): OcrResult = withContext(Dispatchers.Default) {
    val startMs = System.currentTimeMillis()
    val tessRoot = withContext(Dispatchers.IO) {
      ensureTessDataInstalled(context.applicationContext, language)
    }

    val prepared = prepareForOcr(sourceBitmap, autoDewarp)
    try {
      mutex.withLock {
        val api = TessBaseAPI()
        try {
          val ok = api.init(tessRoot.absolutePath, language.code)
          check(ok) { "Could not initialize offline OCR engine for ${language.displayName}" }
          api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
          api.setVariable(TessBaseAPI.VAR_SAVE_BLOB_CHOICES, TessBaseAPI.VAR_FALSE)
          api.setImage(prepared)
          val rawText = api.utF8Text.orEmpty()
          val conf = runCatching { api.meanConfidence() }.getOrDefault(0).coerceIn(0, 100)
          val cleaned = normalizeOcrText(rawText)
          OcrResult(
            text = cleaned,
            language = language,
            meanConfidence = conf,
            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
          )
        } finally {
          api.recycle()
        }
      }
    } finally {
      if (prepared !== sourceBitmap && !prepared.isRecycled) prepared.recycle()
    }
  }

  /**
   * Prepares a photo-captured document specifically for Tesseract LSTM accuracy:
   * - Resizes into the optimal 1200–2200px long-edge range.
   * - Applies illumination flattening (shadow/crease removal) + soft grayscale stretch (NOT jagged binary Otsu).
   * - Optionally flattens curved text lines if page curvature is detected.
   * - Adds a clean 20px white border margin so edge characters aren't clipped.
   */
  private fun prepareForOcr(source: Bitmap, autoDewarp: Boolean): Bitmap {
    val longSide = max(source.width, source.height)
    val scale = when {
      longSide > MAX_OCR_LONG_SIDE -> MAX_OCR_LONG_SIDE.toFloat() / longSide
      longSide < MIN_OCR_LONG_SIDE -> (MIN_OCR_LONG_SIDE.toFloat() / longSide).coerceAtMost(2.0f)
      else -> 1f
    }
    val scaled = if (scale != 1f) {
      Bitmap.createScaledBitmap(
        source,
        (source.width * scale).roundToInt().coerceAtLeast(64),
        (source.height * scale).roundToInt().coerceAtLeast(64),
        true,
      )
    } else {
      source
    }

    val enhanced = ImageEnhancer.applyFilter(
      source = scaled,
      filter = com.example.core.model.FilterType.GRAYSCALE,
      profile = EnhanceProfile.DOCUMENT,
      adjustments = ImageAdjustments(
        shadowRemoval = 0.85f,
        contrast = 0.14f,
        sharpness = 0.15f,
        dewarp = if (autoDewarp) 0.75f else 0f,
      ),
    ).bitmap
    if (scaled !== source && !scaled.isRecycled) scaled.recycle()

    return addQuietWhiteBorder(enhanced, borderPx = 20)
  }

  private fun addQuietWhiteBorder(bmp: Bitmap, borderPx: Int): Bitmap {
    val rgba = Mat()
    val padded = Mat()
    val outRgba = Mat()
    return try {
      Utils.bitmapToMat(bmp, rgba)
      // Gentle bilateral smoothing removes micro paper grain while preserving thin Arabic diacritics/dots
      val rgb = Mat()
      val smooth = Mat()
      try {
        Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        Imgproc.GaussianBlur(rgb, smooth, Size(3.0, 3.0), 0.5)
        Core.copyMakeBorder(
          smooth,
          padded,
          borderPx,
          borderPx,
          borderPx,
          borderPx,
          Core.BORDER_CONSTANT,
          Scalar(255.0, 255.0, 255.0),
        )
        Imgproc.cvtColor(padded, outRgba, Imgproc.COLOR_RGB2RGBA)
      } finally {
        rgb.release()
        smooth.release()
      }
      val outBmp = Bitmap.createBitmap(padded.cols(), padded.rows(), Bitmap.Config.ARGB_8888)
      Utils.matToBitmap(outRgba, outBmp)
      outBmp
    } catch (_: Throwable) {
      bmp
    } finally {
      rgba.release()
      padded.release()
      outRgba.release()
    }.also { result ->
      if (result !== bmp && !bmp.isRecycled) bmp.recycle()
    }
  }

  /** Cleans excessive blank lines and trailing whitespace while preserving Arabic RTL paragraphs. */
  internal fun normalizeOcrText(raw: String): String {
    return raw
      .replace("\r\n", "\n")
      .replace('\r', '\n')
      .lines()
      .map { it.trimEnd() }
      .joinToString("\n")
      .replace(Regex("\n{3,}"), "\n\n")
      .trim()
  }
}
