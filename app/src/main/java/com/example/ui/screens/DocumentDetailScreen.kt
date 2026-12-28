package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.DocumentEntity
import com.example.core.data.PageEntity
import com.example.ui.components.LocalBitmapThumbnail
import com.example.ui.components.NoticeBanner
import com.example.ui.components.formatShortDate
import java.io.File

@Composable
fun DocumentDetailScreen(
  document: DocumentEntity?,
  pages: List<PageEntity>,
  onBack: () -> Unit,
  onRename: (String) -> Unit,
  onAddPage: () -> Unit,
  onCropPage: (String) -> Unit,
  onEnhancePage: (String) -> Unit,
  onAnnotatePage: (String) -> Unit,
  onOcrExport: () -> Unit,
  onRotatePage: (String) -> Unit,
  onMovePage: (String, Int) -> Unit,
  onDeletePage: (String) -> Unit,
  onExportPdf: () -> Unit,
  onSharePdf: () -> Unit,
  onPrintPdf: () -> Unit,
  onInspectPdf: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var showRenameDialog by remember { mutableStateOf(false) }
  var renameText by remember(document?.title) { mutableStateOf(document?.title.orEmpty()) }
  val isPdfImport = document?.sourceType == "PDF_IMPORT"

  Column(
    modifier = Modifier
      .fillMaxSize()
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    // Top bar
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = document?.title ?: "Document",
          style = MaterialTheme.typography.titleLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        document?.let {
          Text(
            text = "${it.pageCount} ${if (it.pageCount == 1) "page" else "pages"} • ${formatShortDate(it.updatedAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      IconButton(onClick = { showRenameDialog = true }, modifier = Modifier.testTag("detail_rename_button")) {
        Icon(Icons.Outlined.Edit, contentDescription = "Rename document")
      }
      IconButton(onClick = onSharePdf, modifier = Modifier.testTag("detail_share_button")) {
        Icon(Icons.Rounded.Share, contentDescription = "Share PDF")
      }
      IconButton(onClick = onPrintPdf, modifier = Modifier.testTag("detail_print_button")) {
        Icon(Icons.Rounded.Print, contentDescription = "Print PDF")
      }
    }

    // Quick action bar
    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (!isPdfImport) {
        item {
          FilledTonalButton(onClick = onAddPage, modifier = Modifier.height(48.dp).testTag("detail_add_page")) {
            Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.size(5.dp))
            Text("Add Page")
          }
        }
      }
      item {
        OutlinedButton(onClick = onExportPdf, modifier = Modifier.height(48.dp).testTag("detail_export_pdf")) {
          Text("Save PDF")
        }
      }
      item {
        OutlinedButton(onClick = onOcrExport, modifier = Modifier.height(48.dp).testTag("detail_ocr_export")) {
          Icon(Icons.Rounded.TextSnippet, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.size(5.dp))
          Text("OCR / DOCX")
        }
      }
      if (isPdfImport) {
        item {
          OutlinedButton(onClick = onInspectPdf, modifier = Modifier.height(48.dp).testTag("detail_inspect_pdf")) {
            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.size(5.dp))
            Text("Inspect PDF")
          }
        }
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (isPdfImport && document != null) {
        item {
          NoticeBanner(
            text = "Imported PDFs keep their immutable original file and are never rasterized just for viewing. Tap 'Inspect PDF' to check encryption, AcroForms, XFA, bookmarks, annotations, or JPX streams.",
          )
        }
        item {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              LocalBitmapThumbnail(
                path = document.coverThumbnailPath,
                contentDescription = "PDF Cover Preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(340.dp)
                  .clip(MaterialTheme.shapes.medium),
              )
              Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onPrintPdf, modifier = Modifier.height(48.dp)) {
                  Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.size(5.dp))
                  Text("Print")
                }
                OutlinedButton(onClick = onSharePdf, modifier = Modifier.height(48.dp)) {
                  Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.size(5.dp))
                  Text("Share")
                }
              }
            }
          }
        }
      } else {
        itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
          val displayPath = page.processedPath?.takeIf { File(it).exists() } ?: page.originalPath
          Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Page ${idx + 1} • ${page.filterType}",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
                Row {
                  IconButton(
                    onClick = { onMovePage(page.id, -1) },
                    enabled = idx > 0,
                  ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move page up")
                  }
                  IconButton(
                    onClick = { onMovePage(page.id, 1) },
                    enabled = idx < pages.lastIndex,
                  ) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move page down")
                  }
                  IconButton(onClick = { onRotatePage(page.id) }) {
                    Icon(Icons.Rounded.RotateRight, contentDescription = "Rotate 90 degrees")
                  }
                  IconButton(onClick = { onDeletePage(page.id) }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete page")
                  }
                }
              }

              LocalBitmapThumbnail(
                path = displayPath,
                contentDescription = stringResource(R.string.desc_page_thumbnail),
                contentScale = ContentScale.Fit,
                maxDim = 1000,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(260.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .graphicsLayer { rotationZ = page.rotationDegrees.toFloat() },
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedButton(
                  onClick = { onCropPage(page.id) },
                  modifier = Modifier.weight(1f).height(48.dp).testTag("page_crop_${page.id}"),
                ) {
                  Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.size(4.dp))
                  Text("Crop")
                }
                OutlinedButton(
                  onClick = { onEnhancePage(page.id) },
                  modifier = Modifier.weight(1f).height(48.dp).testTag("page_enhance_${page.id}"),
                ) {
                  Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.size(4.dp))
                  Text("Filter")
                }
                OutlinedButton(
                  onClick = { onAnnotatePage(page.id) },
                  modifier = Modifier.weight(1f).height(48.dp).testTag("page_annotate_${page.id}"),
                ) {
                  Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.size(4.dp))
                  Text("Sign")
                }
              }
            }
          }
        }
      }
    }
  }

  if (showRenameDialog) {
    AlertDialog(
      onDismissRequest = { showRenameDialog = false },
      title = { Text("Rename Document") },
      text = {
        OutlinedTextField(
          value = renameText,
          onValueChange = { renameText = it },
          singleLine = true,
          label = { Text("Title") },
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            onRename(renameText)
            showRenameDialog = false
          },
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
      },
    )
  }
}
