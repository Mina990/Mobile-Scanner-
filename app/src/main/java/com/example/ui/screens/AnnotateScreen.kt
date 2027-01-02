package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.PageEntity
import com.example.core.model.AnnotationTool
import com.example.core.model.BuiltInStamp
import com.example.core.model.NormPoint
import com.example.core.model.VectorAnnotation
import com.example.core.util.FitImageRect
import com.example.core.util.GeometryUtils
import com.example.core.util.JsonCodec
import com.example.ui.components.NoticeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private val SwatchColors = listOf(
  0xFF0D4F4F, // Slate Teal ink
  0xFF141B1B, // Charcoal black
  0xFFA62C2B, // Crimson
  0xFFC96A1B, // Signal Amber
  0xFF1E6B4C, // Archival Green
  0xFFE5C12A, // Highlighter Yellow
)

@Composable
fun AnnotateScreen(
  page: PageEntity?,
  onSaveEditable: (List<VectorAnnotation>) -> Unit,
  onExportFlattened: (List<VectorAnnotation>, Boolean) -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val annotations = remember(page?.id) {
    mutableStateListOf<VectorAnnotation>().apply {
      addAll(JsonCodec.decodeAnnotations(page?.annotationsJson))
    }
  }
  val redoStack = remember(page?.id) { mutableStateListOf<VectorAnnotation>() }

  var selectedTool by remember { mutableStateOf(AnnotationTool.PEN) }
  var selectedColor by remember { mutableLongStateOf(0xFF0D4F4F) }
  var bitmap by remember(page?.id) { mutableStateOf<Bitmap?>(null) }
  var canvasSize by remember { mutableStateOf(IntSize.Zero) }

  // Active gesture preview
  val activePoints = remember { mutableStateListOf<NormPoint>() }
  var dragStart by remember { mutableStateOf<NormPoint?>(null) }
  var dragCurrent by remember { mutableStateOf<NormPoint?>(null) }

  // Dialogs
  var showNoteDialog by remember { mutableStateOf(false) }
  var pendingPoint by remember { mutableStateOf(NormPoint(0.5f, 0.5f)) }
  var showSignatureDialog by remember { mutableStateOf(false) }
  var showStampDialog by remember { mutableStateOf(false) }

  LaunchedEffect(page?.id, page?.processedPath, page?.originalPath) {
    val path = page?.processedPath?.takeIf { File(it).exists() } ?: page?.originalPath
    bitmap = withContext(Dispatchers.IO) {
      if (path.isNullOrBlank() || !File(path).exists()) return@withContext null
      val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(path, opts)
      var sample = 1
      while (maxOf(opts.outWidth, opts.outHeight) / sample > 1400) sample *= 2
      BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    // Top bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("annotate_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Text("Annotate & Sign", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
      IconButton(
        onClick = {
          if (annotations.isNotEmpty()) {
            redoStack.add(annotations.removeAt(annotations.lastIndex))
          }
        },
        enabled = annotations.isNotEmpty(),
        modifier = Modifier.testTag("annotate_undo_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
      }
      IconButton(
        onClick = {
          if (redoStack.isNotEmpty()) {
            annotations.add(redoStack.removeAt(redoStack.lastIndex))
          }
        },
        enabled = redoStack.isNotEmpty(),
        modifier = Modifier.testTag("annotate_redo_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
      }
      IconButton(
        onClick = {
          annotations.clear()
          redoStack.clear()
        },
        enabled = annotations.isNotEmpty(),
        modifier = Modifier.testTag("annotate_clear_button"),
      ) {
        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear annotations")
      }
    }

    NoticeBanner(
      text = stringResource(R.string.signature_disclosure),
      isWarning = false,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    )

    // Tool selector chips
    LazyRow(
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      items(AnnotationTool.entries) { tool ->
        FilterChip(
          selected = selectedTool == tool,
          onClick = {
            selectedTool = tool
            when (tool) {
              AnnotationTool.NOTE -> {
                pendingPoint = NormPoint(0.5f, 0.35f)
                showNoteDialog = true
              }
              AnnotationTool.SIGNATURE -> showSignatureDialog = true
              AnnotationTool.STAMP -> showStampDialog = true
              else -> Unit
            }
          },
          label = { Text(tool.displayName, style = MaterialTheme.typography.labelMedium) },
          modifier = Modifier.testTag("annotate_tool_${tool.name.lowercase()}"),
        )
      }
    }

    // Color swatches
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Ink:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      SwatchColors.forEach { hex ->
        val selected = selectedColor == hex
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(30.dp)
            .clip(CircleShape)
            .background(Color(hex))
            .border(
              width = if (selected) 3.dp else 1.dp,
              color = if (selected) MaterialTheme.colorScheme.onBackground else Color.White.copy(alpha = 0.7f),
              shape = CircleShape,
            )
            .clickable { selectedColor = hex }
            .testTag("annotate_color_${hex.toString(16)}"),
        )
      }
    }

    // Interactive drawing surface
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(12.dp)
        .clip(MaterialTheme.shapes.medium)
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .onSizeChanged { canvasSize = it },
      contentAlignment = Alignment.Center,
    ) {
      val bmp = bitmap
      val imgRect = remember(bmp, canvasSize) {
        if (bmp != null && canvasSize.width > 0 && canvasSize.height > 0) {
          GeometryUtils.computeFitImageRect(
            containerWidth = canvasSize.width.toFloat(),
            containerHeight = canvasSize.height.toFloat(),
            imageWidth = bmp.width.toFloat(),
            imageHeight = bmp.height.toFloat(),
          )
        } else {
          FitImageRect(0f, 0f, canvasSize.width.toFloat(), canvasSize.height.toFloat())
        }
      }
      val currentImgRect by rememberUpdatedState(imgRect)

      if (bmp != null) {
        Image(
          bitmap = bmp.asImageBitmap(),
          contentDescription = "Page being annotated",
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize(),
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxSize()
          .pointerInput(selectedTool, selectedColor, bmp != null) {
            if (selectedTool == AnnotationTool.NOTE || selectedTool == AnnotationTool.SIGNATURE || selectedTool == AnnotationTool.STAMP) {
              return@pointerInput
            }
            detectDragGestures(
              onDragStart = { offset ->
                val rect = currentImgRect
                if (!rect.isValid() || !rect.contains(offset.x, offset.y)) return@detectDragGestures
                val p = rect.toNormPoint(offset.x, offset.y)
                redoStack.clear()
                dragStart = p
                dragCurrent = p
                activePoints.clear()
                activePoints.add(p)
              },
              onDrag = { change, _ ->
                if (dragStart == null) return@detectDragGestures
                change.consume()
                val rect = currentImgRect
                if (!rect.isValid()) return@detectDragGestures
                val p = rect.toNormPoint(change.position.x, change.position.y)
                dragCurrent = p
                if (selectedTool == AnnotationTool.PEN || selectedTool == AnnotationTool.HIGHLIGHT) {
                  activePoints.add(p)
                }
              },
              onDragEnd = {
                val start = dragStart
                val end = dragCurrent
                if (start != null && end != null) {
                  val strokeW = if (selectedTool == AnnotationTool.HIGHLIGHT) 0.028f else 0.006f
                  val alpha = if (selectedTool == AnnotationTool.HIGHLIGHT) 0.35f else 1f
                  val ann = when (selectedTool) {
                    AnnotationTool.PEN, AnnotationTool.HIGHLIGHT -> VectorAnnotation(
                      id = UUID.randomUUID().toString(),
                      tool = selectedTool,
                      colorHex = selectedColor,
                      strokeWidthNorm = strokeW,
                      alpha = alpha,
                      points = activePoints.toList(),
                    )
                    AnnotationTool.LINE, AnnotationTool.UNDERLINE, AnnotationTool.STRIKETHROUGH -> VectorAnnotation(
                      id = UUID.randomUUID().toString(),
                      tool = selectedTool,
                      colorHex = selectedColor,
                      strokeWidthNorm = strokeW,
                      alpha = alpha,
                      points = listOf(start, end),
                    )
                    else -> VectorAnnotation(
                      id = UUID.randomUUID().toString(),
                      tool = selectedTool,
                      colorHex = selectedColor,
                      strokeWidthNorm = 0.006f,
                      alpha = 1f,
                      rectLeft = minOf(start.x, end.x),
                      rectTop = minOf(start.y, end.y),
                      rectRight = maxOf(start.x, end.x),
                      rectBottom = maxOf(start.y, end.y),
                    )
                  }
                  annotations.add(ann)
                }
                activePoints.clear()
                dragStart = null
                dragCurrent = null
              },
              onDragCancel = {
                activePoints.clear()
                dragStart = null
                dragCurrent = null
              },
            )
          },
      ) {
        val rect = if (bmp != null) {
          GeometryUtils.computeFitImageRect(size.width, size.height, bmp.width.toFloat(), bmp.height.toFloat())
        } else {
          FitImageRect(0f, 0f, size.width, size.height)
        }
        val left = rect.left
        val top = rect.top
        val w = rect.width
        val h = rect.height
        val refSize = maxOf(w, h)

        fun sx(nx: Float) = left + nx * w
        fun sy(ny: Float) = top + ny * h

        clipRect(left = left, top = top, right = rect.right, bottom = rect.bottom) {
          fun renderAnnotation(ann: VectorAnnotation) {
            val baseColor = Color(ann.colorHex).copy(alpha = ann.alpha)
            val strokePx = (ann.strokeWidthNorm * refSize).coerceAtLeast(2f)
            when (ann.tool) {
              AnnotationTool.PEN, AnnotationTool.HIGHLIGHT, AnnotationTool.SIGNATURE -> {
                if (ann.points.size >= 2) {
                  val path = Path().apply {
                    moveTo(sx(ann.points[0].x), sy(ann.points[0].y))
                    for (i in 1 until ann.points.size) {
                      lineTo(sx(ann.points[i].x), sy(ann.points[i].y))
                    }
                  }
                  drawPath(
                    path = path,
                    color = baseColor,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                  )
                } else if (!ann.text.isNullOrBlank()) {
                  val paint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = ann.colorHex.toInt()
                    textSize = refSize * 0.055f
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.ITALIC)
                  }
                  drawContext.canvas.nativeCanvas.drawText(
                    ann.text,
                    sx(ann.rectLeft.coerceIn(0.05f, 0.7f)),
                    sy(ann.rectTop.coerceIn(0.1f, 0.9f)),
                    paint,
                  )
                }
              }
              AnnotationTool.LINE, AnnotationTool.UNDERLINE, AnnotationTool.STRIKETHROUGH -> {
                if (ann.points.size >= 2) {
                  drawLine(
                    color = baseColor,
                    start = Offset(sx(ann.points.first().x), sy(ann.points.first().y)),
                    end = Offset(sx(ann.points.last().x), sy(ann.points.last().y)),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                  )
                }
              }
              AnnotationTool.RECTANGLE -> {
                drawRect(
                  color = baseColor,
                  topLeft = Offset(sx(ann.rectLeft), sy(ann.rectTop)),
                  size = Size((ann.rectRight - ann.rectLeft) * w, (ann.rectBottom - ann.rectTop) * h),
                  style = Stroke(width = strokePx),
                )
              }
              AnnotationTool.CIRCLE -> {
                drawOval(
                  color = baseColor,
                  topLeft = Offset(sx(ann.rectLeft), sy(ann.rectTop)),
                  size = Size((ann.rectRight - ann.rectLeft) * w, (ann.rectBottom - ann.rectTop) * h),
                  style = Stroke(width = strokePx),
                )
              }
              AnnotationTool.NOTE -> {
                val text = ann.text.orEmpty()
                if (text.isNotBlank()) {
                  val x = sx(ann.rectLeft)
                  val y = sy(ann.rectTop)
                  val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = ann.colorHex.toInt()
                    textSize = (refSize * 0.026f).coerceAtLeast(16f)
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                  }
                  val pad = textPaint.textSize * 0.4f
                  val tw = textPaint.measureText(text)
                  val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb(220, 255, 249, 210)
                    style = android.graphics.Paint.Style.FILL
                  }
                  drawContext.canvas.nativeCanvas.drawRoundRect(
                    android.graphics.RectF(x - pad, y - textPaint.textSize - pad, x + tw + pad, y + pad * 0.8f),
                    10f, 10f, bgPaint,
                  )
                  drawContext.canvas.nativeCanvas.drawText(text, x, y, textPaint)
                }
              }
              AnnotationTool.STAMP -> {
                val label = ann.stampLabel.orEmpty()
                if (label.isNotBlank()) {
                  val x = sx(ann.rectLeft)
                  val y = sy(ann.rectTop)
                  val fontSize = (refSize * 0.036f).coerceAtLeast(18f)
                  val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = ann.colorHex.toInt()
                    alpha = 215
                    textSize = fontSize
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
                  }
                  val tw = textPaint.measureText(label)
                  val padX = fontSize * 0.6f
                  val padY = fontSize * 0.45f
                  val box = android.graphics.RectF(x, y, x + tw + padX * 2, y + fontSize + padY * 2)
                  val borderPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = ann.colorHex.toInt()
                    alpha = 215
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = (fontSize * 0.14f).coerceAtLeast(3f)
                  }
                  val nc = drawContext.canvas.nativeCanvas
                  nc.save()
                  nc.rotate(-10f, box.centerX(), box.centerY())
                  nc.drawRoundRect(box, 12f, 12f, borderPaint)
                  nc.drawText(label, box.left + padX, box.bottom - padY * 1.15f, textPaint)
                  nc.restore()
                }
              }
            }
          }

          annotations.forEach { renderAnnotation(it) }

          // Live drag preview
          val s = dragStart
          val c = dragCurrent
          if (s != null && c != null) {
            when (selectedTool) {
              AnnotationTool.PEN, AnnotationTool.HIGHLIGHT -> if (activePoints.size >= 2) {
                val path = Path().apply {
                  moveTo(sx(activePoints[0].x), sy(activePoints[0].y))
                  for (i in 1 until activePoints.size) lineTo(sx(activePoints[i].x), sy(activePoints[i].y))
                }
                drawPath(
                  path = path,
                  color = Color(selectedColor).copy(alpha = if (selectedTool == AnnotationTool.HIGHLIGHT) 0.35f else 1f),
                  style = Stroke(
                    width = ((if (selectedTool == AnnotationTool.HIGHLIGHT) 0.028f else 0.006f) * refSize).coerceAtLeast(2f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                  ),
                )
              }
              AnnotationTool.LINE, AnnotationTool.UNDERLINE, AnnotationTool.STRIKETHROUGH -> {
                drawLine(
                  color = Color(selectedColor),
                  start = Offset(sx(s.x), sy(s.y)),
                  end = Offset(sx(c.x), sy(c.y)),
                  strokeWidth = (0.006f * refSize).coerceAtLeast(2f),
                  cap = StrokeCap.Round,
                )
              }
              AnnotationTool.RECTANGLE -> drawRect(
                color = Color(selectedColor),
                topLeft = Offset(sx(minOf(s.x, c.x)), sy(minOf(s.y, c.y))),
                size = Size(kotlin.math.abs(c.x - s.x) * w, kotlin.math.abs(c.y - s.y) * h),
                style = Stroke(width = (0.006f * refSize).coerceAtLeast(2f)),
              )
              AnnotationTool.CIRCLE -> drawOval(
                color = Color(selectedColor),
                topLeft = Offset(sx(minOf(s.x, c.x)), sy(minOf(s.y, c.y))),
                size = Size(kotlin.math.abs(c.x - s.x) * w, kotlin.math.abs(c.y - s.y) * h),
                style = Stroke(width = (0.006f * refSize).coerceAtLeast(2f)),
              )
              else -> Unit
            }
          }
        }
      }
    }

    // Save modes bar: Editable Save vs Flattened PDF
    Surface(
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 4.dp,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = { onSaveEditable(annotations.toList()) },
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("annotate_save_editable"),
          ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Save Editable")
          }
          Button(
            onClick = { onExportFlattened(annotations.toList(), false) },
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("annotate_export_flat"),
          ) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Flatten PDF")
          }
          IconButton(
            onClick = { onExportFlattened(annotations.toList(), true) },
            modifier = Modifier
              .size(48.dp)
              .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
              .testTag("annotate_share_flat"),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = "Share flattened PDF")
          }
        }
      }
    }
  }

  if (showNoteDialog) {
    var noteText by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showNoteDialog = false },
      title = { Text("Add Text Note") },
      text = {
        OutlinedTextField(
          value = noteText,
          onValueChange = { noteText = it },
          label = { Text("Note text") },
          singleLine = false,
          maxLines = 3,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (noteText.isNotBlank()) {
              redoStack.clear()
              annotations.add(
                VectorAnnotation(
                  id = UUID.randomUUID().toString(),
                  tool = AnnotationTool.NOTE,
                  colorHex = selectedColor,
                  strokeWidthNorm = 0.005f,
                  alpha = 1f,
                  text = noteText.trim(),
                  rectLeft = pendingPoint.x,
                  rectTop = pendingPoint.y,
                )
              )
            }
            showNoteDialog = false
          },
        ) { Text("Add") }
      },
      dismissButton = { TextButton(onClick = { showNoteDialog = false }) { Text("Cancel") } },
    )
  }

  if (showSignatureDialog) {
    var typedName by remember { mutableStateOf("") }
    val sigPoints = remember { mutableStateListOf<NormPoint>() }
    AlertDialog(
      onDismissRequest = { showSignatureDialog = false },
      title = { Text("Visual Ink Signature") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            "Draw inside the box or enter a typed name. Stored as a visual overlay only (not PKI).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(110.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(Color.White)
              .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
          ) {
            Canvas(
              modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                  detectDragGestures(
                    onDragStart = { o ->
                      sigPoints.add(
                        NormPoint(
                          (0.15f + (o.x / size.width) * 0.7f).coerceIn(0.05f, 0.95f),
                          (0.72f + (o.y / size.height) * 0.16f).coerceIn(0.55f, 0.95f),
                        )
                      )
                    },
                    onDrag = { change, _ ->
                      change.consume()
                      sigPoints.add(
                        NormPoint(
                          (0.15f + (change.position.x / size.width) * 0.7f).coerceIn(0.05f, 0.95f),
                          (0.72f + (change.position.y / size.height) * 0.16f).coerceIn(0.55f, 0.95f),
                        )
                      )
                    },
                  )
                },
            ) {
              if (sigPoints.size >= 2) {
                val p = Path().apply {
                  moveTo((sigPoints[0].x - 0.15f) / 0.7f * size.width, (sigPoints[0].y - 0.72f) / 0.16f * size.height)
                  for (i in 1 until sigPoints.size) {
                    lineTo((sigPoints[i].x - 0.15f) / 0.7f * size.width, (sigPoints[i].y - 0.72f) / 0.16f * size.height)
                  }
                }
                drawPath(p, color = Color(selectedColor), style = Stroke(width = 5f, cap = StrokeCap.Round))
              }
            }
          }
          OutlinedTextField(
            value = typedName,
            onValueChange = { typedName = it },
            label = { Text("Or type signature name") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            redoStack.clear()
            if (sigPoints.size >= 2) {
              annotations.add(
                VectorAnnotation(
                  id = UUID.randomUUID().toString(),
                  tool = AnnotationTool.SIGNATURE,
                  colorHex = selectedColor,
                  strokeWidthNorm = 0.006f,
                  alpha = 1f,
                  points = sigPoints.toList(),
                )
              )
            } else if (typedName.isNotBlank()) {
              annotations.add(
                VectorAnnotation(
                  id = UUID.randomUUID().toString(),
                  tool = AnnotationTool.SIGNATURE,
                  colorHex = selectedColor,
                  strokeWidthNorm = 0.006f,
                  alpha = 1f,
                  text = typedName.trim(),
                  rectLeft = 0.2f,
                  rectTop = 0.84f,
                )
              )
            }
            showSignatureDialog = false
          },
          modifier = Modifier.testTag("signature_apply_button"),
        ) { Text("Place") }
      },
      dismissButton = { TextButton(onClick = { showSignatureDialog = false }) { Text("Cancel") } },
    )
  }

  if (showStampDialog) {
    AlertDialog(
      onDismissRequest = { showStampDialog = false },
      title = { Text("Insert Built-In Stamp") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          BuiltInStamp.entries.forEach { stamp ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = Color(stamp.colorHex).copy(alpha = 0.12f),
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  redoStack.clear()
                  annotations.add(
                    VectorAnnotation(
                      id = UUID.randomUUID().toString(),
                      tool = AnnotationTool.STAMP,
                      colorHex = stamp.colorHex,
                      strokeWidthNorm = 0.008f,
                      alpha = 1f,
                      stampLabel = stamp.label,
                      rectLeft = 0.3f,
                      rectTop = 0.22f,
                      rectRight = 0.7f,
                      rectBottom = 0.32f,
                    )
                  )
                  showStampDialog = false
                },
            ) {
              Text(
                text = stamp.label,
                style = MaterialTheme.typography.titleSmall,
                color = Color(stamp.colorHex),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
              )
            }
          }
        }
      },
      confirmButton = {},
      dismissButton = { TextButton(onClick = { showStampDialog = false }) { Text("Close") } },
    )
  }
}
