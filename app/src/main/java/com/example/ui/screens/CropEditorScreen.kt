package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.core.model.DocumentQuad
import com.example.core.model.IdCardSpec
import com.example.core.model.NormPoint
import com.example.engine.scan.DocumentEdgeDetector
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianNav
import com.example.ui.theme.OrangePrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun CropEditorScreen(
  pageId: String,
  title: String = "Crop page",
  pageIndexLabel: String = "Page 1 of 1",
  detectionMode: DocumentEdgeDetector.DetectionMode = DocumentEdgeDetector.DetectionMode.DOCUMENT,
  loadSource: suspend (String) -> Pair<Bitmap, DocumentQuad?>?,
  onApply: (DocumentQuad, Int) -> Unit,
  onGoToFilter: ((DocumentQuad, Int) -> Unit)? = null,
  onRetake: (() -> Unit)? = null,
  onDelete: (() -> Unit)? = null,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val grabRadiusPx = remember(density) { with(density) { 56.dp.toPx() } }
  val edgeGrabRadiusPx = remember(density) { with(density) { 28.dp.toPx() } }

  var bitmap by remember { mutableStateOf<Bitmap?>(null) }
  var snapMap by remember { mutableStateOf<DocumentEdgeDetector.EdgeSnapMap?>(null) }
  var magneticSnapEnabled by remember { mutableStateOf(true) }
  var isSnapped by remember { mutableStateOf(false) }
  var quad by remember { mutableStateOf(defaultInsetQuad(detectionMode, 1f, 1f)) }
  var boxSize by remember { mutableStateOf(IntSize.Zero) }
  var draggingIndex by remember { mutableIntStateOf(-1) }
  var isDetecting by remember { mutableStateOf(false) }
  var rotationDeg by remember { mutableIntStateOf(0) }
  var helperHint by remember { mutableStateOf("Drag dots near borders — magnet snaps to edges") }

  // Build fast magnetic edge/color-jump snap map once per loaded or rotated bitmap
  LaunchedEffect(bitmap) {
    val bmp = bitmap ?: return@LaunchedEffect
    snapMap = withContext(Dispatchers.Default) {
      DocumentEdgeDetector.buildEdgeSnapMap(bmp)
    }
  }

  fun runAutoDetect(targetBmp: Bitmap) {
    isDetecting = true
    helperHint = if (detectionMode == DocumentEdgeDetector.DetectionMode.ID_CARD) {
      "Analyzing ID borders at high precision…"
    } else {
      "Analyzing page borders at high precision…"
    }
    scope.launch {
      val result = withContext(Dispatchers.Default) {
        val detected = DocumentEdgeDetector.detectQuadOrNull(targetBmp, detectionMode)
        if (detected != null && detectionMode == DocumentEdgeDetector.DetectionMode.ID_CARD) {
          val polished = DocumentEdgeDetector.refineIdCardQuadOrKeep(targetBmp, detected.quad)
          detected.copy(quad = polished)
        } else {
          detected
        }
      }
      if (result != null) {
        quad = result.quad
        helperHint = if (detectionMode == DocumentEdgeDetector.DetectionMode.ID_CARD) {
          "ID borders detected & refined (${(result.confidence * 100).roundToInt()}%) — verify corners"
        } else {
          "Borders detected (${(result.confidence * 100).roundToInt()}%) — adjust if needed"
        }
      } else {
        val ratio = targetBmp.width.toFloat() / targetBmp.height.coerceAtLeast(1)
        quad = defaultInsetQuad(detectionMode, ratio, 1f)
        helperHint = "No clear border found — drag the dots to the corners"
      }
      isDetecting = false
    }
  }

  LaunchedEffect(pageId) {
    val loaded = loadSource(pageId)
    if (loaded != null) {
      val bmp = loaded.first
      bitmap = bmp
      rotationDeg = 0
      val savedQuad = loaded.second
      if (savedQuad != null && savedQuad != DocumentQuad.FULL && DocumentEdgeDetector.isValidConvexQuad(savedQuad)) {
        quad = savedQuad
        helperHint = "Drag the dots to refine the corners"
      } else {
        runAutoDetect(bmp)
      }
    }
  }

  val isValid = remember(quad) { DocumentEdgeDetector.isValidConvexQuad(quad) }

  fun rotateBitmapLocal(degrees: Float) {
    val bmp = bitmap ?: return
    val m = Matrix().apply { postRotate(degrees) }
    val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    bitmap = rotated
    rotationDeg = ((rotationDeg + degrees.roundToInt()) % 360 + 360) % 360
    quad = DocumentEdgeDetector.orderCornersAroundCentroid(
      quad.asList().map { pt ->
        if (degrees > 0f) NormPoint(1f - pt.y, pt.x) else NormPoint(pt.y, 1f - pt.x)
      }
    )
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(ObsidianBg)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    // Top bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("crop_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        Text(pageIndexLabel, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
      }
      IconButton(onClick = {}, enabled = false) {
        Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = Color.White.copy(alpha = 0.35f))
      }
      IconButton(onClick = {}, enabled = false) {
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.35f))
      }
      Surface(
        onClick = { onApply(DocumentEdgeDetector.orderCornersAroundCentroid(quad.asList()), rotationDeg) },
        enabled = isValid && bitmap != null && !isDetecting,
        shape = RoundedCornerShape(14.dp),
        color = if (isValid && bitmap != null && !isDetecting) OrangePrimary else Color.Gray.copy(alpha = 0.4f),
        modifier = Modifier
          .size(48.dp)
          .testTag("crop_apply_button"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.Check, contentDescription = "Apply crop", tint = Color.White)
        }
      }
    }

    // Center Image + Exact Fitted Quad Overlay + Live Magnifier Loupe
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 8.dp)
        .onSizeChanged { boxSize = it },
      contentAlignment = Alignment.Center,
    ) {
      val bmp = bitmap
      if (bmp == null) {
        CircularProgressIndicator(color = OrangePrimary)
      } else {
        // Compute exact displayed image rectangle inside Box for ContentScale.Fit
        val imgRect = remember(bmp, boxSize) {
          if (boxSize.width == 0 || boxSize.height == 0) {
            floatArrayOf(0f, 0f, 1f, 1f)
          } else {
            val bw = bmp.width.toFloat(); val bh = bmp.height.toFloat()
            val sw = boxSize.width.toFloat(); val sh = boxSize.height.toFloat()
            val scale = minOf(sw / bw, sh / bh)
            val dw = bw * scale; val dh = bh * scale
            floatArrayOf((sw - dw) / 2f, (sh - dh) / 2f, dw, dh)
          }
        }
        val left = imgRect[0]; val top = imgRect[1]; val dw = imgRect[2]; val dh = imgRect[3]

        Image(
          bitmap = bmp.asImageBitmap(),
          contentDescription = "Document to crop",
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize(),
        )

        val imgBmp = remember(bmp) { bmp.asImageBitmap() }
        val currentQuad by rememberUpdatedState(quad)
        val currentRect by rememberUpdatedState(imgRect)
        val currentSnapMap by rememberUpdatedState(snapMap)
        val currentMagnet by rememberUpdatedState(magneticSnapEnabled)
        val snapGreen = Color(0xFF22C55E)

        Canvas(
          modifier = Modifier
            .fillMaxSize()
            .pointerInput(bmp, grabRadiusPx, edgeGrabRadiusPx) {
              awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val r = currentRect
                val l = r[0]; val t = r[1]; val w = r[2]; val h = r[3]
                if (w <= 1f || h <= 1f) return@awaitEachGesture

                val startList = currentQuad.asList()
                val screenPts = startList.map { Offset(l + it.x * w, t + it.y * h) }

                // 1. Check nearest corner first (generous 56dp grab radius)
                var bestCorner = -1
                var bestCornerDist = Float.MAX_VALUE
                for (i in 0..3) {
                  val d = hypot(screenPts[i].x - down.position.x, screenPts[i].y - down.position.y)
                  if (d < bestCornerDist) {
                    bestCornerDist = d
                    bestCorner = i
                  }
                }

                if (bestCorner >= 0 && bestCornerDist <= grabRadiusPx) {
                  // Record exact offset between corner center and finger touchdown -> ZERO jump!
                  val grabOffset = Offset(
                    screenPts[bestCorner].x - down.position.x,
                    screenPts[bestCorner].y - down.position.y,
                  )
                  draggingIndex = bestCorner
                  isSnapped = false
                  down.consume()

                  drag(down.id) { change ->
                    change.consume()
                    val targetX = change.position.x + grabOffset.x
                    val targetY = change.position.y + grabOffset.y
                    val rawX = ((targetX - l) / w).coerceIn(0.004f, 0.996f)
                    val rawY = ((targetY - t) / h).coerceIn(0.004f, 0.996f)
                    val map = currentSnapMap
                    val (finalPt, didSnap) = if (currentMagnet && map != null) {
                      map.snapCorner(rawX, rawY, radiusNorm = 0.036f)
                    } else {
                      NormPoint(rawX, rawY) to false
                    }
                    isSnapped = didSnap
                    val updated = currentQuad.asList().toMutableList()
                    updated[bestCorner] = finalPt
                    quad = DocumentQuad.fromList(updated)
                  }
                  draggingIndex = -1
                  isSnapped = false
                } else {
                  // 2. Check nearest edge midpoint -> slide whole side smoothly with magnetic border lock!
                  var bestEdge = -1
                  var bestEdgeDist = Float.MAX_VALUE
                  for (i in 0..3) {
                    val a = screenPts[i]
                    val b = screenPts[(i + 1) % 4]
                    val d = pointToSegmentDistance(down.position, a, b)
                    if (d < bestEdgeDist) {
                      bestEdgeDist = d
                      bestEdge = i
                    }
                  }
                  if (bestEdge >= 0 && bestEdgeDist <= edgeGrabRadiusPx) {
                    val anchorPos = down.position
                    val pA0 = startList[bestEdge]
                    val pB0 = startList[(bestEdge + 1) % 4]
                    isSnapped = false
                    down.consume()
                    drag(down.id) { change ->
                      change.consume()
                      val dxNorm = (change.position.x - anchorPos.x) / w
                      val dyNorm = (change.position.y - anchorPos.y) / h
                      val rawA = NormPoint(
                        (pA0.x + dxNorm).coerceIn(0.004f, 0.996f),
                        (pA0.y + dyNorm).coerceIn(0.004f, 0.996f),
                      )
                      val rawB = NormPoint(
                        (pB0.x + dxNorm).coerceIn(0.004f, 0.996f),
                        (pB0.y + dyNorm).coerceIn(0.004f, 0.996f),
                      )
                      val map = currentSnapMap
                      val (finalA, finalB, didSnap) = if (currentMagnet && map != null) {
                        map.snapEdge(rawA, rawB, searchNorm = 0.030f)
                      } else {
                        Triple(rawA, rawB, false)
                      }
                      isSnapped = didSnap
                      val updated = currentQuad.asList().toMutableList()
                      updated[bestEdge] = finalA
                      updated[(bestEdge + 1) % 4] = finalB
                      quad = DocumentQuad.fromList(updated)
                    }
                    isSnapped = false
                  }
                }
              }
            },
        ) {
          val pts = quad.asList().map { Offset(left + it.x * dw, top + it.y * dh) }
          val strokeColor = when {
            !isValid -> Color(0xFFFF5252)
            isSnapped -> snapGreen
            else -> OrangePrimary
          }

          // Dim exterior outside polygon
          val outer = Path().apply {
            addRect(androidx.compose.ui.geometry.Rect(left, top, left + dw, top + dh))
            val inner = Path().apply {
              moveTo(pts[0].x, pts[0].y)
              for (i in 1..3) lineTo(pts[i].x, pts[i].y)
              close()
            }
            op(this, inner, PathOperation.Difference)
          }
          drawPath(outer, color = Color.Black.copy(alpha = 0.44f))

          // Bold vivid quad border (turns emerald green when magnetically snapped to real border!)
          val poly = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1..3) lineTo(pts[i].x, pts[i].y)
            close()
          }
          drawPath(poly, color = strokeColor, style = Stroke(width = 3.5.dp.toPx()))

          // Translucent circle corner dots + crisp inner dot
          pts.forEachIndexed { idx, p ->
            val active = idx == draggingIndex
            val dotColor = if (active && isSnapped) snapGreen else strokeColor
            drawCircle(
              color = dotColor.copy(alpha = if (active) 0.55f else 0.30f),
              radius = (if (active) 22.dp else 17.dp).toPx(),
              center = p,
            )
            drawCircle(
              color = dotColor,
              radius = (if (active) 22.dp else 17.dp).toPx(),
              center = p,
              style = Stroke(width = 3.dp.toPx()),
            )
            drawCircle(color = Color.White, radius = 3.5.dp.toPx(), center = p)
          }

          // Live circular magnifier loupe while dragging a corner
          if (draggingIndex in 0..3) {
            val activeNorm = quad.asList()[draggingIndex]
            val cornerScreen = pts[draggingIndex]
            val loupeRadius = 46.dp.toPx()
            val loupeCenter = Offset(
              x = (cornerScreen.x).coerceIn(loupeRadius + 12f, size.width - loupeRadius - 12f),
              y = if (cornerScreen.y > loupeRadius * 2.4f) cornerScreen.y - loupeRadius * 2.0f else cornerScreen.y + loupeRadius * 2.0f,
            )
            val cropSpanPx = (minOf(bmp.width, bmp.height) * 0.16f).roundToInt().coerceAtLeast(48)
            val srcCx = (activeNorm.x * bmp.width).roundToInt()
            val srcCy = (activeNorm.y * bmp.height).roundToInt()
            val srcLeft = (srcCx - cropSpanPx / 2).coerceIn(0, (bmp.width - cropSpanPx).coerceAtLeast(0))
            val srcTop = (srcCy - cropSpanPx / 2).coerceIn(0, (bmp.height - cropSpanPx).coerceAtLeast(0))

            val loupePath = Path().apply {
              addOval(
                androidx.compose.ui.geometry.Rect(
                  loupeCenter.x - loupeRadius, loupeCenter.y - loupeRadius,
                  loupeCenter.x + loupeRadius, loupeCenter.y + loupeRadius,
                )
              )
            }
            clipPath(loupePath) {
              drawImage(
                image = imgBmp,
                srcOffset = IntOffset(srcLeft, srcTop),
                srcSize = IntSize(cropSpanPx.coerceAtMost(bmp.width - srcLeft), cropSpanPx.coerceAtMost(bmp.height - srcTop)),
                dstOffset = IntOffset((loupeCenter.x - loupeRadius).roundToInt(), (loupeCenter.y - loupeRadius).roundToInt()),
                dstSize = IntSize((loupeRadius * 2).roundToInt(), (loupeRadius * 2).roundToInt()),
              )
            }
            drawCircle(color = OrangePrimary, radius = loupeRadius, center = loupeCenter, style = Stroke(width = 3.dp.toPx()))
            drawLine(OrangePrimary, Offset(loupeCenter.x - 14f, loupeCenter.y), Offset(loupeCenter.x + 14f, loupeCenter.y), strokeWidth = 2f)
            drawLine(OrangePrimary, Offset(loupeCenter.x, loupeCenter.y - 14f), Offset(loupeCenter.x, loupeCenter.y + 14f), strokeWidth = 2f)
          }
        }

        if (isDetecting) {
          CircularProgressIndicator(color = OrangePrimary, modifier = Modifier.size(36.dp))
        }
      }
    }

    // Helper caption
    Text(
      text = when {
        !isValid -> "Corners cannot cross — drag dots outward"
        isSnapped -> "Locked to border edge"
        else -> helperHint
      },
      style = MaterialTheme.typography.bodySmall,
      color = when {
        !isValid -> Color(0xFFFF6B6B)
        isSnapped -> Color(0xFF22C55E)
        else -> Color.White.copy(alpha = 0.78f)
      },
      modifier = Modifier
        .align(Alignment.CenterHorizontally)
        .padding(horizontal = 16.dp, vertical = 8.dp),
    )

    // 5 Quick Crop Action Row: Auto | Magnet | Full | Rotate left | Rotate right
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
      EditorActionItem(
        icon = Icons.Rounded.AutoFixHigh,
        label = "Auto",
        tint = Color.White,
        testTag = "crop_autodetect_button",
      ) {
        val bmp = bitmap ?: return@EditorActionItem
        if (!isDetecting) runAutoDetect(bmp)
      }
      EditorActionItem(
        icon = Icons.Rounded.MyLocation,
        label = "Magnet",
        tint = if (magneticSnapEnabled) OrangePrimary else Color.White.copy(alpha = 0.55f),
        testTag = "crop_magnet_toggle",
      ) {
        magneticSnapEnabled = !magneticSnapEnabled
        helperHint = if (magneticSnapEnabled) {
          "Edge magnet ON — dots snap near borders"
        } else {
          "Edge magnet OFF — free manual placement"
        }
      }
      EditorActionItem(
        icon = Icons.Rounded.Fullscreen,
        label = "Full",
        tint = Color.White,
        testTag = "crop_reset_button",
      ) {
        quad = DocumentQuad(
          NormPoint(0.01f, 0.01f), NormPoint(0.99f, 0.01f),
          NormPoint(0.99f, 0.99f), NormPoint(0.01f, 0.99f),
        )
        helperHint = "Full image selected"
      }
      EditorActionItem(
        icon = Icons.AutoMirrored.Rounded.RotateLeft,
        label = "Left",
        tint = Color.White,
        testTag = "crop_rotate_left",
      ) { rotateBitmapLocal(-90f) }
      EditorActionItem(
        icon = Icons.AutoMirrored.Rounded.RotateRight,
        label = "Right",
        tint = Color.White,
        testTag = "crop_rotate_right",
      ) { rotateBitmapLocal(90f) }
    }

    // Bottom 5-icon tool dock
    EditorBottomDock(
      activeTab = "crop",
      onCrop = {},
      onFilter = {
        val ordered = DocumentEdgeDetector.orderCornersAroundCentroid(quad.asList())
        if (onGoToFilter != null) onGoToFilter(ordered, rotationDeg)
        else onApply(ordered, rotationDeg)
      },
      onRotate = { rotateBitmapLocal(90f) },
      onRetake = onRetake ?: onBack,
      onDelete = onDelete ?: onBack,
    )
  }
}

