package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.IdCardSessionEntity
import com.example.core.model.CardProfileType
import com.example.core.model.IdCardLayout
import com.example.core.model.IdCardSpec
import com.example.ui.components.LocalBitmapThumbnail
import com.example.ui.components.MetricBadge
import com.example.ui.components.NoticeBanner
import com.example.ui.components.OfflineStatusPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdCardStudioScreen(
  session: IdCardSessionEntity?,
  onCaptureFront: () -> Unit,
  onCaptureBack: () -> Unit,
  onImportFront: () -> Unit,
  onImportBack: () -> Unit,
  onAdjustFront: () -> Unit = {},
  onAdjustBack: () -> Unit = {},
  onUpdateSettings: (CardProfileType, IdCardLayout, Double, Double, Double) -> Unit,
  onNewSession: () -> Unit,
  onSavePdf: () -> Unit,
  onSharePdf: () -> Unit,
  onPrintPdf: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val profileType = remember(session?.profileType) {
    runCatching { CardProfileType.valueOf(session?.profileType ?: "ID1") }
      .getOrDefault(CardProfileType.ID1)
  }
  val layout = remember(session?.layout) {
    runCatching { IdCardLayout.valueOf(session?.layout ?: "ONE_PAGE") }
      .getOrDefault(IdCardLayout.ONE_PAGE)
  }
  val cardW = session?.customWidthMm ?: IdCardSpec.ID1_WIDTH_MM
  val cardH = session?.customHeightMm ?: IdCardSpec.ID1_HEIGHT_MM
  val cornerR = session?.customCornerRadiusMm ?: IdCardSpec.ID1_CORNER_RADIUS_MM

  val hasFront = !session?.frontRectifiedPath.isNullOrBlank()
  val hasBack = !session?.backRectifiedPath.isNullOrBlank()

  var showCustomDialog by remember { mutableStateOf(false) }

  var frontBitmap by remember(session?.frontRectifiedPath) { mutableStateOf<Bitmap?>(null) }
  var backBitmap by remember(session?.backRectifiedPath) { mutableStateOf<Bitmap?>(null) }

  LaunchedEffect(session?.frontRectifiedPath) {
    frontBitmap = loadPreviewBitmap(session?.frontRectifiedPath)
  }
  LaunchedEffect(session?.backRectifiedPath) {
    backBitmap = loadPreviewBitmap(session?.backRectifiedPath)
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Header
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("ID Card Studio", style = MaterialTheme.typography.headlineMedium)
          Text(
            text = if (profileType == CardProfileType.ID1) {
              "ISO/IEC 7810 ID-1 • Frozen geometry"
            } else {
              String.format(Locale.US, "Custom • %.2f × %.2f mm", cardW, cardH)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        OfflineStatusPill()
      }
    }

    // Profile selector
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
          SegmentedButton(
            selected = profileType == CardProfileType.ID1,
            onClick = {
              onUpdateSettings(
                CardProfileType.ID1,
                layout,
                IdCardSpec.ID1_WIDTH_MM,
                IdCardSpec.ID1_HEIGHT_MM,
                IdCardSpec.ID1_CORNER_RADIUS_MM,
              )
            },
            shape = SegmentedButtonDefaults.itemShape(0, 2),
            modifier = Modifier.testTag("id_profile_id1"),
          ) {
            Text("ID-1 Standard")
          }
          SegmentedButton(
            selected = profileType == CardProfileType.CUSTOM,
            onClick = { showCustomDialog = true },
            shape = SegmentedButtonDefaults.itemShape(1, 2),
            modifier = Modifier.testTag("id_profile_custom"),
          ) {
            Text("Custom mm")
          }
        }

        if (profileType == CardProfileType.CUSTOM) {
          IconButton(
            onClick = { showCustomDialog = true },
            modifier = Modifier.testTag("id_edit_custom_button"),
          ) {
            Icon(Icons.Rounded.Tune, contentDescription = "Edit custom card dimensions")
          }
        }

        IconButton(
          onClick = onNewSession,
          modifier = Modifier.testTag("id_new_session_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Start new ID card session")
        }
      }
    }

    // Layout selector (Layout A vs Layout B)
    item {
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
          selected = layout == IdCardLayout.ONE_PAGE,
          onClick = { onUpdateSettings(profileType, IdCardLayout.ONE_PAGE, cardW, cardH, cornerR) },
          shape = SegmentedButtonDefaults.itemShape(0, 2),
          modifier = Modifier.testTag("id_layout_a"),
        ) {
          Text("Layout A (1 Page)")
        }
        SegmentedButton(
          selected = layout == IdCardLayout.TWO_PAGES,
          onClick = { onUpdateSettings(profileType, IdCardLayout.TWO_PAGES, cardW, cardH, cornerR) },
          shape = SegmentedButtonDefaults.itemShape(1, 2),
          modifier = Modifier.testTag("id_layout_b"),
        ) {
          Text("Layout B (2 Pages)")
        }
      }
    }

    // Front & Back Capture Cards (Front persisted first)
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        IdFaceCard(
          title = "Front Side",
          subtitle = if (hasFront) "Saved locally" else "Capture first",
          imagePath = session?.frontRectifiedPath,
          isComplete = hasFront,
          captureTag = "id_capture_front",
          importTag = "id_import_front",
          adjustTag = "id_adjust_front",
          onCapture = onCaptureFront,
          onImport = onImportFront,
          onAdjust = if (hasFront) onAdjustFront else null,
          modifier = Modifier.weight(1f),
        )
        IdFaceCard(
          title = "Back Side",
          subtitle = if (hasBack) "Saved locally" else if (hasFront) "Ready to scan" else "Optional until ready",
          imagePath = session?.backRectifiedPath,
          isComplete = hasBack,
          captureTag = "id_capture_back",
          importTag = "id_import_back",
          adjustTag = "id_adjust_back",
          onCapture = onCaptureBack,
          onImport = onImportBack,
          onAdjust = if (hasBack) onAdjustBack else null,
          modifier = Modifier.weight(1f),
        )
      }
    }

    // Proportional A4 Blueprint Preview
    item {
      Card(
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
              text = if (layout == IdCardLayout.ONE_PAGE) {
                "A4 Portrait Preview • Layout A"
              } else {
                "A4 Portrait Preview • Layout B"
              },
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = "210 × 297 mm",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }

          if (layout == IdCardLayout.ONE_PAGE) {
            Box(
              modifier = Modifier
                .fillMaxWidth(0.72f)
                .align(Alignment.CenterHorizontally)
                .aspectRatio((IdCardSpec.A4_WIDTH_MM / IdCardSpec.A4_HEIGHT_MM).toFloat()),
            ) {
              A4BlueprintCanvas(
                frontBitmap = frontBitmap,
                backBitmap = backBitmap,
                cardW = cardW,
                cardH = cardH,
                cornerR = cornerR,
                pageMode = "SINGLE",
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
                A4BlueprintCanvas(
                  frontBitmap = frontBitmap,
                  backBitmap = null,
                  cardW = cardW,
                  cardH = cardH,
                  cornerR = cornerR,
                  pageMode = "PAGE1",
                  modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio((IdCardSpec.A4_WIDTH_MM / IdCardSpec.A4_HEIGHT_MM).toFloat()),
                )
                Text("Page 1 • Front", style = MaterialTheme.typography.labelSmall)
              }
              Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                A4BlueprintCanvas(
                  frontBitmap = null,
                  backBitmap = backBitmap,
                  cardW = cardW,
                  cardH = cardH,
                  cornerR = cornerR,
                  pageMode = "PAGE2",
                  modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio((IdCardSpec.A4_WIDTH_MM / IdCardSpec.A4_HEIGHT_MM).toFloat()),
                )
                Text("Page 2 • Back", style = MaterialTheme.typography.labelSmall)
              }
            }
          }
        }
      }
    }

    // Precision metrics strip
    item {
      val leftMm = (IdCardSpec.A4_WIDTH_MM - cardW) / 2.0
      val gapMm = IdCardSpec.BACK_TOP_Y_MM - (IdCardSpec.FRONT_TOP_Y_MM + cardH)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MetricBadge(
            label = "Card Size",
            value = String.format(Locale.US, "%.2f×%.2f mm", cardW, cardH),
            modifier = Modifier.weight(1f),
          )
          MetricBadge(
            label = "Corner R",
            value = String.format(Locale.US, "%.2f mm", cornerR),
            modifier = Modifier.weight(1f),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MetricBadge(
            label = "Center / Left",
            value = String.format(Locale.US, "X=105 / %.2f mm", leftMm),
            modifier = Modifier.weight(1f),
          )
          MetricBadge(
            label = if (layout == IdCardLayout.ONE_PAGE) "Gap A" else "Top Y",
            value = if (layout == IdCardLayout.ONE_PAGE) {
              String.format(Locale.US, "%.2f mm", gapMm)
            } else {
              "40.00 mm"
            },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    // Export Actions
    item {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = onSavePdf,
          enabled = hasFront || hasBack,
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("id_save_pdf_button"),
        ) {
          Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Save Exact-mm A4 PDF")
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilledTonalButton(
            onClick = onPrintPdf,
            enabled = hasFront || hasBack,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("id_print_button"),
          ) {
            Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Print 100%")
          }
          OutlinedButton(
            onClick = onSharePdf,
            enabled = hasFront || hasBack,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("id_share_button"),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Share")
          }
        }
      }
    }

    item {
      NoticeBanner(
        text = stringResource(R.string.print_disclosure),
        isWarning = false,
      )
    }
  }

  if (showCustomDialog) {
    CustomCardDialog(
      initialW = cardW,
      initialH = cardH,
      initialR = cornerR,
      onDismiss = { showCustomDialog = false },
      onSave = { w, h, r ->
        onUpdateSettings(CardProfileType.CUSTOM, layout, w, h, r)
        showCustomDialog = false
      },
    )
  }
}

