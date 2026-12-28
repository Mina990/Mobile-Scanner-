package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.EnhanceProfile
import com.example.core.model.FilterType
import com.example.core.model.QualityMetrics
import com.example.ui.components.NoticeBanner

@Composable
fun EnhanceScreen(
  pageId: String,
  previewEnhancement: suspend (String, FilterType, EnhanceProfile) -> Triple<Bitmap, Bitmap, QualityMetrics>?,
  onSave: (FilterType, EnhanceProfile) -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var profile by remember { mutableStateOf(EnhanceProfile.DOCUMENT) }
  var filter by remember { mutableStateOf(FilterType.MAGIC_COLOR) }
  var showOriginal by remember { mutableStateOf(false) }
  var originalBmp by remember { mutableStateOf<Bitmap?>(null) }
  var processedBmp by remember { mutableStateOf<Bitmap?>(null) }
  var quality by remember { mutableStateOf<QualityMetrics?>(null) }
  var rendering by remember { mutableStateOf(true) }

  LaunchedEffect(pageId, filter, profile) {
    rendering = true
    val result = previewEnhancement(pageId, filter, profile)
    if (result != null) {
      originalBmp = result.first
      processedBmp = result.second
      quality = result.third
    }
    rendering = false
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("enhance_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Text("Enhance Image", style = MaterialTheme.typography.titleLarge)
      IconButton(
        onClick = { showOriginal = !showOriginal },
        modifier = Modifier.testTag("enhance_compare_toggle"),
      ) {
        Icon(
          Icons.Rounded.Compare,
          contentDescription = if (showOriginal) "Showing original" else "Showing enhanced",
          tint = if (showOriginal) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
        )
      }
    }

    // Profile selector (Document / ID Card / Photo)
    SingleChoiceSegmentedButtonRow(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
      EnhanceProfile.entries.forEachIndexed { idx, p ->
        SegmentedButton(
          selected = profile == p,
          onClick = {
            profile = p
            filter = p.defaultFilter
          },
          shape = SegmentedButtonDefaults.itemShape(index = idx, count = EnhanceProfile.entries.size),
          modifier = Modifier.testTag("profile_btn_${p.name.lowercase()}"),
        ) {
          Text(p.displayName, style = MaterialTheme.typography.labelLarge)
        }
      }
    }

    quality?.warningMessage?.let { msg ->
      NoticeBanner(
        text = msg,
        isWarning = true,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
      )
    }

    // Preview canvas
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(16.dp)
        .background(Color(0xFF141A1A), MaterialTheme.shapes.medium),
      contentAlignment = Alignment.Center,
    ) {
      val display = if (showOriginal) originalBmp else processedBmp
      if (display != null) {
        Image(
          bitmap = display.asImageBitmap(),
          contentDescription = if (showOriginal) "Original preview" else "Enhanced preview",
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize().padding(8.dp),
        )
      }
      if (rendering) {
        CircularProgressIndicator(color = Color(0xFF6DD5CE))
      }
      Surface(
        modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
        shape = MaterialTheme.shapes.extraSmall,
        color = Color.Black.copy(alpha = 0.65f),
      ) {
        Text(
          text = if (showOriginal) "ORIGINAL" else "${filter.displayName.uppercase()} • ${profile.displayName.uppercase()}",
          style = MaterialTheme.typography.labelSmall,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }

    // Filter chips
    Surface(
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 2.dp,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(FilterType.entries) { f ->
            FilterChip(
              selected = filter == f,
              onClick = {
                filter = f
                showOriginal = false
              },
              label = { Text(f.displayName) },
              modifier = Modifier.testTag("filter_btn_${f.name.lowercase()}"),
            )
          }
        }
        Text(
          text = filter.description,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 16.dp),
        )
        Button(
          onClick = { onSave(filter, profile) },
          enabled = processedBmp != null && !rendering,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(48.dp)
            .testTag("enhance_save_button"),
        ) {
          Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Save Derivative (Keep Original)")
        }
      }
    }
  }
}
