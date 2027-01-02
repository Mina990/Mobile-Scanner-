package com.example.engine.qr

import android.graphics.Bitmap
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

/**
 * 100% offline QR & Barcode decoder powered by ZXing Core 3.5.4 (Apache 2.0, zero network).
 */
object QrDecoder {

  data class DecodeResult(
    val text: String,
    val format: String,
  )

  private val hints = mapOf(
    DecodeHintType.TRY_HARDER to true,
  )

  private val readerLock = Any()
  private val sharedReader = MultiFormatReader().apply {
    setHints(hints)
  }

  /**
   * Computes a safe power-of-two BitmapFactory inSampleSize so large 12-50 MP gallery
   * images are never decoded at full resolution into RAM.
   */
  fun computeInSampleSize(rawWidth: Int, rawHeight: Int, maxDimension: Int = 1600): Int {
    if (rawWidth <= 0 || rawHeight <= 0 || maxDimension <= 0) return 1
    var sample = 1
    val largest = maxOf(rawWidth, rawHeight)
    while (largest / sample > maxDimension) {
      sample *= 2
    }
    return sample
  }

  /**
   * Unpacks a CameraX Y-plane buffer honoring rowStride/pixelStride padding and rotates it
   * by 0/90/180/270 degrees so 1D and 2D barcodes decode reliably regardless of sensor orientation.
   */
  fun unpackAndRotateYuv(
    planeBytes: ByteArray,
    width: Int,
    height: Int,
    rowStride: Int = width,
    pixelStride: Int = 1,
    rotationDegrees: Int = 0,
  ): Triple<ByteArray, Int, Int> {
    require(width > 0 && height > 0) { "Invalid YUV dimensions: ${width}x$height" }
    val safeRowStride = rowStride.coerceAtLeast(width)
    val safePixelStride = pixelStride.coerceAtLeast(1)
    val normRot = ((rotationDegrees % 360) + 360) % 360

    val unpacked = if (safeRowStride == width && safePixelStride == 1 && planeBytes.size == width * height) {
      planeBytes
    } else {
      val out = ByteArray(width * height)
      for (y in 0 until height) {
        val rowStart = y * safeRowStride
        val dstRowStart = y * width
        if (safePixelStride == 1) {
          val copyLen = width.coerceAtMost((planeBytes.size - rowStart).coerceAtLeast(0))
          if (copyLen > 0) {
            System.arraycopy(planeBytes, rowStart, out, dstRowStart, copyLen)
          }
        } else {
          for (x in 0 until width) {
            val srcIdx = rowStart + x * safePixelStride
            if (srcIdx in planeBytes.indices) {
              out[dstRowStart + x] = planeBytes[srcIdx]
            }
          }
        }
      }
      out
    }

    return when (normRot) {
      90 -> {
        val rotated = ByteArray(width * height)
        for (y in 0 until height) {
          val srcRow = y * width
          val dstCol = height - 1 - y
          for (x in 0 until width) {
            rotated[x * height + dstCol] = unpacked[srcRow + x]
          }
        }
        Triple(rotated, height, width)
      }
      180 -> {
        val rotated = ByteArray(width * height)
        val total = width * height
        for (i in 0 until total) {
          rotated[total - 1 - i] = unpacked[i]
        }
        Triple(rotated, width, height)
      }
      270 -> {
        val rotated = ByteArray(width * height)
        for (y in 0 until height) {
          val srcRow = y * width
          for (x in 0 until width) {
            val dstRow = width - 1 - x
            rotated[dstRow * height + y] = unpacked[srcRow + x]
          }
        }
        Triple(rotated, height, width)
      }
      else -> Triple(unpacked, width, height)
    }
  }

  fun decodeBitmap(bitmap: Bitmap): DecodeResult? {
    return runCatching {
      val maxDim = 1024
      val scale = maxDim.toFloat() / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1)
      val bmp = if (scale < 1f) {
        Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
      } else bitmap
      try {
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val source = RGBLuminanceSource(bmp.width, bmp.height, pixels)
        val binary = BinaryBitmap(HybridBinarizer(source))
        val res = synchronized(readerLock) {
          try {
            sharedReader.decodeWithState(binary)
          } finally {
            sharedReader.reset()
          }
        }
        DecodeResult(res.text, res.barcodeFormat.name)
      } finally {
        if (bmp !== bitmap) bmp.recycle()
      }
    }.getOrNull()
  }

  fun decodeYuv(
    planeBytes: ByteArray,
    width: Int,
    height: Int,
    rowStride: Int = width,
    pixelStride: Int = 1,
    rotationDegrees: Int = 0,
  ): DecodeResult? {
    return runCatching {
      val (luma, rotW, rotH) = unpackAndRotateYuv(
        planeBytes = planeBytes,
        width = width,
        height = height,
        rowStride = rowStride,
        pixelStride = pixelStride,
        rotationDegrees = rotationDegrees,
      )
      val source = PlanarYUVLuminanceSource(luma, rotW, rotH, 0, 0, rotW, rotH, false)
      val binary = BinaryBitmap(HybridBinarizer(source))
      val res = synchronized(readerLock) {
        try {
          sharedReader.decodeWithState(binary)
        } finally {
          sharedReader.reset()
        }
      }
      DecodeResult(res.text, res.barcodeFormat.name)
    }.getOrNull()
  }
}
