package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Deblur
import androidx.compose.material.icons.rounded.Details
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.EnhanceProfile
import com.example.core.model.FilterType
import com.example.core.model.QualityMetrics
import com.example.engine.image.ImageAdjustments
import com.example.engine.image.ImageEnhancer
import com.example.ui.components.NoticeBanner
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.OrangePrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

data class EnhanceSource(
  val baseBitmap: Bitmap,
  val profile: EnhanceProfile,
  val filter: FilterType,
  val adjustments: ImageAdjustments,
)

private enum class AdjustTool(
  val label: String,
  val icon: ImageVector,
  val range: ClosedFloatingPointRange<Float>,
  val isBipolar: Boolean,
) {
  SHADOW("Shadow", Icons.Rounded.Deblur, 0f..1f, false),
  DEWARP("Flatten", Icons.Rounded.Waves, 0f..1f, false),
  BRIGHTNESS("Light", Icons.Rounded.Brightness6, -1f..1f, true),
  CONTRAST("Contrast", Icons.Rounded.Contrast, -1f..1f, true),
  SHARPNESS("Sharp", Icons.Rounded.Details, 0f..1f, false),
  SATURATION("Color", Icons.Rounded.Palette, -1f..1f, true),
  GLARE("Glare", Icons.Rounded.Flare, 0f..1f, false),
}

private fun AdjustTool.valueOf(adj: ImageAdjustments): Float = when (this) {
  AdjustTool.SHADOW -> adj.shadowRemoval
  AdjustTool.DEWARP -> adj.dewarp
  AdjustTool.BRIGHTNESS -> adj.brightness
  AdjustTool.CONTRAST -> adj.contrast
  AdjustTool.SHARPNESS -> adj.sharpness
  AdjustTool.SATURATION -> adj.saturation
  AdjustTool.GLARE -> adj.glareCalm
}

private fun AdjustTool.update(adj: ImageAdjustments, value: Float): ImageAdjustments = when (this) {
  AdjustTool.SHADOW -> adj.copy(shadowRemoval = value)
  AdjustTool.DEWARP -> adj.copy(dewarp = value)
  AdjustTool.BRIGHTNESS -> adj.copy(brightness = value)
  AdjustTool.CONTRAST -> adj.copy(contrast = value)
  AdjustTool.SHARPNESS -> adj.copy(sharpness = value)
  AdjustTool.SATURATION -> adj.copy(saturation = value)
  AdjustTool.GLARE -> adj.copy(glareCalm = value)
}