@Composable
private fun IdFaceCard(
  title: String,
  subtitle: String,
  imagePath: String?,
  isComplete: Boolean,
  captureTag: String,
  importTag: String,
  adjustTag: String,
  onCapture: () -> Unit,
  onImport: () -> Unit,
  onAdjust: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier,
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        if (isComplete) {
          Icon(
            Icons.Rounded.CheckCircle,
            contentDescription = "$title saved",
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(18.dp),
          )
        } else {
          Icon(
            Icons.Outlined.Badge,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(IdCardSpec.ID1_ASPECT_RATIO.toFloat())
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerLow)
          .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
      ) {
        if (imagePath != null) {
          LocalBitmapThumbnail(
            path = imagePath,
            contentDescription = "$title card preview",
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Text(
            text = "Not captured",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalButton(
          onClick = onCapture,
          contentPadding = PaddingValues(horizontal = 8.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag(captureTag),
        ) {
          Icon(Icons.Rounded.AddAPhoto, contentDescription = "Scan $title", modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Scan", style = MaterialTheme.typography.labelMedium)
        }
        IconButton(
          onClick = onImport,
          modifier = Modifier
            .size(48.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShapeCompat)
            .testTag(importTag),
        ) {
          Icon(
            Icons.Outlined.PhotoLibrary,
            contentDescription = "Import $title image",
            modifier = Modifier.size(18.dp),
          )
        }
      }
      if (onAdjust != null) {
        OutlinedButton(
          onClick = onAdjust,
          contentPadding = PaddingValues(horizontal = 8.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag(adjustTag),
        ) {
          Icon(Icons.Rounded.Crop, contentDescription = "Adjust $title crop", modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Adjust crop", style = MaterialTheme.typography.labelMedium)
        }
      }
    }
  }
}

private val CircleShapeCompat = RoundedCornerShape(12.dp)

@Composable
private fun A4BlueprintCanvas(
  frontBitmap: Bitmap?,
  backBitmap: Bitmap?,
  cardW: Double,
  cardH: Double,
  cornerR: Double,
  pageMode: String, // SINGLE, PAGE1, PAGE2
  modifier: Modifier = Modifier,
) {
  val primary = MaterialTheme.colorScheme.primary
  val amber = MaterialTheme.colorScheme.secondary
  val outline = MaterialTheme.colorScheme.outlineVariant
  val surfacePaper = Color.White

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(4.dp),
    shadowElevation = 2.dp,
    color = surfacePaper,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val sx = size.width / IdCardSpec.A4_WIDTH_MM.toFloat()
      val sy = size.height / IdCardSpec.A4_HEIGHT_MM.toFloat()

      // Outer border
      drawRect(color = outline, style = Stroke(width = 1.5f))

      // Subtle center X = 105 mm dashed guide
      val cx = IdCardSpec.CENTER_X_MM.toFloat() * sx
      drawLine(
        color = primary.copy(alpha = 0.35f),
        start = Offset(cx, 0f),
        end = Offset(cx, size.height),
        strokeWidth = 1f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
      )

      val cw = cardW.toFloat() * sx
      val ch = cardH.toFloat() * sy
      val rx = cornerR.toFloat() * sx
      val leftX = ((IdCardSpec.A4_WIDTH_MM - cardW) / 2.0).toFloat() * sx

      fun drawCardSlot(topMm: Float, bmp: Bitmap?, slotColor: Color) {
        val topY = topMm * sy
        val rr = RoundRect(leftX, topY, leftX + cw, topY + ch, CornerRadius(rx, rx))
        val path = Path().apply { addRoundRect(rr) }
        if (bmp != null) {
          clipPath(path) {
            drawImage(
              image = bmp.asImageBitmap(),
              dstOffset = IntOffset(leftX.roundToInt(), topY.roundToInt()),
              dstSize = IntSize(cw.roundToInt().coerceAtLeast(1), ch.roundToInt().coerceAtLeast(1)),
            )
          }
        } else {
          drawPath(path = path, color = slotColor.copy(alpha = 0.08f))
        }
        drawPath(path = path, color = slotColor, style = Stroke(width = 2f))
      }

      when (pageMode) {
        "SINGLE" -> {
          drawCardSlot(IdCardSpec.FRONT_TOP_Y_MM.toFloat(), frontBitmap, primary)
          drawCardSlot(IdCardSpec.BACK_TOP_Y_MM.toFloat(), backBitmap, primary)
          // Dimension line for 109.04 mm gap
          val frontBottomY = (IdCardSpec.FRONT_TOP_Y_MM + cardH).toFloat() * sy
          val backTopY = IdCardSpec.BACK_TOP_Y_MM.toFloat() * sy
          drawLine(
            color = amber.copy(alpha = 0.7f),
            start = Offset(cx, frontBottomY + 4f),
            end = Offset(cx, backTopY - 4f),
            strokeWidth = 1.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)),
          )
        }
        "PAGE1" -> drawCardSlot(IdCardSpec.FRONT_TOP_Y_MM.toFloat(), frontBitmap, primary)
        "PAGE2" -> drawCardSlot(IdCardSpec.FRONT_TOP_Y_MM.toFloat(), backBitmap, amber)
      }
    }
  }
}

@Composable
private fun CustomCardDialog(
  initialW: Double,
  initialH: Double,
  initialR: Double,
  onDismiss: () -> Unit,
  onSave: (Double, Double, Double) -> Unit,
) {
  var widthText by remember { mutableStateOf(String.format(Locale.US, "%.2f", initialW)) }
  var heightText by remember { mutableStateOf(String.format(Locale.US, "%.2f", initialH)) }
  var radiusText by remember { mutableStateOf(String.format(Locale.US, "%.2f", initialR)) }
  var error by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Custom Card Dimensions (mm)") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          "Dimensions apply strictly without stretching. Must fit inside A4 portrait (210 × 297 mm).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = widthText,
          onValueChange = { widthText = it; error = null },
          label = { Text("Width (mm)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        OutlinedTextField(
          value = heightText,
          onValueChange = { heightText = it; error = null },
          label = { Text("Height (mm)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        OutlinedTextField(
          value = radiusText,
          onValueChange = { radiusText = it; error = null },
          label = { Text("Corner Radius (mm)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        error?.let {
          Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          val w = widthText.toDoubleOrNull()
          val h = heightText.toDoubleOrNull()
          val r = radiusText.toDoubleOrNull()
          if (w == null || h == null || r == null || w < 20 || w > 190 || h < 20 || h > 110 || r < 0 || r > minOf(w, h) / 2) {
            error = "Enter valid values (W: 20–190 mm, H: 20–110 mm, R >= 0)."
          } else {
            onSave(w, h, r)
          }
        },
        modifier = Modifier.testTag("id_custom_apply_button"),
      ) {
        Text("Apply", fontWeight = FontWeight.SemiBold)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

private suspend fun loadPreviewBitmap(path: String?): Bitmap? = withContext(Dispatchers.IO) {
  if (path.isNullOrBlank()) return@withContext null
  val file = File(path)
  if (!file.exists()) return@withContext null
  val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeFile(path, opts)
  var sample = 1
  while (maxOf(opts.outWidth, opts.outHeight) / sample > 800) sample *= 2
  BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}
