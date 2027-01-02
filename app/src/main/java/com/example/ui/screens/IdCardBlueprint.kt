package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.core.model.IdCardArrangement
import com.example.core.model.MultiCardSheetPlan
import com.example.core.model.PlacedCardFrame
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun MultiCardBlueprintCard(
  plan: MultiCardSheetPlan,
  bitmapsByPath: Map<String, Bitmap>,
  modifier: Modifier = Modifier,
) {
  val orientLabel = if (plan.isLandscape) "Landscape" else "Portrait"
  val hasBackPage = plan.arrangement == IdCardArrangement.TWO_PAGES && plan.frames.any { it.pageIndex == 1 }
  val pageAspect = (plan.pageWidthMm / plan.pageHeightMm).toFloat().coerceIn(0.45f, 2.2f)

  Card(
    modifier = modifier,
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${plan.pageSize.shortLabel} $orientLabel • ${plan.arrangement.shortLabel}",
          style = MaterialTheme.typography.titleSmall,
        )
        Text(
          text = String.format(Locale.US, "%.0f×%.0f mm", plan.pageWidthMm, plan.pageHeightMm),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
        )
      }

      if (plan.arrangement != IdCardArrangement.TWO_PAGES) {
        Box(
          modifier = Modifier
            .fillMaxWidth(if (plan.isLandscape) 0.96f else 0.72f)
            .align(Alignment.CenterHorizontally)
            .aspectRatio(pageAspect),
        ) {
          SheetPageCanvas(
            plan = plan,
            frames = plan.frames.filter { it.pageIndex == 0 },
            bitmapsByPath = bitmapsByPath,
            isBackPage = false,
            modifier = Modifier.fillMaxSize(),
          )
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            SheetPageCanvas(
              plan = plan,
              frames = plan.frames.filter { it.pageIndex == 0 },
              bitmapsByPath = bitmapsByPath,
              isBackPage = false,
              modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(pageAspect),
            )
            Text(
              text = "Page 1 • Fronts",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
            )
          }
          Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            SheetPageCanvas(
              plan = plan,
              frames = plan.frames.filter { it.pageIndex == 1 },
              bitmapsByPath = bitmapsByPath,
              isBackPage = true,
              modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(pageAspect),
            )
            Text(
              text = if (hasBackPage) "Page 2 • Mirrored Backs" else "Page 2 • No backs selected",
              style = MaterialTheme.typography.labelSmall,
              color = if (hasBackPage) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
              fontWeight = if (hasBackPage) FontWeight.SemiBold else FontWeight.Normal,
            )
          }
        }

        // Exact double-sided alignment verification for EVERY card with Front + Back
        val mirroredPairs = plan.frames
          .filter { it.pageIndex == 0 && it.isFront }
          .mapNotNull { f ->
            val b = plan.frames.firstOrNull { it.pageIndex == 1 && !it.isFront && it.cardId == f.cardId }
            if (b != null) f to b else null
          }
        if (mirroredPairs.isNotEmpty()) {
          val allAligned = mirroredPairs.all { (f, b) ->
            val frontRight = plan.pageWidthMm - (f.xMm + f.widthMm)
            kotlin.math.abs(frontRight - b.xMm) < 0.05 && kotlin.math.abs(f.yMm - b.yMm) < 0.05
          }
          val (sampleFront, sampleBack) = mirroredPairs.first()
          val frontRightCm = (plan.pageWidthMm - (sampleFront.xMm + sampleFront.widthMm)) / 10.0
          val frontTopCm = sampleFront.yMm / 10.0
          val backLeftCm = sampleBack.xMm / 10.0
          val backTopCm = sampleBack.yMm / 10.0
          val flipHint = if (plan.isLandscape) "short-edge flip" else "long-edge flip"
          Text(
            text = String.format(
              Locale.US,
              "%s %d/%d pair(s) aligned (%s) • ID 1 Front: %.1f cm right, %.1f cm top ↔ Back: %.1f cm left, %.1f cm top.",
              if (allAligned) "Double Sided:" else "Check alignment:",
              mirroredPairs.size,
              mirroredPairs.size,
              flipHint,
              frontRightCm,
              frontTopCm,
              backLeftCm,
              backTopCm,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = if (allAligned) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }

      Text(
        text = "Dashed box shows minimum 1.0 cm safe margin on all 4 sides.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

@Composable
private fun SheetPageCanvas(
  plan: MultiCardSheetPlan,
  frames: List<PlacedCardFrame>,
  bitmapsByPath: Map<String, Bitmap>,
  isBackPage: Boolean,
  modifier: Modifier = Modifier,
) {
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val errorColor = MaterialTheme.colorScheme.error
  val outline = MaterialTheme.colorScheme.outlineVariant

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(4.dp),
    shadowElevation = 2.dp,
    color = Color.White,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val sx = size.width / plan.pageWidthMm.toFloat().coerceAtLeast(1f)
      val sy = size.height / plan.pageHeightMm.toFloat().coerceAtLeast(1f)

      // Outer paper edge
      drawRect(
        color = if (plan.fits) outline else errorColor,
        style = Stroke(width = if (plan.fits) 1.6f else 3f),
      )

      // Strict 1 cm (10 mm) safe-margin inner guide rectangle
      val mx = plan.marginMm.toFloat() * sx
      val my = plan.marginMm.toFloat() * sy
      if (size.width > mx * 2f && size.height > my * 2f) {
        drawRect(
          color = Color(0xFF64748B).copy(alpha = 0.35f),
          topLeft = Offset(mx, my),
          size = Size(size.width - mx * 2f, size.height - my * 2f),
          style = Stroke(
            width = 1.2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)),
          ),
        )
      }

      // Draw every placed card frame immediately
      for (frame in frames) {
        val leftX = frame.xMm.toFloat() * sx
        val topY = frame.yMm.toFloat() * sy
        val cw = frame.widthMm.toFloat() * sx
        val ch = frame.heightMm.toFloat() * sy
        val rx = frame.cornerRadiusMm.toFloat() * sx
        val rr = RoundRect(leftX, topY, leftX + cw, topY + ch, CornerRadius(rx, rx))
        val path = Path().apply { addRoundRect(rr) }

        val slotColor = when {
          !plan.fits -> errorColor
          isBackPage || !frame.isFront -> secondary
          else -> primary
        }
        val bmp = frame.imagePath?.let { bitmapsByPath[it] }
        if (bmp != null) {
          clipPath(path) {
            drawImage(
              image = bmp.asImageBitmap(),
              dstOffset = IntOffset(leftX.roundToInt(), topY.roundToInt()),
              dstSize = IntSize(cw.roundToInt().coerceAtLeast(1), ch.roundToInt().coerceAtLeast(1)),
              filterQuality = FilterQuality.High,
            )
          }
          // Subtle overlay badge so user sees which card ID sits in each slot
          drawIntoCanvas { canvas ->
            val pillPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
              color = android.graphics.Color.argb(165, 15, 23, 42)
            }
            val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
              color = android.graphics.Color.WHITE
              textAlign = android.graphics.Paint.Align.CENTER
              textSize = (ch * 0.20f).coerceIn(10f, 22f)
              isFakeBoldText = true
            }
            val pillW = textPaint.measureText(frame.label) + 12f
            val pillH = textPaint.textSize + 8f
            val px = leftX + (cw - pillW) / 2f
            val py = topY + ch - pillH - 4f
            if (cw > 30f && ch > 24f) {
              canvas.nativeCanvas.drawRoundRect(px, py, px + pillW, py + pillH, 6f, 6f, pillPaint)
              canvas.nativeCanvas.drawText(frame.label, leftX + cw / 2f, py + pillH - 5f, textPaint)
            }
          }
        } else {
          drawPath(path = path, color = slotColor.copy(alpha = 0.11f))
          drawIntoCanvas { canvas ->
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
              color = android.graphics.Color.argb(
                210,
                (slotColor.red * 255).toInt(),
                (slotColor.green * 255).toInt(),
                (slotColor.blue * 255).toInt(),
              )
              textAlign = android.graphics.Paint.Align.CENTER
              textSize = (ch * 0.26f).coerceIn(11f, 30f)
              isFakeBoldText = true
            }
            canvas.nativeCanvas.drawText(frame.label, leftX + cw / 2f, topY + ch / 2f + p.textSize * 0.35f, p)
          }
        }

        drawPath(
          path = path,
          color = slotColor,
          style = Stroke(
            width = 2.0f,
            pathEffect = if (plan.fits) null else PathEffect.dashPathEffect(floatArrayOf(7f, 5f)),
          ),
        )
      }
    }
  }
}
