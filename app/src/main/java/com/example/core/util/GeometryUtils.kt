package com.example.core.util

import com.example.core.model.NormPoint

/**
 * Pure geometry helpers for mapping screen touch/draw coordinates strictly to the
 * rendered rectangle of an image displayed with ContentScale.Fit inside a container.
 */
data class FitImageRect(
  val left: Float,
  val top: Float,
  val width: Float,
  val height: Float,
) {
  val right: Float get() = left + width
  val bottom: Float get() = top + height

  fun isValid(): Boolean = width > 1f && height > 1f

  fun contains(x: Float, y: Float): Boolean =
    x in left..right && y in top..bottom

  fun toNormPoint(screenX: Float, screenY: Float): NormPoint {
    if (!isValid()) return NormPoint(0f, 0f)
    return NormPoint(
      x = ((screenX - left) / width).coerceIn(0f, 1f),
      y = ((screenY - top) / height).coerceIn(0f, 1f),
    )
  }

  fun toScreenX(normX: Float): Float = left + normX * width
  fun toScreenY(normY: Float): Float = top + normY * height
}

object GeometryUtils {
  fun computeFitImageRect(
    containerWidth: Float,
    containerHeight: Float,
    imageWidth: Float,
    imageHeight: Float,
  ): FitImageRect {
    if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0f || imageHeight <= 0f) {
      return FitImageRect(0f, 0f, containerWidth.coerceAtLeast(0f), containerHeight.coerceAtLeast(0f))
    }
    val scale = minOf(containerWidth / imageWidth, containerHeight / imageHeight)
    val drawnW = imageWidth * scale
    val drawnH = imageHeight * scale
    val left = (containerWidth - drawnW) / 2f
    val top = (containerHeight - drawnH) / 2f
    return FitImageRect(left = left, top = top, width = drawnW, height = drawnH)
  }
}
