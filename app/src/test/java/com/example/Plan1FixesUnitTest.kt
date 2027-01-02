package com.example

import com.example.core.data.AppDatabase
import com.example.core.util.GeometryUtils
import com.example.core.util.JsonCodec
import com.example.engine.image.ImageAdjustments
import com.example.engine.qr.QrDecoder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Plan1FixesUnitTest {

  @Test
  fun fitImageRect_letterboxesLandscapeImageInPortraitContainer() {
    val rect = GeometryUtils.computeFitImageRect(
      containerWidth = 1000f,
      containerHeight = 2000f,
      imageWidth = 2000f,
      imageHeight = 1000f,
    )
    assertEquals(0f, rect.left, 0.01f)
    assertEquals(750f, rect.top, 0.01f)
    assertEquals(1000f, rect.width, 0.01f)
    assertEquals(500f, rect.height, 0.01f)

    assertFalse(rect.contains(500f, 300f))
    assertTrue(rect.contains(500f, 1000f))

    val center = rect.toNormPoint(500f, 1000f)
    assertEquals(0.5f, center.x, 0.001f)
    assertEquals(0.5f, center.y, 0.001f)
    assertEquals(500f, rect.toScreenX(center.x), 0.01f)
    assertEquals(1000f, rect.toScreenY(center.y), 0.01f)
  }

  @Test
  fun fitImageRect_pillarboxesPortraitImageInLandscapeContainer() {
    val rect = GeometryUtils.computeFitImageRect(
      containerWidth = 1600f,
      containerHeight = 800f,
      imageWidth = 1000f,
      imageHeight = 2000f,
    )
    assertEquals(600f, rect.left, 0.01f)
    assertEquals(0f, rect.top, 0.01f)
    assertEquals(400f, rect.width, 0.01f)
    assertEquals(800f, rect.height, 0.01f)

    val topLeft = rect.toNormPoint(600f, 0f)
    assertEquals(0f, topLeft.x, 0.001f)
    assertEquals(0f, topLeft.y, 0.001f)

    val clamped = rect.toNormPoint(100f, 950f)
    assertEquals(0f, clamped.x, 0.001f)
    assertEquals(1f, clamped.y, 0.001f)
  }

  @Test
  fun qrComputeInSampleSize_scalesLargePhotosSafely() {
    assertEquals(1, QrDecoder.computeInSampleSize(1200, 900, maxDimension = 1600))
    assertEquals(1, QrDecoder.computeInSampleSize(1600, 1200, maxDimension = 1600))
    assertEquals(2, QrDecoder.computeInSampleSize(2400, 1800, maxDimension = 1600))
    assertEquals(4, QrDecoder.computeInSampleSize(4000, 3000, maxDimension = 1600))
    assertEquals(8, QrDecoder.computeInSampleSize(8000, 6000, maxDimension = 1600))
    assertEquals(1, QrDecoder.computeInSampleSize(0, 0, maxDimension = 1600))
  }

  @Test
  fun qrUnpackAndRotateYuv_handlesRowStridePaddingAndRotations() {
    // 3x2 logical image packed with rowStride=5 (2 padding bytes per row)
    val padded = byteArrayOf(
      1, 2, 3, 99, 99,
      4, 5, 6, 88, 88,
    )
    val (unpacked, w0, h0) = QrDecoder.unpackAndRotateYuv(
      planeBytes = padded,
      width = 3,
      height = 2,
      rowStride = 5,
      pixelStride = 1,
      rotationDegrees = 0,
    )
    assertEquals(3, w0)
    assertEquals(2, h0)
    assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), unpacked)

    val (rot90, w90, h90) = QrDecoder.unpackAndRotateYuv(
      planeBytes = padded,
      width = 3,
      height = 2,
      rowStride = 5,
      pixelStride = 1,
      rotationDegrees = 90,
    )
    assertEquals(2, w90)
    assertEquals(3, h90)
    assertArrayEquals(byteArrayOf(4, 1, 5, 2, 6, 3), rot90)

    val (rot180, w180, h180) = QrDecoder.unpackAndRotateYuv(
      planeBytes = padded,
      width = 3,
      height = 2,
      rowStride = 5,
      pixelStride = 1,
      rotationDegrees = 180,
    )
    assertEquals(3, w180)
    assertEquals(2, h180)
    assertArrayEquals(byteArrayOf(6, 5, 4, 3, 2, 1), rot180)

    val (rot270, w270, h270) = QrDecoder.unpackAndRotateYuv(
      planeBytes = padded,
      width = 3,
      height = 2,
      rowStride = 5,
      pixelStride = 1,
      rotationDegrees = 270,
    )
    assertEquals(2, w270)
    assertEquals(3, h270)
    assertArrayEquals(byteArrayOf(3, 6, 2, 5, 1, 4), rot270)
  }

  @Test
  fun adjustmentsJson_roundTripsAndClampsSafely() {
    val input = ImageAdjustments(
      shadowRemoval = 0.82f,
      brightness = -0.15f,
      contrast = 0.34f,
      sharpness = 0.45f,
      saturation = 0.22f,
      glareCalm = 0.61f,
    )
    val encoded = JsonCodec.encodeAdjustments(input)
    val decoded = JsonCodec.decodeAdjustments(encoded)
    assertEquals(0.82f, decoded.shadowRemoval, 0.0001f)
    assertEquals(-0.15f, decoded.brightness, 0.0001f)
    assertEquals(0.34f, decoded.contrast, 0.0001f)
    assertEquals(0.45f, decoded.sharpness, 0.0001f)
    assertEquals(0.22f, decoded.saturation, 0.0001f)
    assertEquals(0.61f, decoded.glareCalm, 0.0001f)

    assertEquals(ImageAdjustments.NEUTRAL, JsonCodec.decodeAdjustments(null))
    assertEquals(ImageAdjustments.NEUTRAL, JsonCodec.decodeAdjustments("not-json"))
    assertEquals(1, AppDatabase.MIGRATION_1_2.startVersion)
    assertEquals(2, AppDatabase.MIGRATION_1_2.endVersion)
  }
}
