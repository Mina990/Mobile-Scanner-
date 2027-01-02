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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.example.core.model.EnhanceProfile
import com.example.core.model.FilterType
import com.example.core.model.QualityMetrics
import com.example.engine.image.ImageEnhancer
import com.example.ui.components.NoticeBanner
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.OrangePrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun EnhanceScreen(
  pageId: String,
  pageIndexLabel: String = "Page 1 of 1",
  previewEnhancement: suspend (String, FilterType, EnhanceProfile, Float) -> Triple<Bitmap, Bitmap, QualityMetrics>?,
  onSave: (FilterType, EnhanceProfile, Float, Boolean) -> Unit,
  onGoToCrop: (() -> Unit)? = null,
  onRotate: (() -> Unit)? = null,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var profile by remember { mutableStateOf(EnhanceProfile.DOCUMENT) }
  var selectedFilter by remember { mutableStateOf(FilterType.ORIGINAL) }
  var paperColor by remember { mutableFloatStateOf(1.0f) }
  var applyToAll by remember { mutableStateOf(false) }

  var baseBmp by remember(pageId) { mutableStateOf<Bitmap?>(null) }
  var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
  var quality by remember { mutableStateOf<QualityMetrics?>(null) }
  var rendering by remember { mutableStateOf(true) }
  val filterThumbs = remember(pageId) { mutableStateMapOf<FilterType, Bitmap>() }

  // Load high-resolution cropped base once per pageId so filter switching is instant and ultra-sharp
  LaunchedEffect(pageId) {
    rendering = true
    val result = previewEnhancement(pageId, FilterType.ORIGINAL, profile, paperColor)
    if (result != null) {
      baseBmp = result.first
      previewBmp = result.second
      quality = result.third
    }
    rendering = false
  }

  // Re-apply selected filter directly to full-quality cached base (no downsampling or disk re-decode)
  LaunchedEffect(baseBmp, selectedFilter, profile, paperColor) {
    val src = baseBmp ?: return@LaunchedEffect
    rendering = true
    val rendered = withContext(Dispatchers.Default) {
      ImageEnhancer.applyFilter(src, selectedFilter, profile, paperColor)
    }
    previewBmp = rendered.bitmap
    quality = rendered.quality
    rendering = false
  }

  // Generate crisp live mini thumbnails for every filter chip at max paper color
  LaunchedEffect(baseBmp) {
    val src = baseBmp ?: return@LaunchedEffect
    withContext(Dispatchers.Default) {
      val thumbW = 220
      val thumbH = (thumbW.toFloat() * src.height / src.width.coerceAtLeast(1)).toInt().coerceIn(120, 340)
      val small = Bitmap.createScaledBitmap(src, thumbW, thumbH, true)
      for (f in FilterType.entries) {
        if (filterThumbs.containsKey(f)) continue
        val thumb = ImageEnhancer.applyFilter(small, f, profile, 1.0f).bitmap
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
    // Top bar matching Screenshot 3
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("enhance_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("Enhance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        Text(pageIndexLabel, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
      }
      IconButton(onClick = {}, enabled = false) {
        Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = Color.White.copy(alpha = 0.35f))
      }
      IconButton(onClick = {}, enabled = false) {
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.35f))
      }
      Surface(
        onClick = { onSave(selectedFilter, profile, paperColor, applyToAll) },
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

    // Center dark stage preview
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 8.dp)
        .clip(RoundedCornerShape(18.dp))
        .background(ObsidianSurface),
      contentAlignment = Alignment.Center,
    ) {
      val display = previewBmp
      if (display != null) {
        Image(
          bitmap = display.asImageBitmap(),
          contentDescription = "Enhanced preview",
          contentScale = ContentScale.Fit,
          filterQuality = FilterQuality.High,
          modifier = Modifier
            .fillMaxSize()
            .padding(6.dp),
        )
      }
      if (rendering) {
        CircularProgressIndicator(color = OrangePrimary, modifier = Modifier.size(34.dp))
      }
    }

    quality?.warningMessage?.let { msg ->
      NoticeBanner(
        text = msg,
        isWarning = true,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
      )
    }

    // Horizontal live filter thumbnail strip matching Screenshot 3
    LazyRow(
      contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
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
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            modifier = Modifier
              .size(width = 64.dp, height = 82.dp)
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

    // Paper color slider matching Screenshot 3
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "Paper color",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
      )
      Slider(
        value = paperColor,
        onValueChange = { paperColor = it },
        valueRange = 0f..1f,
        colors = SliderDefaults.colors(
          thumbColor = Color.White,
          activeTrackColor = OrangePrimary,
          inactiveTrackColor = ObsidianSurface,
        ),
        modifier = Modifier
          .weight(1f)
          .testTag("enhance_paper_color_slider"),
      )
      Text(
        text = "${(paperColor * 100f).roundToInt()}%",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = OrangePrimary,
      )
    }

    // Apply to all pages toggle matching Screenshot 3
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Apply to all pages",
        style = MaterialTheme.typography.bodyMedium,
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
      onRetake = onBack,
      onDelete = onBack,
    )
  }
}
