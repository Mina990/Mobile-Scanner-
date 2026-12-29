package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.DocumentEntity
import com.example.ui.components.LocalBitmapThumbnail
import com.example.ui.components.formatBytes
import com.example.ui.theme.OrangeGradientEnd
import com.example.ui.theme.OrangeGradientStart
import com.example.ui.theme.TileBlue
import com.example.ui.theme.TileBlueBg
import com.example.ui.theme.TileCoral
import com.example.ui.theme.TileCoralBg
import com.example.ui.theme.TileEmerald
import com.example.ui.theme.TileEmeraldBg
import com.example.ui.theme.TilePurple
import com.example.ui.theme.TilePurpleBg
import java.io.File
import java.util.concurrent.TimeUnit

@Composable
fun HomeScreen(
  documents: List<DocumentEntity>,
  onScanClick: () -> Unit,
  onGalleryClick: () -> Unit,
  onOpenPdfClick: () -> Unit,
  onIdCardClick: () -> Unit,
  onImageToTextClick: () -> Unit,
  onMergePdfClick: () -> Unit,
  onPrintClick: () -> Unit,
  onSearchClick: () -> Unit,
  onSeeAllFiles: () -> Unit,
  onDocumentClick: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 104.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp),
  ) {
    // Top Brand Header
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
              Brush.linearGradient(listOf(OrangeGradientStart, OrangeGradientEnd))
            ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.DocumentScanner,
            contentDescription = "ClearScan logo",
            tint = Color.White,
            modifier = Modifier.size(26.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = stringResource(R.string.app_tagline),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = onSearchClick,
          modifier = Modifier.testTag("home_search_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = "Search files",
            tint = MaterialTheme.colorScheme.onBackground,
          )
        }
      }
    }

    // Vivid Orange Hero Card — "Scan paper"
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(26.dp))
          .background(
            Brush.linearGradient(listOf(OrangeGradientStart, Color(0xFFFF8E0A), OrangeGradientEnd))
          )
          .clickable(onClick = onScanClick)
          .padding(18.dp)
          .testTag("home_scan_hero_card"),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            Box(
              modifier = Modifier
                .size(66.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.24f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(34.dp),
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Scan paper",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = "Shoot a page, a book or an ID — get a clean PDF",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.92f),
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            HeroPillButton(
              icon = Icons.Outlined.PhotoLibrary,
              label = "From gallery",
              testTag = "home_from_gallery",
              onClick = onGalleryClick,
              modifier = Modifier.weight(1f),
            )
            HeroPillButton(
              icon = Icons.Rounded.NoteAdd,
              label = "Open PDF",
              testTag = "home_open_pdf",
              onClick = onOpenPdfClick,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    // 4 Quick-Action Colored Rounded Square Tiles
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        QuickTile(
          icon = Icons.Rounded.Badge,
          label = "ID card",
          tint = TileBlue,
          bg = TileBlueBg,
          testTag = "quick_id_card",
          onClick = onIdCardClick,
          modifier = Modifier.weight(1f),
        )
        QuickTile(
          icon = Icons.Rounded.DocumentScanner,
          label = "Image to text",
          tint = TilePurple,
          bg = TilePurpleBg,
          testTag = "quick_image_to_text",
          onClick = onImageToTextClick,
          modifier = Modifier.weight(1f),
        )
        QuickTile(
          icon = Icons.Rounded.Dashboard,
          label = "Merge PDF",
          tint = TileCoral,
          bg = TileCoralBg,
          testTag = "quick_merge_pdf",
          onClick = onMergePdfClick,
          modifier = Modifier.weight(1f),
        )
        QuickTile(
          icon = Icons.Rounded.Print,
          label = "Print",
          tint = TileEmerald,
          bg = TileEmeraldBg,
          testTag = "quick_print",
          onClick = onPrintClick,
          modifier = Modifier.weight(1f),
        )
      }
    }

    // Recent files header
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Recent files",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "All",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier
            .clickable(onClick = onSeeAllFiles)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("home_all_files"),
        )
      }
    }

    if (documents.isEmpty()) {
      item {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Description,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(34.dp),
            )
            Column {
              Text("No scans yet", style = MaterialTheme.typography.titleSmall)
              Text(
                "Tap Scan paper above to capture your first document offline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    } else {
      items(documents.take(8), key = { it.id }) { doc ->
        RecentDocCard(
          doc = doc,
          onClick = { onDocumentClick(doc.id) },
        )
      }
    }
  }
}

@Composable
private fun HeroPillButton(
  icon: ImageVector,
  label: String,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color = Color.White.copy(alpha = 0.24f),
    modifier = modifier
      .height(48.dp)
      .testTag(testTag),
  ) {
    Row(
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 10.dp),
    ) {
      Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun QuickTile(
  icon: ImageVector,
  label: String,
  tint: Color,
  bg: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .clickable(onClick = onClick)
      .padding(horizontal = 4.dp)
      .testTag(testTag),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      modifier = Modifier
        .size(62.dp)
        .clip(RoundedCornerShape(18.dp))
        .background(bg),
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(26.dp))
    }
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.Medium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun RecentDocCard(
  doc: DocumentEntity,
  onClick: () -> Unit,
) {
  val sizeBytes = doc.originalPdfPath?.let { File(it).takeIf(File::exists)?.length() }
    ?: doc.coverThumbnailPath?.let { File(it).takeIf(File::exists)?.length()?.times(doc.pageCount.coerceAtLeast(1) * 5L) }
    ?: 0L

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("recent_doc_${doc.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Box(
        modifier = Modifier
          .size(width = 48.dp, height = 62.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(Color.White),
      ) {
        LocalBitmapThumbnail(
          path = doc.coverThumbnailPath,
          contentDescription = doc.title,
          modifier = Modifier.fillMaxSize(),
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = doc.title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = buildString {
            append("${doc.pageCount} ${if (doc.pageCount == 1) "page" else "pages"}")
            if (sizeBytes > 0L) append(" • ${formatBytes(sizeBytes)}")
            append(" • ${relativeTime(doc.updatedAt)}")
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
      }
    }
  }
}

private fun relativeTime(epochMs: Long): String {
  val diff = (System.currentTimeMillis() - epochMs).coerceAtLeast(0L)
  val mins = TimeUnit.MILLISECONDS.toMinutes(diff)
  val hrs = TimeUnit.MILLISECONDS.toHours(diff)
  val days = TimeUnit.MILLISECONDS.toDays(diff)
  return when {
    mins < 1 -> "Just now"
    mins < 60 -> "$mins min ago"
    hrs < 24 -> "$hrs hr ago"
    days == 1L -> "Yesterday"
    else -> "$days days ago"
  }
}
