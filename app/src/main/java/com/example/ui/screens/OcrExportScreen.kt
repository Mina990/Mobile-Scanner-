package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.DocumentEntity
import com.example.core.data.PageEntity
import com.example.ui.components.LocalBitmapThumbnail
import com.example.ui.components.NoticeBanner
import java.io.File

@Composable
fun OcrExportScreen(
  document: DocumentEntity?,
  pages: List<PageEntity>,
  onSaveTranscript: (String, String) -> Unit,
  onExportFormat: (String) -> Unit,
  onExtractPdfText: ((List<String>) -> Unit) -> Unit = {},
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var selectedIdx by remember { mutableIntStateOf(0) }
  val activePage = pages.getOrNull(selectedIdx)
  var extractedPdfPages by remember(document?.id) { mutableStateOf<List<String>>(emptyList()) }
  var transcriptText by remember(activePage?.id, extractedPdfPages) {
    mutableStateOf(activePage?.ocrTranscript.orEmpty().ifBlank { extractedPdfPages.getOrNull(selectedIdx).orEmpty() })
  }

  LaunchedEffect(pages.size) {
    if (selectedIdx >= pages.size && pages.isNotEmpty()) selectedIdx = pages.lastIndex
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("ocr_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("Transcript & Export", style = MaterialTheme.typography.titleMedium)
        document?.let {
          Text(
            it.title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    Column(
      modifier = Modifier
        .weight(1f)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      NoticeBanner(
        text = stringResource(R.string.ocr_gate_notice),
        isWarning = true,
      )

      if (!document?.originalPdfPath.isNullOrBlank()) {
        FilledTonalButton(
          onClick = {
            onExtractPdfText { extracted ->
              extractedPdfPages = extracted
              if (extracted.isNotEmpty()) {
                selectedIdx = selectedIdx.coerceIn(0, extracted.lastIndex)
                transcriptText = extracted.getOrNull(selectedIdx).orEmpty()
              }
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("ocr_extract_pdf_text_button"),
        ) {
          Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Extract Embedded PDF Text (Offline)")
        }
      }

      if (pages.size > 1) {
        LazyRow(
          contentPadding = PaddingValues(vertical = 2.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          itemsIndexed(pages) { index, _ ->
            FilterChip(
              selected = index == selectedIdx,
              onClick = { selectedIdx = index },
              label = { Text("Page ${index + 1}") },
              modifier = Modifier.testTag("ocr_page_chip_$index"),
            )
          }
        }
      }

      activePage?.let { p ->
        val src = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
        LocalBitmapThumbnail(
          path = src,
          contentDescription = "Page ${selectedIdx + 1} preview",
          contentScale = ContentScale.Fit,
          maxDim = 800,
          modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        )

        OutlinedTextField(
          value = transcriptText,
          onValueChange = { transcriptText = it },
          label = { Text("Page ${selectedIdx + 1} Text Transcript (English / Latin)") },
          placeholder = { Text("Enter or proofread page text locally for TXT, DOCX, or Searchable PDF export…") },
          minLines = 6,
          maxLines = 14,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("ocr_transcript_input"),
        )

        Button(
          onClick = { onSaveTranscript(p.id, transcriptText) },
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("ocr_save_transcript_button"),
        ) {
          Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Save Transcript Locally")
        }
      } ?: if (extractedPdfPages.isNotEmpty()) {
        LazyRow(
          contentPadding = PaddingValues(vertical = 2.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          itemsIndexed(extractedPdfPages) { index, _ ->
            FilterChip(
              selected = index == selectedIdx,
              onClick = {
                selectedIdx = index
                transcriptText = extractedPdfPages[index]
              },
              label = { Text("Page ${index + 1}") },
            )
          }
        }
        OutlinedTextField(
          value = transcriptText,
          onValueChange = { transcriptText = it },
          label = { Text("Extracted PDF Text — Page ${selectedIdx + 1}") },
          minLines = 8,
          maxLines = 16,
          readOnly = true,
          modifier = Modifier.fillMaxWidth().testTag("ocr_extracted_pdf_output"),
        )
      } else Text(
        "No raster pages are available. For digital PDFs, tap Extract Embedded PDF Text above.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Text(
        "Export Formats (Active Offline)",
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 6.dp),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = { onExportFormat("TXT") },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("ocr_export_txt"),
        ) {
          Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("TXT")
        }
        FilledTonalButton(
          onClick = { onExportFormat("DOCX") },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("ocr_export_docx"),
        ) {
          Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("DOCX")
        }
      }

      Button(
        onClick = { onExportFormat("SEARCHABLE_PDF") },
        modifier = Modifier
          .fillMaxWidth()
          .height(50.dp)
          .testTag("ocr_export_searchable_pdf"),
      ) {
        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Export Searchable PDF (3 Tr Layer)")
      }
    }
  }
}
