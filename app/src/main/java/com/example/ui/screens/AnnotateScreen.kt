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
          .pointerInput(selectedTool, selectedColor, canvasSize) {
            if (selectedTool == AnnotationTool.NOTE || selectedTool == AnnotationTool.SIGNATURE || selectedTool == AnnotationTool.STAMP) {
              return@pointerInput
            }
            detectDragGestures(
              onDragStart = { offset ->
                if (canvasSize.width == 0 || canvasSize.height == 0) return@detectDragGestures
                val p = NormPoint(
                  (offset.x / canvasSize.width).coerceIn(0f, 1f),
                  (offset.y / canvasSize.height).coerceIn(0f, 1f),
                )
                redoStack.clear()
                dragStart = p
                dragCurrent = p
                activePoints.clear()
                activePoints.add(p)
              },
              onDrag = { change, _ ->
                change.consume()
                if (canvasSize.width == 0 || canvasSize.height == 0) return@detectDragGestures
                val p = NormPoint(
                  (change.position.x / canvasSize.width).coerceIn(0f, 1f),
                  (change.position.y / canvasSize.height).coerceIn(0f, 1f),
                )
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
        val w = size.width
        val h = size.height

        fun renderAnnotation(ann: VectorAnnotation) {
          val baseColor = Color(ann.colorHex).copy(alpha = ann.alpha)
          val strokePx = (ann.strokeWidthNorm * w).coerceAtLeast(3f)
          when (ann.tool) {
            AnnotationTool.PEN, AnnotationTool.HIGHLIGHT, AnnotationTool.SIGNATURE -> {
              if (ann.points.size >= 2) {
                val path = Path().apply {
                  moveTo(ann.points[0].x * w, ann.points[0].y * h)
                  for (i in 1 until ann.points.size) {
                    lineTo(ann.points[i].x * w, ann.points[i].y * h)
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
                  textSize = w * 0.08f
                  typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.ITALIC)
                }
                drawContext.canvas.nativeCanvas.drawText(
                  ann.text,
                  ann.rectLeft.coerceIn(0.05f, 0.7f) * w,
                  ann.rectTop.coerceIn(0.1f, 0.9f) * h,
                  paint,
                )
              }
            }
            AnnotationTool.LINE, AnnotationTool.UNDERLINE, AnnotationTool.STRIKETHROUGH -> {
              if (ann.points.size >= 2) {
                drawLine(
                  color = baseColor,
                  start = Offset(ann.points.first().x * w, ann.points.first().y * h),
                  end = Offset(ann.points.last().x * w, ann.points.last().y * h),
                  strokeWidth = strokePx,
                  cap = StrokeCap.Round,
                )
              }
            }
            AnnotationTool.RECTANGLE -> {
              drawRect(
                color = baseColor,
                topLeft = Offset(ann.rectLeft * w, ann.rectTop * h),
                size = Size((ann.rectRight - ann.rectLeft) * w, (ann.rectBottom - ann.rectTop) * h),
                style = Stroke(width = strokePx),
              )
            }
            AnnotationTool.CIRCLE -> {
              drawOval(
                color = baseColor,
                topLeft = Offset(ann.rectLeft * w, ann.rectTop * h),
                size = Size((ann.rectRight - ann.rectLeft) * w, (ann.rectBottom - ann.rectTop) * h),
                style = Stroke(width = strokePx),
              )
            }
            AnnotationTool.NOTE -> {
              val paint = android.graphics.Paint().apply {
                isAntiAlias = true
                color = ann.colorHex.toInt()
                textSize = (w * 0.036f).coerceAtLeast(18f)
              }
              drawContext.canvas.nativeCanvas.drawText(
                ann.text.orEmpty(),
                ann.rectLeft * w,
                ann.rectTop * h,
                paint,
              )
            }
            AnnotationTool.STAMP -> {
              val label = ann.stampLabel ?: "APPROVED"
              val cx = ((ann.rectLeft + ann.rectRight) / 2f).let { if (it <= 0f) 0.5f else it } * w
              val cy = ((ann.rectTop + ann.rectBottom) / 2f).let { if (it <= 0f) 0.5f else it } * h
              val sw = w * 0.34f
              val sh = w * 0.11f
              drawRect(
                color = Color(ann.colorHex),
                topLeft = Offset(cx - sw / 2f, cy - sh / 2f),
                size = Size(sw, sh),
                style = Stroke(width = 5f),
              )
              val paint = android.graphics.Paint().apply {
                isAntiAlias = true
                color = ann.colorHex.toInt()
                textSize = (w * 0.044f).coerceAtLeast(20f)
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
              }
              drawContext.canvas.nativeCanvas.drawText(label, cx, cy + paint.textSize * 0.34f, paint)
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
                moveTo(activePoints[0].x * w, activePoints[0].y * h)
                for (i in 1 until activePoints.size) lineTo(activePoints[i].x * w, activePoints[i].y * h)
              }
              drawPath(
                path = path,
                color = Color(selectedColor).copy(alpha = if (selectedTool == AnnotationTool.HIGHLIGHT) 0.35f else 1f),
                style = Stroke(
                  width = ((if (selectedTool == AnnotationTool.HIGHLIGHT) 0.028f else 0.006f) * w).coerceAtLeast(3f),
                  cap = StrokeCap.Round,
                  join = StrokeJoin.Round,
                ),
              )
            }
            AnnotationTool.LINE, AnnotationTool.UNDERLINE, AnnotationTool.STRIKETHROUGH -> {
              drawLine(
                color = Color(selectedColor),
                start = Offset(s.x * w, s.y * h),
                end = Offset(c.x * w, c.y * h),
                strokeWidth = 5f,
              )
            }
            AnnotationTool.RECTANGLE -> drawRect(
              color = Color(selectedColor),
              topLeft = Offset(minOf(s.x, c.x) * w, minOf(s.y, c.y) * h),
              size = Size(kotlin.math.abs(c.x - s.x) * w, kotlin.math.abs(c.y - s.y) * h),
              style = Stroke(width = 4f),
            )
            AnnotationTool.CIRCLE -> drawOval(
              color = Color(selectedColor),
              topLeft = Offset(minOf(s.x, c.x) * w, minOf(s.y, c.y) * h),
              size = Size(kotlin.math.abs(c.x - s.x) * w, kotlin.math.abs(c.y - s.y) * h),
              style = Stroke(width = 4f),
            )
            else -> Unit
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
