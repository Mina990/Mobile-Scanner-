package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.DocumentEntity
import com.example.core.data.PageEntity
import com.example.core.model.PdfPageSize
import com.example.engine.pdf.PrecisionPdfWriter
import com.example.ui.components.NoticeBanner
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.OrangePrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun PrintStudioScreen(
  document: DocumentEntity?,
  pages: List<PageEntity>,
  onPrintNow: (PrecisionPdfWriter.PdfExportOptions) -> Unit,
  onPrintCalibrationSheet: (PdfPageSize) -> Unit = {},
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val sizes = remember {
    listOf(
      PdfPageSize.A4, PdfPageSize.A5, PdfPageSize.LETTER,
      PdfPageSize.LEGAL, PdfPageSize.PHOTO_4X6, PdfPageSize.A3,
    )
  }
  var paperSize by remember { mutableStateOf(PdfPageSize.A4) }
  var orientation by remember { mutableStateOf("Auto") }
  var scaleMode by remember { mutableStateOf("Fit to paper") }
  var customScale by remember { mutableFloatStateOf(1.0f) }
  var margins by remember { mutableStateOf("None") }
  var colorMode by remember { mutableStateOf("Color") }

  fun buildPrintOptions(): PrecisionPdfWriter.PdfExportOptions {
    val marginPts = when (margins) {
      "None" -> 0.0
      "Narrow" -> 12.0
      else -> 28.0
    }
    return PrecisionPdfWriter.PdfExportOptions(
      pageSize = paperSize,
      fitInsidePage = scaleMode != "Fill paper",
      fillPaper = scaleMode == "Fill paper",
      actualSizeMode = scaleMode == "Actual size",
      scalePercent = if (scaleMode == "Custom") customScale else 1.0f,
      marginPt = marginPts,
      orientationAuto = orientation == "Auto",
      forceLandscape = orientation == "Landscape",
      grayscale = colorMode == "Grayscale",
      jpegQuality = 97,
    )
  }

  var previewBmp by remember(pages.firstOrNull()?.id) { mutableStateOf<Bitmap?>(null) }

  LaunchedEffect(pages.firstOrNull()?.id, pages.firstOrNull()?.processedPath) {
    val first = pages.firstOrNull()
    val path = first?.processedPath?.takeIf { File(it).exists() } ?: first?.originalPath
    previewBmp = withContext(Dispatchers.IO) {
      if (path.isNullOrBlank() || !File(path).exists()) return@withContext null
      val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(path, o)
      var sample = 1
      while (maxOf(o.outWidth, o.outHeight) / sample > 640) sample *= 2
      BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
  }

  val paperAspect = remember(paperSize, orientation, previewBmp) {
    val base = (paperSize.widthMm / paperSize.heightMm.coerceAtLeast(1.0)).toFloat()
    val bmp = previewBmp
    val isLandscape = orientation == "Landscape" || (orientation == "Auto" && bmp != null && bmp.width > bmp.height)
    if (isLandscape) 1f / base else base
  }

  val overflowWarning = paperSize == PdfPageSize.PHOTO_4X6 && scaleMode == "Actual size"

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(ObsidianBg)
      .statusBarsPadding()
      .navigationBarsPadding(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 36.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("print_back_button")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        Column {
          Text("Print", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = OrangePrimary)
          document?.let {
            Text(it.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }

    // Android print window launch card matching Screenshot 4
    item {
      Surface(
        onClick = { onPrintNow(buildPrintOptions()) },
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("print_launch_android_window"),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(Icons.Rounded.Print, contentDescription = null, tint = OrangePrimary, modifier = Modifier.size(28.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text("Android print window", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
              "Hand off PDF directly to Mopria / Wi-Fi / USB print service",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // Live Paper Sheet Preview matching Screenshot 4
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(20.dp))
          .background(ObsidianSurface)
          .padding(vertical = 20.dp, horizontal = 24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth(if (orientation == "Landscape") 0.92f else 0.72f)
            .aspectRatio(paperAspect),
        ) {
          // White sheet
          drawRoundRect(color = Color.White, cornerRadius = CornerRadius(4f, 4f))

          // Dashed margin guide
          val marginPx = when (margins) {
            "None" -> 0f
            "Narrow" -> size.minDimension * 0.045f
            else -> size.minDimension * 0.09f
          }
          if (marginPx > 0f) {
            drawRect(
              color = Color(0xFFB5BDC6),
              topLeft = Offset(marginPx, marginPx),
              size = Size(size.width - marginPx * 2f, size.height - marginPx * 2f),
              style = Stroke(width = 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))),
            )
          }

          val innerW = (size.width - marginPx * 2f).coerceAtLeast(10f)
          val innerH = (size.height - marginPx * 2f).coerceAtLeast(10f)
          val bmp = previewBmp
          if (bmp != null) {
            val bmpRatio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
            val drawW: Float
            val drawH: Float
            when (scaleMode) {
              "Actual size" -> {
                val baseScale = minOf(innerW / bmp.width, innerH / bmp.height)
                drawW = bmp.width * baseScale
                drawH = bmp.height * baseScale
              }
              "Custom" -> {
                val baseScale = minOf(innerW / bmp.width, innerH / bmp.height) * customScale
                drawW = bmp.width * baseScale
                drawH = bmp.height * baseScale
              }
              "Fill paper" -> {
                val scale = maxOf(size.width / bmp.width, size.height / bmp.height)
                drawW = bmp.width * scale; drawH = bmp.height * scale
              }
              else -> {
                val scale = minOf(innerW / bmp.width, innerH / bmp.height)
                drawW = bmp.width * scale; drawH = bmp.height * scale
              }
            }
            val left = (size.width - drawW) / 2f
            val top = (size.height - drawH) / 2f
            clipRect(0f, 0f, size.width, size.height) {
              drawImage(
                image = bmp.asImageBitmap(),
                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
              )
            }
          }
        }
      }
    }

    if (overflowWarning) {
      item {
        Text(
          text = "The page is bigger than the paper — choose \"Fit to paper\" to print all of it.",
          style = MaterialTheme.typography.bodySmall,
          color = OrangePrimary,
        )
      }
    }

    item {
      OptionPillRow(
        label = "Paper size",
        options = sizes.map { it.shortLabel },
        selected = paperSize.shortLabel,
        onSelect = { lbl -> paperSize = sizes.firstOrNull { it.shortLabel == lbl } ?: PdfPageSize.A4 },
      )
    }
    item {
      OptionPillRow(
        label = "Orientation",
        options = listOf("Auto", "Portrait", "Landscape"),
        selected = orientation,
        onSelect = { orientation = it },
      )
    }
    item {
      OptionPillRow(
        label = "Size",
        options = listOf("Fit to paper", "Fill paper", "Actual size", "Custom"),
        selected = scaleMode,
        onSelect = { scaleMode = it },
      )
    }
    if (scaleMode == "Custom") {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Custom scale", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text("${(customScale * 100f).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = OrangePrimary, fontWeight = FontWeight.Bold)
          }
          Slider(
            value = customScale,
            onValueChange = { customScale = it },
            valueRange = 0.5f..1.5f,
            modifier = Modifier.testTag("print_custom_scale_slider"),
          )
        }
      }
    }
    item {
      OptionPillRow(
        label = "Margins",
        options = listOf("None", "Narrow", "Normal"),
        selected = margins,
        onSelect = { margins = it },
      )
    }
    item {
      OptionPillRow(
        label = "Color",
        options = listOf("Color", "Grayscale"),
        selected = colorMode,
        onSelect = { colorMode = it },
      )
    }

    item {
      Button(
        onClick = { onPrintNow(buildPrintOptions()) },
        colors = ButtonDefaults.buttonColors(containerColor = OrangePrimary),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp)
          .testTag("print_submit_button"),
      ) {
        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Open Print Dialog", fontWeight = FontWeight.Bold)
      }
    }

    item {
      OutlinedButton(
        onClick = { onPrintCalibrationSheet(paperSize) },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("print_calibration_sheet_button"),
      ) {
        Text("Print 100% ID-1 Calibration Sheet (100 mm Ruler)")
      }
    }

    item {
      NoticeBanner(text = stringResource(R.string.print_disclosure), isWarning = false)
    }
  }
}

@Composable
private fun OptionPillRow(
  label: String,
  options: List<String>,
  selected: String,
  onSelect: (String) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      items(options) { opt ->
        val isSel = opt == selected
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (isSel) OrangePrimary else ObsidianSurface,
          modifier = Modifier
            .height(44.dp)
            .border(
              width = 1.dp,
              color = if (isSel) OrangePrimary else MaterialTheme.colorScheme.outlineVariant,
              shape = RoundedCornerShape(12.dp),
            )
            .clickable { onSelect(opt) }
            .testTag("print_opt_${label.lowercase()}_${opt.lowercase().replace(' ', '_')}"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
          ) {
            Text(
              text = opt,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
              color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    }
  }
}