@Composable
fun EnhanceScreen(
  pageId: String,
  pageIndexLabel: String = "Page 1 of 1",
  loadEnhanceSource: suspend (String) -> EnhanceSource?,
  onSave: (FilterType, EnhanceProfile, ImageAdjustments, Boolean) -> Unit,
  onPrevPage: (() -> Unit)? = null,
  onNextPage: (() -> Unit)? = null,
  onGoToCrop: (() -> Unit)? = null,
  onRotate: (() -> Unit)? = null,
  onRetake: (() -> Unit)? = null,
  onDelete: (() -> Unit)? = null,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var profile by remember(pageId) { mutableStateOf(EnhanceProfile.DOCUMENT) }
  var selectedFilter by remember(pageId) { mutableStateOf(FilterType.ORIGINAL) }
  var adjustments by remember(pageId) { mutableStateOf(ImageAdjustments.NEUTRAL) }
  var activeTool by remember { mutableStateOf(AdjustTool.SHADOW) }
  var showOriginalCompare by remember { mutableStateOf(false) }
  var applyToAll by remember { mutableStateOf(false) }
  var showDeleteDialog by remember { mutableStateOf(false) }

  var baseBmp by remember(pageId) { mutableStateOf<Bitmap?>(null) }
  var hasRenderedOnce by remember(pageId) { mutableStateOf(false) }
  var previewBmp by remember(pageId) { mutableStateOf<Bitmap?>(null) }
  var quality by remember(pageId) { mutableStateOf<QualityMetrics?>(null) }
  var rendering by remember(pageId) { mutableStateOf(true) }
  val filterThumbs = remember(pageId, profile) { mutableStateMapOf<FilterType, Bitmap>() }

  // Load cropped base + persisted profile/filter/adjustments once per pageId (no double processing!)
  LaunchedEffect(pageId) {
    rendering = true
    val source = loadEnhanceSource(pageId)
    if (source != null) {
      profile = source.profile
      selectedFilter = source.filter
      adjustments = source.adjustments
      baseBmp = source.baseBitmap
    } else {
      rendering = false
    }
  }

  // Run real OpenCV shadow-removal + filter + manual adjustments pipeline once on load,
  // then debounced cleanly on interactive slider drags.
  LaunchedEffect(baseBmp, selectedFilter, profile, adjustments) {
    val src = baseBmp ?: return@LaunchedEffect
    if (hasRenderedOnce) {
      delay(55)
    }
    rendering = true
    val rendered = withContext(Dispatchers.Default) {
      ImageEnhancer.applyFilter(src, selectedFilter, profile, adjustments)
    }
    previewBmp = rendered.bitmap
    quality = rendered.quality
    hasRenderedOnce = true
    rendering = false
  }

  // Generate crisp live mini thumbnails for each filter chip using the current profile
  LaunchedEffect(baseBmp, profile) {
    val src = baseBmp ?: return@LaunchedEffect
    withContext(Dispatchers.Default) {
      val thumbW = 220
      val thumbH = (thumbW.toFloat() * src.height / src.width.coerceAtLeast(1)).toInt().coerceIn(120, 340)
      val small = Bitmap.createScaledBitmap(src, thumbW, thumbH, true)
      val thumbAdj = ImageAdjustments(shadowRemoval = if (profile == EnhanceProfile.DOCUMENT) 0.45f else 0.25f)
      for (f in FilterType.entries) {
        if (filterThumbs.containsKey(f)) continue
        val thumb = ImageEnhancer.applyFilter(small, f, profile, thumbAdj).bitmap
        filterThumbs[f] = thumb
      }
      if (small !== src) small.recycle()
    }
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
        .padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("enhance_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("Enhance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        Text(pageIndexLabel, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
      }
      IconButton(
        onClick = { onPrevPage?.invoke() },
        enabled = onPrevPage != null,
        modifier = Modifier.testTag("enhance_prev_page_button"),
      ) {
        Icon(
          Icons.Rounded.ChevronLeft,
          contentDescription = "Previous page",
          tint = if (onPrevPage != null) Color.White else Color.White.copy(alpha = 0.28f),
        )
      }
      IconButton(
        onClick = { onNextPage?.invoke() },
        enabled = onNextPage != null,
        modifier = Modifier.testTag("enhance_next_page_button"),
      ) {
        Icon(
          Icons.Rounded.ChevronRight,
          contentDescription = "Next page",
          tint = if (onNextPage != null) Color.White else Color.White.copy(alpha = 0.28f),
        )
      }
      Surface(
        onClick = { onSave(selectedFilter, profile, adjustments, applyToAll) },
        shape = RoundedCornerShape(14.dp),
        color = OrangePrimary,
        modifier = Modifier
          .size(48.dp)
          .testTag("enhance_save_button"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.Check, contentDescription = "Save enhancement", tint = Color.White)
        }
      }
    }

    // Center dark preview stage with Before/After compare pill
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp)
        .clip(RoundedCornerShape(18.dp))
        .background(ObsidianSurface),
      contentAlignment = Alignment.Center,
    ) {
      val display = if (showOriginalCompare) baseBmp else previewBmp
      if (display != null) {
        Image(
          bitmap = display.asImageBitmap(),
          contentDescription = if (showOriginalCompare) "Original unedited image" else "Enhanced preview",
          contentScale = ContentScale.Fit,
          filterQuality = FilterQuality.High,
          modifier = Modifier
            .fillMaxSize()
            .padding(6.dp),
        )
      }
      if (rendering && !showOriginalCompare) {
        CircularProgressIndicator(color = OrangePrimary, modifier = Modifier.size(34.dp))
      }

      // Compare Before/After pill
      Surface(
        onClick = { showOriginalCompare = !showOriginalCompare },
        shape = RoundedCornerShape(12.dp),
        color = if (showOriginalCompare) OrangePrimary else ObsidianBg.copy(alpha = 0.78f),
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(10.dp)
          .testTag("enhance_compare_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            Icons.Rounded.Compare,
            contentDescription = "Compare original and enhanced",
            tint = Color.White,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = if (showOriginalCompare) "Original" else "Compare",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
          )
        }
      }
    }

    quality?.warningMessage?.let { msg ->
      NoticeBanner(
        text = msg,
        isWarning = true,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp),
      )
    }

    // Profile chips + quick Auto-Fix / Reset controls
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(
          EnhanceProfile.DOCUMENT to "Doc",
          EnhanceProfile.ID_CARD to "ID",
          EnhanceProfile.PHOTO to "Photo",
        ).forEach { (item, label) ->
          val selected = profile == item
          FilterChip(
            selected = selected,
            onClick = { profile = item },
            label = { Text(label, maxLines = 1) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = OrangePrimary,
              selectedLabelColor = Color.White,
              containerColor = ObsidianSurface,
              labelColor = Color.White.copy(alpha = 0.8f),
            ),
            border = FilterChipDefaults.filterChipBorder(
              enabled = true,
              selected = selected,
              borderColor = Color.White.copy(alpha = 0.16f),
              selectedBorderColor = OrangePrimary,
            ),
            modifier = Modifier.testTag("enhance_profile_${item.name.lowercase()}"),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(
          onClick = {
            adjustments = ImageAdjustments.autoCleanPreset(profile)
            activeTool = AdjustTool.SHADOW
          },
          shape = RoundedCornerShape(10.dp),
          color = OrangePrimary.copy(alpha = 0.18f),
          modifier = Modifier.testTag("enhance_auto_clean_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Auto remove shadows", tint = OrangePrimary, modifier = Modifier.size(16.dp))
            Text("Auto Fix", style = MaterialTheme.typography.labelSmall, color = OrangePrimary, fontWeight = FontWeight.Bold)
          }
        }
        Surface(
          onClick = { adjustments = ImageAdjustments.NEUTRAL },
          enabled = !adjustments.isNeutral,
          shape = RoundedCornerShape(10.dp),
          color = ObsidianSurface,
          modifier = Modifier.testTag("enhance_reset_adjust_button"),
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              Icons.Rounded.RestartAlt,
              contentDescription = "Reset adjustments",
              tint = if (!adjustments.isNeutral) Color.White else Color.White.copy(alpha = 0.3f),
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }

    // Horizontal live filter thumbnail strip
    LazyRow(
      contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      items(FilterType.entries) { filter ->
        val selected = filter == selectedFilter
        val thumb = filterThumbs[filter]
        Column(
          modifier = Modifier
            .clickable { selectedFilter = filter }
            .testTag("filter_thumb_${filter.name.lowercase()}"),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Box(
            modifier = Modifier
              .size(width = 58.dp, height = 72.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(Color.White)
              .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) OrangePrimary else Color.White.copy(alpha = 0.25f),
                shape = RoundedCornerShape(10.dp),
              ),
            contentAlignment = Alignment.Center,
          ) {
            if (thumb != null) {
              Image(
                bitmap = thumb.asImageBitmap(),
                contentDescription = filter.displayName,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
              )
            }
          }
          Text(
            text = filter.displayName,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) OrangePrimary else Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    // Real Adjustment Tool Selector (Shadow / Flatten / Light / Contrast / Sharp / Color / Glare)
    val saturationDisabled = activeTool == AdjustTool.SATURATION &&
      (selectedFilter == FilterType.BLACK_WHITE || selectedFilter == FilterType.GRAYSCALE)
    val dewarpDisabled = activeTool == AdjustTool.DEWARP && profile == EnhanceProfile.ID_CARD
    val activeToolDisabled = saturationDisabled || dewarpDisabled

    LazyRow(
      contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      items(AdjustTool.entries) { tool ->
        val isActive = tool == activeTool
        val toolVal = tool.valueOf(adjustments)
        val hasChange = abs(toolVal) > 0.01f
        val isDisabled = (tool == AdjustTool.SATURATION &&
          (selectedFilter == FilterType.BLACK_WHITE || selectedFilter == FilterType.GRAYSCALE)) ||
          (tool == AdjustTool.DEWARP && profile == EnhanceProfile.ID_CARD)
        Surface(
          onClick = { activeTool = tool },
          shape = RoundedCornerShape(12.dp),
          color = if (isActive) OrangePrimary.copy(alpha = 0.20f) else ObsidianSurface,
          modifier = Modifier
            .height(48.dp)
            .border(
              width = if (isActive) 1.5.dp else 0.dp,
              color = if (isActive) OrangePrimary else Color.Transparent,
              shape = RoundedCornerShape(12.dp),
            )
            .testTag("adjust_tab_${tool.name.lowercase()}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(
              tool.icon,
              contentDescription = tool.label,
              tint = when {
                isDisabled -> Color.White.copy(alpha = 0.30f)
                isActive -> OrangePrimary
                else -> Color.White.copy(alpha = 0.78f)
              },
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = tool.label,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
              color = when {
                isDisabled -> Color.White.copy(alpha = 0.35f)
                isActive -> OrangePrimary
                else -> Color.White.copy(alpha = 0.85f)
              },
              maxLines = 1,
            )
            if (hasChange && !isDisabled) {
              Box(
                modifier = Modifier
                  .size(6.dp)
                  .clip(CircleShape)
                  .background(OrangePrimary),
              )
            }
          }
        }
      }
    }

    // Active tool slider with exact percentage readout
    val currentVal = activeTool.valueOf(adjustments)
    val readout = if (activeTool.isBipolar) {
      val pct = (currentVal * 100f).roundToInt()
      if (pct > 0) "+$pct%" else "$pct%"
    } else {
      "${(currentVal * 100f).roundToInt()}%"
    }
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = when {
          saturationDisabled -> "Mono preset"
          dewarpDisabled -> "ID locked"
          else -> activeTool.label
        },
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = if (activeToolDisabled) Color.White.copy(alpha = 0.45f) else Color.White,
        modifier = Modifier.width(66.dp),
      )
      Slider(
        value = currentVal,
        onValueChange = { adjustments = activeTool.update(adjustments, it) },
        enabled = !activeToolDisabled,
        valueRange = activeTool.range,
        colors = SliderDefaults.colors(
          thumbColor = Color.White,
          activeTrackColor = OrangePrimary,
          inactiveTrackColor = ObsidianSurface,
        ),
        modifier = Modifier
          .weight(1f)
          .testTag("enhance_active_slider"),
      )
      Text(
        text = if (activeToolDisabled) "—" else readout,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = OrangePrimary,
        modifier = Modifier.width(42.dp),
      )
    }

    // Apply to all pages toggle
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Apply to all pages",
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
      )
      Switch(
        checked = applyToAll,
        onCheckedChange = { applyToAll = it },
        colors = SwitchDefaults.colors(
          checkedThumbColor = Color.White,
          checkedTrackColor = OrangePrimary,
        ),
        modifier = Modifier.testTag("enhance_apply_all_switch"),
      )
    }

    // Bottom 5-icon tool dock
    EditorBottomDock(
      activeTab = "filter",
      onCrop = { onGoToCrop?.invoke() ?: onBack() },
      onFilter = {},
      onRotate = { onRotate?.invoke() },
      onRetake = { onRetake?.invoke() ?: onBack() },
      onDelete = {
        if (onDelete != null) showDeleteDialog = true else onBack()
      },
    )
  }

  if (showDeleteDialog && onDelete != null) {
    AlertDialog(
      onDismissRequest = { showDeleteDialog = false },
      title = { Text("Delete this page?") },
      text = { Text("This removes the page from the document on this device.") },
      confirmButton = {
        TextButton(
          onClick = {
            showDeleteDialog = false
            onDelete()
          },
          modifier = Modifier.testTag("enhance_confirm_delete_button"),
        ) {
          Text("Delete", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
      },
    )
  }
}
