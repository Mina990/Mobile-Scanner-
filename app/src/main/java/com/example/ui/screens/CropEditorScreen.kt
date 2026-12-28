package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.core.model.DocumentQuad
import com.example.core.model.NormPoint
import com.example.core.model.QualityMetrics
import com.example.engine.scan.DocumentEdgeDetector
import com.example.ui.components.NoticeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

@Composable
fun CropEditorScreen(
  pageId: String,
  loadSource: suspend (String) -> Pair<Bitmap, DocumentQuad>?,
  onApply: (DocumentQuad) -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var bitmap by remember { mutableStateOf<Bitmap?>(null) }
  var quad by remember { mutableStateOf(DocumentQuad.FULL) }
  var quality by remember { mutableStateOf<QualityMetrics?>(null) }
  var boxSize by remember { mutableStateOf(IntSize.Zero) }
  var draggingIndex by remember { mutableIntStateOf(-1) }

  LaunchedEffect(pageId) {
    val loaded = loadSource(pageId)
    if (loaded != null) {
      bitmap = loaded.first
      quad = loaded.second
      quality = withContext(Dispatchers.Default) {
        DocumentEdgeDetector.evaluateQuality(loaded.first)
      }
    }
  }

  val isValid = remember(quad) { DocumentEdgeDetector.isValidConvexQuad(quad) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(Color(0xFF0E1414))
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    // Top bar
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("crop_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
      }
      Text("Crop & Perspective", style = MaterialTheme.typography.titleLarge, color = Color.White)
      Spacer(modifier = Modifier.size(48.dp))
    }

    val warn = when {
      !isValid -> "Invalid polygon — corners must not cross. Drag handles outward."
      quality?.warningMessage != null -> quality?.warningMessage
      else -> null
    }
    if (warn != null) {
      NoticeBanner(
        text = warn,
        isWarning = true,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
      )
    }

    // Canvas workspace
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(16.dp),
      contentAlignment = Alignment.Center,
    ) {
      val bmp = bitmap
      if (bmp == null) {
        CircularProgressIndicator(color = Color(0xFF6DD5CE))
      } else {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it },
          contentAlignment = Alignment.Center,
        ) {
          // Compute rendered image rect preserving aspect ratio (ContentScale.Fit)
          val imgRect = remember(bmp, boxSize) {
            if (boxSize.width == 0 || boxSize.height == 0) {
              Triple(0f, 0f, Offset(1f, 1f))
            } else {
              val bw = bmp.width.toFloat(); val bh = bmp.height.toFloat()
              val sw = boxSize.width.toFloat(); val sh = boxSize.height.toFloat()
              val scale = minOf(sw / bw, sh / bh)
              val dw = bw * scale; val dh = bh * scale
              Triple((sw - dw) / 2f, (sh - dh) / 2f, Offset(dw, dh))
            }
          }
          val left = imgRect.first
          val top = imgRect.second
          val dw = imgRect.third.x
          val dh = imgRect.third.y

          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Document to crop",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
          )

          Canvas(
            modifier = Modifier
              .fillMaxSize()
              .pointerInput(quad, boxSize, bmp) {
                detectDragGestures(
                  onDragStart = { start ->
                    val pts = quad.asList().map { Offset(left + it.x * dw, top + it.y * dh) }
                    val nearest = pts.indices.minByOrNull { hypot(pts[it].x - start.x, pts[it].y - start.y) } ?: -1
                    draggingIndex = if (nearest >= 0 && hypot(pts[nearest].x - start.x, pts[nearest].y - start.y) < 96f) {
                      nearest
                    } else -1
                  },
                  onDragEnd = { draggingIndex = -1 },
                  onDragCancel = { draggingIndex = -1 },
                  onDrag = { change, _ ->
                    if (draggingIndex in 0..3 && dw > 1f && dh > 1f) {
                      change.consume()
                      val nx = ((change.position.x - left) / dw).coerceIn(0.01f, 0.99f)
                      val ny = ((change.position.y - top) / dh).coerceIn(0.01f, 0.99f)
                      val list = quad.asList().toMutableList()
                      list[draggingIndex] = NormPoint(nx, ny)
                      quad = DocumentQuad.fromList(list)
                    }
                  },
                )
              },
          ) {
            val pts = quad.asList().map { Offset(left + it.x * dw, top + it.y * dh) }
            val lineColor = if (isValid) Color(0xFFF5B06C) else Color(0xFFF29B9A)
            val fillColor = if (isValid) Color(0x286DD5CE) else Color(0x38A62C2B)
            val path = Path().apply {
              moveTo(pts[0].x, pts[0].y)
              for (i in 1 until 4) lineTo(pts[i].x, pts[i].y)
              close()
            }
            drawPath(path, color = fillColor)
            drawPath(path, color = lineColor, style = Stroke(width = 2.5.dp.toPx()))
            pts.forEachIndexed { idx, p ->
              val isActive = idx == draggingIndex
              drawCircle(Color.White, radius = if (isActive) 15.dp.toPx() else 12.dp.toPx(), center = p)
              drawCircle(lineColor, radius = if (isActive) 11.dp.toPx() else 8.5.dp.toPx(), center = p)
            }
          }
        }
      }
    }

    // Bottom toolbar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      OutlinedButton(
        onClick = {
          val bmp = bitmap ?: return@OutlinedButton
          quad = DocumentEdgeDetector.detectQuad(bmp)
        },
        modifier = Modifier.weight(1f).height(48.dp).testTag("crop_autodetect_button"),
      ) {
        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
        Spacer(modifier = Modifier.size(5.dp))
        Text("Auto", color = Color.White)
      }
      OutlinedButton(
        onClick = { quad = DocumentQuad.FULL },
        modifier = Modifier.weight(1f).height(48.dp).testTag("crop_reset_button"),
      ) {
        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
        Spacer(modifier = Modifier.size(5.dp))
        Text("Full", color = Color.White)
      }
      Button(
        onClick = { onApply(DocumentEdgeDetector.orderCornersAroundCentroid(quad.asList())) },
        enabled = isValid && bitmap != null,
        modifier = Modifier.weight(1.4f).height(48.dp).testTag("crop_apply_button"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.size(6.dp))
        Text("Rectify")
      }
    }
  }
}
