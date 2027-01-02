package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.DocumentEntity
import com.example.ui.components.LocalBitmapThumbnail
import com.example.ui.components.OfflineStatusPill
import com.example.ui.components.formatBytes
import com.example.ui.components.formatShortDate

private enum class LibraryFilter(val label: String) {
  ALL("All"),
  SCANS("Scans"),
  PDFS("PDFs"),
  STARRED("Starred"),
}

@Composable
fun LibraryScreen(
  documents: List<DocumentEntity>,
  docCount: Int,
  totalPageCount: Int,
  documentSizes: Map<String, Long> = emptyMap(),
  onScanClick: () -> Unit,
  onImportImagesClick: () -> Unit,
  onImportPdfClick: () -> Unit,
  onIdCardClick: () -> Unit,
  onDocumentClick: (String) -> Unit,
  onToggleFavorite: (String) -> Unit,
  onDeleteDocument: (String) -> Unit,
  onPrivacyClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf(LibraryFilter.ALL) }
  var documentToDelete by remember { mutableStateOf<DocumentEntity?>(null) }

  val filtered = remember(documents, searchQuery, selectedFilter) {
    documents.filter { doc ->
      val matchesQuery = searchQuery.isBlank() || doc.title.contains(searchQuery, ignoreCase = true)
      val matchesFilter = when (selectedFilter) {
        LibraryFilter.ALL -> true
        LibraryFilter.SCANS -> doc.sourceType != "PDF_IMPORT"
        LibraryFilter.PDFS -> doc.sourceType == "PDF_IMPORT"
        LibraryFilter.STARRED -> doc.isFavorite
      }
      matchesQuery && matchesFilter
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Hero brand header
      item {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 1.dp,
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .background(
                Brush.linearGradient(
                  listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.06f),
                  )
                )
              )
              .padding(18.dp),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column {
                  Text(
                    text = "ClearScan",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Text(
                    text = "Local Document & ID-1 Studio",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                OfflineStatusPill(
                  modifier = Modifier
                    .clickable(onClick = onPrivacyClick)
                    .testTag("offline_status_pill")
                )
              }

              // Quick metrics row
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                StatChip("DOCUMENTS", "$docCount", Modifier.weight(1f))
                StatChip("PAGES", "$totalPageCount", Modifier.weight(1f))
                StatChip("NETWORK", "NONE", Modifier.weight(1f))
              }

              // Quick action buttons
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                QuickImportButton(
                  icon = Icons.Outlined.PhotoLibrary,
                  label = "Images",
                  onClick = onImportImagesClick,
                  tag = "import_images_button",
                  modifier = Modifier.weight(1f),
                )
                QuickImportButton(
                  icon = Icons.Outlined.PictureAsPdf,
                  label = "Import PDF",
                  onClick = onImportPdfClick,
                  tag = "import_pdf_button",
                  modifier = Modifier.weight(1f),
                )
                QuickImportButton(
                  icon = Icons.Rounded.Badge,
                  label = "ID-1 Card",
                  onClick = onIdCardClick,
                  tag = "quick_id_card_button",
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }
      }

      // Search & Filter chips (always accessible when docs exist)
      if (documents.isNotEmpty()) {
        item {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search documents…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { searchQuery = "" }) {
                  Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                }
              }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
              focusedContainerColor = MaterialTheme.colorScheme.surface,
              unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("library_search_input"),
          )
        }

        item {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(LibraryFilter.entries) { filter ->
              FilterChip(
                selected = selectedFilter == filter,
                onClick = { selectedFilter = filter },
                label = { Text(filter.label) },
                modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}"),
              )
            }
          }
        }
      }

      if (filtered.isEmpty()) {
        item {
          EmptyLibraryCard(
            hasAnyDocuments = documents.isNotEmpty(),
            onScanClick = onScanClick,
          )
        }
      } else {
        items(filtered, key = { it.id }) { doc ->
          DocumentRowCard(
            doc = doc,
            sizeBytes = documentSizes[doc.id] ?: 0L,
            onClick = { onDocumentClick(doc.id) },
            onToggleFavorite = { onToggleFavorite(doc.id) },
            onDelete = { documentToDelete = doc },
          )
        }
      }
    }

    ExtendedFloatingActionButton(
      onClick = onScanClick,
      icon = { Icon(Icons.Rounded.DocumentScanner, contentDescription = null) },
      text = { Text("Scan") },
      containerColor = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary,
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(end = 16.dp, bottom = 16.dp)
        .testTag("fab_scan_document"),
    )
  }

  documentToDelete?.let { target ->
    AlertDialog(
      onDismissRequest = { documentToDelete = null },
      title = { Text("Delete document?") },
      text = {
        Text("\"${target.title}\" and all its pages will be permanently removed from this device.")
      },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteDocument(target.id)
            documentToDelete = null
          },
          modifier = Modifier.testTag("library_confirm_delete_button"),
        ) {
          Text("Delete", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { documentToDelete = null }) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun StatChip(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun QuickImportButton(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  OutlinedButton(
    onClick = onClick,
    shape = MaterialTheme.shapes.small,
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
    modifier = modifier.height(48.dp).testTag(tag),
  ) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
    Spacer(modifier = Modifier.width(5.dp))
    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun EmptyLibraryCard(hasAnyDocuments: Boolean, onScanClick: () -> Unit) {
  Surface(
    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier.padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Image(
        painter = painterResource(id = R.drawable.ill_empty_library_1798494813732),
        contentDescription = stringResource(R.string.desc_empty_library),
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxWidth()
          .height(176.dp)
          .clip(MaterialTheme.shapes.medium),
      )
      Text(
        text = if (hasAnyDocuments) "No matching documents" else "Your offline vault is empty",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      Text(
        text = if (hasAnyDocuments) {
          "Try another search term or switch the filter chip above."
        } else {
          "Scan paper pages, import PDFs via SAF, or build exact ISO/IEC 7810 ID-1 card layouts. Every file stays strictly on this device."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      if (!hasAnyDocuments) {
        OutlinedButton(
          onClick = onScanClick,
          modifier = Modifier.height(48.dp).testTag("empty_start_scan_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Start First Scan")
        }
      }
    }
  }
}

@Composable
private fun DocumentRowCard(
  doc: DocumentEntity,
  sizeBytes: Long,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDelete: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  Card(
    onClick = onClick,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("document_card_${doc.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      LocalBitmapThumbnail(
        path = doc.coverThumbnailPath,
        contentDescription = stringResource(R.string.desc_page_thumbnail),
        modifier = Modifier
          .size(width = 58.dp, height = 74.dp)
          .clip(RoundedCornerShape(8.dp)),
      )

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = doc.title,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = formatShortDate(doc.updatedAt),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val isPdf = doc.sourceType == "PDF_IMPORT"
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = if (isPdf) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = if (isPdf) Icons.Outlined.PictureAsPdf else Icons.Outlined.Description,
                contentDescription = null,
                tint = if (isPdf) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(12.dp),
              )
              Text(
                text = if (isPdf) "PDF" else "SCAN",
                style = MaterialTheme.typography.labelSmall,
                color = if (isPdf) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
          }
          Text(
            text = buildString {
              append("${doc.pageCount} ${if (doc.pageCount == 1) "page" else "pages"}")
              if (sizeBytes > 0L) append(" • ${formatBytes(sizeBytes)}")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      IconButton(
        onClick = onToggleFavorite,
        modifier = Modifier.testTag("fav_button_${doc.id}"),
      ) {
        Icon(
          imageVector = if (doc.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
          contentDescription = if (doc.isFavorite) "Remove favorite" else "Mark favorite",
          tint = if (doc.isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(Icons.Rounded.MoreVert, contentDescription = "Document options")
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
          DropdownMenuItem(
            text = { Text("Delete document") },
            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onDelete()
            },
          )
        }
      }
    }
  }
}