private fun pointToSegmentDistance(p: Offset, a: Offset, b: Offset): Float {
  val vx = b.x - a.x
  val vy = b.y - a.y
  val lenSq = vx * vx + vy * vy
  if (lenSq < 1e-4f) return hypot(p.x - a.x, p.y - a.y)
  val t = (((p.x - a.x) * vx + (p.y - a.y) * vy) / lenSq).coerceIn(0f, 1f)
  return hypot(p.x - (a.x + t * vx), p.y - (a.y + t * vy))
}

private fun defaultInsetQuad(
  mode: DocumentEdgeDetector.DetectionMode,
  imgW: Float,
  imgH: Float,
): DocumentQuad {
  if (mode == DocumentEdgeDetector.DetectionMode.ID_CARD) {
    val imgRatio = (imgW / imgH.coerceAtLeast(0.01f)).coerceAtLeast(0.2f)
    val idRatio = IdCardSpec.ID1_ASPECT_RATIO.toFloat()
    val wFrac: Float
    val hFrac: Float
    if (imgRatio >= idRatio) {
      hFrac = 0.62f
      wFrac = (hFrac * idRatio / imgRatio).coerceAtMost(0.86f)
    } else {
      wFrac = 0.82f
      hFrac = (wFrac * imgRatio / idRatio).coerceAtMost(0.76f)
    }
    val x0 = (1f - wFrac) / 2f
    val y0 = (1f - hFrac) / 2f
    return DocumentQuad(
      NormPoint(x0, y0), NormPoint(x0 + wFrac, y0),
      NormPoint(x0 + wFrac, y0 + hFrac), NormPoint(x0, y0 + hFrac),
    )
  }
  return DocumentQuad(
    NormPoint(0.06f, 0.06f), NormPoint(0.94f, 0.06f),
    NormPoint(0.94f, 0.94f), NormPoint(0.06f, 0.94f),
  )
}

