package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.core.model.DocumentQuad
import com.example.core.model.NormPoint
import com.example.engine.scan.DocumentEdgeDetector
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianNav
import com.example.ui.theme.OrangePrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun CropEditorScreen(
  pageId: String,
  pageIndexLabel: String = "Page 1 of 1",
  loadSource: suspend (String) -> Pair<Bitmap, DocumentQuad>?,
  onApply: (DocumentQuad) -> Unit,
  onGoToFilter: (() -> Unit)? = null,
  onRetake: (() -> Unit)? = null,
  onDelete: (() -> Unit)? = null,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var bitmap by remember { mutableStateOf<Bitmap?>(null) }
  var quad by remember { mutableStateOf(DocumentQuad.FULL) }
  var boxSize by remember { mutableStateOf(IntSize.Zero) }
  var draggingIndex by remember { mutableIntStateOf(-1) }
  var isDetecting by remember { mutableStateOf(false) }

  LaunchedEffect(pageId) {
    val loaded = loadSource(pageId)
    if (loaded != null) {
      bitmap = loaded.first
      // Run OpenCV multi-strategy detector cleanly on background thread
      isDetecting = true
      val detected = withContext(Dispatchers.Default) {
        if (loaded.second == DocumentQuad.FULL) {
          DocumentEdgeDetector.detectQuad(loaded.first)
        } else loaded.second
      }
      quad = detected
      isDetecting = false
    }
  }

  val isValid = remember(quad) { DocumentEdgeDetector.isValidConvexQuad(quad) }

  fun rotateBitmapLocal(degrees: Float) {
    val bmp = bitmap ?: return
    val m = Matrix().apply { postRotate(degrees) }
    val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    bitmap = rotated
    // Transform normalized quad corners along with rotation
    quad = DocumentQuad.fromList(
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
    // Top bar matching Screenshot 6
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
        Text("Crop page", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        Text(pageIndexLabel, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
      }
      IconButton(onClick = {}, enabled = false) {
        Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = Color.White.copy(alpha = 0.35f))
      }
      IconButton(onClick = {}, enabled = false) {
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.35f))
      }
      Surface(
        onClick = { onApply(DocumentEdgeDetector.orderCornersAroundCentroid(quad.asList())) },
        enabled = isValid && bitmap != null,
        shape = RoundedCornerShape(14.dp),
        color = if (isValid && bitmap != null) OrangePrimary else Color.Gray.copy(alpha = 0.4f),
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

        Canvas(
          modifier = Modifier
            .fillMaxSize()
            .pointerInput(quad, boxSize, bmp) {
              detectDragGestures(
                onDragStart = { start ->
                  val pts = quad.asList().map { Offset(left + it.x * dw, top + it.y * dh) }
                  val nearest = pts.indices.minByOrNull { hypot(pts[it].x - start.x, pts[it].y - start.y) } ?: -1
                  draggingIndex = if (nearest >= 0 && hypot(pts[nearest].x - start.x, pts[nearest].y - start.y) < 110f) {
                    nearest
                  } else -1
                },
                onDragEnd = { draggingIndex = -1 },
                onDragCancel = { draggingIndex = -1 },
                onDrag = { change, _ ->
                  if (draggingIndex in 0..3 && dw > 1f && dh > 1f) {
                    change.consume()
                    val nx = ((change.position.x - left) / dw).coerceIn(0.005f, 0.995f)
                    val ny = ((change.position.y - top) / dh).coerceIn(0.005f, 0.995f)
                    val list = quad.asList().toMutableList()
                    list[draggingIndex] = NormPoint(nx, ny)
                    quad = DocumentQuad.fromList(list)
                  }
                },
              )
            },
        ) {
          val pts = quad.asList().map { Offset(left + it.x * dw, top + it.y * dh) }
          val strokeColor = if (isValid) OrangePrimary else Color(0xFFFF5252)

          // Dim exterior outside polygon
          val outer = Path().apply {
            addRect(androidx.compose.ui.geometry.Rect(left, top, left + dw, top + dh))
            val inner = Path().apply {
              moveTo(pts[0].x, pts[0].y)
              for (i in 1..3) lineTo(pts[i].x, pts[i].y)
              close()
            }
            op(this, inner, androidx.compose.ui.graphics.PathOperation.Difference)
          }
          drawPath(outer, color = Color.Black.copy(alpha = 0.42f))

          // Bold vivid orange quad border
          val poly = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1..3) lineTo(pts[i].x, pts[i].y)
            close()
          }
          drawPath(poly, color = strokeColor, style = Stroke(width = 3.5.dp.toPx()))

          // Translucent orange circle corner dots matching Screenshot 6
          pts.forEachIndexed { idx, p ->
            val active = idx == draggingIndex
            drawCircle(
              color = strokeColor.copy(alpha = if (active) 0.55f else 0.35f),
              radius = (if (active) 22.dp else 17.dp).toPx(),
              center = p,
            )
            drawCircle(
              color = strokeColor,
              radius = (if (active) 22.dp else 17.dp).toPx(),
              center = p,
              style = Stroke(width = 3.dp.toPx()),
            )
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
            // Crosshair + border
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
      text = if (isValid) "Drag the dots to the paper corners" else "Corners cannot cross — drag dots outward",
      style = MaterialTheme.typography.bodySmall,
      color = if (isValid) Color.White.copy(alpha = 0.72f) else Color(0xFFFF6B6B),
      modifier = Modifier
        .align(Alignment.CenterHorizontally)
        .padding(vertical = 8.dp),
    )

    // 4 Quick Crop Action Row: Auto | Full image | Rotate left | Rotate right
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
      EditorActionItem(
        icon = Icons.Rounded.AutoFixHigh,
        label = "Auto",
        tint = Color.White,
        testTag = "crop_autodetect_button",
      ) {
        val bmp = bitmap ?: return@EditorActionItem
        quad = DocumentEdgeDetector.detectQuad(bmp)
      }
      EditorActionItem(
        icon = Icons.Rounded.Fullscreen,
        label = "Full image",
        tint = Color.White,
        testTag = "crop_reset_button",
      ) {
        quad = DocumentQuad(
          NormPoint(0.01f, 0.01f), NormPoint(0.99f, 0.01f),
          NormPoint(0.99f, 0.99f), NormPoint(0.01f, 0.99f),
        )
      }
      EditorActionItem(
        icon = Icons.AutoMirrored.Rounded.RotateLeft,
        label = "Rotate left",
        tint = Color.White,
        testTag = "crop_rotate_left",
      ) { rotateBitmapLocal(-90f) }
      EditorActionItem(
        icon = Icons.AutoMirrored.Rounded.RotateRight,
        label = "Rotate right",
        tint = Color.White,
        testTag = "crop_rotate_right",
      ) { rotateBitmapLocal(90f) }
    }

    // Bottom 5-icon tool dock (matches Screenshot 6)
    EditorBottomDock(
      activeTab = "crop",
      onCrop = {},
      onFilter = {
        onApply(DocumentEdgeDetector.orderCornersAroundCentroid(quad.asList()))
        onGoToFilter?.invoke()
      },
      onRotate = { rotateBitmapLocal(90f) },
      onRetake = onRetake ?: onBack,
      onDelete = onDelete ?: onBack,
    )
  }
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
