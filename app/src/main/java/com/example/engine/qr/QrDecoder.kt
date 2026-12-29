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
        val res = MultiFormatReader().apply { setHints(hints) }.decode(binary)
        DecodeResult(res.text, res.barcodeFormat.name)
      } finally {
        if (bmp !== bitmap) bmp.recycle()
      }
    }.getOrNull()
  }

  fun decodeYuv(luma: ByteArray, width: Int, height: Int): DecodeResult? {
    return runCatching {
      val source = PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false)
      val binary = BinaryBitmap(HybridBinarizer(source))
      val res = MultiFormatReader().apply { setHints(hints) }.decode(binary)
      DecodeResult(res.text, res.barcodeFormat.name)
    }.getOrNull()
  }
}