@Composable
fun EditorActionItem(
  icon: ImageVector,
  label: String,
  tint: Color,
  testTag: String = "",
  onClick: () -> Unit,
) {
  Column(
    modifier = Modifier
      .clip(RoundedCornerShape(10.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 6.dp)
      .let { if (testTag.isNotEmpty()) it.testTag(testTag) else it },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
    Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
  }
}

@Composable
fun EditorBottomDock(
  activeTab: String,
  onCrop: () -> Unit,
  onFilter: () -> Unit,
  onRotate: () -> Unit,
  onRetake: () -> Unit,
  onDelete: () -> Unit,
) {
  Surface(color = ObsidianNav) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 8.dp, horizontal = 8.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
      EditorActionItem(
        icon = Icons.Rounded.Crop,
        label = "Crop",
        tint = if (activeTab == "crop") OrangePrimary else Color.White.copy(alpha = 0.68f),
        testTag = "dock_crop",
        onClick = onCrop,
      )
      EditorActionItem(
        icon = Icons.Rounded.Palette,
        label = "Filter",
        tint = if (activeTab == "filter") OrangePrimary else Color.White.copy(alpha = 0.68f),
        testTag = "dock_filter",
        onClick = onFilter,
      )
      EditorActionItem(
        icon = Icons.Rounded.Refresh,
        label = "Rotate",
        tint = Color.White.copy(alpha = 0.68f),
        testTag = "dock_rotate",
        onClick = onRotate,
      )
      EditorActionItem(
        icon = Icons.Rounded.CameraAlt,
        label = "Retake",
        tint = Color.White.copy(alpha = 0.68f),
        testTag = "dock_retake",
        onClick = onRetake,
      )
      EditorActionItem(
        icon = Icons.Rounded.DeleteOutline,
        label = "Delete",
        tint = Color.White.copy(alpha = 0.68f),
        testTag = "dock_delete",
        onClick = onDelete,
      )
    }
  }
}
